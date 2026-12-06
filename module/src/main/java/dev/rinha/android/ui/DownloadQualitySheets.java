package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.storage.ModuleConfigStore;
import java.util.List;

/**
 * One-tap Audio Mastering Format Picker and Default Download Quality selector sheets.
 *
 * <p>Uses audio-coded leading glyphs paired with monospaced technical spec tags
 * ({@code E-AC-3}, {@code 24/192}, {@code 24/48}, {@code 256k}, {@code 64k}) for rapid
 * scanning without duplicate icon clutter.
 */
final class DownloadQualitySheets {
    interface PresetClickListener {
        void onPresetClicked(DownloadQualityPreset preset);
    }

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
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t, dismissSheet);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Header: Metadata Eyebrow + Title (up to 2 lines) + Artist + 44dp Accessible Close
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(0), t.dp(12), t.dp(10));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        AppleMusicViews.FlowChipLayout badgeRow = new AppleMusicViews.FlowChipLayout(activity, t.dp(6), t.dp(4));
        badgeRow.addView(AppleMusicViews.makeMicroBadge(
            activity,
            (contentTypeLabel == null || contentTypeLabel.isEmpty())
                ? RinhaStrings.pickerDefaultBadge()
                : contentTypeLabel,
            t.accentSoftBg,
            t.accentInk,
            t
        ));
        if (!deviceNativeAtmos) {
            badgeRow.addView(AppleMusicViews.makeMicroBadge(
                activity,
                RinhaStrings.pickerAtmosUnlockedBadge(),
                t.blueSoftBg,
                t.blueAccent,
                t
            ));
        }
        titleCol.addView(badgeRow, AppleMusicViews.matchWrap(t.dp(6)));

        String heading = (itemTitle != null && !itemTitle.isEmpty())
            ? itemTitle
            : RinhaStrings.pickerDefaultTitle();
        TextView titleView = AppleMusicViews.makeText(activity, heading, AppleMusicTheme.TYPE_SUBTITLE, t.labelPrimary, true);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleView);

        TextView subView = AppleMusicViews.makeText(
            activity,
            RinhaStrings.pickerSubtitle(itemArtist),
            AppleMusicTheme.TYPE_FOOTNOTE,
            t.labelSecondary,
            false
        );
        subView.setMaxLines(t.isAccessibilityFontScale ? 3 : 2);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = t.dp(2);
        titleCol.addView(subView, subLp);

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
        sheet.addView(header);

        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(16));

        final AppleMusicViews.AppleSwitch[] rememberSwitchHolder = new AppleMusicViews.AppleSwitch[1];
        final TextView[] atmosDescHolder = new TextView[1];

        // Mastering Format List Card (clean leading glyph + trailing technical spec tag)
        DownloadQualityPreset lastUsed = configStore.getLastDownloadQuality();
        LinearLayout listCard = AppleMusicViews.makeSheetGroupCard(activity, t);
        List<DownloadQualityPreset> presets = DownloadQualityPreset.pickerPresets();
        for (int i = 0; i < presets.size(); i++) {
            if (i > 0) {
                AppleMusicViews.addHairlineDivider(activity, listCard, t, 64);
            }
            DownloadQualityPreset preset = presets.get(i);
            boolean isLast = preset == lastUsed;
            String descText = preset == DownloadQualityPreset.DOLBY_ATMOS
                ? RinhaStrings.atmosOptionSubtitle(configStore.getAtmosFallbackQuality().shortLabel(), deviceNativeAtmos)
                : preset.description();

            TextView[] descOut = new TextView[1];
            View row = makeFormatOptionRow(
                activity,
                preset,
                descText,
                isLast,
                false,
                t,
                descOut,
                v -> {
                    boolean remember = rememberSwitchHolder[0] != null && rememberSwitchHolder[0].isChecked();
                    dialog.dismiss();
                    if (onSelected != null) {
                        onSelected.onSelected(preset, remember);
                    }
                }
            );
            if (preset == DownloadQualityPreset.DOLBY_ATMOS) {
                atmosDescHolder[0] = descOut[0];
            }
            listCard.addView(row);
        }
        body.addView(listCard, AppleMusicViews.matchWrap(t.dp(14)));

        // Secondary Options Card: Atmos fallback cycler + Remember toggle
        LinearLayout optsCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        LinearLayout fbRow = new LinearLayout(activity);
        fbRow.setOrientation(t.isAccessibilityFontScale ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        fbRow.setGravity(t.isAccessibilityFontScale ? Gravity.START : Gravity.CENTER_VERTICAL);
        fbRow.setMinimumHeight(t.dp(54));
        fbRow.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));
        fbRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        fbRow.setClickable(true);
        fbRow.setFocusable(true);
        AppleMusicViews.attachRoleDelegate(fbRow, Button.class.getName(), null);

        TextView fbLabel = AppleMusicViews.makeMediumText(
            activity, RinhaStrings.atmosFallbackTitle(), AppleMusicTheme.TYPE_CALLOUT, t.labelPrimary
        );
        if (t.isAccessibilityFontScale) {
            fbRow.addView(fbLabel, AppleMusicViews.matchWrap(t.dp(8)));
        } else {
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            fLp.rightMargin = t.dp(10);
            fbRow.addView(fbLabel, fLp);
        }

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

        AppleMusicViews.addHairlineDivider(activity, optsCard, t, 16);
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
        FrameLayout scrollFrame = BottomSheetHost.wrapWithScrollEdgeFades(activity, scroll, t.sheetBg, true, true, t);
        sheet.addView(scrollFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Equal-Width Calm Utility Footer
        TextView nativeBtn = AppleMusicViews.makeSecondaryButton(activity, RinhaStrings.buttonFollowNative(), t);
        nativeBtn.setOnClickListener(v -> {
            boolean remember = rememberSwitchHolder[0] != null && rememberSwitchHolder[0].isChecked();
            dialog.dismiss();
            if (onSelected != null) {
                onSelected.onSelected(DownloadQualityPreset.FOLLOW_APP, remember);
            }
        });

        TextView settingsBtn = null;
        if (onOpenSettings != null) {
            settingsBtn = AppleMusicViews.makeCapsuleButton(
                activity,
                RinhaStrings.buttonMoreSettings(),
                t.accentSoftBg,
                t.accentInk,
                t
            );
            settingsBtn.setOnClickListener(v -> {
                dialog.dismiss();
                onOpenSettings.run();
            });
        }
        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, nativeBtn, settingsBtn, t);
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
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t, dismissSheet);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(0), t.dp(12), t.dp(10));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(
            activity, RinhaStrings.defaultQualityTitle(), AppleMusicTheme.TYPE_TITLE, t.labelPrimary, true
        ));
        TextView sub = AppleMusicViews.makeText(
            activity,
            RinhaStrings.defaultQualitySheetSub(),
            AppleMusicTheme.TYPE_FOOTNOTE,
            t.labelSecondary,
            false
        );
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sLp.topMargin = t.dp(2);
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
        sheet.addView(header);

        ScrollView scroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(22));

        body.addView(buildDefaultQualityListCard(
            activity,
            configStore.getDefaultDownloadQuality(),
            configStore.getAtmosFallbackQuality().shortLabel(),
            deviceNativeAtmos,
            t,
            preset -> {
                configStore.setDefaultDownloadQuality(preset);
                dialog.dismiss();
            }
        ));

        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        FrameLayout scrollFrame = BottomSheetHost.wrapWithScrollEdgeFades(activity, scroll, t.sheetBg, true, false, t);
        sheet.addView(scrollFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, body, true);
    }

    /**
     * Reusable full-row Default Download Quality selection list shared by both
     * {@link #showDefaultDownloadQuality} and {@link SettingsSheet}'s in-sheet drill-down.
     */
    static LinearLayout buildDefaultQualityListCard(
        Context context,
        DownloadQualityPreset current,
        String atmosFallbackShort,
        boolean deviceNativeAtmos,
        AppleMusicTheme t,
        PresetClickListener onSelect
    ) {
        LinearLayout listCard = AppleMusicViews.makeSheetGroupCard(context, t);
        List<DownloadQualityPreset> presets = DownloadQualityPreset.defaultSettingPresets();
        for (int i = 0; i < presets.size(); i++) {
            if (i > 0) {
                AppleMusicViews.addHairlineDivider(context, listCard, t, 64);
            }
            DownloadQualityPreset preset = presets.get(i);
            boolean selected = preset == current;
            String desc = preset == DownloadQualityPreset.DOLBY_ATMOS
                ? RinhaStrings.atmosOptionSubtitle(atmosFallbackShort, deviceNativeAtmos)
                : preset.description();
            listCard.addView(makeFormatOptionRow(
                context,
                preset,
                desc,
                selected,
                true,
                t,
                null,
                v -> {
                    if (onSelect != null) {
                        onSelect.onPresetClicked(preset);
                    }
                }
            ));
        }
        return listCard;
    }

    private static View makeFormatOptionRow(
        Context context,
        DownloadQualityPreset preset,
        String descText,
        boolean highlighted,
        boolean showCheckmark,
        AppleMusicTheme t,
        TextView[] descOut,
        View.OnClickListener onClick
    ) {
        BottomSheetHost.QualityVisual qv = BottomSheetHost.qualityVisualOf(preset, t);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(t.dp(62));
        row.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        row.setBackground(highlighted
            ? AppleMusicViews.clickableTintedRowBg(t.selectedRowBg, t.rippleColor)
            : AppleMusicViews.clickableRowBg(t.rippleColor));
        row.setClickable(true);
        row.setFocusable(true);
        row.setSelected(highlighted);
        row.setContentDescription(RinhaStrings.a11yQualityFormat(preset.title(), qv.specTag, descText));
        AppleMusicViews.attachRoleDelegate(row, Button.class.getName(), highlighted);
        row.setOnClickListener(onClick);

        View iconPlatter = AppleMusicViews.makeIconPlatter(
            context, qv.glyph, qv.bg, qv.fg, 36, 18, 10, t
        );
        LinearLayout.LayoutParams ipLp = (LinearLayout.LayoutParams) iconPlatter.getLayoutParams();
        ipLp.rightMargin = t.dp(12);
        row.addView(iconPlatter, ipLp);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameLine = new LinearLayout(context);
        nameLine.setOrientation(LinearLayout.HORIZONTAL);
        nameLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleTv = AppleMusicViews.makeSemiboldText(
            context,
            preset.title(),
            AppleMusicTheme.TYPE_BODY,
            highlighted ? t.accentInk : t.labelPrimary
        );
        titleTv.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        nameLine.addView(titleTv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        if (highlighted && !showCheckmark) {
            TextView lastTag = AppleMusicViews.makeMicroBadge(
                context, RinhaStrings.badgeLastUsed(), t.accentSoftBg, t.accentInk, t
            );
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lLp.leftMargin = t.dp(7);
            nameLine.addView(lastTag, lLp);
        }
        textCol.addView(nameLine);

        TextView descView = AppleMusicViews.makeText(context, descText, AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false);
        descView.setMaxLines(t.isAccessibilityFontScale ? 3 : 2);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        descView.setLineSpacing(t.dpf(1.5f), 1.0f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        dLp.topMargin = t.dp(2);
        textCol.addView(descView, dLp);
        if (descOut != null && descOut.length > 0) {
            descOut[0] = descView;
        }

        if (t.isAccessibilityFontScale) {
            TextView stackedSpec = AppleMusicViews.makeSpecTag(
                context, qv.specTag, highlighted ? qv.bg : t.fillQuaternary, highlighted ? qv.fg : t.labelSecondary, t
            );
            LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            spLp.topMargin = t.dp(6);
            textCol.addView(stackedSpec, spLp);
        }

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = t.dp(10);
        row.addView(textCol, colLp);

        if (!t.isAccessibilityFontScale) {
            TextView specTag = AppleMusicViews.makeSpecTag(
                context,
                qv.specTag,
                highlighted ? qv.bg : t.fillQuaternary,
                highlighted ? qv.fg : t.labelSecondary,
                t
            );
            row.addView(specTag);
        }

        if (showCheckmark && highlighted) {
            AppleMusicViews.GlyphView check = new AppleMusicViews.GlyphView(
                context, AppleMusicViews.Glyph.CHECK, t.accentInk
            );
            int px = t.scaledIconDp(17f);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(px, px);
            cLp.leftMargin = t.dp(8);
            row.addView(check, cLp);
        }

        return row;
    }
}
