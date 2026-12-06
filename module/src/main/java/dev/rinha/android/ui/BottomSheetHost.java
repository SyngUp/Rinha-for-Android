package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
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
import android.widget.TextView;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.DownloadQualityPreset;

/**
 * Shared modal bottom-sheet chrome, interactive drag-to-dismiss gesture support,
 * edge-to-edge gesture navigation insets, and reusable format styling utilities.
 */
final class BottomSheetHost {
    private BottomSheetHost() {}

    static final class QualityVisual {
        final AppleMusicViews.Glyph glyph;
        final int bg;
        final int fg;

        QualityVisual(AppleMusicViews.Glyph glyph, int bg, int fg) {
            this.glyph = glyph;
            this.bg = bg;
            this.fg = fg;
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
        sheet.setBackground(AppleMusicViews.sheetBackground(t));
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

    static LinearLayout makeStickyFooterContainer(Context context, AppleMusicTheme t) {
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(18));
        return footer;
    }

    static void addStickyDivider(Context context, LinearLayout parent, AppleMusicTheme t) {
        View line = new View(context);
        line.setBackgroundColor(t.separator);
        parent.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.hairlinePx()));
    }

    static TextView makeSelectablePill(Context context, String label, AppleMusicTheme t) {
        TextView tv = AppleMusicViews.makeText(context, label, 12.5f, t.labelPrimary, false);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(t.dp(8), t.dp(9.5f), t.dp(8), t.dp(9.5f));
        tv.setClickable(true);
        return tv;
    }

    static void styleSelectablePill(TextView pill, boolean active, AppleMusicTheme t) {
        if (active) {
            pill.setBackground(AppleMusicViews.clickableRounded(t.accent, 0x33FFFFFF, t.dpf(12)));
            pill.setTextColor(Color.WHITE);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            pill.setBackground(AppleMusicViews.clickableRounded(t.fillQuaternary, t.rippleColor, t.dpf(12)));
            pill.setTextColor(t.labelPrimary);
            pill.setTypeface(Typeface.DEFAULT);
        }
    }

    static QualityVisual qualityVisualOf(DownloadQualityPreset preset, AppleMusicTheme t) {
        if (preset == DownloadQualityPreset.DOLBY_ATMOS) {
            return new QualityVisual(AppleMusicViews.Glyph.ATMOS, t.blueSoftBg, t.blueAccent);
        }
        if (preset == DownloadQualityPreset.HI_RES_LOSSLESS) {
            int fg = t.hiResAccent;
            return new QualityVisual(
                AppleMusicViews.Glyph.HIRES,
                AppleMusicTheme.withAlpha(fg, t.dark ? 0x2B : 0x1E),
                fg
            );
        }
        if (preset == DownloadQualityPreset.LOSSLESS) {
            return new QualityVisual(AppleMusicViews.Glyph.LOSSLESS, t.accentSoftBg, t.accent);
        }
        if (preset == DownloadQualityPreset.FOLLOW_APP) {
            return new QualityVisual(AppleMusicViews.Glyph.SLIDERS, t.fillTertiary, t.labelPrimary);
        }
        return new QualityVisual(AppleMusicViews.Glyph.AAC, t.fillTertiary, t.labelSecondary);
    }

    static int formatAccentColor(AudioFormatInfo fmt, AppleMusicTheme t) {
        if (fmt == null) {
            return t.accent;
        }
        switch (fmt.category) {
            case AudioFormatInfo.CATEGORY_ATMOS:
            case AudioFormatInfo.CATEGORY_DOLBY:
                return t.blueAccent;
            case AudioFormatInfo.CATEGORY_HIRES_ALAC:
                return t.hiResAccent;
            case AudioFormatInfo.CATEGORY_ALAC:
                return t.accent;
            default:
                return t.labelSecondary;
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
     * Attaches smooth swipe-down-to-dismiss touch tracking to a drag handle or header view.
     */
    static void attachSwipeToDismiss(View dragHandle, View sheetRoot, Dialog dialog, AppleMusicTheme t) {
        if (dragHandle == null || sheetRoot == null || dialog == null) {
            return;
        }
        final int touchSlop = ViewConfiguration.get(dragHandle.getContext()).getScaledTouchSlop();
        final float dismissMinPx = t.dpf(84f);
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private float startRawY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startRawY = event.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = event.getRawY() - startRawY;
                        if (!dragging && Math.abs(dy) > touchSlop) {
                            dragging = true;
                        }
                        if (dragging) {
                            float translation = dy >= 0f ? dy : (dy * 0.14f);
                            sheetRoot.setTranslationY(translation);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float dy = event.getRawY() - startRawY;
                        float threshold = Math.min(sheetRoot.getHeight() * 0.24f, dismissMinPx);
                        if (dragging && dy > Math.max(t.dpf(48f), threshold)) {
                            dismissAnimated(sheetRoot, dialog);
                        } else {
                            sheetRoot.animate()
                                .translationY(0f)
                                .setDuration(180L)
                                .setInterpolator(new DecelerateInterpolator(2.2f))
                                .start();
                        }
                        dragging = false;
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });
    }

    static void dismissAnimated(View sheetRoot, Dialog dialog) {
        if (sheetRoot == null) {
            dialog.dismiss();
            return;
        }
        float targetY = Math.max(sheetRoot.getHeight(), 220f);
        sheetRoot.animate()
            .translationY(targetY)
            .alpha(0.3f)
            .setDuration(170L)
            .setInterpolator(new DecelerateInterpolator(1.6f))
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
        int maxSheetHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.88f);
        View contentView = capMaxHeight ? new MaxHeightFrameLayout(activity, maxSheetHeight, sheetRoot) : sheetRoot;

        dialog.setContentView(
            contentView,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.56f;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if (!animateSlideUp) {
                window.setWindowAnimations(0);
            }
        }

        if (bottomInsetTarget != null) {
            final int origLeft = bottomInsetTarget.getPaddingLeft();
            final int origTop = bottomInsetTarget.getPaddingTop();
            final int origRight = bottomInsetTarget.getPaddingRight();
            final int origBottom = bottomInsetTarget.getPaddingBottom();
            sheetRoot.setOnApplyWindowInsetsListener((v, insets) -> {
                int navBottom = Build.VERSION.SDK_INT >= 30
                    ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                    : insets.getSystemWindowInsetBottom();
                bottomInsetTarget.setPadding(origLeft, origTop, origRight, origBottom + navBottom);
                return insets;
            });
        }

        dialog.show();

        if (animateSlideUp) {
            float slidePx = activity.getResources().getDisplayMetrics().density * 44f;
            sheetRoot.setTranslationY(slidePx);
            sheetRoot.setAlpha(0f);
            sheetRoot.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(230L)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();
        } else {
            sheetRoot.setAlpha(0.85f);
            sheetRoot.animate()
                .alpha(1f)
                .setDuration(120L)
                .start();
        }
    }

    private static final class MaxHeightFrameLayout extends FrameLayout {
        private final int maxHeightPx;

        MaxHeightFrameLayout(Context context, int maxHeightPx, View child) {
            super(context);
            this.maxHeightPx = maxHeightPx;
            addView(child, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            int capped = (mode == MeasureSpec.UNSPECIFIED)
                ? maxHeightPx
                : Math.min(size, maxHeightPx);
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST));
        }
    }
}
