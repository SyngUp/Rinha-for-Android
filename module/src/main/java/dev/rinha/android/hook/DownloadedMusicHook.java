package dev.rinha.android.hook;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import dev.rinha.android.runtime.HookRegistration;
import dev.rinha.android.runtime.MethodCall;
import dev.rinha.android.runtime.MethodHook;
import dev.rinha.android.runtime.MethodObservation;
import dev.rinha.android.runtime.MethodObserver;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.ScanResult;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Integrates M4A audio export (ALAC Lossless, Hi-Res ALAC, Dolby Atmos, AAC)
 * directly into Apple Music's native Settings -> Downloaded Music
 * (DownloadedMusicFragment) Jetpack Compose screen.
 *
 * Uses structural reflection against Apple Music's unobfuscated fragment and
 * view-model contracts (zero hardcoded obfuscated class/field names) and never
 * hooks SettingsViewModel so it remains 100% conflict-free with AM++.
 */
public final class DownloadedMusicHook implements ModuleFeature {
    private static final String DOWNLOADED_FRAGMENT_CLASS =
        "com.apple.android.music.settings2.fragment.DownloadedMusicFragment";
    private static final String DOWNLOADED_VM_CLASS =
        "com.apple.android.music.settings2.model.DownloadedMusicViewModel";
    private static final String SETTINGS_VM_CLASS =
        "com.apple.android.music.settings2.model.SettingsViewModel";
    private static final String REV_KEY = "__rinha_rev__";

    // Kotlin default-arg masks matching Apple Music's own settings2.model constructors.
    // b$a(title, items, footer, mask): bit0=title default, bit3=footer default.
    private static final int CATEGORY_MASK_WITH_FOOTER = 0x32;
    private static final int CATEGORY_MASK_NO_FOOTER = 0x3A;
    // b$b$b(title, subtitle, enabled, trailingText, artwork, onClick, mask):
    // bit2=subtitle, bit3=enabled, bit4=trailingText, bit5=artwork, bit6=g(false), bit7=h(true), bit8=i(false), bit9=onClick.
    private static final int ACTION_ROW_MASK_CUSTOM_ENABLED = 0x142;

    private final ModuleContext runtime;
    private final ExportCoordinator coordinator;
    private final ModuleConfigStore configStore;

    private final List<HookRegistration> registrations = new ArrayList<>();
    private final Map<Object, WeakReference<Activity>> activeViewModels =
        Collections.synchronizedMap(new WeakHashMap<>());
    private final AtomicLong uiRevision = new AtomicLong(1L);
    private volatile WeakReference<Activity> resumedActivity = new WeakReference<>(null);
    private volatile boolean installed;

    private Application.ActivityLifecycleCallbacks activityCallbacks;
    private ExportCoordinator.StateListener stateListener;
    private Contract contract;
    private volatile ScanResult indexedScanResult;
    private volatile TrackIndex cachedTrackIndex = TrackIndex.EMPTY;

    private static final class TrackIndex {
        static final TrackIndex EMPTY = new TrackIndex(Collections.emptyList());

        final Map<Long, TrackEntry> byItemPid = new HashMap<>();
        final Map<Long, List<TrackEntry>> byAlbumPid = new HashMap<>();
        final Map<Long, List<TrackEntry>> byArtistPid = new HashMap<>();
        final Map<Long, List<TrackEntry>> byPlaylistPid = new HashMap<>();

        TrackIndex(List<TrackEntry> tracks) {
            if (tracks == null || tracks.isEmpty()) {
                return;
            }
            for (TrackEntry track : tracks) {
                if (track == null || track.metadata == null) {
                    continue;
                }
                if (track.metadata.itemPid != 0L) {
                    byItemPid.putIfAbsent(track.metadata.itemPid, track);
                }
                if (track.metadata.albumPid != 0L) {
                    addToBucket(byAlbumPid, track.metadata.albumPid, track);
                }
                long albumArtistPid = track.metadata.albumArtistPid;
                long itemArtistPid = track.metadata.itemArtistPid;
                if (albumArtistPid != 0L) {
                    addToBucket(byArtistPid, albumArtistPid, track);
                }
                if (itemArtistPid != 0L && itemArtistPid != albumArtistPid) {
                    addToBucket(byArtistPid, itemArtistPid, track);
                }
                if (!track.metadata.playlistPids.isEmpty()) {
                    for (Long plPid : track.metadata.playlistPids) {
                        if (plPid != null && plPid != 0L) {
                            addToBucket(byPlaylistPid, plPid, track);
                        }
                    }
                }
            }
        }

        private static void addToBucket(Map<Long, List<TrackEntry>> map, long key, TrackEntry track) {
            List<TrackEntry> list = map.get(key);
            if (list == null) {
                list = new ArrayList<>(4);
                map.put(key, list);
            }
            list.add(track);
        }

        List<TrackEntry> lookup(int contentType, long persistentId) {
            if (persistentId == 0L) {
                return Collections.emptyList();
            }
            List<TrackEntry> found;
            if (contentType == TrackEntry.CONTENT_TYPE_ARTIST) {
                found = byArtistPid.get(persistentId);
            } else if (contentType == TrackEntry.CONTENT_TYPE_ALBUM) {
                found = byAlbumPid.get(persistentId);
            } else if (contentType == TrackEntry.CONTENT_TYPE_PLAYLIST) {
                found = byPlaylistPid.get(persistentId);
            } else {
                TrackEntry single = byItemPid.get(persistentId);
                return single == null ? Collections.emptyList() : Collections.singletonList(single);
            }
            return found == null ? Collections.emptyList() : found;
        }

        TrackEntry lookupFirst(int contentType, long persistentId) {
            if (persistentId == 0L) {
                return null;
            }
            if (contentType != TrackEntry.CONTENT_TYPE_ARTIST
                && contentType != TrackEntry.CONTENT_TYPE_ALBUM
                && contentType != TrackEntry.CONTENT_TYPE_PLAYLIST) {
                return byItemPid.get(persistentId);
            }
            List<TrackEntry> list = lookup(contentType, persistentId);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    private TrackIndex getTrackIndex(ExportCoordinator.Snapshot snap) {
        ScanResult sr = snap == null ? null : snap.scanResult;
        if (sr == null || sr.tracks.isEmpty()) {
            return TrackIndex.EMPTY;
        }
        if (sr == indexedScanResult) {
            return cachedTrackIndex;
        }
        TrackIndex built = new TrackIndex(sr.tracks);
        cachedTrackIndex = built;
        indexedScanResult = sr;
        return built;
    }

    public DownloadedMusicHook(
        ModuleContext runtime,
        ExportCoordinator coordinator,
        ModuleConfigStore configStore
    ) {
        this.runtime = runtime;
        this.coordinator = coordinator;
        this.configStore = configStore;
    }

    @Override
    public String id() {
        return "downloaded-music-exporter";
    }

    @Override
    public String displayName() {
        return RinhaStrings.featureDownloadedMusicName();
    }

    @Override
    public boolean isActive() {
        return installed;
    }

    @Override
    public String statusSummary() {
        return installed ? RinhaStrings.featureDownloadedMusicActive() : RinhaStrings.featureInactive();
    }

    @Override
    public void install(ModuleContext context) {
        install();
    }

    public void install() {
        if (installed) {
            return;
        }
        try {
            this.contract = Contract.resolve(runtime.getHostClassLoader());
            registerActivityTracker();
            registerStateListener();

            // 1. Observe DownloadedMusicFragment.onStart() to bind Activity and refresh cache scan.
            HookRegistration onStartReg = runtime.getHooks().observe(
                contract.fragmentOnStart,
                new MethodObserver() {
                    @Override
                    public void after(MethodObservation observation) {
                        try {
                            handleFragmentStart(observation.getReceiver());
                        } catch (Throwable error) {
                            runtime.log("DownloadedMusicFragment.onStart observer error", error);
                        }
                    }
                }
            );
            registrations.add(onStartReg);

            // 2. Hook DownloadedMusicViewModel.getPreferenceItems(...) to inject native export UI.
            HookRegistration itemsReg = runtime.getHooks().hook(
                contract.getPreferenceItems,
                new MethodHook() {
                    @Override
                    public void after(MethodCall call) {
                        if (call.getThrowable() != null) {
                            return;
                        }
                        try {
                            Object transformed = transformPreferenceItems(
                                call.getReceiver(),
                                call.getArguments(),
                                call.getResult()
                            );
                            if (transformed != null && transformed != call.getResult()) {
                                call.returnResult(transformed);
                            }
                        } catch (Throwable error) {
                            runtime.log("DownloadedMusicViewModel.getPreferenceItems hook error", error);
                        }
                    }
                }
            );
            registrations.add(itemsReg);

            installed = true;
            runtime.log("Installed native DownloadedMusicFragment audio exporter integration", null);
        } catch (Throwable error) {
            uninstall();
            runtime.log("DownloadedMusicFragment integration skipped (unsupported host build)", error);
        }
    }

    public void uninstall() {
        installed = false;
        if (stateListener != null) {
            coordinator.removeListener(stateListener);
            stateListener = null;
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
        activeViewModels.clear();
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

    private void registerStateListener() {
        stateListener = this::triggerComposeRefreshOnAllViewModels;
        coordinator.addListener(stateListener);
    }

    private void handleFragmentStart(Object fragment) throws Exception {
        if (fragment == null) {
            return;
        }
        Object vm = contract.fragmentGetViewModel.invoke(fragment);
        Activity activity = (Activity) contract.fragmentGetActivity.invoke(fragment);
        if (activity != null) {
            resumedActivity = new WeakReference<>(activity);
        }
        if (vm != null) {
            activeViewModels.put(vm, new WeakReference<>(activity));
        }
        coordinator.ensureScannedAsync();
    }

    @SuppressWarnings("unchecked")
    private Object transformPreferenceItems(Object vm, Object[] args, Object originalResult) throws Exception {
        if (vm == null || !(originalResult instanceof List) || args == null || args.length < 1) {
            return originalResult;
        }
        Object uiState = args[0];
        if (uiState == null) {
            return originalResult;
        }

        // Remember this ViewModel so live export updates can recompose it.
        if (!activeViewModels.containsKey(vm)) {
            activeViewModels.put(vm, resumedActivity);
        }

        List<?> originalCategories = (List<?>) originalResult;
        List<?> rawSections = (List<?>) contract.uiStateSections.get(uiState);
        boolean isEditMode = contract.uiStateIsEditMode.getBoolean(uiState);
        Set<String> selectedKeys = (Set<String>) contract.uiStateSelectedKeys.get(uiState);
        if (selectedKeys == null) {
            selectedKeys = Collections.emptySet();
        }

        int pageContentType = contract.vmPageContentType.getInt(vm);
        long pageContentId = contract.vmPageContentId.getLong(vm);
        String pageTitle = (String) contract.vmPageTitle.get(vm);
        boolean isMainPage = pageContentId == 0L || pageContentType == 0;

        ExportCoordinator.Snapshot snap = coordinator.getSnapshot();
        List<TrackEntry> allTracks = snap.tracks();
        TrackIndex trackIndex = getTrackIndex(snap);
        List<TrackEntry> pageTracks = isMainPage
            ? allTracks
            : trackIndex.lookup(pageContentType, pageContentId);

        Object exportCategory = buildExportCategory(
            vm,
            isMainPage,
            pageContentType,
            pageTitle,
            isEditMode,
            selectedKeys,
            snap,
            allTracks,
            pageTracks,
            trackIndex
        );

        List<Object> result = new ArrayList<>(originalCategories.size() + 1);
        result.add(exportCategory);

        // Enrich native categories/rows without mutating Apple Music's original objects.
        for (int s = 0; s < originalCategories.size(); s++) {
            Object origCat = originalCategories.get(s);
            Object rawSection = (rawSections != null && s < rawSections.size()) ? rawSections.get(s) : null;
            if (!isEditMode && rawSection != null) {
                result.add(enrichNativeCategory(vm, origCat, rawSection, snap, trackIndex));
            } else {
                result.add(origCat);
            }
        }
        return result;
    }

    private Object buildExportCategory(
        Object vm,
        boolean isMainPage,
        int pageContentType,
        String pageTitle,
        boolean isEditMode,
        Set<String> selectedKeys,
        ExportCoordinator.Snapshot snap,
        List<TrackEntry> allTracks,
        List<TrackEntry> pageTracks,
        TrackIndex trackIndex
    ) throws Exception {
        List<Object> rows = new ArrayList<>(2);
        String footerText = null;

        if (snap.exporting) {
            String title = snap.cancelling
                ? RinhaStrings.exportingCancellingTitle()
                : RinhaStrings.exportingProgressTitle(snap.currentIndex, snap.totalCount);
            String subtitle = snap.currentTrackLabel.isEmpty()
                ? RinhaStrings.exportingDefaultSubtitle()
                : RinhaStrings.exportingTapToCancel(snap.currentTrackLabel);
            String trailing = snap.cancelling ? RinhaStrings.cancelling() : RinhaStrings.cancel();
            rows.add(newActionRow(
                title,
                subtitle,
                !snap.cancelling,
                trailing,
                null,
                coordinator::cancelExport
            ));
        } else if (isEditMode) {
            List<TrackEntry> selectedTracks = resolveSelectedTracks(vm, selectedKeys, allTracks, trackIndex);
            int selCount = selectedTracks.size();
            int selExported = coordinator.countExported(selectedTracks);
            String title = RinhaStrings.editExportTitle(selCount);
            String subtitle;
            if (selCount == 0) {
                subtitle = RinhaStrings.editExportEmptySub();
            } else if (selExported == selCount) {
                subtitle = RinhaStrings.editExportAllDoneSub(selCount);
            } else {
                subtitle = RinhaStrings.editExportPendingSub(
                    selCount - selExported,
                    selExported,
                    configStore.compactDirectoryLabel()
                );
            }
            final List<TrackEntry> tracksToExport = selectedTracks;
            rows.add(newActionRow(
                title,
                subtitle,
                selCount > 0,
                selCount > 0 ? RinhaStrings.exportVerb() : null,
                null,
                () -> triggerScopedExport(
                    vm,
                    RinhaStrings.scopeSelectedLabel(tracksToExport.size()),
                    tracksToExport,
                    true
                )
            ));
        } else {
            // Normal mode primary export row tailored to current level (All / Artist / Album / Playlist).
            String scopeTitle = buildScopeActionTitle(isMainPage, pageContentType, pageTitle);
            String scopeLabel = buildScopeShortLabel(isMainPage, pageContentType, pageTitle);
            int total = pageTracks.size();
            int exported = coordinator.countExported(pageTracks);
            int pending = Math.max(0, total - exported);

            String subtitle;
            String trailing;
            boolean enabled;
            if (snap.scanning && snap.scanResult == null) {
                subtitle = RinhaStrings.scanningCacheSub();
                trailing = RinhaStrings.scanning();
                enabled = false;
            } else if (total == 0) {
                subtitle = isMainPage
                    ? RinhaStrings.noCacheMainSub()
                    : RinhaStrings.noCachePageSub();
                trailing = RinhaStrings.refresh();
                enabled = true;
            } else if (pending == 0) {
                subtitle = RinhaStrings.allExportedSub(total, configStore.compactDirectoryLabel());
                trailing = RinhaStrings.exportedCheck();
                enabled = true;
            } else {
                String mix = AudioFormatInfo.formatQualityMix(pageTracks);
                subtitle = RinhaStrings.pendingExportSub(
                    pending,
                    exported,
                    total,
                    mix,
                    configStore.compactDirectoryLabel()
                );
                trailing = RinhaStrings.exportVerb();
                enabled = true;
            }

            final List<TrackEntry> tracksToExport = pageTracks;
            rows.add(newActionRow(
                scopeTitle,
                subtitle,
                enabled,
                trailing,
                null,
                () -> {
                    if (tracksToExport.isEmpty()) {
                        coordinator.refreshScanAsync();
                    } else {
                        triggerScopedExport(vm, scopeLabel, tracksToExport, false);
                    }
                }
            ));

            if (isMainPage) {
                String folderMode = configStore.isOrganizeByFolder()
                    ? RinhaStrings.folderModeOrganized()
                    : RinhaStrings.folderModeFlat();
                String overwriteMode = configStore.isOverwriteExisting() ? RinhaStrings.overwriteTag() : "";
                rows.add(newActionRow(
                    RinhaStrings.rowSettingsTitle(),
                    configStore.downloadQualitySummary()
                        + "\n" + configStore.compactDirectoryLabel() + " · " + folderMode + overwriteMode,
                    true,
                    RinhaStrings.configure(),
                    null,
                    () -> openSettingsSheet(vm)
                ));
            }
        }

        if (!snap.lastNotice.isEmpty()) {
            footerText = snap.lastNotice;
        } else if (isMainPage && !isEditMode) {
            footerText = RinhaStrings.exportCategoryFooter();
        }

        return newCategory(RinhaStrings.exportCategoryTitle(), rows, footerText);
    }

    private Object enrichNativeCategory(
        Object vm,
        Object origCat,
        Object rawSection,
        ExportCoordinator.Snapshot snap,
        TrackIndex trackIndex
    ) throws Exception {
        String catTitle = (String) contract.categoryTitle.get(origCat);
        List<?> origRows = (List<?>) contract.categoryItems.get(origCat);
        CharSequence catFooter = (CharSequence) contract.categoryFooter.get(origCat);
        List<?> rawItems = (List<?>) contract.sectionRows.get(rawSection);

        if (origRows == null || rawItems == null || origRows.size() != rawItems.size()) {
            return origCat;
        }

        List<Object> newRows = new ArrayList<>(origRows.size());
        boolean modified = false;

        for (int i = 0; i < origRows.size(); i++) {
            Object origRow = origRows.get(i);
            Object rawItem = rawItems.get(i);
            String key = (String) contract.itemKey.get(rawItem);
            boolean isContainer = contract.itemIsContainer.getBoolean(rawItem);
            boolean isAllDownloads = contract.itemIsAllDownloads.getBoolean(rawItem);

            if (isAllDownloads) {
                newRows.add(origRow);
                continue;
            }

            if (isContainer && contract.actionRowClass.isInstance(origRow)) {
                int childType = contract.itemChildContentType.getInt(rawItem);
                long childId = contract.itemChildContentId.getLong(rawItem);
                List<TrackEntry> matched = trackIndex.lookup(childType, childId);
                if (!matched.isEmpty()) {
                    int exportedCount = coordinator.countExported(matched);
                    String origSub = (String) contract.actionSubtitle.get(origRow);
                    String badge = exportedCount == matched.size()
                        ? RinhaStrings.allExportedCheck()
                        : (exportedCount > 0 ? RinhaStrings.containerExportedPartial(exportedCount, matched.size()) : null);
                    if (badge != null) {
                        String combinedSub = (origSub == null || origSub.isEmpty())
                            ? badge
                            : (origSub + " · " + badge);
                        Object replacement = contract.actionConstructor.newInstance(
                            contract.actionTitle.get(origRow),
                            combinedSub,
                            contract.actionEnabled.getBoolean(origRow),
                            contract.actionTrailing.get(origRow),
                            contract.actionArtwork.get(origRow),
                            contract.actionCallback.get(origRow),
                            ACTION_ROW_MASK_CUSTOM_ENABLED
                        );
                        newRows.add(replacement);
                        modified = true;
                        continue;
                    }
                }
                newRows.add(origRow);
            } else if (!isContainer && contract.checkboxRowClass != null
                && contract.checkboxRowClass.isInstance(origRow)) {
                // Individual song row in normal mode: upgrade static row into 1-tap export row!
                TrackEntry matchedTrack = resolveSingleTrackForKey(key, trackIndex);
                if (matchedTrack != null) {
                    String title = (String) contract.checkboxTitle.get(origRow);
                    String trailingSize = (String) contract.checkboxTrailing.get(origRow);
                    Object existingArtwork = contract.checkboxArtwork.get(origRow);
                    boolean exported = coordinator.isTrackExported(matchedTrack);
                    boolean isCurrentExporting = snap.exporting
                        && matchedTrack.mediaFile.getAbsolutePath().equals(snap.currentMediaPath);

                    String badge = matchedTrack.audioFormat != null
                        ? matchedTrack.audioFormat.compactBadge()
                        : matchedTrack.qualityLabel();
                    String subtitle;
                    if (isCurrentExporting) {
                        subtitle = badge + " · " + RinhaStrings.songExportingSuffix();
                    } else if (exported) {
                        subtitle = badge + " · " + RinhaStrings.exportedCheck();
                    } else {
                        subtitle = badge + " · " + RinhaStrings.songTapToExportSuffix();
                    }

                    final TrackEntry trackFinal = matchedTrack;
                    final boolean exportedFinal = exported;
                    Object clickableSongRow = newActionRow(
                        title,
                        subtitle,
                        !snap.exporting || isCurrentExporting,
                        trailingSize,
                        existingArtwork,
                        () -> handleSongRowClick(vm, trackFinal, exportedFinal)
                    );
                    newRows.add(clickableSongRow);
                    modified = true;
                    continue;
                }
                newRows.add(origRow);
            } else {
                newRows.add(origRow);
            }
        }

        if (!modified) {
            return origCat;
        }
        return newCategory(catTitle, newRows, catFooter);
    }

    private void handleSongRowClick(Object vm, TrackEntry track, boolean alreadyExported) {
        if (coordinator.getSnapshot().exporting) {
            return;
        }
        Activity activity = resolveActivity(vm);
        if (alreadyExported && activity != null) {
            ExportDialogs.showTrackDetailDialog(activity, track, coordinator);
        } else {
            coordinator.exportTracksAsync(
                Collections.singletonList(track),
                track.shortTitle(),
                false,
                null
            );
        }
    }

    private void triggerScopedExport(
        Object vm,
        String scopeLabel,
        List<TrackEntry> tracks,
        boolean exitEditModeOnFinish
    ) {
        if (tracks == null || tracks.isEmpty()) {
            coordinator.postUserFeedback(RinhaStrings.errNoMatchedCache());
            return;
        }
        Runnable onFinish = exitEditModeOnFinish ? () -> exitEditModeSafely(vm) : null;
        int already = coordinator.countExported(tracks);
        if (already == tracks.size() && !configStore.isOverwriteExisting()) {
            Activity activity = resolveActivity(vm);
            if (activity != null) {
                ExportDialogs.showAlreadyExportedConfirmDialog(
                    activity,
                    scopeLabel,
                    tracks.size(),
                    configStore.compactDirectoryLabel(),
                    () -> coordinator.exportTracksAsync(tracks, scopeLabel, true, onFinish)
                );
                return;
            }
        }
        coordinator.exportTracksAsync(tracks, scopeLabel, false, onFinish);
    }

    private void openSettingsSheet(Object vm) {
        Activity activity = resolveActivity(vm);
        if (activity == null) {
            coordinator.postUserFeedback(RinhaStrings.errOpenSettingsHint());
            return;
        }
        boolean nativeAtmos = DownloadQualityHook.probeNativeAtmosSupport(runtime.getHostClassLoader());
        ExportDialogs.showExportSettingsDialog(activity, runtime, configStore, coordinator, nativeAtmos);
    }

    private void exitEditModeSafely(Object vm) {
        if (vm == null || contract.vmSetEditMode == null) {
            return;
        }
        try {
            contract.vmSetEditMode.invoke(vm, Boolean.FALSE);
        } catch (Throwable ignored) {
        }
    }

    private Activity resolveActivity(Object vm) {
        if (vm != null) {
            WeakReference<Activity> ref = activeViewModels.get(vm);
            Activity candidate = ref != null ? ref.get() : null;
            if (candidate != null && !candidate.isFinishing() && !candidate.isDestroyed()) {
                return candidate;
            }
        }
        Activity fallback = resumedActivity.get();
        if (fallback != null && !fallback.isFinishing() && !fallback.isDestroyed()) {
            return fallback;
        }
        return null;
    }

    private void triggerComposeRefreshOnAllViewModels() {
        if (!installed || contract == null) {
            return;
        }
        List<Object> vms;
        synchronized (activeViewModels) {
            vms = new ArrayList<>(activeViewModels.keySet());
        }
        String rev = Long.toString(uiRevision.incrementAndGet());
        for (Object vm : vms) {
            bumpArtworkUrlsFlow(vm, rev);
        }
    }

    @SuppressWarnings("unchecked")
    private void bumpArtworkUrlsFlow(Object vm, String rev) {
        try {
            Object flow = contract.vmArtworkUrlsFlow.get(vm);
            if (flow == null) {
                return;
            }
            for (int attempt = 0; attempt < 4; attempt++) {
                Object current = contract.stateFlowGetValue.invoke(flow);
                Map<Object, Object> next = new HashMap<>();
                if (current instanceof Map) {
                    next.putAll((Map<?, ?>) current);
                }
                next.put(REV_KEY, rev);
                Boolean swapped = (Boolean) contract.stateFlowCompareAndSet.invoke(flow, current, next);
                if (Boolean.TRUE.equals(swapped)) {
                    return;
                }
            }
        } catch (Throwable error) {
            runtime.log("Compose recomposition bump failed", error);
        }
    }

    private List<TrackEntry> resolveSelectedTracks(
        Object vm,
        Set<String> selectedKeys,
        List<TrackEntry> allTracks,
        TrackIndex trackIndex
    ) {
        if (selectedKeys == null || selectedKeys.isEmpty() || allTracks.isEmpty()) {
            return Collections.emptyList();
        }
        if (selectedKeys.contains(contract.allDownloadsKey)) {
            return allTracks;
        }
        Map<String, TrackEntry> dedup = new LinkedHashMap<>();
        for (String key : selectedKeys) {
            if (key == null) {
                continue;
            }
            ParsedKey parsed = parseKey(key);
            if (parsed != null) {
                for (TrackEntry track : trackIndex.lookup(parsed.contentType, parsed.persistentId)) {
                    dedup.put(track.mediaFile.getAbsolutePath(), track);
                }
            }
        }
        return new ArrayList<>(dedup.values());
    }

    private TrackEntry resolveSingleTrackForKey(String key, TrackIndex trackIndex) {
        if (key == null) {
            return null;
        }
        ParsedKey parsed = parseKey(key);
        if (parsed != null) {
            return trackIndex.lookupFirst(parsed.contentType, parsed.persistentId);
        }
        return null;
    }

    private static String buildScopeActionTitle(boolean isMainPage, int contentType, String pageTitle) {
        if (isMainPage) {
            return RinhaStrings.scopeActionAll();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_ARTIST) {
            return RinhaStrings.scopeActionArtist(pageTitle);
        }
        if (contentType == TrackEntry.CONTENT_TYPE_ALBUM) {
            return RinhaStrings.scopeActionAlbum();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_PLAYLIST) {
            return RinhaStrings.scopeActionPlaylist();
        }
        return RinhaStrings.scopeActionPage();
    }

    private static String buildScopeShortLabel(boolean isMainPage, int contentType, String pageTitle) {
        if (isMainPage) {
            return RinhaStrings.scopeShortAll();
        }
        if (pageTitle != null && !pageTitle.trim().isEmpty()) {
            return pageTitle.trim();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_ARTIST) {
            return RinhaStrings.scopeShortArtist();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_ALBUM) {
            return RinhaStrings.scopeShortAlbum();
        }
        if (contentType == TrackEntry.CONTENT_TYPE_PLAYLIST) {
            return RinhaStrings.scopeShortPlaylist();
        }
        return RinhaStrings.scopeShortPage();
    }

    private Object newCategory(String title, List<Object> items, CharSequence footer) throws Exception {
        String safeTitle = title == null ? "" : title;
        int mask = footer != null ? CATEGORY_MASK_WITH_FOOTER : CATEGORY_MASK_NO_FOOTER;
        return contract.categoryConstructor.newInstance(safeTitle, items, footer, mask);
    }

    private Object newActionRow(
        String title,
        String subtitle,
        boolean enabled,
        String trailingText,
        Object artwork,
        Runnable onClick
    ) throws Exception {
        Object callback = Proxy.newProxyInstance(
            runtime.getHostClassLoader(),
            new Class<?>[] {contract.function0Class},
            new SafeFunction0Handler(contract.kotlinUnit, onClick, runtime)
        );
        return contract.actionConstructor.newInstance(
            title == null ? "" : title,
            subtitle,
            enabled,
            trailingText,
            artwork,
            callback,
            ACTION_ROW_MASK_CUSTOM_ENABLED
        );
    }

    private static ParsedKey parseKey(String key) {
        int colon = key.indexOf(':');
        if (colon <= 0 || colon >= key.length() - 1) {
            return null;
        }
        try {
            int type = Integer.parseInt(key.substring(0, colon));
            long pid = Long.parseLong(key.substring(colon + 1));
            return new ParsedKey(type, pid);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static final class ParsedKey {
        final int contentType;
        final long persistentId;

        ParsedKey(int contentType, long persistentId) {
            this.contentType = contentType;
            this.persistentId = persistentId;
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
                    runtime.log("Native row click handler failed", error);
                }
                return unit;
            }
            if ("equals".equals(name) && method.getParameterCount() == 1) {
                return proxy == args[0];
            }
            if ("hashCode".equals(name) && method.getParameterCount() == 0) {
                return System.identityHashCode(proxy);
            }
            if ("toString".equals(name) && method.getParameterCount() == 0) {
                return "rinha_downloaded_music_action";
            }
            return unit;
        }
    }

    /**
     * Structurally resolved reflection contract for Apple Music's settings2
     * DownloadedMusicFragment & DownloadedMusicViewModel.
     */
    private static final class Contract {
        final Method fragmentOnStart;
        final Method fragmentGetViewModel;
        final Method fragmentGetActivity;

        final Method getPreferenceItems;
        final Method vmSetEditMode;
        final Field vmArtworkUrlsFlow;
        final Field vmPageContentId;
        final Field vmPageContentType;
        final Field vmPageTitle;
        final String allDownloadsKey;

        final Method stateFlowGetValue;
        final Method stateFlowCompareAndSet;

        final Field uiStateSections;
        final Field uiStateIsEditMode;
        final Field uiStateSelectedKeys;

        final Field sectionRows;

        final Field itemKey;
        final Field itemIsContainer;
        final Field itemIsAllDownloads;
        final Field itemChildContentType;
        final Field itemChildContentId;

        final Class<?> function0Class;
        final Object kotlinUnit;

        final Constructor<?> categoryConstructor;
        final Field categoryTitle;
        final Field categoryItems;
        final Field categoryFooter;

        final Class<?> actionRowClass;
        final Constructor<?> actionConstructor;
        final Field actionTitle;
        final Field actionSubtitle;
        final Field actionEnabled;
        final Field actionTrailing;
        final Field actionArtwork;
        final Field actionCallback;

        final Class<?> checkboxRowClass;
        final Field checkboxTitle;
        final Field checkboxTrailing;
        final Field checkboxArtwork;

        private Contract(
            Method fragmentOnStart,
            Method fragmentGetViewModel,
            Method fragmentGetActivity,
            Method getPreferenceItems,
            Method vmSetEditMode,
            Field vmArtworkUrlsFlow,
            Field vmPageContentId,
            Field vmPageContentType,
            Field vmPageTitle,
            String allDownloadsKey,
            Method stateFlowGetValue,
            Method stateFlowCompareAndSet,
            Field uiStateSections,
            Field uiStateIsEditMode,
            Field uiStateSelectedKeys,
            Field sectionRows,
            Field itemKey,
            Field itemIsContainer,
            Field itemIsAllDownloads,
            Field itemChildContentType,
            Field itemChildContentId,
            Class<?> function0Class,
            Object kotlinUnit,
            Constructor<?> categoryConstructor,
            Field categoryTitle,
            Field categoryItems,
            Field categoryFooter,
            Class<?> actionRowClass,
            Constructor<?> actionConstructor,
            Field actionTitle,
            Field actionSubtitle,
            Field actionEnabled,
            Field actionTrailing,
            Field actionArtwork,
            Field actionCallback,
            Class<?> checkboxRowClass,
            Field checkboxTitle,
            Field checkboxTrailing,
            Field checkboxArtwork
        ) {
            this.fragmentOnStart = fragmentOnStart;
            this.fragmentGetViewModel = fragmentGetViewModel;
            this.fragmentGetActivity = fragmentGetActivity;
            this.getPreferenceItems = getPreferenceItems;
            this.vmSetEditMode = vmSetEditMode;
            this.vmArtworkUrlsFlow = vmArtworkUrlsFlow;
            this.vmPageContentId = vmPageContentId;
            this.vmPageContentType = vmPageContentType;
            this.vmPageTitle = vmPageTitle;
            this.allDownloadsKey = allDownloadsKey;
            this.stateFlowGetValue = stateFlowGetValue;
            this.stateFlowCompareAndSet = stateFlowCompareAndSet;
            this.uiStateSections = uiStateSections;
            this.uiStateIsEditMode = uiStateIsEditMode;
            this.uiStateSelectedKeys = uiStateSelectedKeys;
            this.sectionRows = sectionRows;
            this.itemKey = itemKey;
            this.itemIsContainer = itemIsContainer;
            this.itemIsAllDownloads = itemIsAllDownloads;
            this.itemChildContentType = itemChildContentType;
            this.itemChildContentId = itemChildContentId;
            this.function0Class = function0Class;
            this.kotlinUnit = kotlinUnit;
            this.categoryConstructor = categoryConstructor;
            this.categoryTitle = categoryTitle;
            this.categoryItems = categoryItems;
            this.categoryFooter = categoryFooter;
            this.actionRowClass = actionRowClass;
            this.actionConstructor = actionConstructor;
            this.actionTitle = actionTitle;
            this.actionSubtitle = actionSubtitle;
            this.actionEnabled = actionEnabled;
            this.actionTrailing = actionTrailing;
            this.actionArtwork = actionArtwork;
            this.actionCallback = actionCallback;
            this.checkboxRowClass = checkboxRowClass;
            this.checkboxTitle = checkboxTitle;
            this.checkboxTrailing = checkboxTrailing;
            this.checkboxArtwork = checkboxArtwork;
        }

        static Contract resolve(ClassLoader loader) throws Exception {
            Class<?> fragClass = loader.loadClass(DOWNLOADED_FRAGMENT_CLASS);
            Class<?> vmClass = loader.loadClass(DOWNLOADED_VM_CLASS);
            Class<?> settingsVmClass = loader.loadClass(SETTINGS_VM_CLASS);

            Method fragOnStart = fragClass.getDeclaredMethod("onStart");
            fragOnStart.setAccessible(true);

            Method fragGetVm = null;
            for (Method m : fragClass.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 0
                    && m.getReturnType() == vmClass) {
                    fragGetVm = m;
                    fragGetVm.setAccessible(true);
                    break;
                }
            }
            if (fragGetVm == null) {
                throw new NoSuchMethodException("DownloadedMusicFragment ViewModel getter not found");
            }
            Method fragGetActivity = findInheritedMethod(fragClass, "getActivity");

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
                throw new NoSuchMethodException("DownloadedMusicViewModel.getPreferenceItems not found");
            }

            Method setEditMode = null;
            try {
                setEditMode = vmClass.getDeclaredMethod("setEditMode", Boolean.TYPE);
                setEditMode.setAccessible(true);
            } catch (NoSuchMethodException ignored) {
            }

            Field artworkUrlsFlow = declaredField(vmClass, "_artworkUrls");
            Field pageContentId = declaredField(vmClass, "pageContentId");
            Field pageContentType = declaredField(vmClass, "pageContentType");
            Field pageTitle = declaredField(vmClass, "pageTitle");

            String allDownloadsKey = "all_downloads";
            try {
                Field allKeyField = declaredField(vmClass, "ALL_DOWNLOADS_KEY");
                Object val = allKeyField.get(null);
                if (val instanceof String && !((String) val).isEmpty()) {
                    allDownloadsKey = (String) val;
                }
            } catch (Throwable ignored) {
            }

            Class<?> flowType = artworkUrlsFlow.getType();
            Method flowGetValue = flowType.getMethod("getValue");
            Method flowCompareAndSet = flowType.getMethod("compareAndSet", Object.class, Object.class);

            // UiState class = 1st parameter of getPreferenceItems
            Class<?> uiStateClass = getPrefItems.getParameterTypes()[0];
            Field uiSections = firstFieldOfType(uiStateClass, List.class);
            Field uiSelectedKeys = firstFieldOfType(uiStateClass, Set.class);
            Field uiIsEditMode = firstFieldOfType(uiStateClass, Boolean.TYPE);

            // Section & DownloadedItem classes via toRow + Section class scan
            Method toRow = null;
            for (Method m : vmClass.getDeclaredMethods()) {
                if ("toRow".equals(m.getName()) && m.getParameterCount() == 2) {
                    toRow = m;
                    break;
                }
            }
            if (toRow == null) {
                throw new NoSuchMethodException("DownloadedMusicViewModel.toRow not found");
            }
            Class<?> itemClass = toRow.getReturnType();
            List<Field> itemStringFields = fieldsOfType(itemClass, String.class);
            List<Field> itemBoolFields = fieldsOfType(itemClass, Boolean.TYPE);
            List<Field> itemIntFields = fieldsOfType(itemClass, Integer.TYPE);
            Field itemLongField = firstFieldOfType(itemClass, Long.TYPE);
            Field itemKey = itemStringFields.get(0);
            Field itemIsContainer = itemBoolFields.get(0);
            Field itemIsAllDownloads = itemBoolFields.get(1);
            Field itemChildContentType = itemIntFields.get(1);
            Field itemChildContentId = itemLongField;

            // Artwork class is the non-String, non-primitive field on DownloadedItem
            Class<?> artworkClass = null;
            for (Field f : itemClass.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())
                    && !f.getType().isPrimitive()
                    && f.getType() != String.class) {
                    artworkClass = f.getType();
                    break;
                }
            }
            if (artworkClass == null) {
                throw new NoSuchFieldException("Artwork field not found on DownloadedItem");
            }

            // Section class: inner class of DownloadedMusicViewModel with exactly (String, List) instance fields
            Field sectionRows = null;
            for (Class<?> inner : vmClass.getDeclaredClasses()) {
                List<Field> inst = instanceFields(inner);
                if (inst.size() == 2 && inst.get(0).getType() == String.class && inst.get(1).getType() == List.class) {
                    sectionRows = inst.get(1);
                    sectionRows.setAccessible(true);
                    break;
                }
            }
            if (sectionRows == null) {
                throw new NoSuchFieldException("Section rows field not found");
            }

            // Function0 and Category class from SettingsViewModel.getDataCategory(Function0) -> Category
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
            Class<?> function1Class = getPrefItems.getParameterTypes()[2];

            // kotlin.Unit singleton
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
            Field categoryTitle = firstFieldOfType(categoryClass, String.class);
            Field categoryItems = firstFieldOfType(categoryClass, List.class);
            Field categoryFooter = firstFieldOfType(categoryClass, CharSequence.class);

            // Discover ActionRow (b$b$b) and CheckboxRow (b$b$c) among sibling nested classes of Category's parent
            Class<?> modelOuter = categoryClass.getEnclosingClass();
            if (modelOuter == null) {
                throw new IllegalStateException("Category enclosing class missing");
            }

            Class<?> actionRowClass = null;
            Constructor<?> actionCtor = null;
            Class<?> checkboxRowClass = null;

            for (Class<?> nested : modelOuter.getDeclaredClasses()) {
                for (Class<?> rowCandidate : nested.getDeclaredClasses()) {
                    if (actionCtor == null) {
                        try {
                            Constructor<?> c = rowCandidate.getDeclaredConstructor(
                                String.class,
                                String.class,
                                Boolean.TYPE,
                                String.class,
                                artworkClass,
                                function0Class,
                                Integer.TYPE
                            );
                            c.setAccessible(true);
                            actionRowClass = rowCandidate;
                            actionCtor = c;
                        } catch (NoSuchMethodException ignored) {
                        }
                    }
                    if (checkboxRowClass == null) {
                        try {
                            rowCandidate.getDeclaredConstructor(
                                String.class,
                                String.class,
                                String.class,
                                artworkClass,
                                Boolean.TYPE,
                                Boolean.TYPE,
                                function1Class,
                                Integer.TYPE
                            );
                            checkboxRowClass = rowCandidate;
                        } catch (NoSuchMethodException ignored) {
                        }
                    }
                }
            }

            if (actionRowClass == null || actionCtor == null) {
                throw new NoSuchMethodException("Settings action row constructor not found");
            }

            List<Field> actionStrings = fieldsOfType(actionRowClass, String.class);
            Field actionTitle = actionStrings.get(0);
            Field actionSubtitle = actionStrings.get(1);
            Field actionTrailing = actionStrings.get(2);
            Field actionEnabled = firstFieldOfType(actionRowClass, Boolean.TYPE);
            Field actionArtwork = firstFieldOfType(actionRowClass, artworkClass);
            Field actionCallback = firstFieldOfType(actionRowClass, function0Class);

            Field checkboxTitle = null;
            Field checkboxTrailing = null;
            Field checkboxArtwork = null;
            if (checkboxRowClass != null) {
                List<Field> cbStrings = fieldsOfType(checkboxRowClass, String.class);
                checkboxTitle = cbStrings.get(0);
                checkboxTrailing = cbStrings.get(2);
                checkboxArtwork = firstFieldOfType(checkboxRowClass, artworkClass);
            }

            return new Contract(
                fragOnStart,
                fragGetVm,
                fragGetActivity,
                getPrefItems,
                setEditMode,
                artworkUrlsFlow,
                pageContentId,
                pageContentType,
                pageTitle,
                allDownloadsKey,
                flowGetValue,
                flowCompareAndSet,
                uiSections,
                uiIsEditMode,
                uiSelectedKeys,
                sectionRows,
                itemKey,
                itemIsContainer,
                itemIsAllDownloads,
                itemChildContentType,
                itemChildContentId,
                function0Class,
                kotlinUnit,
                categoryCtor,
                categoryTitle,
                categoryItems,
                categoryFooter,
                actionRowClass,
                actionCtor,
                actionTitle,
                actionSubtitle,
                actionEnabled,
                actionTrailing,
                actionArtwork,
                actionCallback,
                checkboxRowClass,
                checkboxTitle,
                checkboxTrailing,
                checkboxArtwork
            );
        }

        private static Field declaredField(Class<?> cls, String name) throws NoSuchFieldException {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        }

        private static Method findInheritedMethod(Class<?> cls, String name, Class<?>... params)
            throws NoSuchMethodException {
            Class<?> current = cls;
            while (current != null) {
                try {
                    Method m = current.getDeclaredMethod(name, params);
                    m.setAccessible(true);
                    return m;
                } catch (NoSuchMethodException ignored) {
                    current = current.getSuperclass();
                }
            }
            throw new NoSuchMethodException(cls.getName() + "#" + name);
        }

        private static List<Field> instanceFields(Class<?> cls) {
            List<Field> out = new ArrayList<>();
            for (Field f : cls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
            return out;
        }

        private static List<Field> fieldsOfType(Class<?> cls, Class<?> type) throws NoSuchFieldException {
            List<Field> out = new ArrayList<>();
            for (Field f : cls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == type) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
            if (out.isEmpty()) {
                throw new NoSuchFieldException("No field of type " + type.getName() + " on " + cls.getName());
            }
            return out;
        }

        private static Field firstFieldOfType(Class<?> cls, Class<?> type) throws NoSuchFieldException {
            return fieldsOfType(cls, type).get(0);
        }
    }
}
