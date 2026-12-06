package dev.rinha.android.model;

import dev.rinha.android.i18n.RinhaI18n;
import java.util.Arrays;
import java.util.List;

/**
 * Controls how lyrics are embedded into exported M4A files (iTunes {@code ©lyr} atom).
 */
public enum LyricsEmbedMode {
    LRC("lrc", "LRC", "LRC 歌词", "Standard timed LRC (widely supported by players)", "标准时间轴 LRC（主流播放器通用）"),
    TTML("ttml", "Raw TTML", "TTML 原文", "Original Apple Music TTML XML (word timing & metadata)", "Apple Music 原始 TTML XML（含逐字/翻译元数据）"),
    OFF("off", "Off", "不嵌入", "Do not embed lyrics tags into exported M4A", "导出 M4A 时不写入歌词标签");

    public final String id;
    private final String labelEn;
    private final String labelZh;
    private final String descEn;
    private final String descZh;

    LyricsEmbedMode(String id, String labelEn, String labelZh, String descEn, String descZh) {
        this.id = id;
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
