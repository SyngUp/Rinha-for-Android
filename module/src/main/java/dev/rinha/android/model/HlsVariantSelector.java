package dev.rinha.android.model;

import dev.rinha.android.i18n.RinhaI18n;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java HLS variant selection engine matching Apple Music's HLS master playlist
 * formats (Dolby Atmos E-AC-3 JOC, Hi-Res ALAC, Lossless ALAC, AAC 256k, HE-AAC 64k)
 * with configurable Dolby Atmos fallback and non-Atmos device unlock.
 */
public final class HlsVariantSelector {
    public static final int AUDIO_QUALITY_HIGH_EFFICIENCY = 0;
    public static final int AUDIO_QUALITY_HIGH_QUALITY = 1;
    public static final int AUDIO_QUALITY_LOSSLESS = 2;
    public static final int AUDIO_QUALITY_HI_RES_LOSSLESS = 3;
    public static final int AUDIO_QUALITY_DOLBY_ATMOS = 4;
    public static final int AUDIO_QUALITY_DOLBY_AUDIO = 5;

    private static final int LOSSLESS_MAX_SAMPLE_RATE = 48000;

    private HlsVariantSelector() {}

    public static final class VariantCandidate<K> {
        public final K key;
        public final String audioGroupId;
        public final String codecs;
        public final int bitrate;
        public final int sampleRate;

        public VariantCandidate(K key, String audioGroupId, String codecs, int bitrate, int sampleRate) {
            this.key = key;
            this.audioGroupId = audioGroupId == null ? "" : audioGroupId;
            this.codecs = codecs == null ? "" : codecs;
            this.bitrate = Math.max(0, bitrate);
            this.sampleRate = Math.max(0, sampleRate);
        }
    }

    public static final class SelectionResult<K> {
        public final VariantCandidate<K> chosen;
        public final int audioQualityCode;
        public final DownloadQualityPreset requestedPreset;
        public final boolean fellBackFromAtmos;
        public final boolean fellBackFromLossless;
        public final String actualSummary;

        SelectionResult(
            VariantCandidate<K> chosen,
            int audioQualityCode,
            DownloadQualityPreset requestedPreset,
            boolean fellBackFromAtmos,
            boolean fellBackFromLossless,
            String actualSummary
        ) {
            this.chosen = chosen;
            this.audioQualityCode = audioQualityCode;
            this.requestedPreset = requestedPreset;
            this.fellBackFromAtmos = fellBackFromAtmos;
            this.fellBackFromLossless = fellBackFromLossless;
            this.actualSummary = actualSummary;
        }
    }

    public static <K> SelectionResult<K> select(
        DownloadQualityPreset requested,
        DownloadQualityPreset atmosFallback,
        List<VariantCandidate<K>> variants
    ) {
        if (variants == null || variants.isEmpty() || requested == null || !requested.isOverride()) {
            return null;
        }
        DownloadQualityPreset safeAtmosFallback = normalizeAtmosFallback(atmosFallback);

        switch (requested) {
            case DOLBY_ATMOS: {
                VariantCandidate<K> atmos = pickBestAtmos(variants);
                if (atmos != null) {
                    return buildResult(atmos, AUDIO_QUALITY_DOLBY_ATMOS, requested, false, false);
                }
                SelectionResult<K> fb = selectNonAtmos(safeAtmosFallback, variants, requested, true);
                if (fb != null) {
                    return fb;
                }
                return fallbackAny(variants, requested, true, false);
            }
            case HI_RES_LOSSLESS:
            case LOSSLESS:
            case HIGH_QUALITY:
            case HIGH_EFFICIENCY: {
                SelectionResult<K> res = selectNonAtmos(requested, variants, requested, false);
                if (res != null) {
                    return res;
                }
                return fallbackAny(variants, requested, false, isLosslessPreset(requested));
            }
            default:
                return null;
        }
    }

    private static <K> SelectionResult<K> selectNonAtmos(
        DownloadQualityPreset target,
        List<VariantCandidate<K>> variants,
        DownloadQualityPreset originalRequest,
        boolean fromAtmosFallback
    ) {
        if (target == DownloadQualityPreset.HI_RES_LOSSLESS) {
            VariantCandidate<K> hiRes = pickBestAlac(variants, true);
            if (hiRes != null) {
                return buildResult(hiRes, AUDIO_QUALITY_HI_RES_LOSSLESS, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> lossless = pickBestAlac(variants, false);
            if (lossless != null) {
                return buildResult(lossless, AUDIO_QUALITY_LOSSLESS, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> aac = pickBestAac(variants, "mp4a.40.2", false);
            if (aac != null) {
                return buildResult(aac, AUDIO_QUALITY_HIGH_QUALITY, originalRequest, fromAtmosFallback, true);
            }
            VariantCandidate<K> heAac = pickBestAac(variants, "mp4a.40.5", false);
            if (heAac != null) {
                return buildResult(heAac, AUDIO_QUALITY_HIGH_EFFICIENCY, originalRequest, fromAtmosFallback, true);
            }
            return null;
        }

        if (target == DownloadQualityPreset.LOSSLESS) {
            VariantCandidate<K> lossless = pickBestAlac(variants, false);
            if (lossless != null) {
                return buildResult(lossless, AUDIO_QUALITY_LOSSLESS, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> hiRes = pickBestAlac(variants, true);
            if (hiRes != null) {
                return buildResult(hiRes, AUDIO_QUALITY_HI_RES_LOSSLESS, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> aac = pickBestAac(variants, "mp4a.40.2", false);
            if (aac != null) {
                return buildResult(aac, AUDIO_QUALITY_HIGH_QUALITY, originalRequest, fromAtmosFallback, true);
            }
            VariantCandidate<K> heAac = pickBestAac(variants, "mp4a.40.5", false);
            if (heAac != null) {
                return buildResult(heAac, AUDIO_QUALITY_HIGH_EFFICIENCY, originalRequest, fromAtmosFallback, true);
            }
            return null;
        }

        if (target == DownloadQualityPreset.HIGH_QUALITY) {
            VariantCandidate<K> aac = pickBestAac(variants, "mp4a.40.2", false);
            if (aac != null) {
                return buildResult(aac, AUDIO_QUALITY_HIGH_QUALITY, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> anyAac = pickBestAac(variants, "mp4a.40.2", true);
            if (anyAac != null) {
                return buildResult(anyAac, AUDIO_QUALITY_HIGH_QUALITY, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> heAac = pickBestAac(variants, "mp4a.40.5", false);
            if (heAac != null) {
                return buildResult(heAac, AUDIO_QUALITY_HIGH_EFFICIENCY, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> lossless = pickBestAlac(variants, false);
            if (lossless != null) {
                return buildResult(lossless, AUDIO_QUALITY_LOSSLESS, originalRequest, fromAtmosFallback, false);
            }
            return null;
        }

        if (target == DownloadQualityPreset.HIGH_EFFICIENCY) {
            VariantCandidate<K> heAac = pickBestAac(variants, "mp4a.40.5", false);
            if (heAac != null) {
                return buildResult(heAac, AUDIO_QUALITY_HIGH_EFFICIENCY, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> anyHeAac = pickBestAac(variants, "mp4a.40.5", true);
            if (anyHeAac != null) {
                return buildResult(anyHeAac, AUDIO_QUALITY_HIGH_EFFICIENCY, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> lowAac = pickLowestAac(variants, "mp4a.40.2", false);
            if (lowAac != null) {
                return buildResult(lowAac, AUDIO_QUALITY_HIGH_QUALITY, originalRequest, fromAtmosFallback, false);
            }
            VariantCandidate<K> anyAac = pickLowestAac(variants, "mp4a.40.2", true);
            if (anyAac != null) {
                return buildResult(anyAac, AUDIO_QUALITY_HIGH_QUALITY, originalRequest, fromAtmosFallback, false);
            }
            return null;
        }

        return null;
    }

    private static <K> SelectionResult<K> fallbackAny(
        List<VariantCandidate<K>> variants,
        DownloadQualityPreset originalRequest,
        boolean fromAtmosFallback,
        boolean fromLosslessFallback
    ) {
        VariantCandidate<K> best = null;
        for (VariantCandidate<K> candidate : variants) {
            if (candidate == null || candidate.key == null) {
                continue;
            }
            if (best == null || candidate.bitrate > best.bitrate) {
                best = candidate;
            }
        }
        if (best == null) {
            return null;
        }
        int code = inferQualityCode(best);
        return buildResult(best, code, originalRequest, fromAtmosFallback, fromLosslessFallback);
    }

    private static <K> VariantCandidate<K> pickBestAtmos(List<VariantCandidate<K>> variants) {
        VariantCandidate<K> exactJoc = null;
        VariantCandidate<K> taggedEc3 = null;
        for (VariantCandidate<K> v : variants) {
            if (v == null || v.key == null) {
                continue;
            }
            String codec = v.codecs.toLowerCase(Locale.ROOT);
            String group = v.audioGroupId.toLowerCase(Locale.ROOT);
            if ("ec+3".equals(codec)) {
                if (exactJoc == null || v.bitrate > exactJoc.bitrate) {
                    exactJoc = v;
                }
            } else if ("ec-3".equals(codec) && (group.contains("atmos") || group.contains("joc"))) {
                if (taggedEc3 == null || v.bitrate > taggedEc3.bitrate) {
                    taggedEc3 = v;
                }
            }
        }
        return exactJoc != null ? exactJoc : taggedEc3;
    }

    private static <K> VariantCandidate<K> pickBestAlac(List<VariantCandidate<K>> variants, boolean hiResOnly) {
        VariantCandidate<K> best = null;
        for (VariantCandidate<K> v : variants) {
            if (v == null || v.key == null) {
                continue;
            }
            if (!"alac".equalsIgnoreCase(v.codecs)) {
                continue;
            }
            if (hiResOnly) {
                if (v.sampleRate <= LOSSLESS_MAX_SAMPLE_RATE) {
                    continue;
                }
            } else {
                if (v.sampleRate > LOSSLESS_MAX_SAMPLE_RATE) {
                    continue;
                }
            }
            if (best == null
                || v.sampleRate > best.sampleRate
                || (v.sampleRate == best.sampleRate && v.bitrate > best.bitrate)) {
                best = v;
            }
        }
        return best;
    }

    private static <K> VariantCandidate<K> pickBestAac(
        List<VariantCandidate<K>> variants,
        String codecExact,
        boolean allowSpatialMix
    ) {
        VariantCandidate<K> best = null;
        for (VariantCandidate<K> v : variants) {
            if (v == null || v.key == null) {
                continue;
            }
            if (!codecExact.equalsIgnoreCase(v.codecs)) {
                continue;
            }
            if (!allowSpatialMix && isDownmixOrBinaural(v.audioGroupId)) {
                continue;
            }
            if (best == null || v.bitrate > best.bitrate) {
                best = v;
            }
        }
        return best;
    }

    private static <K> VariantCandidate<K> pickLowestAac(
        List<VariantCandidate<K>> variants,
        String codecExact,
        boolean allowSpatialMix
    ) {
        VariantCandidate<K> best = null;
        for (VariantCandidate<K> v : variants) {
            if (v == null || v.key == null) {
                continue;
            }
            if (!codecExact.equalsIgnoreCase(v.codecs)) {
                continue;
            }
            if (!allowSpatialMix && isDownmixOrBinaural(v.audioGroupId)) {
                continue;
            }
            if (best == null || (v.bitrate > 0 && (best.bitrate <= 0 || v.bitrate < best.bitrate))) {
                best = v;
            }
        }
        return best;
    }

    private static boolean isDownmixOrBinaural(String audioGroupId) {
        if (audioGroupId == null || audioGroupId.isEmpty()) {
            return false;
        }
        String lower = audioGroupId.toLowerCase(Locale.ROOT);
        return lower.contains("downmix") || lower.contains("binaural");
    }

    private static boolean isLosslessPreset(DownloadQualityPreset preset) {
        return preset == DownloadQualityPreset.LOSSLESS || preset == DownloadQualityPreset.HI_RES_LOSSLESS;
    }

    private static DownloadQualityPreset normalizeAtmosFallback(DownloadQualityPreset fallback) {
        if (fallback == DownloadQualityPreset.HI_RES_LOSSLESS
            || fallback == DownloadQualityPreset.LOSSLESS
            || fallback == DownloadQualityPreset.HIGH_QUALITY) {
            return fallback;
        }
        return DownloadQualityPreset.LOSSLESS;
    }

    private static int inferQualityCode(VariantCandidate<?> v) {
        String codec = v.codecs.toLowerCase(Locale.ROOT);
        if ("ec+3".equals(codec)) {
            return AUDIO_QUALITY_DOLBY_ATMOS;
        }
        if ("ec-3".equals(codec) || "ac-3".equals(codec)) {
            return AUDIO_QUALITY_DOLBY_AUDIO;
        }
        if ("alac".equals(codec)) {
            return v.sampleRate > LOSSLESS_MAX_SAMPLE_RATE
                ? AUDIO_QUALITY_HI_RES_LOSSLESS
                : AUDIO_QUALITY_LOSSLESS;
        }
        if ("mp4a.40.5".equals(codec)) {
            return AUDIO_QUALITY_HIGH_EFFICIENCY;
        }
        return AUDIO_QUALITY_HIGH_QUALITY;
    }

    private static <K> SelectionResult<K> buildResult(
        VariantCandidate<K> chosen,
        int qualityCode,
        DownloadQualityPreset requested,
        boolean fellBackFromAtmos,
        boolean fellBackFromLossless
    ) {
        String summary = formatSummary(chosen, qualityCode);
        return new SelectionResult<>(
            chosen,
            qualityCode,
            requested,
            fellBackFromAtmos,
            fellBackFromLossless,
            summary
        );
    }

    public static String formatSummary(VariantCandidate<?> v, int qualityCode) {
        int kbps = v.bitrate > 0 ? Math.round(v.bitrate / 1000.0f) : 0;
        String sr = formatSampleRate(v.sampleRate);
        boolean zh = RinhaI18n.isChinese();
        switch (qualityCode) {
            case AUDIO_QUALITY_DOLBY_ATMOS: {
                String name = zh ? "杜比全景声" : "Dolby Atmos";
                return kbps > 0 ? (name + " (" + kbps + " kbps)") : name;
            }
            case AUDIO_QUALITY_HI_RES_LOSSLESS: {
                String name = zh ? "Hi-Res 无损" : "Hi-Res Lossless";
                return !sr.isEmpty() ? (name + " (" + sr + ")") : name;
            }
            case AUDIO_QUALITY_LOSSLESS: {
                String name = zh ? "无损 ALAC" : "Lossless ALAC";
                return !sr.isEmpty() ? (name + " (" + sr + ")") : name;
            }
            case AUDIO_QUALITY_HIGH_EFFICIENCY: {
                String name = zh ? "高效 HE-AAC" : "High Efficiency HE-AAC";
                return kbps > 0 ? (name + " (" + kbps + " kbps)") : name;
            }
            case AUDIO_QUALITY_DOLBY_AUDIO: {
                String name = zh ? "杜比音频" : "Dolby Audio";
                return kbps > 0 ? (name + " (" + kbps + " kbps)") : name;
            }
            default: {
                String name = zh ? "高质量 AAC" : "High Quality AAC";
                return kbps > 0 ? (name + " (" + kbps + " kbps)") : name;
            }
        }
    }

    private static String formatSampleRate(int sampleRate) {
        if (sampleRate <= 0) {
            return "";
        }
        if (sampleRate % 1000 == 0) {
            return (sampleRate / 1000) + " kHz";
        }
        return String.format(Locale.US, "%.1f kHz", sampleRate / 1000.0);
    }
}
