package dev.rinha.android.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.provider.Settings;

/**
 * Accessible acoustic-studio design system tokens for Rinha for Android.
 *
 * <p>Synchronizes with Apple Music's runtime theme resources when hosted inside
 * {@code com.apple.android.music}, enforces WCAG 2.1 Level AA (>= 4.5:1) contrast
 * across light, dark, and high-contrast appearances, and exposes size-class,
 * font-scale, and reduced-motion traits for adaptive layouts.
 */
public final class AppleMusicTheme {
    // Signature Rinha / Apple Music crimson brand family (all WCAG AA verified).
    public static final int BRAND_RED = 0xFFCC1630;
    public static final int BRAND_RED_LIGHT_GRADIENT = 0xFFD91E3A;
    public static final int BRAND_RED_DARK_FILL = 0xFFD61932;
    public static final int BRAND_RED_DARK_INK = 0xFFFF5E74;

    // Semantic system signals (light & dark pairs, each >= 4.5:1 on cards & soft tints).
    public static final int SYSTEM_GREEN_LIGHT = 0xFF137333;
    public static final int SYSTEM_GREEN_DARK = 0xFF34D374;
    public static final int SYSTEM_GREEN = SYSTEM_GREEN_DARK;

    public static final int DESTRUCTIVE_LIGHT = 0xFFC5221F;
    public static final int DESTRUCTIVE_DARK_FILL = 0xFFD92D20;
    public static final int DESTRUCTIVE_DARK_INK = 0xFFFF6961;
    public static final int SYSTEM_RED = DESTRUCTIVE_DARK_FILL;

    // Audio-only fidelity spectrum (strictly reserved for codecs: Atmos / Hi-Res).
    public static final int ATMOS_BLUE_LIGHT = 0xFF0062CC;
    public static final int ATMOS_BLUE_DARK = 0xFF4DA6FF;
    public static final int SYSTEM_BLUE_LIGHT = ATMOS_BLUE_LIGHT;
    public static final int SYSTEM_BLUE_DARK = ATMOS_BLUE_DARK;

    public static final int HIRES_GOLD_LIGHT = 0xFF8C5800;
    public static final int HIRES_GOLD_DARK = 0xFFFFCA3A;

    // Typography scale (aligned with Apple iOS mobile hierarchy, readable on Android sp).
    public static final float TYPE_DISPLAY = 28f;
    public static final float TYPE_TITLE = 20.5f;
    public static final float TYPE_SUBTITLE = 18.5f;
    public static final float TYPE_BODY = 16.5f;
    public static final float TYPE_CALLOUT = 15.5f;
    public static final float TYPE_SUBHEAD = 14f;
    public static final float TYPE_FOOTNOTE = 13f;
    public static final float TYPE_CAPTION = 12f;

    // Layout & touch constants.
    public static final int MIN_TOUCH_TARGET_DP = 44;
    public static final int REGULAR_WIDTH_BREAKPOINT_DP = 600;
    public static final int MAX_CONTENT_WIDTH_DP = 560;
    public static final int MAX_SHEET_WIDTH_DP = 540;

    public final boolean dark;
    public final float density;
    public final float fontScale;
    public final int screenWidthDp;
    public final boolean isRegularWidth;
    public final boolean isAccessibilityFontScale;
    public final boolean reduceMotion;
    public final boolean highContrast;

    // Surfaces (Base vs Elevated separation in Dark Mode; Inset Grouped in Light Mode).
    public final int canvasBg;
    public final int sheetBg;
    public final int sheetTopStroke;
    public final int cardBg;
    public final int sheetCardBg;
    public final int cardStroke;
    public final int elevatedBg;
    public final int inputBg;
    public final int fillTertiary;
    public final int fillQuaternary;
    public final int glassFill;
    public final int glassStroke;
    public final int progressTrackBg;
    public final int selectedRowBg;

    // Typography & Dividers
    public final int labelPrimary;
    public final int labelSecondary;
    public final int labelTertiary;
    public final int separator;
    public final int grabberColor;
    public final int rippleColor;

    // Accents & Controls (fill for white-text buttons; ink for text/icons on cards)
    public final int accent;
    public final int accentFill;
    public final int accentInk;
    public final int accentSoftBg;
    public final int brandRedFill;
    public final int brandRedInk;
    public final int brandRedSoftBg;
    public final int greenFg;
    public final int greenSoftBg;
    public final int destructiveFill;
    public final int destructiveInk;
    public final int destructiveSoftBg;
    public final int blueAccent;
    public final int blueSoftBg;
    public final int hiResAccent;
    public final int hiResSoftBg;
    public final int switchOffTrack;
    public final int switchThumb;
    public final int secondaryButtonBg;
    public final int segmentTrackBg;
    public final int segmentThumbBg;
    public final int artworkStroke;

    private AppleMusicTheme(
        boolean dark,
        float density,
        float fontScale,
        int screenWidthDp,
        boolean reduceMotion,
        boolean highContrast,
        int canvasBg,
        int sheetBg,
        int sheetTopStroke,
        int cardBg,
        int sheetCardBg,
        int cardStroke,
        int elevatedBg,
        int inputBg,
        int fillTertiary,
        int fillQuaternary,
        int glassFill,
        int glassStroke,
        int progressTrackBg,
        int selectedRowBg,
        int labelPrimary,
        int labelSecondary,
        int labelTertiary,
        int separator,
        int grabberColor,
        int rippleColor,
        int accentFill,
        int accentInk,
        int accentSoftBg,
        int brandRedFill,
        int brandRedInk,
        int brandRedSoftBg,
        int greenFg,
        int greenSoftBg,
        int destructiveFill,
        int destructiveInk,
        int destructiveSoftBg,
        int blueAccent,
        int blueSoftBg,
        int hiResAccent,
        int hiResSoftBg,
        int switchOffTrack,
        int switchThumb,
        int secondaryButtonBg,
        int segmentTrackBg,
        int segmentThumbBg,
        int artworkStroke
    ) {
        this.dark = dark;
        this.density = density;
        this.fontScale = fontScale;
        this.screenWidthDp = screenWidthDp;
        this.isRegularWidth = screenWidthDp >= REGULAR_WIDTH_BREAKPOINT_DP;
        this.isAccessibilityFontScale = fontScale >= 1.3f;
        this.reduceMotion = reduceMotion;
        this.highContrast = highContrast;
        this.canvasBg = canvasBg;
        this.sheetBg = sheetBg;
        this.sheetTopStroke = sheetTopStroke;
        this.cardBg = cardBg;
        this.sheetCardBg = sheetCardBg;
        this.cardStroke = cardStroke;
        this.elevatedBg = elevatedBg;
        this.inputBg = inputBg;
        this.fillTertiary = fillTertiary;
        this.fillQuaternary = fillQuaternary;
        this.glassFill = glassFill;
        this.glassStroke = glassStroke;
        this.progressTrackBg = progressTrackBg;
        this.selectedRowBg = selectedRowBg;
        this.labelPrimary = labelPrimary;
        this.labelSecondary = labelSecondary;
        this.labelTertiary = labelTertiary;
        this.separator = separator;
        this.grabberColor = grabberColor;
        this.rippleColor = rippleColor;
        this.accent = accentInk;
        this.accentFill = accentFill;
        this.accentInk = accentInk;
        this.accentSoftBg = accentSoftBg;
        this.brandRedFill = brandRedFill;
        this.brandRedInk = brandRedInk;
        this.brandRedSoftBg = brandRedSoftBg;
        this.greenFg = greenFg;
        this.greenSoftBg = greenSoftBg;
        this.destructiveFill = destructiveFill;
        this.destructiveInk = destructiveInk;
        this.destructiveSoftBg = destructiveSoftBg;
        this.blueAccent = blueAccent;
        this.blueSoftBg = blueSoftBg;
        this.hiResAccent = hiResAccent;
        this.hiResSoftBg = hiResSoftBg;
        this.switchOffTrack = switchOffTrack;
        this.switchThumb = switchThumb;
        this.secondaryButtonBg = secondaryButtonBg;
        this.segmentTrackBg = segmentTrackBg;
        this.segmentThumbBg = segmentThumbBg;
        this.artworkStroke = artworkStroke;
    }

    public static AppleMusicTheme of(Context context) {
        return of(context, false);
    }

    /**
     * Resolves an adaptive, WCAG-AA-verified theme for the given context.
     *
     * @param preferBrandAccent true for standalone companion Activity,
     *                          false inside Apple Music where host {@code key_color} is matched
     *                          and contrast-verified automatically.
     */
    public static AppleMusicTheme of(Context context, boolean preferBrandAccent) {
        boolean dark = isNightMode(context);
        Resources res = context.getResources();
        Configuration cfg = res.getConfiguration();
        float d = res.getDisplayMetrics().density;
        float fontScale = cfg.fontScale > 0f ? cfg.fontScale : 1f;
        int widthDp = cfg.screenWidthDp > 0
            ? cfg.screenWidthDp
            : Math.round(res.getDisplayMetrics().widthPixels / Math.max(d, 1f));
        boolean reduceMotion = isReduceMotionEnabled(context);
        boolean highContrast = isHighContrastEnabled(context);

        if (dark) {
            int canvas = resolveHostColor(context, "background_color", 0xFF000000);
            int sheetBg = 0xFF141417;
            int baseCard = resolveHostColor(context, "secondary_background_color", 0xFF161619);
            int sheetCard = 0xFF1E1E22;
            int elevated = resolveHostColor(context, "tertiary_background_color", 0xFF2C2C2E);

            int rawAccent = preferBrandAccent
                ? BRAND_RED_DARK_FILL
                : resolveHostColor(context, "key_color", BRAND_RED_DARK_FILL);
            int accentFill = ensureContrast(rawAccent, Color.WHITE, 4.6, false);
            int rawAccentInk = preferBrandAccent ? BRAND_RED_DARK_INK : rawAccent;
            int accentSoft = withAlpha(rawAccentInk, highContrast ? 0x36 : 0x22);
            int accentSoftComp = compositeOver(accentSoft, sheetCard);
            int accentInk = ensureContrast(rawAccentInk, accentSoftComp, 4.6, true);

            int brandSoft = withAlpha(BRAND_RED_DARK_INK, highContrast ? 0x36 : 0x22);
            int brandInk = ensureContrast(BRAND_RED_DARK_INK, compositeOver(brandSoft, sheetCard), 4.6, true);

            int greenSoft = withAlpha(SYSTEM_GREEN_DARK, highContrast ? 0x32 : 0x20);
            int greenInk = ensureContrast(SYSTEM_GREEN_DARK, compositeOver(greenSoft, sheetCard), 4.6, true);

            int destSoft = withAlpha(DESTRUCTIVE_DARK_INK, highContrast ? 0x34 : 0x22);
            int destInk = ensureContrast(DESTRUCTIVE_DARK_INK, compositeOver(destSoft, sheetCard), 4.6, true);

            int blueRaw = resolveHostColor(context, "system_blue", ATMOS_BLUE_DARK);
            int blueSoft = withAlpha(blueRaw, highContrast ? 0x34 : 0x22);
            int blueInk = ensureContrast(blueRaw, compositeOver(blueSoft, sheetCard), 4.6, true);

            int hiResSoft = withAlpha(HIRES_GOLD_DARK, highContrast ? 0x30 : 0x20);
            int hiResInk = ensureContrast(HIRES_GOLD_DARK, compositeOver(hiResSoft, sheetCard), 4.6, true);

            int primaryText = 0xFFF5F5F7;
            int secondaryText = highContrast ? 0xFFC7C7D1 : 0xFFA1A1AA;
            int tertiaryText = highContrast ? 0xFFB0B0BC : 0xFF8E8E98;
            int sep = highContrast ? 0x59FFFFFF : 0x2EFFFFFF;

            return new AppleMusicTheme(
                true,
                d,
                fontScale,
                widthDp,
                reduceMotion,
                highContrast,
                canvas,
                sheetBg,
                highContrast ? 0x4DFFFFFF : 0x22FFFFFF,
                baseCard,
                sheetCard,
                highContrast ? 0x38FFFFFF : 0x14FFFFFF,
                elevated,
                0xFF26262B,
                highContrast ? 0x4D8E8E98 : 0x36767680,
                highContrast ? 0x388E8E98 : 0x24767680,
                highContrast ? 0xFF2C2C32 : 0xD626262C,
                highContrast ? 0x59FFFFFF : 0x29FFFFFF,
                0x26FFFFFF,
                withAlpha(accentInk, 0x1A),
                primaryText,
                secondaryText,
                tertiaryText,
                sep,
                0x5CEBEBF5,
                0x26FFFFFF,
                accentFill,
                accentInk,
                accentSoft,
                BRAND_RED_DARK_FILL,
                brandInk,
                brandSoft,
                greenInk,
                greenSoft,
                DESTRUCTIVE_DARK_FILL,
                destInk,
                destSoft,
                blueInk,
                blueSoft,
                hiResInk,
                hiResSoft,
                0xFF393940,
                0xFFFFFFFF,
                0xFF2B2B30,
                0xFF25252A,
                0xFF3B3B42,
                highContrast ? 0x4DFFFFFF : 0x24FFFFFF
            );
        } else {
            // Authentic iOS Inset Grouped palette: cool-tinted canvas + crisp elevated white cards.
            int canvas = 0xFFF2F2F7;
            int sheetBg = 0xFFF2F2F7;
            int card = 0xFFFFFFFF;
            int sheetCard = 0xFFFFFFFF;
            int elevated = 0xFFFFFFFF;

            int rawAccent = preferBrandAccent
                ? BRAND_RED
                : resolveHostColor(context, "key_color", BRAND_RED);
            int accentSoft = withAlpha(rawAccent, highContrast ? 0x20 : 0x15);
            int accentSoftComp = compositeOver(accentSoft, card);
            int accentFill = ensureContrast(rawAccent, Color.WHITE, 4.6, false);
            int accentInk = ensureContrast(rawAccent, accentSoftComp, 4.6, false);

            int brandSoft = withAlpha(BRAND_RED, highContrast ? 0x20 : 0x15);
            int brandInk = ensureContrast(BRAND_RED, compositeOver(brandSoft, card), 4.6, false);

            int greenSoft = withAlpha(SYSTEM_GREEN_LIGHT, highContrast ? 0x20 : 0x15);
            int greenInk = ensureContrast(SYSTEM_GREEN_LIGHT, compositeOver(greenSoft, card), 4.6, false);

            int destSoft = withAlpha(DESTRUCTIVE_LIGHT, highContrast ? 0x20 : 0x15);
            int destInk = ensureContrast(DESTRUCTIVE_LIGHT, compositeOver(destSoft, card), 4.6, false);

            int blueRaw = resolveHostColor(context, "system_blue", ATMOS_BLUE_LIGHT);
            int blueSoft = withAlpha(blueRaw, highContrast ? 0x20 : 0x15);
            int blueInk = ensureContrast(blueRaw, compositeOver(blueSoft, card), 4.6, false);

            int hiResSoft = withAlpha(HIRES_GOLD_LIGHT, highContrast ? 0x22 : 0x16);
            int hiResInk = ensureContrast(HIRES_GOLD_LIGHT, compositeOver(hiResSoft, card), 4.6, false);

            int primaryText = 0xFF111114;
            int secondaryText = highContrast ? 0xFF3A3A42 : 0xFF55555D;
            int tertiaryText = highContrast ? 0xFF4D4D57 : 0xFF6B6B74;
            int sep = highContrast ? 0x4D3C3C43 : 0x1F3C3C43;

            return new AppleMusicTheme(
                false,
                d,
                fontScale,
                widthDp,
                reduceMotion,
                highContrast,
                canvas,
                sheetBg,
                highContrast ? 0x33000000 : 0x14000000,
                card,
                sheetCard,
                highContrast ? 0x2E000000 : 0x0D000000,
                elevated,
                0xFFF5F5FA,
                highContrast ? 0x2B767680 : 0x1A767680,
                highContrast ? 0x1F767680 : 0x11767680,
                highContrast ? 0xFFFFFFFF : 0xEBFFFFFF,
                highContrast ? 0x38000000 : 0x17000000,
                0x17000000,
                withAlpha(accentInk, 0x12),
                primaryText,
                secondaryText,
                tertiaryText,
                sep,
                0x3D3C3C43,
                0x17000000,
                accentFill,
                accentInk,
                accentSoft,
                BRAND_RED,
                brandInk,
                brandSoft,
                greenInk,
                greenSoft,
                DESTRUCTIVE_LIGHT,
                destInk,
                destSoft,
                blueInk,
                blueSoft,
                hiResInk,
                hiResSoft,
                0xFFD1D1D8,
                0xFFFFFFFF,
                0xFFE5E5EA,
                0xFFE5E5EA,
                0xFFFFFFFF,
                highContrast ? 0x33000000 : 0x14000000
            );
        }
    }

    public static boolean isNightMode(Context context) {
        int mask = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    public static boolean isReduceMotionEnabled(Context context) {
        try {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            float scale = Settings.Global.getFloat(
                context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            );
            return scale == 0f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isHighContrastEnabled(Context context) {
        try {
            return Settings.Secure.getInt(
                context.getContentResolver(),
                "high_text_contrast_enabled",
                0
            ) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    /**
     * Composites a possibly translucent ARGB foreground over an opaque RGB background.
     */
    public static int compositeOver(int fgArgb, int bgRgb) {
        float a = ((fgArgb >>> 24) & 0xFF) / 255f;
        if (a >= 1f) {
            return 0xFF000000 | (fgArgb & 0x00FFFFFF);
        }
        if (a <= 0f) {
            return 0xFF000000 | (bgRgb & 0x00FFFFFF);
        }
        int fr = (fgArgb >>> 16) & 0xFF;
        int fg = (fgArgb >>> 8) & 0xFF;
        int fb = fgArgb & 0xFF;
        int br = (bgRgb >>> 16) & 0xFF;
        int bg = (bgRgb >>> 8) & 0xFF;
        int bb = bgRgb & 0xFF;
        int r = Math.round(fr * a + br * (1f - a));
        int g = Math.round(fg * a + bg * (1f - a));
        int b = Math.round(fb * a + bb * (1f - a));
        return (0xFF << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    /**
     * Computes exact WCAG 2.1 contrast ratio between a foreground color (composited
     * onto {@code bgRgb} if semi-transparent) and an opaque background color.
     */
    public static double contrastRatio(int fgArgb, int bgRgb) {
        int solidFg = compositeOver(fgArgb, bgRgb);
        double l1 = relativeLuminance(solidFg);
        double l2 = relativeLuminance(bgRgb);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05d) / (lo + 0.05d);
    }

    /**
     * Adjusts {@code color} along luminance toward white or black until it satisfies
     * {@code minRatio} against opaque {@code background}, preserving hue character.
     */
    public static int ensureContrast(int color, int background, double minRatio, boolean preferLighter) {
        int opaque = 0xFF000000 | (color & 0x00FFFFFF);
        if (contrastRatio(opaque, background) >= minRatio) {
            return opaque;
        }
        int target = preferLighter ? 0xFFFFFFFF : 0xFF000000;
        int r0 = (opaque >>> 16) & 0xFF;
        int g0 = (opaque >>> 8) & 0xFF;
        int b0 = opaque & 0xFF;
        int rt = (target >>> 16) & 0xFF;
        int gt = (target >>> 8) & 0xFF;
        int bt = target & 0xFF;

        float lo = 0f;
        float hi = 1f;
        int best = target;
        for (int i = 0; i < 12; i++) {
            float mid = (lo + hi) * 0.5f;
            int r = Math.round(r0 + (rt - r0) * mid);
            int g = Math.round(g0 + (gt - g0) * mid);
            int b = Math.round(b0 + (bt - b0) * mid);
            int cand = (0xFF << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
            if (contrastRatio(cand, background) >= minRatio) {
                best = cand;
                hi = mid;
            } else {
                lo = mid;
            }
        }
        return best;
    }

    private static double relativeLuminance(int rgb) {
        double r = linearizeChannel((rgb >>> 16) & 0xFF);
        double g = linearizeChannel((rgb >>> 8) & 0xFF);
        double b = linearizeChannel(rgb & 0xFF);
        return 0.2126d * r + 0.7152d * g + 0.0722d * b;
    }

    private static double linearizeChannel(int channel) {
        double c = channel / 255.0d;
        return c <= 0.03928d ? (c / 12.92d) : Math.pow((c + 0.055d) / 1.055d, 2.4d);
    }

    public int dp(float value) {
        return Math.round(value * density);
    }

    public float dpf(float value) {
        return value * density;
    }

    /**
     * Scales meaningful icons moderately with system font size so iconography stays
     * proportional under larger accessibility text sizes (capped at 1.35x).
     */
    public int scaledIconDp(float baseDp) {
        float scale = Math.max(1f, Math.min(fontScale, 1.35f));
        return Math.round(baseDp * scale * density);
    }

    public int hairlinePx() {
        return highContrast ? Math.max(2, dp(1f)) : Math.max(1, Math.round(0.5f * density));
    }

    public long animDuration(long normalMs) {
        return reduceMotion ? 0L : normalMs;
    }

    private static int resolveHostColor(Context context, String colorName, int fallback) {
        try {
            Resources res = context.getResources();
            String pkg = context.getPackageName();
            if (!"com.apple.android.music".equals(pkg)) {
                return fallback;
            }
            int id = res.getIdentifier(colorName, "color", pkg);
            if (id != 0) {
                int color = res.getColor(id, context.getTheme());
                if (Color.alpha(color) > 0) {
                    return color;
                }
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }
}
