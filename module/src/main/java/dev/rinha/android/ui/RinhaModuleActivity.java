package dev.rinha.android.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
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

/**
 * Standalone module manager / companion Activity opened from the launcher or
 * LSPosed / Vector module manager.
 *
 * Crafted to match Apple Music 7.0.3's edge-to-edge OLED-black / pure-white canvas,
 * 24dp inset grouped cards, hairline dividers, and capsule controls.
 */
public final class RinhaModuleActivity extends Activity {
    private static final String APPLE_MUSIC_PKG = "com.apple.android.music";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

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
        content.setPadding(t.dp(16), t.dp(20), t.dp(16), t.dp(24));

        // ---------------------------------------------------------------------
        // Hero Header (Apple Music App Identity)
        // ---------------------------------------------------------------------
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(t.dp(4), t.dp(6), t.dp(4), t.dp(18));

        View emblem = AppleMusicViews.makeRinhaEmblem(this, 56, t);
        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(t.dp(56), t.dp(56));
        emblemLp.rightMargin = t.dp(14);
        heroRow.addView(emblem, emblemLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(AppleMusicViews.makeText(this, "Rinha", 27, t.labelPrimary, true));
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
        int pillFg = envHealthy ? (t.dark ? AppleMusicTheme.SYSTEM_GREEN : 0xFF0A8F42) : AppleMusicTheme.BRAND_RED;
        String pillLabel = envHealthy ? "● 就绪" : (host.installed ? "● 内核异常" : "● 未装宿主");
        heroRow.addView(AppleMusicViews.makeCapsuleBadge(this, pillLabel, pillBg, pillFg, t));

        content.addView(heroRow);

        // ---------------------------------------------------------------------
        // Section 1: Runtime Environment (Inset Grouped Card)
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, "运行环境", t));
        LinearLayout envCard = AppleMusicViews.makeGroupCard(this, t, 24);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            "目标宿主",
            host.label,
            host.installed ? AppleMusicTheme.SYSTEM_GREEN : AppleMusicTheme.SYSTEM_RED,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 18);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            "原生解密内核",
            nativeVer + " · arm64-v8a",
            nativeReady ? AppleMusicTheme.SYSTEM_GREEN : AppleMusicTheme.SYSTEM_RED,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 18);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            "Xposed 适配",
            "API 102 + API 82 双模式",
            null,
            t
        ));
        AppleMusicViews.addHairlineDivider(this, envCard, t, 18);
        envCard.addView(AppleMusicViews.makeInfoRow(
            this,
            "模块作用域",
            APPLE_MUSIC_PKG,
            null,
            t
        ));
        content.addView(envCard, AppleMusicViews.matchWrap(t.dp(18)));

        // ---------------------------------------------------------------------
        // Section 2: Native Apple Music Entry Points
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, "Apple Music 内置入口", t));
        LinearLayout entryCard = AppleMusicViews.makeGroupCard(this, t, 24);

        entryCard.addView(AppleMusicViews.makeActionRow(
            this,
            AppleMusicViews.Glyph.SLIDERS,
            t.brandRedSoftBg,
            AppleMusicTheme.BRAND_RED,
            "设置 → Rinha 增强",
            "总控面板、实时缓存统计、音质与歌词设置",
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
            "下载按钮 & 音频质量",
            "按次选音质，非全景声设备自动解锁杜比全景声下载",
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
            t.dark ? AppleMusicTheme.SYSTEM_GREEN : 0xFF0A8F42,
            "设置 → 已下载的音乐",
            "一键原样导出 M4A，自动内嵌封面、标签与离线歌词",
            null,
            true,
            t,
            v -> launchAppleMusic()
        ));
        content.addView(entryCard);
        content.addView(
            AppleMusicViews.makeSectionFooter(
                this,
                "所有增强控制均直接运行在 Apple Music 进程内，保持沙盒安全且与 AM++ 零冲突共存。",
                t
            ),
            AppleMusicViews.matchWrap(t.dp(16))
        );

        // ---------------------------------------------------------------------
        // Section 3: Quick Activation Steps
        // ---------------------------------------------------------------------
        content.addView(AppleMusicViews.makeSectionHeader(this, "启用步骤", t));
        LinearLayout guideCard = AppleMusicViews.makeGroupCard(this, t, 24);
        guideCard.addView(makeStepRow("1", "在 Vector 或 LSPosed 管理器中启用本模块", t));
        AppleMusicViews.addHairlineDivider(this, guideCard, t, 56);
        guideCard.addView(makeStepRow("2", "确认勾选作用域「Apple Music」", t));
        AppleMusicViews.addHairlineDivider(this, guideCard, t, 56);
        guideCard.addView(makeStepRow("3", "强行停止并重新启动 Apple Music 即刻生效", t));
        content.addView(guideCard, AppleMusicViews.matchWrap(t.dp(8)));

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
        bottomDock.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(16));

        TextView appInfoBtn = AppleMusicViews.makeCapsuleButton(
            this,
            "应用详情",
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        appInfoBtn.setOnClickListener(v -> openAppleMusicAppInfo());

        TextView launchBtn = AppleMusicViews.makeBrandCapsuleButton(this, "打开 Apple Music", t);
        launchBtn.setOnClickListener(v -> launchAppleMusic());

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        bottomDock.addView(appInfoBtn, leftLp);
        bottomDock.addView(launchBtn, rightLp);
        shell.addView(bottomDock);

        // Apply real system bar insets cleanly (Android 15+ edge-to-edge safe)
        final int baseTopPad = t.dp(20);
        final int baseDockBottomPad = t.dp(16);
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
            content.setPadding(t.dp(16), topInset + baseTopPad, t.dp(16), t.dp(24));
            bottomDock.setPadding(t.dp(16), t.dp(12), t.dp(16), bottomInset + baseDockBottomPad);
            return insets;
        });

        setContentView(shell);
        configureEdgeToEdge(t);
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

    private void launchAppleMusic() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(APPLE_MUSIC_PKG);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } else {
                Toast.makeText(this, "未找到 Apple Music 应用", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable error) {
            Toast.makeText(this, "启动失败: " + error.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openAppleMusicAppInfo() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + APPLE_MUSIC_PKG));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable error) {
            Toast.makeText(this, "无法打开应用详情: " + error.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private HostProbe probeAppleMusic() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(APPLE_MUSIC_PKG, 0);
            if (info != null) {
                long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                return new HostProbe(true, "Apple Music " + info.versionName + " (" + code + ")");
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            return new HostProbe(false, "未安装");
        } catch (Throwable error) {
            return new HostProbe(false, "检测失败");
        }
        return new HostProbe(false, "未知");
    }

    private static final class HostProbe {
        final boolean installed;
        final String label;

        HostProbe(boolean installed, String label) {
            this.installed = installed;
            this.label = label;
        }
    }
}
