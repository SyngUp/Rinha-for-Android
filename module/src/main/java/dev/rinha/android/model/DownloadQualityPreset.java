package dev.rinha.android.model;

import dev.rinha.android.i18n.RinhaI18n;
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
        "Follow Apple Music", "跟随原生设置",
        "Native", "跟随原生",
        "Native", "跟随原生",
        "Use Apple Music's Audio Quality & Dolby Atmos download settings",
        "沿用 Apple Music「音频质量」与杜比下载设置"
    ),
    DOLBY_ATMOS(
        "dolby_atmos",
        4,
        "Dolby Atmos", "杜比全景声",
        "Dolby Atmos", "杜比全景声",
        "Atmos", "杜比全景声",
        "E-AC-3 JOC · Spatial Audio (unlocked on non-Atmos devices)",
        "E-AC-3 JOC · 空间音频（非全景声设备可下载）"
    ),
    HI_RES_LOSSLESS(
        "hi_res_lossless",
        3,
        "Hi-Res Lossless", "Hi-Res 无损",
        "Hi-Res", "Hi-Res 无损",
        "Hi-Res", "Hi-Res 无损",
        "ALAC · Up to 24-bit / 192 kHz studio master lossless",
        "ALAC · 最高 24-bit / 192 kHz 母带级无损"
    ),
    LOSSLESS(
        "lossless",
        2,
        "Lossless", "无损",
        "Lossless", "无损 ALAC",
        "Lossless", "无损 ALAC",
        "ALAC · Up to 24-bit / 48 kHz CD & studio lossless",
        "ALAC · 最高 24-bit / 48 kHz CD/高解析无损"
    ),
    HIGH_QUALITY(
        "high_quality",
        1,
        "High Quality", "高质量",
        "AAC 256", "高质量 AAC",
        "AAC 256", "高质量 AAC",
        "AAC · 256 kbps · Balanced file size & universal compatibility",
        "AAC · 256 kbps · 体积均衡、兼容性最佳"
    ),
    HIGH_EFFICIENCY(
        "high_efficiency",
        0,
        "High Efficiency", "高效",
        "HE-AAC", "高效 HE-AAC",
        "HE-AAC", "高效 HE-AAC",
        "HE-AAC · 64 kbps · Minimal storage usage",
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
    private final String titleEn;
    private final String titleZh;
    private final String shortEn;
    private final String shortZh;
    private final String pillEn;
    private final String pillZh;
    private final String descEn;
    private final String descZh;

    DownloadQualityPreset(
        String id,
        int audioQualityCode,
        String titleEn,
        String titleZh,
        String shortEn,
        String shortZh,
        String pillEn,
        String pillZh,
        String descEn,
        String descZh
    ) {
        this.id = id;
        this.audioQualityCode = audioQualityCode;
        this.titleEn = titleEn;
        this.titleZh = titleZh;
        this.shortEn = shortEn;
        this.shortZh = shortZh;
        this.pillEn = pillEn;
        this.pillZh = pillZh;
        this.descEn = descEn;
        this.descZh = descZh;
    }

    public String title() {
        return RinhaI18n.pick(titleEn, titleZh);
    }

    public String shortLabel() {
        return RinhaI18n.pick(shortEn, shortZh);
    }

    public String pillLabel() {
        return RinhaI18n.pick(pillEn, pillZh);
    }

    public String description() {
        return RinhaI18n.pick(descEn, descZh);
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
