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
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.rinha.android.i18n.RinhaI18n;
import dev.rinha.android.model.AudioFormatInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Android, zero-dependency UI primitives crafted to mirror Apple Music 7.0.3's
 * native visual grammar (Liquid Glass circular buttons, inset grouped cards with
 * OLED depth rims, hairline dividers, pill switches, sliding segmented controls,
 * proportional quality/progress bars, and crisp geometric vector glyphs).
 */
public final class AppleMusicViews {
    private AppleMusicViews() {}

    public enum Glyph {
        CLOSE,
        CHEVRON_RIGHT,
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
        MUSIC_NOTE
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
        float r = t.dpf(28);
        GradientDrawable base = roundedRect(t.sheetBg, r, r, 0, 0);
        if (!t.dark) {
            return base;
        }
        GradientDrawable rim = new GradientDrawable();
        rim.setColor(Color.TRANSPARENT);
        rim.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        rim.setStroke(Math.max(1, t.dp(0.75f)), t.sheetTopStroke);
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

    public static Drawable brandRedGradientPill(float radiusPx, int rippleColor) {
        GradientDrawable grad = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] {AppleMusicTheme.BRAND_RED_LIGHT_GRADIENT, AppleMusicTheme.BRAND_RED}
        );
        grad.setCornerRadius(radiusPx);
        GradientDrawable mask = roundedRect(Color.WHITE, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), grad, mask);
    }

    // -------------------------------------------------------------------------
    // Layout Helpers (Inset Grouped Cards, Section Headers, Hairline Dividers)
    // -------------------------------------------------------------------------

    public static LinearLayout makeGroupCard(Context context, AppleMusicTheme t) {
        return makeGroupCard(context, t, 22);
    }

    public static LinearLayout makeGroupCard(Context context, AppleMusicTheme t, float cornerDp) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(strokedRoundedRect(t.cardBg, t.cardStroke, t.hairlinePx(), t.dpf(cornerDp)));
        card.setClipToOutline(true);
        return card;
    }

    public static TextView makeSectionHeader(Context context, String title, AppleMusicTheme t) {
        TextView tv = makeText(context, title, 13, t.labelSecondary, false);
        tv.setPadding(t.dp(16), t.dp(4), t.dp(16), t.dp(8));
        if (Build.VERSION.SDK_INT >= 28) {
            tv.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        } else {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        if (!RinhaI18n.isChinese()) {
            tv.setLetterSpacing(0.015f);
        }
        return tv;
    }

    public static TextView makeSectionFooter(Context context, String text, AppleMusicTheme t) {
        TextView tv = makeText(context, text, 12, t.labelSecondary, false);
        tv.setLineSpacing(t.dpf(2.5f), 1.0f);
        tv.setPadding(t.dp(16), t.dp(8), t.dp(16), t.dp(4));
        return tv;
    }

    public static void addHairlineDivider(Context context, LinearLayout parent, AppleMusicTheme t, int startInsetDp) {
        View divider = new View(context);
        divider.setBackgroundColor(t.separator);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            t.hairlinePx()
        );
        lp.leftMargin = t.dp(startInsetDp);
        parent.addView(divider, lp);
    }

    public static View addDragGrabber(Context context, LinearLayout parent, AppleMusicTheme t) {
        FrameLayout wrap = new FrameLayout(context);
        wrap.setPadding(0, t.dp(10), 0, t.dp(10));
        View handle = new View(context);
        handle.setBackground(roundedRect(t.grabberColor, t.dpf(2.5f)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(t.dp(38), t.dp(4.5f));
        lp.gravity = Gravity.CENTER;
        wrap.addView(handle, lp);
        parent.addView(wrap, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return wrap;
    }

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

    public static TextView makeMicroBadge(Context context, String text, int bg, int fg, AppleMusicTheme t) {
        TextView badge = makeMediumText(context, text, 11, fg);
        badge.setSingleLine(true);
        badge.setPadding(t.dp(8), t.dp(3), t.dp(8), t.dp(3));
        badge.setBackground(roundedRect(bg, t.dpf(6)));
        return badge;
    }

    public static TextView makeCapsuleBadge(Context context, String text, int bg, int fg, AppleMusicTheme t) {
        TextView badge = makeMediumText(context, text, 11.5f, fg);
        badge.setSingleLine(true);
        badge.setPadding(t.dp(10), t.dp(4), t.dp(10), t.dp(4));
        badge.setBackground(roundedRect(bg, t.dpf(99)));
        return badge;
    }

    /**
     * Geometric dot + medium label capsule (consistent alignment across Latin & CJK fonts).
     */
    public static LinearLayout makeStatusPill(
        Context context,
        String text,
        int bg,
        int fg,
        AppleMusicTheme t
    ) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(t.dp(10), t.dp(5), t.dp(11), t.dp(5));
        pill.setBackground(roundedRect(bg, t.dpf(99)));

        View dot = new View(context);
        dot.setBackground(roundedRect(fg, t.dpf(4)));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(7), t.dp(7));
        dLp.rightMargin = t.dp(6);
        pill.addView(dot, dLp);

        TextView lbl = makeMediumText(context, text, 11.5f, fg);
        lbl.setSingleLine(true);
        pill.addView(lbl);
        return pill;
    }

    /**
     * Interactive capsule badge with trailing crisp vector icon (e.g. refresh / cycler pill).
     */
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
        chip.setPadding(t.dp(11), t.dp(5), t.dp(9), t.dp(5));
        chip.setBackground(roundedRect(bg, t.dpf(99)));

        TextView lbl = makeMediumText(context, text, 12, fg);
        lbl.setSingleLine(true);
        chip.addView(lbl);

        if (trailingGlyph != null) {
            GlyphView icon = new GlyphView(context, trailingGlyph, fg);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
            iLp.leftMargin = t.dp(5);
            chip.addView(icon, iLp);
        }
        return chip;
    }

    public static TextView makeCapsuleButton(
        Context context,
        String text,
        int bg,
        int fg,
        AppleMusicTheme t
    ) {
        TextView btn = makeText(context, text, 15, fg, true);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        btn.setBackground(clickableRounded(bg, t.rippleColor, t.dpf(99)));
        btn.setClickable(true);
        return btn;
    }

    public static TextView makeBrandCapsuleButton(Context context, String text, AppleMusicTheme t) {
        TextView btn = makeText(context, text, 15, Color.WHITE, true);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        btn.setBackground(brandRedGradientPill(t.dpf(99), 0x33FFFFFF));
        btn.setClickable(true);
        return btn;
    }

    /**
     * Apple Music 7.0.3 Liquid Glass circular action button (used for Close ×).
     */
    public static FrameLayout makeGlassCircleButton(
        Context context,
        Glyph glyph,
        int iconColor,
        AppleMusicTheme t,
        View.OnClickListener onClick
    ) {
        int size = t.dp(36);
        FrameLayout btn = new FrameLayout(context);
        btn.setBackground(clickableStrokedRounded(
            t.glassFill,
            t.glassStroke,
            Math.max(1, t.dp(0.75f)),
            t.rippleColor,
            size / 2f
        ));
        btn.setClickable(true);
        if (onClick != null) {
            btn.setOnClickListener(onClick);
        }
        GlyphView icon = new GlyphView(context, glyph, iconColor);
        int iconSize = t.dp(16);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(iconSize, iconSize);
        lp.gravity = Gravity.CENTER;
        btn.addView(icon, lp);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return btn;
    }

    /**
     * Rounded square icon platter for Settings / Quality rows.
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
        FrameLayout platter = new FrameLayout(context);
        platter.setBackground(roundedRect(bgColor, t.dpf(radiusDp)));
        GlyphView iv = new GlyphView(context, glyph, glyphColor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(t.dp(glyphDp), t.dp(glyphDp));
        lp.gravity = Gravity.CENTER;
        platter.addView(iv, lp);
        platter.setLayoutParams(new LinearLayout.LayoutParams(t.dp(boxDp), t.dp(boxDp)));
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

    /**
     * Apple Settings-style key/value info row inside a grouped card.
     */
    public static LinearLayout makeInfoRow(
        Context context,
        String label,
        String value,
        Integer statusDotColor,
        AppleMusicTheme t
    ) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(t.dp(18), t.dp(13), t.dp(18), t.dp(13));

        TextView labelView = makeText(context, label, 15, t.labelPrimary, false);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(12);
        row.addView(labelView, lLp);

        if (statusDotColor != null) {
            View dot = new View(context);
            dot.setBackground(roundedRect(statusDotColor, t.dpf(4)));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(7.5f), t.dp(7.5f));
            dLp.rightMargin = t.dp(6);
            row.addView(dot, dLp);
        }

        TextView valView = makeText(context, value, 14, t.labelSecondary, false);
        valView.setSingleLine(true);
        valView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        valView.setGravity(Gravity.END);
        row.addView(valView);
        return row;
    }

    /**
     * Apple Settings-style navigable row with optional leading icon, trailing value, and chevron.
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
        row.setPadding(t.dp(18), t.dp(13), t.dp(16), t.dp(13));
        if (onClick != null) {
            row.setBackground(clickableRowBg(t.rippleColor));
            row.setClickable(true);
            row.setOnClickListener(onClick);
        }

        if (leadingGlyph != null) {
            View platter = makeIconPlatter(context, leadingGlyph, leadingBg, leadingFg, 32, 17, 9, t);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(t.dp(32), t.dp(32));
            pLp.rightMargin = t.dp(13);
            row.addView(platter, pLp);
        }

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(makeText(context, title, 15.5f, t.labelPrimary, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = makeText(context, subtitle, 12.5f, t.labelSecondary, false);
            sub.setLineSpacing(t.dpf(1.5f), 1.0f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            sLp.topMargin = t.dp(2);
            textCol.addView(sub, sLp);
        }
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = t.dp(10);
        row.addView(textCol, colLp);

        if (trailingText != null && !trailingText.isEmpty()) {
            TextView trail = makeText(context, trailingText, 14, t.labelSecondary, false);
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
            row.addView(chevron, new LinearLayout.LayoutParams(t.dp(12), t.dp(12)));
        }

        return row;
    }

    /**
     * Apple Settings-style toggle row powered by {@link AppleSwitch}.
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
        row.setPadding(t.dp(18), t.dp(13), t.dp(16), t.dp(13));
        row.setBackground(clickableRowBg(t.rippleColor));
        row.setClickable(true);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(makeText(context, title, 15.5f, t.labelPrimary, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = makeText(context, subtitle, 12.5f, t.labelSecondary, false);
            sub.setLineSpacing(t.dpf(1.5f), 1.0f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            sLp.topMargin = t.dp(2);
            textCol.addView(sub, sLp);
        }

        AppleSwitch toggle = new AppleSwitch(context, t);
        toggle.setChecked(initialChecked, false);
        toggle.setOnCheckedChangeListener(listener);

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

    // -------------------------------------------------------------------------
    // Dual-Mode Proportional Audio Breakdown & Animated Export Progress Bar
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
            this.progressColor = theme.accent;
        }

        public void setQualityCounts(AudioFormatInfo.QualityCounts counts) {
            this.progressMode = false;
            this.counts = counts;
            if (progressAnimator != null) {
                progressAnimator.cancel();
            }
            invalidate();
        }

        public void setExportProgress(float fraction, boolean cancelling) {
            float clamped = Math.max(0.03f, Math.min(1f, fraction));
            this.progressColor = cancelling ? AppleMusicTheme.SYSTEM_RED : theme.accent;
            boolean wasProgress = this.progressMode;
            this.progressMode = true;
            if (progressAnimator != null) {
                progressAnimator.cancel();
            }
            if (wasProgress) {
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

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            setMeasuredDimension(w, theme.dp(7));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float r = h / 2f;

            // Track background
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
                theme.accent,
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

            float gap = nonZero > 1 ? theme.dpf(2.5f) : 0f;
            float usableW = Math.max(0f, w - gap * (nonZero - 1));
            float x = 0f;
            int drawn = 0;
            for (int i = 0; i < values.length; i++) {
                if (values[i] <= 0) {
                    continue;
                }
                drawn++;
                float segW = (drawn == nonZero)
                    ? Math.max(h * 0.7f, w - x)
                    : Math.max(h * 0.7f, usableW * ((float) values[i] / counts.total));
                float right = Math.min(w, x + segW);
                paint.setColor(colors[i]);
                rect.set(x, 0f, right, h);
                canvas.drawRoundRect(rect, r, r, paint);
                x = right + gap;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Custom Apple Music 7.0.3 Pill Switch
    // -------------------------------------------------------------------------

    public static final class AppleSwitch extends View {
        public interface OnCheckedChangeListener {
            void onCheckedChanged(AppleSwitch view, boolean checked);
        }

        private final AppleMusicTheme theme;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
            shadowPaint.setColor(0x24000000);
            setOnClickListener(v -> toggle());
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
            if (animate) {
                animator = ValueAnimator.ofFloat(progress, target);
                animator.setDuration(200L);
                animator.setInterpolator(new DecelerateInterpolator(1.8f));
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
            trackPaint.setColor(blendColor(theme.switchOffTrack, theme.accent, progress));
            canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

            float padOff = theme.dpf(5f);
            float padOn = theme.dpf(2.6f);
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
    // Custom Apple Segmented Control (Sliding Pill Selector)
    // -------------------------------------------------------------------------

    public static final class AppleSegmentedControl extends FrameLayout {
        public interface OnSelectListener {
            void onSelected(int index);
        }

        private final AppleMusicTheme theme;
        private final LinearLayout row;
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
            setWillNotDraw(false);
            setBackground(roundedRect(theme.segmentTrackBg, theme.dpf(12)));
            int pad = theme.dp(3);
            setPadding(pad, pad, pad, pad);

            thumbPaint.setColor(theme.segmentThumbBg);
            thumbStrokePaint.setStyle(Paint.Style.STROKE);
            thumbStrokePaint.setStrokeWidth(Math.max(1f, theme.dpf(0.5f)));
            thumbStrokePaint.setColor(theme.dark ? 0x1AFFFFFF : 0x12000000);

            row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            for (int i = 0; i < labels.size(); i++) {
                final int idx = i;
                TextView tv = new TextView(context);
                tv.setText(labels.get(i));
                tv.setTextSize(12.5f);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(theme.dp(6), theme.dp(8), theme.dp(6), theme.dp(8));
                tv.setOnClickListener(v -> select(idx, true, true));
                items.add(tv);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
            if (animate && thumbPos >= 0f) {
                thumbAnimator = ValueAnimator.ofFloat(thumbPos, index);
                thumbAnimator.setDuration(200L);
                thumbAnimator.setInterpolator(new DecelerateInterpolator(1.8f));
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
            int pad = getPaddingLeft();
            float innerW = getWidth() - pad * 2f;
            float innerH = getHeight() - getPaddingTop() - getPaddingBottom();
            if (innerW <= 0f || innerH <= 0f) {
                return;
            }
            float segW = innerW / items.size();
            float left = pad + segW * thumbPos;
            float r = theme.dpf(9.5f);
            thumbRect.set(left, getPaddingTop(), left + segW, getPaddingTop() + innerH);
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
                case CLOSE: {
                    strokePaint.setStrokeWidth(s * 0.125f);
                    float m = s * 0.24f;
                    canvas.drawLine(m, m, s - m, s - m, strokePaint);
                    canvas.drawLine(s - m, m, m, s - m, strokePaint);
                    break;
                }
                case CHEVRON_RIGHT: {
                    strokePaint.setStrokeWidth(s * 0.16f);
                    path.reset();
                    path.moveTo(s * 0.34f, s * 0.16f);
                    path.lineTo(s * 0.68f, s * 0.50f);
                    path.lineTo(s * 0.34f, s * 0.84f);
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
            }

            canvas.restore();
        }
    }
}
