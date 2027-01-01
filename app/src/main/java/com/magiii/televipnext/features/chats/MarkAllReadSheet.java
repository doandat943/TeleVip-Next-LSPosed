package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.List;

/**
 * Bottom sheet offering 4 one-tap bulk "Mark as Read" actions grouped by Personal, Bots,
 * Channels, and Groups, with live unread counts, Ghost Mode notice, and confirmation dialog.
 */
public final class MarkAllReadSheet {

    private MarkAllReadSheet() {}

    public static void show(Activity activity, int account) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            List<MarkAllReadEngine.DialogCandidate> candidates =
                    MarkAllReadEngine.collectUnreadCandidates(account);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MarkAllRead),
                    Translator.get(Keys.MarkAllReadDesc),
                    0.78f, 520);

            if (GhostPolicy.isAnyGhostActiveFast()) {
                LinearLayout ghostCard = UiSheetComponents.createCard(activity, p);
                TextView noteTv = new TextView(activity);
                noteTv.setText(Translator.get(Keys.MarkAllReadGhostNote));
                noteTv.setTextColor(p.textSecondary);
                noteTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                noteTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
                noteTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                noteTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams nLp = UiSheetComponents.matchWrap();
                nLp.setMargins(
                        UiSheetComponents.dp(activity, 16),
                        UiSheetComponents.dp(activity, 12),
                        UiSheetComponents.dp(activity, 16),
                        UiSheetComponents.dp(activity, 12));
                ghostCard.addView(noteTv, nLp);
                LinearLayout.LayoutParams gLp = UiSheetComponents.matchWrap();
                gLp.bottomMargin = UiSheetComponents.dp(activity, 12);
                sheet.content.addView(ghostCard, gLp);
            }

            LinearLayout card = UiSheetComponents.createCard(activity, p);
            addCategoryRow(activity, sheet, p, mediumTf, rtl, card, account,
                    MarkAllReadEngine.Category.PERSONAL, Keys.MarkAllReadPersonal,
                    0xFF3B82F6, UiVectorIcons.ICON_MESSAGES, candidates, false);
            addCategoryRow(activity, sheet, p, mediumTf, rtl, card, account,
                    MarkAllReadEngine.Category.BOTS, Keys.MarkAllReadBots,
                    0xFF8B5CF6, UiVectorIcons.ICON_SPARKLES, candidates, true);
            addCategoryRow(activity, sheet, p, mediumTf, rtl, card, account,
                    MarkAllReadEngine.Category.CHANNELS, Keys.MarkAllReadChannels,
                    0xFF0EA5E9, UiVectorIcons.ICON_TELEGRAM, candidates, true);
            addCategoryRow(activity, sheet, p, mediumTf, rtl, card, account,
                    MarkAllReadEngine.Category.GROUPS, Keys.MarkAllReadGroups,
                    0xFF10B981, UiVectorIcons.ICON_CONNECTIONS, candidates, true);

            sheet.content.addView(card, UiSheetComponents.matchWrap());
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void addCategoryRow(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            int account,
            MarkAllReadEngine.Category category,
            String labelKey,
            int accentColor,
            int vectorIcon,
            List<MarkAllReadEngine.DialogCandidate> allCandidates,
            boolean withDivider) {
        if (withDivider) {
            card.addView(UiSheetComponents.createDivider(activity, p, 64));
        }

        final List<MarkAllReadEngine.DialogCandidate> targets =
                MarkAllReadEngine.filterCategory(allCandidates, category);
        final int count = targets.size();
        final String label = Translator.get(labelKey);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 58));
        row.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        UiDesign.attachPressScale(row);

        ImageView iconView = new ImageView(activity);
        int bgTint = (accentColor & 0x00FFFFFF) | (p.light ? 0x1A000000 : 0x29000000);
        iconView.setImageDrawable(UiVectorIcons.badgeDrawable(
                false, bgTint, UiSheetComponents.dp(activity, 11), vectorIcon, accentColor));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 36), UiSheetComponents.dp(activity, 36));
        if (rtl) {
            iconLp.leftMargin = UiSheetComponents.dp(activity, 12);
        } else {
            iconLp.rightMargin = UiSheetComponents.dp(activity, 12);
        }
        row.addView(iconView, iconLp);

        TextView titleTv = new TextView(activity);
        titleTv.setText(label);
        titleTv.setTextColor(count > 0 ? p.textPrimary : p.textSecondary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(titleTv, titleLp);

        TextView badgeTv = new TextView(activity);
        badgeTv.setText(count > 0
                ? Translator.get(Keys.MarkAllReadUnreadCount, count)
                : Translator.get(Keys.MarkAllReadAllRead));
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        badgeTv.setTypeface(mediumTf);
        badgeTv.setTextColor(count > 0 ? accentColor : p.textSecondary);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(UiSheetComponents.dp(activity, 12));
        badgeBg.setColor(count > 0 ? bgTint : ((p.textSecondary & 0x00FFFFFF) | 0x1A000000));
        badgeTv.setBackground(badgeBg);
        badgeTv.setPadding(
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 5),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 5));
        LinearLayout.LayoutParams badgeLp = UiSheetComponents.wrapWrap();
        if (rtl) {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 8);
        } else {
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 8);
        }
        row.addView(badgeTv, badgeLp);

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (count == 0) {
                Toast.makeText(activity, Translator.get(Keys.MarkAllReadEmptyToast), Toast.LENGTH_SHORT).show();
                return;
            }
            if (MarkAllReadEngine.isRunning(account)) {
                Toast.makeText(activity, Translator.get(Keys.MarkAllReadBusyToast), Toast.LENGTH_SHORT).show();
                return;
            }
            new UiDialog.Builder(activity)
                    .setPalette(p)
                    .setTitle(Translator.get(Keys.MarkAllReadConfirmTitle))
                    .setMessage(Translator.get(Keys.MarkAllReadConfirmBody, count, label))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .setPositiveButton(Translator.get(Keys.CommonConfirm), () -> {
                        sheet.dismiss();
                        boolean started = MarkAllReadEngine.markCategoryAsRead(account, targets, null);
                        if (!started) {
                            Toast.makeText(activity, Translator.get(Keys.MarkAllReadBusyToast), Toast.LENGTH_SHORT).show();
                        } else if (count > MarkAllReadEngine.BATCH_SIZE) {
                            Toast.makeText(
                                    activity,
                                    Translator.get(Keys.MarkAllReadStartedToast, count),
                                    Toast.LENGTH_SHORT).show();
                        }
                    })
                    .show();
        });

        card.addView(row, UiSheetComponents.matchWrap());
    }
}
