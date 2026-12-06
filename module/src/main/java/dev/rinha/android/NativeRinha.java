package dev.rinha.android;

import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.model.TrackMetadata;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Thread-safe JNI loader and native bridge for librinha.so (arm64-v8a).
 *
 * Loading strategy inside the hooked Apple Music process:
 *   1. Direct load from module APK's nativeLibraryDir (zero-copy when extracted).
 *   2. Direct dlopen from uncompressed 16KB-aligned APK entry: {@code <apk>!/lib/arm64-v8a/librinha.so}.
 *   3. Fallback extraction into host private read-only cache (Android 14/15/16 DCL compliant).
 *
 * Inside the module's own UI process, {@link #probeInOwnProcess()} loads directly via System.loadLibrary.
 */
public final class NativeRinha {
    private static final String SO_ENTRY_PATH = "lib/arm64-v8a/librinha.so";
    private static volatile boolean loaded;
    private static volatile String cachedVersion = "";

    private NativeRinha() {}

    private static native String nativeVersion();

    private static native String nativeDecrypt(
        String input,
        String output,
        String contentKey,
        String androidId,
        String title,
        String artist,
        String album,
        int trackNumber,
        String coverPath
    );

    private static native String nativeDecryptFull(
        String input,
        String output,
        String contentKey,
        String androidId,
        String title,
        String artist,
        String album,
        String albumArtist,
        int year,
        String genre,
        int trackNumber,
        int trackCount,
        int discNumber,
        int discCount,
        String coverPath
    );

    private static native String nativeDecryptWithLyrics(
        String input,
        String output,
        String contentKey,
        String androidId,
        String title,
        String artist,
        String album,
        String albumArtist,
        int year,
        String genre,
        int trackNumber,
        int trackCount,
        int discNumber,
        int discCount,
        String coverPath,
        String lyrics
    );

    private static native String nativeDecryptToFd(
        String input,
        int outputFd,
        String contentKey,
        String androidId,
        String title,
        String artist,
        String album,
        String albumArtist,
        int year,
        String genre,
        int trackNumber,
        int trackCount,
        int discNumber,
        int discCount,
        String coverPath,
        String lyrics
    );

    public static String probeInOwnProcess() {
        if (loaded && !cachedVersion.isEmpty()) {
            return cachedVersion;
        }
        synchronized (NativeRinha.class) {
            if (!loaded) {
                try {
                    System.loadLibrary("rinha");
                    loaded = true;
                    cachedVersion = readNativeVersionSafe();
                } catch (Throwable error) {
                    return "unavailable: " + error.getMessage();
                }
            }
            return cachedVersion;
        }
    }

    public static void ensureLoaded(ModuleContext runtime) throws IOException {
        if (loaded) {
            return;
        }
        synchronized (NativeRinha.class) {
            if (loaded) {
                return;
            }
            Throwable lastError = null;

            // Tier 1: Direct load from module's nativeLibraryDir
            String nativeDir = runtime.getModuleNativeLibDir();
            if (!nativeDir.isEmpty()) {
                File directSo = new File(nativeDir, "librinha.so");
                if (directSo.isFile() && directSo.canRead()) {
                    try {
                        System.load(directSo.getAbsolutePath());
                        loaded = true;
                        cachedVersion = readNativeVersionSafe();
                        runtime.log("Loaded librinha.so from nativeLibDir (" + cachedVersion + ")", null);
                        return;
                    } catch (Throwable error) {
                        lastError = error;
                        runtime.log("nativeLibDir load failed, trying APK direct dlopen", error);
                    }
                }
            }

            // Tier 2: Direct dlopen from uncompressed 16KB-aligned APK entry
            String apkPath = runtime.getModuleApkPath();
            if (!apkPath.isEmpty()) {
                String zipDlopenPath = apkPath + "!/" + SO_ENTRY_PATH;
                try {
                    System.load(zipDlopenPath);
                    loaded = true;
                    cachedVersion = readNativeVersionSafe();
                    runtime.log("Loaded librinha.so directly from APK (" + cachedVersion + ")", null);
                    return;
                } catch (Throwable error) {
                    lastError = error;
                    runtime.log("Direct APK dlopen failed, falling back to read-only cache extraction", error);
                }

                // Tier 3: Extract from module APK into versioned read-only host cache
                try {
                    File target = extractFromApkToCache(runtime, apkPath);
                    System.load(target.getAbsolutePath());
                    loaded = true;
                    cachedVersion = readNativeVersionSafe();
                    runtime.log("Loaded " + target.getName() + " from cache (" + cachedVersion + ")", null);
                    return;
                } catch (Throwable error) {
                    lastError = error;
                }
            }

            // Last resort: try System.loadLibrary (works if module lib dir is in linker namespace)
            try {
                System.loadLibrary("rinha");
                loaded = true;
                cachedVersion = readNativeVersionSafe();
                runtime.log("Loaded librinha via System.loadLibrary (" + cachedVersion + ")", null);
                return;
            } catch (Throwable error) {
                if (lastError == null) {
                    lastError = error;
                }
            }

            throw new IOException(
                "Unable to load librinha.so (apk=" + apkPath + ", nativeDir=" + nativeDir + "): "
                    + (lastError != null ? lastError.getMessage() : "unknown error"),
                lastError
            );
        }
    }

    public static String version(ModuleContext runtime) {
        try {
            ensureLoaded(runtime);
            return cachedVersion;
        } catch (Throwable error) {
            runtime.log("Native library probe failed", error);
            return "unavailable: " + error.getMessage();
        }
    }

    public static String decryptToM4a(
        ModuleContext runtime,
        String inputPath,
        String outputPath,
        String contentKeyPath,
        String androidId,
        TrackMetadata metadata
    ) throws IOException {
        return decryptToM4a(runtime, inputPath, outputPath, contentKeyPath, androidId, metadata, "");
    }

    public static String decryptToM4a(
        ModuleContext runtime,
        String inputPath,
        String outputPath,
        String contentKeyPath,
        String androidId,
        TrackMetadata metadata,
        String lyrics
    ) throws IOException {
        ensureLoaded(runtime);
        TrackMetadata meta = metadata == null ? TrackMetadata.EMPTY : metadata;
        String safeLyrics = nonNull(lyrics);
        try {
            return nativeDecryptWithLyrics(
                inputPath,
                outputPath,
                contentKeyPath,
                androidId,
                nonNull(meta.title),
                nonNull(meta.artist),
                nonNull(meta.album),
                nonNull(meta.albumArtist),
                meta.year,
                nonNull(meta.genre),
                meta.trackNumber,
                meta.trackCount,
                meta.discNumber,
                meta.discCount,
                nonNull(meta.coverPath),
                safeLyrics
            );
        } catch (UnsatisfiedLinkError fallbackFull) {
            try {
                return nativeDecryptFull(
                    inputPath,
                    outputPath,
                    contentKeyPath,
                    androidId,
                    nonNull(meta.title),
                    nonNull(meta.artist),
                    nonNull(meta.album),
                    nonNull(meta.albumArtist),
                    meta.year,
                    nonNull(meta.genre),
                    meta.trackNumber,
                    meta.trackCount,
                    meta.discNumber,
                    meta.discCount,
                    nonNull(meta.coverPath)
                );
            } catch (UnsatisfiedLinkError fallbackLegacy) {
                return nativeDecrypt(
                    inputPath,
                    outputPath,
                    contentKeyPath,
                    androidId,
                    nonNull(meta.title),
                    nonNull(meta.artist),
                    nonNull(meta.album),
                    meta.trackNumber,
                    nonNull(meta.coverPath)
                );
            }
        }
    }

    /**
     * Streams decrypted progressive M4A directly into an open OS file descriptor (e.g. from
     * Android MediaStore {@code ParcelFileDescriptor.getFd()}), avoiding intermediate staging files.
     * Throws {@link UnsatisfiedLinkError} if running against a legacy {@code librinha.so} without FD support.
     */
    public static String decryptToFd(
        ModuleContext runtime,
        String inputPath,
        int outputFd,
        String contentKeyPath,
        String androidId,
        TrackMetadata metadata,
        String lyrics
    ) throws IOException {
        ensureLoaded(runtime);
        TrackMetadata meta = metadata == null ? TrackMetadata.EMPTY : metadata;
        return nativeDecryptToFd(
            inputPath,
            outputFd,
            contentKeyPath,
            androidId,
            nonNull(meta.title),
            nonNull(meta.artist),
            nonNull(meta.album),
            nonNull(meta.albumArtist),
            meta.year,
            nonNull(meta.genre),
            meta.trackNumber,
            meta.trackCount,
            meta.discNumber,
            meta.discCount,
            nonNull(meta.coverPath),
            nonNull(lyrics)
        );
    }

    /**
     * Extracts {@code bytes=<N>} from the native result string, or returns 0 if absent.
     */
    public static long parseExportedBytes(String nativeResult) {
        if (nativeResult == null || nativeResult.isEmpty()) {
            return 0L;
        }
        int idx = nativeResult.indexOf("bytes=");
        if (idx < 0) {
            return 0L;
        }
        int start = idx + "bytes=".length();
        int end = start;
        while (end < nativeResult.length()) {
            char c = nativeResult.charAt(end);
            if (c < '0' || c > '9') {
                break;
            }
            end++;
        }
        if (end == start) {
            return 0L;
        }
        try {
            return Long.parseLong(nativeResult.substring(start, end));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static File extractFromApkToCache(ModuleContext runtime, String apkPath) throws IOException {
        File cacheDir = runtime.getCacheDirectory();
        String targetName = "librinha-" + ModuleBuildInfo.VERSION_CODE + ".so";
        File target = new File(cacheDir, targetName);
        cleanupOldBinaries(cacheDir, targetName);

        if (!target.isFile() || target.length() == 0) {
            File temp = new File(cacheDir, targetName + ".tmp");
            if (temp.exists()) {
                temp.setWritable(true);
                temp.delete();
            }
            try (ZipFile zip = new ZipFile(apkPath)) {
                ZipEntry entry = zip.getEntry(SO_ENTRY_PATH);
                if (entry == null) {
                    throw new IOException("Missing " + SO_ENTRY_PATH + " in module APK: " + apkPath);
                }
                try (InputStream in = zip.getInputStream(entry);
                     FileOutputStream out = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    out.getFD().sync();
                }
            } catch (IOException error) {
                temp.delete();
                throw error;
            }
            if (!temp.setReadOnly()) {
                runtime.log("Warning: failed to mark temp librinha.so read-only", null);
            }
            if (target.exists()) {
                target.setWritable(true);
                target.delete();
            }
            if (!temp.renameTo(target)) {
                temp.delete();
                throw new IOException("Failed to finalize native library: " + target);
            }
        } else {
            target.setReadOnly();
        }
        return target;
    }

    private static String readNativeVersionSafe() {
        try {
            return nativeVersion();
        } catch (Throwable ignored) {
            return "loaded";
        }
    }

    private static void cleanupOldBinaries(File cacheDir, String keepName) {
        File[] files = cacheDir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith("librinha") && !name.equals(keepName)) {
                file.setWritable(true);
                file.delete();
            }
        }
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
