package dev.rinha.android.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
 * Track Detail, Lyrics Preview, and Already-Exported Confirmation bottom sheets.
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
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        // Header: Rounded Artwork + Metadata + Format Badge + Close
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(t.dp(20), t.dp(4), t.dp(16), t.dp(16));

        if (!track.metadata.coverPath.isEmpty()) {
            Bitmap bmp = decodeThumbnail(track.metadata.coverPath, t.dp(76));
            if (bmp != null) {
                FrameLayout coverFrame = new FrameLayout(activity);
                coverFrame.setBackground(AppleMusicViews.strokedRoundedRect(
                    t.cardBg, t.artworkStroke, t.hairlinePx(), t.dpf(12)
                ));
                coverFrame.setClipToOutline(true);

                ImageView cover = new ImageView(activity);
                cover.setImageBitmap(bmp);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                coverFrame.addView(cover, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));

                LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(t.dp(66), t.dp(66));
                imgLp.rightMargin = t.dp(14);
                headerRow.addView(coverFrame, imgLp);
            }
        }

        LinearLayout metaCol = new LinearLayout(activity);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = AppleMusicViews.makeText(activity, track.shortTitle(), 17.5f, t.labelPrimary, true);
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        metaCol.addView(nameTv);

        String artistAlbum = joinNonEmpty(" · ", track.metadata.artist, track.metadata.album);
        if (!artistAlbum.isEmpty()) {
            TextView aaTv = AppleMusicViews.makeText(activity, artistAlbum, 13, t.labelSecondary, false);
            aaTv.setMaxLines(1);
            aaTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams aaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            aaLp.topMargin = t.dp(2);
            metaCol.addView(aaTv, aaLp);
        }

        LinearLayout badgeLine = new LinearLayout(activity);
        badgeLine.setOrientation(LinearLayout.HORIZONTAL);
        badgeLine.setGravity(Gravity.CENTER_VERTICAL);

        String formatBadge = track.audioFormat != null ? track.audioFormat.compactBadge() : track.qualityLabel();
        int badgeFg = BottomSheetHost.formatAccentColor(track.audioFormat, t);
        int badgeBg = AppleMusicTheme.withAlpha(badgeFg, t.dark ? 0x2B : 0x1C);
        badgeLine.addView(AppleMusicViews.makeMicroBadge(activity, formatBadge, badgeBg, badgeFg, t));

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
            TextView extraTv = AppleMusicViews.makeText(activity, extraTags.toString(), 11.5f, t.labelSecondary, false);
            extraTv.setSingleLine(true);
            extraTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            eLp.leftMargin = t.dp(7);
            badgeLine.addView(extraTv, eLp);
        }

        LinearLayout.LayoutParams blLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        blLp.topMargin = t.dp(6);
        metaCol.addView(badgeLine, blLp);

        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mcLp.rightMargin = t.dp(8);
        headerRow.addView(metaCol, mcLp);
        headerRow.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> BottomSheetHost.dismissAnimated(sheet, dialog)
        ));
        BottomSheetHost.attachSwipeToDismiss(headerRow, sheet, dialog, t);
        sheet.addView(headerRow);

        // Info Grouped Card
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(16), t.dp(0), t.dp(16), t.dp(14));

        File outputFile = coordinator.resolveOutputFile(track);
        long exportedSize = coordinator.getExportedFileSize(track);
        boolean exported = exportedSize > 0;

        LinearLayout infoCard = AppleMusicViews.makeGroupCard(activity, t, 20);

        // Row 1: Technical Audio Spec + Export Status Pill
        LinearLayout specRow = new LinearLayout(activity);
        specRow.setOrientation(LinearLayout.HORIZONTAL);
        specRow.setGravity(Gravity.CENTER_VERTICAL);
        specRow.setPadding(t.dp(18), t.dp(12), t.dp(16), t.dp(12));

        LinearLayout specCol = new LinearLayout(activity);
        specCol.setOrientation(LinearLayout.VERTICAL);
        specCol.addView(AppleMusicViews.makeMediumText(
            activity, RinhaStrings.trackAudioSpecLabel(), 12, t.labelSecondary
        ));
        String fullSpec = track.audioFormat != null ? track.audioFormat.detailLabel() : track.qualityLabel();
        TextView specVal = AppleMusicViews.makeText(activity, fullSpec, 14, t.labelPrimary, false);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        svLp.topMargin = t.dp(1.5f);
        specCol.addView(specVal, svLp);

        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        scLp.rightMargin = t.dp(10);
        specRow.addView(specCol, scLp);
        if (exported) {
            specRow.addView(AppleMusicViews.makeStatusPill(
                activity, RinhaStrings.exportedCheck(), t.greenSoftBg, t.greenFg, t
            ));
        } else if (!track.formatFileSize().isEmpty()) {
            specRow.addView(AppleMusicViews.makeCapsuleBadge(
                activity, track.formatFileSize(), t.fillQuaternary, t.labelSecondary, t
            ));
        }
        infoCard.addView(specRow);

        // Row 2: Output Path (tap to copy)
        AppleMusicViews.addHairlineDivider(activity, infoCard, t, 18);
        LinearLayout pathRow = new LinearLayout(activity);
        pathRow.setOrientation(LinearLayout.VERTICAL);
        pathRow.setPadding(t.dp(18), t.dp(12), t.dp(18), t.dp(12));
        pathRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
        pathRow.setClickable(true);

        LinearLayout pathTop = new LinearLayout(activity);
        pathTop.setOrientation(LinearLayout.HORIZONTAL);
        pathTop.setGravity(Gravity.CENTER_VERTICAL);
        pathTop.addView(
            AppleMusicViews.makeMediumText(
                activity,
                exported ? RinhaStrings.trackExportedFileLabel() : RinhaStrings.trackTargetPathLabel(),
                12,
                t.labelSecondary
            ),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        pathTop.addView(AppleMusicViews.makeMediumText(activity, RinhaStrings.copyPath(), 12, t.accent));
        pathRow.addView(pathTop, AppleMusicViews.matchWrap(t.dp(4)));

        TextView pathVal = AppleMusicViews.makeText(activity, outputFile.getAbsolutePath(), 12.5f, t.labelPrimary, false);
        pathVal.setTypeface(Typeface.MONOSPACE);
        pathRow.addView(pathVal, AppleMusicViews.matchWrap(t.dp(4)));

        String sizeDetail = exported
            ? RinhaStrings.trackExportedDetail(exportedSize / (1024.0 * 1024.0))
            : RinhaStrings.trackSourceSize(track.formatFileSize());
        pathRow.addView(AppleMusicViews.makeText(activity, sizeDetail, 12, t.labelSecondary, false));
        pathRow.setOnClickListener(v -> BottomSheetHost.copyPathToClipboard(
            activity, outputFile.getAbsolutePath(), coordinator
        ));
        infoCard.addView(pathRow);

        // Row 3: Lyrics Status & Preview
        AppleMusicViews.addHairlineDivider(activity, infoCard, t, 18);
        LinearLayout lyricsRow = new LinearLayout(activity);
        lyricsRow.setOrientation(LinearLayout.HORIZONTAL);
        lyricsRow.setGravity(Gravity.CENTER_VERTICAL);
        lyricsRow.setPadding(t.dp(18), t.dp(12), t.dp(16), t.dp(12));

        LinearLayout lyricsInfoCol = new LinearLayout(activity);
        lyricsInfoCol.setOrientation(LinearLayout.VERTICAL);
        lyricsInfoCol.addView(AppleMusicViews.makeMediumText(
            activity,
            RinhaStrings.trackLyricsHeader(coordinator.getConfigStore().lyricsSummary()),
            12,
            t.labelSecondary
        ));
        String initialLyricsStatus = track.metadata.hasLocalLyrics()
            ? RinhaStrings.trackLyricsDecrypting()
            : RinhaStrings.trackNoCachedLyrics();
        TextView lyricsStatusText = AppleMusicViews.makeText(activity, initialLyricsStatus, 14, t.labelPrimary, false);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lsLp.topMargin = t.dp(2);
        lyricsInfoCol.addView(lyricsStatusText, lsLp);

        TextView previewChip = AppleMusicViews.makeCapsuleBadge(
            activity, RinhaStrings.chipPreviewLyrics(), t.accentSoftBg, t.accent, t
        );
        previewChip.setVisibility(View.GONE);

        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lcLp.rightMargin = t.dp(10);
        lyricsRow.addView(lyricsInfoCol, lcLp);
        lyricsRow.addView(previewChip);
        infoCard.addView(lyricsRow);

        body.addView(infoCard);
        sheet.addView(body);

        if (track.metadata.hasLocalLyrics()) {
            coordinator.resolveLyricsAsync(track, resolved -> {
                if (!dialog.isShowing() || !BottomSheetHost.isActivityValid(activity)) {
                    return;
                }
                lyricsStatusText.setText(resolved.statusLabel);
                if (resolved.hasSourceLyrics() && !resolved.formattedText.isEmpty()) {
                    previewChip.setVisibility(View.VISIBLE);
                    lyricsRow.setBackground(AppleMusicViews.clickableRowBg(t.rippleColor));
                    lyricsRow.setClickable(true);
                    View.OnClickListener openLyrics = v -> showLyricsPreview(
                        activity,
                        track.shortTitle(),
                        resolved.statusLabel,
                        resolved.formattedText,
                        coordinator
                    );
                    previewChip.setOnClickListener(openLyrics);
                    lyricsRow.setOnClickListener(openLyrics);
                }
            });
        }

        // Bottom Action Bar
        BottomSheetHost.addStickyDivider(activity, sheet, t);
        LinearLayout footer = BottomSheetHost.makeStickyFooterContainer(activity, t);

        TextView copyBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.copyPath(),
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        copyBtn.setOnClickListener(v -> BottomSheetHost.copyPathToClipboard(
            activity, outputFile.getAbsolutePath(), coordinator
        ));

        TextView exportBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            exported ? RinhaStrings.buttonReExportOverwrite() : RinhaStrings.buttonExportNow(),
            t.accent,
            Color.WHITE,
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

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        footer.addView(copyBtn, lLp);
        footer.addView(exportBtn, rLp);
        sheet.addView(footer);

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, false);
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
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(t.dp(20), t.dp(2), t.dp(16), t.dp(12));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = AppleMusicViews.makeText(
            activity,
            (trackTitle == null || trackTitle.isEmpty()) ? RinhaStrings.lyricsPreviewDefaultTitle() : trackTitle,
            18.5f,
            t.labelPrimary,
            true
        );
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleTv);
        titleCol.addView(AppleMusicViews.makeText(
            activity,
            (lyricsStatus == null ? "" : lyricsStatus) + " · " + coordinator.getConfigStore().lyricsSummary(),
            12,
            t.labelSecondary,
            false
        ));

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = t.dp(10);
        header.addView(titleCol, tcLp);
        header.addView(AppleMusicViews.makeGlassCircleButton(
            activity,
            AppleMusicViews.Glyph.CLOSE,
            t.labelPrimary,
            t,
            v -> BottomSheetHost.dismissAnimated(sheet, dialog)
        ));
        BottomSheetHost.attachSwipeToDismiss(header, sheet, dialog, t);
        sheet.addView(header);

        LinearLayout bodyWrap = new LinearLayout(activity);
        bodyWrap.setOrientation(LinearLayout.VERTICAL);
        bodyWrap.setPadding(t.dp(16), t.dp(0), t.dp(16), t.dp(14));

        ScrollView lyricsScroll = new ScrollView(activity);
        lyricsScroll.setBackground(AppleMusicViews.strokedRoundedRect(t.cardBg, t.cardStroke, t.hairlinePx(), t.dpf(20)));
        lyricsScroll.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));
        TextView bodyView = AppleMusicViews.makeText(
            activity,
            lyricsContent == null ? "" : lyricsContent,
            12.5f,
            t.labelPrimary,
            false
        );
        bodyView.setTypeface(Typeface.MONOSPACE);
        bodyView.setTextIsSelectable(true);
        bodyView.setLineSpacing(t.dpf(4), 1.0f);
        lyricsScroll.addView(
            bodyView,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        );

        int maxHeight = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.54f);
        bodyWrap.addView(lyricsScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.max(t.dp(220), maxHeight)
        ));
        sheet.addView(bodyWrap);

        BottomSheetHost.addStickyDivider(activity, sheet, t);
        LinearLayout footer = BottomSheetHost.makeStickyFooterContainer(activity, t);

        TextView closeBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.close(),
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        closeBtn.setOnClickListener(v -> BottomSheetHost.dismissAnimated(sheet, dialog));

        TextView copyBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.copyLyrics(),
            t.accent,
            Color.WHITE,
            t
        );
        copyBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("rinha_lyrics", lyricsContent));
                    coordinator.postUserFeedback(RinhaStrings.lyricsCopied());
                }
            } catch (Throwable ignored) {
            }
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        footer.addView(closeBtn, lLp);
        footer.addView(copyBtn, rLp);
        sheet.addView(footer);

        BottomSheetHost.showBottomSheetDialog(activity, dialog, sheet, footer, false);
    }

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
        View grabber = AppleMusicViews.addDragGrabber(activity, sheet, t);
        BottomSheetHost.attachSwipeToDismiss(grabber, sheet, dialog, t);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(t.dp(22), t.dp(6), t.dp(22), t.dp(18));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        View icon = AppleMusicViews.makeIconPlatter(
            activity, AppleMusicViews.Glyph.EXPORT, t.accentSoftBg, t.accent, 38, 19, 11, t
        );
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(38), t.dp(38));
        iLp.rightMargin = t.dp(12);
        topRow.addView(icon, iLp);
        topRow.addView(
            AppleMusicViews.makeText(activity, RinhaStrings.confirmAlreadyExportedTitle(), 19, t.labelPrimary, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        );
        body.addView(topRow, AppleMusicViews.matchWrap(t.dp(10)));

        TextView msg = AppleMusicViews.makeText(
            activity,
            RinhaStrings.confirmAlreadyExportedMessage(scopeLabel, trackCount, outputDirLabel),
            14,
            t.labelSecondary,
            false
        );
        msg.setLineSpacing(t.dpf(3), 1.0f);
        body.addView(msg);
        sheet.addView(body);

        BottomSheetHost.addStickyDivider(activity, sheet, t);
        LinearLayout footer = BottomSheetHost.makeStickyFooterContainer(activity, t);

        TextView cancelBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.cancel(),
            t.secondaryButtonBg,
            t.labelPrimary,
            t
        );
        cancelBtn.setOnClickListener(v -> BottomSheetHost.dismissAnimated(sheet, dialog));

        TextView overwriteBtn = AppleMusicViews.makeCapsuleButton(
            activity,
            RinhaStrings.buttonOverwriteReExport(trackCount),
            t.accent,
            Color.WHITE,
            t
        );
        overwriteBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (onConfirmOverwrite != null) {
                onConfirmOverwrite.run();
            }
        });

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = t.dp(10);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        footer.addView(cancelBtn, lLp);
        footer.addView(overwriteBtn, rLp);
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
