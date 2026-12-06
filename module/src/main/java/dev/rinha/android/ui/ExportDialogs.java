package dev.rinha.android.ui;

import android.app.Activity;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.storage.ModuleConfigStore;
import java.util.List;

/**
 * Public facade for all Apple Music 7.0.3-styled adaptive dark/light modal
 * bottom-sheet dialogs rendered inside Apple Music.
 */
public final class ExportDialogs {
    public interface DownloadQualitySelectionCallback {
        void onSelected(DownloadQualityPreset preset, boolean rememberAsDefault);
    }

    private ExportDialogs() {}

    public static void showModuleHubDialog(
        Activity activity,
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        boolean deviceNativeAtmos,
        List<ModuleFeature> features
    ) {
        ModuleHubSheet.show(activity, runtime, configStore, coordinator, deviceNativeAtmos, features, true);
    }

    public static void showDownloadQualityPickerDialog(
        Activity activity,
        String itemTitle,
        String itemArtist,
        String contentTypeLabel,
        boolean deviceNativeAtmos,
        ModuleConfigStore configStore,
        DownloadQualitySelectionCallback onSelected,
        Runnable onOpenSettings
    ) {
        DownloadQualitySheets.showDownloadQualityPicker(
            activity,
            itemTitle,
            itemArtist,
            contentTypeLabel,
            deviceNativeAtmos,
            configStore,
            onSelected,
            onOpenSettings
        );
    }

    public static void showDefaultDownloadQualityDialog(
        Activity activity,
        boolean deviceNativeAtmos,
        ModuleConfigStore configStore
    ) {
        DownloadQualitySheets.showDefaultDownloadQuality(activity, deviceNativeAtmos, configStore);
    }

    public static void showExportSettingsDialog(
        Activity activity,
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator
    ) {
        showExportSettingsDialog(activity, runtime, configStore, coordinator, false);
    }

    public static void showExportSettingsDialog(
        Activity activity,
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        boolean deviceNativeAtmos
    ) {
        SettingsSheet.show(activity, runtime, configStore, coordinator, deviceNativeAtmos, true, 0);
    }

    public static void showTrackDetailDialog(
        Activity activity,
        TrackEntry track,
        ExportCoordinator coordinator
    ) {
        TrackSheets.showTrackDetail(activity, track, coordinator);
    }

    public static void showLyricsPreviewDialog(
        Activity activity,
        String trackTitle,
        String lyricsStatus,
        String lyricsContent,
        ExportCoordinator coordinator
    ) {
        TrackSheets.showLyricsPreview(activity, trackTitle, lyricsStatus, lyricsContent, coordinator);
    }

    public static void showAlreadyExportedConfirmDialog(
        Activity activity,
        String scopeLabel,
        int trackCount,
        String outputDirLabel,
        Runnable onConfirmOverwrite
    ) {
        TrackSheets.showAlreadyExportedConfirm(activity, scopeLabel, trackCount, outputDirLabel, onConfirmOverwrite);
    }

    public static void showAboutDialog(
        Activity activity,
        ModuleContext runtime,
        ExportCoordinator coordinator
    ) {
        AboutSheet.show(activity, runtime, coordinator, runtime == null);
    }
}
