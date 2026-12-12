package dev.rinha.android.model;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Pure-Java HLS master playlist classifier used to detect degraded multi-DRM manifests
 * (Widevine + PlayReady + FairPlay) returned by Apple Music's amp-api {@code enhancedHls}
 * endpoint, which commonly cap ALAC streams at 48 kHz and omit Hi-Res ALAC variants.
 *
 * <p>Master playlists obtained from the official playback lease endpoint ({@code subDownload})
 * advertise FairPlay ({@code com.apple.streamingkeydelivery}) only and include the full
 * Hi-Res ALAC ladder (96 kHz / 192 kHz 24-bit).
 */
public final class HlsManifestInspector {
    public static final String FAIRPLAY_KEYFORMAT = "com.apple.streamingkeydelivery";
    public static final String PLAYREADY_KEYFORMAT = "com.microsoft.playready";
    public static final String WIDEVINE_SYSTEM_UUID = "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed";

    private static final int MAX_MANIFEST_READ_BYTES = 256 * 1024;

    private HlsManifestInspector() {}

    /**
     * Returns {@code true} if the HLS master playlist advertises PlayReady or Widevine
     * DRM key formats (indicating an amp-api {@code enhancedHls} multi-DRM manifest rather
     * than a FairPlay-only lease manifest).
     */
    public static boolean containsMultiDrmKeyFormat(String manifestContent) {
        if (manifestContent == null || manifestContent.isEmpty()) {
            return false;
        }
        String lower = manifestContent.toLowerCase(Locale.ROOT);
        return lower.contains(PLAYREADY_KEYFORMAT) || lower.contains(WIDEVINE_SYSTEM_UUID);
    }

    /**
     * Returns {@code true} if the HLS master playlist advertises FairPlay DRM without
     * Widevine or PlayReady key formats.
     */
    public static boolean isFairPlayOnlyManifest(String manifestContent) {
        if (manifestContent == null || manifestContent.isEmpty()) {
            return false;
        }
        String lower = manifestContent.toLowerCase(Locale.ROOT);
        return lower.contains(FAIRPLAY_KEYFORMAT)
            && !lower.contains(PLAYREADY_KEYFORMAT)
            && !lower.contains(WIDEVINE_SYSTEM_UUID);
    }

    /**
     * Reads a cached master {@code .m3u8} file (bounded to 256 KiB) and returns {@code true}
     * if it is a degraded multi-DRM manifest that should be refreshed via Lease Tier 3.
     * Fails safe to {@code false} on missing, empty, or unreadable files.
     */
    public static boolean isDegradedMultiDrmManifest(File manifestFile) {
        if (manifestFile == null || !manifestFile.isFile() || !manifestFile.canRead()) {
            return false;
        }
        String content = readUtf8Bounded(manifestFile, MAX_MANIFEST_READ_BYTES);
        return containsMultiDrmKeyFormat(content);
    }

    private static String readUtf8Bounded(File file, int maxBytes) {
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                (int) Math.min(Math.max(file.length(), 256L), maxBytes)
            );
            byte[] buffer = new byte[4096];
            int remaining = maxBytes;
            while (remaining > 0) {
                int read = in.read(buffer, 0, Math.min(buffer.length, remaining));
                if (read <= 0) {
                    break;
                }
                out.write(buffer, 0, read);
                remaining -= read;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return "";
        }
    }
}
