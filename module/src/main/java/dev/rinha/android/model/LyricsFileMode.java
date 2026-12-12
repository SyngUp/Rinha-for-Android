package dev.rinha.android.model;

import dev.rinha.android.i18n.RinhaI18n;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Controls whether a standalone sidecar lyrics file ({@code .lrc} or {@code .ttml})
 * is written alongside each exported M4A file.
 */
public enum LyricsFileMode {
    LRC(
        "lrc",
        ".lrc",
        "application/lrc",
        ".lrc File",
        ".lrc 文件",
        "Save a matching .lrc file next to each exported M4A",
        "导出 M4A 时在同目录另存同名 .lrc 歌词文件"
    ),
    TTML(
        "ttml",
        ".ttml",
        "application/ttml+xml",
        ".ttml File",
        ".ttml 文件",
        "Save the original Apple Music .ttml file next to each M4A",
        "导出 M4A 时在同目录另存 Apple Music 原始 .ttml 文件"
    ),
    OFF(
        "off",
        "",
        "",
        "Off",
        "不保存",
        "Do not save a separate lyrics file",
        "不另存单独的歌词文件"
    );

    public final String id;
    public final String extension;
    public final String mimeType;
    private final String labelEn;
    private final String labelZh;
    private final String descEn;
    private final String descZh;

    LyricsFileMode(
        String id,
        String extension,
        String mimeType,
        String labelEn,
        String labelZh,
        String descEn,
        String descZh
    ) {
        this.id = id;
        this.extension = extension;
        this.mimeType = mimeType;
        this.labelEn = labelEn;
        this.labelZh = labelZh;
        this.descEn = descEn;
        this.descZh = descZh;
    }

    public String label() {
        return RinhaI18n.pick(labelEn, labelZh);
    }

    public String description() {
        return RinhaI18n.pick(descEn, descZh);
    }

    public boolean isEnabled() {
        return this != OFF;
    }

    public static List<LyricsFileMode> allModes() {
        return Arrays.asList(LRC, TTML, OFF);
    }

    public static LyricsFileMode fromId(String id, LyricsFileMode fallback) {
        if (id != null) {
            String normalized = id.trim().toLowerCase(Locale.ROOT);
            for (LyricsFileMode mode : values()) {
                if (mode.id.equals(normalized)) {
                    return mode;
                }
            }
        }
        return fallback == null ? OFF : fallback;
    }
}
