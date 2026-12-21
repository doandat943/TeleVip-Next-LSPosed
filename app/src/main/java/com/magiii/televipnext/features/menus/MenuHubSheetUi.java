package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import com.magiii.televipnext.design.components.GhostDrawable;
import com.magiii.televipnext.design.components.UiVectorIcons;

/**
 * Shared native-caliber single-column interactive UI builders for TeleVip Next's Main, Chat,
 * and Message Hubs: real Telegram vector icon resolution inside tinted squircle wells,
 * unmistakable Telegram brand micro-badges, inset hairlines,
 * and ergonomic 1:1 vertical reorder capsules.
 */
final class MenuHubSheetUi {

    static final int TELEGRAM_BRAND_BLUE = 0xFF229ED9;

    private MenuHubSheetUi() {}

    static void openSetting(String settingKey) {
        if (settingKey == null || settingKey.isEmpty()) return;
        SettingsController controller = SettingsManager.getSettingsController();
        if (controller != null) {
            MainThread.post(() -> controller.openSettingByKey(settingKey));
        }
    }

    static final class HubActionItem {
        final String label;
        final String badgeText;
        final String disabledSettingKey;
        final int directIconRes;
        final Drawable directDrawable;
        final String[] iconNames;
        final int fallbackVectorIcon;
        final boolean useBrandGhost;
        final int accentColor;
        final boolean danger;
        final boolean isTelegramNative;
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

        private HubActionItem(Builder b) {
            this.label = b.label;
            this.badgeText = b.badgeText;
            this.disabledSettingKey = b.disabledSettingKey;
            this.directIconRes = b.directIconRes;
            this.directDrawable = b.directDrawable;
            this.iconNames = b.iconNames;
            this.fallbackVectorIcon = b.fallbackVectorIcon;
            this.useBrandGhost = b.useBrandGhost;
            this.accentColor = b.accentColor;
            this.danger = b.danger;
            this.isTelegramNative = b.isTelegramNative;
            this.canMoveEarlier = b.canMoveEarlier;
            this.canMoveLater = b.canMoveLater;
            this.pinnedGetter = b.pinnedGetter;
            this.onTogglePin = b.onTogglePin;
            this.onHide = b.onHide;
            this.onRestore = b.onRestore;
            this.onMoveEarlier = b.onMoveEarlier;
            this.onMoveLater = b.onMoveLater;
            this.onMoveToFirst = b.onMoveToFirst;
            this.onMoveToLast = b.onMoveToLast;
            this.onClick = b.onClick;
        }

        static Builder builder(String label, int accentColor) {
            return new Builder(label, accentColor);
        }

        static final class Builder {
            private final String label;
            private final int accentColor;
            private String badgeText;
            private String disabledSettingKey;
            private int directIconRes;
            private Drawable directDrawable;
            private String[] iconNames;
            private int fallbackVectorIcon;
            private boolean useBrandGhost;
            private boolean danger;
            private boolean isTelegramNative;
            private boolean canMoveEarlier;
            private boolean canMoveLater;
            private BooleanSupplier pinnedGetter;
            private BooleanSupplier onTogglePin;
            private Runnable onHide;
            private Runnable onRestore;
            private Runnable onMoveEarlier;
            private Runnable onMoveLater;
            private Runnable onMoveToFirst;
            private Runnable onMoveToLast;
            private Runnable onClick;

            private Builder(String label, int accentColor) {
                this.label = label;
                this.accentColor = accentColor;
            }

            Builder badge(String badgeText) {
                this.badgeText = badgeText;
                return this;
            }

            Builder disabledSettingKey(String disabledSettingKey) {
                this.disabledSettingKey = disabledSettingKey;
                return this;
            }

            Builder directIcon(int directIconRes) {
                this.directIconRes = directIconRes;
                return this;
            }

            Builder directDrawable(Drawable directDrawable) {
                this.directDrawable = directDrawable;
                return this;
            }

            Builder icons(String[] iconNames, int fallbackVectorIcon) {
                this.iconNames = iconNames;
                this.fallbackVectorIcon = fallbackVectorIcon;
                return this;
            }

            Builder brandGhost(boolean useBrandGhost) {
                this.useBrandGhost = useBrandGhost;
                return this;
            }

            Builder danger(boolean danger) {
                this.danger = danger;
                return this;
            }

            Builder telegramNative(boolean telegramNative) {
                this.isTelegramNative = telegramNative;
                return this;
            }

            Builder pinning(BooleanSupplier pinnedGetter, BooleanSupplier onTogglePin) {
                this.pinnedGetter = pinnedGetter;
                this.onTogglePin = onTogglePin;
                return this;
            }

            Builder onHide(Runnable onHide) {
                this.onHide = onHide;
                return this;
            }

            Builder onRestore(Runnable onRestore) {
                this.onRestore = onRestore;
                return this;
            }

            Builder reorder(
                    boolean canMoveEarlier,
                    boolean canMoveLater,
                    Runnable onMoveEarlier,
                    Runnable onMoveLater,
                    Runnable onMoveToFirst,
                    Runnable onMoveToLast) {
                this.canMoveEarlier = canMoveEarlier;
                this.canMoveLater = canMoveLater;
                this.onMoveEarlier = onMoveEarlier;
                this.onMoveLater = onMoveLater;
                this.onMoveToFirst = onMoveToFirst;
                this.onMoveToLast = onMoveToLast;
                return this;
            }

            Builder onClick(Runnable onClick) {
                this.onClick = onClick;
                return this;
            }

            HubActionItem build() {
                return new HubActionItem(this);
            }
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
                        ? UiVectorIcons.checkIcon(p.tokens.onAccentText)
                        : UiVectorIcons.slidersIcon(p.textSecondary),
                Translator.get(editMode ? Keys.Done : Keys.MenuHubCustomize),
                editMode,
                onToggleEditMode);
    }

    static Runnable addCustomizeResetCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            BooleanSupplier hasCustomizations,
            Runnable onReset) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addActionRow(
                activity, p, mediumTf, rtl, card,
                Translator.get(Keys.MenuHubResetPins),
                p.tokens.dangerRed,
                false,
                () -> {
                    card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (onReset != null) onReset.run();
                    sheet.showToast(Translator.get(Keys.MenuHubResetDoneToast));
                });
        Runnable syncVisibility = () -> {
            boolean show = hasCustomizations != null && hasCustomizations.getAsBoolean();
            card.setVisibility(show ? View.VISIBLE : View.GONE);
        };
        syncVisibility.run();
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.bottomMargin = UiSheetComponents.dp(activity, 10);
        sheet.content.addView(card, lp);
        return syncVisibility;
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
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, TextUtils.isEmpty(hintText) ? 9 : 6));

        ImageView badge = createSectionBadge(activity, p, useBrandEmblem, badgeColor, iconType);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 20), UiSheetComponents.dp(activity, 20));

        TextView headerTv = new TextView(activity);
        headerTv.setText(title);
        headerTv.setTextColor(useBrandEmblem ? p.tokens.accentText : resolveTelegramTextColor(p));
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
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
            countPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            countPill.setTypeface(mediumTf);
            countPill.setTextColor(useBrandEmblem ? p.tokens.accentText : resolveTelegramTextColor(p));
            countPill.setSingleLine(true);
            countPill.setPadding(
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 2.5f),
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 2.5f));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setCornerRadius(UiSheetComponents.dp(activity, 9));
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
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 9);
            headerRow.addView(headerTv, titleLp);
            headerRow.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 9);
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
                    UiSheetComponents.dp(activity, 14),
                    0,
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 8));
            card.addView(hintTv, hLp);
        }

        card.addView(createFullHairline(activity, p));
        return card;
    }

    private static ImageView createSectionBadge(
            Activity activity,
            UiDesign.Palette p,
            boolean useBrandEmblem,
            int badgeColor,
            int iconType) {
        ImageView badge = new ImageView(activity);
        int radius = UiSheetComponents.dp(activity, 5.5f);
        if (useBrandEmblem) {
            badge.setImageDrawable(UiDesign.brandEmblemDrawable(p, radius));
        } else {
            badge.setImageDrawable(UiDesign.badgeDrawable(
                    p, badgeColor, radius, iconType, ContrastGuard.bestOnColor(badgeColor)));
        }
        return badge;
    }

    private static int resolveTelegramTextColor(UiDesign.Palette p) {
        return p.light ? 0xFF0E76A8 : 0xFF56C3F5;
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
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 14));
        card.addView(tv, UiSheetComponents.matchWrap());
    }

    static void addActionList(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parent,
            List<HubActionItem> items,
            boolean editMode,
            boolean disabledStyle) {
        if (parent == null || items == null || items.isEmpty()) return;

        int insetPx = UiSheetComponents.dp(activity, editMode ? 54 : 60);
        int outerPx = UiSheetComponents.dp(activity, editMode ? 12 : 14);
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                parent.addView(createInsetHairline(activity, p, rtl, insetPx, outerPx));
            }
            parent.addView(
                    buildActionRow(activity, sheet, p, mediumTf, rtl, items.get(i), editMode, disabledStyle),
                    UiSheetComponents.matchWrap());
        }
    }

    private static View buildActionRow(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            HubActionItem item,
            boolean editMode,
            boolean disabledStyle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);

        if (editMode) {
            row.setMinimumHeight(UiSheetComponents.dp(activity, 52));
            int padH = UiSheetComponents.dp(activity, 12);
            int padV = UiSheetComponents.dp(activity, 8);
            row.setPadding(padH, padV, padH, padV);
        } else {
            row.setMinimumHeight(UiSheetComponents.dp(activity, 48));
            int padH = UiSheetComponents.dp(activity, 14);
            int padV = UiSheetComponents.dp(activity, 7);
            row.setPadding(padH, padV, padH, padV);
        }

        View iconWell = buildIconWell(
                activity, p, rtl, item, editMode ? 32 : 34, editMode ? 6 : 7, disabledStyle);
        LinearLayout.LayoutParams iconLp = UiSheetComponents.wrapWrap();

        TextView titleTv = new TextView(activity);
        titleTv.setText(item.label);
        titleTv.setTextColor(disabledStyle
                ? p.textSecondary
                : (item.danger ? p.tokens.dangerRed : p.textPrimary));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, editMode ? 13.8f : 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        if (editMode) {
            titleTv.setMaxLines(2);
            titleTv.setLineSpacing(UiSheetComponents.dp(activity, 1f), 1f);
        } else {
            titleTv.setSingleLine(true);
        }
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (!editMode) {
            boolean isSettingsPrompt = !TextUtils.isEmpty(item.disabledSettingKey);
            TextView pillTv = isSettingsPrompt
                    ? buildSettingsPromptPill(activity, p, mediumTf)
                    : buildDynamicBadgePill(activity, p, mediumTf, item.badgeText);
            final ImageView pinIndicator = (!isSettingsPrompt && item.pinnedGetter != null && item.onTogglePin != null)
                    ? buildNormalPinBadge(activity, p, item.isTelegramNative)
                    : null;

            int gap = UiSheetComponents.dp(activity, 12);
            int tailGap = UiSheetComponents.dp(activity, 8);
            if (rtl) {
                if (pinIndicator != null) {
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                            UiSheetComponents.dp(activity, 26), UiSheetComponents.dp(activity, 26));
                    pLp.rightMargin = tailGap;
                    row.addView(pinIndicator, pLp);
                }
                if (pillTv != null) {
                    LinearLayout.LayoutParams bLp = UiSheetComponents.wrapWrap();
                    bLp.rightMargin = tailGap;
                    row.addView(pillTv, bLp);
                }
                titleLp.rightMargin = gap;
                row.addView(titleTv, titleLp);
                row.addView(iconWell, iconLp);
            } else {
                row.addView(iconWell, iconLp);
                titleLp.leftMargin = gap;
                row.addView(titleTv, titleLp);
                if (pillTv != null) {
                    LinearLayout.LayoutParams bLp = UiSheetComponents.wrapWrap();
                    bLp.leftMargin = tailGap;
                    row.addView(pillTv, bLp);
                }
                if (pinIndicator != null) {
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                            UiSheetComponents.dp(activity, 26), UiSheetComponents.dp(activity, 26));
                    pLp.leftMargin = tailGap;
                    row.addView(pinIndicator, pLp);
                }
            }

            row.setBackground(UiDesign.createRowRipple(p.ripple));
            if (pinIndicator != null) {
                Runnable syncPinBadge = () -> {
                    boolean pinned = item.pinnedGetter.getAsBoolean();
                    pinIndicator.setVisibility(pinned ? View.VISIBLE : View.GONE);
                };
                syncPinBadge.run();

                Runnable togglePin = () -> {
                    boolean nowPinned = item.onTogglePin.getAsBoolean();
                    syncPinBadge.run();
                    sheet.showToast(Translator.get(
                            nowPinned ? Keys.MenuHubPinnedToast : Keys.MenuHubUnpinnedToast));
                };
                pinIndicator.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePin.run();
                });
                row.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePin.run();
                    return true;
                });
            }

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                if (!TextUtils.isEmpty(item.disabledSettingKey)) {
                    openSetting(item.disabledSettingKey);
                } else if (item.onClick != null) {
                    item.onClick.run();
                }
            });
            return row;
        }

        // Customize mode controls
        LinearLayout ctrlCluster = new LinearLayout(activity);
        ctrlCluster.setOrientation(LinearLayout.HORIZONTAL);
        ctrlCluster.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        ctrlCluster.setGravity(Gravity.CENTER_VERTICAL);

        final ImageView editPinBtn;
        final Runnable applyEditPinStyle;

        if (item.onRestore != null) {
            editPinBtn = null;
            applyEditPinStyle = null;
            View restorePill = buildShowPill(activity, sheet, p, mediumTf, rtl, item);
            ctrlCluster.addView(restorePill, UiSheetComponents.wrapWrap());
            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.showToast(Translator.get(Keys.MenuHubRestoredToast));
                item.onRestore.run();
            });
        } else {
            int ctrlGap = UiSheetComponents.dp(activity, 5);
            if (item.onTogglePin != null) {
                editPinBtn = buildEditPinButton(activity, p);
                ctrlCluster.addView(editPinBtn, new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 30), UiSheetComponents.dp(activity, 30)));
            } else {
                editPinBtn = null;
            }

            if (item.onMoveEarlier != null || item.onMoveLater != null) {
                View capsule = buildReorderCapsule(activity, p, item);
                LinearLayout.LayoutParams capLp = UiSheetComponents.wrapWrap();
                if (ctrlCluster.getChildCount() > 0) {
                    capLp.setMarginStart(ctrlGap);
                }
                ctrlCluster.addView(capsule, capLp);
            }

            if (item.onHide != null) {
                View hideBtn = buildHideButton(activity, sheet, p, item);
                LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 30), UiSheetComponents.dp(activity, 30));
                if (ctrlCluster.getChildCount() > 0) {
                    hLp.setMarginStart(ctrlGap);
                }
                ctrlCluster.addView(hideBtn, hLp);
            }

            applyEditPinStyle = () -> {
                boolean isPinned = !disabledStyle
                        && item.pinnedGetter != null
                        && item.pinnedGetter.getAsBoolean();
                int pinAccent = item.isTelegramNative ? TELEGRAM_BRAND_BLUE : p.accentBlue;
                int bgColor = isPinned
                        ? ContrastGuard.withAlpha(pinAccent, p.light ? 12 : 22)
                        : Color.TRANSPARENT;
                row.setBackground(createBoundedRippleRow(bgColor, p.ripple));
                if (editPinBtn != null) {
                    styleEditPinButton(activity, p, editPinBtn, isPinned, item.isTelegramNative);
                }
            };
        }

        if (applyEditPinStyle != null) {
            applyEditPinStyle.run();
            if (item.onTogglePin != null) {
                Runnable togglePin = () -> {
                    boolean nowPinned = item.onTogglePin.getAsBoolean();
                    applyEditPinStyle.run();
                    sheet.showToast(Translator.get(
                            nowPinned ? Keys.MenuHubPinnedToast : Keys.MenuHubUnpinnedToast));
                };
                if (editPinBtn != null) {
                    editPinBtn.setOnClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        togglePin.run();
                    });
                }
                row.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    togglePin.run();
                });
            }
        } else {
            row.setBackground(UiDesign.createRowRipple(p.ripple));
        }

        View titleSlot = titleTv;
        if (!TextUtils.isEmpty(item.disabledSettingKey)) {
            LinearLayout titleCol = new LinearLayout(activity);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            titleCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleCol.addView(titleTv, UiSheetComponents.matchWrap());

            TextView settingsTag = new TextView(activity);
            settingsTag.setText(Translator.get(Keys.CopyAttrOff)
                    + " \u00B7 "
                    + Translator.get(Keys.BottomTabsSettings)
                    + " \u203A");
            settingsTag.setTextColor(p.tokens.accentText);
            settingsTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            settingsTag.setTypeface(mediumTf);
            settingsTag.setSingleLine(true);
            settingsTag.setEllipsize(TextUtils.TruncateAt.END);
            settingsTag.setPadding(0, UiSheetComponents.dp(activity, 2), 0, UiSheetComponents.dp(activity, 1));
            settingsTag.setBackground(UiDesign.createRowRipple(p.ripple));
            settingsTag.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                openSetting(item.disabledSettingKey);
            });
            LinearLayout.LayoutParams tagLp = UiSheetComponents.wrapWrap();
            tagLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
            titleCol.addView(settingsTag, tagLp);
            titleSlot = titleCol;
        }

        int leadGap = UiSheetComponents.dp(activity, 10);
        int trailGap = UiSheetComponents.dp(activity, 8);
        if (rtl) {
            if (ctrlCluster.getChildCount() > 0) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.rightMargin = trailGap;
                row.addView(ctrlCluster, cLp);
            }
            titleLp.rightMargin = leadGap;
            row.addView(titleSlot, titleLp);
            row.addView(iconWell, iconLp);
        } else {
            row.addView(iconWell, iconLp);
            titleLp.leftMargin = leadGap;
            row.addView(titleSlot, titleLp);
            if (ctrlCluster.getChildCount() > 0) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.leftMargin = trailGap;
                row.addView(ctrlCluster, cLp);
            }
        }
        return row;
    }

    private static View buildIconWell(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            HubActionItem item,
            int sizeDp,
            int innerPadDp,
            boolean disabledStyle) {
        int boxPx = UiSheetComponents.dp(activity, sizeDp);
        FrameLayout container = new FrameLayout(activity);
        if (disabledStyle) {
            container.setAlpha(0.60f);
        }

        int rawTint = item.isTelegramNative
                ? TELEGRAM_BRAND_BLUE
                : (item.danger ? p.tokens.dangerRed : item.accentColor);
        int iconTint = normalizeIconTint(p, rawTint);

        ImageView mainIcon = new ImageView(activity);
        int pad = UiSheetComponents.dp(activity, innerPadDp);
        mainIcon.setPadding(pad, pad, pad, pad);
        mainIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);

        GradientDrawable wellBg = new GradientDrawable();
        wellBg.setCornerRadius(UiSheetComponents.dp(activity, sizeDp >= 34 ? 10f : 9f));
        wellBg.setColor(ContrastGuard.withAlpha(
                rawTint,
                disabledStyle ? (p.light ? 16 : 26) : (p.light ? 26 : 44)));
        wellBg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 0.7f)),
                ContrastGuard.withAlpha(
                        rawTint,
                        disabledStyle ? (p.light ? 24 : 36) : (p.light ? 42 : 64)));
        mainIcon.setBackground(wellBg);
        mainIcon.setImageDrawable(resolveActionDrawable(activity, item, iconTint));
        container.addView(mainIcon, new FrameLayout.LayoutParams(boxPx, boxPx));

        if (item.isTelegramNative) {
            int badgeSize = UiSheetComponents.dp(activity, 13);
            ImageView tgCornerBadge = new ImageView(activity);
            tgCornerBadge.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int badgePad = UiSheetComponents.dp(activity, 2.5f);
            tgCornerBadge.setPadding(badgePad, badgePad, badgePad, badgePad);
            GradientDrawable bBg = new GradientDrawable();
            bBg.setShape(GradientDrawable.OVAL);
            bBg.setColor(TELEGRAM_BRAND_BLUE);
            bBg.setStroke(
                    Math.max(1, UiSheetComponents.dp(activity, 1.4f)),
                    ContrastGuard.compositeOver(p.cardFillTop, p.baseBg));
            tgCornerBadge.setBackground(bBg);
            tgCornerBadge.setImageDrawable(
                    UiVectorIcons.iconDrawable(UiVectorIcons.ICON_TELEGRAM, Color.WHITE));
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(badgeSize, badgeSize);
            bLp.gravity = Gravity.BOTTOM | (rtl ? Gravity.LEFT : Gravity.RIGHT);
            container.addView(tgCornerBadge, bLp);
        }

        return container;
    }

    private static Drawable resolveActionDrawable(
            Activity activity, HubActionItem item, int tintColor) {
        if (item.useBrandGhost) {
            int sizePx = activity != null ? UiSheetComponents.dp(activity, 20) : -1;
            return GhostDrawable.createMonochromeOutline(sizePx, tintColor);
        }
        int resId = item.directIconRes;
        if (resId == 0 && item.directDrawable != null && activity != null) {
            try {
                Drawable.ConstantState cs = item.directDrawable.getConstantState();
                if (cs != null) {
                    Drawable copy = cs.newDrawable(activity.getResources()).mutate();
                    copy.setTint(tintColor);
                    return copy;
                }
            } catch (Throwable ignored) {}
        }
        if (resId == 0 && item.iconNames != null && item.iconNames.length > 0) {
            resId = TelegramDrawableResolver.resolveDrawableId(activity, item.iconNames);
        }
        if (resId != 0 && activity != null) {
            try {
                Drawable raw = activity.getDrawable(resId);
                if (raw != null) {
                    Drawable.ConstantState cs = raw.getConstantState();
                    Drawable copy = cs != null
                            ? cs.newDrawable(activity.getResources())
                            : raw;
                    copy = copy.mutate();
                    copy.setTint(tintColor);
                    return copy;
                }
            } catch (Throwable ignored) {}
        }
        int fallback = item.fallbackVectorIcon != 0
                ? item.fallbackVectorIcon
                : (item.isTelegramNative ? UiVectorIcons.ICON_TELEGRAM : UiVectorIcons.ICON_MESSAGES);
        return UiVectorIcons.iconDrawable(fallback, tintColor);
    }

    static int normalizeIconTint(UiDesign.Palette p, int rawTint) {
        int cardBg = ContrastGuard.compositeOver(p.cardFillTop, p.baseBg);
        return ContrastGuard.ensureContrast(rawTint, cardBg, p.light ? 3.2 : 4.0);
    }

    private static TextView buildSettingsPromptPill(
            Activity activity, UiDesign.Palette p, Typeface mediumTf) {
        TextView pillTv = new TextView(activity);
        pillTv.setText(Translator.get(Keys.BottomTabsSettings) + " \u203A");
        pillTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        pillTv.setTypeface(mediumTf);
        pillTv.setTextColor(p.tokens.accentText);
        pillTv.setSingleLine(true);
        pillTv.setPadding(
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 2.5f),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 2.5f));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(activity, 8));
        bg.setColor(p.accentSoft);
        pillTv.setBackground(bg);
        return pillTv;
    }

    private static TextView buildDynamicBadgePill(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String badgeText) {
        if (badgeText == null || badgeText.trim().isEmpty()) return null;
        TextView pillTv = new TextView(activity);
        pillTv.setText(badgeText.trim());
        pillTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        pillTv.setTypeface(mediumTf);
        pillTv.setTextColor(p.tokens.accentText);
        pillTv.setSingleLine(true);
        pillTv.setMaxWidth(UiSheetComponents.dp(activity, 72));
        pillTv.setEllipsize(TextUtils.TruncateAt.END);
        pillTv.setPadding(
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 2.5f),
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 2.5f));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(activity, 8));
        bg.setColor(p.accentSoft);
        pillTv.setBackground(bg);
        return pillTv;
    }

    private static ImageView buildNormalPinBadge(
            Activity activity, UiDesign.Palette p, boolean isTg) {
        float r = UiSheetComponents.dp(activity, 8.5f);
        ImageView btn = new ImageView(activity);
        int pad = UiSheetComponents.dp(activity, 6.5f);
        btn.setPadding(pad, pad, pad, pad);
        btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(isTg
                ? ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 24 : 38)
                : p.accentSoft);
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        btn.setImageDrawable(UiVectorIcons.pinIcon(
                isTg ? resolveTelegramTextColor(p) : p.tokens.accentText, true));
        btn.setContentDescription(Translator.get(Keys.MenuHubPinned));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static ImageView buildEditPinButton(Activity activity, UiDesign.Palette p) {
        float r = UiSheetComponents.dp(activity, 9f);
        ImageView btn = new ImageView(activity);
        int pad = UiSheetComponents.dp(activity, 7.5f);
        btn.setPadding(pad, pad, pad, pad);
        btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        btn.setContentDescription(Translator.get(Keys.MenuHubPlacePin));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static void styleEditPinButton(
            Activity activity, UiDesign.Palette p, ImageView btn, boolean isPinned, boolean isTg) {
        float r = UiSheetComponents.dp(activity, 9f);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        if (isPinned) {
            bg.setColor(isTg ? TELEGRAM_BRAND_BLUE : p.accentBlue);
            btn.setImageDrawable(UiVectorIcons.pinIcon(
                    isTg ? Color.WHITE : p.tokens.onAccentText, true));
        } else {
            bg.setColor(p.nativeChipBg);
            bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.7f)), p.nativeChipBorder);
            btn.setImageDrawable(UiVectorIcons.pinIcon(p.textSecondary, false));
        }
        btn.setBackground(bg);
    }

    private static View buildReorderCapsule(
            Activity activity, UiDesign.Palette p, HubActionItem item) {
        float radius = UiSheetComponents.dp(activity, 9f);
        LinearLayout capsule = new LinearLayout(activity);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(p.nativeChipBg);
        bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.7f)), p.nativeChipBorder);
        capsule.setBackground(bg);
        capsule.setClipToOutline(true);

        int halfW = UiSheetComponents.dp(activity, 28);
        int h = UiSheetComponents.dp(activity, 30);

        ImageView upBtn = buildCapsuleStepButton(
                activity, p,
                UiVectorIcons.chevronUp(p.textPrimary),
                item.canMoveEarlier && item.onMoveEarlier != null,
                radius,
                item.onMoveEarlier,
                item.onMoveToFirst);
        capsule.addView(upBtn, new LinearLayout.LayoutParams(halfW, h));

        View sep = new View(activity);
        sep.setBackgroundColor(p.nativeChipBorder);
        capsule.addView(sep, new LinearLayout.LayoutParams(
                Math.max(1, UiSheetComponents.dp(activity, 0.8f)),
                UiSheetComponents.dp(activity, 18)));

        ImageView downBtn = buildCapsuleStepButton(
                activity, p,
                UiVectorIcons.chevronDown(p.textPrimary),
                item.canMoveLater && item.onMoveLater != null,
                radius,
                item.onMoveLater,
                item.onMoveToLast);
        capsule.addView(downBtn, new LinearLayout.LayoutParams(halfW, h));

        return capsule;
    }

    private static ImageView buildCapsuleStepButton(
            Activity activity,
            UiDesign.Palette p,
            Drawable icon,
            boolean enabled,
            float radius,
            Runnable onClick,
            Runnable onLongClick) {
        ImageView btn = new ImageView(activity);
        btn.setImageDrawable(icon);
        btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = UiSheetComponents.dp(activity, 6.5f);
        btn.setPadding(pad, pad, pad, pad);
        btn.setEnabled(enabled);
        btn.setAlpha(enabled ? 1f : 0.25f);
        if (enabled) {
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius * 0.6f));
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

    private static View buildHideButton(
            Activity activity, UiBottomSheet sheet, UiDesign.Palette p, HubActionItem item) {
        float r = UiSheetComponents.dp(activity, 9f);
        ImageView btn = new ImageView(activity);
        int pad = UiSheetComponents.dp(activity, 7.5f);
        btn.setPadding(pad, pad, pad, pad);
        btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(p.nativeChipBg);
        bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.7f)), p.nativeChipBorder);
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        btn.setImageDrawable(UiVectorIcons.eyeOffIcon(p.textSecondary));
        btn.setContentDescription(Translator.get(Keys.MenuHubHideAction));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sheet.showToast(Translator.get(Keys.MenuHubHiddenToast));
            item.onHide.run();
        });
        return btn;
    }

    private static View buildShowPill(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            HubActionItem item) {
        boolean isTg = item.isTelegramNative;
        int fg = isTg ? resolveTelegramTextColor(p) : p.tokens.accentText;
        float pillR = UiSheetComponents.dp(activity, 9f);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(UiSheetComponents.dp(activity, 30));
        box.setPadding(
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(pillR);
        bg.setColor(isTg
                ? ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 24 : 38)
                : p.accentSoft);
        bg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 0.7f)),
                ContrastGuard.withAlpha(isTg ? TELEGRAM_BRAND_BLUE : p.accentBlue, 95));
        box.setBackground(bg);
        box.setForeground(UiDesign.createPillRippleOverlay(p.ripple, pillR));
        UiDesign.attachPressScale(box);

        int iconPx = UiSheetComponents.dp(activity, 13);
        ImageView plusIv = new ImageView(activity);
        plusIv.setImageDrawable(UiVectorIcons.plusIcon(fg));
        plusIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(iconPx, iconPx);

        TextView tv = new TextView(activity);
        tv.setText(Translator.get(Keys.MenuHubShowAction));
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);

        if (rtl) {
            iLp.leftMargin = UiSheetComponents.dp(activity, 4);
            box.addView(tv, UiSheetComponents.wrapWrap());
            box.addView(plusIv, iLp);
        } else {
            iLp.rightMargin = UiSheetComponents.dp(activity, 4);
            box.addView(plusIv, iLp);
            box.addView(tv, UiSheetComponents.wrapWrap());
        }

        box.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sheet.showToast(Translator.get(Keys.MenuHubRestoredToast));
            item.onRestore.run();
        });
        return box;
    }

    private static View createFullHairline(Activity activity, UiDesign.Palette p) {
        View div = new View(activity);
        div.setBackgroundColor(p.divider);
        div.setAlpha(0.7f);
        div.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, UiSheetComponents.dp(activity, 0.6f))));
        return div;
    }

    private static View createInsetHairline(
            Activity activity, UiDesign.Palette p, boolean rtl, int insetPx, int outerPx) {
        View div = new View(activity);
        div.setBackgroundColor(p.divider);
        div.setAlpha(0.75f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, UiSheetComponents.dp(activity, 0.6f)));
        if (rtl) {
            lp.leftMargin = outerPx;
            lp.rightMargin = insetPx;
        } else {
            lp.leftMargin = insetPx;
            lp.rightMargin = outerPx;
        }
        div.setLayoutParams(lp);
        return div;
    }

    private static Drawable createBoundedRippleRow(int bgColor, int rippleColor) {
        ColorDrawable mask = new ColorDrawable(Color.WHITE);
        ColorDrawable content = bgColor == Color.TRANSPARENT ? null : new ColorDrawable(bgColor);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static void addInlineDisabledSection(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parentCard,
            String sectionKey,
            List<HubActionItem> disabledItems,
            boolean editMode,
            boolean defaultExpanded,
            Map<String, Boolean> expandState) {
        if (parentCard == null || disabledItems == null || disabledItems.isEmpty()) return;

        parentCard.addView(createFullHairline(activity, p));

        LinearLayout disabledZone = new LinearLayout(activity);
        disabledZone.setOrientation(LinearLayout.VERTICAL);
        disabledZone.setBackgroundColor(Color.argb(p.light ? 8 : 20, 0, 0, 0));

        boolean expanded = isInitiallyExpanded(expandState, sectionKey, defaultExpanded);

        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setMinimumHeight(UiSheetComponents.dp(activity, 42));
        headerRow.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 7));
        headerRow.setBackground(UiDesign.createRowRipple(p.ripple));

        int eyeSize = UiSheetComponents.dp(activity, 15);
        ImageView eyeIv = new ImageView(activity);
        eyeIv.setImageDrawable(UiVectorIcons.eyeOffIcon(p.textMuted));
        eyeIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams eyeLp = new LinearLayout.LayoutParams(eyeSize, eyeSize);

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
        mutedPillBg.setCornerRadius(UiSheetComponents.dp(activity, 9));
        mutedPillBg.setColor(ContrastGuard.withAlpha(p.textMuted, p.light ? 24 : 34));
        pill.root.setBackground(mutedPillBg);
        pill.label.setTextColor(p.textSecondary);
        pill.chevron.setImageDrawable(UiVectorIcons.chevronDown(p.textSecondary));
        LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

        if (rtl) {
            pillLp.rightMargin = UiSheetComponents.dp(activity, 8);
            eyeLp.leftMargin = UiSheetComponents.dp(activity, 8);
            headerRow.addView(pill.root, pillLp);
            headerRow.addView(titleTv, titleLp);
            headerRow.addView(eyeIv, eyeLp);
        } else {
            eyeLp.rightMargin = UiSheetComponents.dp(activity, 8);
            pillLp.leftMargin = UiSheetComponents.dp(activity, 8);
            headerRow.addView(eyeIv, eyeLp);
            headerRow.addView(titleTv, titleLp);
            headerRow.addView(pill.root, pillLp);
        }
        disabledZone.addView(headerRow, UiSheetComponents.matchWrap());

        attachExpandableAccordion(
                activity, p, disabledZone, headerRow, pill.chevron,
                sectionKey, expanded, expandState,
                body -> addActionList(activity, sheet, p, mediumTf, rtl, body, disabledItems, editMode, true));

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
                card.addView(createFullHairline(activity, p));
            }
            DrawerSection sec = sections.get(i);
            boolean initiallyExpanded = isInitiallyExpanded(expandState, sec.id, defaultExpanded);

            LinearLayout headerRow = new LinearLayout(activity);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));
            headerRow.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 10));
            headerRow.setBackground(UiDesign.createRowRipple(p.ripple));

            ImageView badge = createSectionBadge(
                    activity, p, sec.useBrandEmblem, sec.badgeColor, sec.iconType);
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 20), UiSheetComponents.dp(activity, 20));

            LinearLayout titleCol = new LinearLayout(activity);
            titleCol.setOrientation(LinearLayout.VERTICAL);

            boolean isTelegramDrawer = sec.badgeColor == TELEGRAM_BRAND_BLUE;
            TextView titleTv = new TextView(activity);
            titleTv.setText(sec.title);
            titleTv.setTextColor(isTelegramDrawer ? resolveTelegramTextColor(p) : p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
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
            if (isTelegramDrawer) {
                GradientDrawable tgPillBg = new GradientDrawable();
                tgPillBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
                tgPillBg.setColor(ContrastGuard.withAlpha(TELEGRAM_BRAND_BLUE, p.light ? 24 : 38));
                pill.root.setBackground(tgPillBg);
                int tgText = resolveTelegramTextColor(p);
                pill.label.setTextColor(tgText);
                pill.chevron.setImageDrawable(UiVectorIcons.chevronDown(tgText));
            }
            LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

            if (rtl) {
                pillLp.rightMargin = UiSheetComponents.dp(activity, 8);
                badgeLp.leftMargin = UiSheetComponents.dp(activity, 9);
                headerRow.addView(pill.root, pillLp);
                headerRow.addView(titleCol, titleColLp);
                headerRow.addView(badge, badgeLp);
            } else {
                badgeLp.rightMargin = UiSheetComponents.dp(activity, 9);
                pillLp.leftMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(badge, badgeLp);
                headerRow.addView(titleCol, titleColLp);
                headerRow.addView(pill.root, pillLp);
            }
            card.addView(headerRow, UiSheetComponents.matchWrap());

            attachExpandableAccordion(
                    activity, p, card, headerRow, pill.chevron,
                    sec.id, initiallyExpanded, expandState, sec.bodyPopulator);
        }

        sheet.content.addView(card,
                topMargin ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
        return card;
    }

    private static boolean isInitiallyExpanded(
            Map<String, Boolean> expandState, String key, boolean defaultExpanded) {
        return (expandState != null && expandState.containsKey(key))
                ? Boolean.TRUE.equals(expandState.get(key))
                : defaultExpanded;
    }

    private static void attachExpandableAccordion(
            Activity activity,
            UiDesign.Palette p,
            LinearLayout parent,
            LinearLayout headerRow,
            ImageView chevron,
            String stateKey,
            boolean initiallyExpanded,
            Map<String, Boolean> expandState,
            Consumer<LinearLayout> bodyPopulator) {
        if (chevron != null) {
            chevron.setRotation(initiallyExpanded ? 180f : 0f);
        }
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        final boolean[] populated = {false};
        if (initiallyExpanded) {
            populated[0] = true;
            body.addView(createFullHairline(activity, p));
            if (bodyPopulator != null) {
                bodyPopulator.accept(body);
            }
            body.setVisibility(View.VISIBLE);
        } else {
            body.setVisibility(View.GONE);
        }
        parent.addView(body, UiSheetComponents.matchWrap());

        headerRow.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            boolean expand = body.getVisibility() != View.VISIBLE;
            if (expand && !populated[0]) {
                populated[0] = true;
                body.addView(createFullHairline(activity, p));
                if (bodyPopulator != null) {
                    bodyPopulator.accept(body);
                }
            }
            if (expandState != null) {
                expandState.put(stateKey, expand);
            }
            body.setVisibility(expand ? View.VISIBLE : View.GONE);
            if (chevron != null) {
                chevron.animate().rotation(expand ? 180f : 0f).setDuration(180).start();
            }
        });
    }

    static final class UnifiedHubEntry {
        final String id;
        final String label;
        final String badgeText;
        final String disabledSettingKey;
        final int directIconRes;
        final Drawable directDrawable;
        final String[] iconNames;
        final int fallbackVectorIcon;
        final boolean useBrandGhost;
        final int accentColor;
        final boolean danger;
        final boolean isTelegramNative;
        final Runnable onClick;

        private UnifiedHubEntry(Builder b) {
            this.id = b.id;
            this.label = b.label;
            this.badgeText = b.badgeText;
            this.disabledSettingKey = b.disabledSettingKey;
            this.directIconRes = b.directIconRes;
            this.directDrawable = b.directDrawable;
            this.iconNames = b.iconNames;
            this.fallbackVectorIcon = b.fallbackVectorIcon;
            this.useBrandGhost = b.useBrandGhost;
            this.accentColor = b.accentColor;
            this.danger = b.danger;
            this.isTelegramNative = b.isTelegramNative;
            this.onClick = b.onClick;
        }

        static Builder builder(String id, String label, int accentColor) {
            return new Builder(id, label, accentColor);
        }

        static final class Builder {
            private final String id;
            private final String label;
            private final int accentColor;
            private String badgeText;
            private String disabledSettingKey;
            private int directIconRes;
            private Drawable directDrawable;
            private String[] iconNames;
            private int fallbackVectorIcon;
            private boolean useBrandGhost;
            private boolean danger;
            private boolean isTelegramNative;
            private Runnable onClick;

            private Builder(String id, String label, int accentColor) {
                this.id = id;
                this.label = label;
                this.accentColor = accentColor;
            }

            Builder badge(String badgeText) {
                this.badgeText = badgeText;
                return this;
            }

            Builder disabledSettingKey(String disabledSettingKey) {
                this.disabledSettingKey = disabledSettingKey;
                return this;
            }

            Builder directIcon(int directIconRes) {
                this.directIconRes = directIconRes;
                return this;
            }

            Builder directDrawable(Drawable directDrawable) {
                this.directDrawable = directDrawable;
                return this;
            }

            Builder icons(String[] iconNames, int fallbackVectorIcon) {
                this.iconNames = iconNames;
                this.fallbackVectorIcon = fallbackVectorIcon;
                return this;
            }

            Builder brandGhost(boolean useBrandGhost) {
                this.useBrandGhost = useBrandGhost;
                return this;
            }

            Builder danger(boolean danger) {
                this.danger = danger;
                return this;
            }

            Builder telegramNative(boolean telegramNative) {
                this.isTelegramNative = telegramNative;
                return this;
            }

            Builder onClick(Runnable onClick) {
                this.onClick = onClick;
                return this;
            }

            UnifiedHubEntry build() {
                return new UnifiedHubEntry(this);
            }
        }
    }

    private static LinearLayout createPinnedGroupCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String countLabel) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 9));

        ImageView badge = new ImageView(activity);
        int badgeSize = UiSheetComponents.dp(activity, 20);
        int badgePad = UiSheetComponents.dp(activity, 3.5f);
        badge.setPadding(badgePad, badgePad, badgePad, badgePad);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(UiSheetComponents.dp(activity, 5.5f));
        badgeBg.setColor(p.accentBlue);
        badge.setBackground(badgeBg);
        badge.setImageDrawable(UiVectorIcons.pinIcon(p.tokens.onAccentText, true));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);

        TextView headerTv = new TextView(activity);
        headerTv.setText(title);
        headerTv.setTextColor(p.tokens.accentText);
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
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
            countPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            countPill.setTypeface(mediumTf);
            countPill.setTextColor(p.tokens.accentText);
            countPill.setSingleLine(true);
            countPill.setPadding(
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 2.5f),
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 2.5f));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setCornerRadius(UiSheetComponents.dp(activity, 9));
            cBg.setColor(p.accentSoft);
            countPill.setBackground(cBg);
        }

        if (rtl) {
            if (countPill != null) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.rightMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(countPill, cLp);
            }
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 9);
            headerRow.addView(headerTv, titleLp);
            headerRow.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 9);
            headerRow.addView(badge, badgeLp);
            headerRow.addView(headerTv, titleLp);
            if (countPill != null) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.leftMargin = UiSheetComponents.dp(activity, 8);
                headerRow.addView(countPill, cLp);
            }
        }
        card.addView(headerRow, UiSheetComponents.matchWrap());
        card.addView(createFullHairline(activity, p));
        return card;
    }

    /**
     * Shared unified renderer for Main, Chat, and Message Hubs.
     * Edit mode renders all items (TeleVip + Telegram native) inside one reorderable card
     * with inline Hidden restore; Normal mode splits live items into Card 1 (In-Hub) and
     * Card 2 (Pinned), with inline collapsed Hidden on the last active card.
     */
    static void renderUnifiedHubContent(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String normalSubtitle,
            String editCardTitle,
            MenuHubConfig.Scope scope,
            MenuHubConfig.State[] hubHolder,
            boolean[] editMode,
            Map<String, Boolean> expandState,
            boolean isReRender,
            List<UnifiedHubEntry> normalItems,
            List<UnifiedHubEntry> notEnabledItems,
            List<UnifiedHubEntry> editItems,
            List<String> editLiveNativeIds,
            Runnable topSlot,
            Runnable bottomDrawers,
            Runnable onAfterMutation) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderUnifiedHubContent(
                activity, sheet, p, mediumTf, rtl, normalSubtitle, editCardTitle,
                scope, hubHolder, editMode, expandState, true,
                normalItems, notEnabledItems, editItems, editLiveNativeIds, topSlot, bottomDrawers, onAfterMutation);

        configureEditHeader(
                sheet, p, normalSubtitle, editMode[0],
                () -> {
                    editMode[0] = !editMode[0];
                    rerender.run();
                });

        String scopeKey = scope.name().toLowerCase(java.util.Locale.US);

        if (editMode[0]) {
            final Runnable[] syncReset = new Runnable[1];
            syncReset[0] = addCustomizeResetCard(
                    activity, sheet, p, mediumTf, rtl,
                    () -> MenuHubConfig.countCustomizations(hubHolder[0], scope) > 0,
                    () -> {
                        MenuHubConfig.resetCustomizations(hubHolder[0], scope);
                        MenuHubConfig.save(hubHolder[0]);
                        if (onAfterMutation != null) onAfterMutation.run();
                        rerender.run();
                    });

            List<UnifiedHubEntry> safeEdit = editItems != null ? new ArrayList<>(editItems) : new ArrayList<>();
            List<String> editOrder = MenuHubConfig.getOrderedIds(hubHolder[0], scope, editLiveNativeIds);
            safeEdit.sort(java.util.Comparator.comparingInt(e -> {
                int idx = editOrder.indexOf(e.id);
                return idx >= 0 ? idx : Integer.MAX_VALUE;
            }));
            List<UnifiedHubEntry> active = new ArrayList<>();
            List<String> visibleIds = new ArrayList<>();
            List<UnifiedHubEntry> hidden = new ArrayList<>();
            for (UnifiedHubEntry e : safeEdit) {
                if (MenuHubConfig.isHidden(hubHolder[0], scope, e.id)) {
                    hidden.add(e);
                } else {
                    active.add(e);
                    visibleIds.add(e.id);
                }
            }

            String countLabel = hidden.isEmpty()
                    ? String.valueOf(active.size())
                    : (active.size() + "/" + safeEdit.size());
            LinearLayout card = createBrandGroupCard(
                    activity, p, mediumTf, rtl,
                    editCardTitle, true, 0, 0, countLabel,
                    Translator.get(Keys.MsgMenuHideNativeHint));

            if (!active.isEmpty()) {
                List<HubActionItem> rows = new ArrayList<>(active.size());
                for (int i = 0; i < active.size(); i++) {
                    final UnifiedHubEntry entry = active.get(i);
                    rows.add(HubActionItem.builder(entry.label, entry.accentColor)
                            .badge(entry.badgeText)
                            .disabledSettingKey(entry.disabledSettingKey)
                            .directIcon(entry.directIconRes)
                            .directDrawable(entry.directDrawable)
                            .icons(entry.iconNames, entry.fallbackVectorIcon)
                            .brandGhost(entry.useBrandGhost)
                            .danger(entry.danger)
                            .telegramNative(entry.isTelegramNative)
                            .pinning(
                                    () -> MenuHubConfig.isPinned(hubHolder[0], scope, entry.id),
                                    () -> {
                                        boolean nowPinned = MenuHubConfig.togglePin(hubHolder[0], scope, entry.id);
                                        MenuHubConfig.save(hubHolder[0]);
                                        if (onAfterMutation != null) onAfterMutation.run();
                                        if (syncReset[0] != null) syncReset[0].run();
                                        return nowPinned;
                                    })
                            .onHide(() -> {
                                MenuHubConfig.setHidden(hubHolder[0], scope, entry.id, true);
                                MenuHubConfig.save(hubHolder[0]);
                                if (onAfterMutation != null) onAfterMutation.run();
                                rerender.run();
                            })
                            .reorder(
                                    i > 0,
                                    i + 1 < active.size(),
                                    () -> {
                                        if (MenuHubConfig.moveItem(hubHolder[0], scope, visibleIds, entry.id, -1, editLiveNativeIds)) {
                                            MenuHubConfig.save(hubHolder[0]);
                                            if (onAfterMutation != null) onAfterMutation.run();
                                            rerender.run();
                                        }
                                    },
                                    () -> {
                                        if (MenuHubConfig.moveItem(hubHolder[0], scope, visibleIds, entry.id, 1, editLiveNativeIds)) {
                                            MenuHubConfig.save(hubHolder[0]);
                                            if (onAfterMutation != null) onAfterMutation.run();
                                            rerender.run();
                                        }
                                    },
                                    () -> {
                                        if (MenuHubConfig.moveItem(hubHolder[0], scope, visibleIds, entry.id, Integer.MIN_VALUE, editLiveNativeIds)) {
                                            MenuHubConfig.save(hubHolder[0]);
                                            if (onAfterMutation != null) onAfterMutation.run();
                                            rerender.run();
                                        }
                                    },
                                    () -> {
                                        if (MenuHubConfig.moveItem(hubHolder[0], scope, visibleIds, entry.id, Integer.MAX_VALUE, editLiveNativeIds)) {
                                            MenuHubConfig.save(hubHolder[0]);
                                            if (onAfterMutation != null) onAfterMutation.run();
                                            rerender.run();
                                        }
                                    })
                            .build());
                }
                addActionList(activity, sheet, p, mediumTf, rtl, card, rows, true, false);
            } else {
                addInlineCardHint(activity, card, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
            }

            if (!hidden.isEmpty()) {
                List<HubActionItem> hiddenRows = new ArrayList<>(hidden.size());
                for (UnifiedHubEntry entry : hidden) {
                    hiddenRows.add(HubActionItem.builder(entry.label, entry.accentColor)
                            .badge(entry.badgeText)
                            .disabledSettingKey(entry.disabledSettingKey)
                            .directIcon(entry.directIconRes)
                            .directDrawable(entry.directDrawable)
                            .icons(entry.iconNames, entry.fallbackVectorIcon)
                            .brandGhost(entry.useBrandGhost)
                            .danger(entry.danger)
                            .telegramNative(entry.isTelegramNative)
                            .onRestore(() -> {
                                MenuHubConfig.setHidden(hubHolder[0], scope, entry.id, false);
                                MenuHubConfig.save(hubHolder[0]);
                                if (onAfterMutation != null) onAfterMutation.run();
                                rerender.run();
                            })
                            .build());
                }
                addInlineDisabledSection(
                        activity, sheet, p, mediumTf, rtl, card,
                        scopeKey + "_edit_hidden", hiddenRows, true, true, expandState);
            }

            sheet.content.addView(card, UiSheetComponents.matchWrap());
        } else {
            int beforeTop = sheet.content.getChildCount();
            if (topSlot != null) {
                topSlot.run();
            }
            boolean hasContentAbove = sheet.content.getChildCount() > beforeTop;

            List<UnifiedHubEntry> safeNormal = normalItems != null ? normalItems : new ArrayList<>();
            List<UnifiedHubEntry> inHub = new ArrayList<>();
            List<UnifiedHubEntry> pinned = new ArrayList<>();
            List<UnifiedHubEntry> hidden = new ArrayList<>();
            for (UnifiedHubEntry e : safeNormal) {
                if (MenuHubConfig.isHidden(hubHolder[0], scope, e.id)) {
                    hidden.add(e);
                } else if (MenuHubConfig.isPinned(hubHolder[0], scope, e.id)) {
                    pinned.add(e);
                } else {
                    inHub.add(e);
                }
            }

            // Re-sort pinned and inHub using current unified state so toggling pin moves items into exact order
            List<String> normLiveIds = new ArrayList<>(safeNormal.size());
            Set<String> normLiveNativeIds = new HashSet<>();
            for (UnifiedHubEntry e : safeNormal) {
                normLiveIds.add(e.id);
                if (e.isTelegramNative) normLiveNativeIds.add(e.id);
            }
            List<String> orderedIds = MenuHubConfig.getOrderedIds(
                    hubHolder[0], scope, new ArrayList<>(normLiveNativeIds));
            java.util.Comparator<UnifiedHubEntry> byOrder = java.util.Comparator.comparingInt(e -> {
                int idx = orderedIds.indexOf(e.id);
                return idx >= 0 ? idx : Integer.MAX_VALUE;
            });
            inHub.sort(byOrder);
            pinned.sort(byOrder);
            hidden.sort(byOrder);

            LinearLayout lastCard = null;
            boolean hasNotEnabled = notEnabledItems != null && !notEnabledItems.isEmpty();
            if (!inHub.isEmpty() || (pinned.isEmpty() && (!hidden.isEmpty() || !hasNotEnabled))) {
                LinearLayout hubCard = createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        PopupMenuStyler.HUB_BRAND_TITLE, true, 0, 0,
                        String.valueOf(inHub.size()), null);
                if (!inHub.isEmpty()) {
                    addActionList(activity, sheet, p, mediumTf, rtl, hubCard,
                            buildNormalUnifiedRows(inHub, scope, hubHolder, onAfterMutation, rerender),
                            false, false);
                } else {
                    addInlineCardHint(activity, hubCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }
                sheet.content.addView(hubCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
                hasContentAbove = true;
                lastCard = hubCard;
            }

            if (!pinned.isEmpty()) {
                LinearLayout pinnedCard = createPinnedGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubPinned),
                        String.valueOf(pinned.size()));
                addActionList(activity, sheet, p, mediumTf, rtl, pinnedCard,
                        buildNormalUnifiedRows(pinned, scope, hubHolder, onAfterMutation, rerender),
                        false, false);
                sheet.content.addView(pinnedCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
                hasContentAbove = true;
                lastCard = pinnedCard;
            }

            if (!hidden.isEmpty() && lastCard != null) {
                List<HubActionItem> hiddenRows = new ArrayList<>(hidden.size());
                for (UnifiedHubEntry entry : hidden) {
                    hiddenRows.add(HubActionItem.builder(entry.label, entry.accentColor)
                            .badge(entry.badgeText)
                            .disabledSettingKey(entry.disabledSettingKey)
                            .directIcon(entry.directIconRes)
                            .directDrawable(entry.directDrawable)
                            .icons(entry.iconNames, entry.fallbackVectorIcon)
                            .brandGhost(entry.useBrandGhost)
                            .danger(entry.danger)
                            .telegramNative(entry.isTelegramNative)
                            .onClick(entry.onClick)
                            .build());
                }
                addInlineDisabledSection(
                        activity, sheet, p, mediumTf, rtl, lastCard,
                        scopeKey + "_normal_hidden", hiddenRows, false, false, expandState);
            }

            if (hasNotEnabled) {
                List<DrawerSection> notEnabledSections = new ArrayList<>(1);
                List<HubActionItem> promptRows = new ArrayList<>(notEnabledItems.size());
                for (UnifiedHubEntry entry : notEnabledItems) {
                    promptRows.add(HubActionItem.builder(entry.label, entry.accentColor)
                            .disabledSettingKey(entry.disabledSettingKey)
                            .directIcon(entry.directIconRes)
                            .directDrawable(entry.directDrawable)
                            .icons(entry.iconNames, entry.fallbackVectorIcon)
                            .brandGhost(entry.useBrandGhost)
                            .danger(entry.danger)
                            .build());
                }
                notEnabledSections.add(new DrawerSection(
                        scopeKey + "_not_enabled",
                        Translator.get(Keys.MenuHubNotEnabled),
                        null,
                        false,
                        p.textMuted,
                        UiVectorIcons.ICON_UI,
                        promptRows.size(),
                        body -> addActionList(activity, sheet, p, mediumTf, rtl, body, promptRows, false, true)));
                addExpandableDrawersCard(
                        activity, sheet, p, mediumTf, rtl, notEnabledSections, expandState, false, hasContentAbove);
                hasContentAbove = true;
            }

            if (bottomDrawers != null) {
                bottomDrawers.run();
            }

            addPinHintFooter(activity, sheet, p);
        }

        if (isReRender) {
            sheet.setActiveScrollY(savedScrollY);
        }
    }

    private static List<HubActionItem> buildNormalUnifiedRows(
            List<UnifiedHubEntry> entries,
            MenuHubConfig.Scope scope,
            MenuHubConfig.State[] hubHolder,
            Runnable onAfterMutation,
            Runnable rerender) {
        List<HubActionItem> rows = new ArrayList<>(entries.size());
        for (UnifiedHubEntry entry : entries) {
            rows.add(HubActionItem.builder(entry.label, entry.accentColor)
                    .badge(entry.badgeText)
                    .directIcon(entry.directIconRes)
                    .directDrawable(entry.directDrawable)
                    .icons(entry.iconNames, entry.fallbackVectorIcon)
                    .brandGhost(entry.useBrandGhost)
                    .danger(entry.danger)
                    .telegramNative(entry.isTelegramNative)
                    .pinning(
                            () -> MenuHubConfig.isPinned(hubHolder[0], scope, entry.id),
                            () -> {
                                boolean nowPinned = MenuHubConfig.togglePin(hubHolder[0], scope, entry.id);
                                MenuHubConfig.save(hubHolder[0]);
                                if (onAfterMutation != null) onAfterMutation.run();
                                rerender.run();
                                return nowPinned;
                            })
                    .onClick(entry.onClick)
                    .build());
        }
        return rows;
    }

    static void addPinHintFooter(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p) {
        TextView hintTv = new TextView(activity);
        hintTv.setText(Translator.get(Keys.MenuHubPinHint));
        hintTv.setTextColor(p.textMuted);
        hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        hintTv.setGravity(Gravity.CENTER);
        hintTv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams lp = UiSheetComponents.topMarginLp(activity, 10);
        lp.leftMargin = UiSheetComponents.dp(activity, 8);
        lp.rightMargin = UiSheetComponents.dp(activity, 8);
        sheet.content.addView(hintTv, lp);
    }
}
