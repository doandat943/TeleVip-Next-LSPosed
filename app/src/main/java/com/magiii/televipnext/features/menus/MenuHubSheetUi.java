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
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.virtuals.messenger.LocaleController;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Shared interactive UI builders for TeleVip Next's Main, Chat, and Message Hubs:
 * in-header Customize toggle, 2-column action grids with inline Pin/Hide controls,
 * layout-mode/reset bar, and bottom collapsible categorized drawers.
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
        final Runnable onHide;
        final Runnable onClick;

        GridActionItem(
                String label,
                String badgeText,
                int iconType,
                int accentColor,
                boolean danger,
                BooleanSupplier pinnedGetter,
                BooleanSupplier onTogglePin,
                Runnable onHide,
                Runnable onClick) {
            this.label = label;
            this.badgeText = badgeText;
            this.iconType = iconType;
            this.accentColor = accentColor;
            this.danger = danger;
            this.pinnedGetter = pinnedGetter;
            this.onTogglePin = onTogglePin;
            this.onHide = onHide;
            this.onClick = onClick;
        }
    }

    static final class DrawerChip {
        final String label;
        final boolean accent;
        final Runnable onClick;

        DrawerChip(String label, boolean accent, Runnable onClick) {
            this.label = label;
            this.accent = accent;
            this.onClick = onClick;
        }
    }

    static final class DrawerSection {
        final String id;
        final String title;
        final int badgeColor;
        final int iconType;
        final int count;
        final Consumer<LinearLayout> bodyPopulator;

        DrawerSection(
                String id,
                String title,
                int badgeColor,
                int iconType,
                int count,
                Consumer<LinearLayout> bodyPopulator) {
            this.id = id;
            this.title = title;
            this.badgeColor = badgeColor;
            this.iconType = iconType;
            this.count = count;
            this.bodyPopulator = bodyPopulator;
        }
    }

    static void configureEditHeader(
            UiBottomSheet sheet,
            UiDesign.Palette p,
            String title,
            String normalSubtitle,
            boolean editMode,
            Runnable onToggleEditMode) {
        if (sheet == null || p == null) return;
        sheet.setRootHeader(title, editMode ? Translator.get(Keys.MenuHubEditSubtitle) : normalSubtitle);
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

    static void addActionGrid(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            List<GridActionItem> items,
            boolean editMode) {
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

            View leftTile = buildGridTile(activity, sheet, p, mediumTf, rtl, items.get(i), editMode);
            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            row.addView(leftTile, leftLp);

            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            rightLp.setMarginStart(colGap);
            if (i + 1 < items.size()) {
                View rightTile = buildGridTile(activity, sheet, p, mediumTf, rtl, items.get(i + 1), editMode);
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
            boolean editMode) {
        final float radius = UiSheetComponents.dp(activity, 12f);
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setMinimumHeight(UiSheetComponents.dp(activity, editMode ? 96 : 76));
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
            if (topPinBadge != null) {
                LinearLayout.LayoutParams pLp = UiSheetComponents.wrapWrap();
                pLp.leftMargin = UiSheetComponents.dp(activity, 4);
                topRow.addView(topPinBadge, pLp);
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

        final TextView editPinBtn;
        final TextView editHideBtn;
        if (editMode) {
            View pushSpacer = new View(activity);
            tile.addView(pushSpacer, new LinearLayout.LayoutParams(1, 0, 1f));

            LinearLayout ctrlRow = new LinearLayout(activity);
            ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
            ctrlRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout.LayoutParams ctrlLp = UiSheetComponents.matchWrap();
            ctrlLp.topMargin = UiSheetComponents.dp(activity, 10);

            if (item.onTogglePin != null) {
                editPinBtn = buildMiniControlPill(activity, p, mediumTf, "");
                ctrlRow.addView(editPinBtn, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                editPinBtn = null;
            }

            if (item.onHide != null) {
                editHideBtn = buildMiniControlPill(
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
                    sheet.showToast(Translator.get(Keys.MenuHubHiddenToast));
                    item.onHide.run();
                });
            } else {
                editHideBtn = null;
            }
            tile.addView(ctrlRow, ctrlLp);
        } else {
            editPinBtn = null;
            editHideBtn = null;
        }

        final Consumer<Boolean> applyPinStyle = pinned -> {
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

    static LinearLayout addExpandableDrawersCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            List<DrawerSection> sections,
            Set<String> expandedIds,
            boolean topMargin) {
        if (sections == null || sections.isEmpty()) return null;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        for (int i = 0; i < sections.size(); i++) {
            if (i > 0) {
                card.addView(UiSheetComponents.createDivider(activity, p));
            }
            DrawerSection sec = sections.get(i);
            boolean initiallyExpanded = expandedIds != null && expandedIds.contains(sec.id);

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

            ImageView badge = new ImageView(activity);
            badge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                    p, sec.badgeColor, UiSheetComponents.dp(activity, 6),
                    sec.iconType, ContrastGuard.bestOnColor(sec.badgeColor)));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 22), UiSheetComponents.dp(activity, 22));

            TextView titleTv = new TextView(activity);
            titleTv.setText(sec.title);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            titleTv.setTypeface(mediumTf);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

            UiDesign.ValuePillBadge pill = UiDesign.createExpandableValuePill(
                    activity, p, String.valueOf(sec.count), rtl);
            pill.chevron.setRotation(initiallyExpanded ? 180f : 0f);
            LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

            if (rtl) {
                pillLp.rightMargin = UiSheetComponents.dp(activity, 8);
                badgeLp.leftMargin = UiSheetComponents.dp(activity, 10);
                headerRow.addView(pill.root, pillLp);
                headerRow.addView(titleTv, titleLp);
                headerRow.addView(badge, badgeLp);
            } else {
                badgeLp.rightMargin = UiSheetComponents.dp(activity, 10);
                pillLp.leftMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(badge, badgeLp);
                headerRow.addView(titleTv, titleLp);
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
                if (expandedIds != null) {
                    if (expand) expandedIds.add(sec.id);
                    else expandedIds.remove(sec.id);
                }
                body.setVisibility(expand ? View.VISIBLE : View.GONE);
                pill.chevron.animate().rotation(expand ? 180f : 0f).setDuration(180).start();
            });
        }

        sheet.content.addView(card,
                topMargin ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
        return card;
    }

    static void populateChipDrawerBody(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout body,
            String hintText,
            List<DrawerChip> chips) {
        if (body == null) return;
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
                    UiSheetComponents.dp(activity, 8));
            body.addView(hintTv, hLp);
        }

        if (chips == null || chips.isEmpty()) return;
        WrapChipGroup chipGroup = new WrapChipGroup(activity, 8f, 8f, rtl);
        float chipRadius = UiSheetComponents.dp(activity, 14f);
        for (DrawerChip dc : chips) {
            TextView chip = buildChip(activity, p, mediumTf, dc.label, chipRadius, dc.accent);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (dc.onClick != null) {
                    dc.onClick.run();
                }
            });
            chipGroup.addView(chip);
        }
        LinearLayout.LayoutParams cgLp = UiSheetComponents.matchWrap();
        cgLp.setMargins(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 2),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 14));
        body.addView(chipGroup, cgLp);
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
