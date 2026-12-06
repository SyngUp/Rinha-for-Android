package dev.rinha.android.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Download audio quality presets supported by Apple Music's HLS download pipeline.
 */
public enum DownloadQualityPreset {
    FOLLOW_APP(
        "follow_app",
        -1,
        "跟随原生设置",
        "跟随原生",
        "沿用 Apple Music「音频质量」与杜比下载设置"
    ),
    DOLBY_ATMOS(
        "dolby_atmos",
        4,
        "杜比全景声",
        "杜比全景声",
        "E-AC-3 JOC · 空间音频（非全景声设备可下载）"
    ),
    HI_RES_LOSSLESS(
        "hi_res_lossless",
        3,
        "Hi-Res 无损",
        "Hi-Res 无损",
        "ALAC · 最高 24-bit / 192 kHz 母带级无损"
    ),
    LOSSLESS(
        "lossless",
        2,
        "无损",
        "无损 ALAC",
        "ALAC · 最高 24-bit / 48 kHz CD/高解析无损"
    ),
    HIGH_QUALITY(
        "high_quality",
        1,
        "高质量",
        "高质量 AAC",
        "AAC · 256 kbps · 体积均衡、兼容性最佳"
    ),
    HIGH_EFFICIENCY(
        "high_efficiency",
        0,
        "高效",
        "高效 HE-AAC",
        "HE-AAC · 64 kbps · 极省空间"
    );

    private static final List<DownloadQualityPreset> PICKER_PRESETS = Collections.unmodifiableList(
        Arrays.asList(
            DOLBY_ATMOS,
            HI_RES_LOSSLESS,
            LOSSLESS,
            HIGH_QUALITY,
            HIGH_EFFICIENCY
        )
    );

    private static final List<DownloadQualityPreset> DEFAULT_SETTING_PRESETS = Collections.unmodifiableList(
        Arrays.asList(
            FOLLOW_APP,
            DOLBY_ATMOS,
            HI_RES_LOSSLESS,
            LOSSLESS,
            HIGH_QUALITY,
            HIGH_EFFICIENCY
        )
    );

    private static final List<DownloadQualityPreset> ATMOS_FALLBACK_PRESETS = Collections.unmodifiableList(
        Arrays.asList(
            HI_RES_LOSSLESS,
            LOSSLESS,
            HIGH_QUALITY
        )
    );

    public final String id;
    public final int audioQualityCode;
    public final String title;
    public final String shortLabel;
    public final String description;

    DownloadQualityPreset(
        String id,
        int audioQualityCode,
        String title,
        String shortLabel,
        String description
    ) {
        this.id = id;
        this.audioQualityCode = audioQualityCode;
        this.title = title;
        this.shortLabel = shortLabel;
        this.description = description;
    }

    public boolean isOverride() {
        return this != FOLLOW_APP;
    }

    public static DownloadQualityPreset fromId(String id, DownloadQualityPreset fallback) {
        if (id != null) {
            String normalized = id.trim();
            for (DownloadQualityPreset preset : values()) {
                if (preset.id.equalsIgnoreCase(normalized) || preset.name().equalsIgnoreCase(normalized)) {
                    return preset;
                }
            }
        }
        return fallback;
    }

    public static List<DownloadQualityPreset> pickerPresets() {
        return PICKER_PRESETS;
    }

    public static List<DownloadQualityPreset> defaultSettingPresets() {
        return DEFAULT_SETTING_PRESETS;
    }

    public static List<DownloadQualityPreset> atmosFallbackPresets() {
        return ATMOS_FALLBACK_PRESETS;
    }

    public DownloadQualityPreset nextAtmosFallback() {
        if (this == HI_RES_LOSSLESS) {
            return LOSSLESS;
        }
        if (this == LOSSLESS) {
            return HIGH_QUALITY;
        }
        return HI_RES_LOSSLESS;
    }
}
