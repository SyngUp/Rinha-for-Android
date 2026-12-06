package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.NativeRinha;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.runtime.ModuleContext;

/**
 * About sheet & in-sheet MIT License viewer for Rinha for Android.
 *
 * <p>Can be presented either as a standalone adaptive modal sheet (from the companion
 * Activity) or pushed directly onto an existing {@link BottomSheetHost.SheetNavigationHost}
 * (from {@link ModuleHubSheet} inside Apple Music) without ever stacking modal dialogs.
 */
final class AboutSheet {
    static final String URL_SOURCE_CODE = "https://github.com/SyngUp/Rinha-for-Android";
    static final String URL_TELEGRAM_GROUP = "https://t.me/apple_music_alac";
    static final String URL_UPSTREAM_CORE = "https://github.com/SyngUp/Rinha";

    static final String MIT_LICENSE_TEXT =
        "MIT License\n\n"
            + "Copyright (c) 2026 WorldObservationLog\n"
            + "Copyright (c) 2026 itouakirai & SyngUp Contributors\n\n"
            + "Permission is hereby granted, free of charge, to any person obtaining a copy "
            + "of this software and associated documentation files (the \"Software\"), to deal "
            + "in the Software without restriction, including without limitation the rights "
            + "to use, copy, modify, merge, publish, distribute, sublicense, and/or sell "
            + "copies of the Software, and to permit persons to whom the Software is "
            + "furnished to do so, subject to the following conditions:\n\n"
            + "The above copyright notice and this permission notice shall be included in all "
            + "copies or substantial portions of the Software.\n\n"
            + "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR "
            + "IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, "
            + "FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE "
            + "AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER "
            + "LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, "
            + "OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE "
            + "SOFTWARE.";

    private AboutSheet() {}

    static void show(
        Activity activity,
        ModuleContext runtime,
        ExportCoordinator coordinator,
        boolean preferBrandAccent
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, preferBrandAccent);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);
        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);

        final BottomSheetHost.SheetNavigationHost[] navHolder = new BottomSheetHost.SheetNavigationHost[1];
        View[] insetOut = new View[1];
        View aboutPage = buildAboutPage(
            activity,
            sheet,
            dialog,
            runtime,
            coordinator,
            t,
            null,
            dismissSheet,
            () -> {
                if (navHolder[0] != null) {
                    View[] licInset = new View[1];
                    View licensePage = buildLicensePage(
                        activity, sheet, dialog, coordinator, t, () -> navHolder[0].pop(), dismissSheet, licInset
                    );
                    navHolder[0].push(licensePage, licInset[0]);
                }
            },
            insetOut
        );

        BottomSheetHost.SheetNavigationHost navHost = new BottomSheetHost.SheetNavigationHost(activity, t, aboutPage);
        navHolder[0] = navHost;
        navHost.bindBackKey(dialog);
        sheet.addView(navHost, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, insetOut[0], true);
    }

    /**
     * Builds the reusable About page view, supporting both standalone sheet root
     * ({@code onBack == null}) and in-sheet drill-down ({@code onBack != null}).
     */
    static View buildAboutPage(
        Activity activity,
        View sheetRoot,
        Dialog dialog,
        ModuleContext runtime,
        ExportCoordinator coordinator,
        AppleMusicTheme t,
        Runnable onBack,
        Runnable onClose,
        Runnable onOpenLicense,
        View[] bottomInsetTargetOut
    ) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.sheetBg);

        View grabber = AppleMusicViews.addDragGrabber(activity, page, t, onClose);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheetRoot, dialog, t);

        // Header: Optional Back Button + Title + 44dp Accessible Close Button
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(onBack != null ? t.dp(12) : t.dp(20), t.dp(0), t.dp(12), t.dp(8));

        if (onBack != null) {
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
        }

        TextView headerTitle = AppleMusicViews.makeText(
            activity, RinhaStrings.aboutTitle(), AppleMusicTheme.TYPE_TITLE, t.labelPrimary, true
        );
        header.addView(headerTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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

        // ---------------------------------------------------------------------
        // Centered Studio Colophon (Emblem + Identity + Tappable Build Spec Pill)
        // ---------------------------------------------------------------------
        LinearLayout colophon = new LinearLayout(activity);
        colophon.setOrientation(LinearLayout.VERTICAL);
        colophon.setGravity(Gravity.CENTER_HORIZONTAL);
        colophon.setPadding(t.dp(16), t.dp(10), t.dp(16), t.dp(20));

        View emblem = AppleMusicViews.makeRinhaEmblem(activity, 64, t);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(t.dp(64), t.dp(64));
        emLp.bottomMargin = t.dp(12);
        colophon.addView(emblem, emLp);

        TextView appName = AppleMusicViews.makeText(activity, "Rinha", 24f, t.labelPrimary, true);
        appName.setLetterSpacing(-0.02f);
        appName.setGravity(Gravity.CENTER);
        colophon.addView(appName);

        String buildLabel = RinhaStrings.aboutBuildBadge(ModuleBuildInfo.VERSION_NAME, ModuleBuildInfo.VERSION_CODE);
        TextView buildPill = AppleMusicViews.makeSpecTag(activity, buildLabel, t.fillTertiary, t.labelSecondary, t);
        buildPill.setMinHeight(t.dp(36));
        buildPill.setGravity(Gravity.CENTER);
        buildPill.setPadding(t.dp(14), t.dp(8), t.dp(14), t.dp(8));
        buildPill.setBackground(AppleMusicViews.clickableRounded(t.fillTertiary, t.rippleColor, t.dpf(99)));
        buildPill.setClickable(true);
        buildPill.setFocusable(true);
        buildPill.setContentDescription(buildLabel + ". " + RinhaStrings.a11yCopyBuildInfo());
        AppleMusicViews.attachRoleDelegate(buildPill, Button.class.getName(), null);
        buildPill.setOnClickListener(v -> {
            copyText(activity, buildDiagnosticSummary(runtime), RinhaStrings.aboutBuildInfoCopied(), coordinator);
            buildPill.setText(RinhaStrings.copiedInline());
            buildPill.setTextColor(t.greenFg);
            buildPill.setBackground(AppleMusicViews.clickableRounded(t.greenSoftBg, t.rippleColor, t.dpf(99)));
            buildPill.postDelayed(() -> {
                if (dialog.isShowing()) {
                    buildPill.setText(buildLabel);
                    buildPill.setTextColor(t.labelSecondary);
                    buildPill.setBackground(AppleMusicViews.clickableRounded(t.fillTertiary, t.rippleColor, t.dpf(99)));
                }
            }, 1800L);
        });
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bpLp.topMargin = t.dp(6);
        bpLp.bottomMargin = t.dp(10);
        colophon.addView(buildPill, bpLp);

        TextView tagline = AppleMusicViews.makeText(
            activity, RinhaStrings.aboutTagline(), AppleMusicTheme.TYPE_SUBHEAD, t.labelSecondary, false
        );
        tagline.setGravity(Gravity.CENTER);
        tagline.setLineSpacing(t.dpf(2.5f), 1.0f);
        colophon.addView(tagline, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        body.addView(colophon);

        // ---------------------------------------------------------------------
        // Section 1: Links & Community (Source Code, Telegram Group, Upstream)
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionCommunityAndCode(), t));
        LinearLayout linksCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        linksCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.CODE,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.aboutSourceCodeTitle(),
            "github.com/SyngUp/Rinha-for-Android",
            null,
            true,
            t,
            v -> openExternalUrl(activity, URL_SOURCE_CODE, coordinator)
        ));
        AppleMusicViews.addHairlineDivider(activity, linksCard, t, 61);

        linksCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.SEND,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.aboutTelegramTitle(),
            "t.me/apple_music_alac",
            null,
            true,
            t,
            v -> openExternalUrl(activity, URL_TELEGRAM_GROUP, coordinator)
        ));
        AppleMusicViews.addHairlineDivider(activity, linksCard, t, 61);

        linksCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.SHIELD,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.aboutUpstreamTitle(),
            RinhaStrings.aboutUpstreamSub(),
            null,
            true,
            t,
            v -> openExternalUrl(activity, URL_UPSTREAM_CORE, coordinator)
        ));
        body.addView(linksCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Section 2: Open Source License, Offline Privacy & Credits
        // ---------------------------------------------------------------------
        body.addView(AppleMusicViews.makeSectionHeader(activity, RinhaStrings.sectionLegalAndCredits(), t));
        LinearLayout legalCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        legalCard.addView(AppleMusicViews.makeActionRow(
            activity,
            AppleMusicViews.Glyph.DOCUMENT,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.aboutLicenseTitle(),
            RinhaStrings.aboutLicenseSub(),
            "MIT",
            true,
            t,
            v -> {
                if (onOpenLicense != null) {
                    onOpenLicense.run();
                }
            }
        ));
        AppleMusicViews.addHairlineDivider(activity, legalCard, t, 61);

        // Local & Offline Privacy Row with Shape-Coded Emerald Badge
        LinearLayout privacyRow = new LinearLayout(activity);
        privacyRow.setOrientation(t.isAccessibilityFontScale ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        privacyRow.setGravity(t.isAccessibilityFontScale ? Gravity.START : Gravity.CENTER_VERTICAL);
        privacyRow.setMinimumHeight(t.dp(58));
        privacyRow.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));

        LinearLayout privLeft = new LinearLayout(activity);
        privLeft.setOrientation(LinearLayout.HORIZONTAL);
        privLeft.setGravity(Gravity.CENTER_VERTICAL);
        View shieldPlatter = AppleMusicViews.makeIconPlatter(
            activity, AppleMusicViews.Glyph.SHIELD, t.greenSoftBg, t.greenFg, 32, 16, 9, t
        );
        LinearLayout.LayoutParams spLp = (LinearLayout.LayoutParams) shieldPlatter.getLayoutParams();
        spLp.rightMargin = t.dp(13);
        privLeft.addView(shieldPlatter, spLp);

        LinearLayout privTextCol = new LinearLayout(activity);
        privTextCol.setOrientation(LinearLayout.VERTICAL);
        privTextCol.addView(AppleMusicViews.makeMediumText(
            activity, RinhaStrings.aboutPrivacyTitle(), AppleMusicTheme.TYPE_BODY, t.labelPrimary
        ));
        TextView privSub = AppleMusicViews.makeText(
            activity, RinhaStrings.aboutPrivacySub(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false
        );
        privSub.setLineSpacing(t.dpf(1.5f), 1.0f);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        psLp.topMargin = t.dp(2);
        privTextCol.addView(privSub, psLp);
        privLeft.addView(privTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (t.isAccessibilityFontScale) {
            privacyRow.addView(privLeft, AppleMusicViews.matchWrap(t.dp(8)));
        } else {
            LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            plLp.rightMargin = t.dp(10);
            privacyRow.addView(privLeft, plLp);
        }
        privacyRow.addView(AppleMusicViews.makeStatusBadge(
            activity, AppleMusicViews.Glyph.CHECK, RinhaStrings.aboutOfflineBadge(), t.greenSoftBg, t.greenFg, t
        ));
        legalCard.addView(privacyRow);

        AppleMusicViews.addHairlineDivider(activity, legalCard, t, 16);

        // Credits Row
        LinearLayout creditsRow = new LinearLayout(activity);
        creditsRow.setOrientation(LinearLayout.VERTICAL);
        creditsRow.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        creditsRow.addView(AppleMusicViews.makeMediumText(
            activity, RinhaStrings.aboutCreditsTitle(), AppleMusicTheme.TYPE_BODY, t.labelPrimary
        ));
        TextView creditsSub = AppleMusicViews.makeText(
            activity, RinhaStrings.aboutCreditsSub(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false
        );
        creditsSub.setLineSpacing(t.dpf(2f), 1.0f);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        crLp.topMargin = t.dp(2);
        creditsRow.addView(creditsSub, crLp);
        legalCard.addView(creditsRow);

        body.addView(legalCard);
        body.addView(AppleMusicViews.makeSectionFooter(activity, RinhaStrings.aboutFooterNote(), t));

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

    /**
     * In-sheet readable MIT License viewer with selectable text, leading Back button,
     * and equal-width Back / Copy License action footer.
     */
    static View buildLicensePage(
        Activity activity,
        View sheetRoot,
        Dialog dialog,
        ExportCoordinator coordinator,
        AppleMusicTheme t,
        Runnable onBack,
        Runnable onClose,
        View[] bottomInsetTargetOut
    ) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.sheetBg);

        View grabber = AppleMusicViews.addDragGrabber(activity, page, t, onClose);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheetRoot, dialog, t);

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
            activity, RinhaStrings.licensePageTitle(), AppleMusicTheme.TYPE_SUBTITLE, t.labelPrimary, true
        ));
        TextView subTv = AppleMusicViews.makeText(
            activity, RinhaStrings.licensePageSub(), AppleMusicTheme.TYPE_CAPTION, t.labelSecondary, false
        );
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sLp.topMargin = t.dp(1.5f);
        titleCol.addView(subTv, sLp);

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

        LinearLayout bodyWrap = new LinearLayout(activity);
        bodyWrap.setOrientation(LinearLayout.VERTICAL);
        bodyWrap.setPadding(t.dp(16), t.dp(4), t.dp(16), t.dp(12));

        ScrollView licScroll = BottomSheetHost.makeSheetScrollView(activity);
        licScroll.setBackground((t.dark || t.highContrast)
            ? AppleMusicViews.strokedRoundedRect(t.sheetCardBg, t.cardStroke, t.hairlinePx(), t.dpf(20))
            : AppleMusicViews.roundedRect(t.sheetCardBg, t.dpf(20)));
        licScroll.setPadding(t.dp(18), t.dp(16), t.dp(18), t.dp(16));

        TextView licText = AppleMusicViews.makeText(
            activity, MIT_LICENSE_TEXT, AppleMusicTheme.TYPE_FOOTNOTE, t.labelPrimary, false
        );
        licText.setTypeface(Typeface.MONOSPACE);
        licText.setTextIsSelectable(true);
        licText.setLineSpacing(t.dpf(4.5f), 1.0f);
        licScroll.addView(licText, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        int maxHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.54f);
        bodyWrap.addView(licScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.max(t.dp(240), maxHeight)
        ));
        page.addView(bodyWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView backFooterBtn = AppleMusicViews.makeSecondaryButton(activity, RinhaStrings.back(), t);
        backFooterBtn.setOnClickListener(v -> onBack.run());

        TextView copyBtn = AppleMusicViews.makePrimaryButton(activity, RinhaStrings.buttonCopyLicense(), t);
        copyBtn.setOnClickListener(v -> {
            copyText(activity, MIT_LICENSE_TEXT, RinhaStrings.licenseCopied(), coordinator);
            copyBtn.setText(RinhaStrings.copiedInline());
            copyBtn.postDelayed(() -> {
                if (dialog.isShowing()) {
                    copyBtn.setText(RinhaStrings.buttonCopyLicense());
                }
            }, 1800L);
        });

        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, backFooterBtn, copyBtn, t);
        if (bottomInsetTargetOut != null && bottomInsetTargetOut.length > 0) {
            bottomInsetTargetOut[0] = footer;
        }
        page.addView(footer);
        return page;
    }

    private static String buildDiagnosticSummary(ModuleContext runtime) {
        StringBuilder sb = new StringBuilder();
        sb.append("Rinha for Android v").append(ModuleBuildInfo.VERSION_NAME)
            .append(" (Build ").append(ModuleBuildInfo.VERSION_CODE).append(")");
        if (runtime != null) {
            sb.append("\nHost: Apple Music ").append(runtime.getHostVersionName());
            sb.append("\nCore: ").append(NativeRinha.version(runtime));
            sb.append("\nFramework: ").append(runtime.getFrameworkInfo());
        } else {
            String core = NativeRinha.probeInOwnProcess();
            if (core != null && !core.isEmpty()) {
                sb.append("\nCore: ").append(core);
            }
        }
        sb.append("\nSource: ").append(URL_SOURCE_CODE);
        return sb.toString();
    }

    private static void openExternalUrl(Activity activity, String url, ExportCoordinator coordinator) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Throwable ignored) {
            copyText(activity, url, RinhaStrings.aboutLinkCopied(url), coordinator);
        }
    }

    private static void copyText(Activity activity, String text, String feedback, ExportCoordinator coordinator) {
        try {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("rinha_about", text));
            }
            if (coordinator != null) {
                coordinator.postUserFeedback(feedback);
            } else {
                Toast.makeText(activity, feedback, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {
        }
    }
}
