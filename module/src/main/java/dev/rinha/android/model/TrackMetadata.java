package dev.rinha.android.model;

import dev.rinha.android.i18n.RinhaI18n;
import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class TrackMetadata {
    public static final TrackMetadata EMPTY = new TrackMetadata(
        0L, 0L, 0L, 0L,
        "", "", "", "",
        0, 0, 0, 0,
        0, "", "", Collections.emptySet(), "", ""
    );

    public static final TrackMetadata SAMPLE_PREVIEW_ZH = new TrackMetadata(
        0L, 0L, 0L, 0L,
        "曲目名", "专辑名", "艺术家", "艺术家",
        1, 10, 1, 1,
        2026, "", "", Collections.emptySet(), "", ""
    );

    public static final TrackMetadata SAMPLE_PREVIEW_EN = new TrackMetadata(
        0L, 0L, 0L, 0L,
        "Track Title", "Album Name", "Artist", "Artist",
        1, 10, 1, 1,
        2026, "", "", Collections.emptySet(), "", ""
    );

    public static TrackMetadata samplePreview() {
        return RinhaI18n.isChinese() ? SAMPLE_PREVIEW_ZH : SAMPLE_PREVIEW_EN;
    }

    public final long itemPid;
    public final long albumPid;
    public final long itemArtistPid;
    public final long albumArtistPid;
    public final String title;
    public final String album;
    public final String artist;
    public final String albumArtist;
    public final int trackNumber;
    public final int trackCount;
    public final int discNumber;
    public final int discCount;
    public final int year;
    public final String genre;
    public final String coverPath;
    public final Set<Long> playlistPids;
    public final String lyricsFilePath;
    public final String inlineLyrics;

    public TrackMetadata(
        long itemPid,
        long albumPid,
        long itemArtistPid,
        long albumArtistPid,
        String title,
        String album,
        String artist,
        String albumArtist,
        int trackNumber,
        int trackCount,
        int discNumber,
        int discCount,
        int year,
        String genre,
        String coverPath,
        Set<Long> playlistPids
    ) {
        this(
            itemPid, albumPid, itemArtistPid, albumArtistPid,
            title, album, artist, albumArtist,
            trackNumber, trackCount, discNumber, discCount,
            year, genre, coverPath, playlistPids, "", ""
        );
    }

    public TrackMetadata(
        long itemPid,
        long albumPid,
        long itemArtistPid,
        long albumArtistPid,
        String title,
        String album,
        String artist,
        String albumArtist,
        int trackNumber,
        int trackCount,
        int discNumber,
        int discCount,
        int year,
        String genre,
        String coverPath,
        Set<Long> playlistPids,
        String lyricsFilePath,
        String inlineLyrics
    ) {
        this.itemPid = itemPid;
        this.albumPid = albumPid;
        this.itemArtistPid = itemArtistPid;
        this.albumArtistPid = albumArtistPid;
        this.title = nonNull(title);
        this.album = nonNull(album);
        this.artist = nonNull(artist);
        this.albumArtist = nonNull(albumArtist);
        this.trackNumber = Math.max(0, trackNumber);
        this.trackCount = Math.max(0, trackCount);
        this.discNumber = Math.max(0, discNumber);
        this.discCount = Math.max(0, discCount);
        this.year = Math.max(0, year);
        this.genre = nonNull(genre);
        this.coverPath = nonNull(coverPath);
        if (playlistPids == null || playlistPids.isEmpty()) {
            this.playlistPids = Collections.emptySet();
        } else {
            this.playlistPids = Collections.unmodifiableSet(new HashSet<>(playlistPids));
        }
        this.lyricsFilePath = nonNull(lyricsFilePath);
        this.inlineLyrics = inlineLyrics == null ? "" : inlineLyrics.trim();
    }

    public boolean hasLocalLyrics() {
        return !lyricsFilePath.isEmpty() || !inlineLyrics.isEmpty();
    }

    /**
     * Flat directory filename: {@code 1-01. 曲目名 - 艺术家}.
     */
    public String outputBaseName(String fallbackName) {
        if (title.isEmpty()) {
            return sanitizeFileName(stripMediaExtension(fallbackName));
        }
        StringBuilder name = new StringBuilder();
        if (trackNumber > 0) {
            int disc = discNumber > 0 ? discNumber : 1;
            name.append(String.format(Locale.US, "%d-%02d. ", disc, trackNumber));
        }
        name.append(title);
        String artistName = !artist.isEmpty() ? artist : albumArtist;
        if (!artistName.isEmpty()) {
            name.append(" - ").append(artistName);
        }
        return sanitizeFileName(name.toString());
    }

    /**
     * Organized folder filename under {@code 艺人/专辑/}: {@code 01. 曲目名} or {@code 1-01. 曲目名}.
     */
    public String organizedTrackFileName(String fallbackName) {
        if (title.isEmpty()) {
            return sanitizeFileName(stripMediaExtension(fallbackName));
        }
        StringBuilder name = new StringBuilder();
        if (discCount > 1 && discNumber > 0 && trackNumber > 0) {
            name.append(String.format(Locale.US, "%d-%02d. ", discNumber, trackNumber));
        } else if (trackNumber > 0) {
            name.append(String.format(Locale.US, "%02d. ", trackNumber));
        }
        name.append(title);
        return sanitizeFileName(name.toString());
    }

    public String formatDiscTrack() {
        if (trackNumber <= 0) {
            return "";
        }
        int disc = discNumber > 0 ? discNumber : 1;
        return String.format(Locale.US, "%d-%02d", disc, trackNumber);
    }

    public String previewPath(String rootCompactLabel, boolean organizeByFolder, String fallbackName) {
        return previewPath(rootCompactLabel, organizeByFolder, fallbackName, LyricsFileMode.OFF);
    }

    public String previewPath(
        String rootCompactLabel,
        boolean organizeByFolder,
        String fallbackName,
        LyricsFileMode lyricsFileMode
    ) {
        String root = rootCompactLabel == null ? "" : rootCompactLabel.trim();
        while (root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        String prefix = root.isEmpty() ? "" : (root + "/");
        String basePath;
        if (!organizeByFolder) {
            basePath = prefix + outputBaseName(fallbackName);
        } else {
            String artistDirName = sanitizeFolderName(!albumArtist.isEmpty() ? albumArtist : artist, "Unknown Artist");
            String albumDirName = sanitizeFolderName(album, "Unknown Album");
            basePath = prefix + artistDirName + "/" + albumDirName + "/" + organizedTrackFileName(fallbackName);
        }
        if (lyricsFileMode != null && lyricsFileMode.isEnabled()) {
            return basePath + ".m4a\n" + basePath + lyricsFileMode.extension;
        }
        return basePath + ".m4a";
    }

    public File resolveOutputFile(File rootDirectory, String fallbackName, boolean organizeByFolder) {
        if (!organizeByFolder) {
            return new File(rootDirectory, outputBaseName(fallbackName) + ".m4a");
        }
        String artistDirName = sanitizeFolderName(!albumArtist.isEmpty() ? albumArtist : artist, "Unknown Artist");
        String albumDirName = sanitizeFolderName(album, "Unknown Album");
        File dir = new File(new File(rootDirectory, artistDirName), albumDirName);
        return new File(dir, organizedTrackFileName(fallbackName) + ".m4a");
    }

    public static File resolveSidecarLyricsFile(File m4aTarget, LyricsFileMode lyricsFileMode) {
        if (m4aTarget == null || lyricsFileMode == null || !lyricsFileMode.isEnabled()) {
            return null;
        }
        String name = m4aTarget.getName();
        String base = name.toLowerCase(Locale.ROOT).endsWith(".m4a")
            ? name.substring(0, name.length() - 4)
            : name;
        return new File(m4aTarget.getParentFile(), base + lyricsFileMode.extension);
    }

    public static String stripMediaExtension(String fileName) {
        if (fileName == null) {
            return "track";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".mp4") || lower.endsWith(".m4a") || lower.endsWith(".m4s")) {
            return fileName.substring(0, fileName.length() - 4);
        }
        if (lower.endsWith(".cmfv")) {
            return fileName.substring(0, fileName.length() - 5);
        }
        return fileName;
    }

    public static String sanitizeFolderName(String raw, String fallback) {
        String cleaned = raw == null ? "" : sanitizeFileName(raw);
        if (cleaned.isEmpty() || "track".equals(cleaned)) {
            return fallback;
        }
        if (cleaned.length() > 80) {
            cleaned = cleaned.substring(0, 80).trim();
        }
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    /**
     * Preserves Unicode song/artist names while stripping filesystem-illegal
     * characters and control codes.
     */
    public static String sanitizeFileName(String raw) {
        if (raw == null) {
            return "track";
        }
        String cleaned = raw.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_")
            .replaceAll("\\s+", " ")
            .trim();
        while (cleaned.endsWith(".")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        if (cleaned.length() > 140) {
            cleaned = cleaned.substring(0, 140).trim();
        }
        return cleaned.isEmpty() ? "track" : cleaned;
    }

    /**
     * Prefers actual album artwork (album_pid) over artist portrait (album_artist_pid).
     */
    public static String resolveCoverPath(long albumPid, long albumArtistPid, String imageDirectory) {
        String albumCover = resolveCoverInPidDir(albumPid, imageDirectory);
        if (!albumCover.isEmpty()) {
            return albumCover;
        }
        return resolveCoverInPidDir(albumArtistPid, imageDirectory);
    }

    private static String resolveCoverInPidDir(long pid, String imageDirectory) {
        if (pid == 0L || imageDirectory == null || imageDirectory.isEmpty()) {
            return "";
        }
        File dir = new File(imageDirectory, Long.toString(pid));
        if (!dir.isDirectory()) {
            return "";
        }
        File preferred = new File(dir, "600x600bb.jpg");
        if (preferred.isFile() && preferred.length() > 0) {
            return preferred.getAbsolutePath();
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return "";
        }
        File largest = null;
        for (File file : files) {
            if (!file.isFile() || file.length() == 0) {
                continue;
            }
            String lower = file.getName().toLowerCase(Locale.ROOT);
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")) {
                if (largest == null || file.length() > largest.length()) {
                    largest = file;
                }
            }
        }
        return largest == null ? "" : largest.getAbsolutePath();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value.trim();
    }
}
