package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.AppLanguage;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.LyricsFileMode;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.storage.ModuleConfigStore;
import java.util.Arrays;
import java.util.List;

/**
 * Unified Rinha Settings modal sheet: Download Quality (with in-sheet drill-down
 * selector), Export Folder & Naming (with live validation & path preview), Lyrics
 * Embedding, and Interface Language.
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
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);

        // Root Page (Page 0) inside a single-sheet navigation host
        LinearLayout rootPage = new LinearLayout(activity);
        rootPage.setOrientation(LinearLayout.VERTICAL);

        View grabber = AppleMusicViews.addDragGrabber(activity, rootPage, t, dismissSheet);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Sticky Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(0), t.dp(12), t.dp(10));

        ExportCoordinator.Snapshot snap = coordinator.getSnapshot();
        List<TrackEntry> tracks = snap.tracks();
        int totalTracks = tracks.size();
        int exportedTracks = coordinator.countExported(tracks);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(
            activity, RinhaStrings.settingsSheetTitle(), AppleMusicTheme.TYPE_TITLE, t.labelPrimary, true
        ));
        TextView sub = AppleMusicViews.makeText(
            activity,
            RinhaStrings.settingsSheetSub(totalTracks, exportedTracks, ModuleBuildInfo.VERSION_NAME),
            AppleMusicTheme.TYPE_FOOTNOTE,
            t.labelSecondary,
            false
        );
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sLp.topMargin = t.dp(1.5f);
        titleCol.addView(sub, sLp);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(8);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            RinhaStrings.close(),
            t,
            v -> dismissSheet.run()
        ));
        BottomSheetHost.attachSwipeToDismiss(header, sheet, dialog, t);
        rootPage.addView(header);

        // Scrollable Settings Body
        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(18));

        final DownloadQualityPreset[] selectedDefault = new DownloadQualityPreset[] {
            configStore.getDefaultDownloadQuality()
        };
        final DownloadQualityPreset[] selectedFallback = new DownloadQualityPreset[] {
            configStore.getAtmosFallbackQuality()
        };
        final LyricsEmbedMode[] selectedLyricsMode = new LyricsEmbedMode[] {
            configStore.getLyricsEmbedMode()
        };
        final LyricsFileMode[] selectedLyricsFileMode = new LyricsFileMode[] {
            configStore.getLyricsFileMode()
        };
        final BottomSheetHost.SheetNavigationHost[] navHostHolder = new BottomSheetHost.SheetNavigationHost[1];

        // ---------------------------------------------------------------------
        // Section 0: Streaming Playback (Hi-Res Lease Fix)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionStreamingPlayback(), t));
        LinearLayout playbackCard = AppleMusicViews.makeSheetGroupCard(activity, t);
        AppleMusicViews.AppleSwitch leasePlaybackSwitch = AppleMusicViews.addToggleRow(
            activity,
            playbackCard,
            RinhaStrings.toggleLeasePlaybackTitle(),
            RinhaStrings.toggleLeasePlaybackSubOn(),
            configStore.isForceLeasePlayback(),
            t,
            null
        );
        body.addView(playbackCard);
        body.addView(
            AppleMusicViews.makeSectionFooter(activity, RinhaStrings.leasePlaybackFooter(), t),
            AppleMusicViews.matchWrap(t.dp(16))
        );

        // ---------------------------------------------------------------------
        // Section 1: Download Quality (Progressive Disclosure via In-Sheet Push)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionDownloadQuality(), t));
        LinearLayout qualityCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        AppleMusicViews.AppleSwitch askQualitySwitch = AppleMusicViews.addToggleRow(
            activity,
            qualityCard,
            RinhaStrings.askQualityTitle(),
            RinhaStrings.askQualitySubOn(),
            configStore.isAskDownloadQuality(),
            t,
            null
        );

        AppleMusicViews.addHairlineDivider(activity, qualityCard, t, 16);

        // Navigable Disclosure Row for Default Download Quality
        LinearLayout defaultQualityRow = new LinearLayout(activity);
        defaultQualityRow.setOrientation(LinearLayout.HORIZONTAL);
        defaultQualityRow.setGravity(Gravity.CENTER_VERTICAL);
        defaultQualityRow.setMinimumHeight(t.dp(60));
        defaultQualityRow.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        defaultQualityRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        defaultQualityRow.setClickable(true);
        defaultQualityRow.setFocusable(true);
        AppleMusicViews.attachRoleDelegate(defaultQualityRow, Button.class.getName(), null);

        LinearLayout dqTextCol = new LinearLayout(activity);
        dqTextCol.setOrientation(LinearLayout.VERTICAL);
        dqTextCol.addView(AppleMusicViews.makeMediumText(
            activity, RinhaStrings.defaultQualityTitle(), AppleMusicTheme.TYPE_BODY, t.labelPrimary
        ));
        TextView dqSummaryTv = AppleMusicViews.makeText(
            activity, "", AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false
        );
        LinearLayout.LayoutParams dqsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        dqsLp.topMargin = t.dp(2);
        dqTextCol.addView(dqSummaryTv, dqsLp);

        LinearLayout.LayoutParams dqcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dqcLp.rightMargin = t.dp(10);
        defaultQualityRow.addView(dqTextCol, dqcLp);

        FrameLayout dqSpecSlot = new FrameLayout(activity);
        LinearLayout.LayoutParams dqpLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        dqpLp.rightMargin = t.dp(8);
        defaultQualityRow.addView(dqSpecSlot, dqpLp);

        AppleMusicViews.GlyphView dqChevron = new AppleMusicViews.GlyphView(
            activity, AppleMusicViews.Glyph.CHEVRON_RIGHT, t.labelTertiary
        );
        int chevPx = t.scaledIconDp(12.5f);
        defaultQualityRow.addView(dqChevron, new LinearLayout.LayoutParams(chevPx, chevPx));

        Runnable syncDefaultRow = () -> {
            DownloadQualityPreset cur = selectedDefault[0];
            BottomSheetHost.QualityVisual qv = BottomSheetHost.qualityVisualOf(cur, t);
            dqSummaryTv.setText(cur.title() + " · " + RinhaStrings.defaultQualityCompactSub());
            dqSpecSlot.removeAllViews();
            if (!t.isAccessibilityFontScale) {
                dqSpecSlot.addView(AppleMusicViews.makeSpecTag(activity, qv.specTag, qv.bg, qv.fg, t));
            }
        };
        syncDefaultRow.run();

        defaultQualityRow.setOnClickListener(v -> {
            if (navHostHolder[0] == null) {
                return;
            }
            View[] insetOut = new View[1];
            View pickerPage = buildInSheetDefaultQualityPage(
                activity,
                sheet,
                dialog,
                selectedDefault[0],
                selectedFallback[0].shortLabel(),
                deviceNativeAtmos,
                t,
                insetOut,
                () -> navHostHolder[0].pop(),
                dismissSheet,
                chosen -> {
                    selectedDefault[0] = chosen;
                    syncDefaultRow.run();
                    navHostHolder[0].pop();
                }
            );
            navHostHolder[0].push(pickerPage, insetOut[0]);
        });
        qualityCard.addView(defaultQualityRow);

        AppleMusicViews.addHairlineDivider(activity, qualityCard, t, 16);

        // Atmos Fallback Segmented Control
        LinearLayout fallbackBlock = new LinearLayout(activity);
        fallbackBlock.setOrientation(LinearLayout.VERTICAL);
        fallbackBlock.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(14));
        fallbackBlock.addView(
            AppleMusicViews.makeMediumText(activity, RinhaStrings.atmosFallbackTitle(), AppleMusicTheme.TYPE_BODY, t.labelPrimary),
            AppleMusicViews.matchWrap(t.dp(10))
        );

        List<DownloadQualityPreset> fbPresets = DownloadQualityPreset.atmosFallbackPresets();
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
            AppleMusicViews.matchWrap(t.dp(16))
        );

        // ---------------------------------------------------------------------
        // Section 2: Export Directory & File Organization
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionExportFiles(), t));
        LinearLayout exportCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        LinearLayout dirBlock = new LinearLayout(activity);
        dirBlock.setOrientation(LinearLayout.VERTICAL);
        dirBlock.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));
        dirBlock.addView(
            AppleMusicViews.makeMediumText(activity, RinhaStrings.labelSaveDirectory(), AppleMusicTheme.TYPE_BODY, t.labelPrimary),
            AppleMusicViews.matchWrap(t.dp(8))
        );

        // Input frame with focus ring + 44dp reset-to-default button
        LinearLayout inputWrap = new LinearLayout(activity);
        inputWrap.setOrientation(LinearLayout.HORIZONTAL);
        inputWrap.setGravity(Gravity.CENTER_VERTICAL);
        inputWrap.setBackground(AppleMusicViews.strokedRoundedRect(
            t.inputBg,
            t.separator,
            t.hairlinePx(),
            t.dpf(12)
        ));

        EditText dirInput = new EditText(activity);
        dirInput.setSingleLine(true);
        dirInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        dirInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        dirInput.setTextColor(t.labelPrimary);
        dirInput.setHintTextColor(t.labelTertiary);
        dirInput.setTextSize(AppleMusicTheme.TYPE_CALLOUT);
        dirInput.setHint(ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY);
        dirInput.setText(configStore.getOutputDirectory());
        dirInput.setBackground(null);
        dirInput.setMinHeight(t.dp(46));
        dirInput.setPadding(t.dp(13), t.dp(10), t.dp(6), t.dp(10));
        dirInput.setContentDescription(RinhaStrings.labelSaveDirectory());

        FrameLayout clearBtn = AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLEAR,
            t.labelSecondary,
            RinhaStrings.a11yClearPath(),
            t,
            v -> {
                dirInput.setText(ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY);
                dirInput.setSelection(dirInput.getText().length());
            }
        );

        inputWrap.addView(dirInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        inputWrap.addView(clearBtn);
        dirBlock.addView(inputWrap, AppleMusicViews.matchWrap(t.dp(6)));

        TextView pathValidationTv = AppleMusicViews.makeText(
            activity, RinhaStrings.pathValidationHint(), AppleMusicTheme.TYPE_CAPTION, t.destructiveInk, false
        );
        pathValidationTv.setVisibility(View.GONE);
        dirBlock.addView(pathValidationTv, AppleMusicViews.matchWrap(t.dp(8)));

        dirInput.setOnFocusChangeListener((v, hasFocus) -> {
            int strokeColor = hasFocus ? t.accentInk : t.separator;
            int strokePx = hasFocus ? Math.max(2, t.dp(1.5f)) : t.hairlinePx();
            inputWrap.setBackground(AppleMusicViews.strokedRoundedRect(t.inputBg, strokeColor, strokePx, t.dpf(12)));
        });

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

        AppleMusicViews.addHairlineDivider(activity, exportCard, t, 16);

        final TextView[] previewTextHolder = new TextView[1];
        final TrackMetadata previewMeta = selectPreviewMetadata(tracks);
        final String previewFallback = tracks.isEmpty() ? "sample.mp4" : tracks.get(0).mediaFile.getName();

        final AppleMusicViews.AppleSwitch[] folderSwitchHolder = new AppleMusicViews.AppleSwitch[1];
        Runnable syncPreview = () -> {
            String rawDir = dirInput.getText().toString().trim();
            boolean invalid = !rawDir.isEmpty() && !rawDir.startsWith("/");
            pathValidationTv.setVisibility(invalid ? View.VISIBLE : View.GONE);
            clearBtn.setVisibility(ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY.equals(rawDir) ? View.GONE : View.VISIBLE);

            String effectiveDir = (rawDir.isEmpty() || invalid) ? ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY : rawDir;
            String compactDir = ModuleConfigStore.compactDirectoryLabel(effectiveDir);
            boolean organized = folderSwitchHolder[0] != null && folderSwitchHolder[0].isChecked();
            if (previewTextHolder[0] != null) {
                previewTextHolder[0].setText(previewMeta.previewPath(
                    compactDir,
                    organized,
                    previewFallback,
                    selectedLyricsFileMode[0]
                ));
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
        previewWrap.setPadding(t.dp(16), t.dp(0), t.dp(16), t.dp(14));

        LinearLayout previewBox = new LinearLayout(activity);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setPadding(t.dp(13), t.dp(10), t.dp(13), t.dp(10));
        previewBox.setBackground(AppleMusicViews.roundedRect(t.fillQuaternary, t.dpf(12)));
        previewBox.addView(
            AppleMusicViews.makeSemiboldText(activity, RinhaStrings.labelOutputPreview(), AppleMusicTheme.TYPE_CAPTION, t.labelSecondary),
            AppleMusicViews.matchWrap(t.dp(3))
        );
        TextView previewText = AppleMusicViews.makeText(activity, "", AppleMusicTheme.TYPE_FOOTNOTE, t.labelPrimary, false);
        previewText.setTypeface(Typeface.MONOSPACE);
        previewText.setLineSpacing(t.dpf(2f), 1.0f);
        previewTextHolder[0] = previewText;
        previewBox.addView(previewText);
        previewWrap.addView(previewBox);
        exportCard.addView(previewWrap);

        AppleMusicViews.addHairlineDivider(activity, exportCard, t, 16);
        AppleMusicViews.AppleSwitch overwriteSwitch = AppleMusicViews.addToggleRow(
            activity,
            exportCard,
            RinhaStrings.toggleOverwriteTitle(),
            RinhaStrings.toggleOverwriteSub(),
            configStore.isOverwriteExisting(),
            t,
            null
        );
        body.addView(exportCard, AppleMusicViews.matchWrap(t.dp(18)));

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
        // Section 3: Lyrics Export (M4A ©lyr + Separate Lyrics File)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionLyricsEmbed(), t));
        LinearLayout lyricsCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        List<LyricsEmbedMode> lyricsModes = LyricsEmbedMode.allModes();
        LinearLayout lyricsSegWrap = new LinearLayout(activity);
        lyricsSegWrap.setOrientation(LinearLayout.VERTICAL);
        lyricsSegWrap.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(13));
        lyricsSegWrap.addView(
            AppleMusicViews.makeMediumText(activity, RinhaStrings.labelLyricsEmbed(), AppleMusicTheme.TYPE_BODY, t.labelPrimary),
            AppleMusicViews.matchWrap(t.dp(8))
        );

        AppleMusicViews.AppleSegmentedControl lyricsSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(lyricsModes.get(0).label(), lyricsModes.get(1).label(), lyricsModes.get(2).label())
        );
        lyricsSegWrap.addView(lyricsSeg, AppleMusicViews.matchWrap(t.dp(8)));

        TextView lyricsModeDesc = AppleMusicViews.makeText(
            activity, selectedLyricsMode[0].description(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false
        );
        lyricsSegWrap.addView(lyricsModeDesc);
        lyricsCard.addView(lyricsSegWrap);

        AppleMusicViews.addHairlineDivider(activity, lyricsCard, t, 16);

        List<LyricsFileMode> lyricsFileModes = LyricsFileMode.allModes();
        LinearLayout lyricsFileWrap = new LinearLayout(activity);
        lyricsFileWrap.setOrientation(LinearLayout.VERTICAL);
        lyricsFileWrap.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(13));
        lyricsFileWrap.addView(
            AppleMusicViews.makeMediumText(activity, RinhaStrings.labelLyricsFile(), AppleMusicTheme.TYPE_BODY, t.labelPrimary),
            AppleMusicViews.matchWrap(t.dp(8))
        );

        AppleMusicViews.AppleSegmentedControl lyricsFileSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(
                lyricsFileModes.get(0).label(),
                lyricsFileModes.get(1).label(),
                lyricsFileModes.get(2).label()
            )
        );
        lyricsFileWrap.addView(lyricsFileSeg, AppleMusicViews.matchWrap(t.dp(8)));

        TextView lyricsFileDesc = AppleMusicViews.makeText(
            activity, selectedLyricsFileMode[0].description(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false
        );
        lyricsFileWrap.addView(lyricsFileDesc);
        lyricsCard.addView(lyricsFileWrap);

        LinearLayout lrcSubOptions = new LinearLayout(activity);
        lrcSubOptions.setOrientation(LinearLayout.VERTICAL);
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 16);
        AppleMusicViews.AppleSwitch syllableSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            RinhaStrings.toggleSyllableTitle(),
            RinhaStrings.toggleSyllableSub(),
            configStore.isLyricsSyllable(),
            t,
            null
        );
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 16);
        AppleMusicViews.AppleSwitch translationSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            RinhaStrings.toggleTranslationTitle(),
            RinhaStrings.toggleTranslationSub(),
            configStore.isLyricsTranslation(),
            t,
            null
        );
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 16);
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
            lyricsFileDesc.setText(selectedLyricsFileMode[0].description());
            boolean usesLrc = selectedLyricsMode[0] == LyricsEmbedMode.LRC
                || selectedLyricsFileMode[0] == LyricsFileMode.LRC;
            lrcSubOptions.setVisibility(usesLrc ? View.VISIBLE : View.GONE);
        };
        int initLyricsIdx = Math.max(0, lyricsModes.indexOf(selectedLyricsMode[0]));
        lyricsSeg.setSelectedIndex(initLyricsIdx, false);
        lyricsSeg.setOnSelectListener(idx -> {
            selectedLyricsMode[0] = lyricsModes.get(idx);
            syncLyricsUi.run();
        });
        int initLyricsFileIdx = Math.max(0, lyricsFileModes.indexOf(selectedLyricsFileMode[0]));
        lyricsFileSeg.setSelectedIndex(initLyricsFileIdx, false);
        lyricsFileSeg.setOnSelectListener(idx -> {
            selectedLyricsFileMode[0] = lyricsFileModes.get(idx);
            syncLyricsUi.run();
            syncPreview.run();
        });
        syncLyricsUi.run();

        body.addView(lyricsCard);
        body.addView(
            AppleMusicViews.makeSectionFooter(activity, RinhaStrings.lyricsFooter(), t),
            AppleMusicViews.matchWrap(t.dp(16))
        );

        Runnable persistAll = () -> {
            String outDir = dirInput.getText().toString().trim();
            if (outDir.isEmpty() || !outDir.startsWith("/")) {
                outDir = ModuleConfigStore.DEFAULT_OUTPUT_DIRECTORY;
            }
            configStore.setOutputDirectory(outDir);
            configStore.setForceLeasePlayback(leasePlaybackSwitch.isChecked());
            configStore.setOrganizeByFolder(folderSwitchHolder[0].isChecked());
            configStore.setOverwriteExisting(overwriteSwitch.isChecked());
            configStore.setAskDownloadQuality(askQualitySwitch.isChecked());
            configStore.setDefaultDownloadQuality(selectedDefault[0]);
            configStore.setAtmosFallbackQuality(selectedFallback[0]);
            configStore.setLyricsEmbedMode(selectedLyricsMode[0]);
            configStore.setLyricsFileMode(selectedLyricsFileMode[0]);
            configStore.setLyricsSyllable(syllableSwitch.isChecked());
            configStore.setLyricsTranslation(translationSwitch.isChecked());
            configStore.setLyricsPronunciation(pronunciationSwitch.isChecked());
        };

        // ---------------------------------------------------------------------
        // Section 4: Interface Language (Instant Live Switching)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionLanguage(), t));
        LinearLayout langCard = AppleMusicViews.makeSheetGroupCard(activity, t);
        LinearLayout langBlock = new LinearLayout(activity);
        langBlock.setOrientation(LinearLayout.VERTICAL);
        langBlock.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));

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
        FrameLayout scrollFrame = BottomSheetHost.wrapWithScrollEdgeFades(activity, scroll, t.sheetBg, true, true, t);
        rootPage.addView(scrollFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Equal-Width Footer: Explicit Cancel (discards edits) + Save Changes (prominent)
        TextView cancelBtn = AppleMusicViews.makeSecondaryButton(activity, RinhaStrings.cancel(), t);
        cancelBtn.setOnClickListener(v -> dismissSheet.run());

        TextView saveBtn = AppleMusicViews.makePrimaryButton(activity, RinhaStrings.saveSettings(), t);
        saveBtn.setOnClickListener(v -> {
            String rawDir = dirInput.getText().toString().trim();
            if (!rawDir.isEmpty() && !rawDir.startsWith("/")) {
                pathValidationTv.setVisibility(View.VISIBLE);
                dirInput.requestFocus();
                return;
            }
            persistAll.run();
            coordinator.postUserFeedback(RinhaStrings.settingsSaved());
            dialog.dismiss();
        });

        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, cancelBtn, saveBtn, t);
        rootPage.addView(footer);

        BottomSheetHost.SheetNavigationHost navHost = new BottomSheetHost.SheetNavigationHost(activity, t, rootPage);
        navHostHolder[0] = navHost;
        navHost.bindBackKey(dialog);
        sheet.addView(navHost, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, true, animateSlideUp);
        if (restoreScrollY > 0) {
            scroll.post(() -> scroll.scrollTo(0, restoreScrollY));
        }
    }

    private static View buildInSheetDefaultQualityPage(
        Activity activity,
        View sheetRoot,
        Dialog dialog,
        DownloadQualityPreset current,
        String atmosFallbackShort,
        boolean deviceNativeAtmos,
        AppleMusicTheme t,
        View[] bottomInsetTargetOut,
        Runnable onBack,
        Runnable onClose,
        DownloadQualitySheets.PresetClickListener onSelect
    ) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.sheetBg);

        View grabber = AppleMusicViews.addDragGrabber(activity, page, t, onClose);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheetRoot, dialog, t);

        // Header: Leading Back Button + Title + Trailing Close Button
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(12), t.dp(0), t.dp(12), t.dp(10));

        FrameLayout backBtn = AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CHEVRON_LEFT,
            t.labelPrimary,
            RinhaStrings.back(),
            t,
            v -> onBack.run()
        );
        LinearLayout.LayoutParams bLp = (LinearLayout.LayoutParams) backBtn.getLayoutParams();
        bLp.rightMargin = t.dp(8);
        header.addView(backBtn, bLp);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(
            activity, RinhaStrings.defaultQualityTitle(), AppleMusicTheme.TYPE_SUBTITLE, t.labelPrimary, true
        ));
        TextView sub = AppleMusicViews.makeText(
            activity, RinhaStrings.defaultQualitySheetSub(), AppleMusicTheme.TYPE_CAPTION, t.labelSecondary, false
        );
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sLp.topMargin = t.dp(1.5f);
        titleCol.addView(sub, sLp);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(8);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            RinhaStrings.close(),
            t,
            v -> onClose.run()
        ));
        BottomSheetHost.attachSwipeToDismiss(header, sheetRoot, dialog, t);
        page.addView(header);

        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(24));
        body.addView(DownloadQualitySheets.buildDefaultQualityListCard(
            activity, current, atmosFallbackShort, deviceNativeAtmos, t, onSelect
        ));
        if (bottomInsetTargetOut != null && bottomInsetTargetOut.length > 0) {
            bottomInsetTargetOut[0] = body;
        }
        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        FrameLayout scrollFrame = BottomSheetHost.wrapWithScrollEdgeFades(activity, scroll, t.sheetBg, true, false, t);
        page.addView(scrollFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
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
