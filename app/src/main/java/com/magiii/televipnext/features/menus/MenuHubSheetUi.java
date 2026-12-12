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

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Shared grouped action-row and footer builders used by {@link ChatToolsHubSheet} and
 * {@link MessageActionsHubSheet} so hub sheets share identical spacing, badges, RTL alignment,
 * press-scale feedback, and chrome.
 */
final class MenuHubSheetUi {

    private MenuHubSheetUi() {}

    static final class GridActionItem {
        final String label;
        final String badgeText;
        final int iconType;
        final int accentColor;
        final boolean danger;
        final BooleanSupplier pinnedGetter;
        final BooleanSupplier onTogglePin;
        final Runnable onClick;

        GridActionItem(
                String label,
                String badgeText,
                int iconType,
                int accentColor,
                boolean danger,
                BooleanSupplier pinnedGetter,
                BooleanSupplier onTogglePin,
                Runnable onClick) {
            this.label = label;
            this.badgeText = badgeText;
            this.iconType = iconType;
            this.accentColor = accentColor;
            this.danger = danger;
            this.pinnedGetter = pinnedGetter;
            this.onTogglePin = onTogglePin;
            this.onClick = onClick;
        }
    }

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

    static void addActionGrid(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            List<GridActionItem> items) {
        if (items == null || items.isEmpty()) return;

        LinearLayout grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 12));

        int colGap = UiSheetComponents.dp(activity, 8);
        int rowGap = UiSheetComponents.dp(activity, 8);

        for (int i = 0; i < items.size(); i += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

            View leftTile = buildGridTile(activity, sheet, p, mediumTf, rtl, items.get(i));
            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            row.addView(leftTile, leftLp);

            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            rightLp.setMarginStart(colGap);
            if (i + 1 < items.size()) {
                View rightTile = buildGridTile(activity, sheet, p, mediumTf, rtl, items.get(i + 1));
                row.addView(rightTile, rightLp);
            } else {
                View spacer = new View(activity);
                row.addView(spacer, rightLp);
            }

            LinearLayout.LayoutParams rowLp = UiSheetComponents.matchWrap();
            if (i + 2 < items.size()) {
                rowLp.bottomMargin = rowGap;
            }
            grid.addView(row, rowLp);
        }
        card.addView(grid, UiSheetComponents.matchWrap());
    }

    private static View buildGridTile(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            GridActionItem item) {
        final float radius = UiSheetComponents.dp(activity, 12f);
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setMinimumHeight(UiSheetComponents.dp(activity, 76));
        int tilePad = UiSheetComponents.dp(activity, 11);
        tile.setPadding(tilePad, tilePad, tilePad, tilePad);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(tile);

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        int tint = item.danger ? p.tokens.dangerRed : item.accentColor;
        ImageView iconView = new ImageView(activity);
        int softBg = ContrastGuard.withAlpha(tint, p.light ? 26 : 44);
        iconView.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, softBg, UiSheetComponents.dp(activity, 8), item.iconType, tint));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 28), UiSheetComponents.dp(activity, 28));

        View spacer = new View(activity);
        LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);

        TextView pillTv = null;
        if (item.badgeText != null && !item.badgeText.trim().isEmpty()) {
            pillTv = new TextView(activity);
            pillTv.setText(item.badgeText.trim());
            pillTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            pillTv.setTypeface(mediumTf);
            pillTv.setTextColor(p.tokens.accentText);
            pillTv.setSingleLine(true);
            pillTv.setMaxWidth(UiSheetComponents.dp(activity, 64));
            pillTv.setEllipsize(TextUtils.TruncateAt.END);
            pillTv.setPadding(
                    UiSheetComponents.dp(activity, 6),
                    UiSheetComponents.dp(activity, 2),
                    UiSheetComponents.dp(activity, 6),
                    UiSheetComponents.dp(activity, 2));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            bg.setColor(p.accentSoft);
            pillTv.setBackground(bg);
        }

        final TextView pinBadge;
        if (item.pinnedGetter != null && item.onTogglePin != null) {
            pinBadge = new TextView(activity);
            pinBadge.setText(Translator.get(Keys.MenuHubPinned));
            pinBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            pinBadge.setTypeface(mediumTf);
            pinBadge.setTextColor(p.tokens.onAccentText);
            pinBadge.setSingleLine(true);
            pinBadge.setPadding(
                    UiSheetComponents.dp(activity, 7),
                    UiSheetComponents.dp(activity, 2),
                    UiSheetComponents.dp(activity, 7),
                    UiSheetComponents.dp(activity, 2));
            GradientDrawable pinBg = new GradientDrawable();
            pinBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            pinBg.setColor(p.accentBlue);
            pinBadge.setBackground(pinBg);
        } else {
            pinBadge = null;
        }

        final java.util.function.Consumer<Boolean> applyPinStyle = pinned -> {
            boolean isPinned = Boolean.TRUE.equals(pinned);
            if (isPinned) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(radius);
                bg.setColor(ContrastGuard.withAlpha(p.accentBlue, p.light ? 18 : 28));
                bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 1f)), p.accentBlue);
                tile.setBackground(bg);
            } else {
                tile.setBackground(UiDesign.createInsetSurfaceDrawable(p, radius));
            }
            if (pinBadge != null) {
                pinBadge.setVisibility(isPinned ? View.VISIBLE : View.GONE);
            }
        };
        applyPinStyle.accept(item.pinnedGetter != null && item.pinnedGetter.getAsBoolean());

        if (rtl) {
            if (pinBadge != null) {
                LinearLayout.LayoutParams pLp = UiSheetComponents.wrapWrap();
                pLp.rightMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(pinBadge, pLp);
            }
            if (pillTv != null) {
                LinearLayout.LayoutParams bLp = UiSheetComponents.wrapWrap();
                bLp.rightMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(pillTv, bLp);
            }
            topRow.addView(spacer, spacerLp);
            topRow.addView(iconView, iconLp);
        } else {
            topRow.addView(iconView, iconLp);
            topRow.addView(spacer, spacerLp);
            if (pillTv != null) {
                LinearLayout.LayoutParams bLp = UiSheetComponents.wrapWrap();
                bLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(pillTv, bLp);
            }
            if (pinBadge != null) {
                LinearLayout.LayoutParams pLp = UiSheetComponents.wrapWrap();
                pLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(pinBadge, pLp);
            }
        }
        tile.addView(topRow, UiSheetComponents.matchWrap());

        TextView titleTv = new TextView(activity);
        titleTv.setText(item.label);
        titleTv.setTextColor(item.danger ? p.tokens.dangerRed : p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1.0f);
        LinearLayout.LayoutParams titleLp = UiSheetComponents.matchWrap();
        titleLp.topMargin = UiSheetComponents.dp(activity, 8);
        tile.addView(titleTv, titleLp);

        if (item.onTogglePin != null) {
            Runnable togglePinAction = () -> {
                boolean nowPinned = item.onTogglePin.getAsBoolean();
                applyPinStyle.accept(nowPinned);
                sheet.showToast(Translator.get(nowPinned ? Keys.MenuHubPinnedToast : Keys.MenuHubUnpinnedToast));
            };
            if (pinBadge != null) {
                pinBadge.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePinAction.run();
                });
            }
            tile.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                togglePinAction.run();
                return true;
            });
        }

        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sheet.dismiss();
            if (item.onClick != null) {
                item.onClick.run();
            }
        });
        return tile;
    }

    static void addPinHintFooter(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            boolean rtl) {
        TextView hintTv = new TextView(activity);
        hintTv.setText(Translator.get(Keys.MenuHubPinHint));
        hintTv.setTextColor(p.textMuted);
        hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        hintTv.setGravity(Gravity.CENTER);
        hintTv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams lp = UiSheetComponents.topMarginLp(activity, 10);
        lp.leftMargin = UiSheetComponents.dp(activity, 8);
        lp.rightMargin = UiSheetComponents.dp(activity, 8);
        sheet.content.addView(hintTv, lp);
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
