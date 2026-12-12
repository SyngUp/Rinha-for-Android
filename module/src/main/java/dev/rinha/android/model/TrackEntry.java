package dev.rinha.android.model;

import java.io.File;
import java.util.Locale;

public final class TrackEntry {
    public static final int CONTENT_TYPE_SONG = 1;
    public static final int CONTENT_TYPE_ALBUM = 3;
    public static final int CONTENT_TYPE_PLAYLIST = 5;
    public static final int CONTENT_TYPE_ARTIST = 6;

    public final File mediaFile;
    public final File contentKeyFile;
    public final TrackMetadata metadata;
    public final long fileSizeBytes;
    public final AudioFormatInfo audioFormat;

    public TrackEntry(File mediaFile, File contentKeyFile, TrackMetadata metadata) {
        this.mediaFile = mediaFile;
        this.contentKeyFile = contentKeyFile;
        this.metadata = metadata == null ? TrackMetadata.EMPTY : metadata;
        this.fileSizeBytes = mediaFile != null && mediaFile.isFile() ? mediaFile.length() : 0L;
        this.audioFormat = AudioFormatInfo.probe(mediaFile);
    }

    public String qualityLabel() {
        return audioFormat.shortLabel();
    }

    public String displayLabel() {
        return metadata.outputBaseName(mediaFile.getName());
    }

    public String shortTitle() {
        return metadata.title.isEmpty() ? TrackMetadata.stripMediaExtension(mediaFile.getName()) : metadata.title;
    }

    public File resolveOutputFile(File rootDirectory, boolean organizeByFolder) {
        return metadata.resolveOutputFile(rootDirectory, mediaFile.getName(), organizeByFolder);
    }

    public File resolveLyricsFile(File rootDirectory, boolean organizeByFolder, LyricsFileMode lyricsFileMode) {
        return TrackMetadata.resolveSidecarLyricsFile(resolveOutputFile(rootDirectory, organizeByFolder), lyricsFileMode);
    }

    public boolean isExported(File rootDirectory, boolean organizeByFolder) {
        File target = resolveOutputFile(rootDirectory, organizeByFolder);
        return target.isFile() && target.length() > 0;
    }

    /**
     * Matches Apple Music DownloadedMusicViewModel contentType + persistentId.
     */
    public boolean matchesContent(int contentType, long persistentId) {
        if (persistentId == 0L) {
            return false;
        }
        if (contentType == CONTENT_TYPE_ARTIST) {
            return metadata.albumArtistPid == persistentId || metadata.itemArtistPid == persistentId;
        }
        if (contentType == CONTENT_TYPE_ALBUM) {
            return metadata.albumPid == persistentId;
        }
        if (contentType == CONTENT_TYPE_PLAYLIST) {
            return metadata.playlistPids.contains(persistentId);
        }
        return metadata.itemPid == persistentId;
    }

    public String formatFileSize() {
        if (fileSizeBytes <= 0) {
            return "";
        }
        if (fileSizeBytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", fileSizeBytes / (1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.0f KB", fileSizeBytes / 1024.0);
    }
}
