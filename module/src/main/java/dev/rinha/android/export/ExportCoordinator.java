package dev.rinha.android.export;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.lyrics.LyricsResolver;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.ScanResult;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.storage.AppleMusicScanner;
import dev.rinha.android.storage.ModuleConfigStore;
import dev.rinha.android.storage.TrackExporter;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Shared runtime coordinator for scanning Apple Music HLS cache and running
 * M4A audio exports (ALAC / Dolby Atmos / AAC) from both native
 * DownloadedMusicFragment and AM++ settings.
 */
public final class ExportCoordinator {
    public interface StateListener {
        void onStateChanged();
    }

    public static final class Snapshot {
        public final ScanResult scanResult;
        public final boolean scanning;
        public final boolean exporting;
        public final boolean cancelling;
        public final String scopeLabel;
        public final int currentIndex;
        public final int totalCount;
        public final String currentTrackLabel;
        public final String currentMediaPath;
        public final String lastNotice;
        public final boolean lastNoticeIsError;

        Snapshot(
            ScanResult scanResult,
            boolean scanning,
            boolean exporting,
            boolean cancelling,
            String scopeLabel,
            int currentIndex,
            int totalCount,
            String currentTrackLabel,
            String currentMediaPath,
            String lastNotice,
            boolean lastNoticeIsError
        ) {
            this.scanResult = scanResult;
            this.scanning = scanning;
            this.exporting = exporting;
            this.cancelling = cancelling;
            this.scopeLabel = scopeLabel == null ? "" : scopeLabel;
            this.currentIndex = currentIndex;
            this.totalCount = totalCount;
            this.currentTrackLabel = currentTrackLabel == null ? "" : currentTrackLabel;
            this.currentMediaPath = currentMediaPath == null ? "" : currentMediaPath;
            this.lastNotice = lastNotice == null ? "" : lastNotice;
            this.lastNoticeIsError = lastNoticeIsError;
        }

        public List<TrackEntry> tracks() {
            return scanResult == null ? Collections.emptyList() : scanResult.tracks;
        }
    }

    private final ModuleContext runtime;
    private final ExecutorService worker;
    private final ModuleConfigStore configStore;
    private final AppleMusicScanner scanner;
    private final TrackExporter exporter;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<StateListener> listeners = new CopyOnWriteArrayList<>();

    private static final long PROGRESS_NOTIFY_INTERVAL_MS = 220L;

    private final AtomicBoolean activeCancelFlag = new AtomicBoolean(false);
    private final AtomicBoolean throttledNotifyScheduled = new AtomicBoolean(false);
    private volatile long lastNotifyTimestampMs = 0L;
    private volatile Snapshot snapshot = new Snapshot(null, false, false, false, "", 0, 0, "", "", "", false);
    private volatile ConcurrentHashMap<String, Long> exportedSizesByMediaPath = new ConcurrentHashMap<>();
    private volatile boolean exportedIndexReady = false;
    private volatile long lastScanTimestampMs = 0L;

    private final Runnable dispatchListenersTask = this::dispatchListeners;

    private void dispatchListeners() {
        throttledNotifyScheduled.set(false);
        lastNotifyTimestampMs = SystemClock.uptimeMillis();
        for (StateListener listener : listeners) {
            try {
                listener.onStateChanged();
            } catch (Throwable error) {
                runtime.log("StateListener error", error);
            }
        }
    }

    // Optional Apple Music native SnackBar bridge (best-effort reflection, Toast fallback).
    private volatile boolean snackBarChecked;
    private volatile Method eventBusGetDefault;
    private volatile Method eventBusPost;
    private volatile Constructor<?> snackBarEventCtor;

    private final Runnable configChangeListener = () -> {
        refreshExportedIndexAsync();
        notifyListeners();
    };

    public ExportCoordinator(
        ModuleContext runtime,
        ExecutorService worker,
        ModuleConfigStore configStore,
        AppleMusicScanner scanner,
        TrackExporter exporter
    ) {
        this.runtime = runtime;
        this.worker = worker;
        this.configStore = configStore;
        this.scanner = scanner;
        this.exporter = exporter;
        this.configStore.addListener(configChangeListener);
    }

    public void close() {
        configStore.removeListener(configChangeListener);
        activeCancelFlag.set(true);
        listeners.clear();
    }

    public ModuleConfigStore getConfigStore() {
        return configStore;
    }

    public Snapshot getSnapshot() {
        return snapshot;
    }

    public void addListener(StateListener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(StateListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public void ensureScannedAsync() {
        Snapshot current = snapshot;
        long ageMs = System.currentTimeMillis() - lastScanTimestampMs;
        if (current.scanning || current.exporting) {
            return;
        }
        if (current.scanResult != null && ageMs < 4000L) {
            return;
        }
        refreshScanAsync();
    }

    public void refreshScanAsync() {
        Snapshot current = snapshot;
        if (current.scanning || current.exporting) {
            return;
        }
        snapshot = new Snapshot(
            current.scanResult,
            true,
            false,
            false,
            "",
            0,
            0,
            "",
            "",
            current.lastNotice,
            current.lastNoticeIsError
        );
        notifyListeners();

        worker.execute(() -> {
            try {
                ScanResult result = scanner.scan();
                lastScanTimestampMs = System.currentTimeMillis();
                exportedSizesByMediaPath = new ConcurrentHashMap<>(exporter.snapshotExportedSizes(
                    result.tracks,
                    new File(configStore.getOutputDirectory()),
                    configStore.isOrganizeByFolder()
                ));
                exportedIndexReady = true;
                Snapshot now = snapshot;
                snapshot = new Snapshot(
                    result,
                    false,
                    now.exporting,
                    now.cancelling,
                    now.scopeLabel,
                    now.currentIndex,
                    now.totalCount,
                    now.currentTrackLabel,
                    now.currentMediaPath,
                    now.lastNotice,
                    now.lastNoticeIsError
                );
            } catch (Throwable error) {
                runtime.log("Async cache scan failed", error);
                Snapshot now = snapshot;
                snapshot = new Snapshot(
                    now.scanResult,
                    false,
                    false,
                    false,
                    "",
                    0,
                    0,
                    "",
                    "",
                    "扫描失败: " + error.getMessage(),
                    true
                );
            }
            notifyListeners();
        });
    }

    public boolean exportTracksAsync(
        List<TrackEntry> tracks,
        String scopeLabel,
        boolean forceOverwrite,
        Runnable onFinished
    ) {
        Snapshot current = snapshot;
        if (current.exporting) {
            return false;
        }
        final List<TrackEntry> targetTracks = tracks == null ? Collections.emptyList() : new ArrayList<>(tracks);
        if (targetTracks.isEmpty()) {
            postUserFeedback("未找到可导出的音频缓存文件");
            return false;
        }

        final AtomicBoolean cancelFlag = activeCancelFlag;
        cancelFlag.set(false);

        final TrackExporter.ExportOptions options = buildExportOptions(forceOverwrite);

        snapshot = new Snapshot(
            current.scanResult,
            false,
            true,
            false,
            scopeLabel,
            0,
            targetTracks.size(),
            "正在准备解密…",
            "",
            "",
            false
        );
        notifyListeners();

        worker.execute(() -> {
            try {
                TrackExporter.ExportSummary summary = exporter.exportTracks(
                    targetTracks,
                    options,
                    cancelFlag,
                    new TrackExporter.ProgressListener() {
                        @Override
                        public void onProgress(int idx, int total, TrackEntry track) {
                            Snapshot cur = snapshot;
                            snapshot = new Snapshot(
                                cur.scanResult,
                                false,
                                true,
                                cancelFlag.get(),
                                scopeLabel,
                                idx,
                                total,
                                track.displayLabel(),
                                track.mediaFile.getAbsolutePath(),
                                "",
                                false
                            );
                            notifyListenersThrottled();
                        }

                        @Override
                        public void onTrackExported(TrackEntry track, long exportedBytes) {
                            if (track != null && exportedBytes > 0) {
                                exportedSizesByMediaPath.put(track.mediaFile.getAbsolutePath(), exportedBytes);
                            }
                        }
                    }
                );

                String feedback = buildSummaryLine(summary);
                boolean hasError = !summary.errors.isEmpty();
                Snapshot cur = snapshot;
                if (!exportedIndexReady) {
                    exportedSizesByMediaPath = new ConcurrentHashMap<>(exporter.snapshotExportedSizes(
                        cur.tracks(),
                        new File(configStore.getOutputDirectory()),
                        configStore.isOrganizeByFolder()
                    ));
                    exportedIndexReady = true;
                }
                snapshot = new Snapshot(
                    cur.scanResult,
                    false,
                    false,
                    false,
                    "",
                    0,
                    0,
                    "",
                    "",
                    feedback,
                    hasError
                );
                notifyListeners();
                postUserFeedback(feedback);
            } catch (Throwable error) {
                runtime.log("Export failed (" + scopeLabel + ")", error);
                String msg = "导出失败: " + error.getMessage();
                Snapshot cur = snapshot;
                snapshot = new Snapshot(
                    cur.scanResult,
                    false,
                    false,
                    false,
                    "",
                    0,
                    0,
                    "",
                    "",
                    msg,
                    true
                );
                notifyListeners();
                postUserFeedback(msg);
            } finally {
                if (onFinished != null) {
                    mainHandler.post(onFinished);
                }
            }
        });
        return true;
    }

    public boolean exportAllAsync(boolean forceOverwrite, Runnable onFinished) {
        Snapshot current = snapshot;
        if (current.exporting) {
            return false;
        }
        if (current.scanResult != null && !current.scanResult.tracks.isEmpty()) {
            return exportTracksAsync(current.scanResult.tracks, "全部已下载", forceOverwrite, onFinished);
        }

        final AtomicBoolean cancelFlag = activeCancelFlag;
        cancelFlag.set(false);
        final TrackExporter.ExportOptions options = buildExportOptions(forceOverwrite);

        snapshot = new Snapshot(
            current.scanResult,
            false,
            true,
            false,
            "全部已下载",
            0,
            0,
            "正在扫描缓存…",
            "",
            "",
            false
        );
        notifyListeners();

        worker.execute(() -> {
            try {
                ScanResult scan = scanner.scan();
                lastScanTimestampMs = System.currentTimeMillis();
                if (scan.tracks.isEmpty()) {
                    throw new IllegalStateException(scan.summaryText);
                }
                TrackExporter.ExportSummary summary = exporter.exportTracks(
                    scan.tracks,
                    options,
                    cancelFlag,
                    new TrackExporter.ProgressListener() {
                        @Override
                        public void onProgress(int idx, int total, TrackEntry track) {
                            snapshot = new Snapshot(
                                scan,
                                false,
                                true,
                                cancelFlag.get(),
                                "全部已下载",
                                idx,
                                total,
                                track.displayLabel(),
                                track.mediaFile.getAbsolutePath(),
                                "",
                                false
                            );
                            notifyListenersThrottled();
                        }

                        @Override
                        public void onTrackExported(TrackEntry track, long exportedBytes) {
                            if (track != null && exportedBytes > 0) {
                                exportedSizesByMediaPath.put(track.mediaFile.getAbsolutePath(), exportedBytes);
                            }
                        }
                    }
                );
                String feedback = buildSummaryLine(summary);
                if (!exportedIndexReady) {
                    exportedSizesByMediaPath = new ConcurrentHashMap<>(exporter.snapshotExportedSizes(
                        scan.tracks,
                        new File(configStore.getOutputDirectory()),
                        configStore.isOrganizeByFolder()
                    ));
                    exportedIndexReady = true;
                }
                snapshot = new Snapshot(
                    scan,
                    false,
                    false,
                    false,
                    "",
                    0,
                    0,
                    "",
                    "",
                    feedback,
                    !summary.errors.isEmpty()
                );
                notifyListeners();
                postUserFeedback(feedback);
            } catch (Throwable error) {
                runtime.log("Export all failed", error);
                String msg = "导出失败: " + error.getMessage();
                Snapshot cur = snapshot;
                snapshot = new Snapshot(
                    cur.scanResult,
                    false,
                    false,
                    false,
                    "",
                    0,
                    0,
                    "",
                    "",
                    msg,
                    true
                );
                notifyListeners();
                postUserFeedback(msg);
            } finally {
                if (onFinished != null) {
                    mainHandler.post(onFinished);
                }
            }
        });
        return true;
    }

    public void cancelExport() {
        Snapshot current = snapshot;
        if (!current.exporting) {
            return;
        }
        activeCancelFlag.set(true);
        snapshot = new Snapshot(
            current.scanResult,
            current.scanning,
            true,
            true,
            current.scopeLabel,
            current.currentIndex,
            current.totalCount,
            "正在取消…",
            current.currentMediaPath,
            "",
            false
        );
        notifyListeners();
    }

    public File resolveOutputFile(TrackEntry track) {
        return track.resolveOutputFile(
            new File(configStore.getOutputDirectory()),
            configStore.isOrganizeByFolder()
        );
    }

    public long getExportedFileSize(TrackEntry track) {
        if (track == null) {
            return 0L;
        }
        Long cached = exportedSizesByMediaPath.get(track.mediaFile.getAbsolutePath());
        if (cached != null && cached > 0) {
            return cached;
        }
        if (exportedIndexReady) {
            return 0L;
        }
        File target = resolveOutputFile(track);
        return target.isFile() ? target.length() : 0L;
    }

    public boolean isTrackExported(TrackEntry track) {
        if (track == null) {
            return false;
        }
        Long cached = exportedSizesByMediaPath.get(track.mediaFile.getAbsolutePath());
        if (cached != null && cached > 0) {
            return true;
        }
        if (exportedIndexReady) {
            return false;
        }
        return getExportedFileSize(track) > 0L;
    }

    public int countExported(List<TrackEntry> tracks) {
        if (tracks == null || tracks.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TrackEntry track : tracks) {
            if (isTrackExported(track)) {
                count++;
            }
        }
        return count;
    }

    private void refreshExportedIndexAsync() {
        Snapshot current = snapshot;
        if (current.scanResult == null || current.exporting) {
            return;
        }
        final List<TrackEntry> tracks = current.scanResult.tracks;
        worker.execute(() -> {
            try {
                exportedSizesByMediaPath = new ConcurrentHashMap<>(exporter.snapshotExportedSizes(
                    tracks,
                    new File(configStore.getOutputDirectory()),
                    configStore.isOrganizeByFolder()
                ));
                exportedIndexReady = true;
                notifyListeners();
            } catch (Throwable ignored) {
            }
        });
    }

    public void postUserFeedback(String message) {
        if (message == null || message.trim().isEmpty()) {
            return;
        }
        final String text = message.trim();
        mainHandler.post(() -> {
            if (tryPostNativeSnackBar(text)) {
                return;
            }
            try {
                Toast.makeText(runtime.getApplication(), text, Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {
            }
        });
    }

    private boolean tryPostNativeSnackBar(String text) {
        if (!snackBarChecked) {
            snackBarChecked = true;
            try {
                ClassLoader loader = runtime.getHostClassLoader();
                Class<?> eventClass = loader.loadClass("com.apple.android.music.events.SnackBarEvent");
                Constructor<?> ctor = eventClass.getConstructor(String.class);
                // Discover EventBus singleton (AM 7.0.3 uses lh.b with static b() and instance f(Object)).
                Class<?> busClass = null;
                try {
                    busClass = loader.loadClass("lh.b");
                } catch (ClassNotFoundException ignored) {
                    try {
                        busClass = loader.loadClass("org.greenrobot.eventbus.EventBus");
                    } catch (ClassNotFoundException ignored2) {
                    }
                }
                if (busClass != null) {
                    Method getter = null;
                    Method poster = null;
                    for (Method m : busClass.getDeclaredMethods()) {
                        if (java.lang.reflect.Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 0
                            && m.getReturnType() == busClass) {
                            getter = m;
                            getter.setAccessible(true);
                        } else if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == Object.class
                            && m.getReturnType() == Void.TYPE
                            && ("post".equals(m.getName()) || "f".equals(m.getName()))) {
                            poster = m;
                            poster.setAccessible(true);
                        }
                    }
                    if (getter != null && poster != null) {
                        this.snackBarEventCtor = ctor;
                        this.eventBusGetDefault = getter;
                        this.eventBusPost = poster;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (eventBusGetDefault == null || eventBusPost == null || snackBarEventCtor == null) {
            return false;
        }
        try {
            Object bus = eventBusGetDefault.invoke(null);
            Object event = snackBarEventCtor.newInstance(text);
            eventBusPost.invoke(bus, event);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Resolves and decrypts local lyrics for UI display / preview on a background thread.
     * Always formats a preview (using LRC when embed mode is OFF) so the user can still
     * inspect the decrypted lyrics inside Track Detail.
     */
    public void resolveLyricsAsync(TrackEntry track, Consumer<LyricsResolver.ResolvedLyrics> callback) {
        if (callback == null) {
            return;
        }
        if (track == null || track.metadata == null || !track.metadata.hasLocalLyrics()) {
            mainHandler.post(() -> callback.accept(LyricsResolver.ResolvedLyrics.NONE));
            return;
        }
        worker.execute(() -> {
            LyricsResolver.ResolvedLyrics resolved;
            try {
                List<String> dsids = scanner.readAccountDsids();
                LyricsEmbedMode previewMode = configStore.getLyricsEmbedMode() == LyricsEmbedMode.TTML
                    ? LyricsEmbedMode.TTML
                    : LyricsEmbedMode.LRC;
                resolved = LyricsResolver.resolve(
                    track,
                    dsids,
                    previewMode,
                    configStore.isLyricsSyllable(),
                    configStore.isLyricsTranslation(),
                    configStore.isLyricsPronunciation()
                );
            } catch (Throwable error) {
                runtime.log("Lyrics preview resolve failed", error);
                resolved = LyricsResolver.ResolvedLyrics.NONE;
            }
            LyricsResolver.ResolvedLyrics finalResolved = resolved;
            mainHandler.post(() -> callback.accept(finalResolved));
        });
    }

    private TrackExporter.ExportOptions buildExportOptions(boolean forceOverwrite) {
        return new TrackExporter.ExportOptions(
            configStore.getOutputDirectory(),
            configStore.isOrganizeByFolder(),
            forceOverwrite || configStore.isOverwriteExisting(),
            configStore.getLyricsEmbedMode(),
            configStore.isLyricsSyllable(),
            configStore.isLyricsTranslation(),
            configStore.isLyricsPronunciation()
        );
    }

    private String buildSummaryLine(TrackExporter.ExportSummary summary) {
        StringBuilder sb = new StringBuilder();
        if (summary.cancelled) {
            sb.append("导出已取消：");
        } else {
            sb.append("导出完成：");
        }
        sb.append("成功 ").append(summary.exportedCount).append(" 首");
        if (summary.lyricsEmbeddedCount > 0) {
            sb.append("（含歌词 ").append(summary.lyricsEmbeddedCount).append(" 首）");
        }
        if (summary.skippedCount > 0) {
            sb.append("，跳过 ").append(summary.skippedCount).append(" 首");
        }
        if (!summary.errors.isEmpty()) {
            sb.append("，失败 ").append(summary.errors.size()).append(" 首");
            String firstErr = summary.errors.get(0);
            if (firstErr != null && !firstErr.isEmpty()) {
                String compactErr = firstErr.length() > 72 ? (firstErr.substring(0, 72) + "…") : firstErr;
                sb.append("（").append(compactErr).append("）");
            }
        }
        sb.append(" · ").append(configStore.compactDirectoryLabel());
        return sb.toString();
    }

    private void notifyListeners() {
        mainHandler.removeCallbacks(dispatchListenersTask);
        throttledNotifyScheduled.set(false);
        mainHandler.post(dispatchListenersTask);
    }

    private void notifyListenersThrottled() {
        long now = SystemClock.uptimeMillis();
        long elapsed = now - lastNotifyTimestampMs;
        if (elapsed >= PROGRESS_NOTIFY_INTERVAL_MS) {
            notifyListeners();
            return;
        }
        if (throttledNotifyScheduled.compareAndSet(false, true)) {
            mainHandler.postDelayed(dispatchListenersTask, PROGRESS_NOTIFY_INTERVAL_MS - elapsed);
        }
    }
}
