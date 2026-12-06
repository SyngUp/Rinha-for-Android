package dev.rinha.android.model;

import java.util.Arrays;
import java.util.List;

/**
 * Controls how lyrics are embedded into exported M4A files (iTunes {@code ©lyr} atom).
 */
public enum LyricsEmbedMode {
    LRC("lrc", "LRC 歌词", "标准时间轴 LRC（主流播放器通用）"),
    TTML("ttml", "TTML 原文", "Apple Music 原始 TTML XML（含逐字/翻译元数据）"),
    OFF("off", "不嵌入", "导出 M4A 时不写入歌词标签");

    public final String id;
    public final String label;
    public final String description;

    LyricsEmbedMode(String id, String label, String description) {
        this.id = id;
        this.label = label;
        this.description = description;
    }

    public boolean isEnabled() {
        return this != OFF;
    }

    public static List<LyricsEmbedMode> allModes() {
        return Arrays.asList(LRC, TTML, OFF);
    }

    public static LyricsEmbedMode fromId(String id, LyricsEmbedMode fallback) {
        if (id != null) {
            String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
            for (LyricsEmbedMode mode : values()) {
                if (mode.id.equals(normalized)) {
                    return mode;
                }
            }
        }
        return fallback == null ? LRC : fallback;
    }
}
