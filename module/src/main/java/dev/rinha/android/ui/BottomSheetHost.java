package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.DownloadQualityPreset;
import java.util.ArrayList;
import java.util.List;

/**
 * Adaptive modal sheet host supporting compact bottom sheets and regular-width centered
 * form sheets, velocity-aware swipe-to-dismiss, scroll-edge fade framing, equal-width
 * accessible action footers, and single-sheet in-place push/pop navigation.
 */
final class BottomSheetHost {
    private BottomSheetHost() {}

    static final class QualityVisual {
        final AppleMusicViews.Glyph glyph;
        final int bg;
        final int fg;
        final String specTag;

        QualityVisual(AppleMusicViews.Glyph glyph, int bg, int fg, String specTag) {
            this.glyph = glyph;
            this.bg = bg;
            this.fg = fg;
            this.specTag = specTag;
        }
    }

    /**
     * Multi-level in-sheet navigation stack so secondary screens (such as About, MIT License,
     * Lyrics Reader, or Default Quality Picker) present inside a single modal sheet without
     * stacking dialogs.
     */
    static final class SheetNavigationHost extends FrameLayout {
        private static final class PageEntry {
            final View page;
            final View insetTarget;
            final int origBottomPad;

            PageEntry(View page, View insetTarget, int origBottomPad) {
                this.page = page;
                this.insetTarget = insetTarget;
                this.origBottomPad = origBottomPad;
            }
        }

        private final AppleMusicTheme theme;
        private final List<PageEntry> stack = new ArrayList<>();
        private int cachedNavBottomInset;

        SheetNavigationHost(Context context, AppleMusicTheme theme, View rootPage) {
            super(context);
            this.theme = theme;
            stack.add(new PageEntry(rootPage, null, 0));
            addView(rootPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        void setNavBottomInset(int navBottomInset) {
            this.cachedNavBottomInset = navBottomInset;
            for (int i = 1; i < stack.size(); i++) {
                PageEntry entry = stack.get(i);
                if (entry.insetTarget != null) {
                    entry.insetTarget.setPadding(
                        entry.insetTarget.getPaddingLeft(),
                        entry.insetTarget.getPaddingTop(),
                        entry.insetTarget.getPaddingRight(),
                        entry.origBottomPad + navBottomInset
                    );
                }
            }
        }

        boolean isShowingPushedPage() {
            return stack.size() > 1;
        }

        void push(View page) {
            push(page, null);
        }

        void push(View page, View bottomInsetTarget) {
            if (page == null) {
                return;
            }
            final PageEntry previous = stack.get(stack.size() - 1);
            int origBottom = 0;
            if (bottomInsetTarget != null) {
                origBottom = bottomInsetTarget.getPaddingBottom();
                bottomInsetTarget.setPadding(
                    bottomInsetTarget.getPaddingLeft(),
                    bottomInsetTarget.getPaddingTop(),
                    bottomInsetTarget.getPaddingRight(),
                    origBottom + cachedNavBottomInset
                );
            }
            PageEntry next = new PageEntry(page, bottomInsetTarget, origBottom);
            stack.add(next);
            addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ));

            if (theme.reduceMotion) {
                previous.page.setVisibility(View.INVISIBLE);
                page.setAlpha(0f);
                page.animate().alpha(1f).setDuration(110L).start();
                return;
            }
            float dx = Math.max(getWidth() * 0.14f, theme.dpf(36f));
            page.setTranslationX(dx);
            page.setAlpha(0f);
            page.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(210L)
                .setInterpolator(new DecelerateInterpolator(2.2f))
                .start();
            previous.page.animate()
                .alpha(0f)
                .setDuration(140L)
                .withEndAction(() -> {
                    if (stack.size() > 1 && stack.get(stack.size() - 1) == next) {
                        previous.page.setVisibility(View.INVISIBLE);
                    }
                })
                .start();
        }

        boolean pop() {
            if (stack.size() <= 1) {
                return false;
            }
            final PageEntry exiting = stack.remove(stack.size() - 1);
            final PageEntry revealed = stack.get(stack.size() - 1);
            revealed.page.setVisibility(View.VISIBLE);
            revealed.page.setAlpha(1f);

            if (theme.reduceMotion) {
                removeView(exiting.page);
                return true;
            }
            float dx = Math.max(getWidth() * 0.14f, theme.dpf(36f));
            exiting.page.animate()
                .translationX(dx)
                .alpha(0f)
                .setDuration(180L)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .withEndAction(() -> removeView(exiting.page))
                .start();
            return true;
        }

        void bindBackKey(Dialog dialog) {
            dialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
                @Override
                public boolean onKey(DialogInterface d, int keyCode, KeyEvent event) {
                    if (keyCode == KeyEvent.KEYCODE_BACK
                        && event.getAction() == KeyEvent.ACTION_UP
                        && isShowingPushedPage()) {
                        pop();
                        return true;
                    }
                    return false;
                }
            });
        }
    }

    static boolean isActivityValid(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    static Dialog createSheetDialog(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }

    static LinearLayout createSheetRoot(Activity activity, AppleMusicTheme t) {
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(AppleMusicViews.sheetBackground(t, t.isRegularWidth));
        sheet.setClipToOutline(true);
        return sheet;
    }

    static ScrollView makeSheetScrollView(Context context) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        return scroll;
    }

    /**
     * Wraps a {@link ScrollView} inside a container with subtle top & bottom scroll-edge
     * fades so scrolling content transitions cleanly beneath sticky headers and footers.
     */
    static FrameLayout wrapWithScrollEdgeFades(
        Context context,
        ScrollView scroll,
        int surfaceColor,
        boolean topFade,
        boolean bottomFade,
        AppleMusicTheme t
    ) {
        FrameLayout frame = new FrameLayout(context);
        frame.addView(scroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        if (topFade) {
            View fadeTop = AppleMusicViews.makeScrollEdgeFade(context, surfaceColor, true, t);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                fadeTop.getLayoutParams().height
            );
            lp.gravity = Gravity.TOP;
            frame.addView(fadeTop, lp);
        }
        if (bottomFade) {
            View fadeBot = AppleMusicViews.makeScrollEdgeFade(context, surfaceColor, false, t);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                fadeBot.getLayoutParams().height
            );
            lp.gravity = Gravity.BOTTOM;
            frame.addView(fadeBot, lp);
        }
        return frame;
    }

    /**
     * Equal-width action footer enforcing Apple HIG button sizing discipline (style, not
     * size, signals hierarchy). Automatically stacks vertically under accessibility font
     * scales so long localized labels never clip.
     */
    static LinearLayout makeActionFooter(
        Context context,
        View secondaryButton,
        View primaryButton,
        AppleMusicTheme t
    ) {
        LinearLayout footer = new LinearLayout(context);
        boolean stacked = t.isAccessibilityFontScale && secondaryButton != null && primaryButton != null;
        footer.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(t.sheetBg);
        footer.setPadding(t.dp(16), t.dp(10), t.dp(16), t.dp(18));

        if (secondaryButton != null && primaryButton != null) {
            if (stacked) {
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                pLp.bottomMargin = t.dp(8);
                footer.addView(primaryButton, pLp);
                footer.addView(secondaryButton, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ));
            } else {
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lLp.rightMargin = t.dp(10);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                footer.addView(secondaryButton, lLp);
                footer.addView(primaryButton, rLp);
            }
        } else if (primaryButton != null) {
            footer.addView(primaryButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        } else if (secondaryButton != null) {
            footer.addView(secondaryButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }
        return footer;
    }

    static QualityVisual qualityVisualOf(DownloadQualityPreset preset, AppleMusicTheme t) {
        if (preset == DownloadQualityPreset.DOLBY_ATMOS) {
            return new QualityVisual(AppleMusicViews.Glyph.ATMOS, t.blueSoftBg, t.blueAccent, "E-AC-3");
        }
        if (preset == DownloadQualityPreset.HI_RES_LOSSLESS) {
            return new QualityVisual(AppleMusicViews.Glyph.HIRES, t.hiResSoftBg, t.hiResAccent, "24/192");
        }
        if (preset == DownloadQualityPreset.LOSSLESS) {
            return new QualityVisual(AppleMusicViews.Glyph.LOSSLESS, t.accentSoftBg, t.accentInk, "24/48");
        }
        if (preset == DownloadQualityPreset.FOLLOW_APP) {
            return new QualityVisual(AppleMusicViews.Glyph.SLIDERS, t.fillTertiary, t.labelPrimary, "AUTO");
        }
        if (preset == DownloadQualityPreset.HIGH_EFFICIENCY) {
            return new QualityVisual(AppleMusicViews.Glyph.AAC, t.fillTertiary, t.labelSecondary, "64k");
        }
        return new QualityVisual(AppleMusicViews.Glyph.AAC, t.fillTertiary, t.labelSecondary, "256k");
    }

    static int formatAccentColor(AudioFormatInfo fmt, AppleMusicTheme t) {
        if (fmt == null) {
            return t.accentInk;
        }
        switch (fmt.category) {
            case AudioFormatInfo.CATEGORY_ATMOS:
            case AudioFormatInfo.CATEGORY_DOLBY:
                return t.blueAccent;
            case AudioFormatInfo.CATEGORY_HIRES_ALAC:
                return t.hiResAccent;
            case AudioFormatInfo.CATEGORY_ALAC:
                return t.accentInk;
            default:
                return t.labelSecondary;
        }
    }

    static int formatSoftBg(AudioFormatInfo fmt, AppleMusicTheme t) {
        if (fmt == null) {
            return t.accentSoftBg;
        }
        switch (fmt.category) {
            case AudioFormatInfo.CATEGORY_ATMOS:
            case AudioFormatInfo.CATEGORY_DOLBY:
                return t.blueSoftBg;
            case AudioFormatInfo.CATEGORY_HIRES_ALAC:
                return t.hiResSoftBg;
            case AudioFormatInfo.CATEGORY_ALAC:
                return t.accentSoftBg;
            default:
                return t.fillTertiary;
        }
    }

    static void copyPathToClipboard(Activity activity, String path, ExportCoordinator coordinator) {
        try {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("rinha_export_path", path));
                coordinator.postUserFeedback(RinhaStrings.pathCopied());
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Attaches velocity-aware swipe-down-to-dismiss touch tracking to a drag handle or header view,
     * preserving click events for accessibility tap-to-dismiss alternatives.
     */
    static void attachSwipeToDismiss(View dragHandle, View sheetRoot, Dialog dialog, AppleMusicTheme t) {
        if (dragHandle == null || sheetRoot == null || dialog == null) {
            return;
        }
        final int touchSlop = ViewConfiguration.get(dragHandle.getContext()).getScaledTouchSlop();
        final float dismissMinPx = t.dpf(84f);
        final float minFlingVel = t.dpf(640f);
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private float startRawY;
            private boolean dragging;
            private VelocityTracker velocity;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startRawY = event.getRawY();
                        dragging = false;
                        recycleVelocity();
                        velocity = VelocityTracker.obtain();
                        velocity.addMovement(event);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (velocity != null) {
                            velocity.addMovement(event);
                        }
                        float dy = event.getRawY() - startRawY;
                        if (!dragging && Math.abs(dy) > touchSlop) {
                            dragging = true;
                        }
                        if (dragging) {
                            float translation = dy >= 0f ? dy : (dy * 0.12f);
                            sheetRoot.setTranslationY(translation);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float dy = event.getRawY() - startRawY;
                        float vy = 0f;
                        if (velocity != null) {
                            velocity.addMovement(event);
                            velocity.computeCurrentVelocity(1000);
                            vy = velocity.getYVelocity();
                        }
                        recycleVelocity();
                        if (!dragging) {
                            if (event.getActionMasked() == MotionEvent.ACTION_UP && v.isClickable()) {
                                v.performClick();
                            }
                            return true;
                        }
                        float threshold = Math.min(sheetRoot.getHeight() * 0.24f, dismissMinPx);
                        boolean fastFlick = dy > t.dpf(28f) && vy > minFlingVel;
                        if (dy > Math.max(t.dpf(48f), threshold) || fastFlick) {
                            dismissAnimated(sheetRoot, dialog, t);
                        } else {
                            if (t.reduceMotion) {
                                sheetRoot.setTranslationY(0f);
                            } else {
                                sheetRoot.animate()
                                    .translationY(0f)
                                    .setDuration(180L)
                                    .setInterpolator(new DecelerateInterpolator(2.2f))
                                    .start();
                            }
                        }
                        dragging = false;
                        return true;
                    }
                    default:
                        return false;
                }
            }

            private void recycleVelocity() {
                if (velocity != null) {
                    velocity.recycle();
                    velocity = null;
                }
            }
        });
    }

    static void dismissAnimated(View sheetRoot, Dialog dialog) {
        AppleMusicTheme t = sheetRoot != null ? AppleMusicTheme.of(sheetRoot.getContext(), false) : null;
        dismissAnimated(sheetRoot, dialog, t);
    }

    static void dismissAnimated(View sheetRoot, Dialog dialog, AppleMusicTheme t) {
        if (sheetRoot == null || (t != null && t.reduceMotion)) {
            try {
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
            } catch (Throwable ignored) {
            }
            return;
        }
        float targetY = Math.max(sheetRoot.getHeight(), 220f);
        sheetRoot.animate()
            .translationY(targetY)
            .alpha(0.25f)
            .setDuration(165L)
            .setInterpolator(new DecelerateInterpolator(1.7f))
            .withEndAction(() -> {
                try {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                } catch (Throwable ignored) {
                }
            })
            .start();
    }

    static void showBottomSheetDialog(
        Activity activity,
        Dialog dialog,
        View sheetRoot,
        View bottomInsetTarget,
        boolean capMaxHeight
    ) {
        showBottomSheetDialog(activity, dialog, sheetRoot, bottomInsetTarget, capMaxHeight, true);
    }

    static void showBottomSheetDialog(
        Activity activity,
        Dialog dialog,
        View sheetRoot,
        View bottomInsetTarget,
        boolean capMaxHeight,
        boolean animateSlideUp
    ) {
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        float heightFrac = t.isRegularWidth ? 0.85f : 0.90f;
        int maxSheetHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * heightFrac);
        int maxSheetWidth = t.isRegularWidth ? t.dp(AppleMusicTheme.MAX_SHEET_WIDTH_DP) : 0;

        View contentView = new AdaptiveSheetContainer(
            activity,
            capMaxHeight ? maxSheetHeight : 0,
            maxSheetWidth,
            t.isRegularWidth ? t.dp(16) : 0,
            sheetRoot
        );

        dialog.setContentView(
            contentView,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = t.dark ? 0.62f : 0.44f;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if (!animateSlideUp || t.reduceMotion) {
                window.setWindowAnimations(0);
            }
        }

        final SheetNavigationHost navHost = findNavigationHost(sheetRoot);
        if (bottomInsetTarget != null || navHost != null) {
            final int origLeft = bottomInsetTarget != null ? bottomInsetTarget.getPaddingLeft() : 0;
            final int origTop = bottomInsetTarget != null ? bottomInsetTarget.getPaddingTop() : 0;
            final int origRight = bottomInsetTarget != null ? bottomInsetTarget.getPaddingRight() : 0;
            final int origBottom = bottomInsetTarget != null ? bottomInsetTarget.getPaddingBottom() : 0;
            contentView.setOnApplyWindowInsetsListener((v, insets) -> {
                int navBottom = Build.VERSION.SDK_INT >= 30
                    ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                    : insets.getSystemWindowInsetBottom();
                if (bottomInsetTarget != null) {
                    bottomInsetTarget.setPadding(origLeft, origTop, origRight, origBottom + navBottom);
                }
                if (navHost != null) {
                    navHost.setNavBottomInset(navBottom);
                }
                return insets;
            });
        }

        dialog.show();

        if (t.reduceMotion) {
            sheetRoot.setAlpha(0f);
            sheetRoot.animate().alpha(1f).setDuration(90L).start();
        } else if (animateSlideUp) {
            float slidePx = t.dpf(40f);
            sheetRoot.setTranslationY(slidePx);
            sheetRoot.setAlpha(0f);
            sheetRoot.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(new DecelerateInterpolator(2.2f))
                .start();
        } else {
            sheetRoot.setAlpha(0.88f);
            sheetRoot.animate()
                .alpha(1f)
                .setDuration(110L)
                .start();
        }
    }

    private static SheetNavigationHost findNavigationHost(View root) {
        if (root instanceof SheetNavigationHost) {
            return (SheetNavigationHost) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                SheetNavigationHost found = findNavigationHost(vg.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Constrains sheet height on all widths and centers the sheet cleanly as a floating
     * form-sheet on regular-width displays (tablets, foldables, landscape).
     */
    private static final class AdaptiveSheetContainer extends FrameLayout {
        private final int maxHeightPx;
        private final int maxWidthPx;

        AdaptiveSheetContainer(Context context, int maxHeightPx, int maxWidthPx, int bottomMarginPx, View child) {
            super(context);
            this.maxHeightPx = maxHeightPx;
            this.maxWidthPx = maxWidthPx;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.bottomMargin = bottomMarginPx;
            addView(child, lp);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int wSpec = widthMeasureSpec;
            if (maxWidthPx > 0) {
                int availW = MeasureSpec.getSize(widthMeasureSpec);
                int clampedW = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? maxWidthPx
                    : Math.min(availW, maxWidthPx);
                wSpec = MeasureSpec.makeMeasureSpec(clampedW, MeasureSpec.EXACTLY);
            }
            int hSpec = heightMeasureSpec;
            if (maxHeightPx > 0) {
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int capped = (mode == MeasureSpec.UNSPECIFIED)
                    ? maxHeightPx
                    : Math.min(size, maxHeightPx);
                hSpec = MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST);
            }
            super.onMeasure(wSpec, hSpec);
        }
    }
}
