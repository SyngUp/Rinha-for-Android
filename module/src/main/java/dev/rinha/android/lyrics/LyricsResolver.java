package dev.rinha.android.lyrics;

import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.LyricsFileMode;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Resolves, decrypts, and converts local Apple Music lyrics for a {@link TrackEntry}.
 * Shared by both M4A export ({@code TrackExporter}) and UI preview ({@code ExportDialogs}).
 */
public final class LyricsResolver {
    private static final long MAX_LYRICS_FILE_BYTES = 4L * 1024L * 1024L;

    public static final class ResolvedLyrics {
        public static ResolvedLyrics none() {
            return new ResolvedLyrics("", "", "", RinhaStrings.trackNoCachedLyrics(), false, false);
        }

        public final String formattedText;
        public final String fileText;
        public final String rawTtml;
        public final String statusLabel;
        public final boolean fromEncryptedCache;
        public final boolean spatialOffsetApplied;

        public ResolvedLyrics(
            String formattedText,
            String rawTtml,
            String statusLabel,
            boolean fromEncryptedCache,
            boolean spatialOffsetApplied
        ) {
            this(formattedText, "", rawTtml, statusLabel, fromEncryptedCache, spatialOffsetApplied);
        }

        public ResolvedLyrics(
            String formattedText,
            String fileText,
            String rawTtml,
            String statusLabel,
            boolean fromEncryptedCache,
            boolean spatialOffsetApplied
        ) {
            this.formattedText = formattedText == null ? "" : formattedText;
            this.fileText = fileText == null ? "" : fileText;
            this.rawTtml = rawTtml == null ? "" : rawTtml;
            this.statusLabel = statusLabel == null ? "" : statusLabel;
            this.fromEncryptedCache = fromEncryptedCache;
            this.spatialOffsetApplied = spatialOffsetApplied;
        }

        public boolean hasEmbeddableText() {
            return !formattedText.isEmpty();
        }

        public boolean hasFileText() {
            return !fileText.isEmpty();
        }

        public boolean hasSourceLyrics() {
            return !rawTtml.isEmpty() || !formattedText.isEmpty() || !fileText.isEmpty();
        }
    }

    private LyricsResolver() {}

    /**
     * Resolves lyrics for the given track using the specified conversion options.
     * When {@code mode == LyricsEmbedMode.OFF}, {@link ResolvedLyrics#formattedText} will be empty
     * while {@link ResolvedLyrics#statusLabel} and {@link ResolvedLyrics#rawTtml} still describe
     * the available local lyrics (for UI display).
     */
    public static ResolvedLyrics resolve(
        TrackEntry track,
        List<String> candidateDsids,
        LyricsEmbedMode mode,
        boolean syllable,
        boolean translation,
        boolean pronunciation
    ) {
        return resolve(track, candidateDsids, mode, LyricsFileMode.OFF, syllable, translation, pronunciation);
    }

    /**
     * Resolves lyrics once for both M4A tag embedding ({@code embedMode}) and standalone
     * sidecar file output ({@code fileMode}), avoiding redundant decryption or XML parsing.
     */
    public static ResolvedLyrics resolve(
        TrackEntry track,
        List<String> candidateDsids,
        LyricsEmbedMode embedMode,
        LyricsFileMode fileMode,
        boolean syllable,
        boolean translation,
        boolean pronunciation
    ) {
        if (track == null || track.metadata == null) {
            return ResolvedLyrics.none();
        }
        TrackMetadata meta = track.metadata;
        LyricsEmbedMode effectiveEmbed = embedMode == null ? LyricsEmbedMode.LRC : embedMode;
        LyricsFileMode effectiveFile = fileMode == null ? LyricsFileMode.OFF : fileMode;
        boolean needLrc = effectiveEmbed == LyricsEmbedMode.LRC || effectiveFile == LyricsFileMode.LRC;
        boolean isSpatial = track.audioFormat != null
            && track.audioFormat.category == AudioFormatInfo.CATEGORY_ATMOS;

        // 1. Offline encrypted *_lyrics.txt cache (TTML JSON)
        if (!meta.lyricsFilePath.isEmpty()) {
            File lyricsFile = new File(meta.lyricsFilePath);
            if (lyricsFile.isFile() && lyricsFile.canRead() && lyricsFile.length() > 0) {
                try {
                    String rawContent = readUtf8File(lyricsFile);
                    String decrypted = LyricsCrypto.decryptOfflineLyrics(rawContent, candidateDsids);
                    if (decrypted == null) {
                        // In case an unencrypted JSON/TTML file is ever placed there.
                        String trimmed = rawContent.trim();
                        if (trimmed.startsWith("{") || trimmed.startsWith("<")) {
                            decrypted = trimmed;
                        }
                    }
                    if (decrypted != null) {
                        String rawTtml = LyricsCrypto.extractTtmlFromPayload(decrypted);
                        if (!rawTtml.isEmpty()) {
                            TtmlLyricsParser.TtmlDocument doc = TtmlLyricsParser.parse(rawTtml);
                            boolean offsetApplied = isSpatial && doc.spatialOffsetMs != 0L;
                            String status = RinhaStrings.lyricsOfflinePrefix() + doc.describe()
                                + (offsetApplied ? RinhaStrings.lyricsSpatialOffset() : "");
                            String lrcText = needLrc
                                ? TtmlLyricsParser.toLrc(
                                    doc,
                                    new TtmlLyricsParser.LrcOptions(syllable, translation, pronunciation, isSpatial)
                                )
                                : "";
                            String formatted = "";
                            if (effectiveEmbed == LyricsEmbedMode.TTML) {
                                formatted = rawTtml;
                            } else if (effectiveEmbed == LyricsEmbedMode.LRC) {
                                formatted = lrcText;
                            }
                            String fileContent = "";
                            if (effectiveFile == LyricsFileMode.TTML) {
                                fileContent = rawTtml;
                            } else if (effectiveFile == LyricsFileMode.LRC) {
                                fileContent = lrcText;
                            }
                            return new ResolvedLyrics(formatted, fileContent, rawTtml, status, true, offsetApplied);
                        }
                    }
                } catch (Throwable ignored) {
                    // Fall through to inline DB lyrics if encrypted cache failed to decrypt or parse.
                }
            }
        }

        // 2. Fallback: plaintext lyrics column in MediaLibrary.sqlitedb (uploaded / matched tracks)
        if (!meta.inlineLyrics.isEmpty()) {
            String inline = meta.inlineLyrics.trim();
            if (!inline.isEmpty()) {
                boolean looksLrc = inline.contains("[0");
                String status = looksLrc ? RinhaStrings.lyricsDbLrc() : RinhaStrings.lyricsDbPlain();
                String formatted = effectiveEmbed.isEnabled() ? inline : "";
                // Plaintext DB lyrics have no TTML XML, so only write sidecar files in LRC mode.
                String fileContent = effectiveFile == LyricsFileMode.LRC ? inline : "";
                return new ResolvedLyrics(formatted, fileContent, "", status, false, false);
            }
        }

        return ResolvedLyrics.none();
    }

    private static String readUtf8File(File file) throws IOException {
        long len = Math.min(file.length(), MAX_LYRICS_FILE_BYTES);
        byte[] data = new byte[(int) len];
        int offset = 0;
        try (FileInputStream in = new FileInputStream(file)) {
            while (offset < data.length) {
                int read = in.read(data, offset, data.length - offset);
                if (read < 0) {
                    break;
                }
                offset += read;
            }
        }
        return new String(data, 0, offset, StandardCharsets.UTF_8);
    }
}
