package dev.rinha.android.model;

import dev.rinha.android.i18n.RinhaI18n;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Probes real audio codec / bit-depth / sample-rate information directly from
 * Apple Music fMP4 container headers ({@code moov/trak/mdia/minf/stbl/stsd}),
 * with graceful fallback to filename heuristics.
 *
 * <p>Human-readable labels are computed dynamically against {@link RinhaI18n} so
 * live language switching updates all track badges without re-scanning disk caches.
 */
public final class AudioFormatInfo {
    public static final int CATEGORY_HIRES_ALAC = 1;
    public static final int CATEGORY_ALAC = 2;
    public static final int CATEGORY_ATMOS = 3;
    public static final int CATEGORY_DOLBY = 4;
    public static final int CATEGORY_AAC = 5;
    public static final int CATEGORY_OTHER = 6;

    private static final int MAX_PROBE_BYTES = 128 * 1024;
    private static final int MAX_TOP_BOXES = 24;

    public static final AudioFormatInfo UNKNOWN = new AudioFormatInfo(
        "",
        CATEGORY_OTHER,
        "",
        0,
        0,
        0,
        false
    );

    public static final class QualityCounts {
        public final int hiRes;
        public final int alac;
        public final int atmos;
        public final int dolby;
        public final int aac;
        public final int other;
        public final int total;

        QualityCounts(int hiRes, int alac, int atmos, int dolby, int aac, int other) {
            this.hiRes = hiRes;
            this.alac = alac;
            this.atmos = atmos;
            this.dolby = dolby;
            this.aac = aac;
            this.other = other;
            this.total = hiRes + alac + atmos + dolby + aac + other;
        }
    }

    public final String codec;
    public final int category;
    public final String codecTag;
    public final int bitDepth;
    public final int sampleRate;
    public final int channels;
    public final boolean highEfficiencyAac;

    public AudioFormatInfo(
        String codec,
        int category,
        String codecTag,
        int bitDepth,
        int sampleRate,
        int channels,
        boolean highEfficiencyAac
    ) {
        this.codec = codec == null ? "" : codec;
        this.category = category;
        this.codecTag = codecTag == null ? "" : codecTag;
        this.bitDepth = Math.max(0, bitDepth);
        this.sampleRate = Math.max(0, sampleRate);
        this.channels = Math.max(0, channels);
        this.highEfficiencyAac = highEfficiencyAac;
    }

    public String shortLabel() {
        boolean zh = RinhaI18n.isChinese();
        switch (category) {
            case CATEGORY_HIRES_ALAC:
                return "Hi-Res ALAC";
            case CATEGORY_ALAC:
                return zh ? "ALAC 无损" : "ALAC Lossless";
            case CATEGORY_ATMOS:
                return zh ? "杜比全景声" : "Dolby Atmos";
            case CATEGORY_DOLBY:
                return zh ? "杜比音效" : "Dolby Audio";
            case CATEGORY_AAC:
                return highEfficiencyAac ? "HE-AAC" : "AAC";
            default:
                return zh ? "M4A 音频" : "M4A Audio";
        }
    }

    public String compactBadge() {
        if ((category == CATEGORY_HIRES_ALAC || category == CATEGORY_ALAC) && bitDepth > 0 && sampleRate > 0) {
            String prefix = category == CATEGORY_HIRES_ALAC ? "Hi-Res " : "ALAC ";
            return prefix + bitDepth + "/" + formatKhz(sampleRate) + "kHz";
        }
        return shortLabel();
    }

    public String detailLabel() {
        String shortLbl = shortLabel();
        switch (category) {
            case CATEGORY_HIRES_ALAC:
            case CATEGORY_ALAC:
                if (bitDepth > 0 && sampleRate > 0) {
                    return shortLbl + " · " + bitDepth + "-bit / " + formatKhz(sampleRate) + " kHz";
                }
                return shortLbl;
            case CATEGORY_ATMOS:
            case CATEGORY_DOLBY: {
                String tag = codecTag.isEmpty() ? (category == CATEGORY_ATMOS ? "E-AC-3 JOC" : "AC-3") : codecTag;
                if (sampleRate > 0) {
                    return shortLbl + " · " + tag + " · " + formatKhz(sampleRate) + " kHz";
                }
                return shortLbl + " · " + tag;
            }
            case CATEGORY_AAC:
                if (sampleRate > 0) {
                    return shortLbl + " · " + formatKhz(sampleRate) + " kHz";
                }
                return shortLbl;
            default:
                return shortLbl;
        }
    }

    public static AudioFormatInfo probe(File mediaFile) {
        if (mediaFile == null) {
            return UNKNOWN;
        }
        String fileName = mediaFile.getName();
        if (mediaFile.isFile() && mediaFile.length() >= 32) {
            AudioFormatInfo probed = probeContainer(mediaFile, fileName);
            if (probed != null) {
                return probed;
            }
        }
        return fromFileName(fileName);
    }

    public static AudioFormatInfo probeBytes(byte[] data, String fileName) {
        if (data != null && data.length >= 32) {
            AudioFormatInfo probed = parseMoovContainer(data, 0, data.length, fileName);
            if (probed != null) {
                return probed;
            }
        }
        return fromFileName(fileName);
    }

    public static QualityCounts countByCategory(List<TrackEntry> tracks) {
        if (tracks == null || tracks.isEmpty()) {
            return new QualityCounts(0, 0, 0, 0, 0, 0);
        }
        int hiRes = 0;
        int alac = 0;
        int atmos = 0;
        int dolby = 0;
        int aac = 0;
        int other = 0;
        for (TrackEntry track : tracks) {
            int cat = track.audioFormat != null ? track.audioFormat.category : CATEGORY_OTHER;
            switch (cat) {
                case CATEGORY_HIRES_ALAC:
                    hiRes++;
                    break;
                case CATEGORY_ALAC:
                    alac++;
                    break;
                case CATEGORY_ATMOS:
                    atmos++;
                    break;
                case CATEGORY_DOLBY:
                    dolby++;
                    break;
                case CATEGORY_AAC:
                    aac++;
                    break;
                default:
                    other++;
                    break;
            }
        }
        return new QualityCounts(hiRes, alac, atmos, dolby, aac, other);
    }

    /**
     * Builds a concise quality distribution label for a list of tracks, e.g.
     * {@code "2 Hi-Res · 5 ALAC · 3 Atmos · 1 AAC"} or {@code "2 Hi-Res · 5 ALAC · 3 全景声 · 1 AAC"}.
     */
    public static String formatQualityMix(List<TrackEntry> tracks) {
        QualityCounts c = countByCategory(tracks);
        if (c.total == 0) {
            return "";
        }
        boolean zh = RinhaI18n.isChinese();
        StringBuilder sb = new StringBuilder();
        appendCount(sb, c.hiRes, "Hi-Res");
        appendCount(sb, c.alac, "ALAC");
        appendCount(sb, c.atmos, zh ? "全景声" : "Atmos");
        appendCount(sb, c.dolby, zh ? "杜比" : "Dolby");
        appendCount(sb, c.aac, "AAC");
        appendCount(sb, c.other, zh ? "其他" : "Other");
        return sb.toString();
    }

    private static void appendCount(StringBuilder sb, int count, String label) {
        if (count <= 0) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(" · ");
        }
        sb.append(count).append(' ').append(label);
    }

    private static AudioFormatInfo probeContainer(File mediaFile, String fileName) {
        try (RandomAccessFile raf = new RandomAccessFile(mediaFile, "r")) {
            long fileLen = raf.length();
            long pos = 0L;
            byte[] hdr = new byte[16];
            for (int i = 0; i < MAX_TOP_BOXES && pos + 8 <= fileLen; i++) {
                raf.seek(pos);
                int read = raf.read(hdr, 0, (int) Math.min(16, fileLen - pos));
                if (read < 8) {
                    break;
                }
                long rawSize = u32(hdr, 0);
                String type = fourcc(hdr, 4);
                int headerSize = 8;
                long boxSize;
                if (rawSize == 0) {
                    boxSize = fileLen - pos;
                } else if (rawSize == 1) {
                    if (read < 16) {
                        break;
                    }
                    boxSize = u64(hdr, 8);
                    headerSize = 16;
                } else {
                    boxSize = rawSize;
                }
                if (boxSize < headerSize || pos + boxSize > fileLen) {
                    break;
                }
                if ("moov".equals(type)) {
                    int payloadLen = (int) Math.min(boxSize - headerSize, MAX_PROBE_BYTES);
                    if (payloadLen <= 0) {
                        return null;
                    }
                    byte[] moovPayload = new byte[payloadLen];
                    raf.seek(pos + headerSize);
                    raf.readFully(moovPayload);
                    return parseMoovPayload(moovPayload, 0, moovPayload.length, fileName);
                }
                pos += boxSize;
            }
        } catch (IOException ignored) {
        }
        return null;
    }

    private static AudioFormatInfo parseMoovContainer(byte[] buf, int start, int end, String fileName) {
        BoxSpan moov = findChildBox(buf, start, end, "moov");
        if (moov == null) {
            return null;
        }
        return parseMoovPayload(buf, moov.payloadStart, moov.end, fileName);
    }

    private static AudioFormatInfo parseMoovPayload(byte[] buf, int start, int end, String fileName) {
        int pos = start;
        while (pos + 8 <= end) {
            BoxSpan child = readBox(buf, pos, end);
            if (child == null) {
                break;
            }
            if ("trak".equals(child.type)) {
                AudioFormatInfo info = parseTrak(buf, child.payloadStart, child.end, fileName);
                if (info != null) {
                    return info;
                }
            }
            pos = child.end;
        }
        return null;
    }

    private static AudioFormatInfo parseTrak(byte[] buf, int start, int end, String fileName) {
        BoxSpan mdia = findChildBox(buf, start, end, "mdia");
        if (mdia == null) {
            return null;
        }
        BoxSpan minf = findChildBox(buf, mdia.payloadStart, mdia.end, "minf");
        if (minf == null) {
            return null;
        }
        BoxSpan stbl = findChildBox(buf, minf.payloadStart, minf.end, "stbl");
        if (stbl == null) {
            return null;
        }
        BoxSpan stsd = findChildBox(buf, stbl.payloadStart, stbl.end, "stsd");
        if (stsd == null || stsd.end - stsd.payloadStart < 16) {
            return null;
        }
        long entryCount = u32(buf, stsd.payloadStart + 4);
        int pos = stsd.payloadStart + 8;
        for (int i = 0; i < entryCount && pos + 8 <= stsd.end; i++) {
            BoxSpan entry = readBox(buf, pos, stsd.end);
            if (entry == null) {
                break;
            }
            AudioFormatInfo info = parseSampleEntry(buf, entry, fileName);
            if (info != null) {
                return info;
            }
            pos = entry.end;
        }
        return null;
    }

    private static AudioFormatInfo parseSampleEntry(byte[] buf, BoxSpan entry, String fileName) {
        String entryType = entry.type;
        if ("encv".equals(entryType) || "avc1".equals(entryType) || "hvc1".equals(entryType)
            || "hev1".equals(entryType) || "mp4v".equals(entryType)) {
            return null;
        }
        int payloadStart = entry.payloadStart;
        int payloadLen = entry.end - payloadStart;
        if (payloadLen < 28) {
            return null;
        }

        int version = u16(buf, payloadStart + 8);
        int headSize = version == 1 ? 44 : (version == 2 ? 64 : 28);
        if (payloadLen < headSize) {
            headSize = 28;
        }

        int channels = u16(buf, payloadStart + 16);
        int sampleSize = u16(buf, payloadStart + 18);
        int sampleRate = u16(buf, payloadStart + 24);
        if (version == 2 && payloadLen >= 48) {
            long bits = u64(buf, payloadStart + 32);
            double srDouble = Double.longBitsToDouble(bits);
            if (srDouble > 1000.0 && srDouble < 1_000_000.0) {
                sampleRate = (int) Math.round(srDouble);
            }
            int v2Ch = (int) u32(buf, payloadStart + 40);
            if (v2Ch > 0 && v2Ch <= 32) {
                channels = v2Ch;
            }
        }

        String codec = entryType;
        int alacBits = 0;
        int alacSampleRate = 0;
        int alacChannels = 0;
        boolean hasDec3 = false;
        boolean dec3HasJoc = false;

        int childPos = payloadStart + headSize;
        while (childPos + 8 <= entry.end) {
            BoxSpan child = readBox(buf, childPos, entry.end);
            if (child == null) {
                break;
            }
            if ("sinf".equals(child.type)) {
                BoxSpan frma = findChildBox(buf, child.payloadStart, child.end, "frma");
                if (frma != null && frma.end - frma.payloadStart >= 4) {
                    codec = fourcc(buf, frma.payloadStart);
                }
            } else if ("alac".equals(child.type)) {
                int len = child.end - child.payloadStart;
                // 4-byte version/flags + 24-byte ALACSpecificConfig magic cookie.
                if (len >= 28) {
                    int cookieOff = child.payloadStart + 4;
                    int b = buf[cookieOff + 5] & 0xFF;
                    int ch = buf[cookieOff + 9] & 0xFF;
                    long sr = u32(buf, cookieOff + 20);
                    if (b == 16 || b == 20 || b == 24 || b == 32) {
                        alacBits = b;
                    }
                    if (ch > 0 && ch <= 16) {
                        alacChannels = ch;
                    }
                    if (sr >= 8000 && sr <= 768000) {
                        alacSampleRate = (int) sr;
                    }
                }
            } else if ("dec3".equals(child.type)) {
                hasDec3 = true;
                dec3HasJoc = hasDec3JocExtension(buf, child.payloadStart, child.end);
            }
            childPos = child.end;
        }

        String lowerCodec = codec.toLowerCase(Locale.ROOT);
        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);

        if ("alac".equals(lowerCodec)) {
            int bits = alacBits > 0 ? alacBits : (sampleSize > 0 ? sampleSize : 16);
            int sr = alacSampleRate > 0 ? alacSampleRate : sampleRate;
            int ch = alacChannels > 0 ? alacChannels : channels;
            boolean hiRes = sr > 48000
                || lowerName.contains("gr2304")
                || lowerName.contains("gr4608")
                || lowerName.contains("gr9216")
                || lowerName.contains("hires");
            return new AudioFormatInfo(
                "alac",
                hiRes ? CATEGORY_HIRES_ALAC : CATEGORY_ALAC,
                "ALAC",
                bits,
                sr,
                ch,
                false
            );
        }

        if ("ec-3".equals(lowerCodec) || "ac-3".equals(lowerCodec) || "ac-4".equals(lowerCodec)) {
            boolean isAtmos = dec3HasJoc
                || "ec-3".equals(lowerCodec)
                || "ac-4".equals(lowerCodec)
                || lowerName.contains("atmos")
                || lowerName.contains("joc")
                || lowerName.contains("ec3");
            String tag;
            if ("ec-3".equals(lowerCodec)) {
                tag = (dec3HasJoc || isAtmos) ? "E-AC-3 JOC" : "E-AC-3";
            } else if ("ac-4".equals(lowerCodec)) {
                tag = "AC-4";
            } else {
                tag = "AC-3";
            }
            int sr = sampleRate > 0 ? sampleRate : (hasDec3 ? 48000 : 0);
            return new AudioFormatInfo(
                lowerCodec,
                isAtmos ? CATEGORY_ATMOS : CATEGORY_DOLBY,
                tag,
                0,
                sr,
                channels,
                false
            );
        }

        if ("mp4a".equals(lowerCodec)) {
            boolean isHeAac = lowerName.contains("aach") || lowerName.contains("heaac") || lowerName.contains("gr64");
            return new AudioFormatInfo(
                "mp4a",
                CATEGORY_AAC,
                isHeAac ? "HE-AAC" : "AAC",
                0,
                sampleRate,
                channels,
                isHeAac
            );
        }

        return null;
    }

    /**
     * Parses ETSI TS 102 366 / TS 103 420 {@code dec3} box to detect Dolby Atmos JOC extension.
     */
    private static boolean hasDec3JocExtension(byte[] buf, int start, int end) {
        int len = end - start;
        if (len < 5) {
            return false;
        }
        int numIndSub = buf[start + 1] & 0x07;
        int pos = start + 2;
        for (int s = 0; s <= numIndSub; s++) {
            if (pos + 3 > end) {
                return false;
            }
            int b2 = buf[pos + 2] & 0xFF;
            int numDepSub = (b2 >> 1) & 0x0F;
            pos += 3;
            if (numDepSub > 0) {
                pos += 1;
            }
        }
        if (pos + 2 <= end) {
            int extFlag = buf[pos] & 0x01;
            int complexity = buf[pos + 1] & 0xFF;
            return extFlag == 1 && complexity > 0;
        }
        return false;
    }

    public static AudioFormatInfo fromFileName(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return UNKNOWN;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.contains("gr4608") || lower.contains("gr9216") || lower.contains("gr2304") || lower.contains("hires")) {
            return new AudioFormatInfo("alac", CATEGORY_HIRES_ALAC, "ALAC", 24, 0, 2, false);
        }
        if (lower.contains("alac") || lower.contains("gr1411") || lower.contains("lossless")) {
            return new AudioFormatInfo("alac", CATEGORY_ALAC, "ALAC", 16, 0, 2, false);
        }
        if (lower.contains("ec3") || lower.contains("ec-3") || lower.contains("atmos")
            || lower.contains("joc") || lower.contains("gr768")) {
            return new AudioFormatInfo("ec-3", CATEGORY_ATMOS, "E-AC-3 JOC", 0, 48000, 0, false);
        }
        if (lower.contains("ac3") || lower.contains("ac-3") || lower.contains("gr384")) {
            return new AudioFormatInfo("ac-3", CATEGORY_DOLBY, "AC-3", 0, 48000, 0, false);
        }
        if (lower.contains("aach") || lower.contains("heaac") || lower.contains("gr64")) {
            return new AudioFormatInfo("mp4a", CATEGORY_AAC, "HE-AAC", 0, 0, 2, true);
        }
        if (lower.contains("aac") || lower.contains("mp4a") || lower.contains("gr256")
            || lower.contains("gr128") || lower.contains("256k")) {
            return new AudioFormatInfo("mp4a", CATEGORY_AAC, "AAC", 0, 0, 2, false);
        }
        return UNKNOWN;
    }

    public static String formatKhz(int sampleRate) {
        if (sampleRate <= 0) {
            return "";
        }
        if (sampleRate % 1000 == 0) {
            return Integer.toString(sampleRate / 1000);
        }
        double khz = sampleRate / 1000.0;
        return String.format(Locale.US, "%.1f", khz);
    }

    private static BoxSpan findChildBox(byte[] buf, int start, int end, String targetType) {
        int pos = start;
        while (pos + 8 <= end) {
            BoxSpan span = readBox(buf, pos, end);
            if (span == null) {
                return null;
            }
            if (targetType.equals(span.type)) {
                return span;
            }
            pos = span.end;
        }
        return null;
    }

    private static BoxSpan readBox(byte[] buf, int pos, int end) {
        if (pos < 0 || pos + 8 > end) {
            return null;
        }
        long rawSize = u32(buf, pos);
        String type = fourcc(buf, pos + 4);
        int headerSize = 8;
        long boxSize;
        if (rawSize == 0) {
            boxSize = end - pos;
        } else if (rawSize == 1) {
            if (pos + 16 > end) {
                return null;
            }
            boxSize = u64(buf, pos + 8);
            headerSize = 16;
        } else {
            boxSize = rawSize;
        }
        if (boxSize < headerSize || pos + boxSize > end) {
            return null;
        }
        return new BoxSpan(type, pos + headerSize, (int) (pos + boxSize));
    }

    private static String fourcc(byte[] buf, int off) {
        return new String(buf, off, 4, StandardCharsets.ISO_8859_1);
    }

    private static int u16(byte[] buf, int off) {
        return ((buf[off] & 0xFF) << 8) | (buf[off + 1] & 0xFF);
    }

    private static long u32(byte[] buf, int off) {
        return ((long) (buf[off] & 0xFF) << 24)
            | ((long) (buf[off + 1] & 0xFF) << 16)
            | ((long) (buf[off + 2] & 0xFF) << 8)
            | (buf[off + 3] & 0xFF);
    }

    private static long u64(byte[] buf, int off) {
        return (u32(buf, off) << 32) | (u32(buf, off + 4) & 0xFFFFFFFFL);
    }

    private static final class BoxSpan {
        final String type;
        final int payloadStart;
        final int end;

        BoxSpan(String type, int payloadStart, int end) {
            this.type = type;
            this.payloadStart = payloadStart;
            this.end = end;
        }
    }
}
