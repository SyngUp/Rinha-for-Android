package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.storage.ModuleConfigStore;
import java.util.List;

/**
 * Per-download one-tap quality picker and default download quality selector sheets.
 */
final class DownloadQualitySheets {
    private DownloadQualitySheets() {}

    static void showDownloadQualityPicker(
        Activity activity,
        String itemTitle,
        String itemArtist,
        String contentTypeLabel,
        boolean deviceNativeAtmos,
        ModuleConfigStore configStore,
        ExportDialogs.DownloadQualitySelectionCallback onSelected,
        Runnable onOpenSettings
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);

        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Header: Compact metadata badges + title + Liquid Glass Close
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
            (contentTypeLabel == null || contentTypeLabel.isEmpty())
                ? RinhaStrings.pickerDefaultBadge()
                : contentTypeLabel,
            t.accentSoftBg,
            t.accent,
            t
        ));
        if (!deviceNativeAtmos) {
            TextView atmosUnlocked = AppleMusicViews.makeMicroBadge(
                activity,
                RinhaStrings.pickerAtmosUnlockedBadge(),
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

        String heading = (itemTitle != null && !itemTitle.isEmpty())
            ? itemTitle
            : RinhaStrings.pickerDefaultTitle();
        TextView titleView = AppleMusicViews.makeText(activity, heading, 18.5f, t.labelPrimary, true);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleView);

        TextView subView = AppleMusicViews.makeText(
            activity,
            RinhaStrings.pickerSubtitle(itemArtist),
            12.5f,
            t.labelSecondary,
            false
        );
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
            v -> BottomSheetHost.dismissAnimated(sheet, dialog)
        ));
        BottomSheetHost.attachSwipeToDismiss(header, sheet, dialog, t);
        sheet.addView(header);

        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(2), t.dp(16), t.dp(12));

        final AppleMusicViews.AppleSwitch[] rememberSwitchHolder = new AppleMusicViews.AppleSwitch[1];
        final TextView[] atmosDescHolder = new TextView[1];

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
            row.setBackground(isLast
                ? AppleMusicViews.clickableTintedRowBg(t.selectedRowBg, t.rippleColor)
                : AppleMusicViews.clickableRowBg(t.rippleColor));
            row.setClickable(true);

            BottomSheetHost.QualityVisual qv = BottomSheetHost.qualityVisualOf(preset, t);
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
                preset.title(),
                15.5f,
                isLast ? t.accent : t.labelPrimary
            ));
            if (isLast) {
                TextView lastTag = AppleMusicViews.makeMicroBadge(
                    activity, RinhaStrings.badgeLastUsed(), t.accentSoftBg, t.accent, t
                );
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                lLp.leftMargin = t.dp(7);
                nameLine.addView(lastTag, lLp);
            }
            textCol.addView(nameLine);

            String descText = preset == DownloadQualityPreset.DOLBY_ATMOS
                ? RinhaStrings.atmosOptionSubtitle(configStore.getAtmosFallbackQuality().shortLabel(), deviceNativeAtmos)
                : preset.description();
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
            AppleMusicViews.makeText(activity, RinhaStrings.atmosFallbackTitle(), 14.5f, t.labelPrimary, false),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        LinearLayout fbChip = AppleMusicViews.makeInteractiveChip(
            activity,
            configStore.getAtmosFallbackQuality().shortLabel(),
            AppleMusicViews.Glyph.REFRESH,
            t.fillTertiary,
            t.labelPrimary,
            t
        );
        final TextView fbChipLabel = (TextView) fbChip.getChildAt(0);
        fbRow.addView(fbChip);
        fbRow.setOnClickListener(v -> {
            DownloadQualityPreset next = configStore.getAtmosFallbackQuality().nextAtmosFallback();
            configStore.setAtmosFallbackQuality(next);
            fbChipLabel.setText(next.shortLabel());
            if (atmosDescHolder[0] != null) {
                atmosDescHolder[0].setText(RinhaStrings.atmosOptionSubtitle(next.shortLabel(), deviceNativeAtmos));
            }
        });
        optsCard.addView(fbRow);

        AppleMusicViews.addHairlineDivider(activity, optsCard, t, 18);
        rememberSwitchHolder[0] = AppleMusicViews.addToggleRow(
            activity,
            optsCard,
            RinhaStrings.rememberChoiceTitle(),
            RinhaStrings.rememberChoiceSub(),
            false,
            t,
            null
        );
        body.addView(optsCard);

        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom Utility Bar: Follow Native + More Settings
        BottomSheetHost.addStickyDivider(activity, sheet, t);
        LinearLayout footer = BottomSheetHost.makeStickyFooterContainer(activity, t);

        TextView nativeBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.buttonFollowNative(),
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
                RinhaStrings.buttonMoreSettings(),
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

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, true);
    }

    static void showDefaultDownloadQuality(
        Activity activity,
        boolean deviceNativeAtmos,
        ModuleConfigStore configStore
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);

        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(12));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(activity, RinhaStrings.defaultQualityTitle(), 19, t.labelPrimary, true));
        TextView sub = AppleMusicViews.makeText(
            activity,
            RinhaStrings.defaultQualitySheetSub(),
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
            v -> BottomSheetHost.dismissAnimated(sheet, dialog)
        ));
        BottomSheetHost.attachSwipeToDismiss(header, sheet, dialog, t);
        sheet.addView(header);

        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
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
            row.setBackground(selected
                ? AppleMusicViews.clickableTintedRowBg(t.selectedRowBg, t.rippleColor)
                : AppleMusicViews.clickableRowBg(t.rippleColor));
            row.setClickable(true);

            BottomSheetHost.QualityVisual qv = BottomSheetHost.qualityVisualOf(preset, t);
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
                preset.title(),
                15.5f,
                selected ? t.accent : t.labelPrimary
            ));
            String desc = preset == DownloadQualityPreset.DOLBY_ATMOS
                ? RinhaStrings.atmosOptionSubtitle(configStore.getAtmosFallbackQuality().shortLabel(), deviceNativeAtmos)
                : preset.description();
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

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, body, true);
    }
}
