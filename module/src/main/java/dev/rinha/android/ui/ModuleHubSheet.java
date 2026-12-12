package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.NativeRinha;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.AppLanguage;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.storage.ModuleConfigStore;
import java.util.List;

/**
 * Standalone Rinha Control Hub sheet (Apple Music Settings → Rinha).
 *
 * <p>Centers on the Acoustic Library Signal Card (export readiness ratio, proportional
 * codec spectrum with inline legend, and determinate export progress), paired with
 * quiet monochrome configuration shortcuts and module health indicators.
 */
final class ModuleHubSheet {
    private ModuleHubSheet() {}

    static void show(
        Activity activity,
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        boolean deviceNativeAtmos,
        List<ModuleFeature> features,
        boolean animateSlideUp
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);

        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);

        LinearLayout rootPage = new LinearLayout(activity);
        rootPage.setOrientation(LinearLayout.VERTICAL);

        View grabber = AppleMusicViews.addDragGrabber(activity, rootPage, t, dismissSheet);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Header: Mirrored Emblem + Clean Title & Build Metadata + 44dp Accessible Close
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(0), t.dp(12), t.dp(12));

        View emblem = AppleMusicViews.makeRinhaEmblem(activity, 40, t);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        emLp.rightMargin = t.dp(12);
        header.addView(emblem, emLp);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = AppleMusicViews.makeText(activity, "Rinha", AppleMusicTheme.TYPE_TITLE, t.labelPrimary, true);
        titleTv.setLetterSpacing(-0.015f);
        titleCol.addView(titleTv);

        TextView metaTv = AppleMusicViews.makeText(
            activity,
            "v" + ModuleBuildInfo.VERSION_NAME
                + " · Apple Music " + runtime.getHostVersionName()
                + " · " + NativeRinha.version(runtime),
            AppleMusicTheme.TYPE_CAPTION,
            t.labelSecondary,
            false
        );
        metaTv.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        mLp.topMargin = t.dp(1.5f);
        titleCol.addView(metaTv, mLp);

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

        // Scrollable Body with Scroll-Edge Fades
        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(18));

        // ---------------------------------------------------------------------
        // Signature Element: Acoustic Library Signal Card
        // ---------------------------------------------------------------------
        LinearLayout signalCard = AppleMusicViews.makeSheetGroupCard(activity, t);
        signalCard.setPadding(t.dp(18), t.dp(16), t.dp(18), t.dp(16));

        LinearLayout signalTop = new LinearLayout(activity);
        signalTop.setOrientation(t.isAccessibilityFontScale ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        signalTop.setGravity(t.isAccessibilityFontScale ? Gravity.START : Gravity.CENTER_VERTICAL);

        LinearLayout ratioCol = new LinearLayout(activity);
        ratioCol.setOrientation(LinearLayout.VERTICAL);
        ratioCol.addView(AppleMusicViews.makeSemiboldText(
            activity, RinhaStrings.hubLibraryTitle(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary
        ));

        LinearLayout ratioLine = new LinearLayout(activity);
        ratioLine.setOrientation(LinearLayout.HORIZONTAL);
        ratioLine.setGravity(Gravity.BOTTOM);
        TextView exportedHero = AppleMusicViews.makeTabularMetric(activity, "—", 28f, t.labelPrimary);
        exportedHero.setLetterSpacing(-0.02f);
        TextView totalDenom = AppleMusicViews.makeMediumText(activity, "", 16f, t.labelSecondary);
        totalDenom.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams tdLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tdLp.leftMargin = t.dp(5);
        tdLp.bottomMargin = t.dp(3);
        ratioLine.addView(exportedHero);
        ratioLine.addView(totalDenom, tdLp);
        LinearLayout.LayoutParams rlLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rlLp.topMargin = t.dp(2);
        ratioCol.addView(ratioLine, rlLp);

        if (t.isAccessibilityFontScale) {
            signalTop.addView(ratioCol, AppleMusicViews.matchWrap(t.dp(8)));
        } else {
            LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rcLp.rightMargin = t.dp(10);
            signalTop.addView(ratioCol, rcLp);
        }

        FrameLayout statusBadgeSlot = new FrameLayout(activity);
        signalTop.addView(statusBadgeSlot);
        signalCard.addView(signalTop, AppleMusicViews.matchWrap(t.dp(14)));

        AppleMusicViews.QualityBreakdownBar breakdownBar = new AppleMusicViews.QualityBreakdownBar(activity, t);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, t.dp(10)
        );
        barLp.bottomMargin = t.dp(12);
        signalCard.addView(breakdownBar, barLp);

        // Wrapping inline codec legend (visible when idle with cached tracks)
        AppleMusicViews.FlowChipLayout legendFlow = new AppleMusicViews.FlowChipLayout(activity, t.dp(14), t.dp(6));
        signalCard.addView(legendFlow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // Live status line (scanning, empty, or exporting track details)
        TextView liveStatusLine = AppleMusicViews.makeText(
            activity, RinhaStrings.scanningCacheSub(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false
        );
        liveStatusLine.setLineSpacing(t.dpf(2f), 1.0f);
        signalCard.addView(liveStatusLine, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        body.addView(signalCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Configuration Card (Calm Monochrome Utility Platters)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionCurrentConfig(), t));
        LinearLayout cfgCard = AppleMusicViews.makeSheetGroupCard(activity, t);
        View.OnClickListener openSettings = v -> {
            dialog.dismiss();
            SettingsSheet.show(activity, runtime, configStore, coordinator, deviceNativeAtmos, true, 0);
        };

        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.HIRES,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.rowLeasePlayback(),
            configStore.leasePlaybackSummary(),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 61);
        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.SLIDERS,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.rowDownloadStrategy(),
            configStore.downloadQualitySummary(),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 61);
        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.FOLDER,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.rowExportDirectory(),
            RinhaStrings.rowExportDirectorySub(configStore.compactDirectoryLabel(), configStore.isOrganizeByFolder()),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 61);
        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.LYRICS,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.rowLyricsEmbed(),
            configStore.lyricsSummary(),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 61);

        // Quick Inline Language Cycler Row
        LinearLayout langRow = new LinearLayout(activity);
        langRow.setOrientation(LinearLayout.HORIZONTAL);
        langRow.setGravity(Gravity.CENTER_VERTICAL);
        langRow.setMinimumHeight(t.dp(56));
        langRow.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));
        langRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        langRow.setClickable(true);
        langRow.setFocusable(true);
        AppleMusicViews.attachRoleDelegate(langRow, Button.class.getName(), null);

        View globePlatter = AppleMusicViews.makeIconPlatter(
            activity, AppleMusicViews.Glyph.GLOBE, t.fillTertiary, t.labelPrimary, 32, 16, 9, t
        );
        LinearLayout.LayoutParams gLp = (LinearLayout.LayoutParams) globePlatter.getLayoutParams();
        gLp.rightMargin = t.dp(13);
        langRow.addView(globePlatter, gLp);

        LinearLayout langTextCol = new LinearLayout(activity);
        langTextCol.setOrientation(LinearLayout.VERTICAL);
        langTextCol.addView(AppleMusicViews.makeMediumText(activity, RinhaStrings.rowLanguage(), AppleMusicTheme.TYPE_BODY, t.labelPrimary));
        TextView langSub = AppleMusicViews.makeText(activity, RinhaStrings.rowLanguageSub(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lsLp.topMargin = t.dp(1.5f);
        langTextCol.addView(langSub, lsLp);

        LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ltLp.rightMargin = t.dp(10);
        langRow.addView(langTextCol, ltLp);

        langRow.addView(AppleMusicViews.makeInteractiveChip(
            activity,
            configStore.getLanguage().segmentLabel(),
            AppleMusicViews.Glyph.REFRESH,
            t.fillTertiary,
            t.labelPrimary,
            t
        ));
        langRow.setOnClickListener(v -> {
            AppLanguage next = configStore.getLanguage().next();
            configStore.setLanguage(next);
            dialog.dismiss();
            show(activity, runtime, configStore, coordinator, deviceNativeAtmos, features, false);
        });
        cfgCard.addView(langRow);
        body.addView(cfgCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Module Health Card (Shape-Coded Accessible Badges)
        // ---------------------------------------------------------------------
        if (features != null && !features.isEmpty()) {
            body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionModuleStatus(), t));
            LinearLayout featureCard = AppleMusicViews.makeSheetGroupCard(activity, t);
            for (int i = 0; i < features.size(); i++) {
                if (i > 0) {
                    AppleMusicViews.addHairlineDivider(activity, featureCard, t, 16);
                }
                ModuleFeature f = features.get(i);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(t.isAccessibilityFontScale ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                row.setGravity(t.isAccessibilityFontScale ? Gravity.START : Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(t.dp(54));
                row.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));

                LinearLayout col = new LinearLayout(activity);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(AppleMusicViews.makeMediumText(activity, f.displayName(), AppleMusicTheme.TYPE_CALLOUT, t.labelPrimary));
                TextView st = AppleMusicViews.makeText(activity, f.statusSummary(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false);
                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                stLp.topMargin = t.dp(1.5f);
                col.addView(st, stLp);

                if (t.isAccessibilityFontScale) {
                    row.addView(col, AppleMusicViews.matchWrap(t.dp(8)));
                } else {
                    LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    colLp.rightMargin = t.dp(10);
                    row.addView(col, colLp);
                }

                row.addView(AppleMusicViews.makeStatusBadge(
                    activity,
                    f.isActive() ? AppleMusicViews.Glyph.CHECK : AppleMusicViews.Glyph.WARNING,
                    f.isActive() ? RinhaStrings.active() : RinhaStrings.inactive(),
                    f.isActive() ? t.greenSoftBg : t.fillTertiary,
                    f.isActive() ? t.greenFg : t.labelSecondary,
                    t
                ));
                featureCard.addView(row);
            }
            body.addView(featureCard);
            body.addView(AppleMusicViews.makeSectionFooter(
                activity,
                runtime.getFrameworkInfo() + " · " + ModuleBuildInfo.MODULE_ID,
                t
            ));
        }

        final BottomSheetHost.SheetNavigationHost[] navHostHolder = new BottomSheetHost.SheetNavigationHost[1];

        // ---------------------------------------------------------------------
        // About Entry Card (In-Sheet Push -> About -> MIT License)
        // ---------------------------------------------------------------------
        TextView aboutHeader = AppleMusicViews.makeSectionHeader(activity, RinhaStrings.aboutTitle(), t);
        LinearLayout.LayoutParams ahLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        ahLp.topMargin = t.dp(12);
        body.addView(aboutHeader, ahLp);

        LinearLayout aboutCard = AppleMusicViews.makeSheetGroupCard(activity, t);
        aboutCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.INFO,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.aboutEntryTitle(),
            RinhaStrings.aboutEntrySub(),
            "v" + ModuleBuildInfo.VERSION_NAME,
            true,
            t,
            v -> {
                if (navHostHolder[0] == null) {
                    return;
                }
                View[] aboutInset = new View[1];
                View aboutPage = AboutSheet.buildAboutPage(
                    activity,
                    sheet,
                    dialog,
                    runtime,
                    coordinator,
                    t,
                    () -> navHostHolder[0].pop(),
                    dismissSheet,
                    () -> {
                        View[] licInset = new View[1];
                        View licensePage = AboutSheet.buildLicensePage(
                            activity,
                            sheet,
                            dialog,
                            coordinator,
                            t,
                            () -> navHostHolder[0].pop(),
                            dismissSheet,
                            licInset
                        );
                        navHostHolder[0].push(licensePage, licInset[0]);
                    },
                    aboutInset
                );
                navHostHolder[0].push(aboutPage, aboutInset[0]);
            }
        ));
        body.addView(aboutCard);

        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        FrameLayout scrollFrame = BottomSheetHost.wrapWithScrollEdgeFades(activity, scroll, t.sheetBg, true, true, t);
        rootPage.addView(scrollFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Equal-Width Accessible Action Footer (Style distinguishes primary from secondary)
        TextView rescanBtn = AppleMusicViews.makeSecondaryButton(activity, RinhaStrings.rescan(), t);
        rescanBtn.setOnClickListener(v -> {
            coordinator.refreshScanAsync();
            coordinator.postUserFeedback(RinhaStrings.feedbackRescanning());
        });

        TextView exportBtn = AppleMusicViews.makePrimaryButton(activity, RinhaStrings.buttonExportAll(0), t);
        exportBtn.setOnClickListener(v -> {
            if (coordinator.getSnapshot().exporting) {
                coordinator.cancelExport();
            } else {
                dialog.dismiss();
                coordinator.exportAllAsync(false, null);
            }
        });

        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, rescanBtn, exportBtn, t);
        rootPage.addView(footer);

        BottomSheetHost.SheetNavigationHost navHost = new BottomSheetHost.SheetNavigationHost(activity, t, rootPage);
        navHostHolder[0] = navHost;
        navHost.bindBackKey(dialog);
        sheet.addView(navHost, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // Live state binder
        Runnable syncHubState = () -> {
            ExportCoordinator.Snapshot snap = coordinator.getSnapshot();
            List<TrackEntry> tracks = snap.tracks();
            int total = tracks.size();
            int exported = coordinator.countExported(tracks);
            int pending = Math.max(0, total - exported);

            statusBadgeSlot.removeAllViews();
            legendFlow.removeAllViews();

            if (snap.scanning && snap.scanResult == null) {
                exportedHero.setText("…");
                totalDenom.setText("");
                statusBadgeSlot.addView(AppleMusicViews.makeStatusBadge(
                    activity, AppleMusicViews.Glyph.REFRESH, RinhaStrings.scanning(), t.fillTertiary, t.labelSecondary, t
                ));
                breakdownBar.setQualityCounts(null, RinhaStrings.scanningCacheSub());
                legendFlow.setVisibility(View.GONE);
                liveStatusLine.setVisibility(View.VISIBLE);
                liveStatusLine.setText(RinhaStrings.scanningCacheSub());
                liveStatusLine.setTextColor(t.labelSecondary);
            } else if (snap.exporting) {
                int denom = Math.max(snap.totalCount, 1);
                float frac = (float) snap.currentIndex / denom;
                int pct = Math.max(0, Math.min(100, Math.round(frac * 100f)));
                exportedHero.setText(Integer.toString(snap.currentIndex));
                totalDenom.setText("/ " + denom);
                statusBadgeSlot.addView(AppleMusicViews.makeStatusBadge(
                    activity,
                    snap.cancelling ? AppleMusicViews.Glyph.WARNING : AppleMusicViews.Glyph.EXPORT,
                    snap.cancelling ? RinhaStrings.cancelling() : RinhaStrings.hubExportingStatus(pct),
                    snap.cancelling ? t.destructiveSoftBg : t.accentSoftBg,
                    snap.cancelling ? t.destructiveInk : t.accentInk,
                    t
                ));
                breakdownBar.setExportProgress(
                    frac,
                    snap.cancelling,
                    RinhaStrings.a11yExportProgress(pct, snap.currentIndex, denom)
                );
                legendFlow.setVisibility(View.GONE);
                liveStatusLine.setVisibility(View.VISIBLE);
                liveStatusLine.setText(RinhaStrings.hubExportProgress(
                    snap.currentIndex, snap.totalCount, snap.currentTrackLabel
                ));
                liveStatusLine.setTextColor(snap.cancelling ? t.destructiveInk : t.labelPrimary);
            } else {
                exportedHero.setText(Integer.toString(exported));
                totalDenom.setText("/ " + total);
                AudioFormatInfo.QualityCounts counts = AudioFormatInfo.countByCategory(tracks);
                String mix = AudioFormatInfo.formatQualityMix(tracks);
                breakdownBar.setQualityCounts(counts, RinhaStrings.a11ySpectrumSummary(total, mix));

                if (total == 0) {
                    statusBadgeSlot.addView(AppleMusicViews.makeStatusBadge(
                        activity, AppleMusicViews.Glyph.MUSIC_NOTE, RinhaStrings.metricOffline() + " 0",
                        t.fillTertiary, t.labelSecondary, t
                    ));
                    legendFlow.setVisibility(View.GONE);
                    liveStatusLine.setVisibility(View.VISIBLE);
                    liveStatusLine.setText(RinhaStrings.hubNoCacheLine());
                    liveStatusLine.setTextColor(t.labelSecondary);
                } else {
                    boolean allDone = pending == 0;
                    statusBadgeSlot.addView(AppleMusicViews.makeStatusBadge(
                        activity,
                        allDone ? AppleMusicViews.Glyph.CHECK : AppleMusicViews.Glyph.EXPORT,
                        RinhaStrings.hubReadyStatus(pending),
                        allDone ? t.greenSoftBg : t.accentSoftBg,
                        allDone ? t.greenFg : t.accentInk,
                        t
                    ));
                    if (counts.hiRes > 0) {
                        legendFlow.addView(AppleMusicViews.makeLegendChip(
                            activity, t.hiResAccent, RinhaStrings.legendHiRes(counts.hiRes), t
                        ));
                    }
                    if (counts.alac > 0) {
                        legendFlow.addView(AppleMusicViews.makeLegendChip(
                            activity, t.accentInk, RinhaStrings.legendLossless(counts.alac), t
                        ));
                    }
                    int atmosCount = counts.atmos + counts.dolby;
                    if (atmosCount > 0) {
                        legendFlow.addView(AppleMusicViews.makeLegendChip(
                            activity, t.blueAccent, RinhaStrings.legendAtmos(atmosCount), t
                        ));
                    }
                    int aacCount = counts.aac + counts.other;
                    if (aacCount > 0) {
                        legendFlow.addView(AppleMusicViews.makeLegendChip(
                            activity, t.labelSecondary, RinhaStrings.legendAac(aacCount), t
                        ));
                    }
                    legendFlow.setVisibility(View.VISIBLE);
                    liveStatusLine.setVisibility(View.GONE);
                }
            }

            if (snap.exporting) {
                exportBtn.setText(snap.cancelling
                    ? RinhaStrings.buttonCancellingExport()
                    : RinhaStrings.buttonCancelExport());
                exportBtn.setBackground(AppleMusicViews.clickableRounded(
                    t.destructiveFill,
                    0x33FFFFFF,
                    t.dpf(99)
                ));
                exportBtn.setTextColor(Color.WHITE);
            } else {
                exportBtn.setText(RinhaStrings.buttonExportAll(total));
                exportBtn.setBackground(AppleMusicViews.clickableRounded(
                    t.accentFill,
                    0x33FFFFFF,
                    t.dpf(99)
                ));
                exportBtn.setTextColor(Color.WHITE);
            }
        };

        ExportCoordinator.StateListener liveListener = () -> {
            if (dialog.isShowing() && BottomSheetHost.isActivityValid(activity)) {
                syncHubState.run();
            }
        };
        coordinator.addListener(liveListener);
        dialog.setOnDismissListener(d -> coordinator.removeListener(liveListener));
        syncHubState.run();

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, true, animateSlideUp);
    }
}
