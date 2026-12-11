package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.MessageMenuSheet;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;

import java.util.function.BooleanSupplier;

/**
 * Shared grouped action-row and footer builders used by {@link ChatToolsHubSheet} and
 * {@link MessageActionsHubSheet} so hub sheets share identical spacing, badges, RTL alignment,
 * press-scale feedback, and chrome.
 */
final class MenuHubSheetUi {

    private MenuHubSheetUi() {}

    static LinearLayout createGroupCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String groupTitle,
            int badgeColor,
            int iconType) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, groupTitle, badgeColor, iconType));
        return card;
    }

    static void addHubActionRow(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            String badgeText,
            int iconType,
            int accentColor,
            boolean danger,
            BooleanSupplier pinnedGetter,
            BooleanSupplier onTogglePin,
            Runnable onClick) {
        card.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
        row.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        UiDesign.attachPressScale(row);

        int tint = danger ? p.tokens.dangerRed : accentColor;
        ImageView iconView = new ImageView(activity);
        int softBg = ContrastGuard.withAlpha(tint, p.light ? 26 : 44);
        iconView.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, softBg, UiSheetComponents.dp(activity, 8), iconType, tint));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 30), UiSheetComponents.dp(activity, 30));

        TextView titleTv = new TextView(activity);
        titleTv.setText(label);
        titleTv.setTextColor(danger ? p.tokens.dangerRed : p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        if (danger) {
            titleTv.setTypeface(mediumTf);
        }
        titleTv.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView pillTv = null;
        LinearLayout.LayoutParams pillLp = null;
        if (badgeText != null && !badgeText.trim().isEmpty()) {
            pillTv = new TextView(activity);
            pillTv.setText(badgeText.trim());
            pillTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            pillTv.setTypeface(mediumTf);
            pillTv.setTextColor(p.tokens.accentText);
            pillTv.setSingleLine(true);
            pillTv.setPadding(
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 3),
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 3));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(UiSheetComponents.dp(activity, 10));
            bg.setColor(p.accentSoft);
            pillTv.setBackground(bg);
            pillLp = UiSheetComponents.wrapWrap();
        }

        TextView pinChip = null;
        LinearLayout.LayoutParams pinChipLp = null;
        Runnable syncPinChip = null;
        if (pinnedGetter != null && onTogglePin != null) {
            final float chipRadius = UiSheetComponents.dp(activity, 10f);
            final TextView chip = new TextView(activity);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setMinimumHeight(UiSheetComponents.dp(activity, 28));
            chip.setPadding(
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 4),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 4));
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
            UiDesign.attachPressScale(chip);

            final String pinText = Translator.get(Keys.MenuHubPlacePin);
            final String pinnedText = Translator.get(Keys.MenuHubPinned);
            final java.util.function.Consumer<Boolean> applyPinStyle = pinned -> {
                boolean isPinned = Boolean.TRUE.equals(pinned);
                chip.setText(isPinned ? pinnedText : pinText);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(chipRadius);
                bg.setColor(isPinned ? p.accentBlue : p.accentSoft);
                chip.setBackground(bg);
                chip.setTextColor(isPinned ? p.tokens.onAccentText : p.textSecondary);
            };
            applyPinStyle.accept(pinnedGetter.getAsBoolean());
            syncPinChip = () -> applyPinStyle.accept(pinnedGetter.getAsBoolean());

            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                boolean nowPinned = onTogglePin.getAsBoolean();
                applyPinStyle.accept(nowPinned);
            });
            pinChip = chip;
            pinChipLp = UiSheetComponents.wrapWrap();
        }

        if (rtl) {
            if (pinChip != null) {
                pinChipLp.rightMargin = UiSheetComponents.dp(activity, 8);
                row.addView(pinChip, pinChipLp);
            }
            if (pillTv != null) {
                pillLp.rightMargin = UiSheetComponents.dp(activity, 8);
                row.addView(pillTv, pillLp);
            }
            iconLp.leftMargin = UiSheetComponents.dp(activity, 12);
            row.addView(titleTv, titleLp);
            row.addView(iconView, iconLp);
        } else {
            iconLp.rightMargin = UiSheetComponents.dp(activity, 12);
            row.addView(iconView, iconLp);
            row.addView(titleTv, titleLp);
            if (pillTv != null) {
                pillLp.leftMargin = UiSheetComponents.dp(activity, 8);
                row.addView(pillTv, pillLp);
            }
            if (pinChip != null) {
                pinChipLp.leftMargin = UiSheetComponents.dp(activity, 8);
                row.addView(pinChip, pinChipLp);
            }
        }

        if (onTogglePin != null && syncPinChip != null) {
            final Runnable restyle = syncPinChip;
            row.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                onTogglePin.getAsBoolean();
                restyle.run();
                return true;
            });
        }

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sheet.dismiss();
            if (onClick != null) {
                onClick.run();
            }
        });
        card.addView(row, UiSheetComponents.matchWrap());
    }

    static void addCustomizeFooter(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf) {
        TextView btn = UiSheetComponents.createActionButton(
                activity, p, mediumTf,
                Translator.get(Keys.MenuHubCustomize),
                UiSheetComponents.BUTTON_SECONDARY);
        btn.setOnClickListener(v -> {
            sheet.dismiss();
            MessageMenuSheet.show(activity, p, null);
        });
        sheet.content.addView(btn, UiSheetComponents.topMarginLp(activity, 12));
    }
}
