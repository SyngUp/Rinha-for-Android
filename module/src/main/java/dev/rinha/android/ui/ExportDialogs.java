package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.NativeRinha;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.storage.ModuleConfigStore;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Apple Music 7.0.3-styled adaptive dark/light modal bottom-sheet dialogs rendered
 * directly inside Apple Music without leaving the native app flow.
 */
public final class ExportDialogs {
    private static final String PRESET_MUSIC_RINHA = "/sdcard/Music/Rinha";
    private static final String PRESET_DOWNLOAD_RINHA = "/sdcard/Download/Rinha";
    private static final String PRESET_MUSIC_ROOT = "/sdcard/Music";

    public interface DownloadQualitySelectionCallback {
        void onSelected(DownloadQualityPreset preset, boolean rememberAsDefault);
    }

    private ExportDialogs() {}

    // =========================================================================
    // 1. Standalone Module Control Hub (Settings -> Rinha 增强)
    // =========================================================================

    public static void showModuleHubDialog(
        Activity activity,
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        boolean deviceNativeAtmos,
        List<ModuleFeature> features
    ) {
        if (!isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

        // Sticky Header: Emblem + Title + Version pill + Liquid Glass Close button
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(14));

        View emblem = AppleMusicViews.makeRinhaEmblem(activity, 40, t);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        emLp.rightMargin = t.dp(12);
        header.addView(emblem, emLp);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleLine = new LinearLayout(activity);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        titleLine.addView(AppleMusicViews.makeText(activity, "Rinha", 20, t.labelPrimary, true));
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
            v -> dialog.dismiss()
        ));
        sheet.addView(header);

        // Scrollable Body
        ScrollView scroll = makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(2), t.dp(16), t.dp(14));

        // Bento Library Overview Card (updates LIVE as scan / export state changes!)
        LinearLayout statsCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        LinearLayout metricsRow = new LinearLayout(activity);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setPadding(t.dp(14), t.dp(14), t.dp(14), t.dp(12));

        TextView totalVal = AppleMusicViews.makeText(activity, "—", 22, t.labelPrimary, true);
        TextView exportedVal = AppleMusicViews.makeText(activity, "—", 22, t.accent, true);
        TextView pendingVal = AppleMusicViews.makeText(activity, "—", 22, t.labelPrimary, true);

        metricsRow.addView(makeMetricCell(activity, totalVal, "离线曲目", t), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        metricsRow.addView(makeVerticalHairline(activity, t));
        metricsRow.addView(makeMetricCell(activity, exportedVal, "已导出", t), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        metricsRow.addView(makeVerticalHairline(activity, t));
        metricsRow.addView(makeMetricCell(activity, pendingVal, "待导出", t), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statsCard.addView(metricsRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        AppleMusicViews.addHairlineDivider(activity, statsCard, t, 16);
        TextView liveStatusLine = AppleMusicViews.makeText(activity, "正在扫描 Apple Music 离线缓存…", 12.5f, t.labelSecondary, false);
        liveStatusLine.setPadding(t.dp(16), t.dp(10), t.dp(16), t.dp(12));
        liveStatusLine.setLineSpacing(t.dpf(1.5f), 1.0f);
        statsCard.addView(liveStatusLine);

        body.addView(statsCard, AppleMusicViews.matchWrap(t.dp(16)));

        // Quick Config Navigation Card (1-tap straight into Export Settings)
        body.addView(AppleMusicViews.makeSectionHeader(activity, "当前配置", t));
        LinearLayout cfgCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        View.OnClickListener openSettings = v -> {
            dialog.dismiss();
            showExportSettingsDialog(activity, runtime, configStore, coordinator, deviceNativeAtmos);
        };

        cfgCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.ATMOS,
            t.blueSoftBg,
            t.blueAccent,
            "下载音质策略",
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
            "导出目录",
            configStore.compactDirectoryLabel()
                + (configStore.isOrganizeByFolder() ? " · 按艺人/专辑分目录" : " · 平铺目录"),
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
            "歌词嵌入",
            configStore.lyricsSummary(),
            null,
            true,
            t,
            openSettings
        ));
        body.addView(cfgCard, AppleMusicViews.matchWrap(t.dp(16)));

        // Registered Features Health Card
        if (features != null && !features.isEmpty()) {
            body.addView(AppleMusicViews.makeSectionHeader(activity, "模块状态", t));
            LinearLayout featureCard = AppleMusicViews.makeGroupCard(activity, t, 20);
            for (int i = 0; i < features.size(); i++) {
                if (i > 0) {
                    AppleMusicViews.addHairlineDivider(activity, featureCard, t, 18);
                }
                ModuleFeature f = features.get(i);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(t.dp(18), t.dp(12), t.dp(18), t.dp(12));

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

                View dot = new View(activity);
                int dotColor = f.isActive() ? AppleMusicTheme.SYSTEM_GREEN : t.labelTertiary;
                dot.setBackground(AppleMusicViews.roundedRect(dotColor, t.dpf(4)));
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(8), t.dp(8));
                dLp.rightMargin = t.dp(6);
                row.addView(dot, dLp);
                row.addView(AppleMusicViews.makeText(
                    activity,
                    f.isActive() ? "运行中" : "未启用",
                    12.5f,
                    f.isActive() ? t.labelSecondary : t.labelTertiary,
                    false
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
        addStickyDivider(activity, sheet, t);
        LinearLayout footer = makeStickyFooterContainer(activity, t);

        TextView rescanBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "重新扫描",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        rescanBtn.setOnClickListener(v -> {
            coordinator.refreshScanAsync();
            coordinator.postUserFeedback("正在重新扫描 Apple Music 离线缓存…");
        });

        TextView exportBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "导出全部 M4A",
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
                liveStatusLine.setText("正在扫描 Apple Music 离线缓存…");
                liveStatusLine.setTextColor(t.labelSecondary);
            } else {
                totalVal.setText(Integer.toString(total));
                exportedVal.setText(Integer.toString(exported));
                exportedVal.setTextColor(exported > 0
                    ? (t.dark ? AppleMusicTheme.SYSTEM_GREEN : 0xFF0A8F42)
                    : t.labelPrimary);
                pendingVal.setText(Integer.toString(pending));
                pendingVal.setTextColor(pending > 0 ? t.accent : t.labelSecondary);

                if (snap.exporting) {
                    String trackTxt = snap.currentTrackLabel.isEmpty()
                        ? "正在解密音轨并写入标签…"
                        : snap.currentTrackLabel;
                    liveStatusLine.setText(
                        "导出进度 " + snap.currentIndex + "/" + Math.max(snap.totalCount, 1) + " · " + trackTxt
                    );
                    liveStatusLine.setTextColor(t.accent);
                } else if (total == 0) {
                    liveStatusLine.setText("暂未检测到可导出的离线 HLS 音频缓存");
                    liveStatusLine.setTextColor(t.labelSecondary);
                } else {
                    String mix = AudioFormatInfo.formatQualityMix(tracks);
                    liveStatusLine.setText(mix.isEmpty() ? ("共 " + total + " 首可导出曲目") : ("音质构成：" + mix));
                    liveStatusLine.setTextColor(t.labelSecondary);
                }
            }

            if (snap.exporting) {
                exportBtn.setText(snap.cancelling ? "正在取消…" : "取消导出");
                exportBtn.setBackground(AppleMusicViews.clickableRounded(
                    AppleMusicTheme.SYSTEM_RED,
                    0x33FFFFFF,
                    t.dpf(99)
                ));
                exportBtn.setTextColor(Color.WHITE);
            } else {
                exportBtn.setText(total > 0 ? ("导出全部 (" + total + " 首)") : "导出全部 M4A");
                exportBtn.setBackground(AppleMusicViews.clickableRounded(
                    t.accent,
                    0x33FFFFFF,
                    t.dpf(99)
                ));
                exportBtn.setTextColor(Color.WHITE);
            }
        };

        ExportCoordinator.StateListener liveListener = () -> {
            if (dialog.isShowing() && isActivityValid(activity)) {
                syncHubState.run();
            }
        };
        coordinator.addListener(liveListener);
        dialog.setOnDismissListener(d -> coordinator.removeListener(liveListener));
        syncHubState.run();

        showBottomSheetDialog(activity, dialog, sheet, footer, true);
    }

    // =========================================================================
    // 2. Per-Download Audio Quality Picker (One-Tap Download)
    // =========================================================================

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
        if (!isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

        // Header: Compact metadata + Liquid Glass Close button
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(12));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout badgeRow = new LinearLayout(activity);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        badgeRow.addView(AppleMusicViews.makeMicroBadge(
            activity,
            (contentTypeLabel == null || contentTypeLabel.isEmpty()) ? "下载音质" : contentTypeLabel,
            t.accentSoftBg,
            t.accent,
            t
        ));
        if (!deviceNativeAtmos) {
            TextView atmosUnlocked = AppleMusicViews.makeMicroBadge(
                activity,
                "已解锁全景声下载",
                t.blueSoftBg,
                t.blueAccent,
                t
            );
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            aLp.leftMargin = t.dp(6);
            badgeRow.addView(atmosUnlocked, aLp);
        }
        titleCol.addView(badgeRow, AppleMusicViews.matchWrap(t.dp(6)));

        String heading = (itemTitle != null && !itemTitle.isEmpty()) ? itemTitle : "选择下载音质";
        TextView titleView = AppleMusicViews.makeText(activity, heading, 18.5f, t.labelPrimary, true);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleView);

        String subLine = (itemArtist != null && !itemArtist.isEmpty())
            ? (itemArtist + " · 点按音质立即下载")
            : "点按下方音质立即开始下载";
        TextView subView = AppleMusicViews.makeText(activity, subLine, 12.5f, t.labelSecondary, false);
        subView.setMaxLines(1);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = t.dp(1.5f);
        titleCol.addView(subView, subLp);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(10);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> dialog.dismiss()
        ));
        sheet.addView(header);

        ScrollView scroll = makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(2), t.dp(16), t.dp(12));

        final AppleMusicViews.AppleSwitch[] rememberSwitchHolder = new AppleMusicViews.AppleSwitch[1];
        final TextView[] atmosDescHolder = new TextView[1];
        final TextView[] fallbackValHolder = new TextView[1];

        // Quality Options Card
        DownloadQualityPreset lastUsed = configStore.getLastDownloadQuality();
        LinearLayout listCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        List<DownloadQualityPreset> presets = DownloadQualityPreset.pickerPresets();
        for (int i = 0; i < presets.size(); i++) {
            if (i > 0) {
                AppleMusicViews.addHairlineDivider(activity, listCard, t, 64);
            }
            DownloadQualityPreset preset = presets.get(i);
            boolean isLast = preset == lastUsed;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));
            row.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
            row.setClickable(true);

            // Authentic Quality Glyph Platter
            QualityVisual qv = qualityVisualOf(preset, t);
            View iconPlatter = AppleMusicViews.makeIconPlatter(
                activity, qv.glyph, qv.bg, qv.fg, 36, 19, 10, t
            );
            LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(t.dp(36), t.dp(36));
            ipLp.rightMargin = t.dp(12);
            row.addView(iconPlatter, ipLp);

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);

            LinearLayout nameLine = new LinearLayout(activity);
            nameLine.setOrientation(LinearLayout.HORIZONTAL);
            nameLine.setGravity(Gravity.CENTER_VERTICAL);
            nameLine.addView(AppleMusicViews.makeMediumText(
                activity,
                preset.title,
                15.5f,
                isLast ? t.accent : t.labelPrimary
            ));
            if (isLast) {
                TextView lastTag = AppleMusicViews.makeMicroBadge(activity, "上次", t.accentSoftBg, t.accent, t);
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                lLp.leftMargin = t.dp(7);
                nameLine.addView(lastTag, lLp);
            }
            textCol.addView(nameLine);

            String descText = preset == DownloadQualityPreset.DOLBY_ATMOS
                ? buildAtmosOptionSubtitle(configStore.getAtmosFallbackQuality(), deviceNativeAtmos)
                : preset.description;
            TextView descView = AppleMusicViews.makeText(activity, descText, 12, t.labelSecondary, false);
            descView.setMaxLines(2);
            descView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            dLp.topMargin = t.dp(1.5f);
            textCol.addView(descView, dLp);
            if (preset == DownloadQualityPreset.DOLBY_ATMOS) {
                atmosDescHolder[0] = descView;
            }

            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            colLp.rightMargin = t.dp(10);
            row.addView(textCol, colLp);

            // Trailing Apple-style circular download action button
            View dlCircle = AppleMusicViews.makeIconPlatter(
                activity,
                AppleMusicViews.Glyph.DOWNLOAD,
                isLast ? t.accent : t.fillTertiary,
                isLast ? Color.WHITE : t.labelPrimary,
                32,
                16,
                16,
                t
            );
            row.addView(dlCircle);

            row.setOnClickListener(v -> {
                boolean remember = rememberSwitchHolder[0] != null && rememberSwitchHolder[0].isChecked();
                dialog.dismiss();
                if (onSelected != null) {
                    onSelected.onSelected(preset, remember);
                }
            });
            listCard.addView(row);
        }
        body.addView(listCard, AppleMusicViews.matchWrap(t.dp(12)));

        // Secondary Options Card: Atmos fallback cycler + Remember switch
        LinearLayout optsCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        LinearLayout fbRow = new LinearLayout(activity);
        fbRow.setOrientation(LinearLayout.HORIZONTAL);
        fbRow.setGravity(Gravity.CENTER_VERTICAL);
        fbRow.setPadding(t.dp(18), t.dp(12), t.dp(16), t.dp(12));
        fbRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        fbRow.setClickable(true);
        fbRow.addView(
            AppleMusicViews.makeText(activity, "杜比全景声无源回退", 14.5f, t.labelPrimary, false),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        TextView fbVal = AppleMusicViews.makeCapsuleBadge(
            activity,
            configStore.getAtmosFallbackQuality().shortLabel + " ↻",
            t.fillTertiary,
            t.labelPrimary,
            t
        );
        fallbackValHolder[0] = fbVal;
        fbRow.addView(fbVal);
        fbRow.setOnClickListener(v -> {
            DownloadQualityPreset next = configStore.getAtmosFallbackQuality().nextAtmosFallback();
            configStore.setAtmosFallbackQuality(next);
            fallbackValHolder[0].setText(next.shortLabel + " ↻");
            if (atmosDescHolder[0] != null) {
                atmosDescHolder[0].setText(buildAtmosOptionSubtitle(next, deviceNativeAtmos));
            }
        });
        optsCard.addView(fbRow);

        AppleMusicViews.addHairlineDivider(activity, optsCard, t, 18);
        rememberSwitchHolder[0] = AppleMusicViews.addToggleRow(
            activity,
            optsCard,
            "记住选择并停止询问",
            "点按音质将设为默认，可在设置中恢复",
            false,
            t,
            null
        );
        body.addView(optsCard);

        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom Compact Utility Bar: Follow Native + More Settings
        addStickyDivider(activity, sheet, t);
        LinearLayout footer = makeStickyFooterContainer(activity, t);

        TextView nativeBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "跟随原生设置",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        nativeBtn.setOnClickListener(v -> {
            boolean remember = rememberSwitchHolder[0] != null && rememberSwitchHolder[0].isChecked();
            dialog.dismiss();
            if (onSelected != null) {
                onSelected.onSelected(DownloadQualityPreset.FOLLOW_APP, remember);
            }
        });

        if (onOpenSettings != null) {
            TextView settingsBtn = AppleMusicViews.makeCapsuleButton(
                activity,
                "音质与导出设置",
                t.accentSoftBg,
                t.accent,
                t
            );
            settingsBtn.setOnClickListener(v -> {
                dialog.dismiss();
                onOpenSettings.run();
            });
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lLp.rightMargin = t.dp(10);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            footer.addView(nativeBtn, lLp);
            footer.addView(settingsBtn, rLp);
        } else {
            footer.addView(nativeBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }
        sheet.addView(footer);

        showBottomSheetDialog(activity, dialog, sheet, footer, true);
    }

    // =========================================================================
    // 3. Default Download Quality Radio Sheet
    // =========================================================================

    public static void showDefaultDownloadQualityDialog(
        Activity activity,
        boolean deviceNativeAtmos,
        ModuleConfigStore configStore
    ) {
        if (!isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(12));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(activity, "默认下载音质", 19, t.labelPrimary, true));
        TextView sub = AppleMusicViews.makeText(
            activity,
            "关闭下载询问或后台自动下载时生效，无需开启无损开关。",
            12.5f,
            t.labelSecondary,
            false
        );
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sLp.topMargin = t.dp(2);
        titleCol.addView(sub, sLp);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(10);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> dialog.dismiss()
        ));
        sheet.addView(header);

        ScrollView scroll = makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(2), t.dp(16), t.dp(20));

        DownloadQualityPreset current = configStore.getDefaultDownloadQuality();
        LinearLayout listCard = AppleMusicViews.makeGroupCard(activity, t, 20);
        List<DownloadQualityPreset> presets = DownloadQualityPreset.defaultSettingPresets();
        for (int i = 0; i < presets.size(); i++) {
            if (i > 0) {
                AppleMusicViews.addHairlineDivider(activity, listCard, t, 64);
            }
            DownloadQualityPreset preset = presets.get(i);
            boolean selected = preset == current;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(t.dp(16), t.dp(13), t.dp(18), t.dp(13));
            row.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
            row.setClickable(true);

            QualityVisual qv = qualityVisualOf(preset, t);
            View iconPlatter = AppleMusicViews.makeIconPlatter(
                activity, qv.glyph, qv.bg, qv.fg, 34, 18, 9, t
            );
            LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(t.dp(34), t.dp(34));
            ipLp.rightMargin = t.dp(12);
            row.addView(iconPlatter, ipLp);

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.addView(AppleMusicViews.makeMediumText(
                activity,
                preset.title,
                15.5f,
                selected ? t.accent : t.labelPrimary
            ));
            String desc = preset == DownloadQualityPreset.DOLBY_ATMOS
                ? buildAtmosOptionSubtitle(configStore.getAtmosFallbackQuality(), deviceNativeAtmos)
                : preset.description;
            TextView descView = AppleMusicViews.makeText(activity, desc, 12, t.labelSecondary, false);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            dLp.topMargin = t.dp(1.5f);
            textCol.addView(descView, dLp);

            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            colLp.rightMargin = t.dp(10);
            row.addView(textCol, colLp);

            if (selected) {
                AppleMusicViews.GlyphView check = new AppleMusicViews.GlyphView(
                    activity, AppleMusicViews.Glyph.CHECK, t.accent
                );
                row.addView(check, new LinearLayout.LayoutParams(t.dp(18), t.dp(18)));
            }

            row.setOnClickListener(v -> {
                configStore.setDefaultDownloadQuality(preset);
                dialog.dismiss();
            });
            listCard.addView(row);
        }
        body.addView(listCard);
        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        showBottomSheetDialog(activity, dialog, sheet, body, true);
    }

    // =========================================================================
    // 4. Unified Export, Audio Quality & Lyrics Settings Sheet
    // =========================================================================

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
        if (!isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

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
        titleCol.addView(AppleMusicViews.makeText(activity, "Rinha 设置", 20, t.labelPrimary, true));
        String summaryLine = "已发现 " + totalTracks + " 首缓存 · 已导出 " + exportedTracks + " 首 · v"
            + ModuleBuildInfo.VERSION_NAME;
        TextView sub = AppleMusicViews.makeText(activity, summaryLine, 12.5f, t.labelSecondary, false);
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
            v -> dialog.dismiss()
        ));
        sheet.addView(header);
        addStickyDivider(activity, sheet, t);

        // Scrollable Settings Body
        ScrollView scroll = makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(16));

        // ---------------------------------------------------------------------
        // Section 1: Download Audio Quality
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, "下载音质", t));
        LinearLayout qualityCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        AppleMusicViews.AppleSwitch askQualitySwitch = AppleMusicViews.addToggleRow(
            activity,
            qualityCard,
            "下载时询问音质",
            "点按下载按钮弹出音质面板，无需开启无损音频开关",
            configStore.isAskDownloadQuality(),
            t,
            null
        );

        AppleMusicViews.addHairlineDivider(activity, qualityCard, t, 18);

        LinearLayout defaultQualityBlock = new LinearLayout(activity);
        defaultQualityBlock.setOrientation(LinearLayout.VERTICAL);
        defaultQualityBlock.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(13));
        defaultQualityBlock.addView(
            AppleMusicViews.makeText(activity, "默认下载音质", 15, t.labelPrimary, false),
            AppleMusicViews.matchWrap(t.dp(2))
        );
        defaultQualityBlock.addView(
            AppleMusicViews.makeText(activity, "关闭询问或后台自动下载时生效", 12, t.labelSecondary, false),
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
            TextView pill = makeSelectablePill(activity, preset.shortLabel, t);
            defaultPillViews.put(preset, pill);
            LinearLayout targetRow = i < 3 ? row1 : row2;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 3 != 2) {
                lp.rightMargin = t.dp(8);
            }
            targetRow.addView(pill, lp);
        }
        defaultQualityBlock.addView(row1, AppleMusicViews.matchWrap(t.dp(8)));
        defaultQualityBlock.addView(row2);
        qualityCard.addView(defaultQualityBlock);

        AppleMusicViews.addHairlineDivider(activity, qualityCard, t, 18);

        // Atmos Fallback Segmented Control
        LinearLayout fallbackBlock = new LinearLayout(activity);
        fallbackBlock.setOrientation(LinearLayout.VERTICAL);
        fallbackBlock.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(14));
        fallbackBlock.addView(
            AppleMusicViews.makeText(activity, "杜比全景声无源回退", 15, t.labelPrimary, false),
            AppleMusicViews.matchWrap(t.dp(9))
        );

        List<DownloadQualityPreset> fbPresets = DownloadQualityPreset.atmosFallbackPresets();
        final DownloadQualityPreset[] selectedFallback = new DownloadQualityPreset[] {
            configStore.getAtmosFallbackQuality()
        };
        AppleMusicViews.AppleSegmentedControl fallbackSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(fbPresets.get(0).shortLabel, fbPresets.get(1).shortLabel, fbPresets.get(2).shortLabel)
        );
        int fbInitial = Math.max(0, fbPresets.indexOf(selectedFallback[0]));
        fallbackSeg.setSelectedIndex(fbInitial, false);
        fallbackSeg.setOnSelectListener(idx -> selectedFallback[0] = fbPresets.get(idx));
        fallbackBlock.addView(fallbackSeg);
        qualityCard.addView(fallbackBlock);

        body.addView(qualityCard);
        String atmosNote = deviceNativeAtmos
            ? "本机原生支持杜比全景声。Rinha 独立接管下载音质选择，随时可按需下载任意格式。"
            : "本机原生不支持杜比全景声播放；Rinha 已单独为下载解锁杜比全景声，下载后可导出 M4A 且不影响正常播放。";
        body.addView(
            AppleMusicViews.makeSectionFooter(activity, atmosNote, t),
            AppleMusicViews.matchWrap(t.dp(14))
        );

        Runnable syncDefaultPills = () -> {
            for (Map.Entry<DownloadQualityPreset, TextView> entry : defaultPillViews.entrySet()) {
                styleSelectablePill(entry.getValue(), entry.getKey() == selectedDefault[0], t);
            }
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
        body.addView(AppleMusicViews.makeSectionHeader(activity, "导出路径与文件", t));
        LinearLayout exportCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        LinearLayout dirBlock = new LinearLayout(activity);
        dirBlock.setOrientation(LinearLayout.VERTICAL);
        dirBlock.setPadding(t.dp(18), t.dp(14), t.dp(18), t.dp(14));
        dirBlock.addView(
            AppleMusicViews.makeText(activity, "保存目录", 15, t.labelPrimary, false),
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
            "按「艺人 / 专辑」分文件夹",
            "关闭时平铺保存；开启后按艺人/专辑层级整理",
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
            AppleMusicViews.makeMediumText(activity, "输出路径示例", 11, t.labelSecondary),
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
            "覆盖已存在的 M4A 文件",
            "关闭时自动跳过目标目录中已导出的曲目",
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
        body.addView(AppleMusicViews.makeSectionHeader(activity, "歌词嵌入 (M4A ©lyr)", t));
        LinearLayout lyricsCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        List<LyricsEmbedMode> lyricsModes = LyricsEmbedMode.allModes();
        final LyricsEmbedMode[] selectedLyricsMode = new LyricsEmbedMode[] {
            configStore.getLyricsEmbedMode()
        };

        LinearLayout lyricsSegWrap = new LinearLayout(activity);
        lyricsSegWrap.setOrientation(LinearLayout.VERTICAL);
        lyricsSegWrap.setPadding(t.dp(18), t.dp(14), t.dp(18), t.dp(14));

        AppleMusicViews.AppleSegmentedControl lyricsSeg = new AppleMusicViews.AppleSegmentedControl(
            activity,
            t,
            Arrays.asList(lyricsModes.get(0).label, lyricsModes.get(1).label, lyricsModes.get(2).label)
        );
        lyricsSegWrap.addView(lyricsSeg);
        lyricsCard.addView(lyricsSegWrap);

        LinearLayout lrcSubOptions = new LinearLayout(activity);
        lrcSubOptions.setOrientation(LinearLayout.VERTICAL);
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 18);
        AppleMusicViews.AppleSwitch syllableSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            "逐字时间轴 (增强 LRC)",
            "输出 <mm:ss.xx> 逐字时间戳，适合支持增强 LRC 的播放器",
            configStore.isLyricsSyllable(),
            t,
            null
        );
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 18);
        AppleMusicViews.AppleSwitch translationSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            "附带翻译歌词",
            "离线歌词含翻译时按同时间戳追加译文行",
            configStore.isLyricsTranslation(),
            t,
            null
        );
        AppleMusicViews.addHairlineDivider(activity, lrcSubOptions, t, 18);
        AppleMusicViews.AppleSwitch pronunciationSwitch = AppleMusicViews.addToggleRow(
            activity,
            lrcSubOptions,
            "附带音译 / 罗马音",
            "离线歌词含音译时追加音译行",
            configStore.isLyricsPronunciation(),
            t,
            null
        );
        lyricsCard.addView(lrcSubOptions);

        Runnable syncLyricsUi = () -> {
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
        body.addView(AppleMusicViews.makeSectionFooter(
            activity,
            "自动解密 Apple Music 离线歌词并嵌入 M4A，杜比全景声自动应用空间音频歌词偏移；上传/匹配曲目回退曲库明文歌词。",
            t
        ));

        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Sticky Footer Bar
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

        addStickyDivider(activity, sheet, t);
        LinearLayout footer = makeStickyFooterContainer(activity, t);

        TextView rescanBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "重新扫描",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        rescanBtn.setOnClickListener(v -> {
            persistAll.run();
            coordinator.refreshScanAsync();
            coordinator.postUserFeedback("正在重新扫描 Apple Music 缓存…");
            dialog.dismiss();
        });

        TextView saveBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "保存设置",
            t.accent,
            Color.WHITE,
            t
        );
        saveBtn.setOnClickListener(v -> {
            persistAll.run();
            coordinator.postUserFeedback("设置已保存");
            dialog.dismiss();
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        footer.addView(rescanBtn, lLp);
        footer.addView(saveBtn, rLp);
        sheet.addView(footer);

        showBottomSheetDialog(activity, dialog, sheet, footer, true);
    }

    // =========================================================================
    // 5. Track Detail & Async Lyrics Preview Sheet
    // =========================================================================

    public static void showTrackDetailDialog(
        Activity activity,
        TrackEntry track,
        ExportCoordinator coordinator
    ) {
        if (!isActivityValid(activity) || track == null) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

        // Header: Rounded Artwork + Metadata + Authentic Audio Badge + Close Button
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(t.dp(20), t.dp(4), t.dp(16), t.dp(16));

        if (!track.metadata.coverPath.isEmpty()) {
            Bitmap bmp = decodeThumbnail(track.metadata.coverPath, t.dp(76));
            if (bmp != null) {
                FrameLayout coverFrame = new FrameLayout(activity);
                coverFrame.setBackground(AppleMusicViews.strokedRoundedRect(
                    t.cardBg, t.artworkStroke, t.hairlinePx(), t.dpf(12)
                ));
                coverFrame.setClipToOutline(true);

                ImageView cover = new ImageView(activity);
                cover.setImageBitmap(bmp);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                coverFrame.addView(cover, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));

                LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(t.dp(66), t.dp(66));
                imgLp.rightMargin = t.dp(14);
                headerRow.addView(coverFrame, imgLp);
            }
        }

        LinearLayout metaCol = new LinearLayout(activity);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = AppleMusicViews.makeText(activity, track.shortTitle(), 17.5f, t.labelPrimary, true);
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        metaCol.addView(nameTv);

        String artistAlbum = joinNonEmpty(" · ", track.metadata.artist, track.metadata.album);
        if (!artistAlbum.isEmpty()) {
            TextView aaTv = AppleMusicViews.makeText(activity, artistAlbum, 13, t.labelSecondary, false);
            aaTv.setMaxLines(1);
            aaTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams aaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            aaLp.topMargin = t.dp(2);
            metaCol.addView(aaTv, aaLp);
        }

        // Authentic Apple Music audio format micro-badge + year/genre
        LinearLayout badgeLine = new LinearLayout(activity);
        badgeLine.setOrientation(LinearLayout.HORIZONTAL);
        badgeLine.setGravity(Gravity.CENTER_VERTICAL);

        String formatLabel = track.audioFormat != null ? track.audioFormat.compactBadge : track.qualityLabel;
        int badgeFg = formatAccentColor(track.audioFormat, t);
        int badgeBg = AppleMusicTheme.withAlpha(badgeFg, t.dark ? 0x2B : 0x1C);
        badgeLine.addView(AppleMusicViews.makeMicroBadge(activity, formatLabel, badgeBg, badgeFg, t));

        StringBuilder extraTags = new StringBuilder();
        if (track.metadata.year > 0) {
            extraTags.append(track.metadata.year);
        }
        if (!track.metadata.genre.isEmpty()) {
            if (extraTags.length() > 0) extraTags.append(" · ");
            extraTags.append(track.metadata.genre);
        }
        String discTrack = track.metadata.formatDiscTrack();
        if (!discTrack.isEmpty()) {
            if (extraTags.length() > 0) extraTags.append(" · ");
            extraTags.append(discTrack);
        }
        if (extraTags.length() > 0) {
            TextView extraTv = AppleMusicViews.makeText(activity, extraTags.toString(), 11.5f, t.labelSecondary, false);
            extraTv.setSingleLine(true);
            extraTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            eLp.leftMargin = t.dp(7);
            badgeLine.addView(extraTv, eLp);
        }

        LinearLayout.LayoutParams blLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        blLp.topMargin = t.dp(6);
        metaCol.addView(badgeLine, blLp);

        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mcLp.rightMargin = t.dp(8);
        headerRow.addView(metaCol, mcLp);
        headerRow.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> dialog.dismiss()
        ));
        sheet.addView(headerRow);

        // Info Grouped Card
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(0), t.dp(16), t.dp(14));

        File outputFile = coordinator.resolveOutputFile(track);
        long exportedSize = coordinator.getExportedFileSize(track);
        boolean exported = exportedSize > 0;

        LinearLayout infoCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        // Row 1: Path (tap to copy)
        LinearLayout pathRow = new LinearLayout(activity);
        pathRow.setOrientation(LinearLayout.VERTICAL);
        pathRow.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(13));
        pathRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        pathRow.setClickable(true);

        LinearLayout pathTop = new LinearLayout(activity);
        pathTop.setOrientation(LinearLayout.HORIZONTAL);
        pathTop.setGravity(Gravity.CENTER_VERTICAL);
        pathTop.addView(
            AppleMusicViews.makeMediumText(activity, exported ? "已导出文件" : "目标导出路径", 12.5f, t.labelSecondary),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        pathTop.addView(AppleMusicViews.makeMediumText(activity, "复制路径", 12, t.accent));
        pathRow.addView(pathTop, AppleMusicViews.matchWrap(t.dp(4)));

        TextView pathVal = AppleMusicViews.makeText(activity, outputFile.getAbsolutePath(), 13, t.labelPrimary, false);
        pathVal.setTypeface(Typeface.MONOSPACE);
        pathRow.addView(pathVal, AppleMusicViews.matchWrap(t.dp(4)));

        String sizeDetail = exported
            ? String.format(Locale.US, "%.2f MB · 原样音轨（含标签、封面与歌词）", exportedSize / (1024.0 * 1024.0))
            : ("源文件大小：" + track.formatFileSize());
        pathRow.addView(AppleMusicViews.makeText(activity, sizeDetail, 12, t.labelSecondary, false));
        pathRow.setOnClickListener(v -> copyPathToClipboard(activity, outputFile.getAbsolutePath(), coordinator));
        infoCard.addView(pathRow);

        // Row 2: Lyrics Status & Preview
        AppleMusicViews.addHairlineDivider(activity, infoCard, t, 18);
        LinearLayout lyricsRow = new LinearLayout(activity);
        lyricsRow.setOrientation(LinearLayout.HORIZONTAL);
        lyricsRow.setGravity(Gravity.CENTER_VERTICAL);
        lyricsRow.setPadding(t.dp(18), t.dp(13), t.dp(16), t.dp(13));

        LinearLayout lyricsInfoCol = new LinearLayout(activity);
        lyricsInfoCol.setOrientation(LinearLayout.VERTICAL);
        lyricsInfoCol.addView(AppleMusicViews.makeMediumText(
            activity,
            "离线歌词 · " + coordinator.getConfigStore().lyricsSummary(),
            12.5f,
            t.labelSecondary
        ));
        String initialLyricsStatus = track.metadata.hasLocalLyrics() ? "正在解密解析本地歌词…" : "无本地缓存歌词";
        TextView lyricsStatusText = AppleMusicViews.makeText(activity, initialLyricsStatus, 14, t.labelPrimary, false);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lsLp.topMargin = t.dp(2);
        lyricsInfoCol.addView(lyricsStatusText, lsLp);

        TextView previewChip = AppleMusicViews.makeCapsuleBadge(activity, "预览歌词", t.accentSoftBg, t.accent, t);
        previewChip.setVisibility(View.GONE);

        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lcLp.rightMargin = t.dp(10);
        lyricsRow.addView(lyricsInfoCol, lcLp);
        lyricsRow.addView(previewChip);
        infoCard.addView(lyricsRow);

        body.addView(infoCard);
        sheet.addView(body);

        if (track.metadata.hasLocalLyrics()) {
            coordinator.resolveLyricsAsync(track, resolved -> {
                if (!dialog.isShowing() || !isActivityValid(activity)) {
                    return;
                }
                lyricsStatusText.setText(resolved.statusLabel);
                if (resolved.hasSourceLyrics() && !resolved.formattedText.isEmpty()) {
                    previewChip.setVisibility(View.VISIBLE);
                    lyricsRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
                    lyricsRow.setClickable(true);
                    View.OnClickListener openLyrics = v -> showLyricsPreviewDialog(
                        activity,
                        track.shortTitle(),
                        resolved.statusLabel,
                        resolved.formattedText,
                        coordinator
                    );
                    previewChip.setOnClickListener(openLyrics);
                    lyricsRow.setOnClickListener(openLyrics);
                }
            });
        }

        // Bottom Action Bar
        addStickyDivider(activity, sheet, t);
        LinearLayout footer = makeStickyFooterContainer(activity, t);

        TextView copyBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "复制路径",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        copyBtn.setOnClickListener(v -> copyPathToClipboard(activity, outputFile.getAbsolutePath(), coordinator));

        TextView exportBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            exported ? "重新导出覆盖" : "立即导出 M4A",
            t.accent,
            Color.WHITE,
            t
        );
        exportBtn.setOnClickListener(v -> {
            dialog.dismiss();
            coordinator.exportTracksAsync(
                Collections.singletonList(track),
                track.shortTitle(),
                exported,
                null
            );
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        footer.addView(copyBtn, lLp);
        footer.addView(exportBtn, rLp);
        sheet.addView(footer);

        showBottomSheetDialog(activity, dialog, sheet, footer, false);
    }

    // =========================================================================
    // 6. Lyrics Preview Sheet
    // =========================================================================

    public static void showLyricsPreviewDialog(
        Activity activity,
        String trackTitle,
        String lyricsStatus,
        String lyricsContent,
        ExportCoordinator coordinator
    ) {
        if (!isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(12));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = AppleMusicViews.makeText(
            activity,
            (trackTitle == null || trackTitle.isEmpty()) ? "歌词预览" : trackTitle,
            18.5f,
            t.labelPrimary,
            true
        );
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleTv);
        titleCol.addView(AppleMusicViews.makeText(
            activity,
            (lyricsStatus == null ? "" : lyricsStatus) + " · " + coordinator.getConfigStore().lyricsSummary(),
            12,
            t.labelSecondary,
            false
        ));

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(10);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> dialog.dismiss()
        ));
        sheet.addView(header);

        LinearLayout bodyWrap = new LinearLayout(activity);
        bodyWrap.setOrientation(LinearLayout.VERTICAL);
        bodyWrap.setPadding(t.dp(16), t.dp(0), t.dp(16), t.dp(14));

        ScrollView lyricsScroll = new ScrollView(activity);
        lyricsScroll.setBackground(AppleMusicViews.roundedRect(t.cardBg, t.dpf(20)));
        lyricsScroll.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));
        TextView bodyView = AppleMusicViews.makeText(
            activity,
            lyricsContent == null ? "" : lyricsContent,
            12.5f,
            t.labelPrimary,
            false
        );
        bodyView.setTypeface(Typeface.MONOSPACE);
        bodyView.setTextIsSelectable(true);
        bodyView.setLineSpacing(t.dpf(4), 1.0f);
        lyricsScroll.addView(
            bodyView,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        int maxHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.54f);
        bodyWrap.addView(lyricsScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.max(t.dp(220), maxHeight)
        ));
        sheet.addView(bodyWrap);

        addStickyDivider(activity, sheet, t);
        LinearLayout footer = makeStickyFooterContainer(activity, t);

        TextView closeBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "关闭",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        closeBtn.setOnClickListener(v -> dialog.dismiss());

        TextView copyBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "复制歌词",
            t.accent,
            Color.WHITE,
            t
        );
        copyBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("rinha_lyrics", lyricsContent));
                    coordinator.postUserFeedback("已复制歌词内容");
                }
            } catch (Throwable ignored) {
            }
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        footer.addView(closeBtn, lLp);
        footer.addView(copyBtn, rLp);
        sheet.addView(footer);

        showBottomSheetDialog(activity, dialog, sheet, footer, false);
    }

    // =========================================================================
    // 7. Already Exported Confirmation Sheet
    // =========================================================================

    public static void showAlreadyExportedConfirmDialog(
        Activity activity,
        String scopeLabel,
        int trackCount,
        String outputDirLabel,
        Runnable onConfirmOverwrite
    ) {
        if (!isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = createSheetDialog(activity);

        LinearLayout sheet = createSheetRoot(activity, t);
        AppleMusicViews.addDragGrabber(activity, sheet, t);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(22), t.dp(6), t.dp(22), t.dp(18));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        View icon = AppleMusicViews.makeIconPlatter(
            activity, AppleMusicViews.Glyph.EXPORT, t.accentSoftBg, t.accent, 38, 19, 11, t
        );
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(38), t.dp(38));
        iLp.rightMargin = t.dp(12);
        topRow.addView(icon, iLp);
        topRow.addView(
            AppleMusicViews.makeText(activity, "曲目均已导出", 19, t.labelPrimary, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        body.addView(topRow, AppleMusicViews.matchWrap(t.dp(10)));

        TextView msg = AppleMusicViews.makeText(
            activity,
            "「" + scopeLabel + "」中的全部 " + trackCount + " 首曲目已存在于 " + outputDirLabel + "。是否重新导出并覆盖现有文件？",
            14,
            t.labelSecondary,
            false
        );
        msg.setLineSpacing(t.dpf(3), 1.0f);
        body.addView(msg);
        sheet.addView(body);

        addStickyDivider(activity, sheet, t);
        LinearLayout footer = makeStickyFooterContainer(activity, t);

        TextView cancelBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "取消",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        cancelBtn.setOnClickListener(v -> dialog.dismiss());

        TextView overwriteBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            "覆盖重导 (" + trackCount + " 首)",
            t.accent,
            Color.WHITE,
            t
        );
        overwriteBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (onConfirmOverwrite != null) {
                onConfirmOverwrite.run();
            }
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        footer.addView(cancelBtn, lLp);
        footer.addView(overwriteBtn, rLp);
        sheet.addView(footer);

        showBottomSheetDialog(activity, dialog, sheet, footer, false);
    }

    // =========================================================================
    // Shared Sheet Chrome & Visual Helpers
    // =========================================================================

    private static LinearLayout createSheetRoot(Activity activity, AppleMusicTheme t) {
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(AppleMusicViews.sheetBackground(t));
        sheet.setClipToOutline(true);
        return sheet;
    }

    private static ScrollView makeSheetScrollView(Context context) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        return scroll;
    }

    private static LinearLayout makeStickyFooterContainer(Context context, AppleMusicTheme t) {
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(18));
        return footer;
    }

    private static void addStickyDivider(Context context, LinearLayout parent, AppleMusicTheme t) {
        View line = new View(context);
        line.setBackgroundColor(t.separator);
        parent.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.hairlinePx()));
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

    private static TextView makeSelectablePill(Context context, String label, AppleMusicTheme t) {
        TextView tv = AppleMusicViews.makeText(context, label, 12.5f, t.labelPrimary, false);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(t.dp(8), t.dp(9), t.dp(8), t.dp(9));
        tv.setClickable(true);
        return tv;
    }

    private static void styleSelectablePill(TextView pill, boolean active, AppleMusicTheme t) {
        if (active) {
            pill.setBackground(AppleMusicViews.clickableRounded(t.accent, 0x33FFFFFF, t.dpf(12)));
            pill.setTextColor(Color.WHITE);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            pill.setBackground(AppleMusicViews.clickableRounded(t.fillQuaternary, t.rippleColor, t.dpf(12)));
            pill.setTextColor(t.labelPrimary);
            pill.setTypeface(Typeface.DEFAULT);
        }
    }

    private static final class QualityVisual {
        final AppleMusicViews.Glyph glyph;
        final int bg;
        final int fg;

        QualityVisual(AppleMusicViews.Glyph glyph, int bg, int fg) {
            this.glyph = glyph;
            this.bg = bg;
            this.fg = fg;
        }
    }

    private static QualityVisual qualityVisualOf(DownloadQualityPreset preset, AppleMusicTheme t) {
        if (preset == DownloadQualityPreset.DOLBY_ATMOS) {
            return new QualityVisual(AppleMusicViews.Glyph.ATMOS, t.blueSoftBg, t.blueAccent);
        }
        if (preset == DownloadQualityPreset.HI_RES_LOSSLESS) {
            int fg = t.hiResAccent;
            return new QualityVisual(
                AppleMusicViews.Glyph.HIRES,
                AppleMusicTheme.withAlpha(fg, t.dark ? 0x2B : 0x1E),
                fg
            );
        }
        if (preset == DownloadQualityPreset.LOSSLESS) {
            return new QualityVisual(AppleMusicViews.Glyph.LOSSLESS, t.accentSoftBg, t.accent);
        }
        if (preset == DownloadQualityPreset.FOLLOW_APP) {
            return new QualityVisual(AppleMusicViews.Glyph.SLIDERS, t.fillTertiary, t.labelPrimary);
        }
        return new QualityVisual(AppleMusicViews.Glyph.AAC, t.fillTertiary, t.labelSecondary);
    }

    private static int formatAccentColor(AudioFormatInfo fmt, AppleMusicTheme t) {
        if (fmt == null) {
            return t.accent;
        }
        switch (fmt.category) {
            case AudioFormatInfo.CATEGORY_ATMOS:
            case AudioFormatInfo.CATEGORY_DOLBY:
                return t.blueAccent;
            case AudioFormatInfo.CATEGORY_HIRES_ALAC:
                return t.hiResAccent;
            case AudioFormatInfo.CATEGORY_ALAC:
                return t.accent;
            default:
                return t.labelSecondary;
        }
    }

    private static String buildAtmosOptionSubtitle(DownloadQualityPreset fallback, boolean deviceNativeAtmos) {
        String base = "E-AC-3 JOC · 无源回退至 " + fallback.shortLabel;
        return deviceNativeAtmos ? base : (base + "（非全景声设备可导出）");
    }

    private static TrackMetadata selectPreviewMetadata(List<TrackEntry> tracks) {
        if (tracks != null) {
            for (TrackEntry entry : tracks) {
                if (entry != null && entry.metadata != null && !entry.metadata.title.isEmpty()) {
                    return entry.metadata;
                }
            }
        }
        return TrackMetadata.SAMPLE_PREVIEW;
    }

    private static void copyPathToClipboard(Activity activity, String path, ExportCoordinator coordinator) {
        try {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("rinha_export_path", path));
                coordinator.postUserFeedback("已复制文件路径");
            }
        } catch (Throwable ignored) {
        }
    }

    private static Dialog createSheetDialog(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }

    private static void showBottomSheetDialog(
        Activity activity,
        Dialog dialog,
        View sheetRoot,
        View bottomInsetTarget,
        boolean capMaxHeight
    ) {
        int maxSheetHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.88f);
        View contentView = capMaxHeight ? new MaxHeightFrameLayout(activity, maxSheetHeight, sheetRoot) : sheetRoot;

        dialog.setContentView(
            contentView,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.56f;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }

        // Respect system gesture navigation bar inset cleanly
        if (bottomInsetTarget != null) {
            final int origLeft = bottomInsetTarget.getPaddingLeft();
            final int origTop = bottomInsetTarget.getPaddingTop();
            final int origRight = bottomInsetTarget.getPaddingRight();
            final int origBottom = bottomInsetTarget.getPaddingBottom();
            sheetRoot.setOnApplyWindowInsetsListener((v, insets) -> {
                int navBottom = Build.VERSION.SDK_INT >= 30
                    ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                    : insets.getSystemWindowInsetBottom();
                bottomInsetTarget.setPadding(origLeft, origTop, origRight, origBottom + navBottom);
                return insets;
            });
        }

        dialog.show();

        // Smooth Apple-style spring-decelerate sheet entrance
        float slidePx = activity.getResources().getDisplayMetrics().density * 44f;
        sheetRoot.setTranslationY(slidePx);
        sheetRoot.setAlpha(0f);
        sheetRoot.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(230L)
            .setInterpolator(new DecelerateInterpolator(2.0f))
            .start();
    }

    /**
     * Wraps a bottom sheet so scrollable sheets size naturally to content while never exceeding
     * {@code maxHeightPx}, keeping sticky headers and footers anchored on screen.
     */
    private static final class MaxHeightFrameLayout extends FrameLayout {
        private final int maxHeightPx;

        MaxHeightFrameLayout(Context context, int maxHeightPx, View child) {
            super(context);
            this.maxHeightPx = maxHeightPx;
            addView(child, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            int capped = (mode == MeasureSpec.UNSPECIFIED)
                ? maxHeightPx
                : Math.min(size, maxHeightPx);
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST));
        }
    }

    private static Bitmap decodeThumbnail(String path, int targetPx) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int sample = 1;
            int maxDim = Math.max(opts.outWidth, opts.outHeight);
            while (maxDim / sample > targetPx * 2) {
                sample *= 2;
            }
            BitmapFactory.Options real = new BitmapFactory.Options();
            real.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, real);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String joinNonEmpty(String sep, String a, String b) {
        boolean hasA = a != null && !a.isEmpty();
        boolean hasB = b != null && !b.isEmpty();
        if (hasA && hasB) {
            return a + sep + b;
        }
        return hasA ? a : (hasB ? b : "");
    }

    private static boolean isActivityValid(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }
}
