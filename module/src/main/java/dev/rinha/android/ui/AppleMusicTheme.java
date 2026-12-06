package dev.rinha.android.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;

/**
 * Authentic Apple Music 7.0.3+ Android design system tokens.
 *
 * Dynamically synchronizes with Apple Music's runtime theme resources
 * ({@code key_color}, {@code background_color}, {@code secondary_background_color},
 * {@code label_color}, {@code separator_color}, etc.) when hosted inside
 * {@code com.apple.android.music}, while providing exact Apple Music 7.0.3
 * fallbacks for standalone surfaces such as {@link RinhaModuleActivity}.
 */
public final class AppleMusicTheme {
    // Iconic Apple Music brand red (used for Rinha identity emblem & brand CTA).
    public static final int BRAND_RED = 0xFFFA233B;
    public static final int BRAND_RED_LIGHT_GRADIENT = 0xFFFF375F;
    public static final int BRAND_RED_DARK_GRADIENT = 0xFFE61938;

    // Semantic Apple system accents.
    public static final int SYSTEM_GREEN = 0xFF11D964;
    public static final int SYSTEM_GREEN_LIGHT = 0xFF0A8F42;
    public static final int SYSTEM_RED = 0xFFFF3B30;
    public static final int SYSTEM_BLUE_LIGHT = 0xFF0088FF;
    public static final int SYSTEM_BLUE_DARK = 0xFF0091FF;
    public static final int HIRES_GOLD_LIGHT = 0xFFB87900;
    public static final int HIRES_GOLD_DARK = 0xFFFFD60A;
    public static final int INDIGO_LIGHT = 0xFF5856D6;
    public static final int INDIGO_DARK = 0xFF7D7AFF;

    public final boolean dark;
    public final float density;

    // Surfaces
    public final int canvasBg;
    public final int sheetBg;
    public final int sheetTopStroke;
    public final int cardBg;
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

    // Accents & Controls
    public final int accent;
    public final int accentSoftBg;
    public final int brandRedSoftBg;
    public final int greenFg;
    public final int greenSoftBg;
    public final int blueAccent;
    public final int blueSoftBg;
    public final int indigoAccent;
    public final int indigoSoftBg;
    public final int hiResAccent;
    public final int switchOffTrack;
    public final int switchThumb;
    public final int secondaryButtonBg;
    public final int segmentTrackBg;
    public final int segmentThumbBg;
    public final int artworkStroke;

    private AppleMusicTheme(
        boolean dark,
        float density,
        int canvasBg,
        int sheetBg,
        int sheetTopStroke,
        int cardBg,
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
        int accent,
        int accentSoftBg,
        int brandRedSoftBg,
        int greenFg,
        int greenSoftBg,
        int blueAccent,
        int blueSoftBg,
        int indigoAccent,
        int indigoSoftBg,
        int hiResAccent,
        int switchOffTrack,
        int switchThumb,
        int secondaryButtonBg,
        int segmentTrackBg,
        int segmentThumbBg,
        int artworkStroke
    ) {
        this.dark = dark;
        this.density = density;
        this.canvasBg = canvasBg;
        this.sheetBg = sheetBg;
        this.sheetTopStroke = sheetTopStroke;
        this.cardBg = cardBg;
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
        this.accent = accent;
        this.accentSoftBg = accentSoftBg;
        this.brandRedSoftBg = brandRedSoftBg;
        this.greenFg = greenFg;
        this.greenSoftBg = greenSoftBg;
        this.blueAccent = blueAccent;
        this.blueSoftBg = blueSoftBg;
        this.indigoAccent = indigoAccent;
        this.indigoSoftBg = indigoSoftBg;
        this.hiResAccent = hiResAccent;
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
     * Resolves an adaptive theme for the given context.
     *
     * @param preferBrandAccent true for standalone app identity surfaces (e.g. launcher Activity),
     *                          false inside Apple Music where host {@code key_color} is matched directly.
     */
    public static AppleMusicTheme of(Context context, boolean preferBrandAccent) {
        boolean dark = isNightMode(context);
        float d = context.getResources().getDisplayMetrics().density;

        int defaultAccent = preferBrandAccent
            ? BRAND_RED
            : (dark ? SYSTEM_BLUE_DARK : SYSTEM_BLUE_LIGHT);
        int resolvedAccent = preferBrandAccent
            ? BRAND_RED
            : resolveHostColor(context, "key_color", defaultAccent);

        if (dark) {
            int canvas = resolveHostColor(context, "background_color", 0xFF000000);
            int card = resolveHostColor(context, "secondary_background_color", 0xFF1C1C1E);
            int elevated = resolveHostColor(context, "tertiary_background_color", 0xFF2C2C2E);
            int primaryText = resolveHostColor(context, "label_color", 0xFFFFFFFF);
            int secondaryText = resolveHostColor(context, "secondary_label_color", 0x99EBEBF5);
            int tertiaryText = resolveHostColor(context, "tertiary_label_color", 0x4DEBEBF5);
            int sep = resolveHostColor(context, "separator_color", 0xFF38383A);
            int blue = resolveHostColor(context, "system_blue", SYSTEM_BLUE_DARK);

            return new AppleMusicTheme(
                true,
                d,
                canvas,
                0xFF121214, // Floating sheet elevated subtly above OLED black
                0x24FFFFFF,
                card,
                0x14FFFFFF, // Razor-thin OLED depth rim
                elevated,
                0xFF28282B,
                0x3D767680,
                0x2E767680,
                0xCC242426,
                0x2EFFFFFF,
                0x24FFFFFF,
                withAlpha(resolvedAccent, 0x1A),
                primaryText,
                secondaryText,
                tertiaryText,
                sep,
                0x4DEBEBF5,
                0x26FFFFFF,
                resolvedAccent,
                withAlpha(resolvedAccent, 0x2E),
                withAlpha(BRAND_RED, 0x2E),
                SYSTEM_GREEN,
                withAlpha(SYSTEM_GREEN, 0x28),
                blue,
                withAlpha(blue, 0x2B),
                INDIGO_DARK,
                withAlpha(INDIGO_DARK, 0x2B),
                HIRES_GOLD_DARK,
                0xFF343438,
                0xFFFFFFFF,
                0xFF2C2C2E,
                0xFF28282B,
                0xFF3A3A3E,
                0x24FFFFFF
            );
        } else {
            int canvas = resolveHostColor(context, "background_color", 0xFFFFFFFF);
            int card = resolveHostColor(context, "secondary_background_color", 0xFFF2F2F7);
            int primaryText = resolveHostColor(context, "label_color", 0xFF000000);
            int secondaryText = resolveHostColor(context, "secondary_label_color", 0x993C3C43);
            int tertiaryText = resolveHostColor(context, "tertiary_label_color", 0x4D3C3C43);
            int sep = resolveHostColor(context, "separator_color", 0xFFC6C6C8);
            int blue = resolveHostColor(context, "system_blue", SYSTEM_BLUE_LIGHT);

            return new AppleMusicTheme(
                false,
                d,
                canvas,
                0xFFFFFFFF,
                0x14000000,
                card,
                0x0D000000,
                0xFFFFFFFF,
                0xFFFFFFFF,
                0x1F767680,
                0x14747480,
                0xEBFFFFFF,
                0x1A000000,
                0x14000000,
                withAlpha(resolvedAccent, 0x10),
                primaryText,
                secondaryText,
                tertiaryText,
                sep,
                0x333C3C43,
                0x1A000000,
                resolvedAccent,
                withAlpha(resolvedAccent, 0x1F),
                withAlpha(BRAND_RED, 0x1C),
                SYSTEM_GREEN_LIGHT,
                withAlpha(0xFF0FA84E, 0x1C),
                blue,
                withAlpha(blue, 0x1C),
                INDIGO_LIGHT,
                withAlpha(INDIGO_LIGHT, 0x1C),
                HIRES_GOLD_LIGHT,
                0xFFD4D4DA,
                0xFFFFFFFF,
                0xFFE9E9EE,
                0xFFE4E4EA,
                0xFFFFFFFF,
                0x1A000000
            );
        }
    }

    public static boolean isNightMode(Context context) {
        int mask = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    public int dp(float value) {
        return Math.round(value * density);
    }

    public float dpf(float value) {
        return value * density;
    }

    public int hairlinePx() {
        return Math.max(1, Math.round(0.5f * density));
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
