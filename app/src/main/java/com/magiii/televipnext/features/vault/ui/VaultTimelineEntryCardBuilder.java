package com.magiii.televipnext.features.vault.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.messages.deleted.DeletedMessageDetailsSheet;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.storage.SmartSavePathBuilder;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.messages.deleted.DeletedMessageStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
/**
 * Builds Deleted and Edited timeline entry cards for {@link VaultSheet}, enforcing WCAG 4.5:1
 * badge/action contrast, wrapping footers for verbose locales, {@code >= 40dp} tap targets, and
 * confirmation dialogs before destructive local deletions.
 */
final class VaultTimelineEntryCardBuilder {

    private static final int EDIT_ACCENT = 0xFF7C4DFF;

    private VaultTimelineEntryCardBuilder() {}

    static View buildDeletedEntryCard(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final VaultModels.DeletedEntry entry,
            final SimpleDateFormat timeFmt,
            final int rawBadgeColor,
            final Object activeChatActivity,
            final AtomicBoolean dismissed,
            final AtomicInteger reloadGen,
            final int myGen,
            final Runnable onEntryChanged) {

        final boolean canJump = entry.dialogId != 0L && entry.msgId > 0 && entry.account == UserConfig.getSelectedAccount();
        final Runnable onJump = canJump ? () -> {
            sheet.dismiss();
            VaultSheet.jumpToMessage(activity, activeChatActivity, entry.dialogId, entry.msgId);
        } : null;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setClipToPadding(false);
        card.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 8));
        card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, p.cardRadiusDp)));
        card.setOnClickListener(v -> DeletedMessageDetailsSheet.showEntry(activity, entry, onEntryChanged, onJump));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        final String chatLabel = !entry.dialogTitle.isEmpty() ? entry.dialogTitle : ("ID " + entry.dialogId);
        TextView chatTv = new TextView(activity);
        chatTv.setText(chatLabel);
        chatTv.setTextColor(p.textPrimary);
        chatTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        chatTv.setTypeface(mediumTf);
        chatTv.setSingleLine(true);
        chatTv.setEllipsize(TextUtils.TruncateAt.END);
        chatTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        chatTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams chatLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chatLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        topRow.addView(chatTv, chatLp);

        String timeText = timeFmt.format(new Date(entry.deletedAtMs));
        String delta = DeletedMessagesConfig.formatDeletionDelta(entry.sentAtSec, entry.deletedAtMs);
        if (!delta.isEmpty()) timeText = timeText + " \u00B7 +" + delta;

        int badgeBg = ContrastGuard.withAlpha(rawBadgeColor, p.light ? 34 : 44);
        int badgeFg = resolveReadableOnBadge(rawBadgeColor, badgeBg, p.cardFillTop);
        topRow.addView(createBadgePill(activity, mediumTf, timeText, badgeFg, badgeBg), UiSheetComponents.wrapWrap());
        card.addView(topRow, UiSheetComponents.matchWrap());

        boolean hasSavedMedia = entry.hasSavedFileKnown
                ? entry.hasSavedFile
                : VaultMediaStore.hasSavedFile(entry.mediaPath);
        LinearLayout subRow = new LinearLayout(activity);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
        subLp.topMargin = UiSheetComponents.dp(activity, 3);

        StringBuilder subSb = new StringBuilder();
        if (!entry.senderName.isEmpty() && !entry.senderName.equals(entry.dialogTitle)) {
            subSb.append(entry.senderName).append(" \u00B7 ");
        }
        subSb.append('#').append(entry.msgId);
        if (!entry.mediaSummary.isEmpty()) {
            subSb.append(" \u00B7 ").append(entry.mediaSummary);
        }
        TextView subTv = new TextView(activity);
        subTv.setText(subSb.toString());
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        subRow.addView(subTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (hasSavedMedia) {
            int mediaFg = resolveReadableOnBadge(p.tokens.accentText, p.accentSoft, p.cardFillTop);
            TextView mediaPill = createBadgePill(activity, mediumTf,
                    Translator.get(Keys.DeletedMediaSaved), mediaFg, p.accentSoft);
            LinearLayout.LayoutParams mpLp = UiSheetComponents.wrapWrap();
            mpLp.setMarginStart(UiSheetComponents.dp(activity, 6));
            subRow.addView(mediaPill, mpLp);
        }
        card.addView(subRow, subLp);

        TextView bodyTv = new TextView(activity);
        if (!entry.messageText.isEmpty()) {
            bodyTv.setText(entry.messageText);
            bodyTv.setTextColor(p.textPrimary);
        } else {
            bodyTv.setText(!entry.mediaSummary.isEmpty() ? entry.mediaSummary : Translator.get(Keys.DeletedNoText));
            bodyTv.setTextColor(p.textMuted);
        }
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bodyTv.setMaxLines(4);
        bodyTv.setEllipsize(TextUtils.TruncateAt.END);
        bodyTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1f);
        bodyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        bodyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        if (hasSavedMedia && VaultMediaStore.isImageFile(entry.mediaPath)) {
            LinearLayout bodyRow = new LinearLayout(activity);
            bodyRow.setOrientation(LinearLayout.HORIZONTAL);
            bodyRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            bodyRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
            brLp.topMargin = UiSheetComponents.dp(activity, 6);

            final ImageView thumb = new ImageView(activity);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable thBg = new GradientDrawable();
            thBg.setColor(p.nativeMutedPillBg);
            thBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            thumb.setBackground(thBg);
            thumb.setClipToOutline(true);
            LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 44), UiSheetComponents.dp(activity, 44));
            thLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
            bodyRow.addView(thumb, thLp);
            bodyRow.addView(bodyTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(bodyRow, brLp);

            final String imgPath = entry.mediaPath;
            ModuleStorage.getStorage().post(() -> {
                if (dismissed.get() || myGen != reloadGen.get()) return;
                final Bitmap bmp = VaultMediaStore.decodeSampledBitmap(imgPath, 128);
                if (bmp == null) return;
                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) {
                        bmp.recycle();
                        return;
                    }
                    thumb.setImageBitmap(bmp);
                });
            });
        } else {
            LinearLayout.LayoutParams bodyLp = UiSheetComponents.matchWrap();
            bodyLp.topMargin = UiSheetComponents.dp(activity, 6);
            card.addView(bodyTv, bodyLp);
        }

        UiWrapFlowLayout footer = new UiWrapFlowLayout(activity, 8f, 4f, rtl);
        LinearLayout.LayoutParams footLp = UiSheetComponents.matchWrap();
        footLp.topMargin = UiSheetComponents.dp(activity, 6);

        if (onJump != null) {
            int jumpFg = ContrastGuard.ensureContrast(
                    p.tokens.successGreen, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
            TextView jumpTv = createTextAction(activity, p, mediumTf,
                    Translator.get(Keys.DeletedJumpToMessage), jumpFg);
            jumpTv.setOnClickListener(v -> onJump.run());
            footer.addView(jumpTv, UiSheetComponents.wrapWrap());
        }

        final String copyPayload = !entry.messageText.isEmpty() ? entry.messageText : entry.mediaSummary;
        if (!copyPayload.isEmpty()) {
            int copyFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
            TextView copyTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.CopyAction), copyFg);
            copyTv.setOnClickListener(v -> {
                AndroidHelpers.copyToClipboard(activity, copyPayload);
                sheet.showToast(Translator.get(Keys.FilterCopiedToClipboard));
            });
            footer.addView(copyTv, UiSheetComponents.wrapWrap());
        }

        if (hasSavedMedia || !entry.messageText.isEmpty()) {
            int fwdFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
            TextView fwdTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.VaultForwardAction), fwdFg);
            fwdTv.setOnClickListener(v -> VaultForwardHelper.openForwardPicker(
                    activity, sheet, p, mediumTf, rtl, entry.account,
                    entry.mediaPath, entry.messageText, entry.mediaSummary, dismissed));
            footer.addView(fwdTv, UiSheetComponents.wrapWrap());
        }

        int dangerFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
        TextView delTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.DeleteLocally), dangerFg);
        delTv.setOnClickListener(v -> {
            String confirmMsg = buildDeleteConfirmPreview(chatLabel, entry.msgId, copyPayload);
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeleteLocally))
                    .setMessage(confirmMsg)
                    .setPositiveButton(Translator.get(Keys.DeleteLocally), () -> {
                        long chId = (entry.isChannel && entry.dialogId < 0L) ? -entry.dialogId : 0L;
                        DeletedMessageStorage.deleteLocalMessage(
                                MessagesStorage.getInstance(entry.account),
                                entry.dialogId,
                                chId,
                                entry.msgId,
                                () -> {
                                    if (!dismissed.get() && !activity.isFinishing()) {
                                        onEntryChanged.run();
                                    }
                                });
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });
        footer.addView(delTv, UiSheetComponents.wrapWrap());
        card.addView(footer, footLp);
        return card;
    }

    static View buildEditedEntryCard(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final VaultModels.EditedMessageSummary item,
            final SimpleDateFormat timeFmt,
            final Object activeChatActivity,
            final AtomicBoolean dismissed,
            final Runnable onEntryChanged) {

        final boolean canJump = item.dialogId != 0L && item.msgId > 0 && item.account == UserConfig.getSelectedAccount();
        final Runnable onJump = canJump ? () -> {
            sheet.dismiss();
            VaultSheet.jumpToMessage(activity, activeChatActivity, item.dialogId, item.msgId);
        } : null;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setClipToPadding(false);
        card.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 8));
        card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, p.cardRadiusDp)));
        card.setOnClickListener(v -> EditHistory.openEditHistory(
                activity, item.account, item.dialogId, item.msgId, null, 0L, onJump));

        // Top row: Chat Title + Edit count pill + timestamp
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        final String chatLabel = !item.dialogTitle.isEmpty() ? item.dialogTitle : ("ID " + item.dialogId);
        TextView chatTv = new TextView(activity);
        chatTv.setText(chatLabel);
        chatTv.setTextColor(p.textPrimary);
        chatTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        chatTv.setTypeface(mediumTf);
        chatTv.setSingleLine(true);
        chatTv.setEllipsize(TextUtils.TruncateAt.END);
        chatTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        chatTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams chatLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chatLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        topRow.addView(chatTv, chatLp);

        String badgeText = Translator.get(Keys.VaultEditCountBadge, item.editCount)
                + " \u00B7 " + timeFmt.format(new Date(item.latestEditedAtMs));
        int editBadgeBg = ContrastGuard.withAlpha(EDIT_ACCENT, p.light ? 34 : 46);
        int editBadgeFg = resolveReadableOnBadge(EDIT_ACCENT, editBadgeBg, p.cardFillTop);
        topRow.addView(createBadgePill(activity, mediumTf, badgeText, editBadgeFg, editBadgeBg),
                UiSheetComponents.wrapWrap());
        card.addView(topRow, UiSheetComponents.matchWrap());

        // Sub row: Sender + #msgId + optional latest media tag
        LinearLayout subRow = new LinearLayout(activity);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
        subLp.topMargin = UiSheetComponents.dp(activity, 3);

        StringBuilder subSb = new StringBuilder();
        if (!item.senderName.isEmpty() && !item.senderName.equals(item.dialogTitle)) {
            subSb.append(item.senderName).append(" \u00B7 ");
        }
        subSb.append('#').append(item.msgId);
        if (!item.latestMediaSummary.isEmpty()) {
            subSb.append(" \u00B7 ").append(item.latestMediaSummary);
        }
        TextView subTv = new TextView(activity);
        subTv.setText(subSb.toString());
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        subRow.addView(subTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!item.latestMediaSummary.isEmpty()) {
            int mFg = resolveReadableOnBadge(p.tokens.accentText, p.accentSoft, p.cardFillTop);
            TextView mPill = createBadgePill(activity, mediumTf, item.latestMediaSummary, mFg, p.accentSoft);
            LinearLayout.LayoutParams mpLp = UiSheetComponents.wrapWrap();
            mpLp.setMarginStart(UiSheetComponents.dp(activity, 6));
            subRow.addView(mPill, mpLp);
        }
        card.addView(subRow, subLp);

        // Previous snippet (compact muted preview)
        if (!item.previousText.isEmpty()) {
            TextView prevTv = new TextView(activity);
            prevTv.setText("\u2212 " + item.previousText.replace('\n', ' '));
            prevTv.setTextColor(p.textMuted);
            prevTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            prevTv.setSingleLine(true);
            prevTv.setEllipsize(TextUtils.TruncateAt.END);
            prevTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            prevTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams pvLp = UiSheetComponents.matchWrap();
            pvLp.topMargin = UiSheetComponents.dp(activity, 6);
            card.addView(prevTv, pvLp);
        }

        // Latest text (or previous / media / empty caption placeholder)
        final String mainText = !item.latestText.isEmpty() ? item.latestText : item.previousText;
        TextView bodyTv = new TextView(activity);
        if (!mainText.isEmpty()) {
            bodyTv.setText(mainText);
            bodyTv.setTextColor(p.textPrimary);
        } else {
            bodyTv.setText(!item.latestMediaSummary.isEmpty()
                    ? item.latestMediaSummary : Translator.get(Keys.VaultCaptionEmpty));
            bodyTv.setTextColor(p.textMuted);
        }
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bodyTv.setMaxLines(3);
        bodyTv.setEllipsize(TextUtils.TruncateAt.END);
        bodyTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1f);
        bodyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        bodyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams bodyLp = UiSheetComponents.matchWrap();
        bodyLp.topMargin = UiSheetComponents.dp(activity, 3);
        card.addView(bodyTv, bodyLp);

        // Wrapping footer micro-actions: Jump | Copy | Delete
        UiWrapFlowLayout footer = new UiWrapFlowLayout(activity, 8f, 4f, rtl);
        LinearLayout.LayoutParams footLp = UiSheetComponents.matchWrap();
        footLp.topMargin = UiSheetComponents.dp(activity, 6);

        if (onJump != null) {
            int jumpFg = ContrastGuard.ensureContrast(
                    p.tokens.successGreen, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
            TextView jumpTv = createTextAction(activity, p, mediumTf,
                    Translator.get(Keys.DeletedJumpToMessage), jumpFg);
            jumpTv.setOnClickListener(v -> onJump.run());
            footer.addView(jumpTv, UiSheetComponents.wrapWrap());
        }

        if (!mainText.isEmpty()) {
            int accentFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
            TextView copyTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.CopyAction), accentFg);
            copyTv.setOnClickListener(v -> {
                AndroidHelpers.copyToClipboard(activity, mainText);
                sheet.showToast(Translator.get(Keys.FilterCopiedToClipboard));
            });
            footer.addView(copyTv, UiSheetComponents.wrapWrap());

            TextView fwdTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.VaultForwardAction), accentFg);
            fwdTv.setOnClickListener(v -> VaultForwardHelper.openForwardPicker(
                    activity, sheet, p, mediumTf, rtl, item.account,
                    null, mainText, null, dismissed));
            footer.addView(fwdTv, UiSheetComponents.wrapWrap());
        }

        int dangerFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
        TextView delTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.DeleteLocally), dangerFg);
        delTv.setOnClickListener(v -> {
            String confirmMsg = buildDeleteConfirmPreview(chatLabel, item.msgId, mainText);
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeleteLocally))
                    .setMessage(confirmMsg)
                    .setPositiveButton(Translator.get(Keys.DeleteLocally), () -> ModuleStorage.getStorage().post(() -> {
                        VaultDatabase db = VaultDatabase.getInstance();
                        if (db != null) db.deleteEditedMessage(item.account, item.dialogId, item.msgId);
                        MainThread.post(() -> {
                            if (!dismissed.get() && !activity.isFinishing()) onEntryChanged.run();
                        });
                    }))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });
        footer.addView(delTv, UiSheetComponents.wrapWrap());
        card.addView(footer, footLp);
        return card;
    }

    static View buildSecretMediaCard(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final VaultModels.SecretMediaEntry entry,
            final SimpleDateFormat timeFmt,
            final Object activeChatActivity,
            final AtomicBoolean dismissed,
            final AtomicInteger reloadGen,
            final int myGen,
            final Runnable onEntryChanged) {

        final boolean hasSavedMedia = entry.hasSavedFileKnown
                ? entry.hasSavedFile
                : VaultMediaStore.hasSavedFile(entry.mediaPath);
        final boolean canJump = entry.dialogId != 0L && entry.msgId > 0 && entry.account == UserConfig.getSelectedAccount();
        final Runnable onJump = canJump ? () -> {
            sheet.dismiss();
            VaultSheet.jumpToMessage(activity, activeChatActivity, entry.dialogId, entry.msgId);
        } : null;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setClipToPadding(false);
        card.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 8));
        if (hasSavedMedia) {
            card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            card.setOnClickListener(v -> openSavedMedia(activity, sheet, entry.mediaPath, dismissed));
        }

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        final String chatLabel = !entry.dialogTitle.isEmpty() ? entry.dialogTitle : ("ID " + entry.dialogId);
        TextView chatTv = new TextView(activity);
        chatTv.setText(chatLabel);
        chatTv.setTextColor(p.textPrimary);
        chatTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        chatTv.setTypeface(mediumTf);
        chatTv.setSingleLine(true);
        chatTv.setEllipsize(TextUtils.TruncateAt.END);
        chatTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        chatTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams chatLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chatLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        topRow.addView(chatTv, chatLp);

        String ttlLabel = entry.ttlSeconds > 0
                ? ("TTL " + entry.ttlSeconds + "s")
                : Translator.get(Keys.VaultSecretViewOnce);
        String badgeText = ttlLabel + " \u00B7 " + timeFmt.format(new Date(entry.savedAtMs));
        int badgeBg = ContrastGuard.withAlpha(p.accentBlue, p.light ? 30 : 42);
        int badgeFg = resolveReadableOnBadge(p.tokens.accentText, badgeBg, p.cardFillTop);
        topRow.addView(createBadgePill(activity, mediumTf, badgeText, badgeFg, badgeBg),
                UiSheetComponents.wrapWrap());
        card.addView(topRow, UiSheetComponents.matchWrap());

        // Sub row: sender + #msgId + media summary
        LinearLayout subRow = new LinearLayout(activity);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
        subLp.topMargin = UiSheetComponents.dp(activity, 3);

        StringBuilder subSb = new StringBuilder();
        if (!entry.senderName.isEmpty() && !entry.senderName.equals(entry.dialogTitle)) {
            subSb.append(entry.senderName).append(" \u00B7 ");
        }
        subSb.append('#').append(entry.msgId);
        if (!entry.mediaSummary.isEmpty()) {
            subSb.append(" \u00B7 ").append(entry.mediaSummary);
        }
        TextView subTv = new TextView(activity);
        subTv.setText(subSb.toString());
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        subRow.addView(subTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (hasSavedMedia) {
            int mediaFg = resolveReadableOnBadge(p.tokens.accentText, p.accentSoft, p.cardFillTop);
            TextView mediaPill = createBadgePill(activity, mediumTf,
                    Translator.get(Keys.DeletedMediaSaved), mediaFg, p.accentSoft);
            LinearLayout.LayoutParams mpLp = UiSheetComponents.wrapWrap();
            mpLp.setMarginStart(UiSheetComponents.dp(activity, 6));
            subRow.addView(mediaPill, mpLp);
        }
        card.addView(subRow, subLp);

        TextView bodyTv = new TextView(activity);
        if (!entry.caption.isEmpty()) {
            bodyTv.setText(entry.caption);
            bodyTv.setTextColor(p.textPrimary);
        } else {
            bodyTv.setText(!entry.mediaSummary.isEmpty()
                    ? entry.mediaSummary : Translator.get(Keys.VaultCaptionEmpty));
            bodyTv.setTextColor(p.textMuted);
        }
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bodyTv.setMaxLines(3);
        bodyTv.setEllipsize(TextUtils.TruncateAt.END);
        bodyTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1f);
        bodyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        bodyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        if (hasSavedMedia && VaultMediaStore.isImageFile(entry.mediaPath)) {
            LinearLayout bodyRow = new LinearLayout(activity);
            bodyRow.setOrientation(LinearLayout.HORIZONTAL);
            bodyRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            bodyRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
            brLp.topMargin = UiSheetComponents.dp(activity, 6);

            final ImageView thumb = new ImageView(activity);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable thBg = new GradientDrawable();
            thBg.setColor(p.nativeMutedPillBg);
            thBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            thumb.setBackground(thBg);
            thumb.setClipToOutline(true);
            LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 44), UiSheetComponents.dp(activity, 44));
            thLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
            bodyRow.addView(thumb, thLp);
            bodyRow.addView(bodyTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(bodyRow, brLp);

            final String imgPath = entry.mediaPath;
            ModuleStorage.getStorage().post(() -> {
                if (dismissed.get() || myGen != reloadGen.get()) return;
                final Bitmap bmp = VaultMediaStore.decodeSampledBitmap(imgPath, 128);
                if (bmp == null) return;
                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) {
                        bmp.recycle();
                        return;
                    }
                    thumb.setImageBitmap(bmp);
                });
            });
        } else {
            LinearLayout.LayoutParams bodyLp = UiSheetComponents.matchWrap();
            bodyLp.topMargin = UiSheetComponents.dp(activity, 6);
            card.addView(bodyTv, bodyLp);
        }

        // Wrapping footer micro-actions: Open | Forward | Jump | Delete
        UiWrapFlowLayout footer = new UiWrapFlowLayout(activity, 8f, 4f, rtl);
        LinearLayout.LayoutParams footLp = UiSheetComponents.matchWrap();
        footLp.topMargin = UiSheetComponents.dp(activity, 6);

        int accentFg = ContrastGuard.ensureContrast(
                p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
        if (hasSavedMedia) {
            TextView openTv = createTextAction(activity, p, mediumTf,
                    Translator.get(Keys.DeletedOpenMedia), accentFg);
            openTv.setOnClickListener(v -> openSavedMedia(activity, sheet, entry.mediaPath, dismissed));
            footer.addView(openTv, UiSheetComponents.wrapWrap());
        }
        if (hasSavedMedia || !entry.caption.isEmpty()) {
            TextView fwdTv = createTextAction(activity, p, mediumTf,
                    Translator.get(Keys.VaultForwardAction), accentFg);
            fwdTv.setOnClickListener(v -> VaultForwardHelper.openForwardPicker(
                    activity, sheet, p, mediumTf, rtl, entry.account,
                    entry.mediaPath, entry.caption, entry.mediaSummary, dismissed));
            footer.addView(fwdTv, UiSheetComponents.wrapWrap());
        }
        if (onJump != null) {
            int jumpFg = ContrastGuard.ensureContrast(
                    p.tokens.successGreen, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
            TextView jumpTv = createTextAction(activity, p, mediumTf,
                    Translator.get(Keys.DeletedJumpToMessage), jumpFg);
            jumpTv.setOnClickListener(v -> onJump.run());
            footer.addView(jumpTv, UiSheetComponents.wrapWrap());
        }

        final String snippet = !entry.caption.isEmpty() ? entry.caption : entry.mediaSummary;
        int dangerFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
        TextView delTv = createTextAction(activity, p, mediumTf, Translator.get(Keys.DeleteLocally), dangerFg);
        delTv.setOnClickListener(v -> {
            String confirmMsg = buildDeleteConfirmPreview(chatLabel, entry.msgId, snippet);
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeleteLocally))
                    .setMessage(confirmMsg)
                    .setPositiveButton(Translator.get(Keys.DeleteLocally), () -> ModuleStorage.getStorage().post(() -> {
                        VaultDatabase db = VaultDatabase.getInstance();
                        if (db != null) db.deleteSecretMediaEntry(entry.account, entry.dialogId, entry.msgId);
                        MainThread.post(() -> {
                            if (!dismissed.get() && !activity.isFinishing()) onEntryChanged.run();
                        });
                    }))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });
        footer.addView(delTv, UiSheetComponents.wrapWrap());
        card.addView(footer, footLp);
        return card;
    }

    private static int resolveReadableOnBadge(int rawFg, int badgeBg, int cardFillTop) {
        int effBg = ContrastGuard.compositeOver(badgeBg, cardFillTop);
        int fg = ContrastGuard.ensureContrast(rawFg, effBg, ContrastGuard.MIN_TEXT_CONTRAST);
        return ContrastGuard.ensureContrast(fg, cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);
    }

    private static String buildDeleteConfirmPreview(String chatLabel, int msgId, String snippet) {
        StringBuilder sb = new StringBuilder();
        sb.append(chatLabel).append(" \u00B7 #").append(msgId);
        if (!TextUtils.isEmpty(snippet)) {
            String flat = snippet.replace('\n', ' ').trim();
            if (flat.length() > 90) flat = flat.substring(0, 89) + "\u2026";
            if (!flat.isEmpty()) {
                sb.append("\n\n\"").append(flat).append('"');
            }
        }
        return sb.toString();
    }

    private static TextView createBadgePill(
            Activity activity, Typeface mediumTf, String text, int fgColor, int bgColor) {
        TextView pill = new TextView(activity);
        pill.setText(text);
        pill.setTextColor(fgColor);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        pill.setTypeface(mediumTf);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setMaxWidth(UiSheetComponents.dp(activity, 165));
        pill.setPadding(
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 3),
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(UiSheetComponents.dp(activity, 8));
        pill.setBackground(bg);
        return pill;
    }

    private static TextView createTextAction(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String text,
            int color) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        tv.setPadding(
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 8));
        tv.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 10)));
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private static void openSavedMedia(
            final Activity activity,
            final UiBottomSheet sheet,
            final String mediaPath,
            final AtomicBoolean dismissed) {
        if (activity == null || activity.isFinishing() || !VaultMediaStore.hasSavedFile(mediaPath)) return;
        final File mediaFile = new File(mediaPath);
        ModuleStorage.getStorage().post(() -> {
            VaultMediaStore.ExportResult res = null;
            try {
                String relPath = SmartSavePathBuilder.buildVaultExportRelativePath(StoragePathConfig.load());
                res = VaultMediaStore.exportToDownloads(activity, mediaFile, relPath);
            } catch (Throwable t) {
                Logger.e(t);
            }
            final VaultMediaStore.ExportResult finalRes = res;
            MainThread.post(() -> {
                if (activity.isFinishing() || (dismissed != null && dismissed.get())) return;
                if (finalRes == null) {
                    if (sheet != null) sheet.showToast(Translator.get(Keys.DeletedExportFailed));
                    return;
                }
                if (finalRes.contentUri != null) {
                    try {
                        Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                        viewIntent.setDataAndType(finalRes.contentUri, finalRes.mimeType);
                        viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        activity.startActivity(viewIntent);
                        return;
                    } catch (Throwable ignored) {}
                }
                if (sheet != null) {
                    sheet.showToast(Translator.get(Keys.DeletedMediaSavedTo, finalRes.displayTarget));
                }
            });
        });
    }
}
