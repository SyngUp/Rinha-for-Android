package dev.rinha.android.storage;

import dev.rinha.android.i18n.AppLanguage;
import dev.rinha.android.i18n.RinhaI18n;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.LyricsFileMode;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ModuleConfigStore {
    public static final String DEFAULT_OUTPUT_DIRECTORY = "/sdcard/Music/Rinha";

    private static final String KEY_OUTPUT_DIR = "output-directory";
    private static final String KEY_ORGANIZE_FOLDER = "organize-by-folder";
    private static final String KEY_OVERWRITE_EXISTING = "overwrite-existing";
    private static final String KEY_ASK_DOWNLOAD_QUALITY = "ask-download-quality";
    private static final String KEY_DEFAULT_DOWNLOAD_QUALITY = "default-download-quality";
    private static final String KEY_ATMOS_FALLBACK_QUALITY = "atmos-fallback-quality";
    private static final String KEY_LAST_DOWNLOAD_QUALITY = "last-download-quality";
    private static final String KEY_LYRICS_EMBED_MODE = "lyrics-embed-mode";
    private static final String KEY_LYRICS_FILE_MODE = "lyrics-file-mode";
    private static final String KEY_LYRICS_SYLLABLE = "lyrics-syllable";
    private static final String KEY_LYRICS_TRANSLATION = "lyrics-translation";
    private static final String KEY_LYRICS_PRONUNCIATION = "lyrics-pronunciation";
    private static final String KEY_FORCE_LEASE_PLAYBACK = "force-lease-playback";
    private static final String KEY_LANGUAGE = "ui-language";
    private static final String LEGACY_DOWNLOAD_DIR = "/sdcard/Download";

    private final ModuleContext runtime;
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    private volatile String cachedOutputDirectory;
    private volatile boolean cachedOrganizeByFolder;
    private volatile boolean cachedOverwriteExisting;
    private volatile boolean cachedAskDownloadQuality;
    private volatile DownloadQualityPreset cachedDefaultDownloadQuality;
    private volatile DownloadQualityPreset cachedAtmosFallbackQuality;
    private volatile DownloadQualityPreset cachedLastDownloadQuality;
    private volatile LyricsEmbedMode cachedLyricsEmbedMode;
    private volatile LyricsFileMode cachedLyricsFileMode;
    private volatile boolean cachedLyricsSyllable;
    private volatile boolean cachedLyricsTranslation;
    private volatile boolean cachedLyricsPronunciation;
    private volatile boolean cachedForceLeasePlayback;
    private volatile AppLanguage cachedLanguage;

    public ModuleConfigStore(ModuleContext runtime) {
        this.runtime = runtime;
        migrateLegacyDefaults();
        String dir = readString(KEY_OUTPUT_DIR, DEFAULT_OUTPUT_DIRECTORY).trim();
        this.cachedOutputDirectory = dir.isEmpty() ? DEFAULT_OUTPUT_DIRECTORY : dir;
        this.cachedOrganizeByFolder = "true".equalsIgnoreCase(readString(KEY_ORGANIZE_FOLDER, "false"));
        this.cachedOverwriteExisting = "true".equalsIgnoreCase(readString(KEY_OVERWRITE_EXISTING, "false"));
        this.cachedAskDownloadQuality = !"false".equalsIgnoreCase(readString(KEY_ASK_DOWNLOAD_QUALITY, "true"));
        this.cachedDefaultDownloadQuality = DownloadQualityPreset.fromId(
            readString(KEY_DEFAULT_DOWNLOAD_QUALITY, DownloadQualityPreset.FOLLOW_APP.id),
            DownloadQualityPreset.FOLLOW_APP
        );
        this.cachedAtmosFallbackQuality = normalizeAtmosFallback(DownloadQualityPreset.fromId(
            readString(KEY_ATMOS_FALLBACK_QUALITY, DownloadQualityPreset.LOSSLESS.id),
            DownloadQualityPreset.LOSSLESS
        ));
        DownloadQualityPreset last = DownloadQualityPreset.fromId(
            readString(KEY_LAST_DOWNLOAD_QUALITY, DownloadQualityPreset.LOSSLESS.id),
            DownloadQualityPreset.LOSSLESS
        );
        this.cachedLastDownloadQuality = last.isOverride() ? last : DownloadQualityPreset.LOSSLESS;
        this.cachedLyricsEmbedMode = LyricsEmbedMode.fromId(
            readString(KEY_LYRICS_EMBED_MODE, LyricsEmbedMode.LRC.id),
            LyricsEmbedMode.LRC
        );
        this.cachedLyricsFileMode = LyricsFileMode.fromId(
            readString(KEY_LYRICS_FILE_MODE, LyricsFileMode.OFF.id),
            LyricsFileMode.OFF
        );
        this.cachedLyricsSyllable = "true".equalsIgnoreCase(readString(KEY_LYRICS_SYLLABLE, "false"));
        this.cachedLyricsTranslation = !"false".equalsIgnoreCase(readString(KEY_LYRICS_TRANSLATION, "true"));
        this.cachedLyricsPronunciation = "true".equalsIgnoreCase(readString(KEY_LYRICS_PRONUNCIATION, "false"));
        this.cachedForceLeasePlayback = !"false".equalsIgnoreCase(readString(KEY_FORCE_LEASE_PLAYBACK, "true"));
        this.cachedLanguage = AppLanguage.fromId(
            readString(KEY_LANGUAGE, AppLanguage.SYSTEM.id),
            AppLanguage.SYSTEM
        );
        RinhaI18n.setConfiguredLanguage(this.cachedLanguage);
    }

    public void addListener(Runnable listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(Runnable listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public String getOutputDirectory() {
        return cachedOutputDirectory;
    }

    public void setOutputDirectory(String directory) {
        String normalized = directory == null ? "" : directory.trim();
        if (normalized.isEmpty()) {
            normalized = DEFAULT_OUTPUT_DIRECTORY;
        }
        if (normalized.equals(cachedOutputDirectory)) {
            return;
        }
        cachedOutputDirectory = normalized;
        writeString(KEY_OUTPUT_DIR, normalized);
        notifyChanged();
    }

    public boolean isOrganizeByFolder() {
        return cachedOrganizeByFolder;
    }

    public void setOrganizeByFolder(boolean enabled) {
        if (enabled == cachedOrganizeByFolder) {
            return;
        }
        cachedOrganizeByFolder = enabled;
        writeString(KEY_ORGANIZE_FOLDER, enabled ? "true" : "false");
        notifyChanged();
    }

    public boolean isOverwriteExisting() {
        return cachedOverwriteExisting;
    }

    public void setOverwriteExisting(boolean enabled) {
        if (enabled == cachedOverwriteExisting) {
            return;
        }
        cachedOverwriteExisting = enabled;
        writeString(KEY_OVERWRITE_EXISTING, enabled ? "true" : "false");
        notifyChanged();
    }

    public boolean isAskDownloadQuality() {
        return cachedAskDownloadQuality;
    }

    public void setAskDownloadQuality(boolean enabled) {
        if (enabled == cachedAskDownloadQuality) {
            return;
        }
        cachedAskDownloadQuality = enabled;
        writeString(KEY_ASK_DOWNLOAD_QUALITY, enabled ? "true" : "false");
        notifyChanged();
    }

    public DownloadQualityPreset getDefaultDownloadQuality() {
        return cachedDefaultDownloadQuality;
    }

    public void setDefaultDownloadQuality(DownloadQualityPreset preset) {
        DownloadQualityPreset normalized = preset == null ? DownloadQualityPreset.FOLLOW_APP : preset;
        if (normalized == cachedDefaultDownloadQuality) {
            return;
        }
        cachedDefaultDownloadQuality = normalized;
        writeString(KEY_DEFAULT_DOWNLOAD_QUALITY, normalized.id);
        notifyChanged();
    }

    public DownloadQualityPreset getAtmosFallbackQuality() {
        return cachedAtmosFallbackQuality;
    }

    public void setAtmosFallbackQuality(DownloadQualityPreset preset) {
        DownloadQualityPreset normalized = normalizeAtmosFallback(preset);
        if (normalized == cachedAtmosFallbackQuality) {
            return;
        }
        cachedAtmosFallbackQuality = normalized;
        writeString(KEY_ATMOS_FALLBACK_QUALITY, normalized.id);
        notifyChanged();
    }

    public DownloadQualityPreset getLastDownloadQuality() {
        return cachedLastDownloadQuality;
    }

    public void setLastDownloadQuality(DownloadQualityPreset preset) {
        if (preset == null || !preset.isOverride() || preset == cachedLastDownloadQuality) {
            return;
        }
        cachedLastDownloadQuality = preset;
        writeString(KEY_LAST_DOWNLOAD_QUALITY, preset.id);
        notifyChanged();
    }

    public LyricsEmbedMode getLyricsEmbedMode() {
        return cachedLyricsEmbedMode;
    }

    public void setLyricsEmbedMode(LyricsEmbedMode mode) {
        LyricsEmbedMode normalized = mode == null ? LyricsEmbedMode.LRC : mode;
        if (normalized == cachedLyricsEmbedMode) {
            return;
        }
        cachedLyricsEmbedMode = normalized;
        writeString(KEY_LYRICS_EMBED_MODE, normalized.id);
        notifyChanged();
    }

    public LyricsFileMode getLyricsFileMode() {
        return cachedLyricsFileMode;
    }

    public void setLyricsFileMode(LyricsFileMode mode) {
        LyricsFileMode normalized = mode == null ? LyricsFileMode.OFF : mode;
        if (normalized == cachedLyricsFileMode) {
            return;
        }
        cachedLyricsFileMode = normalized;
        writeString(KEY_LYRICS_FILE_MODE, normalized.id);
        notifyChanged();
    }

    public boolean isLyricsSyllable() {
        return cachedLyricsSyllable;
    }

    public void setLyricsSyllable(boolean enabled) {
        if (enabled == cachedLyricsSyllable) {
            return;
        }
        cachedLyricsSyllable = enabled;
        writeString(KEY_LYRICS_SYLLABLE, enabled ? "true" : "false");
        notifyChanged();
    }

    public boolean isLyricsTranslation() {
        return cachedLyricsTranslation;
    }

    public void setLyricsTranslation(boolean enabled) {
        if (enabled == cachedLyricsTranslation) {
            return;
        }
        cachedLyricsTranslation = enabled;
        writeString(KEY_LYRICS_TRANSLATION, enabled ? "true" : "false");
        notifyChanged();
    }

    public boolean isLyricsPronunciation() {
        return cachedLyricsPronunciation;
    }

    public void setLyricsPronunciation(boolean enabled) {
        if (enabled == cachedLyricsPronunciation) {
            return;
        }
        cachedLyricsPronunciation = enabled;
        writeString(KEY_LYRICS_PRONUNCIATION, enabled ? "true" : "false");
        notifyChanged();
    }

    public boolean isForceLeasePlayback() {
        return cachedForceLeasePlayback;
    }

    public void setForceLeasePlayback(boolean enabled) {
        if (enabled == cachedForceLeasePlayback) {
            return;
        }
        cachedForceLeasePlayback = enabled;
        writeString(KEY_FORCE_LEASE_PLAYBACK, enabled ? "true" : "false");
        notifyChanged();
    }

    public String leasePlaybackSummary() {
        return cachedForceLeasePlayback
            ? RinhaStrings.configLeasePlaybackOn()
            : RinhaStrings.configLeasePlaybackOff();
    }

    public AppLanguage getLanguage() {
        return cachedLanguage;
    }

    public void setLanguage(AppLanguage language) {
        AppLanguage normalized = language == null ? AppLanguage.SYSTEM : language;
        if (normalized == cachedLanguage) {
            return;
        }
        cachedLanguage = normalized;
        RinhaI18n.setConfiguredLanguage(normalized);
        writeString(KEY_LANGUAGE, normalized.id);
        notifyChanged();
    }

    public String lyricsSummary() {
        return RinhaStrings.configLyricsSummary(
            cachedLyricsEmbedMode,
            cachedLyricsFileMode,
            cachedLyricsSyllable,
            cachedLyricsTranslation,
            cachedLyricsPronunciation
        );
    }

    public String downloadQualitySummary() {
        if (cachedAskDownloadQuality) {
            return RinhaStrings.configQualityAskSummary(cachedLastDownloadQuality.shortLabel());
        }
        if (cachedDefaultDownloadQuality == DownloadQualityPreset.FOLLOW_APP) {
            return RinhaStrings.configQualityFollowSummary();
        }
        return RinhaStrings.configQualityFixedSummary(cachedDefaultDownloadQuality.shortLabel());
    }

    public String compactDirectoryLabel() {
        return compactDirectoryLabel(getOutputDirectory());
    }

    public static String compactDirectoryLabel(String rawDirectory) {
        String dir = rawDirectory == null ? "" : rawDirectory.trim();
        if (dir.isEmpty()) {
            dir = DEFAULT_OUTPUT_DIRECTORY;
        }
        if (dir.startsWith("/sdcard/")) {
            return dir.substring("/sdcard/".length());
        }
        if (dir.startsWith("/storage/emulated/0/")) {
            return dir.substring("/storage/emulated/0/".length());
        }
        return dir;
    }

    private static DownloadQualityPreset normalizeAtmosFallback(DownloadQualityPreset preset) {
        if (preset == DownloadQualityPreset.HI_RES_LOSSLESS
            || preset == DownloadQualityPreset.LOSSLESS
            || preset == DownloadQualityPreset.HIGH_QUALITY) {
            return preset;
        }
        return DownloadQualityPreset.LOSSLESS;
    }

    private void notifyChanged() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (Throwable ignored) {
            }
        }
    }

    private void migrateLegacyDefaults() {
        String current = readString(KEY_OUTPUT_DIR, "");
        if (LEGACY_DOWNLOAD_DIR.equals(current)) {
            writeString(KEY_OUTPUT_DIR, DEFAULT_OUTPUT_DIRECTORY);
        }
    }

    private String readString(String name, String fallback) {
        File file = new File(runtime.getDataDirectory(), name);
        if (!file.isFile()) {
            return fallback;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) Math.min(file.length(), 64 * 1024)];
            int read = in.read(buffer);
            if (read <= 0) {
                return fallback;
            }
            return new String(buffer, 0, read, StandardCharsets.UTF_8).trim();
        } catch (Exception error) {
            runtime.log("Failed reading setting " + name, error);
            return fallback;
        }
    }

    private void writeString(String name, String value) {
        File file = new File(runtime.getDataDirectory(), name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(value.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException error) {
            runtime.log("Failed saving setting " + name, error);
        }
    }
}
