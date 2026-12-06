package dev.rinha.android.model;

import java.io.File;
import java.util.Collections;
import java.util.List;

public final class ScanResult {
    public final File scanRoot;
    public final String androidId;
    public final int totalFiles;
    public final int mediaCount;
    public final List<TrackEntry> tracks;
    public final String summaryText;

    public ScanResult(
        File scanRoot,
        String androidId,
        int totalFiles,
        int mediaCount,
        List<TrackEntry> tracks,
        String summaryText
    ) {
        this.scanRoot = scanRoot;
        this.androidId = androidId == null ? "" : androidId;
        this.totalFiles = totalFiles;
        this.mediaCount = mediaCount;
        this.tracks = tracks == null ? Collections.emptyList() : Collections.unmodifiableList(tracks);
        this.summaryText = summaryText == null ? "" : summaryText;
    }
}
