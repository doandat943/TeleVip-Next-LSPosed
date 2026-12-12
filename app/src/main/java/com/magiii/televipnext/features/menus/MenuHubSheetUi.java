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
import android.widget.HorizontalScrollView;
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
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.LocaleController;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Shared native-caliber single-column interactive UI builders for TeleVip Next's Main, Chat,
 * and Message Hubs: real Telegram vector icon resolution inside tinted squircle wells,
 * unmistakable Telegram brand micro-badges, inset hairlines, compact iOS segmented controls,
 * and ergonomic 1:1 vertical reorder capsules.
 */
final class MenuHubSheetUi {

    static final int TELEGRAM_BRAND_BLUE = 0xFF229ED9;

    private MenuHubSheetUi() {}

    static final class HubActionItem {
        final String label;
        final String badgeText;
        final int directIconRes;
        final String[] iconNames;
        final int fallbackVectorIcon;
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

        HubActionItem(
                String label,
                String badgeText,
                int directIconRes,
                String[] iconNames,
                int fallbackVectorIcon,
                int accentColor,
                boolean danger,
                boolean isTelegramNative,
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
            this.directIconRes = directIconRes;
            this.iconNames = iconNames;
            this.fallbackVectorIcon = fallbackVectorIcon;
            this.accentColor = accentColor;
            this.danger = danger;
            this.isTelegramNative = isTelegramNative;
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

    static void addQuickAiStrip(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            List<String> chipLabels,
            List<Runnable> chipActions,
            Runnable onMoreClick) {
        if (chipLabels == null || chipLabels.isEmpty()) return;

        HorizontalScrollView hsv = new HorizontalScrollView(activity);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hsv.setClipToPadding(false);

        LinearLayout strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(
                UiSheetComponents.dp(activity, 2),
                0,
                UiSheetComponents.dp(activity, 2),
                UiSheetComponents.dp(activity, 2));

        int aiColor = Color.rgb(168, 85, 247);
        int aiTint = normalizeIconTint(p, aiColor);
        float iconRadius = UiSheetComponents.dp(activity, 15f);
        ImageView sparkBtn = new ImageView(activity);
        int sparkSize = UiSheetComponents.dp(activity, 31);
        int sparkPad = UiSheetComponents.dp(activity, 7);
        sparkBtn.setPadding(sparkPad, sparkPad, sparkPad, sparkPad);
        sparkBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable sparkBg = new GradientDrawable();
        sparkBg.setCornerRadius(iconRadius);
        sparkBg.setColor(ContrastGuard.withAlpha(aiColor, p.light ? 26 : 42));
        sparkBg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 0.7f)),
                ContrastGuard.withAlpha(aiColor, p.light ? 44 : 68));
        sparkBtn.setBackground(sparkBg);
        sparkBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, iconRadius));
        sparkBtn.setImageDrawable(UiDesign.UiIcons.iconDrawable(UiDesign.ICON_SPARKLES, aiTint));
        sparkBtn.setContentDescription(Translator.get(Keys.AiMessageMenuTitle));
        UiDesign.attachPressScale(sparkBtn);
        if (onMoreClick != null) {
            sparkBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                onMoreClick.run();
            });
        }
        strip.addView(sparkBtn, new LinearLayout.LayoutParams(sparkSize, sparkSize));

        int gap = UiSheetComponents.dp(activity, 6);
        int count = Math.min(chipLabels.size(), chipActions != null ? chipActions.size() : 0);
        for (int i = 0; i < count; i++) {
            final Runnable act = chipActions.get(i);
            TextView chip = buildStripChip(activity, p, mediumTf, chipLabels.get(i), iconRadius, true);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                if (act != null) act.run();
            });
            LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
            cLp.setMarginStart(gap);
            strip.addView(chip, cLp);
        }

        if (onMoreClick != null) {
            TextView moreChip = buildStripChip(activity, p, mediumTf, "\u2026", iconRadius, false);
            moreChip.setContentDescription(Translator.get(Keys.AiMessageMenuTitle));
            moreChip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                onMoreClick.run();
            });
            LinearLayout.LayoutParams mLp = UiSheetComponents.wrapWrap();
            mLp.setMarginStart(gap);
            strip.addView(moreChip, mLp);
        }

        hsv.addView(strip, UiSheetComponents.wrapWrap());
        sheet.content.addView(hsv, UiSheetComponents.matchWrap());
    }

    private static TextView buildStripChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String label,
            float radiusPx,
            boolean accentTint) {
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTextColor(accentTint ? p.tokens.accentText : p.textSecondary);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        chip.setTypeface(mediumTf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(activity, 31));
        chip.setPadding(
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);
        bg.setColor(accentTint ? p.accentSoft : p.nativeChipBg);
        bg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 0.7f)),
                accentTint ? ContrastGuard.withAlpha(p.accentBlue, 72) : p.nativeChipBorder);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radiusPx));
        UiDesign.attachPressScale(chip);
        return chip;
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
        card.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView labelTv = new TextView(activity);
        labelTv.setText(Translator.get(Keys.MenuHubLayoutMode));
        labelTv.setTextColor(p.textSecondary);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        labelTv.setTypeface(mediumTf);
        labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        View resetPill = null;
        if (hasCustomizations && onReset != null) {
            resetPill = buildResetPill(activity, sheet, p, mediumTf, rtl, onReset);
        }

        if (rtl) {
            if (resetPill != null) {
                LinearLayout.LayoutParams rLp = UiSheetComponents.wrapWrap();
                rLp.rightMargin = UiSheetComponents.dp(activity, 8);
                topRow.addView(resetPill, rLp);
            }
            topRow.addView(labelTv, labelLp);
        } else {
            topRow.addView(labelTv, labelLp);
            if (resetPill != null) {
                LinearLayout.LayoutParams rLp = UiSheetComponents.wrapWrap();
                rLp.leftMargin = UiSheetComponents.dp(activity, 8);
                topRow.addView(resetPill, rLp);
            }
        }
        card.addView(topRow, UiSheetComponents.matchWrap());

        // Sleek 2-segment iOS-style mode selector track
        String[] modeLabels = {
                Translator.get(Keys.MenuHubModeHub),
                Translator.get(Keys.MenuHubModeFlat)
        };
        LinearLayout track = new LinearLayout(activity);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        int trackPad = UiSheetComponents.dp(activity, 3);
        track.setPadding(trackPad, trackPad, trackPad, trackPad);
        float trackRadius = UiSheetComponents.dp(activity, 11f);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(trackRadius);
        trackBg.setColor(p.nativeChipBg);
        trackBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.7f)), p.nativeChipBorder);
        track.setBackground(trackBg);

        final float segRadius = UiSheetComponents.dp(activity, 8.5f);
        final TextView[] segments = new TextView[modeLabels.length];
        final Runnable sync = () -> {
            int sel = modeGetter.get();
            for (int i = 0; i < segments.length; i++) {
                boolean active = (i == sel);
                if (active) {
                    GradientDrawable activeBg = new GradientDrawable();
                    activeBg.setCornerRadius(segRadius);
                    activeBg.setColor(p.accentBlue);
                    segments[i].setBackground(activeBg);
                    segments[i].setTextColor(p.tokens.onAccentText);
                } else {
                    segments[i].setBackground(null);
                    segments[i].setTextColor(p.textSecondary);
                }
            }
        };

        for (int i = 0; i < modeLabels.length; i++) {
            final int idx = i;
            TextView seg = new TextView(activity);
            seg.setText(modeLabels[i]);
            seg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            seg.setTypeface(mediumTf);
            seg.setGravity(Gravity.CENTER);
            seg.setSingleLine(true);
            seg.setEllipsize(TextUtils.TruncateAt.END);
            seg.setForeground(UiDesign.createPillRippleOverlay(p.ripple, segRadius));
            UiDesign.attachPressScale(seg);
            seg.setOnClickListener(v -> {
                int prev = modeGetter.get();
                if (prev != idx) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                modeSetter.set(idx);
                sync.run();
                if (idx == MenuHubConfig.MODE_FLAT && prev != MenuHubConfig.MODE_FLAT) {
                    sheet.showToast(Translator.get(Keys.MenuHubFlatModeToast));
                }
            });
            segments[i] = seg;
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            track.addView(seg, sLp);
        }
        sync.run();

        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(activity, 36));
        trackLp.topMargin = UiSheetComponents.dp(activity, 8);
        card.addView(track, trackLp);

        sheet.content.addView(card, UiSheetComponents.matchWrap());
    }

    private static View buildResetPill(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Runnable onReset) {
        float pillR = UiSheetComponents.dp(activity, 9f);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(
                UiSheetComponents.dp(activity, 9),
                UiSheetComponents.dp(activity, 4.5f),
                UiSheetComponents.dp(activity, 9),
                UiSheetComponents.dp(activity, 4.5f));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(pillR);
        bg.setColor(p.nativeChipBg);
        bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.7f)), p.nativeChipBorder);
        box.setBackground(bg);
        box.setForeground(UiDesign.createPillRippleOverlay(p.ripple, pillR));
        UiDesign.attachPressScale(box);

        int iconSize = UiSheetComponents.dp(activity, 13);
        ImageView iv = new ImageView(activity);
        iv.setImageDrawable(UiDesign.UiIcons.restartIcon(p.textSecondary));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(iconSize, iconSize);

        TextView tv = new TextView(activity);
        tv.setText(Translator.get(Keys.MenuHubResetPins));
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);

        if (rtl) {
            ivLp.leftMargin = UiSheetComponents.dp(activity, 4);
            box.addView(tv, UiSheetComponents.wrapWrap());
            box.addView(iv, ivLp);
        } else {
            ivLp.rightMargin = UiSheetComponents.dp(activity, 4);
            box.addView(iv, ivLp);
            box.addView(tv, UiSheetComponents.wrapWrap());
        }

        box.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sheet.showToast(Translator.get(Keys.MenuHubResetDoneToast));
            onReset.run();
        });
        return box;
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
            badge.setImageDrawable(UiDesign.UiIcons.brandEmblemDrawable(p, radius));
        } else {
            badge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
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
            TextView pillTv = buildDynamicBadgePill(activity, p, mediumTf, item.badgeText);
            final ImageView pinIndicator = (item.pinnedGetter != null && item.onTogglePin != null)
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
                if (item.onClick != null) {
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
                sheet.showToast(Translator.get(item.isTelegramNative
                        ? Keys.MenuHubNativeRestoredToast
                        : Keys.MenuHubRestoredToast));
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

        int leadGap = UiSheetComponents.dp(activity, 10);
        int trailGap = UiSheetComponents.dp(activity, 8);
        if (rtl) {
            if (ctrlCluster.getChildCount() > 0) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.rightMargin = trailGap;
                row.addView(ctrlCluster, cLp);
            }
            titleLp.rightMargin = leadGap;
            row.addView(titleTv, titleLp);
            row.addView(iconWell, iconLp);
        } else {
            row.addView(iconWell, iconLp);
            titleLp.leftMargin = leadGap;
            row.addView(titleTv, titleLp);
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
                    UiDesign.UiIcons.iconDrawable(UiDesign.ICON_TELEGRAM, Color.WHITE));
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(badgeSize, badgeSize);
            bLp.gravity = Gravity.BOTTOM | (rtl ? Gravity.LEFT : Gravity.RIGHT);
            container.addView(tgCornerBadge, bLp);
        }

        return container;
    }

    private static Drawable resolveActionDrawable(
            Activity activity, HubActionItem item, int tintColor) {
        int resId = item.directIconRes;
        if (resId == 0 && item.iconNames != null && item.iconNames.length > 0) {
            resId = SettingsIconResolver.resolveDrawableId(activity, item.iconNames);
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
                : (item.isTelegramNative ? UiDesign.ICON_TELEGRAM : UiDesign.ICON_MESSAGES);
        return UiDesign.UiIcons.iconDrawable(fallback, tintColor);
    }

    private static int normalizeIconTint(UiDesign.Palette p, int rawTint) {
        int cardBg = ContrastGuard.compositeOver(p.cardFillTop, p.baseBg);
        return ContrastGuard.ensureContrast(rawTint, cardBg, p.light ? 3.2 : 4.0);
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
        btn.setImageDrawable(UiDesign.UiIcons.pinIcon(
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
            btn.setImageDrawable(UiDesign.UiIcons.pinIcon(
                    isTg ? Color.WHITE : p.tokens.onAccentText, true));
        } else {
            bg.setColor(p.nativeChipBg);
            bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.7f)), p.nativeChipBorder);
            btn.setImageDrawable(UiDesign.UiIcons.pinIcon(p.textSecondary, false));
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
                UiDesign.UiIcons.chevronUp(p.textPrimary),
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
                UiDesign.UiIcons.chevronDown(p.textPrimary),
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
        btn.setImageDrawable(UiDesign.UiIcons.eyeOffIcon(p.textSecondary));
        btn.setContentDescription(Translator.get(Keys.MenuHubHideAction));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sheet.showToast(Translator.get(item.isTelegramNative
                    ? Keys.MenuHubNativeHiddenToast
                    : Keys.MenuHubHiddenToast));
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
        plusIv.setImageDrawable(UiDesign.UiIcons.plusIcon(fg));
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
            sheet.showToast(Translator.get(isTg
                    ? Keys.MenuHubNativeRestoredToast
                    : Keys.MenuHubRestoredToast));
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

        boolean expanded = (expandState != null && expandState.containsKey(sectionKey))
                ? Boolean.TRUE.equals(expandState.get(sectionKey))
                : defaultExpanded;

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
        eyeIv.setImageDrawable(UiDesign.UiIcons.eyeOffIcon(p.textMuted));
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
        pill.chevron.setImageDrawable(UiDesign.UiIcons.chevronDown(p.textSecondary));
        pill.chevron.setRotation(expanded ? 180f : 0f);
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

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        final boolean[] populated = { false };
        if (expanded) {
            populated[0] = true;
            body.addView(createFullHairline(activity, p));
            addActionList(activity, sheet, p, mediumTf, rtl, body, disabledItems, editMode, true);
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
                body.addView(createFullHairline(activity, p));
                addActionList(activity, sheet, p, mediumTf, rtl, body, disabledItems, editMode, true);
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
                card.addView(createFullHairline(activity, p));
            }
            DrawerSection sec = sections.get(i);
            boolean initiallyExpanded = (expandState != null && expandState.containsKey(sec.id))
                    ? Boolean.TRUE.equals(expandState.get(sec.id))
                    : defaultExpanded;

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
                pill.chevron.setImageDrawable(UiDesign.UiIcons.chevronDown(tgText));
            }
            pill.chevron.setRotation(initiallyExpanded ? 180f : 0f);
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

            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            final boolean[] populated = {false};
            if (initiallyExpanded) {
                populated[0] = true;
                body.addView(createFullHairline(activity, p));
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
                    body.addView(createFullHairline(activity, p));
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
                topMargin ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
        return card;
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

    static String[] resolveNativeOptionIconNames(int optId) {
        switch (MessageMenuConfig.canonicalNativeOptionId(optId)) {
            case 8: return new String[]{"msg_reply", "menu_reply"};
            case 2: return new String[]{"msg_forward"};
            case 3: return new String[]{"msg_copy"};
            case 22: return new String[]{"msg_link2", "msg_link"};
            case 13: return new String[]{"msg_pin", "msg_unpin"};
            case 1: return new String[]{"msg_delete"};
            case 4: return new String[]{"msg_gallery", "msg_photos", "msg_save"};
            case 10: return new String[]{"msg_download"};
            case 11: return new String[]{"msg_gif", "msg_saved"};
            case 9: return new String[]{"msg_sticker", "msg_add"};
            case 12: return new String[]{"msg_edit"};
            case 6: return new String[]{"msg_share", "msg_forward"};
            case 23: return new String[]{"msg_report", "msg_info"};
            case 27: return new String[]{"msg_discussion", "msg_replies", "msg_message"};
            case 29: return new String[]{"msg_translate", "msg_language"};
            case 30: return new String[]{"msg_transcribe", "msg_voice_unmuted"};
            case 32: return new String[]{"msg_topics", "msg_go_up"};
            default: return new String[]{"msg_info"};
        }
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
