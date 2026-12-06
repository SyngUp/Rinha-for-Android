package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.TrackEntry;
import java.io.File;
import java.util.Collections;

/**
 * Album-art-forward Track Mastering Inspector (with in-sheet Lyrics Reader navigation
 * so sheets never stack), standalone Lyrics Preview, and destructive Overwrite Confirmation.
 */
final class TrackSheets {
    private TrackSheets() {}

    static void showTrackDetail(
        Activity activity,
        TrackEntry track,
        ExportCoordinator coordinator
    ) {
        if (!BottomSheetHost.isActivityValid(activity) || track == null) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);

        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);

        LinearLayout detailPage = new LinearLayout(activity);
        detailPage.setOrientation(LinearLayout.VERTICAL);

        View grabber = AppleMusicViews.addDragGrabber(activity, detailPage, t, dismissSheet);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Header: 72dp Artwork + Title + Artist/Album + Metadata Caption + 44dp Close
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(t.dp(20), t.dp(2), t.dp(12), t.dp(14));

        if (!track.metadata.coverPath.isEmpty()) {
            Bitmap bmp = decodeThumbnail(track.metadata.coverPath, t.dp(80));
            if (bmp != null) {
                FrameLayout coverFrame = new FrameLayout(activity);
                coverFrame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                coverFrame.setBackground(AppleMusicViews.strokedRoundedRect(
                    t.sheetCardBg, t.artworkStroke, t.hairlinePx(), t.dpf(14)
                ));
                coverFrame.setClipToOutline(true);

                ImageView cover = new ImageView(activity);
                cover.setImageBitmap(bmp);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                coverFrame.addView(cover, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));

                LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(t.dp(72), t.dp(72));
                imgLp.rightMargin = t.dp(14);
                headerRow.addView(coverFrame, imgLp);
            }
        }

        LinearLayout metaCol = new LinearLayout(activity);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = AppleMusicViews.makeText(
            activity, track.shortTitle(), AppleMusicTheme.TYPE_SUBTITLE, t.labelPrimary, true
        );
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        metaCol.addView(nameTv);

        String artistAlbum = joinNonEmpty(" · ", track.metadata.artist, track.metadata.album);
        if (!artistAlbum.isEmpty()) {
            TextView aaTv = AppleMusicViews.makeText(
                activity, artistAlbum, AppleMusicTheme.TYPE_SUBHEAD, t.labelSecondary, false
            );
            aaTv.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
            aaTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams aaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            aaLp.topMargin = t.dp(2);
            metaCol.addView(aaTv, aaLp);
        }

        StringBuilder extraTags = new StringBuilder();
        if (track.metadata.year > 0) {
            extraTags.append(track.metadata.year);
        }
        if (!track.metadata.genre.isEmpty()) {
            if (extraTags.length() > 0) extraTags.append(" · ");
            extraTags.append(track.metadata.genre);
        }
        String discTrack = track.metadata.formatDiscTrack();
        if (!discTrack.isEmpty()) {
            if (extraTags.length() > 0) extraTags.append(" · ");
            extraTags.append(discTrack);
        }
        if (extraTags.length() > 0) {
            TextView extraTv = AppleMusicViews.makeText(
                activity, extraTags.toString(), AppleMusicTheme.TYPE_CAPTION, t.labelSecondary, false
            );
            extraTv.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
            extraTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            eLp.topMargin = t.dp(3);
            metaCol.addView(extraTv, eLp);
        }

        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mcLp.rightMargin = t.dp(8);
        headerRow.addView(metaCol, mcLp);
        headerRow.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            RinhaStrings.close(),
            t,
            v -> dismissSheet.run()
        ));
        BottomSheetHost.attachSwipeToDismiss(headerRow, sheet, dialog, t);
        detailPage.addView(headerRow);

        // Scrollable Inspector Card Body
        ScrollView detailScroll = BottomSheetHost.makeSheetScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(4), t.dp(16), t.dp(14));

        File outputFile = coordinator.resolveOutputFile(track);
        long exportedSize = coordinator.getExportedFileSize(track);
        boolean exported = exportedSize > 0;

        LinearLayout infoCard = AppleMusicViews.makeSheetGroupCard(activity, t);

        // Row 1: Technical Mastering Spec + Accessible Export Status Badge
        LinearLayout specRow = new LinearLayout(activity);
        specRow.setOrientation(t.isAccessibilityFontScale ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        specRow.setGravity(t.isAccessibilityFontScale ? Gravity.START : Gravity.CENTER_VERTICAL);
        specRow.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));

        LinearLayout specCol = new LinearLayout(activity);
        specCol.setOrientation(LinearLayout.VERTICAL);

        String formatBadge = track.audioFormat != null ? track.audioFormat.compactBadge() : track.qualityLabel();
        int badgeFg = BottomSheetHost.formatAccentColor(track.audioFormat, t);
        int badgeBg = BottomSheetHost.formatSoftBg(track.audioFormat, t);
        LinearLayout specHeaderLine = new LinearLayout(activity);
        specHeaderLine.setOrientation(LinearLayout.HORIZONTAL);
        specHeaderLine.setGravity(Gravity.CENTER_VERTICAL);
        specHeaderLine.addView(AppleMusicViews.makeSpecTag(activity, formatBadge, badgeBg, badgeFg, t));
        specCol.addView(specHeaderLine, AppleMusicViews.matchWrap(t.dp(6)));

        String fullSpec = track.audioFormat != null ? track.audioFormat.detailLabel() : track.qualityLabel();
        TextView specVal = AppleMusicViews.makeMediumText(activity, fullSpec, AppleMusicTheme.TYPE_SUBHEAD, t.labelPrimary);
        specCol.addView(specVal);

        if (t.isAccessibilityFontScale) {
            specRow.addView(specCol, AppleMusicViews.matchWrap(t.dp(8)));
        } else {
            LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            scLp.rightMargin = t.dp(10);
            specRow.addView(specCol, scLp);
        }

        if (exported) {
            specRow.addView(AppleMusicViews.makeStatusBadge(
                activity, AppleMusicViews.Glyph.CHECK, RinhaStrings.metricExported(), t.greenSoftBg, t.greenFg, t
            ));
        } else if (!track.formatFileSize().isEmpty()) {
            specRow.addView(AppleMusicViews.makeCapsuleBadge(
                activity, track.formatFileSize(), t.fillQuaternary, t.labelSecondary, t
            ));
        }
        infoCard.addView(specRow);

        // Row 2: Output Path (Tap to copy with instant inline confirmation)
        AppleMusicViews.addHairlineDivider(activity, infoCard, t, 16);
        LinearLayout pathRow = new LinearLayout(activity);
        pathRow.setOrientation(LinearLayout.VERTICAL);
        pathRow.setMinimumHeight(t.dp(56));
        pathRow.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        pathRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        pathRow.setClickable(true);
        pathRow.setFocusable(true);
        AppleMusicViews.attachRoleDelegate(pathRow, Button.class.getName(), null);

        LinearLayout pathTop = new LinearLayout(activity);
        pathTop.setOrientation(LinearLayout.HORIZONTAL);
        pathTop.setGravity(Gravity.CENTER_VERTICAL);
        pathTop.addView(
            AppleMusicViews.makeSemiboldText(
                activity,
                exported ? RinhaStrings.trackExportedFileLabel() : RinhaStrings.trackTargetPathLabel(),
                AppleMusicTheme.TYPE_CAPTION,
                t.labelSecondary
            ),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        TextView copyHintTv = AppleMusicViews.makeSemiboldText(
            activity, RinhaStrings.copyPath(), AppleMusicTheme.TYPE_CAPTION, t.accentInk
        );
        pathTop.addView(copyHintTv);
        pathRow.addView(pathTop, AppleMusicViews.matchWrap(t.dp(5)));

        TextView pathVal = AppleMusicViews.makeText(
            activity, outputFile.getAbsolutePath(), AppleMusicTheme.TYPE_FOOTNOTE, t.labelPrimary, false
        );
        pathVal.setTypeface(Typeface.MONOSPACE);
        pathVal.setLineSpacing(t.dpf(2f), 1.0f);
        pathRow.addView(pathVal, AppleMusicViews.matchWrap(t.dp(5)));

        String sizeDetail = exported
            ? RinhaStrings.trackExportedDetail(exportedSize / (1024.0 * 1024.0))
            : RinhaStrings.trackSourceSize(track.formatFileSize());
        pathRow.addView(AppleMusicViews.makeText(activity, sizeDetail, AppleMusicTheme.TYPE_CAPTION, t.labelSecondary, false));

        Runnable triggerCopyPath = () -> {
            BottomSheetHost.copyPathToClipboard(activity, outputFile.getAbsolutePath(), coordinator);
            copyHintTv.setText(RinhaStrings.copiedInline());
            copyHintTv.setTextColor(t.greenFg);
            copyHintTv.postDelayed(() -> {
                if (dialog.isShowing()) {
                    copyHintTv.setText(RinhaStrings.copyPath());
                    copyHintTv.setTextColor(t.accentInk);
                }
            }, 1800L);
        };
        pathRow.setOnClickListener(v -> triggerCopyPath.run());
        infoCard.addView(pathRow);

        // Row 3: Offline Lyrics Status & In-Sheet Lyrics Reader Drill-Down
        AppleMusicViews.addHairlineDivider(activity, infoCard, t, 16);
        LinearLayout lyricsRow = new LinearLayout(activity);
        lyricsRow.setOrientation(LinearLayout.HORIZONTAL);
        lyricsRow.setGravity(Gravity.CENTER_VERTICAL);
        lyricsRow.setMinimumHeight(t.dp(56));
        lyricsRow.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));

        LinearLayout lyricsInfoCol = new LinearLayout(activity);
        lyricsInfoCol.setOrientation(LinearLayout.VERTICAL);
        lyricsInfoCol.addView(AppleMusicViews.makeSemiboldText(
            activity,
            RinhaStrings.trackLyricsHeader(coordinator.getConfigStore().lyricsSummary()),
            AppleMusicTheme.TYPE_CAPTION,
            t.labelSecondary
        ));
        String initialLyricsStatus = track.metadata.hasLocalLyrics()
            ? RinhaStrings.trackLyricsDecrypting()
            : RinhaStrings.trackNoCachedLyrics();
        TextView lyricsStatusText = AppleMusicViews.makeMediumText(
            activity, initialLyricsStatus, AppleMusicTheme.TYPE_SUBHEAD, t.labelPrimary
        );
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lsLp.topMargin = t.dp(2);
        lyricsInfoCol.addView(lyricsStatusText, lsLp);

        LinearLayout previewAffordance = new LinearLayout(activity);
        previewAffordance.setOrientation(LinearLayout.HORIZONTAL);
        previewAffordance.setGravity(Gravity.CENTER_VERTICAL);
        previewAffordance.setVisibility(View.GONE);
        TextView previewLbl = AppleMusicViews.makeSemiboldText(
            activity, RinhaStrings.chipPreviewLyrics(), AppleMusicTheme.TYPE_SUBHEAD, t.accentInk
        );
        LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        plLp.rightMargin = t.dp(6);
        previewAffordance.addView(previewLbl, plLp);
        int chevPx = t.scaledIconDp(12.5f);
        previewAffordance.addView(
            new AppleMusicViews.GlyphView(activity, AppleMusicViews.Glyph.CHEVRON_RIGHT, t.accentInk),
            new LinearLayout.LayoutParams(chevPx, chevPx)
        );

        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lcLp.rightMargin = t.dp(10);
        lyricsRow.addView(lyricsInfoCol, lcLp);
        lyricsRow.addView(previewAffordance);
        infoCard.addView(lyricsRow);

        body.addView(infoCard);
        detailScroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        FrameLayout scrollFrame = BottomSheetHost.wrapWithScrollEdgeFades(activity, detailScroll, t.sheetBg, true, true, t);
        detailPage.addView(scrollFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Equal-Width Action Footer
        TextView copyBtn = AppleMusicViews.makeSecondaryButton(activity, RinhaStrings.copyPath(), t);
        copyBtn.setOnClickListener(v -> triggerCopyPath.run());

        TextView exportBtn = AppleMusicViews.makePrimaryButton(
            activity,
            exported ? RinhaStrings.buttonReExportOverwrite() : RinhaStrings.buttonExportNow(),
            t
        );
        exportBtn.setOnClickListener(v -> {
            dialog.dismiss();
            coordinator.exportTracksAsync(
                Collections.singletonList(track),
                track.shortTitle(),
                exported,
                null
            );
        });

        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, copyBtn, exportBtn, t);
        detailPage.addView(footer);

        // Single-sheet navigation host so Lyrics Reader pushes in-place with a real Back button
        BottomSheetHost.SheetNavigationHost navHost = new BottomSheetHost.SheetNavigationHost(activity, t, detailPage);
        navHost.bindBackKey(dialog);
        sheet.addView(navHost, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        if (track.metadata.hasLocalLyrics()) {
            coordinator.resolveLyricsAsync(track, resolved -> {
                if (!dialog.isShowing() || !BottomSheetHost.isActivityValid(activity)) {
                    return;
                }
                lyricsStatusText.setText(resolved.statusLabel);
                if (resolved.hasSourceLyrics() && !resolved.formattedText.isEmpty()) {
                    previewAffordance.setVisibility(View.VISIBLE);
                    lyricsRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
                    lyricsRow.setClickable(true);
                    lyricsRow.setFocusable(true);
                    AppleMusicViews.attachRoleDelegate(lyricsRow, Button.class.getName(), null);
                    lyricsRow.setOnClickListener(v -> {
                        LinearLayout lyricsPage = buildLyricsReaderView(
                            activity,
                            sheet,
                            dialog,
                            track.shortTitle(),
                            resolved.statusLabel,
                            resolved.formattedText,
                            coordinator,
                            t,
                            navHost::pop,
                            dismissSheet
                        );
                        View lyricsFooter = lyricsPage.getChildAt(lyricsPage.getChildCount() - 1);
                        navHost.push(lyricsPage, lyricsFooter);
                    });
                }
            });
        }

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, true);
    }

    static void showLyricsPreview(
        Activity activity,
        String trackTitle,
        String lyricsStatus,
        String lyricsContent,
        ExportCoordinator coordinator
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);
        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);

        LinearLayout lyricsView = buildLyricsReaderView(
            activity, sheet, dialog, trackTitle, lyricsStatus, lyricsContent, coordinator, t, null, dismissSheet
        );
        sheet.addView(lyricsView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        View footer = lyricsView.getChildAt(lyricsView.getChildCount() - 1);
        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, true);
    }

    private static LinearLayout buildLyricsReaderView(
        Activity activity,
        View sheetRoot,
        Dialog dialog,
        String trackTitle,
        String lyricsStatus,
        String lyricsContent,
        ExportCoordinator coordinator,
        AppleMusicTheme t,
        Runnable onBack,
        Runnable onClose
    ) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.sheetBg);

        View grabber = AppleMusicViews.addDragGrabber(activity, page, t, onClose);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheetRoot, dialog, t);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(onBack != null ? t.dp(12) : t.dp(20), t.dp(0), t.dp(12), t.dp(10));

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

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = AppleMusicViews.makeText(
            activity,
            (trackTitle == null || trackTitle.isEmpty()) ? RinhaStrings.lyricsPreviewDefaultTitle() : trackTitle,
            AppleMusicTheme.TYPE_SUBTITLE,
            t.labelPrimary,
            true
        );
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleTv);
        TextView subTv = AppleMusicViews.makeText(
            activity,
            (lyricsStatus == null ? "" : lyricsStatus) + " · " + coordinator.getConfigStore().lyricsSummary(),
            AppleMusicTheme.TYPE_CAPTION,
            t.labelSecondary,
            false
        );
        subTv.setMaxLines(t.isAccessibilityFontScale ? 2 : 1);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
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

        ScrollView lyricsScroll = BottomSheetHost.makeSheetScrollView(activity);
        lyricsScroll.setBackground(AppleMusicViews.strokedRoundedRect(
            t.sheetCardBg, t.cardStroke, t.hairlinePx(), t.dpf(20)
        ));
        lyricsScroll.setPadding(t.dp(16), t.dp(16), t.dp(16), t.dp(16));
        TextView bodyView = AppleMusicViews.makeText(
            activity,
            lyricsContent == null ? "" : lyricsContent,
            AppleMusicTheme.TYPE_FOOTNOTE,
            t.labelPrimary,
            false
        );
        bodyView.setTypeface(Typeface.MONOSPACE);
        bodyView.setTextIsSelectable(true);
        bodyView.setLineSpacing(t.dpf(5f), 1.0f);
        lyricsScroll.addView(
            bodyView,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        int maxHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.54f);
        bodyWrap.addView(lyricsScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.max(t.dp(220), maxHeight)
        ));
        page.addView(bodyWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView leftBtn = AppleMusicViews.makeSecondaryButton(
            activity, onBack != null ? RinhaStrings.back() : RinhaStrings.close(), t
        );
        leftBtn.setOnClickListener(v -> {
            if (onBack != null) {
                onBack.run();
            } else {
                onClose.run();
            }
        });

        TextView copyBtn = AppleMusicViews.makePrimaryButton(activity, RinhaStrings.copyLyrics(), t);
        copyBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("rinha_lyrics", lyricsContent));
                    coordinator.postUserFeedback(RinhaStrings.lyricsCopied());
                    copyBtn.setText(RinhaStrings.copiedInline());
                    copyBtn.postDelayed(() -> {
                        if (dialog.isShowing()) {
                            copyBtn.setText(RinhaStrings.copyLyrics());
                        }
                    }, 1800L);
                }
            } catch (Throwable ignored) {
            }
        });

        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, leftBtn, copyBtn, t);
        page.addView(footer);
        return page;
    }

    /**
     * Destructive confirmation sheet using system destructive red for Overwrite
     * and equal-sized buttons per Apple HIG Buttons › Role & Style.
     */
    static void showAlreadyExportedConfirm(
        Activity activity,
        String scopeLabel,
        int trackCount,
        String outputDirLabel,
        Runnable onConfirmOverwrite
    ) {
        if (!BottomSheetHost.isActivityValid(activity)) {
            return;
        }
        AppleMusicTheme t = AppleMusicTheme.of(activity, false);
        Dialog dialog = BottomSheetHost.createSheetDialog(activity);

        LinearLayout sheet = BottomSheetHost.createSheetRoot(activity, t);
        Runnable dismissSheet = () -> BottomSheetHost.dismissAnimated(sheet, dialog, t);
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t, dismissSheet);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(22), t.dp(4), t.dp(22), t.dp(18));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        View icon = AppleMusicViews.makeIconPlatter(
            activity, AppleMusicViews.Glyph.WARNING, t.destructiveSoftBg, t.destructiveInk, 40, 20, 12, t
        );
        LinearLayout.LayoutParams iLp = (LinearLayout.LayoutParams) icon.getLayoutParams();
        iLp.rightMargin = t.dp(12);
        topRow.addView(icon, iLp);
        topRow.addView(
            AppleMusicViews.makeText(
                activity, RinhaStrings.confirmAlreadyExportedTitle(), AppleMusicTheme.TYPE_TITLE, t.labelPrimary, true
            ),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        body.addView(topRow, AppleMusicViews.matchWrap(t.dp(12)));

        TextView msg = AppleMusicViews.makeText(
            activity,
            RinhaStrings.confirmAlreadyExportedMessage(scopeLabel, trackCount, outputDirLabel),
            AppleMusicTheme.TYPE_CALLOUT,
            t.labelSecondary,
            false
        );
        msg.setLineSpacing(t.dpf(3.5f), 1.0f);
        body.addView(msg);
        sheet.addView(body);

        TextView cancelBtn = AppleMusicViews.makeSecondaryButton(activity, RinhaStrings.cancel(), t);
        cancelBtn.setOnClickListener(v -> dismissSheet.run());

        TextView overwriteBtn = AppleMusicViews.makeDestructiveButton(
            activity, RinhaStrings.buttonOverwriteReExport(trackCount), t
        );
        overwriteBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (onConfirmOverwrite != null) {
                onConfirmOverwrite.run();
            }
        });

        LinearLayout footer = BottomSheetHost.makeActionFooter(activity, cancelBtn, overwriteBtn, t);
        sheet.addView(footer);

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, false);
    }

    private static Bitmap decodeThumbnail(String path, int targetPx) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int sample = 1;
            int maxDim = Math.max(opts.outWidth, opts.outHeight);
            while (maxDim / sample > targetPx * 2) {
                sample *= 2;
            }
            BitmapFactory.Options real = new BitmapFactory.Options();
            real.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, real);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String joinNonEmpty(String sep, String a, String b) {
        boolean hasA = a != null && !a.isEmpty();
        boolean hasB = b != null && !b.isEmpty();
        if (hasA && hasB) {
            return a + sep + b;
        }
        return hasA ? a : (hasB ? b : "");
    }
}
