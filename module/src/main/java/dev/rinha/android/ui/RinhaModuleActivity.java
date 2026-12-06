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
 * Standalone module manager / companion Activity opened from the launcher or
 * LSPosed / Vector module manager.
 *
 * Crafted to match Apple Music 7.0.3's edge-to-edge OLED-black / pure-white canvas,
 * 2-column Bento health tiles, inset grouped cards with subtle depth rims, hairline
 * dividers, instant language switcher, and capsule controls.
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

        // Root shell: scrollable body + sticky bottom action dock
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.canvasBg);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final int baseTopPad = t.dp(20);
        final int baseDockBottomPad = t.dp(16);
        content.setPadding(t.dp(16), cachedTopInset + baseTopPad, t.dp(16), t.dp(24));

        // ---------------------------------------------------------------------
        // Hero Header (Mirrored Apple Music Identity Emblem + Live Status Pill)
        // ---------------------------------------------------------------------
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(t.dp(4), t.dp(6), t.dp(4), t.dp(18));

        View emblem = AppleMusicViews.makeRinhaEmblem(this, 58, t);
        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(t.dp(58), t.dp(58));
        emblemLp.rightMargin = t.dp(14);
        heroRow.addView(emblem, emblemLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView brandTitle = AppleMusicViews.makeText(this, "Rinha", 28, t.labelPrimary, true);
        brandTitle.setLetterSpacing(-0.02f);
        titleCol.addView(brandTitle);
        TextView subTitle = AppleMusicViews.makeText(
            this,
            "for Android · v" + ModuleBuildInfo.VERSION_NAME,
            13.5f,
            t.labelSecondary,
            false
        );
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = t.dp(1);
        titleCol.addView(subTitle, subLp);

        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleColLp.rightMargin = t.dp(10);
        heroRow.addView(titleCol, titleColLp);

        boolean envHealthy = host.installed && nativeReady;
        int pillBg = envHealthy ? t.greenSoftBg : t.brandRedSoftBg;
        int pillFg = envHealthy ? t.greenFg : AppleMusicTheme.BRAND_RED;
        String pillLabel = envHealthy
            ? RinhaStrings.statusReady()
            : (host.installed ? RinhaStrings.statusCoreError() : RinhaStrings.statusNoHost());
        heroRow.addView(AppleMusicViews.makeStatusPill(this, pillLabel, pillBg, pillFg, t));

        content.addView(heroRow);

        // ---------------------------------------------------------------------
        // Section 1: Bento Health Tiles + Runtime Specs
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionEnvironment(), t));

        LinearLayout bentoRow = new LinearLayout(this);
        bentoRow.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout hostTile = makeBentoTile(
            AppleMusicViews.Glyph.MUSIC_NOTE,
            t.brandRedSoftBg,
            AppleMusicTheme.BRAND_RED,
            host.installed ? AppleMusicTheme.SYSTEM_GREEN : AppleMusicTheme.SYSTEM_RED,
            RinhaStrings.tileAppleMusic(),
            host.primaryLabel,
            host.secondaryLabel,
            t,
            v -> openAppleMusicAppInfo()
        );
        LinearLayout coreTile = makeBentoTile(
            AppleMusicViews.Glyph.SHIELD,
            nativeReady ? t.greenSoftBg : t.brandRedSoftBg,
            nativeReady ? t.greenFg : AppleMusicTheme.BRAND_RED,
            nativeReady ? AppleMusicTheme.SYSTEM_GREEN : AppleMusicTheme.SYSTEM_RED,
            RinhaStrings.tileNativeCore(),
            nativeReady ? nativeVer : RinhaStrings.nativeCoreUnavailable(),
            "arm64-v8a",
            t,
            null
        );

        LinearLayout.LayoutParams tileLeftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tileLeftLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams tileRightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        bentoRow.addView(hostTile, tileLeftLp);
        bentoRow.addView(coreTile, tileRightLp);
        content.addView(bentoRow, AppleMusicViews.matchWrap(t.dp(10)));

        LinearLayout envCard = AppleMusicViews.makeGroupCard(this, t, 22);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            RinhaStrings.labelXposedApi(),
            RinhaStrings.valueXposedDualMode(),
            null,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 18);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            RinhaStrings.labelModuleScope(),
            APPLE_MUSIC_PKG,
            null,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 18);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            RinhaStrings.labelCompatibility(),
            RinhaStrings.valueAmppSafe(),
            AppleMusicTheme.SYSTEM_GREEN,
            t
        ));
        content.addView(envCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Section 2: Native Apple Music Entry Points
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionBuiltInEntries(), t));
        LinearLayout entryCard = AppleMusicViews.makeGroupCard(this, t, 22);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.SLIDERS,
            t.brandRedSoftBg,
            AppleMusicTheme.BRAND_RED,
            RinhaStrings.entrySettingsTitle(),
            RinhaStrings.entrySettingsSub(),
            null,
            true,
            t,
            v -> launchAppleMusic()
        ));
        AppleMusicViews.addHairlineDivider(this, entryCard, t, 63);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.ATMOS,
            t.blueSoftBg,
            t.blueAccent,
            RinhaStrings.entryDownloadTitle(),
            RinhaStrings.entryDownloadSub(),
            null,
            true,
            t,
            v -> launchAppleMusic()
        ));
        AppleMusicViews.addHairlineDivider(this, entryCard, t, 63);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.EXPORT,
            t.greenSoftBg,
            t.greenFg,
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
            AppleMusicViews.matchWrap(t.dp(16))
        );

        // ---------------------------------------------------------------------
        // Section 3: Quick Activation Steps
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionActivation(), t));
        LinearLayout guideCard = AppleMusicViews.makeGroupCard(this, t, 22);
        guideCard.addView(makeStepRow("1", RinhaStrings.activationStep1(), t));
        AppleMusicViews.addHairlineDivider(this, guideCard, t, 56);
        guideCard.addView(makeStepRow("2", RinhaStrings.activationStep2(), t));
        AppleMusicViews.addHairlineDivider(this, guideCard, t, 56);
        guideCard.addView(makeStepRow("3", RinhaStrings.activationStep3(), t));
        content.addView(guideCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Section 4: Display Language Switcher
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, RinhaStrings.sectionLanguage(), t));
        LinearLayout langCard = AppleMusicViews.makeGroupCard(this, t, 22);
        LinearLayout langBlock = new LinearLayout(this);
        langBlock.setOrientation(LinearLayout.VERTICAL);
        langBlock.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));

        LinearLayout langTitleRow = new LinearLayout(this);
        langTitleRow.setOrientation(LinearLayout.HORIZONTAL);
        langTitleRow.setGravity(Gravity.CENTER_VERTICAL);
        View globePlatter = AppleMusicViews.makeIconPlatter(
            this, AppleMusicViews.Glyph.GLOBE, t.indigoSoftBg, t.indigoAccent, 28, 15, 8, t
        );
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(t.dp(28), t.dp(28));
        gLp.rightMargin = t.dp(10);
        langTitleRow.addView(globePlatter, gLp);
        langTitleRow.addView(AppleMusicViews.makeText(this, RinhaStrings.labelDisplayLanguage(), 15, t.labelPrimary, false));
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
            AppleMusicViews.matchWrap(t.dp(8))
        );

        scroll.addView(
            content,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );
        shell.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------------------------------------------------------------
        // Sticky Bottom Action Dock
        // ---------------------------------------------------------------------
        View dockDivider = new View(this);
        dockDivider.setBackgroundColor(t.separator);
        shell.addView(dockDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.hairlinePx()));

        LinearLayout bottomDock = new LinearLayout(this);
        bottomDock.setOrientation(LinearLayout.HORIZONTAL);
        bottomDock.setGravity(Gravity.CENTER_VERTICAL);
        bottomDock.setBackgroundColor(t.canvasBg);
        bottomDock.setPadding(t.dp(16), t.dp(12), t.dp(16), cachedBottomInset + baseDockBottomPad);

        TextView appInfoBtn = AppleMusicViews.makeCapsuleButton(
            this,
            RinhaStrings.buttonAppInfo(),
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        appInfoBtn.setOnClickListener(v -> openAppleMusicAppInfo());

        TextView launchBtn = AppleMusicViews.makeBrandCapsuleButton(this, RinhaStrings.buttonOpenAppleMusic(), t);
        launchBtn.setOnClickListener(v -> launchAppleMusic());

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        bottomDock.addView(appInfoBtn, leftLp);
        bottomDock.addView(launchBtn, rightLp);
        shell.addView(bottomDock);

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
            content.setPadding(t.dp(16), topInset + baseTopPad, t.dp(16), t.dp(24));
            bottomDock.setPadding(t.dp(16), t.dp(12), t.dp(16), bottomInset + baseDockBottomPad);
            return insets;
        });

        setContentView(shell);
        configureEdgeToEdge(t);
        if (restoreScrollY > 0) {
            scroll.post(() -> scroll.scrollTo(0, restoreScrollY));
        }
    }

    private LinearLayout makeBentoTile(
        AppleMusicViews.Glyph glyph,
        int iconBg,
        int iconFg,
        int statusDotColor,
        String title,
        String primaryValue,
        String secondaryCaption,
        AppleMusicTheme t,
        View.OnClickListener onClick
    ) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(t.dp(15), t.dp(14), t.dp(15), t.dp(14));
        if (onClick != null) {
            tile.setBackground(AppleMusicViews.clickableStrokedRounded(
                t.cardBg, t.cardStroke, t.hairlinePx(), t.rippleColor, t.dpf(20)
            ));
            tile.setClickable(true);
            tile.setOnClickListener(onClick);
        } else {
            tile.setBackground(AppleMusicViews.strokedRoundedRect(
                t.cardBg, t.cardStroke, t.hairlinePx(), t.dpf(20)
            ));
        }
        tile.setClipToOutline(true);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        View icon = AppleMusicViews.makeIconPlatter(this, glyph, iconBg, iconFg, 30, 16, 9, t);
        topRow.addView(icon);
        View spacer = new View(this);
        topRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        View dot = new View(this);
        dot.setBackground(AppleMusicViews.roundedRect(statusDotColor, t.dpf(4)));
        topRow.addView(dot, new LinearLayout.LayoutParams(t.dp(8), t.dp(8)));
        tile.addView(topRow, AppleMusicViews.matchWrap(t.dp(12)));

        TextView titleTv = AppleMusicViews.makeMediumText(this, title, 12, t.labelSecondary);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(titleTv, AppleMusicViews.matchWrap(t.dp(2)));

        TextView valTv = AppleMusicViews.makeText(this, primaryValue, 16.5f, t.labelPrimary, true);
        valTv.setSingleLine(true);
        valTv.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(valTv);

        if (secondaryCaption != null && !secondaryCaption.isEmpty()) {
            TextView capTv = AppleMusicViews.makeText(this, secondaryCaption, 11.5f, t.labelSecondary, false);
            capTv.setSingleLine(true);
            capTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            cLp.topMargin = t.dp(2);
            tile.addView(capTv, cLp);
        }
        return tile;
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
        row.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(13));

        TextView numBadge = AppleMusicViews.makeText(this, stepNum, 12, AppleMusicTheme.BRAND_RED, true);
        numBadge.setGravity(Gravity.CENTER);
        numBadge.setBackground(AppleMusicViews.roundedRect(t.brandRedSoftBg, t.dpf(12)));
        LinearLayout.LayoutParams numLp = new LinearLayout.LayoutParams(t.dp(24), t.dp(24));
        numLp.rightMargin = t.dp(14);
        row.addView(numBadge, numLp);

        TextView body = AppleMusicViews.makeText(this, text, 14.5f, t.labelPrimary, false);
        body.setLineSpacing(t.dpf(1.5f), 1.0f);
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
