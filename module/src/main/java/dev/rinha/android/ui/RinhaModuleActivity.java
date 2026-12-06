package dev.rinha.android.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.NativeRinha;
import dev.rinha.android.i18n.AndroidLocaleBridge;
import dev.rinha.android.i18n.AppLanguage;
import dev.rinha.android.i18n.RinhaI18n;
import dev.rinha.android.i18n.RinhaStrings;
import java.util.Arrays;
import java.util.List;

/**
 * Standalone Rinha companion Activity opened from the launcher or LSPosed / Vector manager.
 *
 * <p>Implements an inset-grouped acoustic-studio layout with WCAG AA contrast, adaptive
 * regular-width centering (>= 600 dp), Dynamic Type stacking, shape-coded status badges,
 * restrained monochrome utility iconography, scroll-edge separation, and equal-width
 * action controls.
 */
public final class RinhaModuleActivity extends Activity {
    private static final String APPLE_MUSIC_PKG = "com.apple.android.music";
    private static final String PREFS_NAME = "rinha_companion_prefs";
    private static final String KEY_UI_LANGUAGE = "ui_language";

    private int cachedTopInset;
    private int cachedBottomInset;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AndroidLocaleBridge.bindContext(this);
        RinhaI18n.setConfiguredLanguage(loadSavedLanguage());
        renderContent(0);
    }

    private void renderContent(int restoreScrollY) {
        AppleMusicTheme t = AppleMusicTheme.of(this, true);

        HostProbe host = probeAppleMusic();
        String nativeVer = NativeRinha.probeInOwnProcess();
        boolean nativeReady = nativeVer != null && !nativeVer.isEmpty() && !nativeVer.startsWith("unavailable");

        // Root shell: scrollable body with scroll-edge fade + sticky bottom action dock
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.canvasBg);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);

        // Adaptive horizontal centering wrapper for tablets / foldables / landscape
        LinearLayout scrollCenterHost = new LinearLayout(this);
        scrollCenterHost.setOrientation(LinearLayout.VERTICAL);
        scrollCenterHost.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final int baseTopPad = t.dp(20);
        final int baseDockBottomPad = t.dp(16);
        final int sidePad = t.dp(16);
        content.setPadding(sidePad, cachedTopInset + baseTopPad, sidePad, t.dp(24));

        // ---------------------------------------------------------------------
        // Hero Header (Mirrored Emblem + Identity + Accessible Shape+Text Badge)
        // ---------------------------------------------------------------------
        LinearLayout heroWrap = new LinearLayout(this);
        heroWrap.setOrientation(t.isAccessibilityFontScale ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        heroWrap.setGravity(t.isAccessibilityFontScale ? Gravity.START : Gravity.CENTER_VERTICAL);
        heroWrap.setPadding(t.dp(4), t.dp(6), t.dp(4), t.dp(20));

        LinearLayout heroIdentity = new LinearLayout(this);
        heroIdentity.setOrientation(LinearLayout.HORIZONTAL);
        heroIdentity.setGravity(Gravity.CENTER_VERTICAL);

        View emblem = AppleMusicViews.makeRinhaEmblem(this, 60, t);
        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(t.dp(60), t.dp(60));
        emblemLp.rightMargin = t.dp(14);
        heroIdentity.addView(emblem, emblemLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView brandTitle = AppleMusicViews.makeText(this, "Rinha", AppleMusicTheme.TYPE_DISPLAY, t.labelPrimary, true);
        brandTitle.setLetterSpacing(-0.02f);
        titleCol.addView(brandTitle);
        TextView subTitle = AppleMusicViews.makeText(
            this,
            "for Android · v" + ModuleBuildInfo.VERSION_NAME,
            AppleMusicTheme.TYPE_SUBHEAD,
            t.labelSecondary,
            false
        );
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = t.dp(1);
        titleCol.addView(subTitle, subLp);
        heroIdentity.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        boolean envHealthy = host.installed && nativeReady;
        int pillBg = envHealthy ? t.greenSoftBg : t.destructiveSoftBg;
        int pillFg = envHealthy ? t.greenFg : t.destructiveInk;
        AppleMusicViews.Glyph pillGlyph = envHealthy ? AppleMusicViews.Glyph.CHECK : AppleMusicViews.Glyph.WARNING;
        String pillLabel = envHealthy
            ? RinhaStrings.statusReady()
            : (host.installed ? RinhaStrings.statusCoreError() : RinhaStrings.statusNoHost());
        View statusBadge = AppleMusicViews.makeStatusBadge(this, pillGlyph, pillLabel, pillBg, pillFg, t);

        if (t.isAccessibilityFontScale) {
            heroWrap.addView(heroIdentity, AppleMusicViews.matchWrap(t.dp(10)));
            heroWrap.addView(statusBadge);
        } else {
            LinearLayout.LayoutParams idLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            idLp.rightMargin = t.dp(10);
            heroWrap.addView(heroIdentity, idLp);
            heroWrap.addView(statusBadge);
        }
        content.addView(heroWrap);

        // ---------------------------------------------------------------------
        // Section 1: Unified Hardware & Runtime Spec Card
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionEnvironment(), t));
        LinearLayout envCard = AppleMusicViews.makeGroupCard(this, t, 20);

        boolean stackDiag = t.isAccessibilityFontScale || t.screenWidthDp < 340;
        LinearLayout diagStrip = new LinearLayout(this);
        diagStrip.setOrientation(stackDiag ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);

        LinearLayout hostCell = makeDiagnosticCell(
            RinhaStrings.tileAppleMusic(),
            host.primaryLabel,
            host.secondaryLabel,
            host.installed,
            true,
            RinhaStrings.a11yHostTileHint(),
            t,
            v -> openAppleMusicAppInfo()
        );
        LinearLayout coreCell = makeDiagnosticCell(
            RinhaStrings.tileNativeCore(),
            nativeReady ? nativeVer : RinhaStrings.nativeCoreUnavailable(),
            "arm64-v8a",
            nativeReady,
            false,
            null,
            t,
            null
        );

        if (stackDiag) {
            diagStrip.addView(hostCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            AppleMusicViews.addHairlineDivider(this, diagStrip, t, 16);
            diagStrip.addView(coreCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        } else {
            diagStrip.addView(hostCell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            View vDiv = new View(this);
            vDiv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            vDiv.setBackgroundColor(t.separator);
            LinearLayout.LayoutParams vdLp = new LinearLayout.LayoutParams(t.hairlinePx(), ViewGroup.LayoutParams.MATCH_PARENT);
            vdLp.topMargin = t.dp(14);
            vdLp.bottomMargin = t.dp(14);
            diagStrip.addView(vDiv, vdLp);
            diagStrip.addView(coreCell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        envCard.addView(diagStrip, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        AppleMusicViews.addHairlineDivider(this, envCard, t, 16);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            RinhaStrings.labelXposedApi(),
            RinhaStrings.valueXposedDualMode(),
            null,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 16);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            RinhaStrings.labelModuleScope(),
            APPLE_MUSIC_PKG,
            null,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 16);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            RinhaStrings.labelCompatibility(),
            RinhaStrings.valueAmppSafe(),
            t.greenFg,
            t
        ));
        content.addView(envCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Section 2: Native Apple Music Entry Points (Calm Monochrome Platters)
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionBuiltInEntries(), t));
        LinearLayout entryCard = AppleMusicViews.makeGroupCard(this, t, 20);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.SLIDERS,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.entrySettingsTitle(),
            RinhaStrings.entrySettingsSub(),
            null,
            true,
            t,
            v -> launchAppleMusic()
        ));
        AppleMusicViews.addHairlineDivider(this, entryCard, t, 61);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.ATMOS,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.entryDownloadTitle(),
            RinhaStrings.entryDownloadSub(),
            null,
            true,
            t,
            v -> launchAppleMusic()
        ));
        AppleMusicViews.addHairlineDivider(this, entryCard, t, 61);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.EXPORT,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.entryDownloadedTitle(),
            RinhaStrings.entryDownloadedSub(),
            null,
            true,
            t,
            v -> launchAppleMusic()
        ));
        content.addView(entryCard);
        content.addView(
            AppleMusicViews.makeSectionFooter(this, RinhaStrings.builtInEntriesFooter(), t),
            AppleMusicViews.matchWrap(t.dp(18))
        );

        // ---------------------------------------------------------------------
        // Section 3: Setup Guide (Restrained Neutral Step Indicators)
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionActivation(), t));
        LinearLayout guideCard = AppleMusicViews.makeGroupCard(this, t, 20);
        guideCard.addView(makeStepRow("1", RinhaStrings.activationStep1(), t));
        AppleMusicViews.addHairlineDivider(this, guideCard, t, 54);
        guideCard.addView(makeStepRow("2", RinhaStrings.activationStep2(), t));
        AppleMusicViews.addHairlineDivider(this, guideCard, t, 54);
        guideCard.addView(makeStepRow("3", RinhaStrings.activationStep3(), t));
        content.addView(guideCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Section 4: Display Language Switcher
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionLanguage(), t));
        LinearLayout langCard = AppleMusicViews.makeGroupCard(this, t, 20);
        LinearLayout langBlock = new LinearLayout(this);
        langBlock.setOrientation(LinearLayout.VERTICAL);
        langBlock.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));

        LinearLayout langTitleRow = new LinearLayout(this);
        langTitleRow.setOrientation(LinearLayout.HORIZONTAL);
        langTitleRow.setGravity(Gravity.CENTER_VERTICAL);
        View globePlatter = AppleMusicViews.makeIconPlatter(
            this, AppleMusicViews.Glyph.GLOBE, t.fillTertiary, t.labelPrimary, 28, 15, 8, t
        );
        LinearLayout.LayoutParams gLp = (LinearLayout.LayoutParams) globePlatter.getLayoutParams();
        gLp.rightMargin = t.dp(10);
        langTitleRow.addView(globePlatter, gLp);
        langTitleRow.addView(AppleMusicViews.makeMediumText(
            this, RinhaStrings.labelDisplayLanguage(), AppleMusicTheme.TYPE_CALLOUT, t.labelPrimary
        ));
        langBlock.addView(langTitleRow, AppleMusicViews.matchWrap(t.dp(12)));

        List<AppLanguage> langOptions = AppLanguage.allOptions();
        AppleMusicViews.AppleSegmentedControl langSeg = new AppleMusicViews.AppleSegmentedControl(
            this,
            t,
            Arrays.asList(
                langOptions.get(0).segmentLabel(),
                langOptions.get(1).segmentLabel(),
                langOptions.get(2).segmentLabel()
            )
        );
        int initLangIdx = Math.max(0, langOptions.indexOf(RinhaI18n.getConfiguredLanguage()));
        langSeg.setSelectedIndex(initLangIdx, false);
        langSeg.setOnSelectListener(idx -> {
            AppLanguage chosen = langOptions.get(idx);
            int curScroll = scroll.getScrollY();
            saveLanguage(chosen);
            RinhaI18n.setConfiguredLanguage(chosen);
            renderContent(curScroll);
        });
        langBlock.addView(langSeg);
        langCard.addView(langBlock);
        content.addView(langCard);
        content.addView(
            AppleMusicViews.makeSectionFooter(this, RinhaStrings.companionLanguageFooter(), t),
            AppleMusicViews.matchWrap(t.dp(18))
        );

        // ---------------------------------------------------------------------
        // Section 5: About Rinha (Source Code, Telegram Community, MIT License)
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.aboutTitle(), t));
        LinearLayout aboutCard = AppleMusicViews.makeGroupCard(this, t, 20);
        aboutCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.INFO,
            t.fillTertiary,
            t.labelPrimary,
            RinhaStrings.aboutEntryTitle(),
            RinhaStrings.aboutEntrySub(),
            "v" + ModuleBuildInfo.VERSION_NAME,
            true,
            t,
            v -> AboutSheet.show(this, null, null, true)
        ));
        content.addView(aboutCard, AppleMusicViews.matchWrap(t.dp(12)));

        int colWidth = t.isRegularWidth
            ? t.dp(AppleMusicTheme.MAX_CONTENT_WIDTH_DP)
            : ViewGroup.LayoutParams.MATCH_PARENT;
        scrollCenterHost.addView(content, new LinearLayout.LayoutParams(colWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(
            scrollCenterHost,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        // Scroll-edge fade smoothly separates scrolling content from the sticky bottom dock
        FrameLayout scrollStage = new FrameLayout(this);
        scrollStage.addView(scroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        View bottomFade = AppleMusicViews.makeScrollEdgeFade(this, t.canvasBg, false, t);
        FrameLayout.LayoutParams bfLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, bottomFade.getLayoutParams().height
        );
        bfLp.gravity = Gravity.BOTTOM;
        scrollStage.addView(bottomFade, bfLp);

        shell.addView(scrollStage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------------------------------------------------------------
        // Sticky Equal-Width Bottom Action Dock (Centered on Regular Widths)
        // ---------------------------------------------------------------------
        LinearLayout dockHost = new LinearLayout(this);
        dockHost.setOrientation(LinearLayout.VERTICAL);
        dockHost.setGravity(Gravity.CENTER_HORIZONTAL);
        dockHost.setBackgroundColor(t.canvasBg);
        dockHost.setPadding(0, t.dp(8), 0, cachedBottomInset + baseDockBottomPad);

        LinearLayout bottomDock = new LinearLayout(this);
        boolean stackDock = t.isAccessibilityFontScale;
        bottomDock.setOrientation(stackDock ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        bottomDock.setGravity(Gravity.CENTER_VERTICAL);
        bottomDock.setPadding(sidePad, 0, sidePad, 0);

        TextView appInfoBtn = AppleMusicViews.makeSecondaryButton(this, RinhaStrings.buttonAppInfo(), t);
        appInfoBtn.setOnClickListener(v -> openAppleMusicAppInfo());

        TextView launchBtn = AppleMusicViews.makeBrandCapsuleButton(this, RinhaStrings.buttonOpenAppleMusic(), t);
        launchBtn.setOnClickListener(v -> launchAppleMusic());

        if (stackDock) {
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            pLp.bottomMargin = t.dp(8);
            bottomDock.addView(launchBtn, pLp);
            bottomDock.addView(appInfoBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        } else {
            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            leftLp.rightMargin = t.dp(10);
            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            bottomDock.addView(appInfoBtn, leftLp);
            bottomDock.addView(launchBtn, rightLp);
        }
        dockHost.addView(bottomDock, new LinearLayout.LayoutParams(colWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
        shell.addView(dockHost);

        // Apply real system bar insets cleanly (Android 15+ edge-to-edge safe)
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset;
            int bottomInset;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                topInset = sys.top;
                bottomInset = sys.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            cachedTopInset = topInset;
            cachedBottomInset = bottomInset;
            content.setPadding(sidePad, topInset + baseTopPad, sidePad, t.dp(24));
            dockHost.setPadding(0, t.dp(8), 0, bottomInset + baseDockBottomPad);
            return insets;
        });

        setContentView(shell);
        configureEdgeToEdge(t);
        if (restoreScrollY > 0) {
            scroll.post(() -> scroll.scrollTo(0, restoreScrollY));
        }
    }

    private LinearLayout makeDiagnosticCell(
        String label,
        String primaryValue,
        String secondaryCaption,
        boolean healthy,
        boolean showChevron,
        String accessibilityHint,
        AppleMusicTheme t,
        View.OnClickListener onClick
    ) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));
        if (onClick != null) {
            cell.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(onClick);
            if (accessibilityHint != null) {
                cell.setContentDescription(label + ", " + primaryValue + ", " + accessibilityHint);
            }
            AppleMusicViews.attachRoleDelegate(cell, Button.class.getName(), null);
        }

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        AppleMusicViews.Glyph statusGlyph = healthy ? AppleMusicViews.Glyph.CHECK : AppleMusicViews.Glyph.WARNING;
        int statusBg = healthy ? t.greenSoftBg : t.destructiveSoftBg;
        int statusFg = healthy ? t.greenFg : t.destructiveInk;
        View icon = AppleMusicViews.makeIconPlatter(this, statusGlyph, statusBg, statusFg, 22, 12, 11, t);
        LinearLayout.LayoutParams iLp = (LinearLayout.LayoutParams) icon.getLayoutParams();
        iLp.rightMargin = t.dp(7);
        topRow.addView(icon, iLp);

        TextView titleTv = AppleMusicViews.makeSemiboldText(this, label, AppleMusicTheme.TYPE_CAPTION, t.labelSecondary);
        titleTv.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (showChevron) {
            int chevPx = t.scaledIconDp(12f);
            topRow.addView(
                new AppleMusicViews.GlyphView(this, AppleMusicViews.Glyph.CHEVRON_RIGHT, t.labelTertiary),
                new LinearLayout.LayoutParams(chevPx, chevPx)
            );
        }
        cell.addView(topRow, AppleMusicViews.matchWrap(t.dp(8)));

        TextView valTv = AppleMusicViews.makeTabularMetric(this, primaryValue, 17f, t.labelPrimary);
        valTv.setMaxLines(2);
        valTv.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(valTv);

        if (secondaryCaption != null && !secondaryCaption.isEmpty()) {
            TextView capTv = AppleMusicViews.makeText(
                this, secondaryCaption, AppleMusicTheme.TYPE_CAPTION, t.labelSecondary, false
            );
            capTv.setFontFeatureSettings("tnum");
            capTv.setMaxLines(2);
            capTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            cLp.topMargin = t.dp(2);
            cell.addView(capTv, cLp);
        }
        return cell;
    }

    private void configureEdgeToEdge(AppleMusicTheme t) {
        Window window = getWindow();
        if (window == null) {
            return;
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(t.dark ? 0 : mask, mask);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (!t.dark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    private LinearLayout makeStepRow(String stepNum, String text, AppleMusicTheme t) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(t.dp(50));
        row.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));

        int badgePx = t.scaledIconDp(24f);
        TextView numBadge = AppleMusicViews.makeSemiboldText(this, stepNum, AppleMusicTheme.TYPE_CAPTION, t.labelPrimary);
        numBadge.setFontFeatureSettings("tnum");
        numBadge.setGravity(Gravity.CENTER);
        numBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        numBadge.setBackground(AppleMusicViews.roundedRect(t.fillTertiary, badgePx / 2f));
        LinearLayout.LayoutParams numLp = new LinearLayout.LayoutParams(badgePx, badgePx);
        numLp.rightMargin = t.dp(14);
        row.addView(numBadge, numLp);

        TextView body = AppleMusicViews.makeText(this, text, AppleMusicTheme.TYPE_CALLOUT, t.labelPrimary, false);
        body.setLineSpacing(t.dpf(2f), 1.0f);
        row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private AppLanguage loadSavedLanguage() {
        try {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            return AppLanguage.fromId(prefs.getString(KEY_UI_LANGUAGE, AppLanguage.SYSTEM.id), AppLanguage.SYSTEM);
        } catch (Throwable ignored) {
            return AppLanguage.SYSTEM;
        }
    }

    private void saveLanguage(AppLanguage language) {
        try {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_UI_LANGUAGE, language.id)
                .apply();
        } catch (Throwable ignored) {
        }
    }

    private void launchAppleMusic() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(APPLE_MUSIC_PKG);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } else {
                Toast.makeText(this, RinhaStrings.toastAppleMusicNotFound(), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable error) {
            Toast.makeText(this, RinhaStrings.toastLaunchFailed(error.getMessage()), Toast.LENGTH_SHORT).show();
        }
    }

    private void openAppleMusicAppInfo() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + APPLE_MUSIC_PKG));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable error) {
            Toast.makeText(this, RinhaStrings.toastAppInfoFailed(error.getMessage()), Toast.LENGTH_SHORT).show();
        }
    }

    private HostProbe probeAppleMusic() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(APPLE_MUSIC_PKG, 0);
            if (info != null) {
                long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                String ver = info.versionName != null ? ("v" + info.versionName) : RinhaStrings.hostUnknown();
                return new HostProbe(true, ver, "Build " + code);
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            return new HostProbe(false, RinhaStrings.hostNotInstalled(), APPLE_MUSIC_PKG);
        } catch (Throwable error) {
            return new HostProbe(false, RinhaStrings.hostProbeFailed(), APPLE_MUSIC_PKG);
        }
        return new HostProbe(false, RinhaStrings.hostUnknown(), APPLE_MUSIC_PKG);
    }

    private static final class HostProbe {
        final boolean installed;
        final String primaryLabel;
        final String secondaryLabel;

        HostProbe(boolean installed, String primaryLabel, String secondaryLabel) {
            this.installed = installed;
            this.primaryLabel = primaryLabel;
            this.secondaryLabel = secondaryLabel;
        }
    }
}
