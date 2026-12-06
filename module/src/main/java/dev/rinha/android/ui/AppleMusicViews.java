package dev.rinha.android.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import dev.rinha.android.i18n.RinhaI18n;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.AudioFormatInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * Zero-dependency Android UI primitives built to Apple Human Interface Guidelines
 * standards: WCAG AA contrast, 44dp+ touch targets, full TalkBack roles, Dynamic Type
 * adaptation, reduced-motion awareness, scroll-edge separation, and acoustic-studio craft.
 */
public final class AppleMusicViews {
    private AppleMusicViews() {}

    public enum Glyph {
        CLOSE,
        CHEVRON_RIGHT,
        CHEVRON_LEFT,
        CHECK,
        DOWNLOAD,
        EXPORT,
        SLIDERS,
        ATMOS,
        LOSSLESS,
        HIRES,
        AAC,
        LYRICS,
        REFRESH,
        COPY,
        FOLDER,
        WARNING,
        GLOBE,
        SHIELD,
        MUSIC_NOTE,
        CLEAR,
        INFO,
        CODE,
        SEND,
        DOCUMENT
    }

    // -------------------------------------------------------------------------
    // Surfaces & Drawables
    // -------------------------------------------------------------------------

    public static GradientDrawable roundedRect(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable roundedRect(int color, float tl, float tr, float br, float bl) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadii(new float[] {tl, tl, tr, tr, br, br, bl, bl});
        return d;
    }

    public static GradientDrawable strokedRoundedRect(int fillColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        d.setStroke(strokePx, strokeColor);
        return d;
    }

    public static Drawable sheetBackground(AppleMusicTheme t) {
        return sheetBackground(t, false);
    }

    /**
     * Sheet surface background: edge-to-edge top-rounded sheet on compact width,
     * or all-corner rounded floating form-sheet on regular width (>= 600 dp).
     */
    public static Drawable sheetBackground(AppleMusicTheme t, boolean floatingFormSheet) {
        float r = t.dpf(28);
        float br = floatingFormSheet ? r : 0f;
        GradientDrawable base = roundedRect(t.sheetBg, r, r, br, br);
        if (!t.dark && !t.highContrast) {
            return base;
        }
        GradientDrawable rim = new GradientDrawable();
        rim.setColor(Color.TRANSPARENT);
        rim.setCornerRadii(new float[] {r, r, r, r, br, br, br, br});
        rim.setStroke(Math.max(1, t.dp(t.highContrast ? 1.25f : 0.75f)), t.sheetTopStroke);
        return new LayerDrawable(new Drawable[] {base, rim});
    }

    public static Drawable clickableRounded(int fillColor, int rippleColor, float radiusPx) {
        GradientDrawable content = roundedRect(fillColor, radiusPx);
        GradientDrawable mask = roundedRect(Color.WHITE, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static Drawable clickableStrokedRounded(
        int fillColor,
        int strokeColor,
        int strokePx,
        int rippleColor,
        float radiusPx
    ) {
        GradientDrawable content = strokedRoundedRect(fillColor, strokeColor, strokePx, radiusPx);
        GradientDrawable mask = roundedRect(Color.WHITE, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static Drawable clickableRowBg(int rippleColor) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    public static Drawable clickableTintedRowBg(int tintColor, int rippleColor) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(tintColor);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static Drawable brandRedGradientPill(float radiusPx, int rippleColor, AppleMusicTheme t) {
        int top = t.dark ? AppleMusicTheme.BRAND_RED_DARK_FILL : AppleMusicTheme.BRAND_RED_LIGHT_GRADIENT;
        int bottom = t.dark ? 0xFFB8142B : AppleMusicTheme.BRAND_RED;
        GradientDrawable grad = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {top, bottom}
        );
        grad.setCornerRadius(radiusPx);
        GradientDrawable mask = roundedRect(Color.WHITE, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), grad, mask);
    }

    /**
     * Soft scroll-edge transition fade that separates scrolling content from floating
     * headers or sticky action docks without hard opaque borders (falls back to a crisp
     * hairline when Increase Contrast is active).
     */
    public static View makeScrollEdgeFade(Context context, int surfaceColor, boolean fadeDownward, AppleMusicTheme t) {
        View v = new View(context);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (t.highContrast) {
            v.setBackgroundColor(t.separator);
            v.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.hairlinePx()));
            return v;
        }
        int solid = 0xFF000000 | (surfaceColor & 0x00FFFFFF);
        int clear = surfaceColor & 0x00FFFFFF;
        GradientDrawable grad = new GradientDrawable(
            fadeDownward ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.BOTTOM_TOP,
            new int[] {solid, AppleMusicTheme.withAlpha(solid, 0xB8), clear}
        );
        v.setBackground(grad);
        v.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.dp(14)));
        return v;
    }

    // -------------------------------------------------------------------------
    // Layout Helpers (Inset Grouped Cards, Section Headers, Hairline Dividers)
    // -------------------------------------------------------------------------

    public static LinearLayout makeGroupCard(Context context, AppleMusicTheme t) {
        return makeGroupCard(context, t, 20, false);
    }

    public static LinearLayout makeGroupCard(Context context, AppleMusicTheme t, float cornerDp) {
        return makeGroupCard(context, t, cornerDp, false);
    }

    public static LinearLayout makeSheetGroupCard(Context context, AppleMusicTheme t) {
        return makeGroupCard(context, t, 20, true);
    }

    public static LinearLayout makeGroupCard(Context context, AppleMusicTheme t, float cornerDp, boolean elevatedSheet) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int fill = elevatedSheet ? t.sheetCardBg : t.cardBg;
        if (t.dark || t.highContrast) {
            card.setBackground(strokedRoundedRect(fill, t.cardStroke, t.hairlinePx(), t.dpf(cornerDp)));
        } else {
            card.setBackground(roundedRect(fill, t.dpf(cornerDp)));
        }
        card.setClipToOutline(true);
        return card;
    }

    public static TextView makeSectionHeader(Context context, String title, AppleMusicTheme t) {
        TextView tv = makeSemiboldText(context, title, AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary);
        tv.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(8));
        if (!RinhaI18n.isChinese()) {
            tv.setLetterSpacing(0.015f);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            tv.setAccessibilityHeading(true);
        }
        return tv;
    }

    public static TextView makeSectionFooter(Context context, String text, AppleMusicTheme t) {
        TextView tv = makeText(context, text, AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false);
        tv.setLineSpacing(t.dpf(2.5f), 1.0f);
        tv.setPadding(t.dp(16), t.dp(8), t.dp(16), t.dp(4));
        return tv;
    }

    public static void addHairlineDivider(Context context, LinearLayout parent, AppleMusicTheme t, int startInsetDp) {
        View divider = new View(context);
        divider.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        divider.setBackgroundColor(t.separator);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            t.hairlinePx()
        );
        lp.leftMargin = t.dp(startInsetDp);
        parent.addView(divider, lp);
    }

    public static View addDragGrabber(Context context, LinearLayout parent, AppleMusicTheme t) {
        return addDragGrabber(context, parent, t, null);
    }

    /**
     * Accessible sheet grabber with a comfortable tap/drag target and click-to-dismiss
     * gesture alternative for TalkBack / Switch Access users.
     */
    public static View addDragGrabber(Context context, LinearLayout parent, AppleMusicTheme t, Runnable onDismiss) {
        FrameLayout wrap = new FrameLayout(context);
        wrap.setMinimumHeight(t.dp(32));
        wrap.setPadding(0, t.dp(10), 0, t.dp(10));
        wrap.setContentDescription(RinhaStrings.a11yDismissSheet());
        if (onDismiss != null) {
            wrap.setClickable(true);
            wrap.setFocusable(true);
            wrap.setOnClickListener(v -> onDismiss.run());
            attachRoleDelegate(wrap, Button.class.getName(), null);
        } else {
            wrap.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        View handle = new View(context);
        handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        handle.setBackground(roundedRect(t.grabberColor, t.dpf(2.5f)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(t.dp(38), t.dp(4.5f));
        lp.gravity = Gravity.CENTER;
        wrap.addView(handle, lp);
        parent.addView(wrap, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return wrap;
    }

    // -------------------------------------------------------------------------
    // Typography & Badges
    // -------------------------------------------------------------------------

    public static TextView makeText(Context context, String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }

    public static TextView makeTabularMetric(Context context, String text, float sp, int color) {
        TextView tv = makeText(context, text, sp, color, true);
        tv.setFontFeatureSettings("tnum");
        return tv;
    }

    public static TextView makeMediumText(Context context, String text, float sp, int color) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (Build.VERSION.SDK_INT >= 28) {
            tv.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        } else {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }

    public static TextView makeSemiboldText(Context context, String text, float sp, int color) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (Build.VERSION.SDK_INT >= 28) {
            tv.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        } else {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }

    /**
     * Crisp tabular monospaced technical specification badge (e.g. "24/192", "E-AC-3", "256k").
     */
    public static TextView makeSpecTag(Context context, String text, int bg, int fg, AppleMusicTheme t) {
        TextView tag = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CAPTION, fg);
        tag.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tag.setFontFeatureSettings("tnum");
        tag.setSingleLine(true);
        tag.setPadding(t.dp(8), t.dp(4), t.dp(8), t.dp(4));
        tag.setBackground(roundedRect(bg, t.dpf(7)));
        return tag;
    }

    public static TextView makeMicroBadge(Context context, String text, int bg, int fg, AppleMusicTheme t) {
        TextView badge = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CAPTION, fg);
        badge.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setPadding(t.dp(8), t.dp(3.5f), t.dp(8), t.dp(3.5f));
        badge.setBackground(roundedRect(bg, t.dpf(7)));
        return badge;
    }

    public static TextView makeCapsuleBadge(Context context, String text, int bg, int fg, AppleMusicTheme t) {
        TextView badge = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CAPTION, fg);
        badge.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setPadding(t.dp(10), t.dp(4.5f), t.dp(10), t.dp(4.5f));
        badge.setBackground(roundedRect(bg, t.dpf(99)));
        return badge;
    }

    /**
     * Shape-coded status capsule (distinct vector glyph + text label so status never
     * depends on color alone).
     */
    public static LinearLayout makeStatusBadge(
        Context context,
        Glyph glyph,
        String text,
        int bg,
        int fg,
        AppleMusicTheme t
    ) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(t.dp(9), t.dp(5), t.dp(10), t.dp(5));
        pill.setBackground(roundedRect(bg, t.dpf(99)));

        if (glyph != null) {
            GlyphView icon = new GlyphView(context, glyph, fg);
            int iconPx = t.scaledIconDp(12.5f);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(iconPx, iconPx);
            iLp.rightMargin = t.dp(5);
            pill.addView(icon, iLp);
        }

        TextView lbl = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CAPTION, fg);
        lbl.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        pill.addView(lbl);
        return pill;
    }

    public static LinearLayout makeStatusPill(
        Context context,
        String text,
        int bg,
        int fg,
        AppleMusicTheme t
    ) {
        return makeStatusBadge(context, Glyph.CHECK, text, bg, fg, t);
    }

    public static LinearLayout makeInteractiveChip(
        Context context,
        String text,
        Glyph trailingGlyph,
        int bg,
        int fg,
        AppleMusicTheme t
    ) {
        LinearLayout chip = new LinearLayout(context);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(t.dp(11), t.dp(6), t.dp(9), t.dp(6));
        chip.setBackground(roundedRect(bg, t.dpf(99)));

        TextView lbl = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CAPTION, fg);
        lbl.setSingleLine(true);
        chip.addView(lbl);

        if (trailingGlyph != null) {
            GlyphView icon = new GlyphView(context, trailingGlyph, fg);
            int px = t.scaledIconDp(13f);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(px, px);
            iLp.leftMargin = t.dp(5);
            chip.addView(icon, iLp);
        }
        return chip;
    }

    // -------------------------------------------------------------------------
    // Buttons (48dp touch floor, style-based hierarchy, accessible roles)
    // -------------------------------------------------------------------------

    public static TextView makeCapsuleButton(
        Context context,
        String text,
        int bg,
        int fg,
        AppleMusicTheme t
    ) {
        TextView btn = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CALLOUT, fg);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(t.dp(48));
        btn.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));
        int ripple = fg == Color.WHITE ? 0x33FFFFFF : t.rippleColor;
        btn.setBackground(clickableRounded(bg, ripple, t.dpf(99)));
        btn.setClickable(true);
        btn.setFocusable(true);
        attachRoleDelegate(btn, Button.class.getName(), null);
        return btn;
    }

    public static TextView makePrimaryButton(Context context, String text, AppleMusicTheme t) {
        return makeCapsuleButton(context, text, t.accentFill, Color.WHITE, t);
    }

    public static TextView makeSecondaryButton(Context context, String text, AppleMusicTheme t) {
        return makeCapsuleButton(context, text, t.secondaryButtonBg, t.labelPrimary, t);
    }

    public static TextView makeDestructiveButton(Context context, String text, AppleMusicTheme t) {
        return makeCapsuleButton(context, text, t.destructiveFill, Color.WHITE, t);
    }

    public static TextView makeBrandCapsuleButton(Context context, String text, AppleMusicTheme t) {
        TextView btn = makeSemiboldText(context, text, AppleMusicTheme.TYPE_CALLOUT, Color.WHITE);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(t.dp(48));
        btn.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));
        btn.setBackground(brandRedGradientPill(t.dpf(99), 0x33FFFFFF, t));
        btn.setClickable(true);
        btn.setFocusable(true);
        attachRoleDelegate(btn, Button.class.getName(), null);
        return btn;
    }

    /**
     * Accessible 44x44 dp circular chrome control (Close / Back / Clear) framing a crisp
     * translucent floating glass disc that drops translucency under Increase Contrast.
     */
    public static FrameLayout makeGlassCircleButton(
        Context context,
        Glyph glyph,
        int iconColor,
        AppleMusicTheme t,
        View.OnClickListener onClick
    ) {
        String defaultDesc = glyph == Glyph.CHEVRON_LEFT
            ? RinhaStrings.back()
            : (glyph == Glyph.CLEAR ? RinhaStrings.a11yClearPath() : RinhaStrings.close());
        return makeGlassCircleButton(context, glyph, iconColor, defaultDesc, t, onClick);
    }

    public static FrameLayout makeGlassCircleButton(
        Context context,
        Glyph glyph,
        int iconColor,
        String contentDescription,
        AppleMusicTheme t,
        View.OnClickListener onClick
    ) {
        int hitSize = t.dp(AppleMusicTheme.MIN_TOUCH_TARGET_DP);
        int visualSize = t.dp(34);
        FrameLayout hitBox = new FrameLayout(context);
        hitBox.setClickable(true);
        hitBox.setFocusable(true);
        hitBox.setContentDescription(contentDescription);
        attachRoleDelegate(hitBox, Button.class.getName(), null);
        if (onClick != null) {
            hitBox.setOnClickListener(onClick);
        }

        FrameLayout disc = new FrameLayout(context);
        disc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        disc.setBackground(clickableStrokedRounded(
            t.glassFill,
            t.glassStroke,
            Math.max(1, t.dp(t.highContrast ? 1.25f : 0.75f)),
            t.rippleColor,
            visualSize / 2f
        ));
        disc.setDuplicateParentStateEnabled(true);

        GlyphView icon = new GlyphView(context, glyph, iconColor);
        int iconSize = t.dp(15);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSize, iconSize);
        iconLp.gravity = Gravity.CENTER;
        disc.addView(icon, iconLp);

        FrameLayout.LayoutParams discLp = new FrameLayout.LayoutParams(visualSize, visualSize);
        discLp.gravity = Gravity.CENTER;
        hitBox.addView(disc, discLp);

        hitBox.setLayoutParams(new LinearLayout.LayoutParams(hitSize, hitSize));
        return hitBox;
    }

    /**
     * Rounded square icon platter that scales gracefully with accessibility font settings.
     */
    public static FrameLayout makeIconPlatter(
        Context context,
        Glyph glyph,
        int bgColor,
        int glyphColor,
        int boxDp,
        int glyphDp,
        int radiusDp,
        AppleMusicTheme t
    ) {
        int boxPx = t.scaledIconDp(boxDp);
        int glyphPx = t.scaledIconDp(glyphDp);
        FrameLayout platter = new FrameLayout(context);
        platter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        platter.setBackground(roundedRect(bgColor, t.dpf(radiusDp)));
        GlyphView iv = new GlyphView(context, glyph, glyphColor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(glyphPx, glyphPx);
        lp.gravity = Gravity.CENTER;
        platter.addView(iv, lp);
        platter.setLayoutParams(new LinearLayout.LayoutParams(boxPx, boxPx));
        return platter;
    }

    /**
     * Rinha App Emblem: horizontally mirrored official Apple Music launcher icon
     * (falls back to the module's own pre-mirrored launcher icon when Apple Music is absent).
     */
    public static View makeRinhaEmblem(Context context, int sizeDp, AppleMusicTheme t) {
        int sizePx = t.dp(sizeDp);
        Drawable icon = null;
        boolean mirror = false;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm != null) {
                try {
                    icon = pm.getApplicationIcon("com.apple.android.music");
                    mirror = true;
                } catch (Throwable ignored) {
                    icon = context.getApplicationInfo().loadIcon(pm);
                    mirror = false;
                }
            }
        } catch (Throwable ignored) {
        }

        MirroredIconView badge = new MirroredIconView(context, icon, mirror, t);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setLayoutParams(new LinearLayout.LayoutParams(sizePx, sizePx));
        return badge;
    }

    private static final class MirroredIconView extends View {
        private final Drawable icon;
        private final boolean mirror;
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF borderRect = new RectF();

        MirroredIconView(Context context, Drawable icon, boolean mirror, AppleMusicTheme theme) {
            super(context);
            this.icon = icon;
            this.mirror = mirror;
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setColor(theme.artworkStroke);
            borderPaint.setStrokeWidth(Math.max(1f, theme.dpf(0.75f)));
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    int w = view.getWidth();
                    int h = view.getHeight();
                    if (w > 0 && h > 0) {
                        outline.setRoundRect(0, 0, w, h, Math.min(w, h) * 0.24f);
                    }
                }
            });
            setClipToOutline(true);
            setElevation(theme.dpf(2));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (icon != null) {
                canvas.save();
                if (mirror) {
                    canvas.scale(-1f, 1f, w / 2f, h / 2f);
                }
                if (Build.VERSION.SDK_INT >= 26 && icon instanceof AdaptiveIconDrawable) {
                    AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
                    int padX = Math.round(w * 0.25f);
                    int padY = Math.round(h * 0.25f);
                    Drawable bg = adaptive.getBackground();
                    if (bg != null) {
                        bg.setBounds(-padX, -padY, w + padX, h + padY);
                        bg.draw(canvas);
                    }
                    Drawable fg = adaptive.getForeground();
                    if (fg != null) {
                        fg.setBounds(-padX, -padY, w + padX, h + padY);
                        fg.draw(canvas);
                    }
                } else {
                    icon.setBounds(0, 0, w, h);
                    icon.draw(canvas);
                }
                canvas.restore();
            }
            float inset = borderPaint.getStrokeWidth() / 2f;
            float radius = Math.min(w, h) * 0.24f;
            borderRect.set(inset, inset, w - inset, h - inset);
            canvas.drawRoundRect(borderRect, radius, radius, borderPaint);
        }
    }

    // -------------------------------------------------------------------------
    // Grouped List Rows (Dynamic Type Adaptive & Single-Focus TalkBack)
    // -------------------------------------------------------------------------

    /**
     * Key/value technical specification row that stacks vertically at accessibility font sizes.
     */
    public static LinearLayout makeInfoRow(
        Context context,
        String label,
        String value,
        Integer statusIconColor,
        AppleMusicTheme t
    ) {
        LinearLayout row = new LinearLayout(context);
        boolean stacked = t.isAccessibilityFontScale;
        row.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(stacked ? Gravity.START : Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(t.dp(48));
        row.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(12));

        TextView labelView = makeText(context, label, AppleMusicTheme.TYPE_CALLOUT, t.labelPrimary, false);
        if (stacked) {
            row.addView(labelView, matchWrap(t.dp(3)));
        } else {
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lLp.rightMargin = t.dp(12);
            row.addView(labelView, lLp);
        }

        LinearLayout valWrap = new LinearLayout(context);
        valWrap.setOrientation(LinearLayout.HORIZONTAL);
        valWrap.setGravity(Gravity.CENTER_VERTICAL);

        if (statusIconColor != null) {
            GlyphView check = new GlyphView(context, Glyph.CHECK, statusIconColor);
            int px = t.scaledIconDp(13f);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(px, px);
            iLp.rightMargin = t.dp(5);
            valWrap.addView(check, iLp);
        }

        TextView valView = makeText(context, value, AppleMusicTheme.TYPE_SUBHEAD, t.labelSecondary, false);
        if (!stacked) {
            valView.setSingleLine(true);
            valView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            valView.setGravity(Gravity.END);
        }
        valWrap.addView(valView);
        row.addView(valWrap);
        return row;
    }

    /**
     * Navigable list row with optional leading platter, subtitle, trailing value, and chevron.
     */
    public static LinearLayout makeActionRow(
        Context context,
        Glyph leadingGlyph,
        int leadingBg,
        int leadingFg,
        String title,
        String subtitle,
        String trailingText,
        boolean showChevron,
        AppleMusicTheme t,
        View.OnClickListener onClick
    ) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(t.dp(54));
        row.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        if (onClick != null) {
            row.setBackground(clickableRowBg(t.rippleColor));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(onClick);
            attachRoleDelegate(row, Button.class.getName(), null);
        }

        if (leadingGlyph != null) {
            View platter = makeIconPlatter(context, leadingGlyph, leadingBg, leadingFg, 32, 16, 9, t);
            LinearLayout.LayoutParams pLp = (LinearLayout.LayoutParams) platter.getLayoutParams();
            pLp.rightMargin = t.dp(13);
            row.addView(platter, pLp);
        }

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = makeMediumText(context, title, AppleMusicTheme.TYPE_BODY, t.labelPrimary);
        textCol.addView(titleView);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = makeText(context, subtitle, AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false);
            sub.setLineSpacing(t.dpf(1.5f), 1.0f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            sLp.topMargin = t.dp(2);
            textCol.addView(sub, sLp);
        }
        if (trailingText != null && !trailingText.isEmpty() && t.isAccessibilityFontScale) {
            TextView stackedTrail = makeMediumText(context, trailingText, AppleMusicTheme.TYPE_SUBHEAD, t.accentInk);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            stLp.topMargin = t.dp(4);
            textCol.addView(stackedTrail, stLp);
        }

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = t.dp(10);
        row.addView(textCol, colLp);

        if (trailingText != null && !trailingText.isEmpty() && !t.isAccessibilityFontScale) {
            TextView trail = makeText(context, trailingText, AppleMusicTheme.TYPE_SUBHEAD, t.labelSecondary, false);
            trail.setSingleLine(true);
            trail.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (showChevron) {
                trLp.rightMargin = t.dp(6);
            }
            row.addView(trail, trLp);
        }

        if (showChevron) {
            GlyphView chevron = new GlyphView(context, Glyph.CHEVRON_RIGHT, t.labelTertiary);
            int px = t.scaledIconDp(12.5f);
            row.addView(chevron, new LinearLayout.LayoutParams(px, px));
        }

        return row;
    }

    /**
     * Unified-accessibility Settings toggle row powered by {@link AppleSwitch}.
     * The full row is a single TalkBack Switch control so screen-reader users never
     * encounter duplicate unlabeled focus stops.
     */
    public static AppleSwitch addToggleRow(
        Context context,
        LinearLayout parent,
        String title,
        String subtitle,
        boolean initialChecked,
        AppleMusicTheme t,
        AppleSwitch.OnCheckedChangeListener listener
    ) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(t.dp(56));
        row.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        row.setBackground(clickableRowBg(t.rippleColor));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(makeMediumText(context, title, AppleMusicTheme.TYPE_BODY, t.labelPrimary));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = makeText(context, subtitle, AppleMusicTheme.TYPE_FOOTNOTE, t.labelSecondary, false);
            sub.setLineSpacing(t.dpf(1.5f), 1.0f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            sLp.topMargin = t.dp(2);
            textCol.addView(sub, sLp);
        }

        AppleSwitch toggle = new AppleSwitch(context, t);
        toggle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        toggle.setChecked(initialChecked, false);
        toggle.setOnCheckedChangeListener((sw, checked) -> {
            row.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            if (listener != null) {
                listener.onCheckedChanged(sw, checked);
            }
        });

        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(toggle.isChecked());
            }
        });

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.rightMargin = t.dp(14);
        row.addView(textCol, textLp);
        row.addView(toggle);

        row.setOnClickListener(v -> toggle.toggle());
        parent.addView(row);
        return toggle;
    }

    public static LinearLayout.LayoutParams matchWrap(int bottomMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = bottomMarginPx;
        return lp;
    }

    public static void attachRoleDelegate(View view, final String className, final Boolean selected) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (className != null) {
                    info.setClassName(className);
                }
                if (selected != null) {
                    info.setSelected(selected);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Signature Acoustic Spectrum & Determinate Export Progress Strip
    // -------------------------------------------------------------------------

    public static final class QualityBreakdownBar extends View {
        private final AppleMusicTheme theme;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private boolean progressMode;
        private float progressFraction;
        private int progressColor;
        private ValueAnimator progressAnimator;
        private AudioFormatInfo.QualityCounts counts;

        public QualityBreakdownBar(Context context, AppleMusicTheme theme) {
            super(context);
            this.theme = theme;
            this.progressColor = theme.accentFill;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        public void setQualityCounts(AudioFormatInfo.QualityCounts counts, String spokenSummary) {
            this.progressMode = false;
            this.counts = counts;
            if (progressAnimator != null) {
                progressAnimator.cancel();
            }
            if (spokenSummary != null) {
                setContentDescription(spokenSummary);
            }
            invalidate();
        }

        public void setQualityCounts(AudioFormatInfo.QualityCounts counts) {
            setQualityCounts(counts, null);
        }

        public void setExportProgress(float fraction, boolean cancelling, String spokenProgress) {
            float clamped = Math.max(0.03f, Math.min(1f, fraction));
            this.progressColor = cancelling ? theme.destructiveFill : theme.accentFill;
            boolean wasProgress = this.progressMode;
            this.progressMode = true;
            if (spokenProgress != null) {
                setContentDescription(spokenProgress);
            }
            if (progressAnimator != null) {
                progressAnimator.cancel();
            }
            if (wasProgress && !theme.reduceMotion) {
                progressAnimator = ValueAnimator.ofFloat(progressFraction, clamped);
                progressAnimator.setDuration(180L);
                progressAnimator.setInterpolator(new DecelerateInterpolator(1.6f));
                progressAnimator.addUpdateListener(a -> {
                    progressFraction = (Float) a.getAnimatedValue();
                    invalidate();
                });
                progressAnimator.start();
            } else {
                progressFraction = clamped;
                invalidate();
            }
        }

        public void setExportProgress(float fraction, boolean cancelling) {
            setExportProgress(fraction, cancelling, null);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            setMeasuredDimension(w, theme.dp(10));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float r = h / 2f;

            paint.setColor(theme.progressTrackBg);
            rect.set(0f, 0f, w, h);
            canvas.drawRoundRect(rect, r, r, paint);

            if (progressMode) {
                float fillW = Math.max(h, w * progressFraction);
                paint.setColor(progressColor);
                rect.set(0f, 0f, Math.min(w, fillW), h);
                canvas.drawRoundRect(rect, r, r, paint);
                return;
            }

            if (counts == null || counts.total <= 0) {
                return;
            }

            int[] values = new int[] {
                counts.hiRes,
                counts.alac,
                counts.atmos + counts.dolby,
                counts.aac + counts.other
            };
            int[] colors = new int[] {
                theme.hiResAccent,
                theme.accentInk,
                theme.blueAccent,
                theme.labelSecondary
            };

            int nonZero = 0;
            for (int v : values) {
                if (v > 0) {
                    nonZero++;
                }
            }
            if (nonZero == 0) {
                return;
            }

            float gap = nonZero > 1 ? theme.dpf(3f) : 0f;
            float usableW = Math.max(0f, w - gap * (nonZero - 1));
            float x = 0f;
            int drawn = 0;
            for (int i = 0; i < values.length; i++) {
                if (values[i] <= 0) {
                    continue;
                }
                drawn++;
                float segW = (drawn == nonZero)
                    ? Math.max(h * 0.8f, w - x)
                    : Math.max(h * 0.8f, usableW * ((float) values[i] / counts.total));
                float right = Math.min(w, x + segW);
                paint.setColor(colors[i]);
                rect.set(x, 0f, right, h);
                canvas.drawRoundRect(rect, r, r, paint);
                x = right + gap;
            }
        }
    }

    /**
     * Wrapping inline legend pairing every segment color in {@link QualityBreakdownBar}
     * with an explicit codec label and count so color is never the sole cue.
     */
    public static final class FlowChipLayout extends ViewGroup {
        private final int hGapPx;
        private final int vGapPx;

        public FlowChipLayout(Context context, int hGapPx, int vGapPx) {
            super(context);
            this.hGapPx = hGapPx;
            this.vGapPx = vGapPx;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE
                : MeasureSpec.getSize(widthMeasureSpec);
            int padL = getPaddingLeft();
            int padR = getPaddingRight();
            int availW = Math.max(0, maxWidth - padL - padR);

            int x = 0;
            int y = getPaddingTop();
            int lineH = 0;
            int count = getChildCount();
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }
                child.measure(
                    MeasureSpec.makeMeasureSpec(availW, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                );
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > availW) {
                    x = 0;
                    y += lineH + vGapPx;
                    lineH = 0;
                }
                x += cw + hGapPx;
                lineH = Math.max(lineH, ch);
            }
            int totalH = y + lineH + getPaddingBottom();
            int resolvedW = resolveSize(maxWidth == Integer.MAX_VALUE ? x + padL + padR : maxWidth, widthMeasureSpec);
            setMeasuredDimension(resolvedW, resolveSize(totalH, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int padL = getPaddingLeft();
            int availW = Math.max(0, (r - l) - padL - getPaddingRight());
            int x = 0;
            int y = getPaddingTop();
            int lineH = 0;
            int count = getChildCount();
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > availW) {
                    x = 0;
                    y += lineH + vGapPx;
                    lineH = 0;
                }
                child.layout(padL + x, y, padL + x + cw, y + ch);
                x += cw + hGapPx;
                lineH = Math.max(lineH, ch);
            }
        }
    }

    public static LinearLayout makeLegendChip(Context context, int swatchColor, String text, AppleMusicTheme t) {
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);

        View swatch = new View(context);
        swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        swatch.setBackground(roundedRect(swatchColor, t.dpf(3)));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(t.dp(8), t.dp(8));
        sLp.rightMargin = t.dp(5);
        item.addView(swatch, sLp);

        TextView tv = makeMediumText(context, text, AppleMusicTheme.TYPE_CAPTION, t.labelSecondary);
        tv.setFontFeatureSettings("tnum");
        item.addView(tv);
        return item;
    }

    // -------------------------------------------------------------------------
    // Accessible Apple Pill Switch (Reduce-Motion Aware)
    // -------------------------------------------------------------------------

    public static final class AppleSwitch extends View {
        public interface OnCheckedChangeListener {
            void onCheckedChanged(AppleSwitch view, boolean checked);
        }

        private final AppleMusicTheme theme;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint onMarkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();

        private boolean checked;
        private float progress;
        private ValueAnimator animator;
        private OnCheckedChangeListener listener;

        public AppleSwitch(Context context, AppleMusicTheme theme) {
            super(context);
            this.theme = theme;
            setClickable(true);
            setFocusable(true);
            thumbPaint.setColor(theme.switchThumb);
            shadowPaint.setColor(0x28000000);
            onMarkPaint.setColor(0xD9FFFFFF);
            onMarkPaint.setStrokeCap(Paint.Cap.ROUND);
            onMarkPaint.setStrokeWidth(theme.dpf(1.8f));
            setOnClickListener(v -> toggle());
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(Switch.class.getName());
            info.setCheckable(true);
            info.setChecked(checked);
        }

        public boolean isChecked() {
            return checked;
        }

        public void toggle() {
            setChecked(!checked, true);
        }

        public void setChecked(boolean newChecked) {
            setChecked(newChecked, true);
        }

        public void setChecked(boolean newChecked, boolean animate) {
            if (this.checked == newChecked && !animate) {
                this.progress = newChecked ? 1f : 0f;
                invalidate();
                return;
            }
            boolean changed = this.checked != newChecked;
            this.checked = newChecked;
            if (changed) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } catch (Throwable ignored) {
                }
            }
            if (animator != null) {
                animator.cancel();
            }
            float target = newChecked ? 1f : 0f;
            if (animate && !theme.reduceMotion) {
                animator = ValueAnimator.ofFloat(progress, target);
                animator.setDuration(190L);
                animator.setInterpolator(new DecelerateInterpolator(2.0f));
                animator.addUpdateListener(a -> {
                    progress = (Float) a.getAnimatedValue();
                    invalidate();
                });
                animator.start();
            } else {
                progress = target;
                invalidate();
            }
            if (changed && listener != null) {
                listener.onCheckedChanged(this, checked);
            }
        }

        public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
            this.listener = listener;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(theme.dp(50), theme.dp(30));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float radius = h / 2f;

            trackRect.set(0f, 0f, w, h);
            trackPaint.setColor(blendColor(theme.switchOffTrack, theme.accentFill, progress));
            canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

            // Subtle high-contrast I/O state indicator inside track so state is distinguishable
            // even without color perception.
            if (theme.highContrast && progress > 0.55f) {
                float lx = theme.dpf(11f);
                canvas.drawLine(lx, h * 0.34f, lx, h * 0.66f, onMarkPaint);
            }

            float padOff = theme.dpf(3.2f);
            float padOn = theme.dpf(2.4f);
            float rOff = (h - padOff * 2f) / 2f;
            float rOn = (h - padOn * 2f) / 2f;
            float thumbR = rOff + (rOn - rOff) * progress;

            float cxStart = radius;
            float cxEnd = w - radius;
            float cx = cxStart + (cxEnd - cxStart) * progress;
            float cy = h / 2f;

            canvas.drawCircle(cx, cy + theme.dpf(0.8f), thumbR, shadowPaint);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }

        private static int blendColor(int from, int to, float ratio) {
            float inv = 1f - ratio;
            int a = Math.round(Color.alpha(from) * inv + Color.alpha(to) * ratio);
            int r = Math.round(Color.red(from) * inv + Color.red(to) * ratio);
            int g = Math.round(Color.green(from) * inv + Color.green(to) * ratio);
            int b = Math.round(Color.blue(from) * inv + Color.blue(to) * ratio);
            return Color.argb(a, r, g, b);
        }
    }

    // -------------------------------------------------------------------------
    // Accessible Apple Segmented Control (44dp+ Targets & Stacked Dynamic Type)
    // -------------------------------------------------------------------------

    public static final class AppleSegmentedControl extends FrameLayout {
        public interface OnSelectListener {
            void onSelected(int index);
        }

        private final AppleMusicTheme theme;
        private final boolean verticalMode;
        private final LinearLayout container;
        private final List<TextView> items = new ArrayList<>();
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF thumbRect = new RectF();

        private int selectedIndex = -1;
        private float thumbPos = -1f;
        private ValueAnimator thumbAnimator;
        private OnSelectListener listener;

        public AppleSegmentedControl(Context context, AppleMusicTheme theme, List<String> labels) {
            super(context);
            this.theme = theme;
            this.verticalMode = theme.isAccessibilityFontScale && labels.size() >= 3;
            setWillNotDraw(false);
            setBackground(roundedRect(theme.segmentTrackBg, theme.dpf(13)));
            int pad = theme.dp(3);
            setPadding(pad, pad, pad, pad);

            thumbPaint.setColor(theme.segmentThumbBg);
            thumbStrokePaint.setStyle(Paint.Style.STROKE);
            thumbStrokePaint.setStrokeWidth(Math.max(1f, theme.dpf(theme.highContrast ? 1.2f : 0.5f)));
            thumbStrokePaint.setColor(theme.dark ? 0x24FFFFFF : 0x16000000);

            container = new LinearLayout(context);
            container.setOrientation(verticalMode ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            addView(container, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            for (int i = 0; i < labels.size(); i++) {
                final int idx = i;
                TextView tv = new TextView(context);
                tv.setText(labels.get(i));
                tv.setTextSize(AppleMusicTheme.TYPE_SUBHEAD);
                tv.setGravity(Gravity.CENTER);
                tv.setMinHeight(theme.dp(40));
                tv.setMaxLines(verticalMode ? 2 : 1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(theme.dp(8), theme.dp(10), theme.dp(8), theme.dp(10));
                tv.setClickable(true);
                tv.setFocusable(true);
                tv.setOnClickListener(v -> select(idx, true, true));
                tv.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override
                    public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        info.setClassName(Button.class.getName());
                        info.setSelected(idx == selectedIndex);
                    }
                });
                items.add(tv);
                LinearLayout.LayoutParams lp = verticalMode
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                container.addView(tv, lp);
            }
        }

        public void setOnSelectListener(OnSelectListener listener) {
            this.listener = listener;
        }

        public void setSelectedIndex(int index, boolean animate) {
            select(index, animate, false);
        }

        public int getSelectedIndex() {
            return selectedIndex;
        }

        private void select(int index, boolean animate, boolean notify) {
            if (index < -1 || index >= items.size()) {
                return;
            }
            boolean changed = index != selectedIndex;
            selectedIndex = index;
            updateLabelStyles();
            if (index < 0) {
                thumbPos = -1f;
                invalidate();
                return;
            }
            if (thumbAnimator != null) {
                thumbAnimator.cancel();
            }
            if (animate && thumbPos >= 0f && !theme.reduceMotion) {
                thumbAnimator = ValueAnimator.ofFloat(thumbPos, index);
                thumbAnimator.setDuration(190L);
                thumbAnimator.setInterpolator(new DecelerateInterpolator(2.0f));
                thumbAnimator.addUpdateListener(a -> {
                    thumbPos = (Float) a.getAnimatedValue();
                    invalidate();
                });
                thumbAnimator.start();
            } else {
                thumbPos = index;
                invalidate();
            }
            if (notify && changed) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } catch (Throwable ignored) {
                }
                if (listener != null) {
                    listener.onSelected(index);
                }
            }
        }

        private void updateLabelStyles() {
            for (int i = 0; i < items.size(); i++) {
                TextView tv = items.get(i);
                boolean active = i == selectedIndex;
                tv.setSelected(active);
                tv.setTextColor(active ? theme.labelPrimary : theme.labelSecondary);
                if (active) {
                    if (Build.VERSION.SDK_INT >= 28) {
                        tv.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
                    } else {
                        tv.setTypeface(Typeface.DEFAULT_BOLD);
                    }
                } else {
                    tv.setTypeface(Typeface.DEFAULT);
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (thumbPos < 0f || items.isEmpty()) {
                return;
            }
            int padL = getPaddingLeft();
            int padT = getPaddingTop();
            float innerW = getWidth() - padL - getPaddingRight();
            float innerH = getHeight() - padT - getPaddingBottom();
            if (innerW <= 0f || innerH <= 0f) {
                return;
            }
            float r = theme.dpf(10f);
            if (verticalMode) {
                float segH = innerH / items.size();
                float top = padT + segH * thumbPos;
                thumbRect.set(padL, top, padL + innerW, top + segH);
            } else {
                float segW = innerW / items.size();
                float left = padL + segW * thumbPos;
                thumbRect.set(left, padT, left + segW, padT + innerH);
            }
            canvas.drawRoundRect(thumbRect, r, r, thumbPaint);
            canvas.drawRoundRect(thumbRect, r, r, thumbStrokePaint);
        }
    }

    // -------------------------------------------------------------------------
    // Crisp Anti-Aliased Geometric Vector Glyphs (Self-Contained, Zero Res IDs)
    // -------------------------------------------------------------------------

    public static final class GlyphView extends View {
        private final Glyph glyph;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        public GlyphView(Context context, Glyph glyph, int color) {
            super(context);
            this.glyph = glyph;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            strokePaint.setColor(color);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            fillPaint.setColor(color);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        public void setColor(int color) {
            strokePaint.setColor(color);
            fillPaint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float s = Math.min(w, h);
            float ox = (w - s) / 2f;
            float oy = (h - s) / 2f;
            canvas.save();
            canvas.translate(ox, oy);

            switch (glyph) {
                case CLOSE:
                case CLEAR: {
                    strokePaint.setStrokeWidth(s * 0.125f);
                    float m = s * 0.24f;
                    canvas.drawLine(m, m, s - m, s - m, strokePaint);
                    canvas.drawLine(s - m, m, m, s - m, strokePaint);
                    break;
                }
                case CHEVRON_RIGHT: {
                    strokePaint.setStrokeWidth(s * 0.155f);
                    path.reset();
                    path.moveTo(s * 0.34f, s * 0.16f);
                    path.lineTo(s * 0.68f, s * 0.50f);
                    path.lineTo(s * 0.34f, s * 0.84f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case CHEVRON_LEFT: {
                    strokePaint.setStrokeWidth(s * 0.155f);
                    path.reset();
                    path.moveTo(s * 0.66f, s * 0.16f);
                    path.lineTo(s * 0.32f, s * 0.50f);
                    path.lineTo(s * 0.66f, s * 0.84f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case CHECK: {
                    strokePaint.setStrokeWidth(s * 0.145f);
                    path.reset();
                    path.moveTo(s * 0.18f, s * 0.53f);
                    path.lineTo(s * 0.41f, s * 0.76f);
                    path.lineTo(s * 0.84f, s * 0.26f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case DOWNLOAD: {
                    strokePaint.setStrokeWidth(s * 0.12f);
                    canvas.drawLine(s * 0.50f, s * 0.16f, s * 0.50f, s * 0.68f, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.28f, s * 0.48f);
                    path.lineTo(s * 0.50f, s * 0.71f);
                    path.lineTo(s * 0.72f, s * 0.48f);
                    canvas.drawPath(path, strokePaint);
                    canvas.drawLine(s * 0.22f, s * 0.86f, s * 0.78f, s * 0.86f, strokePaint);
                    break;
                }
                case EXPORT: {
                    strokePaint.setStrokeWidth(s * 0.115f);
                    canvas.drawLine(s * 0.50f, s * 0.64f, s * 0.50f, s * 0.14f, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.30f, s * 0.33f);
                    path.lineTo(s * 0.50f, s * 0.13f);
                    path.lineTo(s * 0.70f, s * 0.33f);
                    canvas.drawPath(path, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.22f, s * 0.52f);
                    path.lineTo(s * 0.22f, s * 0.82f);
                    path.lineTo(s * 0.78f, s * 0.82f);
                    path.lineTo(s * 0.78f, s * 0.52f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case SLIDERS: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    float y1 = s * 0.28f;
                    float y2 = s * 0.50f;
                    float y3 = s * 0.72f;
                    canvas.drawLine(s * 0.14f, y1, s * 0.86f, y1, strokePaint);
                    canvas.drawLine(s * 0.14f, y2, s * 0.86f, y2, strokePaint);
                    canvas.drawLine(s * 0.14f, y3, s * 0.86f, y3, strokePaint);
                    float r = s * 0.095f;
                    canvas.drawCircle(s * 0.36f, y1, r, fillPaint);
                    canvas.drawCircle(s * 0.66f, y2, r, fillPaint);
                    canvas.drawCircle(s * 0.44f, y3, r, fillPaint);
                    break;
                }
                case ATMOS: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.11f, fillPaint);
                    rect.set(s * 0.26f, s * 0.26f, s * 0.74f, s * 0.74f);
                    canvas.drawArc(rect, -42f, 84f, false, strokePaint);
                    canvas.drawArc(rect, 138f, 84f, false, strokePaint);
                    rect.set(s * 0.10f, s * 0.10f, s * 0.90f, s * 0.90f);
                    canvas.drawArc(rect, -48f, 96f, false, strokePaint);
                    canvas.drawArc(rect, 132f, 96f, false, strokePaint);
                    break;
                }
                case HIRES:
                case LOSSLESS: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    float[] xs = new float[] {0.14f, 0.32f, 0.50f, 0.68f, 0.86f};
                    float[] hs = glyph == Glyph.HIRES
                        ? new float[] {0.26f, 0.62f, 0.84f, 0.62f, 0.26f}
                        : new float[] {0.22f, 0.50f, 0.72f, 0.50f, 0.22f};
                    for (int i = 0; i < xs.length; i++) {
                        float x = s * xs[i];
                        float half = s * hs[i] * 0.45f;
                        canvas.drawLine(x, s * 0.50f - half, x, s * 0.50f + half, strokePaint);
                    }
                    break;
                }
                case AAC: {
                    strokePaint.setStrokeWidth(s * 0.11f);
                    float[] xs = new float[] {0.22f, 0.50f, 0.78f};
                    float[] hs = new float[] {0.34f, 0.64f, 0.34f};
                    for (int i = 0; i < xs.length; i++) {
                        float x = s * xs[i];
                        float half = s * hs[i] * 0.45f;
                        canvas.drawLine(x, s * 0.50f - half, x, s * 0.50f + half, strokePaint);
                    }
                    break;
                }
                case LYRICS: {
                    strokePaint.setStrokeWidth(s * 0.10f);
                    rect.set(s * 0.14f, s * 0.18f, s * 0.86f, s * 0.72f);
                    canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, strokePaint);
                    canvas.drawLine(s * 0.30f, s * 0.38f, s * 0.70f, s * 0.38f, strokePaint);
                    canvas.drawLine(s * 0.30f, s * 0.54f, s * 0.56f, s * 0.54f, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.34f, s * 0.72f);
                    path.lineTo(s * 0.24f, s * 0.88f);
                    path.lineTo(s * 0.50f, s * 0.72f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case REFRESH: {
                    strokePaint.setStrokeWidth(s * 0.115f);
                    rect.set(s * 0.18f, s * 0.18f, s * 0.82f, s * 0.82f);
                    canvas.drawArc(rect, -60f, 290f, false, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.62f, s * 0.12f);
                    path.lineTo(s * 0.76f, s * 0.26f);
                    path.lineTo(s * 0.58f, s * 0.34f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case COPY: {
                    strokePaint.setStrokeWidth(s * 0.10f);
                    rect.set(s * 0.34f, s * 0.32f, s * 0.84f, s * 0.84f);
                    canvas.drawRoundRect(rect, s * 0.12f, s * 0.12f, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.64f, s * 0.24f);
                    path.lineTo(s * 0.64f, s * 0.18f);
                    path.lineTo(s * 0.18f, s * 0.18f);
                    path.lineTo(s * 0.18f, s * 0.66f);
                    path.lineTo(s * 0.26f, s * 0.66f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case FOLDER: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    path.reset();
                    path.moveTo(s * 0.14f, s * 0.28f);
                    path.lineTo(s * 0.14f, s * 0.78f);
                    path.lineTo(s * 0.86f, s * 0.78f);
                    path.lineTo(s * 0.86f, s * 0.34f);
                    path.lineTo(s * 0.48f, s * 0.34f);
                    path.lineTo(s * 0.38f, s * 0.22f);
                    path.lineTo(s * 0.14f, s * 0.22f);
                    path.close();
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case WARNING: {
                    strokePaint.setStrokeWidth(s * 0.115f);
                    canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.38f, strokePaint);
                    canvas.drawLine(s * 0.50f, s * 0.30f, s * 0.50f, s * 0.56f, strokePaint);
                    canvas.drawCircle(s * 0.50f, s * 0.70f, s * 0.055f, fillPaint);
                    break;
                }
                case GLOBE: {
                    strokePaint.setStrokeWidth(s * 0.095f);
                    canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.37f, strokePaint);
                    rect.set(s * 0.31f, s * 0.13f, s * 0.69f, s * 0.87f);
                    canvas.drawOval(rect, strokePaint);
                    canvas.drawLine(s * 0.14f, s * 0.50f, s * 0.86f, s * 0.50f, strokePaint);
                    break;
                }
                case SHIELD: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    path.reset();
                    path.moveTo(s * 0.50f, s * 0.12f);
                    path.lineTo(s * 0.82f, s * 0.24f);
                    path.lineTo(s * 0.82f, s * 0.50f);
                    path.cubicTo(s * 0.82f, s * 0.71f, s * 0.67f, s * 0.82f, s * 0.50f, s * 0.89f);
                    path.cubicTo(s * 0.33f, s * 0.82f, s * 0.18f, s * 0.71f, s * 0.18f, s * 0.50f);
                    path.lineTo(s * 0.18f, s * 0.24f);
                    path.close();
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case MUSIC_NOTE: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    path.reset();
                    path.moveTo(s * 0.42f, s * 0.72f);
                    path.lineTo(s * 0.42f, s * 0.22f);
                    path.lineTo(s * 0.78f, s * 0.14f);
                    path.lineTo(s * 0.78f, s * 0.64f);
                    canvas.drawPath(path, strokePaint);
                    canvas.drawCircle(s * 0.32f, s * 0.74f, s * 0.11f, fillPaint);
                    canvas.drawCircle(s * 0.68f, s * 0.66f, s * 0.11f, fillPaint);
                    break;
                }
                case INFO: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.37f, strokePaint);
                    canvas.drawCircle(s * 0.50f, s * 0.32f, s * 0.052f, fillPaint);
                    canvas.drawLine(s * 0.50f, s * 0.45f, s * 0.50f, s * 0.70f, strokePaint);
                    break;
                }
                case CODE: {
                    strokePaint.setStrokeWidth(s * 0.105f);
                    path.reset();
                    path.moveTo(s * 0.34f, s * 0.28f);
                    path.lineTo(s * 0.14f, s * 0.50f);
                    path.lineTo(s * 0.34f, s * 0.72f);
                    canvas.drawPath(path, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.66f, s * 0.28f);
                    path.lineTo(s * 0.86f, s * 0.50f);
                    path.lineTo(s * 0.66f, s * 0.72f);
                    canvas.drawPath(path, strokePaint);
                    canvas.drawLine(s * 0.56f, s * 0.22f, s * 0.44f, s * 0.78f, strokePaint);
                    break;
                }
                case SEND: {
                    strokePaint.setStrokeWidth(s * 0.10f);
                    path.reset();
                    path.moveTo(s * 0.84f, s * 0.18f);
                    path.lineTo(s * 0.14f, s * 0.47f);
                    path.lineTo(s * 0.44f, s * 0.57f);
                    path.lineTo(s * 0.54f, s * 0.86f);
                    path.close();
                    canvas.drawPath(path, strokePaint);
                    canvas.drawLine(s * 0.44f, s * 0.57f, s * 0.82f, s * 0.20f, strokePaint);
                    break;
                }
                case DOCUMENT: {
                    strokePaint.setStrokeWidth(s * 0.10f);
                    path.reset();
                    path.moveTo(s * 0.24f, s * 0.14f);
                    path.lineTo(s * 0.60f, s * 0.14f);
                    path.lineTo(s * 0.78f, s * 0.32f);
                    path.lineTo(s * 0.78f, s * 0.86f);
                    path.lineTo(s * 0.24f, s * 0.86f);
                    path.close();
                    canvas.drawPath(path, strokePaint);
                    path.reset();
                    path.moveTo(s * 0.58f, s * 0.14f);
                    path.lineTo(s * 0.58f, s * 0.34f);
                    path.lineTo(s * 0.78f, s * 0.34f);
                    canvas.drawPath(path, strokePaint);
                    canvas.drawLine(s * 0.36f, s * 0.52f, s * 0.66f, s * 0.52f, strokePaint);
                    canvas.drawLine(s * 0.36f, s * 0.68f, s * 0.58f, s * 0.68f, strokePaint);
                    break;
                }
            }

            canvas.restore();
        }
    }
}
