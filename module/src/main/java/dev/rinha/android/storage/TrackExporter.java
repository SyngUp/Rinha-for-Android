package dev.rinha.android.storage;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import dev.rinha.android.NativeRinha;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.lyrics.LyricsResolver;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.LyricsFileMode;
import dev.rinha.android.model.ScanResult;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import dev.rinha.android.runtime.ModuleContext;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Exports scanned Apple Music HLS tracks into standard tagged .m4a files.
 *
 * Uses zero-stage streaming decryption directly into Android MediaStore file descriptors
 * (Android 10-16 Scoped Storage) or directly into atomic {@code .part -> .m4a} files on
 * direct filesystems, eliminating intermediate staging files and double disk copies.
 */
public final class TrackExporter {
    public interface ProgressListener {
        void onProgress(int index, int total, TrackEntry track);

        default void onTrackExported(TrackEntry track, long exportedBytes) {}
    }

    public static final class ExportOptions {
        public final String outputDirectoryPath;
        public final boolean organizeByFolder;
        public final boolean overwriteExisting;
        public final LyricsEmbedMode lyricsEmbedMode;
        public final LyricsFileMode lyricsFileMode;
        public final boolean lyricsSyllable;
        public final boolean lyricsTranslation;
        public final boolean lyricsPronunciation;

        public ExportOptions(String outputDirectoryPath, boolean organizeByFolder, boolean overwriteExisting) {
            this(
                outputDirectoryPath,
                organizeByFolder,
                overwriteExisting,
                LyricsEmbedMode.LRC,
                LyricsFileMode.OFF,
                false,
                true,
                false
            );
        }

        public ExportOptions(
            String outputDirectoryPath,
            boolean organizeByFolder,
            boolean overwriteExisting,
            LyricsEmbedMode lyricsEmbedMode,
            boolean lyricsSyllable,
            boolean lyricsTranslation,
            boolean lyricsPronunciation
        ) {
            this(
                outputDirectoryPath,
                organizeByFolder,
                overwriteExisting,
                lyricsEmbedMode,
                LyricsFileMode.OFF,
                lyricsSyllable,
                lyricsTranslation,
                lyricsPronunciation
            );
        }

        public ExportOptions(
            String outputDirectoryPath,
            boolean organizeByFolder,
            boolean overwriteExisting,
            LyricsEmbedMode lyricsEmbedMode,
            LyricsFileMode lyricsFileMode,
            boolean lyricsSyllable,
            boolean lyricsTranslation,
            boolean lyricsPronunciation
        ) {
            this.outputDirectoryPath = outputDirectoryPath;
            this.organizeByFolder = organizeByFolder;
            this.overwriteExisting = overwriteExisting;
            this.lyricsEmbedMode = lyricsEmbedMode == null ? LyricsEmbedMode.LRC : lyricsEmbedMode;
            this.lyricsFileMode = lyricsFileMode == null ? LyricsFileMode.OFF : lyricsFileMode;
            this.lyricsSyllable = lyricsSyllable;
            this.lyricsTranslation = lyricsTranslation;
            this.lyricsPronunciation = lyricsPronunciation;
        }
    }

    public static final class ExportSummary {
        public final File outputDirectory;
        public final int exportedCount;
        public final int skippedCount;
        public final int lyricsEmbeddedCount;
        public final int lyricsFilesSavedCount;
        public final boolean cancelled;
        public final List<String> errors;
        public final List<File> exportedFiles;

        public ExportSummary(
            File outputDirectory,
            int exportedCount,
            int skippedCount,
            int lyricsEmbeddedCount,
            boolean cancelled,
            List<String> errors,
            List<File> exportedFiles
        ) {
            this(outputDirectory, exportedCount, skippedCount, lyricsEmbeddedCount, 0, cancelled, errors, exportedFiles);
        }

        public ExportSummary(
            File outputDirectory,
            int exportedCount,
            int skippedCount,
            int lyricsEmbeddedCount,
            int lyricsFilesSavedCount,
            boolean cancelled,
            List<String> errors,
            List<File> exportedFiles
        ) {
            this.outputDirectory = outputDirectory;
            this.exportedCount = exportedCount;
            this.skippedCount = skippedCount;
            this.lyricsEmbeddedCount = lyricsEmbeddedCount;
            this.lyricsFilesSavedCount = lyricsFilesSavedCount;
            this.cancelled = cancelled;
            this.errors = Collections.unmodifiableList(errors);
            this.exportedFiles = Collections.unmodifiableList(exportedFiles);
        }
    }

    private static final class MediaStoreLocation {
        final Uri collectionUri;
        final String relativePath; // Always ends with '/'
        final String displayName;

        MediaStoreLocation(Uri collectionUri, String relativePath, String displayName) {
            this.collectionUri = collectionUri;
            this.relativePath = relativePath;
            this.displayName = displayName;
        }
    }

    private static final class DirectExportOutcome {
        final String nativeResult;
        final long exportedBytes;
        final boolean usedDirectFs;

        DirectExportOutcome(String nativeResult, long exportedBytes, boolean usedDirectFs) {
            this.nativeResult = nativeResult;
            this.exportedBytes = exportedBytes;
            this.usedDirectFs = usedDirectFs;
        }
    }

    private static final class SidecarWriteOutcome {
        final boolean written;
        final boolean usedDirectFs;

        SidecarWriteOutcome(boolean written, boolean usedDirectFs) {
            this.written = written;
            this.usedDirectFs = usedDirectFs;
        }

        static SidecarWriteOutcome skipped() {
            return new SidecarWriteOutcome(false, false);
        }

        static SidecarWriteOutcome written(boolean usedDirectFs) {
            return new SidecarWriteOutcome(true, usedDirectFs);
        }
    }

    private static final class ScanTarget {
        final File file;
        final String mimeType;

        ScanTarget(File file, String mimeType) {
            this.file = file;
            this.mimeType = mimeType;
        }
    }

    private final ModuleContext runtime;
    private final AppleMusicScanner scanner;

    public TrackExporter(ModuleContext runtime, AppleMusicScanner scanner) {
        this.runtime = runtime;
        this.scanner = scanner;
    }

    public ExportSummary exportAll(
        ExportOptions options,
        AtomicBoolean cancelFlag,
        ProgressListener progress
    ) throws Exception {
        ScanResult scan = scanner.scan();
        if (scan.tracks.isEmpty()) {
            throw new IOException(scan.summaryText);
        }
        return exportTracks(scan.tracks, options, cancelFlag, progress);
    }

    public ExportSummary exportTracks(
        List<TrackEntry> tracks,
        ExportOptions options,
        AtomicBoolean cancelFlag,
        ProgressListener progress
    ) throws Exception {
        if (tracks == null || tracks.isEmpty()) {
            throw new IOException(RinhaStrings.errNoDownloadedTracks());
        }
        String androidId = scanner.readAndroidId();
        if (androidId.isEmpty()) {
            throw new IOException(RinhaStrings.errMissingAndroidId());
        }

        File rootDir = new File(options.outputDirectoryPath);
        NativeRinha.ensureLoaded(runtime);

        boolean needAnyLyrics = options.lyricsEmbedMode.isEnabled() || options.lyricsFileMode.isEnabled();
        List<String> accountDsids = needAnyLyrics
            ? scanner.readAccountDsids()
            : Collections.emptyList();

        int exported = 0;
        int skipped = 0;
        int lyricsEmbedded = 0;
        int lyricsFilesSaved = 0;
        boolean cancelled = false;
        List<String> errors = new ArrayList<>();
        List<ScanTarget> directScanTargets = new ArrayList<>();
        List<File> allExportedFiles = new ArrayList<>();
        int total = tracks.size();

        // Batch-query existing exported tracks once instead of issuing N MediaStore IPC queries.
        Map<String, Long> existingSizes = (!options.overwriteExisting && total > 1)
            ? snapshotExportedSizes(tracks, rootDir, options.organizeByFolder)
            : null;

        for (int i = 0; i < total; i++) {
            if (Thread.currentThread().isInterrupted() || (cancelFlag != null && cancelFlag.get())) {
                cancelled = true;
                break;
            }
            TrackEntry track = tracks.get(i);
            File target = track.resolveOutputFile(rootDir, options.organizeByFolder);

            if (!options.overwriteExisting) {
                long existing = existingSizes != null
                    ? existingSizes.getOrDefault(track.mediaFile.getAbsolutePath(), 0L)
                    : queryExportedSize(target);
                if (existing > 0) {
                    skipped++;
                    continue;
                }
            }

            if (progress != null) {
                progress.onProgress(i + 1, total, track);
            }

            try {
                String lyricsText = "";
                String lyricsFileText = "";
                String lyricsLogNote = "";
                if (needAnyLyrics && track.metadata != null && track.metadata.hasLocalLyrics()) {
                    LyricsResolver.ResolvedLyrics resolved = LyricsResolver.resolve(
                        track,
                        accountDsids,
                        options.lyricsEmbedMode,
                        options.lyricsFileMode,
                        options.lyricsSyllable,
                        options.lyricsTranslation,
                        options.lyricsPronunciation
                    );
                    if (resolved.hasEmbeddableText()) {
                        lyricsText = resolved.formattedText;
                        lyricsLogNote = ", lyrics=" + resolved.statusLabel + " (" + lyricsText.length() + " chars)";
                    }
                    if (resolved.hasFileText()) {
                        lyricsFileText = resolved.fileText;
                    }
                }

                DirectExportOutcome outcome = exportSingleTrackStreaming(
                    track,
                    target,
                    androidId,
                    lyricsText,
                    options.overwriteExisting
                );

                if (outcome.usedDirectFs) {
                    directScanTargets.add(new ScanTarget(target, "audio/mp4"));
                }
                allExportedFiles.add(target);

                String sidecarLogNote = "";
                if (options.lyricsFileMode.isEnabled() && !lyricsFileText.isEmpty()) {
                    File lyricsTarget = TrackMetadata.resolveSidecarLyricsFile(target, options.lyricsFileMode);
                    if (lyricsTarget != null) {
                        try {
                            SidecarWriteOutcome sidecar = writeLyricsSidecar(
                                lyricsTarget,
                                lyricsFileText,
                                options.lyricsFileMode,
                                options.overwriteExisting
                            );
                            if (sidecar.written) {
                                lyricsFilesSaved++;
                                sidecarLogNote = ", lyricsFile=" + lyricsTarget.getName()
                                    + " (" + lyricsFileText.length() + " chars)";
                                if (sidecar.usedDirectFs) {
                                    directScanTargets.add(new ScanTarget(lyricsTarget, options.lyricsFileMode.mimeType));
                                }
                            }
                        } catch (Throwable sidecarErr) {
                            String reason = sidecarErr.getMessage() == null
                                ? sidecarErr.getClass().getSimpleName()
                                : sidecarErr.getMessage();
                            errors.add(track.displayLabel() + " (" + options.lyricsFileMode.extension + "): " + reason);
                            runtime.log("Standalone lyrics write failed for " + lyricsTarget.getAbsolutePath(), sidecarErr);
                        }
                    }
                }

                runtime.log(
                    "Exported " + target.getAbsolutePath()
                        + " (" + outcome.nativeResult + lyricsLogNote + sidecarLogNote + ")",
                    null
                );
                exported++;
                if (!lyricsText.isEmpty()) {
                    lyricsEmbedded++;
                }
                if (progress != null) {
                    progress.onTrackExported(track, outcome.exportedBytes);
                }
            } catch (Throwable error) {
                String reason = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                errors.add(track.displayLabel() + ": " + reason);
                runtime.log("Export failed for " + track.displayLabel(), error);
            }
        }

        notifyMediaScanner(directScanTargets);
        return new ExportSummary(
            rootDir,
            exported,
            skipped,
            lyricsEmbedded,
            lyricsFilesSaved,
            cancelled,
            errors,
            allExportedFiles
        );
    }

    private DirectExportOutcome exportSingleTrackStreaming(
        TrackEntry track,
        File target,
        String androidId,
        String lyricsText,
        boolean overwrite
    ) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            MediaStoreLocation loc = resolveMediaStoreLocation(target);
            if (loc != null) {
                return exportDirectlyToMediaStore(track, loc, androidId, lyricsText, overwrite);
            }
        }
        return exportDirectlyToFilesystem(track, target, androidId, lyricsText, overwrite);
    }

    /**
     * Streams decrypted M4A straight into a pending MediaStore {@link ParcelFileDescriptor}
     * via JNI {@code nativeDecryptToFd}, avoiding any intermediate staging file or copy loop.
     * Gracefully falls back to staged copy only if running against a legacy native binary.
     */
    private DirectExportOutcome exportDirectlyToMediaStore(
        TrackEntry track,
        MediaStoreLocation loc,
        String androidId,
        String lyricsText,
        boolean overwrite
    ) throws IOException {
        ContentResolver resolver = runtime.getApplication().getContentResolver();
        Uri existing = findMediaStoreUri(resolver, loc);
        if (existing != null) {
            if (!overwrite) {
                long size = findMediaStoreFileSize(loc);
                return new DirectExportOutcome("skipped-existing", size, false);
            }
            try {
                resolver.delete(existing, null, null);
            } catch (Throwable ignored) {
                // Fall through if delete was denied.
            }
        }

        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, loc.displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, loc.relativePath);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri inserted = resolver.insert(loc.collectionUri, values);
        if (inserted == null) {
            throw new IOException(RinhaStrings.errMediaStoreCreate(loc.relativePath + loc.displayName));
        }

        try {
            String result;
            long exportedBytes;
            try (ParcelFileDescriptor pfd = resolver.openFileDescriptor(inserted, "w")) {
                if (pfd == null) {
                    throw new IOException(RinhaStrings.errMediaStoreFd());
                }
                result = NativeRinha.decryptToFd(
                    runtime,
                    track.mediaFile.getAbsolutePath(),
                    pfd.getFd(),
                    track.contentKeyFile.getAbsolutePath(),
                    androidId,
                    track.metadata,
                    lyricsText
                );
                if (result == null || result.startsWith("error:")) {
                    throw new IOException(result == null ? RinhaStrings.errJniNoResult() : result);
                }
                exportedBytes = NativeRinha.parseExportedBytes(result);
                if (exportedBytes <= 0) {
                    long statSize = pfd.getStatSize();
                    if (statSize > 0) {
                        exportedBytes = statSize;
                    }
                }
            } catch (UnsatisfiedLinkError legacyBinary) {
                // Fallback for older librinha.so without nativeDecryptToFd.
                return exportToMediaStoreViaStageFallback(resolver, inserted, track, androidId, lyricsText);
            }

            if (exportedBytes <= 0) {
                throw new IOException(RinhaStrings.errEmptyExport());
            }

            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(inserted, done, null, null);
            return new DirectExportOutcome(result, exportedBytes, false);
        } catch (Throwable error) {
            try {
                resolver.delete(inserted, null, null);
            } catch (Throwable ignored) {
            }
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException(error.getMessage(), error);
        }
    }

    private DirectExportOutcome exportToMediaStoreViaStageFallback(
        ContentResolver resolver,
        Uri inserted,
        TrackEntry track,
        String androidId,
        String lyricsText
    ) throws IOException {
        File stageFile = new File(runtime.getCacheDirectory(), "rinha-export-stage.m4a");
        if (stageFile.exists()) {
            stageFile.delete();
        }
        try {
            String result = NativeRinha.decryptToM4a(
                runtime,
                track.mediaFile.getAbsolutePath(),
                stageFile.getAbsolutePath(),
                track.contentKeyFile.getAbsolutePath(),
                androidId,
                track.metadata,
                lyricsText
            );
            if (result == null || result.startsWith("error:") || !stageFile.isFile() || stageFile.length() == 0) {
                throw new IOException(result == null ? RinhaStrings.errJniNoResult() : result);
            }
            long exportedBytes = stageFile.length();
            try (InputStream in = new FileInputStream(stageFile);
                 OutputStream out = resolver.openOutputStream(inserted, "w")) {
                if (out == null) {
                    throw new IOException(RinhaStrings.errMediaStoreStream());
                }
                byte[] buf = new byte[256 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(inserted, done, null, null);
            return new DirectExportOutcome(result, exportedBytes, false);
        } finally {
            if (stageFile.exists()) {
                stageFile.delete();
            }
        }
    }

    /**
     * Streams decrypted M4A directly to an atomic {@code .part} file in the target directory
     * and renames it into place, avoiding any extra staging copy.
     */
    private DirectExportOutcome exportDirectlyToFilesystem(
        TrackEntry track,
        File target,
        String androidId,
        String lyricsText,
        boolean overwrite
    ) throws IOException {
        File parentDir = target.getParentFile();
        if (parentDir != null && !parentDir.isDirectory() && !parentDir.mkdirs()) {
            throw new IOException(RinhaStrings.errCreateDir(parentDir.getAbsolutePath()));
        }
        File partial = new File(parentDir, target.getName() + ".part");
        if (partial.exists()) {
            partial.delete();
        }
        try {
            String result = NativeRinha.decryptToM4a(
                runtime,
                track.mediaFile.getAbsolutePath(),
                partial.getAbsolutePath(),
                track.contentKeyFile.getAbsolutePath(),
                androidId,
                track.metadata,
                lyricsText
            );
            if (result == null || result.startsWith("error:") || !partial.isFile() || partial.length() == 0) {
                throw new IOException(result == null ? RinhaStrings.errJniNoResult() : result);
            }
            long exportedBytes = partial.length();
            if (target.exists()) {
                if (!overwrite) {
                    partial.delete();
                    return new DirectExportOutcome(result, target.length(), true);
                }
                if (!target.delete()) {
                    throw new IOException(RinhaStrings.errOverwriteFile(target.getName()));
                }
            }
            if (!partial.renameTo(target)) {
                throw new IOException(RinhaStrings.errWriteTargetFile(target.getName()));
            }
            return new DirectExportOutcome(result, exportedBytes, true);
        } catch (Throwable error) {
            if (partial.exists()) {
                partial.delete();
            }
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException(error.getMessage(), error);
        }
    }

    /**
     * Writes a standalone sidecar lyrics file ({@code .lrc} or {@code .ttml}) alongside the exported M4A.
     * Uses Android MediaStore on Android 10+ Scoped Storage (with {@code MediaStore.Files} for
     * {@code Music/} &amp; {@code Documents/} and {@code MediaStore.Downloads} for {@code Download/}),
     * falling back to atomic direct filesystem writes when applicable.
     */
    private SidecarWriteOutcome writeLyricsSidecar(
        File lyricsTarget,
        String content,
        LyricsFileMode fileMode,
        boolean overwrite
    ) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0) {
            return SidecarWriteOutcome.skipped();
        }
        if (Build.VERSION.SDK_INT >= 29) {
            MediaStoreLocation loc = resolveLyricsMediaStoreLocation(lyricsTarget);
            if (loc != null) {
                return writeLyricsToMediaStore(lyricsTarget, loc, bytes, fileMode, overwrite);
            }
        }
        return writeLyricsToFilesystem(lyricsTarget, bytes, overwrite);
    }

    private SidecarWriteOutcome writeLyricsToMediaStore(
        File lyricsTarget,
        MediaStoreLocation loc,
        byte[] bytes,
        LyricsFileMode fileMode,
        boolean overwrite
    ) throws IOException {
        ContentResolver resolver = runtime.getApplication().getContentResolver();
        Uri existing = findMediaStoreUri(resolver, loc);
        if (existing != null) {
            if (!overwrite) {
                return SidecarWriteOutcome.skipped();
            }
            boolean deleted = false;
            try {
                deleted = resolver.delete(existing, null, null) > 0;
            } catch (Throwable ignored) {
            }
            if (!deleted) {
                // If delete was denied, attempt in-place truncate write before inserting a fresh row.
                try (OutputStream out = resolver.openOutputStream(existing, "wt")) {
                    if (out != null) {
                        out.write(bytes);
                        out.flush();
                        return SidecarWriteOutcome.written(false);
                    }
                } catch (Throwable ignored) {
                }
            }
        } else if (!overwrite && lyricsTarget.isFile() && lyricsTarget.length() > 0) {
            return SidecarWriteOutcome.skipped();
        }

        Uri inserted = insertLyricsMediaStoreRow(resolver, loc, fileMode);
        if (inserted == null) {
            // Fallback to direct filesystem if MediaStore rejected the insert (e.g. legacy OEM ROM).
            try {
                return writeLyricsToFilesystem(lyricsTarget, bytes, overwrite);
            } catch (IOException fsError) {
                throw new IOException(RinhaStrings.errMediaStoreCreate(loc.relativePath + loc.displayName), fsError);
            }
        }

        try {
            try (OutputStream out = resolver.openOutputStream(inserted, "w")) {
                if (out == null) {
                    throw new IOException(RinhaStrings.errMediaStoreStream());
                }
                out.write(bytes);
                out.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(inserted, done, null, null);
            return SidecarWriteOutcome.written(false);
        } catch (Throwable error) {
            try {
                resolver.delete(inserted, null, null);
            } catch (Throwable ignored) {
            }
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException(error.getMessage(), error);
        }
    }

    private Uri insertLyricsMediaStoreRow(
        ContentResolver resolver,
        MediaStoreLocation loc,
        LyricsFileMode fileMode
    ) {
        if (fileMode != null && !fileMode.mimeType.isEmpty()) {
            try {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, loc.displayName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, fileMode.mimeType);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, loc.relativePath);
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = resolver.insert(loc.collectionUri, values);
                if (uri != null) {
                    return uri;
                }
            } catch (Throwable ignored) {
                // Retry without explicit MIME_TYPE so MediaProvider infers from extension without appending .txt.
            }
        }
        try {
            ContentValues fallbackValues = new ContentValues();
            fallbackValues.put(MediaStore.MediaColumns.DISPLAY_NAME, loc.displayName);
            fallbackValues.put(MediaStore.MediaColumns.RELATIVE_PATH, loc.relativePath);
            fallbackValues.put(MediaStore.MediaColumns.IS_PENDING, 1);
            return resolver.insert(loc.collectionUri, fallbackValues);
        } catch (Throwable error) {
            runtime.log("MediaStore lyrics insert failed for " + loc.relativePath + loc.displayName, error);
            return null;
        }
    }

    private SidecarWriteOutcome writeLyricsToFilesystem(
        File lyricsTarget,
        byte[] bytes,
        boolean overwrite
    ) throws IOException {
        if (lyricsTarget.exists() && !overwrite) {
            return SidecarWriteOutcome.skipped();
        }
        File parentDir = lyricsTarget.getParentFile();
        if (parentDir != null && !parentDir.isDirectory() && !parentDir.mkdirs()) {
            throw new IOException(RinhaStrings.errCreateDir(parentDir.getAbsolutePath()));
        }
        File partial = new File(parentDir, lyricsTarget.getName() + ".part");
        if (partial.exists()) {
            partial.delete();
        }
        try {
            try (FileOutputStream out = new FileOutputStream(partial)) {
                out.write(bytes);
                out.flush();
                out.getFD().sync();
            }
            if (lyricsTarget.exists()) {
                if (!overwrite) {
                    partial.delete();
                    return SidecarWriteOutcome.skipped();
                }
                if (!lyricsTarget.delete()) {
                    throw new IOException(RinhaStrings.errOverwriteFile(lyricsTarget.getName()));
                }
            }
            if (!partial.renameTo(lyricsTarget)) {
                throw new IOException(RinhaStrings.errWriteTargetFile(lyricsTarget.getName()));
            }
            return SidecarWriteOutcome.written(true);
        } catch (Throwable error) {
            if (partial.exists()) {
                partial.delete();
            }
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException(error.getMessage(), error);
        }
    }

    private static MediaStoreLocation resolveLyricsMediaStoreLocation(File target) {
        if (Build.VERSION.SDK_INT < 29 || target == null) {
            return null;
        }
        File parent = target.getParentFile();
        if (parent == null) {
            return null;
        }
        String rel = extractRelativePrefix(parent);
        if (rel == null) {
            return null;
        }
        String lower = rel.toLowerCase(Locale.ROOT);
        if (lower.startsWith("download/")) {
            return new MediaStoreLocation(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                rel,
                target.getName()
            );
        }
        if (lower.startsWith("music/") || lower.startsWith("documents/")) {
            return new MediaStoreLocation(
                MediaStore.Files.getContentUri("external"),
                rel,
                target.getName()
            );
        }
        return null;
    }

    /**
     * Checks whether a target .m4a already exists (via direct FS or Scoped Storage MediaStore)
     * and returns its byte size, or 0 if not present.
     */
    public long queryExportedSize(File target) {
        if (target == null) {
            return 0L;
        }
        if (target.isFile() && target.length() > 0) {
            return target.length();
        }
        if (Build.VERSION.SDK_INT >= 29) {
            MediaStoreLocation loc = resolveMediaStoreLocation(target);
            if (loc != null) {
                long size = findMediaStoreFileSize(loc);
                if (size > 0) {
                    return size;
                }
            }
        }
        return 0L;
    }

    /**
     * Batch-checks exported file sizes for all tracks under the given root directory,
     * issuing at most 1 MediaStore query for fast Compose rendering.
     */
    public Map<String, Long> snapshotExportedSizes(
        List<TrackEntry> tracks,
        File rootDirectory,
        boolean organizeByFolder
    ) {
        if (tracks == null || tracks.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Long> result = new HashMap<>(tracks.size());
        Map<String, Long> mediaStoreIndex = null;

        for (TrackEntry track : tracks) {
            File target = track.resolveOutputFile(rootDirectory, organizeByFolder);
            String pathKey = track.mediaFile.getAbsolutePath();
            if (target.isFile() && target.length() > 0) {
                result.put(pathKey, target.length());
                continue;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                MediaStoreLocation loc = resolveMediaStoreLocation(target);
                if (loc != null) {
                    if (mediaStoreIndex == null) {
                        mediaStoreIndex = queryMediaStoreIndex(loc.collectionUri, rootDirectory);
                    }
                    Long size = mediaStoreIndex.get(normalizeLookupKey(loc.relativePath, loc.displayName));
                    if (size != null && size > 0) {
                        result.put(pathKey, size);
                    }
                }
            }
        }
        return result;
    }

    private Uri findMediaStoreUri(ContentResolver resolver, MediaStoreLocation loc) {
        String[] projection = new String[] {MediaStore.MediaColumns._ID};
        String selection = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND "
            + MediaStore.MediaColumns.DISPLAY_NAME + "=?";
        String[] args = new String[] {loc.relativePath, loc.displayName};
        try (Cursor c = resolver.query(loc.collectionUri, projection, selection, args, null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                return ContentUris.withAppendedId(loc.collectionUri, id);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private long findMediaStoreFileSize(MediaStoreLocation loc) {
        ContentResolver resolver = runtime.getApplication().getContentResolver();
        String[] projection = new String[] {MediaStore.MediaColumns.SIZE};
        String selection = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND "
            + MediaStore.MediaColumns.DISPLAY_NAME + "=?";
        String[] args = new String[] {loc.relativePath, loc.displayName};
        try (Cursor c = resolver.query(loc.collectionUri, projection, selection, args, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private Map<String, Long> queryMediaStoreIndex(Uri collectionUri, File rootDirectory) {
        Map<String, Long> index = new HashMap<>();
        String rootRel = extractRelativePrefix(rootDirectory);
        if (rootRel == null) {
            return index;
        }
        ContentResolver resolver = runtime.getApplication().getContentResolver();
        String[] projection = new String[] {
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE
        };
        String selection = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
        String[] args = new String[] {rootRel + "%"};
        try (Cursor c = resolver.query(collectionUri, projection, selection, args, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String rel = c.getString(0);
                    String name = c.getString(1);
                    long size = c.getLong(2);
                    if (rel != null && name != null && size > 0) {
                        index.put(normalizeLookupKey(rel, name), size);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return index;
    }

    private static MediaStoreLocation resolveMediaStoreLocation(File target) {
        if (Build.VERSION.SDK_INT < 29 || target == null) {
            return null;
        }
        File parent = target.getParentFile();
        if (parent == null) {
            return null;
        }
        String rel = extractRelativePrefix(parent);
        if (rel == null) {
            return null;
        }
        String lower = rel.toLowerCase(Locale.ROOT);
        if (lower.startsWith("download/")) {
            return new MediaStoreLocation(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                rel,
                target.getName()
            );
        }
        if (lower.startsWith("music/")) {
            return new MediaStoreLocation(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                rel,
                target.getName()
            );
        }
        if (lower.startsWith("documents/")) {
            return new MediaStoreLocation(
                MediaStore.Files.getContentUri("external"),
                rel,
                target.getName()
            );
        }
        return null;
    }

    private static String extractRelativePrefix(File directory) {
        if (directory == null) {
            return null;
        }
        String path = directory.getAbsolutePath().replace('\\', '/');
        String stripped = null;
        if (path.startsWith("/sdcard/")) {
            stripped = path.substring("/sdcard/".length());
        } else if (path.startsWith("/storage/emulated/0/")) {
            stripped = path.substring("/storage/emulated/0/".length());
        }
        if (stripped == null || stripped.isEmpty()) {
            return null;
        }
        while (stripped.startsWith("/")) {
            stripped = stripped.substring(1);
        }
        if (!stripped.endsWith("/")) {
            stripped = stripped + "/";
        }
        String lower = stripped.toLowerCase(Locale.ROOT);
        if (lower.startsWith("download/") || lower.startsWith("music/") || lower.startsWith("documents/")) {
            return stripped;
        }
        return null;
    }

    private static String normalizeLookupKey(String relativePath, String displayName) {
        String rel = relativePath == null ? "" : relativePath.replace('\\', '/');
        if (!rel.endsWith("/")) {
            rel = rel + "/";
        }
        return (rel + (displayName == null ? "" : displayName)).toLowerCase(Locale.ROOT);
    }

    private void notifyMediaScanner(List<ScanTarget> targets) {
        if (targets.isEmpty()) {
            return;
        }
        try {
            String[] paths = new String[targets.size()];
            String[] mimes = new String[targets.size()];
            for (int i = 0; i < targets.size(); i++) {
                ScanTarget item = targets.get(i);
                paths[i] = item.file.getAbsolutePath();
                mimes[i] = item.mimeType;
            }
            MediaScannerConnection.scanFile(runtime.getApplication(), paths, mimes, null);
        } catch (Throwable error) {
            runtime.log("MediaScannerConnection notification skipped", error);
        }
    }
}
