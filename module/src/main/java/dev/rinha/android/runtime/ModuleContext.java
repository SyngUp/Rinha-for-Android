package dev.rinha.android.runtime;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Build;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Runtime context shared across all features inside the Apple Music process.
 * Completely independent from AM++ — stores module data and cache in
 * Apple Music's private directories under dedicated {@code rinha-module/} roots.
 */
public final class ModuleContext {
    private static final String LEGACY_AMPP_DATA_DIR =
        "/data/data/com.apple.android.music/files/ampp-plugins-v1/data/dev.amenhancer.rinha.applemusic_exporter";

    private final Application application;
    private final ClassLoader hostClassLoader;
    private final HookBridge hooks;
    private final ActivityTracker activityTracker;
    private final String hostPackageName;
    private final String hostVersionName;
    private final long hostVersionCode;
    private final File dataDirectory;
    private final File cacheDirectory;
    private final String moduleApkPath;
    private final String moduleNativeLibDir;

    public ModuleContext(
        Application application,
        ClassLoader hostClassLoader,
        HookBridge hooks,
        ActivityTracker activityTracker,
        String moduleApkPath,
        String moduleNativeLibDir
    ) {
        this.application = application;
        this.hostClassLoader = hostClassLoader;
        this.hooks = hooks;
        this.activityTracker = activityTracker;
        this.hostPackageName = application.getPackageName();
        this.moduleApkPath = moduleApkPath == null ? "" : moduleApkPath;
        this.moduleNativeLibDir = moduleNativeLibDir == null ? "" : moduleNativeLibDir;

        String verName = "unknown";
        long verCode = 0L;
        try {
            PackageInfo info = application.getPackageManager().getPackageInfo(this.hostPackageName, 0);
            if (info != null) {
                if (info.versionName != null) {
                    verName = info.versionName;
                }
                verCode = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            }
        } catch (Throwable ignored) {
        }
        this.hostVersionName = verName;
        this.hostVersionCode = verCode;

        File rootFiles = new File(application.getFilesDir(), "rinha-module");
        this.dataDirectory = new File(rootFiles, "data");
        if (!this.dataDirectory.isDirectory()) {
            this.dataDirectory.mkdirs();
        }
        this.cacheDirectory = new File(application.getCacheDir(), "rinha-module");
        if (!this.cacheDirectory.isDirectory()) {
            this.cacheDirectory.mkdirs();
        }

        migrateLegacyAmppConfigIfNeeded();
    }

    public Application getApplication() {
        return application;
    }

    public ClassLoader getHostClassLoader() {
        return hostClassLoader;
    }

    public HookBridge getHooks() {
        return hooks;
    }

    public ActivityTracker getActivityTracker() {
        return activityTracker;
    }

    public String getHostPackageName() {
        return hostPackageName;
    }

    public String getHostVersionName() {
        return hostVersionName;
    }

    public long getHostVersionCode() {
        return hostVersionCode;
    }

    public File getDataDirectory() {
        if (!dataDirectory.isDirectory()) {
            dataDirectory.mkdirs();
        }
        return dataDirectory;
    }

    public File getCacheDirectory() {
        if (!cacheDirectory.isDirectory()) {
            cacheDirectory.mkdirs();
        }
        return cacheDirectory;
    }

    public String getModuleApkPath() {
        return moduleApkPath;
    }

    public String getModuleNativeLibDir() {
        return moduleNativeLibDir;
    }

    public String getFrameworkInfo() {
        return hooks.getFrameworkInfo();
    }

    public void log(String message, Throwable error) {
        hooks.log(message, error);
    }

    /**
     * One-time non-destructive migration of user preferences from the old AM++ plugin data dir
     * so users upgrading to the standalone Xposed module keep their output directory, quality
     * preferences, and lyrics settings automatically.
     */
    private void migrateLegacyAmppConfigIfNeeded() {
        File marker = new File(dataDirectory, ".migrated-from-ampp");
        if (marker.exists()) {
            return;
        }
        File legacyDir = new File(LEGACY_AMPP_DATA_DIR);
        if (!legacyDir.isDirectory() || !legacyDir.canRead()) {
            return;
        }
        File[] files = legacyDir.listFiles();
        if (files == null || files.length == 0) {
            return;
        }
        int copied = 0;
        for (File src : files) {
            if (!src.isFile() || !src.canRead() || src.getName().startsWith(".")) {
                continue;
            }
            File dst = new File(dataDirectory, src.getName());
            if (dst.exists()) {
                continue;
            }
            try {
                copyFile(src, dst);
                copied++;
            } catch (IOException ignored) {
            }
        }
        try {
            marker.createNewFile();
        } catch (IOException ignored) {
        }
        if (copied > 0) {
            log("Migrated " + copied + " setting(s) from legacy AM++ plugin data directory", null);
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        byte[] buf = new byte[8192];
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.getFD().sync();
        }
    }
}
