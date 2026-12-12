package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.virtuals.messenger.LocaleController;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Shared interactive UI builders for TeleVip Next's Main, Chat, and Message Hubs:
 * unified {@code TeleVip Next Items} &amp; {@code Telegram Items} 2-column tiles with brand
 * visual distinction, inline position-reordering arrows, Pin/Hide/Show controls, and
 * collapsible categorized bottom drawers.
 */
final class MenuHubSheetUi {

    static final int TELEGRAM_BRAND_BLUE = 0xFF229ED9;

    private MenuHubSheetUi() {}

    static final class GridActionItem {
        final String label;
        final String badgeText;
        final int iconType;
        final int accentColor;
        final boolean danger;
        final boolean isTelegramNative;
        final boolean showSourceTag;
        final boolean canMoveEarlier;
        final boolean canMoveLater;
        final BooleanSupplier pinnedGetter;
        final BooleanSupplier onTogglePin;
        final Runnable onHide;
        final Runnable onRestore;
        final Runnable onMoveEarlier;
        final Runnable onMoveLater;
        final Runnable onMoveToFirst;
        final Runnable onMoveToLast;
        final Runnable onClick;

        GridActionItem(
                String label,
                String badgeText,
                int iconType,
                int accentColor,
                boolean danger,
                boolean isTelegramNative,
                boolean showSourceTag,
                boolean canMoveEarlier,
                boolean canMoveLater,
                BooleanSupplier pinnedGetter,
                BooleanSupplier onTogglePin,
                Runnable onHide,
                Runnable onRestore,
                Runnable onMoveEarlier,
                Runnable onMoveLater,
                Runnable onMoveToFirst,
                Runnable onMoveToLast,
                Runnable onClick) {
            this.label = label;
            this.badgeText = badgeText;
            this.iconType = iconType;
            this.accentColor = accentColor;
            this.danger = danger;
            this.isTelegramNative = isTelegramNative;
            this.showSourceTag = showSourceTag;
            this.canMoveEarlier = canMoveEarlier;
            this.canMoveLater = canMoveLater;
            this.pinnedGetter = pinnedGetter;
            this.onTogglePin = onTogglePin;
            this.onHide = onHide;
            this.onRestore = onRestore;
            this.onMoveEarlier = onMoveEarlier;
            this.onMoveLater = onMoveLater;
            this.onMoveToFirst = onMoveToFirst;
            this.onMoveToLast = onMoveToLast;
            this.onClick = onClick;
        }
    }

    static final class DrawerSection {
        final String id;
        final String title;
        final String subtitle;
        final boolean useBrandEmblem;
        final int badgeColor;
        final int iconType;
        final int count;
        final Consumer<LinearLayout> bodyPopulator;

        DrawerSection(
                String id,
                String title,
                String subtitle,
                boolean useBrandEmblem,
                int badgeColor,
                int iconType,
                int count,
                Consumer<LinearLayout> bodyPopulator) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.useBrandEmblem = useBrandEmblem;
            this.badgeColor = badgeColor;
            this.iconType = iconType;
            this.count = count;
            this.bodyPopulator = bodyPopulator;
        }
    }

    static void configureEditHeader(
            UiBottomSheet sheet,
            UiDesign.Palette p,
            String normalSubtitle,
            boolean editMode,
            Runnable onToggleEditMode) {
        if (sheet == null || p == null) return;
        sheet.setRootHeader(
                PopupMenuStyler.HUB_BRAND_TITLE,
                editMode ? Translator.get(Keys.MenuHubEditSubtitle) : normalSubtitle);
        sheet.setRootLeftAction(
                editMode
                        ? UiDesign.UiIcons.checkIcon(p.tokens.onAccentText)
                        : UiDesign.UiIcons.slidersIcon(p.textSecondary),
                Translator.get(editMode ? Keys.Done : Keys.MenuHubCustomize),
                editMode,
                onToggleEditMode);
    }

    static void addCustomizeControlCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            UiSheetComponents.IntGetter modeGetter,
            UiSheetComponents.IntSetter modeSetter,
            boolean hasCustomizations,
            Runnable onReset) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        String[] modeLabels = {
                Translator.get(Keys.MenuHubModeHub),
                Translator.get(Keys.MenuHubModeFlat)
        };
        UiSheetComponents.addChipSelectorRow(
                activity, p, mediumTf, rtl, card,
                Translator.get(Keys.MenuHubLayoutMode),
                modeLabels,
                modeGetter,
                idx -> {
                    int prev = modeGetter.get();
                    modeSetter.set(idx);
                    if (idx == MenuHubConfig.MODE_FLAT && prev != MenuHubConfig.MODE_FLAT) {
                        sheet.showToast(Translator.get(Keys.MenuHubFlatModeToast));
                    }
                },
                false);

        if (hasCustomizations && onReset != null) {
            LinearLayout resetWrap = new LinearLayout(activity);
            resetWrap.setOrientation(LinearLayout.VERTICAL);
            resetWrap.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    0,
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 14));
            TextView resetBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.MenuHubResetPins),
                    UiSheetComponents.BUTTON_SECONDARY);
            resetBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.showToast(Translator.get(Keys.MenuHubResetDoneToast));
                onReset.run();
            });
            resetWrap.addView(resetBtn, UiSheetComponents.matchWrap());
            card.addView(resetWrap, UiSheetComponents.matchWrap());
        }
        sheet.content.addView(card, UiSheetComponents.matchWrap());
    }

    static LinearLayout createBrandGroupCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            boolean useBrandEmblem,
            int badgeColor,
            int iconType,
            String countLabel,
            String hintText) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, TextUtils.isEmpty(hintText) ? 8 : 6));

        ImageView badge = createSectionBadge(activity, p, useBrandEmblem, badgeColor, iconType);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 22), UiSheetComponents.dp(activity, 22));

        TextView headerTv = new TextView(activity);
        headerTv.setText(title);
        headerTv.setTextColor(useBrandEmblem ? p.tokens.accentText : resolveTelegramTextColor(p));
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        headerTv.setTypeface(mediumTf);
        headerTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        headerTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        headerTv.setSingleLine(true);
        headerTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView countPill = null;
        if (!TextUtils.isEmpty(countLabel)) {
            countPill = new TextView(activity);
            countPill.setText(countLabel);
            countPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            countPill.setTypeface(mediumTf);
            countPill.setTextColor(useBrandEmblem ? p.tokens.accentText : resolveTelegramTextColor(p));
            countPill.setSingleLine(true);
            countPill.setPadding(
                    UiSheetComponents.dp(activity, 9),
                    UiSheetComponents.dp(activity, 3),
                    UiSheetComponents.dp(activity, 9),
                    UiSheetComponents.dp(activity, 3));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
            cBg.setColor(useBrandEmblem
                    ? p.accentSoft
                    : ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 24 : 38));
            countPill.setBackground(cBg);
        }

        if (rtl) {
            if (countPill != null) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.rightMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(countPill, cLp);
            }
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 10);
            headerRow.addView(headerTv, titleLp);
            headerRow.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 10);
            headerRow.addView(badge, badgeLp);
            headerRow.addView(headerTv, titleLp);
            if (countPill != null) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.leftMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(countPill, cLp);
            }
        }
        card.addView(headerRow, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(hintText)) {
            TextView hintTv = new TextView(activity);
            hintTv.setText(hintText);
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hintTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hLp = UiSheetComponents.matchWrap();
            hLp.setMargins(
                    UiSheetComponents.dp(activity, 16),
                    0,
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 6));
            card.addView(hintTv, hLp);
        }
        return card;
    }

    static LinearLayout createGroupCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String groupTitle,
            int badgeColor,
            int iconType) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, groupTitle, badgeColor, iconType));
        return card;
    }

    private static ImageView createSectionBadge(
            Activity activity,
            UiDesign.Palette p,
            boolean useBrandEmblem,
            int badgeColor,
            int iconType) {
        ImageView badge = new ImageView(activity);
        if (useBrandEmblem) {
            badge.setImageDrawable(UiDesign.UiIcons.brandEmblemDrawable(
                    p, UiSheetComponents.dp(activity, 6)));
        } else {
            badge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                    p, badgeColor, UiSheetComponents.dp(activity, 6),
                    iconType, ContrastGuard.bestOnColor(badgeColor)));
        }
        return badge;
    }

    private static int resolveTelegramTextColor(UiDesign.Palette p) {
        return p.light ? 0xFF0E76A8 : 0xFF56C3F5;
    }

    static void addEmptyVisibleCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            boolean rtl,
            boolean topMargin) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        TextView tv = new TextView(activity);
        tv.setText(Translator.get(Keys.MenuHubAllHiddenHint));
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1f);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        int padH = UiSheetComponents.dp(activity, 16);
        int padV = UiSheetComponents.dp(activity, 14);
        tv.setPadding(padH, padV, padH, padV);
        card.addView(tv, UiSheetComponents.matchWrap());
        sheet.content.addView(card,
                topMargin ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
    }

    static void addInlineCardHint(
            Activity activity,
            LinearLayout card,
            UiDesign.Palette p,
            boolean rtl,
            String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1f);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14));
        card.addView(tv, UiSheetComponents.matchWrap());
    }

    static void addActionGrid(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            List<GridActionItem> items,
            boolean editMode) {
        addActionGrid(activity, sheet, p, mediumTf, rtl, card, items, editMode, false);
    }

    static void addActionGrid(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            List<GridActionItem> items,
            boolean editMode,
            boolean disabledStyle) {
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

            View leftTile = buildGridTile(
                    activity, sheet, p, mediumTf, rtl, items.get(i), editMode, disabledStyle);
            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            row.addView(leftTile, leftLp);

            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            rightLp.setMarginStart(colGap);
            if (i + 1 < items.size()) {
                View rightTile = buildGridTile(
                        activity, sheet, p, mediumTf, rtl, items.get(i + 1), editMode, disabledStyle);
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
            GridActionItem item,
            boolean editMode,
            boolean disabledStyle) {
        final float radius = UiSheetComponents.dp(activity, 12f);
        final boolean isTg = item.isTelegramNative;
        final boolean hasMoveControls = editMode && (item.onMoveEarlier != null || item.onMoveLater != null);
        final boolean hasBottomControls = editMode && (item.onTogglePin != null || item.onHide != null || item.onRestore != null);

        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setMinimumHeight(UiSheetComponents.dp(activity, editMode ? 104 : 78));
        int tilePad = UiSheetComponents.dp(activity, 11);
        tile.setPadding(tilePad, tilePad, tilePad, tilePad);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(tile);

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        int tint = isTg
                ? TELEGRAM_BRAND_BLUE
                : (item.danger ? p.tokens.dangerRed : item.accentColor);
        ImageView iconView = new ImageView(activity);
        int softBg = ContrastGuard.withAlpha(
                tint,
                disabledStyle ? (p.light ? 16 : 28) : (p.light ? 28 : 46));
        iconView.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, softBg, UiSheetComponents.dp(activity, 8),
                isTg ? UiDesign.ICON_TELEGRAM : item.iconType,
                tint));
        if (disabledStyle) {
            iconView.setAlpha(0.68f);
        }
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 28), UiSheetComponents.dp(activity, 28));

        View spacer = new View(activity);
        LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);

        View topRightCluster = null;
        if (hasMoveControls) {
            topRightCluster = buildMoveArrowsCluster(activity, p, rtl, item);
        }

        TextView originPill = null;
        if (item.showSourceTag && !hasMoveControls) {
            originPill = buildSourcePill(activity, p, mediumTf, isTg);
        }

        TextView pillTv = null;
        if (!hasMoveControls && item.badgeText != null && !item.badgeText.trim().isEmpty()) {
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

        final TextView topPinBadge;
        if (!editMode && item.pinnedGetter != null && item.onTogglePin != null) {
            topPinBadge = new TextView(activity);
            topPinBadge.setText(Translator.get(Keys.MenuHubPinned));
            topPinBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            topPinBadge.setTypeface(mediumTf);
            topPinBadge.setTextColor(p.tokens.onAccentText);
            topPinBadge.setSingleLine(true);
            topPinBadge.setPadding(
                    UiSheetComponents.dp(activity, 7),
                    UiSheetComponents.dp(activity, 2),
                    UiSheetComponents.dp(activity, 7),
                    UiSheetComponents.dp(activity, 2));
            GradientDrawable pinBg = new GradientDrawable();
            pinBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            pinBg.setColor(p.accentBlue);
            topPinBadge.setBackground(pinBg);
        } else {
            topPinBadge = null;
        }

        if (rtl) {
            if (topRightCluster != null) {
                LinearLayout.LayoutParams mLp = UiSheetComponents.wrapWrap();
                mLp.rightMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(topRightCluster, mLp);
            }
            if (topPinBadge != null) {
                LinearLayout.LayoutParams pLp = UiSheetComponents.wrapWrap();
                pLp.rightMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(topPinBadge, pLp);
            }
            if (pillTv != null) {
                LinearLayout.LayoutParams bLp = UiSheetComponents.wrapWrap();
                bLp.rightMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(pillTv, bLp);
            }
            if (originPill != null) {
                LinearLayout.LayoutParams oLp = UiSheetComponents.wrapWrap();
                oLp.rightMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(originPill, oLp);
            }
            topRow.addView(spacer, spacerLp);
            topRow.addView(iconView, iconLp);
        } else {
            topRow.addView(iconView, iconLp);
            topRow.addView(spacer, spacerLp);
            if (originPill != null) {
                LinearLayout.LayoutParams oLp = UiSheetComponents.wrapWrap();
                oLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(originPill, oLp);
            }
            if (pillTv != null) {
                LinearLayout.LayoutParams bLp = UiSheetComponents.wrapWrap();
                bLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(pillTv, bLp);
            }
            if (topPinBadge != null) {
                LinearLayout.LayoutParams pLp = UiSheetComponents.wrapWrap();
                pLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(topPinBadge, pLp);
            }
            if (topRightCluster != null) {
                LinearLayout.LayoutParams mLp = UiSheetComponents.wrapWrap();
                mLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(topRightCluster, mLp);
            }
        }
        tile.addView(topRow, UiSheetComponents.matchWrap());

        if (item.showSourceTag && hasMoveControls) {
            TextView sourceSubTv = new TextView(activity);
            sourceSubTv.setText(Translator.get(isTg ? Keys.MenuHubSourceTelegram : Keys.MenuHubSourceTeleVip));
            sourceSubTv.setTextColor(isTg ? resolveTelegramTextColor(p) : p.tokens.accentText);
            sourceSubTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            sourceSubTv.setTypeface(mediumTf);
            sourceSubTv.setSingleLine(true);
            sourceSubTv.setEllipsize(TextUtils.TruncateAt.END);
            sourceSubTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sourceSubTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
            sLp.topMargin = UiSheetComponents.dp(activity, 7);
            tile.addView(sourceSubTv, sLp);
        }

        TextView titleTv = new TextView(activity);
        titleTv.setText(item.label);
        titleTv.setTextColor(disabledStyle
                ? p.textSecondary
                : (item.danger ? p.tokens.dangerRed : p.textPrimary));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1.0f);
        LinearLayout.LayoutParams titleLp = UiSheetComponents.matchWrap();
        titleLp.topMargin = UiSheetComponents.dp(activity, (item.showSourceTag && hasMoveControls) ? 2 : 8);
        tile.addView(titleTv, titleLp);

        final TextView editPinBtn;
        if (hasBottomControls) {
            View pushSpacer = new View(activity);
            tile.addView(pushSpacer, new LinearLayout.LayoutParams(1, 0, 1f));

            LinearLayout ctrlRow = new LinearLayout(activity);
            ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
            ctrlRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout.LayoutParams ctrlLp = UiSheetComponents.matchWrap();
            ctrlLp.topMargin = UiSheetComponents.dp(activity, 10);

            if (item.onRestore != null) {
                editPinBtn = null;
                TextView restoreBtn = buildMiniControlPill(
                        activity, p, mediumTf,
                        "+ " + Translator.get(Keys.MenuHubShowAction));
                float pillR = UiSheetComponents.dp(activity, 8f);
                GradientDrawable rBg = new GradientDrawable();
                rBg.setCornerRadius(pillR);
                if (isTg) {
                    rBg.setColor(ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 26 : 40));
                    rBg.setStroke(
                            Math.max(1, UiSheetComponents.dp(activity, 1f)),
                            ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, 110));
                    restoreBtn.setTextColor(resolveTelegramTextColor(p));
                } else {
                    rBg.setColor(p.accentSoft);
                    rBg.setStroke(
                            Math.max(1, UiSheetComponents.dp(activity, 1f)),
                            ContrastGuard.withAlpha(p.accentBlue, 90));
                    restoreBtn.setTextColor(p.tokens.accentText);
                }
                restoreBtn.setBackground(rBg);
                restoreBtn.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    sheet.showToast(Translator.get(isTg
                            ? Keys.MenuHubNativeRestoredToast
                            : Keys.MenuHubRestoredToast));
                    item.onRestore.run();
                });
                ctrlRow.addView(restoreBtn, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                if (item.onTogglePin != null) {
                    editPinBtn = buildMiniControlPill(activity, p, mediumTf, "");
                    ctrlRow.addView(editPinBtn, new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                } else {
                    editPinBtn = null;
                }

                if (item.onHide != null) {
                    TextView editHideBtn = buildMiniControlPill(
                            activity, p, mediumTf, Translator.get(Keys.MenuHubHideAction));
                    editHideBtn.setTextColor(p.textSecondary);
                    float pillR = UiSheetComponents.dp(activity, 8f);
                    GradientDrawable hideBg = new GradientDrawable();
                    hideBg.setCornerRadius(pillR);
                    hideBg.setColor(p.nativeChipBg);
                    hideBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 1f)), p.nativeChipBorder);
                    editHideBtn.setBackground(hideBg);
                    LinearLayout.LayoutParams hideLp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (editPinBtn != null) {
                        hideLp.setMarginStart(UiSheetComponents.dp(activity, 6));
                    }
                    ctrlRow.addView(editHideBtn, hideLp);
                    editHideBtn.setOnClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        sheet.showToast(Translator.get(isTg
                                ? Keys.MenuHubNativeHiddenToast
                                : Keys.MenuHubHiddenToast));
                        item.onHide.run();
                    });
                }
            }
            tile.addView(ctrlRow, ctrlLp);
        } else {
            editPinBtn = null;
        }

        final Consumer<Boolean> applyPinStyle = pinned -> {
            boolean isPinned = Boolean.TRUE.equals(pinned);
            if (isPinned) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(radius);
                bg.setColor(ContrastGuard.withAlpha(p.accentBlue, p.light ? 18 : 28));
                bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 1f)), p.accentBlue);
                tile.setBackground(bg);
            } else if (disabledStyle) {
                GradientDrawable mutedBg = new GradientDrawable();
                mutedBg.setCornerRadius(radius);
                if (isTg) {
                    mutedBg.setColor(ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 8 : 14));
                    mutedBg.setStroke(
                            Math.max(1, UiSheetComponents.dp(activity, 1f)),
                            ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 45 : 65));
                } else {
                    mutedBg.setColor(ContrastGuard.withAlpha(p.textMuted, p.light ? 12 : 20));
                    mutedBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 1f)), p.divider);
                }
                tile.setBackground(mutedBg);
            } else if (isTg) {
                GradientDrawable tgBg = new GradientDrawable();
                tgBg.setCornerRadius(radius);
                tgBg.setColor(ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 16 : 26));
                tgBg.setStroke(
                        Math.max(1, UiSheetComponents.dp(activity, 1f)),
                        ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 95 : 120));
                tile.setBackground(tgBg);
            } else {
                tile.setBackground(UiDesign.createInsetSurfaceDrawable(p, radius));
            }
            if (topPinBadge != null) {
                topPinBadge.setVisibility(isPinned ? View.VISIBLE : View.GONE);
            }
            if (editPinBtn != null) {
                float pillR = UiSheetComponents.dp(activity, 8f);
                GradientDrawable pBg = new GradientDrawable();
                pBg.setCornerRadius(pillR);
                if (isPinned) {
                    pBg.setColor(p.accentBlue);
                    editPinBtn.setText(Translator.get(Keys.MenuHubPinned));
                    editPinBtn.setTextColor(p.tokens.onAccentText);
                } else {
                    pBg.setColor(p.accentSoft);
                    editPinBtn.setText(Translator.get(Keys.MenuHubPlacePin));
                    editPinBtn.setTextColor(p.tokens.accentText);
                }
                editPinBtn.setBackground(pBg);
            }
        };
        applyPinStyle.accept(item.pinnedGetter != null && item.pinnedGetter.getAsBoolean());

        if (item.onTogglePin != null) {
            Runnable togglePinAction = () -> {
                boolean nowPinned = item.onTogglePin.getAsBoolean();
                applyPinStyle.accept(nowPinned);
                sheet.showToast(Translator.get(nowPinned ? Keys.MenuHubPinnedToast : Keys.MenuHubUnpinnedToast));
            };
            if (topPinBadge != null) {
                topPinBadge.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePinAction.run();
                });
            }
            if (editPinBtn != null) {
                editPinBtn.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePinAction.run();
                });
            }
            if (editMode) {
                tile.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePinAction.run();
                });
            } else {
                tile.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePinAction.run();
                    return true;
                });
            }
        }

        if (!editMode) {
            tile.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                if (item.onClick != null) {
                    item.onClick.run();
                }
            });
        }
        return tile;
    }

    private static View buildMoveArrowsCluster(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            GridActionItem item) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);

        int size = UiSheetComponents.dp(activity, 26);
        int gap = UiSheetComponents.dp(activity, 4);

        ImageView earlierBtn = buildArrowButton(
                activity, p,
                UiDesign.UiIcons.chevronRight(p.textPrimary, !rtl),
                item.canMoveEarlier && item.onMoveEarlier != null,
                item.onMoveEarlier,
                item.onMoveToFirst);
        box.addView(earlierBtn, new LinearLayout.LayoutParams(size, size));

        ImageView laterBtn = buildArrowButton(
                activity, p,
                UiDesign.UiIcons.chevronRight(p.textPrimary, rtl),
                item.canMoveLater && item.onMoveLater != null,
                item.onMoveLater,
                item.onMoveToLast);
        LinearLayout.LayoutParams laterLp = new LinearLayout.LayoutParams(size, size);
        laterLp.setMarginStart(gap);
        box.addView(laterBtn, laterLp);
        return box;
    }

    private static ImageView buildArrowButton(
            Activity activity,
            UiDesign.Palette p,
            Drawable icon,
            boolean enabled,
            Runnable onClick,
            Runnable onLongClick) {
        float btnRadius = UiSheetComponents.dp(activity, 8f);
        ImageView btn = new ImageView(activity);
        btn.setImageDrawable(icon);
        btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = UiSheetComponents.dp(activity, 5);
        btn.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(btnRadius);
        bg.setColor(p.nativeChipBg);
        bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 1f)), p.nativeChipBorder);
        btn.setBackground(bg);
        btn.setEnabled(enabled);
        btn.setAlpha(enabled ? 1f : 0.28f);
        if (enabled) {
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, btnRadius));
            UiDesign.attachPressScale(btn);
            btn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                onClick.run();
            });
            if (onLongClick != null) {
                btn.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    onLongClick.run();
                    return true;
                });
            }
        }
        return btn;
    }

    private static TextView buildSourcePill(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean isTelegram) {
        TextView pill = new TextView(activity);
        pill.setText(Translator.get(isTelegram ? Keys.MenuHubSourceTelegram : Keys.MenuHubSourceTeleVip));
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        pill.setTypeface(mediumTf);
        pill.setTextColor(isTelegram ? resolveTelegramTextColor(p) : p.tokens.accentText);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setMaxWidth(UiSheetComponents.dp(activity, 86));
        pill.setPadding(
                UiSheetComponents.dp(activity, 6),
                UiSheetComponents.dp(activity, 2),
                UiSheetComponents.dp(activity, 6),
                UiSheetComponents.dp(activity, 2));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(activity, 8));
        bg.setColor(isTelegram
                ? ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 24 : 38)
                : p.accentSoft);
        pill.setBackground(bg);
        return pill;
    }

    private static TextView buildMiniControlPill(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String label) {
        float pillR = UiSheetComponents.dp(activity, 8f);
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMinimumHeight(UiSheetComponents.dp(activity, 28));
        tv.setPadding(
                UiSheetComponents.dp(activity, 6),
                UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 6),
                UiSheetComponents.dp(activity, 4));
        tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, pillR));
        UiDesign.attachPressScale(tv);
        return tv;
    }

    static void addInlineDisabledSection(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parentCard,
            String sectionKey,
            List<GridActionItem> disabledItems,
            boolean editMode,
            boolean defaultExpanded,
            Map<String, Boolean> expandState) {
        if (parentCard == null || disabledItems == null || disabledItems.isEmpty()) return;

        parentCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout disabledZone = new LinearLayout(activity);
        disabledZone.setOrientation(LinearLayout.VERTICAL);
        disabledZone.setBackgroundColor(Color.argb(p.light ? 9 : 18, 0, 0, 0));

        boolean expanded = (expandState != null && expandState.containsKey(sectionKey))
                ? Boolean.TRUE.equals(expandState.get(sectionKey))
                : defaultExpanded;

        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setMinimumHeight(UiSheetComponents.dp(activity, 44));
        headerRow.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 8));
        headerRow.setBackground(UiDesign.createRowRipple(p.ripple));

        View dot = new View(activity);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(p.textMuted);
        dot.setBackground(dotBg);
        int dotSize = UiSheetComponents.dp(activity, 7);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(Keys.MenuHubDisabledSection));
        titleTv.setTextColor(p.textSecondary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        titleTv.setSingleLine(true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        UiDesign.ValuePillBadge pill = UiDesign.createExpandableValuePill(
                activity, p, String.valueOf(disabledItems.size()), rtl);
        GradientDrawable mutedPillBg = new GradientDrawable();
        mutedPillBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
        mutedPillBg.setColor(ContrastGuard.withAlpha(p.textMuted, p.light ? 26 : 36));
        pill.root.setBackground(mutedPillBg);
        pill.label.setTextColor(p.textSecondary);
        pill.chevron.setImageDrawable(UiDesign.UiIcons.chevronDown(p.textSecondary));
        pill.chevron.setRotation(expanded ? 180f : 0f);
        LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

        if (rtl) {
            pillLp.rightMargin = UiSheetComponents.dp(activity, 8);
            dotLp.leftMargin = UiSheetComponents.dp(activity, 8);
            headerRow.addView(pill.root, pillLp);
            headerRow.addView(titleTv, titleLp);
            headerRow.addView(dot, dotLp);
        } else {
            dotLp.rightMargin = UiSheetComponents.dp(activity, 8);
            pillLp.leftMargin = UiSheetComponents.dp(activity, 8);
            headerRow.addView(dot, dotLp);
            headerRow.addView(titleTv, titleLp);
            headerRow.addView(pill.root, pillLp);
        }
        disabledZone.addView(headerRow, UiSheetComponents.matchWrap());

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        final boolean[] populated = { false };
        if (expanded) {
            populated[0] = true;
            addActionGrid(activity, sheet, p, mediumTf, rtl, body, disabledItems, editMode, true);
            body.setVisibility(View.VISIBLE);
        } else {
            body.setVisibility(View.GONE);
        }
        disabledZone.addView(body, UiSheetComponents.matchWrap());

        headerRow.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            boolean nextExpand = body.getVisibility() != View.VISIBLE;
            if (nextExpand && !populated[0]) {
                populated[0] = true;
                addActionGrid(activity, sheet, p, mediumTf, rtl, body, disabledItems, editMode, true);
            }
            if (expandState != null) {
                expandState.put(sectionKey, nextExpand);
            }
            body.setVisibility(nextExpand ? View.VISIBLE : View.GONE);
            pill.chevron.animate().rotation(nextExpand ? 180f : 0f).setDuration(180).start();
        });

        parentCard.addView(disabledZone, UiSheetComponents.matchWrap());
    }

    static LinearLayout addExpandableDrawersCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            List<DrawerSection> sections,
            Map<String, Boolean> expandState,
            boolean defaultExpanded,
            boolean topMargin) {
        if (sections == null || sections.isEmpty()) return null;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        for (int i = 0; i < sections.size(); i++) {
            if (i > 0) {
                card.addView(UiSheetComponents.createDivider(activity, p));
            }
            DrawerSection sec = sections.get(i);
            boolean initiallyExpanded = (expandState != null && expandState.containsKey(sec.id))
                    ? Boolean.TRUE.equals(expandState.get(sec.id))
                    : defaultExpanded;

            LinearLayout headerRow = new LinearLayout(activity);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setMinimumHeight(UiSheetComponents.dp(activity, 50));
            headerRow.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 11),
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 11));
            headerRow.setBackground(UiDesign.createRowRipple(p.ripple));

            ImageView badge = createSectionBadge(
                    activity, p, sec.useBrandEmblem, sec.badgeColor, sec.iconType);
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 22), UiSheetComponents.dp(activity, 22));

            LinearLayout titleCol = new LinearLayout(activity);
            titleCol.setOrientation(LinearLayout.VERTICAL);

            TextView titleTv = new TextView(activity);
            titleTv.setText(sec.title);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            titleTv.setTypeface(mediumTf);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleCol.addView(titleTv, UiSheetComponents.matchWrap());

            if (!TextUtils.isEmpty(sec.subtitle)) {
                TextView subTv = new TextView(activity);
                subTv.setText(sec.subtitle);
                subTv.setTextColor(p.textMuted);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                subTv.setSingleLine(true);
                titleCol.addView(subTv, UiSheetComponents.matchWrap());
            }

            LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

            UiDesign.ValuePillBadge pill = UiDesign.createExpandableValuePill(
                    activity, p, String.valueOf(sec.count), rtl);
            pill.chevron.setRotation(initiallyExpanded ? 180f : 0f);
            LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

            if (rtl) {
                pillLp.rightMargin = UiSheetComponents.dp(activity, 8);
                badgeLp.leftMargin = UiSheetComponents.dp(activity, 10);
                headerRow.addView(pill.root, pillLp);
                headerRow.addView(titleCol, titleColLp);
                headerRow.addView(badge, badgeLp);
            } else {
                badgeLp.rightMargin = UiSheetComponents.dp(activity, 10);
                pillLp.leftMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(badge, badgeLp);
                headerRow.addView(titleCol, titleColLp);
                headerRow.addView(pill.root, pillLp);
            }
            card.addView(headerRow, UiSheetComponents.matchWrap());

            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            final boolean[] populated = {false};
            if (initiallyExpanded) {
                populated[0] = true;
                if (sec.bodyPopulator != null) {
                    sec.bodyPopulator.accept(body);
                }
                body.setVisibility(View.VISIBLE);
            } else {
                body.setVisibility(View.GONE);
            }
            card.addView(body, UiSheetComponents.matchWrap());

            headerRow.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                boolean expand = body.getVisibility() != View.VISIBLE;
                if (expand && !populated[0]) {
                    populated[0] = true;
                    if (sec.bodyPopulator != null) {
                        sec.bodyPopulator.accept(body);
                    }
                }
                if (expandState != null) {
                    expandState.put(sec.id, expand);
                }
                body.setVisibility(expand ? View.VISIBLE : View.GONE);
                pill.chevron.animate().rotation(expand ? 180f : 0f).setDuration(180).start();
            });
        }

        sheet.content.addView(card,
                topMargin ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
        return card;
    }

    static TextView buildChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String label,
            float radiusPx,
            boolean accentTint) {
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTextColor(accentTint ? p.tokens.accentText : p.textPrimary);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setTypeface(mediumTf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setPadding(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 7));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);
        bg.setColor(accentTint ? p.accentSoft : p.nativeChipBg);
        bg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 1f)),
                accentTint ? ContrastGuard.withAlpha(p.accentBlue, 90) : p.nativeChipBorder);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radiusPx));
        UiDesign.attachPressScale(chip);
        return chip;
    }

    static void addPinHintFooter(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p) {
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

    static String resolveNativeOptionLabel(Activity activity, int optId, String fallback) {
        int canonical = MessageMenuConfig.canonicalNativeOptionId(optId);
        String tgKey = null;
        switch (canonical) {
            case 8: tgKey = "Reply"; break;
            case 2: tgKey = "Forward"; break;
            case 3: tgKey = "Copy"; break;
            case 22: tgKey = "CopyLink"; break;
            case 13: tgKey = "PinMessage"; break;
            case 1: tgKey = "Delete"; break;
            case 4: tgKey = "SaveToGallery"; break;
            case 10: tgKey = "SaveToDownloads"; break;
            case 11: tgKey = "SaveToGIFs"; break;
            case 9: tgKey = "AddToStickers"; break;
            case 12: tgKey = "Edit"; break;
            case 6: tgKey = "ShareFile"; break;
            case 23: tgKey = "ReportChat"; break;
            case 27: tgKey = "ViewReplies"; break;
            case 29: tgKey = "TranslateMessage"; break;
            case 30: tgKey = "Transcribe"; break;
            case 32: tgKey = "ViewInTopic"; break;
            default: break;
        }
        if (tgKey != null && activity != null) {
            String localized = LocaleController.getString(activity, tgKey);
            if (localized != null && !localized.trim().isEmpty()) {
                return localized.trim();
            }
        }
        String televipKey = MessageMenuConfig.getOptionLabelKey(canonical);
        if (televipKey != null) {
            String tv = Translator.get(televipKey);
            if (tv != null && !tv.trim().isEmpty()) {
                return tv.trim();
            }
        }
        return fallback != null ? fallback : ("#" + optId);
    }
}
