package dev.rinha.android.hook;

import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.HlsManifestInspector;
import dev.rinha.android.runtime.HookRegistration;
import dev.rinha.android.runtime.MethodCall;
import dev.rinha.android.runtime.MethodHook;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.storage.ModuleConfigStore;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forces Apple Music subscription streaming ({@code LeaseAssetRequest}) to bypass
 * Tier 1 ({@code FastPlaybackCache}) and Tier 2 ({@code Media API extendedAssetUrls})
 * so playback asset resolution falls through cleanly to Tier 3
 * ({@code PlaybackLeaseManager.requestAsset} -> {@code subDownload}).
 *
 * <p>Background: Apple Music's amp-api {@code extendedAssetUrls.enhancedHls} returns a
 * 3-DRM (FairPlay + PlayReady + Widevine) master playlist that frequently caps ALAC at
 * 48 kHz / 24-bit and omits Hi-Res Lossless (96 kHz / 192 kHz) variants. The lease
 * endpoint ({@code subDownload}) returns a FairPlay-only master playlist with the full
 * Hi-Res ALAC ladder.
 *
 * <p>Also guards {@code BaseAssetRequest.assetInfoFromCache} so previously cached stale
 * multi-DRM HLS manifests on disk are automatically evicted and refreshed via Tier 3
 * whenever network conditions allow, without affecting offline playback or downloaded
 * library assets.
 */
public final class LeasePlaybackHook implements ModuleFeature {
    private static final String BASE_ASSET_REQUEST_CLASS =
        "com.apple.android.music.playback.player.mediasource.BaseAssetRequest";
    private static final String LEASE_ASSET_REQUEST_CLASS =
        "com.apple.android.music.playback.player.mediasource.LeaseAssetRequest";
    private static final String MEDIA_ASSET_CACHE_MANAGER_CLASS =
        "com.apple.android.music.playback.player.cache.MediaAssetCacheManager";
    private static final String FLAVOR_HLS = "HLS";
    private static final int MAX_EVICTED_TRACKING = 512;

    private final ModuleContext runtime;
    private final ModuleConfigStore configStore;
    private final List<HookRegistration> registrations = new ArrayList<>();
    private final Set<Long> evictedStoreIds = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private volatile boolean installed;
    private volatile boolean mediaApiHooked;
    private volatile boolean cacheGuardHooked;
    private volatile boolean lastConfiguredEnabled;
    private Runnable configListener;
    private LeaseContract contract;

    public LeasePlaybackHook(ModuleContext runtime, ModuleConfigStore configStore) {
        this.runtime = runtime;
        this.configStore = configStore;
        this.lastConfiguredEnabled = configStore.isForceLeasePlayback();
    }

    @Override
    public String id() {
        return "lease-playback";
    }

    @Override
    public String displayName() {
        return RinhaStrings.featureLeasePlaybackName();
    }

    @Override
    public boolean isActive() {
        return installed && configStore.isForceLeasePlayback();
    }

    @Override
    public String statusSummary() {
        if (!installed) {
            return RinhaStrings.featureInactive();
        }
        if (!configStore.isForceLeasePlayback()) {
            return RinhaStrings.featureLeasePlaybackDisabled();
        }
        return RinhaStrings.featureLeasePlaybackActive(mediaApiHooked);
    }

    @Override
    public void install(ModuleContext context) {
        if (installed) {
            return;
        }
        try {
            LeaseContract resolved = LeaseContract.resolve(runtime.getHostClassLoader());
            this.contract = resolved;

            registerConfigListener();

            // Tier 1: Bypass BaseAssetRequest.assetInfoFromFastPlaybackData for LeaseAssetRequest.
            registrations.add(runtime.getHooks().hook(
                resolved.assetInfoFromFastPlaybackData,
                new MethodHook() {
                    @Override
                    public void before(MethodCall call) {
                        handleFastPlaybackBefore(call);
                    }
                }
            ));

            // Tier 2 (present on modern AM builds): Bypass BaseAssetRequest.assetInfoFromMediaApi.
            if (resolved.assetInfoFromMediaApi != null) {
                registrations.add(runtime.getHooks().hook(
                    resolved.assetInfoFromMediaApi,
                    new MethodHook() {
                        @Override
                        public void before(MethodCall call) {
                            handleMediaApiBefore(call);
                        }
                    }
                ));
                mediaApiHooked = true;
            }

            // Stale disk cache guard: automatically refresh previously cached multi-DRM HLS manifests.
            if (resolved.assetInfoFromCache != null
                && resolved.playerContextField != null
                && resolved.canMakeNetworkRequest != null) {
                registrations.add(runtime.getHooks().hook(
                    resolved.assetInfoFromCache,
                    new MethodHook() {
                        @Override
                        public void after(MethodCall call) {
                            handleAssetInfoFromCacheAfter(call);
                        }
                    }
                ));
                cacheGuardHooked = true;
            }

            installed = true;
            runtime.log(
                "Installed LeasePlaybackHook (tier1=true, tier2=" + mediaApiHooked
                    + ", cacheGuard=" + cacheGuardHooked
                    + ", enabled=" + configStore.isForceLeasePlayback() + ")",
                null
            );
        } catch (Throwable error) {
            uninstall();
            runtime.log("LeasePlaybackHook skipped (unsupported host build)", error);
        }
    }

    @Override
    public void uninstall() {
        installed = false;
        mediaApiHooked = false;
        cacheGuardHooked = false;
        if (configListener != null) {
            configStore.removeListener(configListener);
            configListener = null;
        }
        for (HookRegistration reg : registrations) {
            try {
                reg.close();
            } catch (Throwable ignored) {
            }
        }
        registrations.clear();
        evictedStoreIds.clear();
    }

    private void registerConfigListener() {
        configListener = () -> {
            boolean nowEnabled = configStore.isForceLeasePlayback();
            if (nowEnabled && !lastConfiguredEnabled) {
                evictedStoreIds.clear();
            }
            lastConfiguredEnabled = nowEnabled;
        };
        configStore.addListener(configListener);
    }

    private void handleFastPlaybackBefore(MethodCall call) {
        if (!configStore.isForceLeasePlayback()) {
            return;
        }
        LeaseContract c = this.contract;
        if (c == null || !c.leaseAssetRequestClass.isInstance(call.getReceiver())) {
            return;
        }
        call.returnResult(null);
        Object[] args = call.getArguments();
        long storeId = (args != null && args.length > 0 && args[0] instanceof Number)
            ? ((Number) args[0]).longValue()
            : -1L;
        String flavor = (args != null && args.length > 1 && args[1] != null)
            ? args[1].toString()
            : "";
        runtime.log(
            "LeasePlaybackHook: bypassed Tier 1 (FastPlayback) storeId=" + storeId + " flavor=" + flavor,
            null
        );
    }

    private void handleMediaApiBefore(MethodCall call) {
        if (!configStore.isForceLeasePlayback()) {
            return;
        }
        LeaseContract c = this.contract;
        if (c == null || !c.leaseAssetRequestClass.isInstance(call.getReceiver())) {
            return;
        }
        call.returnResult(null);
        Object[] args = call.getArguments();
        long storeId = (args != null && args.length > 0 && args[0] instanceof Number)
            ? ((Number) args[0]).longValue()
            : -1L;
        runtime.log(
            "LeasePlaybackHook: bypassed Tier 2 (Media API) storeId=" + storeId + " -> Lease Tier 3",
            null
        );
    }

    private void handleAssetInfoFromCacheAfter(MethodCall call) {
        if (!configStore.isForceLeasePlayback() || call.getThrowable() != null) {
            return;
        }
        Object assetInfo = call.getResult();
        if (assetInfo == null) {
            return;
        }
        LeaseContract c = this.contract;
        if (c == null || !c.leaseAssetRequestClass.isInstance(call.getReceiver())) {
            return;
        }
        Object[] args = call.getArguments();
        if (args == null || args.length == 0 || !(args[0] instanceof Number)) {
            return;
        }
        long storeId = ((Number) args[0]).longValue();
        if (storeId <= 0L || evictedStoreIds.contains(storeId)) {
            return;
        }

        try {
            if (!isHlsAsset(c, assetInfo)) {
                return;
            }
            if (!canMakeNetworkRequest(c, call.getReceiver())) {
                // Offline or network blocked by user settings: keep cached asset intact.
                return;
            }

            File manifestFile = locateCachedHlsManifest(c, storeId, assetInfo);
            if (manifestFile == null || !HlsManifestInspector.isDegradedMultiDrmManifest(manifestFile)) {
                return;
            }

            boolean removed = removeCachedHlsAsset(c, storeId);
            if (removed) {
                if (evictedStoreIds.size() >= MAX_EVICTED_TRACKING) {
                    evictedStoreIds.clear();
                }
                evictedStoreIds.add(storeId);
            }
            call.returnResult(null);
            runtime.log(
                "LeasePlaybackHook: evicted stale multi-DRM HLS cache storeId=" + storeId
                    + " file=" + manifestFile.getName()
                    + " removed=" + removed
                    + " -> refreshing via Lease Tier 3",
                null
            );
        } catch (Throwable error) {
            runtime.log("LeasePlaybackHook cache inspection failed open", error);
        }
    }

    private boolean isHlsAsset(LeaseContract c, Object assetInfo) throws Exception {
        if (c.mediaAssetGetFlavor == null) {
            return true;
        }
        Object flavor = c.mediaAssetGetFlavor.invoke(assetInfo);
        return flavor != null && FLAVOR_HLS.equalsIgnoreCase(flavor.toString());
    }

    private boolean canMakeNetworkRequest(LeaseContract c, Object assetRequest) {
        try {
            Object playerContext = c.playerContextField.get(assetRequest);
            if (playerContext == null) {
                return false;
            }
            Object allowed = c.canMakeNetworkRequest.invoke(playerContext);
            return Boolean.TRUE.equals(allowed);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private File locateCachedHlsManifest(LeaseContract c, long storeId, Object assetInfo) {
        String masterName = extractUrlFileName(invokeString(c.mediaAssetGetDownloadUrl, assetInfo));
        String downloadName = invokeString(c.mediaAssetGetDownloadName, assetInfo);

        File byMaster = findCachedFile(c, storeId, masterName);
        if (byMaster != null) {
            return byMaster;
        }
        if (downloadName != null && !downloadName.equals(masterName)) {
            File byDownload = findCachedFile(c, storeId, downloadName);
            if (byDownload != null) {
                return byDownload;
            }
        }

        File cacheDir = runtime.getApplication().getCacheDir();
        if (cacheDir == null) {
            return null;
        }
        File trackDir = new File(new File(new File(cacheDir, "playback_assets"), "hls"), Long.toString(storeId));
        if (!trackDir.isDirectory()) {
            return null;
        }
        File[] children = trackDir.listFiles();
        if (children == null) {
            return null;
        }
        File fallbackM3u8 = null;
        for (File child : children) {
            if (child == null || !child.isFile()) {
                continue;
            }
            String lower = child.getName().toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".m3u8")) {
                continue;
            }
            if (lower.endsWith("_default.m3u8") || lower.endsWith("_lossless.m3u8")) {
                return child;
            }
            if (fallbackM3u8 == null) {
                fallbackM3u8 = child;
            }
        }
        return fallbackM3u8;
    }

    private File findCachedFile(LeaseContract c, long storeId, String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return null;
        }
        if (c.cacheCompanion != null && c.cacheGetHlsAssetFile != null) {
            try {
                Object fileObj = c.cacheGetHlsAssetFile.invoke(c.cacheCompanion, storeId, fileName);
                if (fileObj instanceof File && ((File) fileObj).isFile()) {
                    return (File) fileObj;
                }
            } catch (Throwable ignored) {
            }
        }
        File cacheDir = runtime.getApplication().getCacheDir();
        if (cacheDir != null) {
            File exact = new File(
                new File(new File(new File(cacheDir, "playback_assets"), "hls"), Long.toString(storeId)),
                fileName
            );
            if (exact.isFile()) {
                return exact;
            }
        }
        return null;
    }

    private static String invokeString(Method method, Object receiver) {
        if (method == null || receiver == null) {
            return null;
        }
        try {
            Object raw = method.invoke(receiver);
            if (raw instanceof String && !((String) raw).isEmpty()) {
                return (String) raw;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String extractUrlFileName(String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        int queryIdx = url.indexOf('?');
        String clean = queryIdx >= 0 ? url.substring(0, queryIdx) : url;
        int slashIdx = clean.lastIndexOf('/');
        String candidate = slashIdx >= 0 ? clean.substring(slashIdx + 1) : clean;
        if (candidate.isEmpty() || !candidate.toLowerCase(Locale.ROOT).endsWith(".m3u8")) {
            return null;
        }
        return candidate;
    }

    private boolean removeCachedHlsAsset(LeaseContract c, long storeId) {
        if (c.cacheCompanion == null || c.cacheRemoveAsset == null) {
            return false;
        }
        try {
            Object res = c.cacheRemoveAsset.invoke(c.cacheCompanion, storeId, FLAVOR_HLS);
            return Boolean.TRUE.equals(res);
        } catch (Throwable error) {
            runtime.log("LeasePlaybackHook: failed removing cached HLS entry storeId=" + storeId, error);
            return false;
        }
    }

    private static final class LeaseContract {
        final Class<?> leaseAssetRequestClass;
        final Method assetInfoFromFastPlaybackData;
        final Method assetInfoFromMediaApi;
        final Method assetInfoFromCache;
        final Field playerContextField;
        final Method canMakeNetworkRequest;
        final Method mediaAssetGetFlavor;
        final Method mediaAssetGetDownloadUrl;
        final Method mediaAssetGetDownloadName;
        final Object cacheCompanion;
        final Method cacheGetHlsAssetFile;
        final Method cacheRemoveAsset;

        private LeaseContract(
            Class<?> leaseAssetRequestClass,
            Method assetInfoFromFastPlaybackData,
            Method assetInfoFromMediaApi,
            Method assetInfoFromCache,
            Field playerContextField,
            Method canMakeNetworkRequest,
            Method mediaAssetGetFlavor,
            Method mediaAssetGetDownloadUrl,
            Method mediaAssetGetDownloadName,
            Object cacheCompanion,
            Method cacheGetHlsAssetFile,
            Method cacheRemoveAsset
        ) {
            this.leaseAssetRequestClass = leaseAssetRequestClass;
            this.assetInfoFromFastPlaybackData = assetInfoFromFastPlaybackData;
            this.assetInfoFromMediaApi = assetInfoFromMediaApi;
            this.assetInfoFromCache = assetInfoFromCache;
            this.playerContextField = playerContextField;
            this.canMakeNetworkRequest = canMakeNetworkRequest;
            this.mediaAssetGetFlavor = mediaAssetGetFlavor;
            this.mediaAssetGetDownloadUrl = mediaAssetGetDownloadUrl;
            this.mediaAssetGetDownloadName = mediaAssetGetDownloadName;
            this.cacheCompanion = cacheCompanion;
            this.cacheGetHlsAssetFile = cacheGetHlsAssetFile;
            this.cacheRemoveAsset = cacheRemoveAsset;
        }

        static LeaseContract resolve(ClassLoader loader) throws Exception {
            Class<?> baseClass = loader.loadClass(BASE_ASSET_REQUEST_CLASS);
            Class<?> leaseClass = loader.loadClass(LEASE_ASSET_REQUEST_CLASS);

            Method fastPlayback = findMethod(
                leaseClass,
                baseClass,
                "assetInfoFromFastPlaybackData",
                Long.TYPE,
                String.class
            );
            if (fastPlayback == null) {
                throw new NoSuchMethodException("BaseAssetRequest.assetInfoFromFastPlaybackData not found");
            }

            Method mediaApi = findMethod(
                leaseClass,
                baseClass,
                "assetInfoFromMediaApi",
                Long.TYPE,
                String[].class
            );

            Method fromCache = findCacheMethod(leaseClass, baseClass);

            Field playerContextField = null;
            Method canMakeNetworkRequest = null;
            for (Field field : baseClass.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Method candidate = findNoArgBooleanMethod(field.getType(), "canMakeNetworkRequestWithCurrentConditions");
                if (candidate != null) {
                    field.setAccessible(true);
                    playerContextField = field;
                    canMakeNetworkRequest = candidate;
                    break;
                }
            }

            Class<?> mediaAssetInfoClass = fastPlayback.getReturnType();
            Method getFlavor = findNoArgMethod(mediaAssetInfoClass, "getFlavor");
            Method getDownloadUrl = findNoArgMethod(mediaAssetInfoClass, "getDownloadUrl");
            Method getDownloadName = findNoArgMethod(mediaAssetInfoClass, "getAssetDownloadName");

            Object cacheCompanion = null;
            Method cacheGetHlsAssetFile = null;
            Method cacheRemoveAsset = null;
            try {
                Class<?> cacheMgrClass = loader.loadClass(MEDIA_ASSET_CACHE_MANAGER_CLASS);
                Field companionField = cacheMgrClass.getDeclaredField("Companion");
                companionField.setAccessible(true);
                cacheCompanion = companionField.get(null);
                if (cacheCompanion != null) {
                    Class<?> companionClass = cacheCompanion.getClass();
                    cacheGetHlsAssetFile = companionClass.getDeclaredMethod(
                        "getHlsAssetFile", Long.TYPE, String.class
                    );
                    cacheGetHlsAssetFile.setAccessible(true);
                    cacheRemoveAsset = companionClass.getDeclaredMethod(
                        "removeAsset", Long.TYPE, String.class
                    );
                    cacheRemoveAsset.setAccessible(true);
                }
            } catch (Throwable ignored) {
                cacheCompanion = null;
                cacheGetHlsAssetFile = null;
                cacheRemoveAsset = null;
            }

            return new LeaseContract(
                leaseClass,
                fastPlayback,
                mediaApi,
                fromCache,
                playerContextField,
                canMakeNetworkRequest,
                getFlavor,
                getDownloadUrl,
                getDownloadName,
                cacheCompanion,
                cacheGetHlsAssetFile,
                cacheRemoveAsset
            );
        }

        private static Method findMethod(
            Class<?> primary,
            Class<?> fallback,
            String name,
            Class<?> p0,
            Class<?> p1
        ) {
            Method m = findDeclared3ArgMethod(primary, name, p0, p1);
            if (m != null) {
                return m;
            }
            return findDeclared3ArgMethod(fallback, name, p0, p1);
        }

        private static Method findDeclared3ArgMethod(
            Class<?> cls,
            String name,
            Class<?> p0,
            Class<?> p1
        ) {
            for (Method m : cls.getDeclaredMethods()) {
                if (!name.equals(m.getName()) || Modifier.isStatic(m.getModifiers())) {
                    continue;
                }
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 3
                    && params[0] == p0
                    && params[1] == p1
                    && !params[2].isPrimitive()
                    && m.getReturnType() != Void.TYPE) {
                    m.setAccessible(true);
                    return m;
                }
            }
            return null;
        }

        private static Method findCacheMethod(Class<?> primary, Class<?> fallback) {
            for (Class<?> cls : new Class<?>[] {primary, fallback}) {
                for (Method m : cls.getDeclaredMethods()) {
                    if (!"assetInfoFromCache".equals(m.getName()) || Modifier.isStatic(m.getModifiers())) {
                        continue;
                    }
                    Class<?>[] params = m.getParameterTypes();
                    if (params.length == 3
                        && params[0] == Long.TYPE
                        && params[1] == String[].class
                        && params[2] == Integer.TYPE
                        && m.getReturnType() != Void.TYPE) {
                        m.setAccessible(true);
                        return m;
                    }
                }
            }
            return null;
        }

        private static Method findNoArgBooleanMethod(Class<?> type, String name) {
            if (type == null || type.isPrimitive()) {
                return null;
            }
            try {
                Method m = type.getMethod(name);
                if (m.getReturnType() == Boolean.TYPE) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        private static Method findNoArgMethod(Class<?> type, String name) {
            if (type == null || type.isPrimitive()) {
                return null;
            }
            try {
                Method m = type.getMethod(name);
                m.setAccessible(true);
                return m;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }
}
