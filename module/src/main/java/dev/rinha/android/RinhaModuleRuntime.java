package dev.rinha.android;

import android.app.Application;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.hook.DownloadQualityHook;
import dev.rinha.android.hook.DownloadedMusicHook;
import dev.rinha.android.hook.LeasePlaybackHook;
import dev.rinha.android.hook.SettingsEntryHook;
import dev.rinha.android.i18n.AndroidLocaleBridge;
import dev.rinha.android.runtime.ActivityTracker;
import dev.rinha.android.runtime.HookBridge;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.storage.AppleMusicScanner;
import dev.rinha.android.storage.ModuleConfigStore;
import dev.rinha.android.storage.TrackExporter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Central orchestrator for the standalone Rinha Apple Music Xposed module.
 *
 * Manages shared runtime services and an extensible {@link ModuleFeature} pipeline
 * so future capabilities ported from {@code am-hook} (ALAC integrity check, Dolby Atmos
 * JOC software rendering, motion cover export, enhanced lyrics, etc.) can register cleanly
 * with isolated fail-open lifecycle management.
 */
public final class RinhaModuleRuntime {
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static volatile RinhaModuleRuntime instance;

    private final ModuleContext context;
    private final ExecutorService worker;
    private final ModuleConfigStore configStore;
    private final ExportCoordinator coordinator;
    private final List<ModuleFeature> features;

    private RinhaModuleRuntime(
        ModuleContext context,
        ExecutorService worker,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        List<ModuleFeature> features
    ) {
        this.context = context;
        this.worker = worker;
        this.configStore = configStore;
        this.coordinator = coordinator;
        this.features = Collections.unmodifiableList(features);
    }

    public static RinhaModuleRuntime getInstance() {
        return instance;
    }

    public static void startOnce(
        Application application,
        ClassLoader hostClassLoader,
        HookBridge hookBridge,
        String moduleApkPath,
        String moduleNativeLibDir
    ) {
        if (application == null || !STARTED.compareAndSet(false, true)) {
            return;
        }
        try {
            AndroidLocaleBridge.bindContext(application);
            ActivityTracker activityTracker = new ActivityTracker(application);
            activityTracker.start();

            ModuleContext context = new ModuleContext(
                application,
                hostClassLoader != null ? hostClassLoader : application.getClassLoader(),
                hookBridge,
                activityTracker,
                moduleApkPath,
                moduleNativeLibDir
            );

            ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(() -> {
                    try {
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    } catch (Throwable ignored) {
                    }
                    runnable.run();
                }, "rinha-module-worker");
                thread.setDaemon(true);
                return thread;
            });

            ModuleConfigStore configStore = new ModuleConfigStore(context);
            AppleMusicScanner scanner = new AppleMusicScanner(context);
            TrackExporter exporter = new TrackExporter(context, scanner);
            ExportCoordinator coordinator = new ExportCoordinator(context, worker, configStore, scanner, exporter);

            DownloadQualityHook downloadQualityHook = new DownloadQualityHook(context, configStore, coordinator);
            LeasePlaybackHook leasePlaybackHook = new LeasePlaybackHook(context, configStore);
            DownloadedMusicHook downloadedMusicHook = new DownloadedMusicHook(context, coordinator, configStore);

            List<ModuleFeature> features = new ArrayList<>();
            SettingsEntryHook settingsEntryHook = new SettingsEntryHook(
                context,
                configStore,
                coordinator,
                downloadQualityHook,
                features
            );

            features.add(leasePlaybackHook);
            features.add(downloadQualityHook);
            features.add(downloadedMusicHook);
            features.add(settingsEntryHook);

            RinhaModuleRuntime runtime = new RinhaModuleRuntime(
                context,
                worker,
                configStore,
                coordinator,
                features
            );
            instance = runtime;

            context.log(
                "Loaded " + ModuleBuildInfo.MODULE_NAME + " v" + ModuleBuildInfo.VERSION_NAME
                    + " (" + ModuleBuildInfo.VERSION_CODE + ") via " + context.getFrameworkInfo()
                    + " on host=" + context.getHostPackageName()
                    + " " + context.getHostVersionName()
                    + " (" + context.getHostVersionCode() + ")",
                null
            );

            for (ModuleFeature feature : features) {
                try {
                    feature.install(context);
                } catch (Throwable error) {
                    context.log("Feature [" + feature.id() + "] failed open during install", error);
                }
            }
        } catch (Throwable error) {
            STARTED.set(false);
            hookBridge.log("RinhaModuleRuntime startup failed", error);
        }
    }

    public ModuleContext getContext() {
        return context;
    }

    public ModuleConfigStore getConfigStore() {
        return configStore;
    }

    public ExportCoordinator getCoordinator() {
        return coordinator;
    }

    public List<ModuleFeature> getFeatures() {
        return features;
    }
}
