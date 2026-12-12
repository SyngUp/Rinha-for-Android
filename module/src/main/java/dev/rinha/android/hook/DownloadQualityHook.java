package dev.rinha.android.hook;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import dev.rinha.android.runtime.HookRegistration;
import dev.rinha.android.runtime.MethodCall;
import dev.rinha.android.runtime.MethodHook;
import dev.rinha.android.runtime.MethodObservation;
import dev.rinha.android.runtime.MethodObserver;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.HlsVariantSelector;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.storage.ModuleConfigStore;
import dev.rinha.android.ui.ExportDialogs;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Intercepts Apple Music's download trigger and HLS variant selection pipeline so
 * users can choose download quality on every download (or set a fixed override
 * without enabling Apple Music's Lossless toggle) and download Dolby Atmos tracks
 * even on devices that cannot natively decode E-AC-3 JOC, while keeping normal
 * playback untouched.
 *
 * Also integrates a native Compose section into Apple Music's Settings -> Audio Quality
 * (AudioQualitySettingsViewModel) — never touching SettingsViewModel so it stays
 * 100% conflict-free with AM++.
 */
public final class DownloadQualityHook implements ModuleFeature {
    private static final String DOWNLOAD_SERVICE_CLASS =
        "com.apple.android.music.download.controller.DownloadService";
    private static final String DOWNLOAD_CONTROLLER_PKG =
        "com.apple.android.music.download.controller";
    private static final String BASE_CONTENT_ITEM_CLASS =
        "com.apple.android.music.model.BaseContentItem";
    private static final String PURCHASE_ASSET_CLASS =
        "com.apple.android.music.playback.player.mediasource.PurchaseAsset";
    private static final String HLS_PLAYLIST_DATA_CLASS =
        "com.apple.android.music.playback.player.HlsPlaylistData";
    private static final String HLS_FORMAT_CLASS =
        "com.apple.android.music.playback.player.HlsFormat";
    private static final String AUDIO_DEVICE_CAPS_CLASS =
        "com.apple.android.music.playback.audio.AudioDeviceCapabilities";
    private static final String AUDIO_QUALITY_VM_CLASS =
        "com.apple.android.music.settings2.model.AudioQualitySettingsViewModel";
    private static final String SETTINGS_VM_CLASS =
        "com.apple.android.music.settings2.model.SettingsViewModel";

    private static final String[] HLS_ONLY_FLAVORS = new String[] {"HLS"};
    private static final long ITEM_OVERRIDE_TTL_MS = 10L * 60L * 1000L;
    private static final long BATCH_OVERRIDE_TTL_MS = 30L * 60L * 1000L;
    private static final long SNACKBAR_THROTTLE_MS = 3500L;

    private static final int CATEGORY_MASK_WITH_FOOTER = 0x32;
    private static final int ACTION_ROW_MASK_CUSTOM_ENABLED = 0x142;

    private final ModuleContext runtime;
    private final ModuleConfigStore configStore;
    private final ExportCoordinator coordinator;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final List<HookRegistration> registrations = new ArrayList<>();
    private final ThreadLocal<Boolean> reentryBypass = new ThreadLocal<>();
    private final ThreadLocal<ActiveHlsContext> activeHlsContext = new ThreadLocal<>();
    private final ConcurrentHashMap<String, PendingOverride> overridesById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> trackTitlesByPlaybackId = new ConcurrentHashMap<>();
    private final Map<Object, String[]> originalAudioFlavorsBySpec =
        Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Object, Boolean> activeAudioQualityVms =
        Collections.synchronizedMap(new WeakHashMap<>());
    private final AtomicLong lastFallbackToastMs = new AtomicLong(0L);

    private volatile PendingOverride activeBatchOverride;
    private volatile WeakReference<Activity> resumedActivity = new WeakReference<>(null);
    private volatile boolean deviceNativeAtmos;
    private volatile boolean installed;

    private Application.ActivityLifecycleCallbacks activityCallbacks;
    private Runnable configListener;
    private DownloadContract contract;
    private AudioQualityUiContract uiContract;

    public DownloadQualityHook(
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator
    ) {
        this.runtime = runtime;
        this.configStore = configStore;
        this.coordinator = coordinator;
    }

    @Override
    public String id() {
        return "download-quality";
    }

    @Override
    public String displayName() {
        return RinhaStrings.featureDownloadQualityName();
    }

    @Override
    public boolean isActive() {
        return installed;
    }

    @Override
    public String statusSummary() {
        if (!installed) {
            return RinhaStrings.featureInactive();
        }
        return RinhaStrings.featureDownloadQualityActive(deviceNativeAtmos);
    }

    @Override
    public void install(ModuleContext context) {
        install();
    }

    public boolean isDeviceNativeAtmosSupported() {
        return deviceNativeAtmos;
    }

    public static boolean probeNativeAtmosSupport(ClassLoader loader) {
        if (loader == null) {
            return false;
        }
        try {
            Class<?> caps = loader.loadClass(AUDIO_DEVICE_CAPS_CLASS);
            Method m = caps.getDeclaredMethod("isDolbyAtmosAvailable");
            m.setAccessible(true);
            Object res = m.invoke(null);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void install() {
        if (installed) {
            return;
        }
        ClassLoader loader = runtime.getHostClassLoader();
        this.deviceNativeAtmos = probeNativeAtmosSupport(loader);
        try {
            this.contract = DownloadContract.resolve(loader);
            registerActivityTracker();
            registerConfigListener();

            // 1. Intercept central download trigger to present per-download quality picker.
            registrations.add(runtime.getHooks().hook(
                contract.downloadTrigger,
                new MethodHook() {
                    @Override
                    public void before(MethodCall call) {
                        handleDownloadTriggerBefore(call);
                    }
                }
            ));

            // 2. Patch AssetFlavorSpec (Lz8/b.e) dynamically before each asset fetch so HLS
            //    is ALWAYS chosen when our quality override is active (even if Lossless is OFF).
            registrations.add(runtime.getHooks().hook(
                contract.fetchAssetData,
                new MethodHook() {
                    @Override
                    public void before(MethodCall call) {
                        handleFetchAssetDataBefore(call);
                    }
                }
            ));

            // 3. Observe HLS master playlist fetch to bind playbackId/itemId on current IO thread.
            registrations.add(runtime.getHooks().observe(
                contract.hlsFetchMasterVariants,
                new MethodObserver() {
                    @Override
                    public void before(MethodObservation observation) {
                        bindActiveHlsContext(observation.getReceiver());
                    }

                    @Override
                    public void after(MethodObservation observation) {
                        if (observation.getResult() == null || observation.getThrowable() != null) {
                            activeHlsContext.remove();
                        }
                    }
                }
            ));

            // 4. Override HLS download quality code (LF8/k.f) to bypass Lossless=OFF & non-Atmos gate.
            registrations.add(runtime.getHooks().hook(
                contract.hlsGetQualityCode,
                new MethodHook() {
                    @Override
                    public void before(MethodCall call) {
                        handleGetQualityCodeBefore(call);
                    }
                }
            ));

            // 5. Override HLS variant selection (LF8/k.g) with our deterministic selector & fallback.
            registrations.add(runtime.getHooks().hook(
                contract.hlsSelectVariant,
                new MethodHook() {
                    @Override
                    public void before(MethodCall call) {
                        handleSelectVariantBefore(call);
                    }
                }
            ));

            // 6. Optional native UI integration into Settings -> Audio Quality (isolated).
            installAudioQualitySettingsUi(loader);

            installed = true;
            runtime.log(
                "Installed DownloadQualityHook (nativeAtmos=" + deviceNativeAtmos
                    + ", trigger=" + contract.downloadTrigger.getDeclaringClass().getSimpleName()
                    + "." + contract.downloadTrigger.getName()
                    + ", hls=" + contract.hlsSelectVariant.getDeclaringClass().getName() + ")",
                null
            );
        } catch (Throwable error) {
            uninstall();
            runtime.log("DownloadQualityHook skipped (unsupported host build)", error);
        }
    }

    public void uninstall() {
        installed = false;
        if (configListener != null) {
            configStore.removeListener(configListener);
            configListener = null;
        }
        if (activityCallbacks != null) {
            try {
                runtime.getApplication().unregisterActivityLifecycleCallbacks(activityCallbacks);
            } catch (Throwable ignored) {
            }
            activityCallbacks = null;
        }
        for (HookRegistration reg : registrations) {
            try {
                reg.close();
            } catch (Throwable ignored) {
            }
        }
        registrations.clear();
        activeAudioQualityVms.clear();
        overridesById.clear();
        trackTitlesByPlaybackId.clear();
        activeBatchOverride = null;
        activeHlsContext.remove();
        reentryBypass.remove();
    }

    private void installAudioQualitySettingsUi(ClassLoader loader) {
        try {
            AudioQualityUiContract ui = AudioQualityUiContract.resolve(loader);
            this.uiContract = ui;
            registrations.add(runtime.getHooks().hook(
                ui.getPreferenceItems,
                new MethodHook() {
                    @Override
                    public void after(MethodCall call) {
                        if (call.getThrowable() != null) {
                            return;
                        }
                        try {
                            Object transformed = transformAudioQualitySettings(
                                call.getReceiver(),
                                call.getResult()
                            );
                            if (transformed != null && transformed != call.getResult()) {
                                call.returnResult(transformed);
                            }
                        } catch (Throwable error) {
                            runtime.log("AudioQualitySettingsViewModel hook error", error);
                        }
                    }
                }
            ));
            runtime.log("Installed native AudioQualitySettingsViewModel integration", null);
        } catch (Throwable error) {
            runtime.log("AudioQualitySettingsViewModel UI integration skipped", error);
        }
    }

    private void registerActivityTracker() {
        activityCallbacks = new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

            @Override
            public void onActivityStarted(Activity activity) {}

            @Override
            public void onActivityResumed(Activity activity) {
                resumedActivity = new WeakReference<>(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {}

            @Override
            public void onActivityStopped(Activity activity) {}

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

            @Override
            public void onActivityDestroyed(Activity activity) {}
        };
        runtime.getApplication().registerActivityLifecycleCallbacks(activityCallbacks);
    }

    private void registerConfigListener() {
        configListener = () -> {
            if (!configStore.isAskDownloadQuality()) {
                activeBatchOverride = null;
            }
            refreshAudioQualitySettingsVms();
        };
        configStore.addListener(configListener);
    }

    private void handleDownloadTriggerBefore(MethodCall call) {
        if (Boolean.TRUE.equals(reentryBypass.get())) {
            return;
        }
        if (!configStore.isAskDownloadQuality()) {
            return;
        }
        Object[] args = call.getArguments();
        if (args == null || args.length < 5) {
            return;
        }
        if (!(args[0] instanceof Context) || args[1] == null) {
            return;
        }
        boolean ignoreCellularWarning = Boolean.TRUE.equals(args[2]);
        if (ignoreCellularWarning) {
            // Re-invocation from Apple Music's cellular data confirmation dialog: do not double-prompt.
            return;
        }
        Context rawContext = (Context) args[0];
        Activity activity = unwrapActivity(rawContext);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            // Background auto-download (Application context) -> proceed without UI prompt.
            return;
        }

        Object item = args[1];
        ItemSummary summary = readItemSummary(item);
        if (isVideoContentType(summary.contentType)) {
            return;
        }

        // Intercept original download call and show our Apple Music-styled quality picker sheet.
        call.returnResult(null);

        final boolean flag2 = Boolean.TRUE.equals(args[3]);
        final boolean flag3 = Boolean.TRUE.equals(args[4]);
        mainHandler.post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            ExportDialogs.showDownloadQualityPickerDialog(
                activity,
                summary.title,
                summary.artist,
                contentTypeLabel(summary.contentType),
                deviceNativeAtmos,
                configStore,
                (chosenPreset, rememberAsDefault) -> {
                    if (chosenPreset == null) {
                        return;
                    }
                    if (chosenPreset.isOverride()) {
                        configStore.setLastDownloadQuality(chosenPreset);
                    }
                    if (rememberAsDefault) {
                        configStore.setDefaultDownloadQuality(chosenPreset);
                        configStore.setAskDownloadQuality(false);
                    }
                    recordPendingOverride(summary, chosenPreset);
                    if (summary.isContainer && chosenPreset.isOverride()) {
                        coordinator.postUserFeedback(
                            RinhaStrings.feedbackContainerDownloadStarted(chosenPreset.shortLabel(), summary.title)
                        );
                    }
                    resumeDownloadTrigger(rawContext, item, false, flag2, flag3);
                },
                () -> ExportDialogs.showExportSettingsDialog(
                    activity,
                    runtime,
                    configStore,
                    coordinator,
                    deviceNativeAtmos
                )
            );
        });
    }

    private void resumeDownloadTrigger(
        Context context,
        Object item,
        boolean ignoreCellularWarning,
        boolean flag2,
        boolean flag3
    ) {
        reentryBypass.set(Boolean.TRUE);
        try {
            contract.downloadTrigger.invoke(
                null,
                context,
                item,
                ignoreCellularWarning,
                flag2,
                flag3
            );
        } catch (Throwable error) {
            runtime.log("Failed resuming download trigger after quality selection", error);
            coordinator.postUserFeedback(RinhaStrings.feedbackResumeDownloadFailed(error.getMessage()));
        } finally {
            reentryBypass.remove();
        }
    }

    private void handleFetchAssetDataBefore(MethodCall call) {
        try {
            Object[] args = call.getArguments();
            if (args == null || args.length < 3 || args[0] == null) {
                return;
            }
            Object factory = args[0];
            Object downloadItem = args[2];

            String playbackId = "";
            String itemId = "";
            String title = "";
            if (downloadItem != null) {
                playbackId = readPlaybackId(downloadItem);
                itemId = readStringMethod(downloadItem, contract.itemGetId);
                title = readStringMethod(downloadItem, contract.itemGetTitle);
                if (!playbackId.isEmpty() && !title.isEmpty()) {
                    trackTitlesByPlaybackId.put(playbackId, title);
                    trimMapIfLarge(trackTitlesByPlaybackId, 200);
                }
            }

            DownloadQualityPreset effective = resolveEffectivePreset(playbackId, itemId);
            patchAssetFlavorSpec(factory, effective.isOverride());
        } catch (Throwable error) {
            runtime.log("FetchAssetData flavor patch error", error);
        }
    }

    private void patchAssetFlavorSpec(Object factory, boolean forceHls) throws Exception {
        Object mapObj = contract.factorySpecsMap.get(factory);
        if (!(mapObj instanceof Map)) {
            return;
        }
        Map<?, ?> specs = (Map<?, ?>) mapObj;
        for (Object value : specs.values()) {
            if (value == null) {
                continue;
            }
            Field audioFlavorsField = resolveAudioFlavorsField(value);
            if (audioFlavorsField == null) {
                continue;
            }
            String[] current = (String[]) audioFlavorsField.get(value);
            if (!originalAudioFlavorsBySpec.containsKey(value) && current != null) {
                originalAudioFlavorsBySpec.put(value, current.clone());
            }
            if (forceHls) {
                if (current == null || current.length != 1 || !"HLS".equalsIgnoreCase(current[0])) {
                    audioFlavorsField.set(value, HLS_ONLY_FLAVORS);
                }
            } else {
                String[] original = originalAudioFlavorsBySpec.get(value);
                if (original != null) {
                    audioFlavorsField.set(value, original);
                }
            }
            return;
        }
    }

    private Field resolveAudioFlavorsField(Object specObj) {
        Class<?> cls = specObj.getClass();
        List<Field> arrayFields = new ArrayList<>(2);
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String[].class) {
                f.setAccessible(true);
                arrayFields.add(f);
            }
        }
        if (arrayFields.size() < 2) {
            return null;
        }
        for (Field f : arrayFields) {
            try {
                String[] arr = (String[]) f.get(specObj);
                if (arr != null) {
                    for (String s : arr) {
                        if ("HLS".equalsIgnoreCase(s) || "HQ".equalsIgnoreCase(s)) {
                            return f;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return arrayFields.get(1);
    }

    private void bindActiveHlsContext(Object hlsHandler) {
        if (hlsHandler == null) {
            return;
        }
        try {
            Object assetData = contract.hlsAssetDataField.get(hlsHandler);
            if (assetData == null) {
                return;
            }
            String playbackId = contract.assetDataPlaybackId != null
                ? nonNull((String) contract.assetDataPlaybackId.get(assetData))
                : "";
            String itemId = contract.assetDataItemId != null
                ? nonNull((String) contract.assetDataItemId.get(assetData))
                : "";
            String title = !playbackId.isEmpty() ? nonNull(trackTitlesByPlaybackId.get(playbackId)) : "";
            activeHlsContext.set(new ActiveHlsContext(playbackId, itemId, title));
        } catch (Throwable error) {
            runtime.log("Failed binding HLS download context", error);
        }
    }

    private void handleGetQualityCodeBefore(MethodCall call) {
        try {
            ActiveHlsContext ctx = activeHlsContext.get();
            DownloadQualityPreset effective = resolveEffectivePreset(
                ctx != null ? ctx.playbackId : "",
                ctx != null ? ctx.itemId : ""
            );
            if (!effective.isOverride()) {
                return;
            }
            // Return positive quality code (0..4) so LF8/k.k() proceeds directly to LF8/k.g()
            // without falling back to HQ or tripping AudioDeviceCapabilities.isDolbyAtmosAvailable().
            call.returnResult(effective.audioQualityCode);
        } catch (Throwable error) {
            runtime.log("HLS getQualityCode override error", error);
        }
    }

    private void handleSelectVariantBefore(MethodCall call) {
        ActiveHlsContext ctx = activeHlsContext.get();
        activeHlsContext.remove();
        try {
            DownloadQualityPreset effective = resolveEffectivePreset(
                ctx != null ? ctx.playbackId : "",
                ctx != null ? ctx.itemId : ""
            );
            if (!effective.isOverride()) {
                return;
            }
            Object[] args = call.getArguments();
            if (args == null || args.length < 2 || !(args[1] instanceof Map)) {
                return;
            }
            Map<?, ?> variantMap = (Map<?, ?>) args[1];
            if (variantMap.isEmpty()) {
                return;
            }

            List<HlsVariantSelector.VariantCandidate<Object>> candidates = new ArrayList<>(variantMap.size());
            for (Map.Entry<?, ?> entry : variantMap.entrySet()) {
                Object uri = entry.getKey();
                Object hlsFormat = entry.getValue();
                if (uri == null || hlsFormat == null) {
                    continue;
                }
                String groupId = nonNull((String) contract.hlsFormatGetAudioGroupId.invoke(hlsFormat));
                String codecs = nonNull((String) contract.hlsFormatGetCodecs.invoke(hlsFormat));
                int bitrate = ((Number) contract.hlsFormatGetBitrate.invoke(hlsFormat)).intValue();
                int sampleRate = ((Number) contract.hlsFormatGetSampleRate.invoke(hlsFormat)).intValue();
                candidates.add(new HlsVariantSelector.VariantCandidate<>(
                    uri, groupId, codecs, bitrate, sampleRate
                ));
            }

            HlsVariantSelector.SelectionResult<Object> selected = HlsVariantSelector.select(
                effective,
                configStore.getAtmosFallbackQuality(),
                candidates
            );
            if (selected == null || selected.chosen == null) {
                return;
            }

            Object pair = contract.kotlinPairCtor.newInstance(
                selected.chosen.key,
                Integer.valueOf(selected.audioQualityCode)
            );
            call.returnResult(pair);

            String trackName = ctx != null ? ctx.title : "";
            runtime.log(
                "HLS variant selected"
                    + (trackName.isEmpty() ? "" : (" [" + trackName + "]"))
                    + ": requested=" + effective.id
                    + " -> codec=" + selected.chosen.codecs
                    + " sr=" + selected.chosen.sampleRate
                    + " br=" + selected.chosen.bitrate
                    + " code=" + selected.audioQualityCode
                    + (selected.fellBackFromAtmos ? " (atmosFallback)" : ""),
                null
            );

            PendingOverride batch = activeBatchOverride;
            boolean isBatchContainer = batch != null && batch.isContainer && batch.isFresh(BATCH_OVERRIDE_TTL_MS);
            if (selected.fellBackFromAtmos) {
                maybePostThrottledFeedback(RinhaStrings.feedbackAtmosFallback(trackName, selected.actualSummary));
            } else if (selected.fellBackFromLossless) {
                maybePostThrottledFeedback(RinhaStrings.feedbackLosslessFallback(trackName, selected.actualSummary));
            } else if (!isBatchContainer) {
                maybePostThrottledFeedback(RinhaStrings.feedbackDownloadingFormat(trackName, selected.actualSummary));
            }
        } catch (Throwable error) {
            runtime.log("HLS variant selection override error", error);
        }
    }

    private void maybePostThrottledFeedback(String message) {
        long now = System.currentTimeMillis();
        long prev = lastFallbackToastMs.get();
        if (now - prev >= SNACKBAR_THROTTLE_MS && lastFallbackToastMs.compareAndSet(prev, now)) {
            coordinator.postUserFeedback(message);
        }
    }

    private void recordPendingOverride(ItemSummary summary, DownloadQualityPreset preset) {
        long now = System.currentTimeMillis();
        PendingOverride override = new PendingOverride(preset, summary.title, now, summary.isContainer);
        if (!summary.id.isEmpty()) {
            overridesById.put(summary.id, override);
        }
        if (summary.persistentId != 0L) {
            overridesById.put(Long.toString(summary.persistentId), override);
        }
        trimMapIfLarge(overridesById, 120);
        activeBatchOverride = override;
    }

    private DownloadQualityPreset resolveEffectivePreset(String playbackId, String itemId) {
        if (playbackId != null && !playbackId.isEmpty()) {
            PendingOverride hit = overridesById.get(playbackId);
            if (hit != null && hit.isFresh(ITEM_OVERRIDE_TTL_MS)) {
                return hit.preset;
            }
        }
        if (itemId != null && !itemId.isEmpty()) {
            PendingOverride hit = overridesById.get(itemId);
            if (hit != null && hit.isFresh(ITEM_OVERRIDE_TTL_MS)) {
                return hit.preset;
            }
        }
        PendingOverride batch = activeBatchOverride;
        if (batch != null && batch.isFresh(BATCH_OVERRIDE_TTL_MS)) {
            return batch.preset;
        }
        return configStore.getDefaultDownloadQuality();
    }

    @SuppressWarnings("unchecked")
    private Object transformAudioQualitySettings(Object vm, Object originalResult) throws Exception {
        if (vm == null || uiContract == null || !(originalResult instanceof List)) {
            return originalResult;
        }
        activeAudioQualityVms.put(vm, Boolean.TRUE);
        List<?> originalCategories = (List<?>) originalResult;

        List<Object> rows = new ArrayList<>(4);
        boolean leaseFixEnabled = configStore.isForceLeasePlayback();
        String leaseFixSub = leaseFixEnabled
            ? RinhaStrings.toggleLeasePlaybackSubOn()
            : RinhaStrings.toggleLeasePlaybackSubOff();
        if (uiContract.switchCtor != null && uiContract.function1Class != null) {
            rows.add(newUiSwitchRow(
                leaseFixEnabled,
                RinhaStrings.toggleLeasePlaybackTitle(),
                leaseFixSub,
                true,
                newChecked -> {
                    configStore.setForceLeasePlayback(newChecked);
                    refreshAudioQualitySettingsVms();
                }
            ));
        } else {
            rows.add(newUiActionRow(
                RinhaStrings.toggleLeasePlaybackTitle(),
                leaseFixSub,
                true,
                leaseFixEnabled ? RinhaStrings.statusOn() : RinhaStrings.statusOff(),
                () -> {
                    configStore.setForceLeasePlayback(!configStore.isForceLeasePlayback());
                    refreshAudioQualitySettingsVms();
                }
            ));
        }

        boolean askEnabled = configStore.isAskDownloadQuality();
        String askSub = askEnabled
            ? RinhaStrings.askQualitySubOn()
            : RinhaStrings.askQualitySubOff();
        if (uiContract.switchCtor != null && uiContract.function1Class != null) {
            rows.add(newUiSwitchRow(
                askEnabled,
                RinhaStrings.askQualityTitle(),
                askSub,
                true,
                newChecked -> {
                    configStore.setAskDownloadQuality(newChecked);
                    refreshAudioQualitySettingsVms();
                }
            ));
        } else {
            rows.add(newUiActionRow(
                RinhaStrings.askQualityTitle(),
                askSub,
                true,
                askEnabled ? RinhaStrings.statusOn() : RinhaStrings.statusOff(),
                () -> {
                    configStore.setAskDownloadQuality(!configStore.isAskDownloadQuality());
                    refreshAudioQualitySettingsVms();
                }
            ));
        }

        DownloadQualityPreset defaultPreset = configStore.getDefaultDownloadQuality();
        String defaultSub = defaultPreset == DownloadQualityPreset.FOLLOW_APP
            ? RinhaStrings.defaultQualityFollowSub()
            : RinhaStrings.defaultQualityOverrideSub(defaultPreset.description());
        rows.add(newUiActionRow(
            RinhaStrings.defaultQualityTitle(),
            defaultSub,
            true,
            defaultPreset.shortLabel(),
            () -> {
                Activity activity = currentActivity();
                if (activity != null) {
                    ExportDialogs.showDefaultDownloadQualityDialog(
                        activity,
                        deviceNativeAtmos,
                        configStore
                    );
                } else {
                    coordinator.postUserFeedback(RinhaStrings.errOpenSettingsHint());
                }
            }
        ));

        DownloadQualityPreset atmosFallback = configStore.getAtmosFallbackQuality();
        rows.add(newUiActionRow(
            RinhaStrings.atmosFallbackTitle(),
            RinhaStrings.atmosFallbackRowSub(atmosFallback.title()),
            true,
            atmosFallback.shortLabel(),
            () -> {
                DownloadQualityPreset next = atmosFallback.nextAtmosFallback();
                configStore.setAtmosFallbackQuality(next);
                coordinator.postUserFeedback(RinhaStrings.atmosFallbackSwitched(next.title()));
                refreshAudioQualitySettingsVms();
            }
        ));

        String footer = RinhaStrings.atmosNote(deviceNativeAtmos);

        Object pluginCategory = uiContract.categoryCtor.newInstance(
            RinhaStrings.audioQualityCategoryTitle(),
            rows,
            footer,
            CATEGORY_MASK_WITH_FOOTER
        );

        List<Object> merged = new ArrayList<>(originalCategories.size() + 1);
        merged.add(pluginCategory);
        merged.addAll(originalCategories);
        return merged;
    }

    private Object newUiActionRow(
        String title,
        String subtitle,
        boolean enabled,
        String trailingText,
        Runnable onClick
    ) throws Exception {
        Object callback = Proxy.newProxyInstance(
            runtime.getHostClassLoader(),
            new Class<?>[] {uiContract.function0Class},
            new SafeFunction0Handler(uiContract.kotlinUnit, onClick, runtime)
        );
        return uiContract.actionCtor.newInstance(
            title,
            subtitle,
            enabled,
            trailingText,
            null,
            callback,
            ACTION_ROW_MASK_CUSTOM_ENABLED
        );
    }

    private Object newUiSwitchRow(
        boolean checked,
        String title,
        String subtitle,
        boolean enabled,
        BooleanConsumer onCheckedChange
    ) throws Exception {
        Object callback = Proxy.newProxyInstance(
            runtime.getHostClassLoader(),
            new Class<?>[] {uiContract.function1Class},
            new SafeBooleanFunction1Handler(uiContract.kotlinUnit, onCheckedChange, runtime)
        );
        return uiContract.switchCtor.newInstance(
            Boolean.valueOf(checked),
            title,
            subtitle,
            Boolean.valueOf(enabled),
            callback
        );
    }

    private interface BooleanConsumer {
        void accept(boolean value);
    }

    private void refreshAudioQualitySettingsVms() {
        if (uiContract == null || uiContract.vmOnScreenStarted == null) {
            return;
        }
        List<Object> vms;
        synchronized (activeAudioQualityVms) {
            vms = new ArrayList<>(activeAudioQualityVms.keySet());
        }
        if (vms.isEmpty()) {
            return;
        }
        mainHandler.post(() -> {
            for (Object vm : vms) {
                try {
                    uiContract.vmOnScreenStarted.invoke(vm);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private Activity currentActivity() {
        Activity act = resumedActivity.get();
        if (act != null && !act.isFinishing() && !act.isDestroyed()) {
            return act;
        }
        return null;
    }

    private ItemSummary readItemSummary(Object baseContentItem) {
        String id = readStringMethod(baseContentItem, contract.itemGetId);
        String title = readStringMethod(baseContentItem, contract.itemGetTitle);
        String artist = readStringMethod(baseContentItem, contract.itemGetArtistName);
        int contentType = 0;
        long persistentId = 0L;
        try {
            if (contract.itemGetContentType != null) {
                Object val = contract.itemGetContentType.invoke(baseContentItem);
                if (val instanceof Number) {
                    contentType = ((Number) val).intValue();
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (contract.itemGetPersistentId != null) {
                Object val = contract.itemGetPersistentId.invoke(baseContentItem);
                if (val instanceof Number) {
                    persistentId = ((Number) val).longValue();
                }
            }
        } catch (Throwable ignored) {
        }
        boolean isContainer = contentType == TrackEntry.CONTENT_TYPE_ALBUM
            || contentType == TrackEntry.CONTENT_TYPE_ARTIST
            || contentType == TrackEntry.CONTENT_TYPE_PLAYLIST
            || contentType == 11; // curated playlist / collection
        return new ItemSummary(id, persistentId, title, artist, contentType, isContainer);
    }

    private String readPlaybackId(Object downloadItem) {
        if (downloadItem == null) {
            return "";
        }
        try {
            // LH8/b declares long a (persistentId) and long b (playbackId/storeId).
            List<Field> longFields = new ArrayList<>(2);
            for (Field f : downloadItem.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Long.TYPE) {
                    f.setAccessible(true);
                    longFields.add(f);
                }
            }
            if (longFields.size() >= 2) {
                long pid = longFields.get(1).getLong(downloadItem);
                if (pid != 0L) {
                    return Long.toString(pid);
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String readStringMethod(Object obj, Method method) {
        if (obj == null || method == null) {
            return "";
        }
        try {
            Object val = method.invoke(obj);
            return val instanceof String ? ((String) val).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean isVideoContentType(int contentType) {
        return contentType == 2 || contentType == 27 || contentType == 30 || contentType == 36;
    }

    private static String contentTypeLabel(int contentType) {
        if (contentType == TrackEntry.CONTENT_TYPE_SONG) {
            return RinhaStrings.contentTypeSong();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_ALBUM) {
            return RinhaStrings.contentTypeAlbum();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_ARTIST) {
            return RinhaStrings.contentTypeArtist();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_PLAYLIST) {
            return RinhaStrings.contentTypePlaylist();
        }
        return RinhaStrings.contentTypeGeneric();
    }

    private static Activity unwrapActivity(Context context) {
        Context current = context;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            if (current instanceof ContextWrapper) {
                current = ((ContextWrapper) current).getBaseContext();
            } else {
                break;
            }
        }
        return null;
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static void trimMapIfLarge(ConcurrentHashMap<?, ?> map, int maxSize) {
        if (map.size() > maxSize) {
            map.clear();
        }
    }

    private static final class ItemSummary {
        final String id;
        final long persistentId;
        final String title;
        final String artist;
        final int contentType;
        final boolean isContainer;

        ItemSummary(
            String id,
            long persistentId,
            String title,
            String artist,
            int contentType,
            boolean isContainer
        ) {
            this.id = id == null ? "" : id;
            this.persistentId = persistentId;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.contentType = contentType;
            this.isContainer = isContainer;
        }
    }

    private static final class PendingOverride {
        final DownloadQualityPreset preset;
        final String label;
        final long createdAtMs;
        final boolean isContainer;

        PendingOverride(DownloadQualityPreset preset, String label, long createdAtMs, boolean isContainer) {
            this.preset = preset;
            this.label = label == null ? "" : label;
            this.createdAtMs = createdAtMs;
            this.isContainer = isContainer;
        }

        boolean isFresh(long ttlMs) {
            return (System.currentTimeMillis() - createdAtMs) <= ttlMs;
        }
    }

    private static final class ActiveHlsContext {
        final String playbackId;
        final String itemId;
        final String title;

        ActiveHlsContext(String playbackId, String itemId, String title) {
            this.playbackId = playbackId == null ? "" : playbackId;
            this.itemId = itemId == null ? "" : itemId;
            this.title = title == null ? "" : title;
        }
    }

    private static final class SafeFunction0Handler implements InvocationHandler {
        private final Object unit;
        private final Runnable action;
        private final ModuleContext runtime;

        SafeFunction0Handler(Object unit, Runnable action, ModuleContext runtime) {
            this.unit = unit;
            this.action = action;
            this.runtime = runtime;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("invoke".equals(name) && method.getParameterCount() == 0) {
                try {
                    if (action != null) {
                        action.run();
                    }
                } catch (Throwable error) {
                    runtime.log("AudioQualitySettings row action error", error);
                }
                return unit;
            }
            if ("equals".equals(name) && method.getParameterCount() == 1) {
                return proxy == args[0];
            }
            if ("hashCode".equals(name) && method.getParameterCount() == 0) {
                return System.identityHashCode(proxy);
            }
            return unit;
        }
    }

    private static final class SafeBooleanFunction1Handler implements InvocationHandler {
        private final Object unit;
        private final BooleanConsumer action;
        private final ModuleContext runtime;

        SafeBooleanFunction1Handler(Object unit, BooleanConsumer action, ModuleContext runtime) {
            this.unit = unit;
            this.action = action;
            this.runtime = runtime;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("invoke".equals(name) && method.getParameterCount() == 1) {
                try {
                    if (action != null && args != null && args.length == 1 && args[0] instanceof Boolean) {
                        action.accept((Boolean) args[0]);
                    }
                } catch (Throwable error) {
                    runtime.log("AudioQualitySettings switch toggle error", error);
                }
                return unit;
            }
            if ("equals".equals(name) && method.getParameterCount() == 1) {
                return proxy == args[0];
            }
            if ("hashCode".equals(name) && method.getParameterCount() == 0) {
                return System.identityHashCode(proxy);
            }
            return unit;
        }
    }

    /**
     * Structurally resolved reflection contract for Apple Music's download trigger,
     * asset flavor selector, and HLS variant downloader (zero hardcoded obfuscated names).
     */
    private static final class DownloadContract {
        final Method downloadTrigger;
        final Method fetchAssetData;
        final Field factorySpecsMap;
        final Method hlsFetchMasterVariants;
        final Method hlsGetQualityCode;
        final Method hlsSelectVariant;
        final Field hlsAssetDataField;
        final Field assetDataPlaybackId;
        final Field assetDataItemId;
        final Method hlsFormatGetAudioGroupId;
        final Method hlsFormatGetCodecs;
        final Method hlsFormatGetBitrate;
        final Method hlsFormatGetSampleRate;
        final Constructor<?> kotlinPairCtor;
        final Method itemGetId;
        final Method itemGetTitle;
        final Method itemGetArtistName;
        final Method itemGetContentType;
        final Method itemGetPersistentId;

        private DownloadContract(
            Method downloadTrigger,
            Method fetchAssetData,
            Field factorySpecsMap,
            Method hlsFetchMasterVariants,
            Method hlsGetQualityCode,
            Method hlsSelectVariant,
            Field hlsAssetDataField,
            Field assetDataPlaybackId,
            Field assetDataItemId,
            Method hlsFormatGetAudioGroupId,
            Method hlsFormatGetCodecs,
            Method hlsFormatGetBitrate,
            Method hlsFormatGetSampleRate,
            Constructor<?> kotlinPairCtor,
            Method itemGetId,
            Method itemGetTitle,
            Method itemGetArtistName,
            Method itemGetContentType,
            Method itemGetPersistentId
        ) {
            this.downloadTrigger = downloadTrigger;
            this.fetchAssetData = fetchAssetData;
            this.factorySpecsMap = factorySpecsMap;
            this.hlsFetchMasterVariants = hlsFetchMasterVariants;
            this.hlsGetQualityCode = hlsGetQualityCode;
            this.hlsSelectVariant = hlsSelectVariant;
            this.hlsAssetDataField = hlsAssetDataField;
            this.assetDataPlaybackId = assetDataPlaybackId;
            this.assetDataItemId = assetDataItemId;
            this.hlsFormatGetAudioGroupId = hlsFormatGetAudioGroupId;
            this.hlsFormatGetCodecs = hlsFormatGetCodecs;
            this.hlsFormatGetBitrate = hlsFormatGetBitrate;
            this.hlsFormatGetSampleRate = hlsFormatGetSampleRate;
            this.kotlinPairCtor = kotlinPairCtor;
            this.itemGetId = itemGetId;
            this.itemGetTitle = itemGetTitle;
            this.itemGetArtistName = itemGetArtistName;
            this.itemGetContentType = itemGetContentType;
            this.itemGetPersistentId = itemGetPersistentId;
        }

        static DownloadContract resolve(ClassLoader loader) throws Exception {
            Class<?> downloadServiceClass = loader.loadClass(DOWNLOAD_SERVICE_CLASS);
            Class<?> baseItemClass = loader.loadClass(BASE_CONTENT_ITEM_CLASS);
            Class<?> purchaseAssetClass = loader.loadClass(PURCHASE_ASSET_CLASS);
            Class<?> hlsPlaylistDataClass = loader.loadClass(HLS_PLAYLIST_DATA_CLASS);
            Class<?> hlsFormatClass = loader.loadClass(HLS_FORMAT_CLASS);
            Class<?> kotlinPairClass = loader.loadClass("kotlin.Pair");

            // 1. Discover central download trigger in com.apple.android.music.download.controller.*
            Method downloadTrigger = findDownloadTrigger(loader, baseItemClass);

            // 2. Discover DownloadCoordinator (LE8/e) -> DownloadFactory (LF8/b) from DownloadService
            Class<?> coordinatorClass = findCoordinatorClass(downloadServiceClass);
            Class<?> factoryClass = findFactoryClass(coordinatorClass, purchaseAssetClass);

            Field factorySpecsMap = null;
            for (Field f : factoryClass.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    factorySpecsMap = f;
                    break;
                }
            }
            if (factorySpecsMap == null) {
                throw new NoSuchFieldException("DownloadFactory specs Map field not found");
            }

            Method fetchAssetData = null;
            Class<?> assetDataClass = null;
            for (Method m : factoryClass.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 6
                    && m.getParameterTypes()[0] == factoryClass
                    && m.getParameterTypes()[1] == downloadServiceClass) {
                    fetchAssetData = m;
                    fetchAssetData.setAccessible(true);
                }
                if (Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 2
                    && m.getParameterTypes()[1] == purchaseAssetClass
                    && m.getReturnType() == Void.TYPE) {
                    assetDataClass = m.getParameterTypes()[0];
                }
            }
            if (fetchAssetData == null || assetDataClass == null) {
                throw new NoSuchMethodException("DownloadFactory fetchAssetData/applyAsset not found");
            }

            // 3. Discover HlsDownloadHandler (LF8/k) in same package as DownloadFactory
            Class<?> hlsHandlerClass = findHlsHandlerClass(
                loader,
                factoryClass,
                hlsPlaylistDataClass,
                kotlinPairClass
            );

            Method hlsFetchMaster = null;
            Method hlsGetQuality = null;
            Method hlsSelectVariant = null;
            for (Method m : hlsHandlerClass.getDeclaredMethods()) {
                int mods = m.getModifiers();
                if (!Modifier.isStatic(mods)
                    && m.getParameterCount() == 1
                    && m.getParameterTypes()[0] == Uri.class
                    && m.getReturnType() == Map.class) {
                    hlsFetchMaster = m;
                    hlsFetchMaster.setAccessible(true);
                } else if (Modifier.isStatic(mods)
                    && m.getParameterCount() == 0
                    && m.getReturnType() == Integer.TYPE) {
                    hlsGetQuality = m;
                    hlsGetQuality.setAccessible(true);
                } else if (Modifier.isStatic(mods)
                    && m.getParameterCount() == 2
                    && m.getParameterTypes()[0] == Integer.TYPE
                    && m.getParameterTypes()[1] == Map.class
                    && m.getReturnType() == kotlinPairClass) {
                    hlsSelectVariant = m;
                    hlsSelectVariant.setAccessible(true);
                }
            }
            if (hlsFetchMaster == null || hlsGetQuality == null || hlsSelectVariant == null) {
                throw new NoSuchMethodException("HlsDownloadHandler methods not found on " + hlsHandlerClass.getName());
            }

            Field hlsAssetDataField = null;
            for (Field f : hlsHandlerClass.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == assetDataClass) {
                    f.setAccessible(true);
                    hlsAssetDataField = f;
                    break;
                }
            }
            if (hlsAssetDataField == null) {
                throw new NoSuchFieldException("HlsDownloadHandler AssetData field not found");
            }

            // Lz8/a first two String fields are a (playbackId) and b (itemId).
            List<Field> assetStrings = new ArrayList<>();
            for (Field f : assetDataClass.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                    f.setAccessible(true);
                    assetStrings.add(f);
                }
            }
            Field assetPlaybackId = assetStrings.size() >= 1 ? assetStrings.get(0) : null;
            Field assetItemId = assetStrings.size() >= 2 ? assetStrings.get(1) : null;

            Method getAudioGroupId = hlsFormatClass.getMethod("getAudioGroupId");
            Method getCodecs = hlsFormatClass.getMethod("getCodecs");
            Method getBitrate = hlsFormatClass.getMethod("getBitrate");
            Method getSampleRate = hlsFormatClass.getMethod("getSampleRate");
            Constructor<?> pairCtor = kotlinPairClass.getConstructor(Object.class, Object.class);

            Method itemGetId = findOptionalMethod(baseItemClass, "getId");
            Method itemGetTitle = findOptionalMethod(baseItemClass, "getTitle");
            Method itemGetArtistName = findOptionalMethod(baseItemClass, "getArtistName");
            Method itemGetContentType = findOptionalMethod(baseItemClass, "getContentType");
            Method itemGetPersistentId = findOptionalMethod(baseItemClass, "getPersistentId");

            return new DownloadContract(
                downloadTrigger,
                fetchAssetData,
                factorySpecsMap,
                hlsFetchMaster,
                hlsGetQuality,
                hlsSelectVariant,
                hlsAssetDataField,
                assetPlaybackId,
                assetItemId,
                getAudioGroupId,
                getCodecs,
                getBitrate,
                getSampleRate,
                pairCtor,
                itemGetId,
                itemGetTitle,
                itemGetArtistName,
                itemGetContentType,
                itemGetPersistentId
            );
        }

        private static Method findDownloadTrigger(ClassLoader loader, Class<?> baseItemClass)
            throws NoSuchMethodException {
            for (char ch = 'a'; ch <= 'z'; ch++) {
                String candidateName = DOWNLOAD_CONTROLLER_PKG + "." + ch;
                try {
                    Class<?> cls = loader.loadClass(candidateName);
                    for (Method m : cls.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers())
                            && m.getReturnType() == Void.TYPE
                            && m.getParameterCount() == 5) {
                            Class<?>[] p = m.getParameterTypes();
                            if (p[0] == Context.class
                                && p[1] == baseItemClass
                                && p[2] == Boolean.TYPE
                                && p[3] == Boolean.TYPE
                                && p[4] == Boolean.TYPE) {
                                m.setAccessible(true);
                                return m;
                            }
                        }
                    }
                } catch (ClassNotFoundException ignored) {
                }
            }
            throw new NoSuchMethodException("DownloadController trigger method not found");
        }

        private static Class<?> findCoordinatorClass(Class<?> downloadServiceClass) throws NoSuchFieldException {
            for (Field f : downloadServiceClass.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Class<?> ft = f.getType();
                if (ft.isPrimitive() || ft.getName().startsWith("android.") || ft.getName().startsWith("java.")) {
                    continue;
                }
                for (Constructor<?> c : ft.getDeclaredConstructors()) {
                    Class<?>[] params = c.getParameterTypes();
                    if (params.length >= 4 && params[0] == downloadServiceClass) {
                        return ft;
                    }
                }
            }
            throw new NoSuchFieldException("DownloadCoordinator field not found on DownloadService");
        }

        private static Class<?> findFactoryClass(Class<?> coordinatorClass, Class<?> purchaseAssetClass)
            throws NoSuchFieldException {
            for (Field f : coordinatorClass.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Class<?> ft = f.getType();
                if (ft.isPrimitive() || ft.getName().startsWith("android.") || ft.getName().startsWith("java.")) {
                    continue;
                }
                for (Method m : ft.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())
                        && m.getParameterCount() == 2
                        && m.getParameterTypes()[1] == purchaseAssetClass
                        && m.getReturnType() == Void.TYPE) {
                        return ft;
                    }
                }
            }
            throw new NoSuchFieldException("DownloadFactory field not found on DownloadCoordinator");
        }

        private static Class<?> findHlsHandlerClass(
            ClassLoader loader,
            Class<?> factoryClass,
            Class<?> hlsPlaylistDataClass,
            Class<?> kotlinPairClass
        ) throws ClassNotFoundException {
            String factoryName = factoryClass.getName();
            int dot = factoryName.lastIndexOf('.');
            String pkgPrefix = dot > 0 ? factoryName.substring(0, dot + 1) : "";
            for (char ch = 'a'; ch <= 'z'; ch++) {
                String candidateName = pkgPrefix + ch;
                try {
                    Class<?> cls = loader.loadClass(candidateName);
                    boolean hasPlaylistMethod = false;
                    boolean hasSelectMethod = false;
                    for (Method m : cls.getDeclaredMethods()) {
                        if (!Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == Uri.class
                            && m.getReturnType() == hlsPlaylistDataClass) {
                            hasPlaylistMethod = true;
                        }
                        if (Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 2
                            && m.getParameterTypes()[0] == Integer.TYPE
                            && m.getParameterTypes()[1] == Map.class
                            && m.getReturnType() == kotlinPairClass) {
                            hasSelectMethod = true;
                        }
                    }
                    if (hasPlaylistMethod && hasSelectMethod) {
                        return cls;
                    }
                } catch (ClassNotFoundException ignored) {
                }
            }
            throw new ClassNotFoundException("HlsDownloadHandler not found in package " + pkgPrefix);
        }

        private static Method findOptionalMethod(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name);
                m.setAccessible(true);
                return m;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    /**
     * Structurally resolved reflection contract for Apple Music's
     * Settings -> Audio Quality Compose ViewModel (read-only reflection on SettingsViewModel).
     */
    private static final class AudioQualityUiContract {
        final Method getPreferenceItems;
        final Method vmOnScreenStarted;
        final Class<?> function0Class;
        final Class<?> function1Class;
        final Object kotlinUnit;
        final Constructor<?> categoryCtor;
        final Constructor<?> actionCtor;
        final Constructor<?> switchCtor;

        private AudioQualityUiContract(
            Method getPreferenceItems,
            Method vmOnScreenStarted,
            Class<?> function0Class,
            Class<?> function1Class,
            Object kotlinUnit,
            Constructor<?> categoryCtor,
            Constructor<?> actionCtor,
            Constructor<?> switchCtor
        ) {
            this.getPreferenceItems = getPreferenceItems;
            this.vmOnScreenStarted = vmOnScreenStarted;
            this.function0Class = function0Class;
            this.function1Class = function1Class;
            this.kotlinUnit = kotlinUnit;
            this.categoryCtor = categoryCtor;
            this.actionCtor = actionCtor;
            this.switchCtor = switchCtor;
        }

        static AudioQualityUiContract resolve(ClassLoader loader) throws Exception {
            Class<?> vmClass = loader.loadClass(AUDIO_QUALITY_VM_CLASS);
            Class<?> settingsVmClass = loader.loadClass(SETTINGS_VM_CLASS);

            Method getPrefItems = null;
            for (Method m : vmClass.getDeclaredMethods()) {
                if ("getPreferenceItems".equals(m.getName())
                    && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 3
                    && m.getReturnType() == List.class) {
                    getPrefItems = m;
                    getPrefItems.setAccessible(true);
                    break;
                }
            }
            if (getPrefItems == null) {
                throw new NoSuchMethodException("AudioQualitySettingsViewModel.getPreferenceItems not found");
            }

            Method onScreenStarted = null;
            try {
                onScreenStarted = vmClass.getDeclaredMethod("onScreenStarted");
                onScreenStarted.setAccessible(true);
            } catch (NoSuchMethodException ignored) {
            }

            Method getDataCategory = null;
            for (Method m : settingsVmClass.getDeclaredMethods()) {
                if ("getDataCategory".equals(m.getName())
                    && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 1) {
                    getDataCategory = m;
                    break;
                }
            }
            if (getDataCategory == null) {
                throw new NoSuchMethodException("SettingsViewModel.getDataCategory not found");
            }
            Class<?> function0Class = getDataCategory.getParameterTypes()[0];
            Class<?> categoryClass = getDataCategory.getReturnType();

            Class<?> unitClass = loader.loadClass("kotlin.Unit");
            Object kotlinUnit = null;
            for (Field f : unitClass.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == unitClass) {
                    f.setAccessible(true);
                    kotlinUnit = f.get(null);
                    if (kotlinUnit != null) {
                        break;
                    }
                }
            }
            if (kotlinUnit == null) {
                throw new IllegalStateException("kotlin.Unit instance not found");
            }

            Constructor<?> categoryCtor = categoryClass.getDeclaredConstructor(
                String.class, List.class, CharSequence.class, Integer.TYPE
            );
            categoryCtor.setAccessible(true);

            Class<?> modelOuter = categoryClass.getEnclosingClass();
            if (modelOuter == null) {
                throw new IllegalStateException("Category enclosing class missing");
            }
            Constructor<?> actionCtor = null;
            Constructor<?> switchCtor = null;
            Class<?> function1Class = null;
            for (Class<?> nested : modelOuter.getDeclaredClasses()) {
                for (Class<?> rowCandidate : nested.getDeclaredClasses()) {
                    for (Constructor<?> c : rowCandidate.getDeclaredConstructors()) {
                        Class<?>[] p = c.getParameterTypes();
                        if (actionCtor == null
                            && p.length == 7
                            && p[0] == String.class
                            && p[1] == String.class
                            && p[2] == Boolean.TYPE
                            && p[3] == String.class
                            && !p[4].isPrimitive()
                            && p[5] == function0Class
                            && p[6] == Integer.TYPE) {
                            c.setAccessible(true);
                            actionCtor = c;
                        } else if (switchCtor == null
                            && p.length == 5
                            && p[0] == Boolean.TYPE
                            && p[1] == String.class
                            && p[2] == String.class
                            && p[3] == Boolean.TYPE
                            && p[4].isInterface()
                            && isSingleArgInvokeInterface(p[4])) {
                            c.setAccessible(true);
                            switchCtor = c;
                            function1Class = p[4];
                        }
                    }
                }
            }
            if (actionCtor == null) {
                throw new NoSuchMethodException("Settings action row constructor not found");
            }

            return new AudioQualityUiContract(
                getPrefItems,
                onScreenStarted,
                function0Class,
                function1Class,
                kotlinUnit,
                categoryCtor,
                actionCtor,
                switchCtor
            );
        }

        private static boolean isSingleArgInvokeInterface(Class<?> cls) {
            for (Method m : cls.getMethods()) {
                if ("invoke".equals(m.getName()) && m.getParameterCount() == 1) {
                    return true;
                }
            }
            return false;
        }
    }
}
