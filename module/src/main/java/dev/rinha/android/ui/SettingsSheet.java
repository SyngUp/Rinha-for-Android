package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.AppLanguage;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.storage.ModuleConfigStore;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unified Rinha Settings bottom sheet: Download Quality, Export Folder & Naming,
 * Lyrics Embedding, and Interface Language (with instant live switching).
 */
final class SettingsSheet {
    private static final String PRESET_MUSIC_RINHA = "/sdcard/Music/Rinha";
    private static final String PRESET_DOWNLOAD_RINHA = "/sdcard/Download/Rinha";
    private static final String PRESET_MUSIC_ROOT = "/sdcard/Music";

    private SettingsSheet() {}

    static void show(
        Activity activity,
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        boolean deviceNativeAtmos,
        boolean animateSlideUp,
        int restoreScrollY
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);

        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Sticky Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(12));

        ExportCoordinator.Snapshot snap = coordinator.getSnapshot();
        List<TrackEntry> tracks = snap.tracks();
        int totalTracks = tracks.size();
        int exportedTracks = coordinator.countExported(tracks);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(activity, RinhaStrings.settingsSheetTitle(), 20, t.labelPrimary, true));
        TextView sub = AppleMusicViews.makeText(
            activity,
            RinhaStrings.settingsSheetSub(totalTracks, exportedTracks, ModuleBuildInfo.VERSION_NAME),
            12.5f,
            t.labelSecondary,
            false
        );
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sLp.topMargin = t.dp(1.5f);
        titleCol.addView(sub, sLp);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(10);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> BottomSheetHost.dismissAnimated(sheet, dialog)
        ));
        BottomSheetHost.attachSwipeToDismiss(header, sheet, dialog, t);
        sheet.addView(header);
        BottomSheetHost.addStickyDivider(activity, sheet, t);

        // Scrollable Settings Body
        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(16));

        // ---------------------------------------------------------------------
        // Section 1: Download Audio Quality
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionDownloadQuality(), t));
        LinearLayout qualityCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        AppleMusicViews.AppleSwitch askQualitySwitch = AppleMusicViews.addToggleRow(
            activity,
            qualityCard,
            RinhaStrings.askQualityTitle(),
            RinhaStrings.askQualitySubOn(),
            configStore.isAskDownloadQuality(),
            t,
            null
        );

        AppleMusicViews.addHairlineDivider(activity, qualityCard, t, 18);

        LinearLayout defaultQualityBlock = new LinearLayout(activity);
        defaultQualityBlock.setOrientation(LinearLayout.VERTICAL);
        defaultQualityBlock.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(13));
        defaultQualityBlock.addView(
            AppleMusicViews.makeText(activity, RinhaStrings.defaultQualityTitle(), 15, t.labelPrimary, false),
            AppleMusicViews.matchWrap(t.dp(2))
        );
        defaultQualityBlock.addView(
            AppleMusicViews.makeText(activity, RinhaStrings.defaultQualityCompactSub(), 12, t.labelSecondary, false),
            AppleMusicViews.matchWrap(t.dp(10))
        );

        final DownloadQualityPreset[] selectedDefault = new DownloadQualityPreset[] {
            configStore.getDefaultDownloadQuality()
        };
        final Map<DownloadQualityPreset, TextView> defaultPillViews = new LinkedHashMap<>();

        LinearLayout row1 = new LinearLayout(activity);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout row2 = new LinearLayout(activity);
        row2.setOrientation(LinearLayout.HORIZONTAL);

        List<DownloadQualityPreset> defaultPresets = DownloadQualityPreset.defaultSettingPresets();
        for (int i = 0; i < defaultPresets.size(); i++) {
            DownloadQualityPreset preset = defaultPresets.get(i);
            TextView pill = BottomSheetHost.makeSelectablePill(activity, preset.pillLabel(), t);
            defaultPillViews.put(preset, pill);
            LinearLayout targetRow = i < 3 ? row1 : row2;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 3 != 2) {
                lp.rightMargin = t.dp(8);
            }
            targetRow.addView(pill, lp);
        }
        defaultQualityBlock.addView(row1, AppleMusicViews.matchWrap(t.dp(8)));
        defaultQualityBlock.addView(row2, AppleMusicViews.matchWrap(t.dp(8)));

        // Live 1-line description of selected default preset
        TextView defaultDescCaption = AppleMusicViews.makeText(
            activity, selectedDefault[0].description(), 12, t.labelSecondary, false
        );
        defaultDescCaption.setLineSpacing(t.dpf(1.5f), 1.0f);
        defaultQualityBlock.addView(defaultDescCaption);
        qualityCard.addView(defaultQualityBlock);

        AppleMusicViews.addHairlineDivider(activity, qualityCard, t, 18);

        // Atmos Fallback Segmented Control
        LinearLayout fallbackBlock = new LinearLayout(activity);
        fallbackBlock.setOrientation(LinearLayout.VERTICAL);
        fallbackBlock.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(14));
        fallbackBlock.addView(
            AppleMusicViews.makeText(activity, RinhaStrings.atmosFallbackTitle(), 15, t.labelPrimary, false),
            AppleMusicViews.matchWrap(t.dp(9))
        );

        List<DownloadQualityPreset> fbPresets = DownloadQualityPreset.atmosFallbackPresets();
        final DownloadQualityPreset[] selectedFallback = new DownloadQualityPreset[] {
            configStore.getAtmosFallbackQuality()
        };
        AppleMusicViews.AppleSegmentedControl fallbackSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(
                fbPresets.get(0).pillLabel(),
                fbPresets.get(1).pillLabel(),
                fbPresets.get(2).pillLabel()
            )
        );
        int fbInitial = Math.max(0, fbPresets.indexOf(selectedFallback[0]));
        fallbackSeg.setSelectedIndex(fbInitial, false);
        fallbackSeg.setOnSelectListener(idx -> selectedFallback[0] = fbPresets.get(idx));
        fallbackBlock.addView(fallbackSeg);
        qualityCard.addView(fallbackBlock);

        body.addView(qualityCard);
        body.addView(
            AppleMusicViews.makeSectionFooter(activity, RinhaStrings.atmosNote(deviceNativeAtmos), t),
            AppleMusicViews.matchWrap(t.dp(14))
        );

        Runnable syncDefaultPills = () -> {
            for (Map.Entry<DownloadQualityPreset, TextView> entry : defaultPillViews.entrySet()) {
                BottomSheetHost.styleSelectablePill(entry.getValue(), entry.getKey() == selectedDefault[0], t);
            }
            defaultDescCaption.setText(selectedDefault[0].description());
        };
        for (Map.Entry<DownloadQualityPreset, TextView> entry : defaultPillViews.entrySet()) {
            entry.getValue().setOnClickListener(v -> {
                selectedDefault[0] = entry.getKey();
                syncDefaultPills.run();
            });
        }
        syncDefaultPills.run();

        // ---------------------------------------------------------------------
        // Section 2: Export Directory & File Organization
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionExportFiles(), t));
        LinearLayout exportCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        LinearLayout dirBlock = new LinearLayout(activity);
        dirBlock.setOrientation(LinearLayout.VERTICAL);
        dirBlock.setPadding(t.dp(18), t.dp(14), t.dp(18), t.dp(14));
        dirBlock.addView(
            AppleMusicViews.makeText(activity, RinhaStrings.labelSaveDirectory(), 15, t.labelPrimary, false),
            AppleMusicViews.matchWrap(t.dp(8))
        );

        EditText dirInput = new EditText(activity);
        dirInput.setSingleLine(true);
        dirInput.setTextColor(t.labelPrimary);
        dirInput.setHintTextColor(t.labelTertiary);
        dirInput.setTextSize(14);
        dirInput.setHint(ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY);
        dirInput.setText(configStore.getOutputDirectory());
        dirInput.setPadding(t.dp(13), t.dp(10), t.dp(13), t.dp(10));
        dirInput.setBackground(AppleMusicViews.strokedRoundedRect(
            t.inputBg,
            t.dark ? 0x1AFFFFFF : 0x16000000,
            t.hairlinePx(),
            t.dpf(12)
        ));
        dirBlock.addView(dirInput, AppleMusicViews.matchWrap(t.dp(10)));

        List<String> presetDirs = Arrays.asList(PRESET_MUSIC_RINHA, PRESET_DOWNLOAD_RINHA, PRESET_MUSIC_ROOT);
        AppleMusicViews.AppleSegmentedControl dirSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList("Music/Rinha", "Download", "Music")
        );
        dirSeg.setOnSelectListener(idx -> {
            String target = presetDirs.get(idx);
            if (!target.equals(dirInput.getText().toString().trim())) {
                dirInput.setText(target);
                dirInput.setSelection(target.length());
            }
        });
        dirBlock.addView(dirSeg);
        exportCard.addView(dirBlock);

        AppleMusicViews.addHairlineDivider(activity, exportCard, t, 18);

        final TextView[] previewTextHolder = new TextView[1];
        final TrackMetadata previewMeta = selectPreviewMetadata(tracks);
        final String previewFallback = tracks.isEmpty() ? "sample.mp4" : tracks.get(0).mediaFile.getName();

        final AppleMusicViews.AppleSwitch[] folderSwitchHolder = new AppleMusicViews.AppleSwitch[1];
        Runnable syncPreview = () -> {
            String rawDir = dirInput.getText().toString().trim();
            String effectiveDir = rawDir.isEmpty() ? ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY : rawDir;
            String compactDir = ModuleConfigStore.compactDirectoryLabel(effectiveDir);
            boolean organized = folderSwitchHolder[0] != null && folderSwitchHolder[0].isChecked();
            if (previewTextHolder[0] != null) {
                previewTextHolder[0].setText(previewMeta.previewPath(compactDir, organized, previewFallback));
            }
            int matchedPreset = presetDirs.indexOf(effectiveDir);
            dirSeg.setSelectedIndex(matchedPreset, false);
        };

        folderSwitchHolder[0] = AppleMusicViews.addToggleRow(
            activity,
            exportCard,
            RinhaStrings.toggleOrganizeTitle(),
            RinhaStrings.toggleOrganizeSub(),
            configStore.isOrganizeByFolder(),
            t,
            (sw, checked) -> syncPreview.run()
        );

        // Monospace live path preview box
        LinearLayout previewWrap = new LinearLayout(activity);
        previewWrap.setOrientation(LinearLayout.VERTICAL);
        previewWrap.setPadding(t.dp(18), t.dp(0), t.dp(18), t.dp(12));

        LinearLayout previewBox = new LinearLayout(activity);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setPadding(t.dp(12), t.dp(9), t.dp(12), t.dp(9));
        previewBox.setBackground(AppleMusicViews.roundedRect(t.fillQuaternary, t.dpf(11)));
        previewBox.addView(
            AppleMusicViews.makeMediumText(activity, RinhaStrings.labelOutputPreview(), 11, t.labelSecondary),
            AppleMusicViews.matchWrap(t.dp(2))
        );
        TextView previewText = AppleMusicViews.makeText(activity, "", 12, t.labelPrimary, false);
        previewText.setTypeface(Typeface.MONOSPACE);
        previewTextHolder[0] = previewText;
        previewBox.addView(previewText);
        previewWrap.addView(previewBox);
        exportCard.addView(previewWrap);

        AppleMusicViews.addHairlineDivider(activity, exportCard, t, 18);
        AppleMusicViews.AppleSwitch overwriteSwitch = AppleMusicViews.addToggleRow(
            activity,
            exportCard,
            RinhaStrings.toggleOverwriteTitle(),
            RinhaStrings.toggleOverwriteSub(),
            configStore.isOverwriteExisting(),
            t,
            null
        );
        body.addView(exportCard, AppleMusicViews.matchWrap(t.dp(16)));

        dirInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                syncPreview.run();
            }
        });
        syncPreview.run();

        // ---------------------------------------------------------------------
        // Section 3: Lyrics Embedding (©lyr)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionLyricsEmbed(), t));
        LinearLayout lyricsCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        List<LyricsEmbedMode> lyricsModes = LyricsEmbedMode.allModes();
        final LyricsEmbedMode[] selectedLyricsMode = new LyricsEmbedMode[] {
            configStore.getLyricsEmbedMode()
        };

        LinearLayout lyricsSegWrap = new LinearLayout(activity);
        lyricsSegWrap.setOrientation(LinearLayout.VERTICAL);
        lyricsSegWrap.setPadding(t.dp(18), t.dp(14), t.dp(18), t.dp(12));

        AppleMusicViews.AppleSegmentedControl lyricsSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(lyricsModes.get(0).label(), lyricsModes.get(1).label(), lyricsModes.get(2).label())
        );
        lyricsSegWrap.addView(lyricsSeg, AppleMusicViews.matchWrap(t.dp(8)));

        TextView lyricsModeDesc = AppleMusicViews.makeText(
            activity, selectedLyricsMode[0].description(), 12, t.labelSecondary, false
        );
        lyricsSegWrap.addView(lyricsModeDesc);
        lyricsCard.addView(lyricsSegWrap);

        LinearLayout lrcSubOptions = new LinearLayout(activity);
        lrcSubOptions.setOrientation(LinearLayout.VERTICAL);
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 18);
        AppleMusicViews.AppleSwitch syllableSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            RinhaStrings.toggleSyllableTitle(),
            RinhaStrings.toggleSyllableSub(),
            configStore.isLyricsSyllable(),
            t,
            null
        );
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 18);
        AppleMusicViews.AppleSwitch translationSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            RinhaStrings.toggleTranslationTitle(),
            RinhaStrings.toggleTranslationSub(),
            configStore.isLyricsTranslation(),
            t,
            null
        );
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 18);
        AppleMusicViews.AppleSwitch pronunciationSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            RinhaStrings.togglePronunciationTitle(),
            RinhaStrings.togglePronunciationSub(),
            configStore.isLyricsPronunciation(),
            t,
            null
        );
        lyricsCard.addView(lrcSubOptions);

        Runnable syncLyricsUi = () -> {
            lyricsModeDesc.setText(selectedLyricsMode[0].description());
            lrcSubOptions.setVisibility(selectedLyricsMode[0] == LyricsEmbedMode.LRC ? View.VISIBLE : View.GONE);
        };
        int initLyricsIdx = Math.max(0, lyricsModes.indexOf(selectedLyricsMode[0]));
        lyricsSeg.setSelectedIndex(initLyricsIdx, false);
        lyricsSeg.setOnSelectListener(idx -> {
            selectedLyricsMode[0] = lyricsModes.get(idx);
            syncLyricsUi.run();
        });
        syncLyricsUi.run();

        body.addView(lyricsCard);
        body.addView(
            AppleMusicViews.makeSectionFooter(activity, RinhaStrings.lyricsFooter(), t),
            AppleMusicViews.matchWrap(t.dp(14))
        );

        // Persist helper (also invoked before live language switch so edits are never lost)
        Runnable persistAll = () -> {
            String outDir = dirInput.getText().toString().trim();
            if (outDir.isEmpty()) {
                outDir = ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY;
            }
            configStore.setOutputDirectory(outDir);
            configStore.setOrganizeByFolder(folderSwitchHolder[0].isChecked());
            configStore.setOverwriteExisting(overwriteSwitch.isChecked());
            configStore.setAskDownloadQuality(askQualitySwitch.isChecked());
            configStore.setDefaultDownloadQuality(selectedDefault[0]);
            configStore.setAtmosFallbackQuality(selectedFallback[0]);
            configStore.setLyricsEmbedMode(selectedLyricsMode[0]);
            configStore.setLyricsSyllable(syllableSwitch.isChecked());
            configStore.setLyricsTranslation(translationSwitch.isChecked());
            configStore.setLyricsPronunciation(pronunciationSwitch.isChecked());
        };

        // ---------------------------------------------------------------------
        // Section 4: Interface Language (Live Switching)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionLanguage(), t));
        LinearLayout langCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        LinearLayout langBlock = new LinearLayout(activity);
        langBlock.setOrientation(LinearLayout.VERTICAL);
        langBlock.setPadding(t.dp(18), t.dp(14), t.dp(18), t.dp(14));

        List<AppLanguage> langOptions = AppLanguage.allOptions();
        AppleMusicViews.AppleSegmentedControl langSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(
                langOptions.get(0).segmentLabel(),
                langOptions.get(1).segmentLabel(),
                langOptions.get(2).segmentLabel()
            )
        );
        int initLangIdx = Math.max(0, langOptions.indexOf(configStore.getLanguage()));
        langSeg.setSelectedIndex(initLangIdx, false);
        langSeg.setOnSelectListener(idx -> {
            AppLanguage chosen = langOptions.get(idx);
            int currentScrollY = scroll.getScrollY();
            persistAll.run();
            configStore.setLanguage(chosen);
            dialog.dismiss();
            show(activity, runtime, configStore, coordinator, deviceNativeAtmos, false, currentScrollY);
        });
        langBlock.addView(langSeg);
        langCard.addView(langBlock);
        body.addView(langCard);
        body.addView(AppleMusicViews.makeSectionFooter(activity, RinhaStrings.settingsLanguageFooter(), t));

        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Sticky Footer Bar
        BottomSheetHost.addStickyDivider(activity, sheet, t);
        LinearLayout footer = BottomSheetHost.makeStickyFooterContainer(activity, t);

        TextView rescanBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.rescan(),
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        rescanBtn.setOnClickListener(v -> {
            persistAll.run();
            coordinator.refreshScanAsync();
            coordinator.postUserFeedback(RinhaStrings.feedbackRescanning());
            dialog.dismiss();
        });

        TextView saveBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.saveSettings(),
            t.accent,
            Color.WHITE,
            t
        );
        saveBtn.setOnClickListener(v -> {
            persistAll.run();
            coordinator.postUserFeedback(RinhaStrings.settingsSaved());
            dialog.dismiss();
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        footer.addView(rescanBtn, lLp);
        footer.addView(saveBtn, rLp);
        sheet.addView(footer);

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, true, animateSlideUp);
        if (restoreScrollY > 0) {
            scroll.post(() -> scroll.scrollTo(0, restoreScrollY));
        }
    }

    private static TrackMetadata selectPreviewMetadata(List<TrackEntry> tracks) {
        if (tracks != null) {
            for (TrackEntry entry : tracks) {
                if (entry != null && entry.metadata != null && !entry.metadata.title.isEmpty()) {
                    return entry.metadata;
                }
            }
        }
        return TrackMetadata.samplePreview();
    }
}
