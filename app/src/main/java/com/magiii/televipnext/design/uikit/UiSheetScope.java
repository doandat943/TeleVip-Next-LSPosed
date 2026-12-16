package com.magiii.televipnext.design.uikit;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;

/**
 * Key-first declarative builder bound to a {@link UiBottomSheet}.
 *
 * <p>Passing an i18n {@code Keys.*} constant once to {@link #master}, {@link #tabs},
 * {@link #toggle}, {@link #chips}, {@link #value}, or {@link #action} both resolves the localized
 * label and automatically registers the built row with {@link UiBottomSheet}'s navigation session
 * for long-press deep-link copying and post-enter spotlight arrival.
 */
public final class UiSheetScope {

    public final Activity activity;
    public final UiBottomSheet sheet;
    public final UiDesign.Palette palette;
    public final Typeface mediumTf;
    public final boolean rtl;

    private UiSheetScope(UiBottomSheet sheet, Typeface mediumTf) {
        this.sheet = sheet;
        this.activity = sheet.getActivity();
        this.palette = sheet.getPalette();
        this.mediumTf = mediumTf != null ? mediumTf : AndroidHelpers.mediumTypeface();
        this.rtl = Translator.isRtl();
    }

    public static UiSheetScope of(UiBottomSheet sheet) {
        return new UiSheetScope(sheet, AndroidHelpers.mediumTypeface());
    }

    public static UiSheetScope of(UiBottomSheet sheet, Typeface mediumTf) {
        return new UiSheetScope(sheet, mediumTf);
    }

    public LinearLayout card() {
        return UiSheetComponents.createCard(activity, palette);
    }

    public LinearLayout sectionHeader(LinearLayout card, String titleKey, int badgeColor, int iconType) {
        LinearLayout header = UiSheetComponents.createSectionHeaderRow(
                activity, palette, mediumTf, Translator.get(titleKey), badgeColor, iconType);
        card.addView(header);
        return header;
    }

    public UiDesign.PillSwitchView master(
            String titleKey,
            String subtitle,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate) {
        UiDesign.PillSwitchView sw = UiSheetComponents.addPinnedMasterCard(
                activity, sheet, palette, mediumTf, rtl,
                Translator.get(titleKey), subtitle, getter, setter, onUpdate);
        sheet.bindMaster(sw);
        return sw;
    }

    public UiBottomSheet.TabController tabs(String... tabKeys) {
        return sheet.setupTabsByKeys(tabKeys, 0);
    }

    public UiBottomSheet.TabController tabs(int initialIndex, String... tabKeys) {
        return sheet.setupTabsByKeys(tabKeys, initialIndex);
    }

    public UiDesign.PillSwitchView toggle(
            LinearLayout card,
            UiOptionSpec opt,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate) {
        return toggle(card, opt, getter, setter, onUpdate, true);
    }

    public UiDesign.PillSwitchView toggle(
            LinearLayout card,
            UiOptionSpec opt,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        String title = Translator.get(opt.titleKey);
        String desc = opt.descKey != null ? Translator.get(opt.descKey) : null;
        return toggleText(card, opt.id, title, desc, getter, setter, onUpdate, withDivider);
    }

    public UiDesign.PillSwitchView toggle(
            LinearLayout card,
            String titleKey,
            String descKey,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate) {
        return toggle(card, titleKey, descKey, getter, setter, onUpdate, true);
    }

    public UiDesign.PillSwitchView toggle(
            LinearLayout card,
            String titleKey,
            String descKey,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        String title = Translator.get(titleKey);
        String desc = descKey != null ? Translator.get(descKey) : null;
        return toggleText(card, titleKey, title, desc, getter, setter, onUpdate, withDivider);
    }

    public UiDesign.PillSwitchView toggleText(
            LinearLayout card,
            String optionKey,
            String title,
            String desc,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        UiDesign.PillSwitchView sw = UiSheetComponents.addToggleRow(
                activity, palette, null, rtl, card, title, desc, getter, setter, onUpdate, withDivider);
        if (optionKey != null && card.getChildCount() > 0) {
            sheet.bindOption(card.getChildAt(card.getChildCount() - 1), optionKey, title);
        }
        return sw;
    }

    public Runnable chips(
            LinearLayout card,
            UiOptionSpec opt,
            String[] labels,
            UiSheetComponents.IntGetter getter,
            UiSheetComponents.IntSetter setter,
            boolean withDivider) {
        String title = Translator.get(opt.titleKey);
        Runnable sync = UiSheetComponents.addChipSelectorRow(
                activity, palette, mediumTf, rtl, card, title, labels, getter, setter, withDivider);
        if (card.getChildCount() > 0) {
            sheet.bindOption(card.getChildAt(card.getChildCount() - 1), opt.id, title);
        }
        return sync;
    }

    public Runnable chips(
            LinearLayout card,
            String titleKey,
            String[] labels,
            UiSheetComponents.IntGetter getter,
            UiSheetComponents.IntSetter setter,
            boolean withDivider) {
        String title = Translator.get(titleKey);
        Runnable sync = UiSheetComponents.addChipSelectorRow(
                activity, palette, mediumTf, rtl, card, title, labels, getter, setter, withDivider);
        if (card.getChildCount() > 0) {
            sheet.bindOption(card.getChildAt(card.getChildCount() - 1), titleKey, title);
        }
        return sync;
    }

    public UiSheetComponents.ChipGridRow chipGrid(
            LinearLayout card,
            UiOptionSpec opt,
            String[] labels,
            int[] rowCounts,
            UiSheetComponents.IntGetter getter,
            UiSheetComponents.IntSetter setter,
            boolean withDivider) {
        String title = Translator.get(opt.titleKey);
        UiSheetComponents.ChipGridRow row = UiSheetComponents.addChipGridRow(
                activity, palette, mediumTf, rtl, card, title, labels, rowCounts, getter, setter, withDivider);
        sheet.bindOption(row.container, opt.id, title);
        return row;
    }

    public UiSheetComponents.SliderRow slider(
            LinearLayout card,
            UiOptionSpec opt,
            int min,
            int max,
            int step,
            int initialValue,
            UiSheetComponents.IntFormatter formatter,
            UiSheetComponents.OnSliderChanged onChanged,
            boolean withDivider) {
        String title = Translator.get(opt.titleKey);
        String desc = opt.descKey != null
                ? Translator.get(opt.descKey)
                : Translator.getOrDefault(opt.titleKey + "Desc", null);
        UiSheetComponents.SliderRow row = UiSheetComponents.addSliderRow(
                activity, palette, mediumTf, rtl, card, title, desc,
                min, max, step, initialValue, formatter, onChanged, withDivider);
        sheet.bindOption(row.container, opt.id, title);
        return row;
    }

    public TextView value(
            LinearLayout card,
            UiOptionSpec opt,
            String valueText,
            Runnable onClick,
            boolean withDivider) {
        String title = Translator.get(opt.titleKey);
        String desc = opt.descKey != null ? Translator.get(opt.descKey) : null;
        return valueText(card, opt.id, title, desc, valueText, onClick, withDivider);
    }

    public TextView value(
            LinearLayout card,
            String titleKey,
            String descKey,
            String valueText,
            Runnable onClick,
            boolean withDivider) {
        String title = Translator.get(titleKey);
        String desc = descKey != null ? Translator.get(descKey) : null;
        return valueText(card, titleKey, title, desc, valueText, onClick, withDivider);
    }

    public TextView valueText(
            LinearLayout card,
            String optionKey,
            String title,
            String desc,
            String valueText,
            Runnable onClick,
            boolean withDivider) {
        TextView tv = UiSheetComponents.addValueRow(
                activity, palette, null, rtl, card, title, desc, valueText, onClick, withDivider);
        if (optionKey != null && card.getChildCount() > 0) {
            sheet.bindOption(card.getChildAt(card.getChildCount() - 1), optionKey, title);
        }
        return tv;
    }

    public TextView action(
            LinearLayout card,
            UiOptionSpec opt,
            int textColor,
            boolean withDivider,
            Runnable onClick) {
        String title = Translator.get(opt.titleKey);
        return actionText(card, opt.id, title, textColor, withDivider, onClick);
    }

    public TextView action(
            LinearLayout card,
            String titleKey,
            int textColor,
            boolean withDivider,
            Runnable onClick) {
        String title = Translator.get(titleKey);
        return actionText(card, titleKey, title, textColor, withDivider, onClick);
    }

    public TextView actionText(
            LinearLayout card,
            String optionKey,
            String title,
            int textColor,
            boolean withDivider,
            Runnable onClick) {
        TextView tv = UiSheetComponents.addActionRow(
                activity, palette, mediumTf, rtl, card, title, textColor, withDivider, onClick);
        if (optionKey != null) {
            sheet.bindOption(tv, optionKey, title);
        }
        return tv;
    }

    public TextView hint(LinearLayout card, String textKey) {
        return UiSheetComponents.addCardHint(activity, palette, rtl, card, Translator.get(textKey));
    }

    public void bind(View view, UiOptionSpec opt) {
        if (opt == null) return;
        sheet.bindOption(view, opt.id, Translator.get(opt.titleKey));
    }

    public void bind(View view, UiOptionSpec opt, String displayTitle) {
        if (opt == null) return;
        sheet.bindOption(view, opt.id, displayTitle);
    }

    public void bind(View view, String optionKey) {
        sheet.bindOption(view, optionKey);
    }

    public void bind(View view, String optionKey, String displayTitle) {
        sheet.bindOption(view, optionKey, displayTitle);
    }

    public void bindMaster(View view) {
        sheet.bindMaster(view);
    }

    public void bindAction(View rowOrNull, UiOptionSpec opt, Runnable action) {
        if (opt == null) return;
        sheet.bindAction(rowOrNull, opt.id, Translator.get(opt.titleKey), action);
    }

    public void bindAction(View rowOrNull, String optionKey, String displayTitle, Runnable action) {
        sheet.bindAction(rowOrNull, optionKey, displayTitle, action);
    }

    public void bindTab(int tabIndex, UiOptionSpec opt) {
        if (opt == null) return;
        sheet.bindTab(tabIndex, opt.id);
    }

    public void bindTab(int tabIndex, String tabKey) {
        sheet.bindTab(tabIndex, tabKey);
    }

    public void clearBindings() {
        sheet.clearOptionBindings();
    }

    public void applyEnabledAlpha(boolean enabled, View... views) {
        float alpha = enabled ? 1.0f : 0.55f;
        if (views == null) return;
        for (View v : views) {
            if (v != null) v.setAlpha(alpha);
        }
    }
}
