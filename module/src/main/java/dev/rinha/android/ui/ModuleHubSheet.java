package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
 * Standalone Rinha Control Hub bottom sheet (Apple Music Settings → Rinha).
 *
 * Displays live offline library metrics, a dual-mode proportional audio format
 * breakdown / export progress bar, quick configuration shortcuts with inline
 * live language switching, and module feature health indicators.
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
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Sticky Header: Mirrored Emblem + Title + Version Pill + Liquid Glass Close
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(14));

        View emblem = AppleMusicViews.makeRinhaEmblem(activity, 42, t);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(t.dp(42), t.dp(42));
        emLp.rightMargin = t.dp(12);
        header.addView(emblem, emLp);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleLine = new LinearLayout(activity);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        titleLine.addView(AppleMusicViews.makeText(activity, "Rinha", 20.5f, t.labelPrimary, true));
        TextView verBadge = AppleMusicViews.makeCapsuleBadge(
            activity,
            "v" + ModuleBuildInfo.VERSION_NAME,
            t.brandRedSoftBg,
            AppleMusicTheme.BRAND_RED,
            t
        );
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        vLp.leftMargin = t.dp(8);
        titleLine.addView(verBadge, vLp);
        titleCol.addView(titleLine);

        titleCol.addView(AppleMusicViews.makeText(
            activity,
            "Apple Music " + runtime.getHostVersionName() + " · " + NativeRinha.version(runtime),
            12,
            t.labelSecondary,
            false
        ));

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(8);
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

        // Scrollable Body
        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(2), t.dp(16), t.dp(14));

        // Hero Library Overview Card (Metrics + Proportional Format / Export Progress Bar)
        LinearLayout statsCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        LinearLayout metricsRow = new LinearLayout(activity);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setPadding(t.dp(14), t.dp(15), t.dp(14), t.dp(13));

        TextView totalVal = AppleMusicViews.makeTabularMetric(activity, "—", 22, t.labelPrimary);
        TextView exportedVal = AppleMusicViews.makeTabularMetric(activity, "—", 22, t.greenFg);
        TextView pendingVal = AppleMusicViews.makeTabularMetric(activity, "—", 22, t.accent);

        metricsRow.addView(
            makeMetricCell(activity, totalVal, RinhaStrings.metricOffline(), t),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        metricsRow.addView(makeVerticalHairline(activity, t));
        metricsRow.addView(
            makeMetricCell(activity, exportedVal, RinhaStrings.metricExported(), t),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        metricsRow.addView(makeVerticalHairline(activity, t));
        metricsRow.addView(
            makeMetricCell(activity, pendingVal, RinhaStrings.metricPending(), t),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        statsCard.addView(metricsRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        AppleMusicViews.QualityBreakdownBar breakdownBar = new AppleMusicViews.QualityBreakdownBar(activity, t);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, t.dp(7)
        );
        barLp.leftMargin = t.dp(16);
        barLp.rightMargin = t.dp(16);
        barLp.bottomMargin = t.dp(10);
        statsCard.addView(breakdownBar, barLp);

        TextView liveStatusLine = AppleMusicViews.makeText(
            activity, RinhaStrings.scanningCacheSub(), 12.5f, t.labelSecondary, false
        );
        liveStatusLine.setPadding(t.dp(16), 0, t.dp(16), t.dp(13));
        liveStatusLine.setLineSpacing(t.dpf(1.5f), 1.0f);
        statsCard.addView(liveStatusLine);

        body.addView(statsCard, AppleMusicViews.matchWrap(t.dp(16)));

        // Quick Config Card
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionCurrentConfig(), t));
        LinearLayout cfgCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        View.OnClickListener openSettings = v -> {
            dialog.dismiss();
            SettingsSheet.show(activity, runtime, configStore, coordinator, deviceNativeAtmos, true, 0);
        };

        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.ATMOS,
            t.blueSoftBg,
            t.blueAccent,
            RinhaStrings.rowDownloadStrategy(),
            configStore.downloadQualitySummary(),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 63);
        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.FOLDER,
            t.accentSoftBg,
            t.accent,
            RinhaStrings.rowExportDirectory(),
            RinhaStrings.rowExportDirectorySub(configStore.compactDirectoryLabel(), configStore.isOrganizeByFolder()),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 63);
        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.LYRICS,
            t.brandRedSoftBg,
            AppleMusicTheme.BRAND_RED,
            RinhaStrings.rowLyricsEmbed(),
            configStore.lyricsSummary(),
            null,
            true,
            t,
            openSettings
        ));
        AppleMusicViews.addHairlineDivider(activity, cfgCard, t, 63);

        // Quick Inline Language Cycler Row
        LinearLayout langRow = new LinearLayout(activity);
        langRow.setOrientation(LinearLayout.HORIZONTAL);
        langRow.setGravity(Gravity.CENTER_VERTICAL);
        langRow.setPadding(t.dp(18), t.dp(12), t.dp(16), t.dp(12));
        langRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        langRow.setClickable(true);

        View globePlatter = AppleMusicViews.makeIconPlatter(
            activity, AppleMusicViews.Glyph.GLOBE, t.indigoSoftBg, t.indigoAccent, 32, 17, 9, t
        );
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(t.dp(32), t.dp(32));
        gLp.rightMargin = t.dp(13);
        langRow.addView(globePlatter, gLp);

        LinearLayout langTextCol = new LinearLayout(activity);
        langTextCol.setOrientation(LinearLayout.VERTICAL);
        langTextCol.addView(AppleMusicViews.makeText(activity, RinhaStrings.rowLanguage(), 15.5f, t.labelPrimary, false));
        TextView langSub = AppleMusicViews.makeText(activity, RinhaStrings.rowLanguageSub(), 12.5f, t.labelSecondary, false);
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
        body.addView(cfgCard, AppleMusicViews.matchWrap(t.dp(16)));

        // Registered Features Health Card
        if (features != null && !features.isEmpty()) {
            body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionModuleStatus(), t));
            LinearLayout featureCard = AppleMusicViews.makeGroupCard(activity, t, 20);
            for (int i = 0; i < features.size(); i++) {
                if (i > 0) {
                    AppleMusicViews.addHairlineDivider(activity, featureCard, t, 18);
                }
                ModuleFeature f = features.get(i);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(t.dp(18), t.dp(12), t.dp(16), t.dp(12));

                LinearLayout col = new LinearLayout(activity);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(AppleMusicViews.makeText(activity, f.displayName(), 14.5f, t.labelPrimary, false));
                TextView st = AppleMusicViews.makeText(activity, f.statusSummary(), 12, t.labelSecondary, false);
                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                stLp.topMargin = t.dp(1.5f);
                col.addView(st, stLp);

                LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                colLp.rightMargin = t.dp(10);
                row.addView(col, colLp);

                row.addView(AppleMusicViews.makeStatusPill(
                    activity,
                    f.isActive() ? RinhaStrings.active() : RinhaStrings.inactive(),
                    f.isActive() ? t.greenSoftBg : t.fillQuaternary,
                    f.isActive() ? t.greenFg : t.labelTertiary,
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
            coordinator.refreshScanAsync();
            coordinator.postUserFeedback(RinhaStrings.feedbackRescanning());
        });

        TextView exportBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.buttonExportAll(0),
            t.accent,
            Color.WHITE,
            t
        );
        exportBtn.setOnClickListener(v -> {
            if (coordinator.getSnapshot().exporting) {
                coordinator.cancelExport();
            } else {
                dialog.dismiss();
                coordinator.exportAllAsync(false, null);
            }
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        footer.addView(rescanBtn, lLp);
        footer.addView(exportBtn, rLp);
        sheet.addView(footer);

        // Live state binder so the Hub reflects scans & active exports instantaneously
        Runnable syncHubState = () -> {
            ExportCoordinator.Snapshot snap = coordinator.getSnapshot();
            List<TrackEntry> tracks = snap.tracks();
            int total = tracks.size();
            int exported = coordinator.countExported(tracks);
            int pending = Math.max(0, total - exported);

            if (snap.scanning && snap.scanResult == null) {
                totalVal.setText("…");
                exportedVal.setText("…");
                pendingVal.setText("…");
                breakdownBar.setQualityCounts(null);
                liveStatusLine.setText(RinhaStrings.scanningCacheSub());
                liveStatusLine.setTextColor(t.labelSecondary);
            } else {
                totalVal.setText(Integer.toString(total));
                exportedVal.setText(Integer.toString(exported));
                exportedVal.setTextColor(exported > 0 ? t.greenFg : t.labelPrimary);
                pendingVal.setText(Integer.toString(pending));
                pendingVal.setTextColor(pending > 0 ? t.accent : t.labelSecondary);

                if (snap.exporting) {
                    int denom = Math.max(snap.totalCount, 1);
                    float frac = (float) snap.currentIndex / denom;
                    breakdownBar.setExportProgress(frac, snap.cancelling);
                    liveStatusLine.setText(RinhaStrings.hubExportProgress(
                        snap.currentIndex, snap.totalCount, snap.currentTrackLabel
                    ));
                    liveStatusLine.setTextColor(snap.cancelling ? AppleMusicTheme.SYSTEM_RED : t.accent);
                } else {
                    breakdownBar.setQualityCounts(AudioFormatInfo.countByCategory(tracks));
                    if (total == 0) {
                        liveStatusLine.setText(RinhaStrings.hubNoCacheLine());
                    } else {
                        String mix = AudioFormatInfo.formatQualityMix(tracks);
                        liveStatusLine.setText(RinhaStrings.hubQualityMixLine(mix, total));
                    }
                    liveStatusLine.setTextColor(t.labelSecondary);
                }
            }

            if (snap.exporting) {
                exportBtn.setText(snap.cancelling
                    ? RinhaStrings.buttonCancellingExport()
                    : RinhaStrings.buttonCancelExport());
                exportBtn.setBackground(AppleMusicViews.clickableRounded(
                    AppleMusicTheme.SYSTEM_RED,
                    0x33FFFFFF,
                    t.dpf(99)
                ));
                exportBtn.setTextColor(Color.WHITE);
            } else {
                exportBtn.setText(RinhaStrings.buttonExportAll(total));
                exportBtn.setBackground(AppleMusicViews.clickableRounded(
                    t.accent,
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

    private static LinearLayout makeMetricCell(Context context, TextView valueView, String label, AppleMusicTheme t) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        valueView.setGravity(Gravity.CENTER);
        cell.addView(valueView);
        TextView lbl = AppleMusicViews.makeText(context, label, 11.5f, t.labelSecondary, false);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = t.dp(2);
        cell.addView(lbl, lp);
        return cell;
    }

    private static View makeVerticalHairline(Context context, AppleMusicTheme t) {
        View v = new View(context);
        v.setBackgroundColor(t.separator);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(t.hairlinePx(), t.dp(32));
        lp.gravity = Gravity.CENTER_VERTICAL;
        v.setLayoutParams(lp);
        return v;
    }
}
