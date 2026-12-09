package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for configuring Auto-Split Long Messages: master switch, chunk size preset,
 * sequential delivery delay, reply-on-first-chunk, and silent follow-up chunks.
 */
final class AutoSplitSheet {

    private AutoSplitSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AutoSplitLongMessages), 0.85f, 620);
            LinearLayout content = sheet.content;

            final AutoSplitConfig.State state = AutoSplitConfig.load().copy();

            // 1. Master Toggle Card
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            toggleCard.setClipToOutline(true);

            // 2. Options Card
            LinearLayout optionsCard = new LinearLayout(activity);
            optionsCard.setOrientation(LinearLayout.VERTICAL);
            optionsCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            optionsCard.setClipToOutline(true);
            optionsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.AutoSplitOptionsSection),
                    Color.rgb(0, 122, 255), UiDesign.ICON_MESSAGES));

            final Runnable[] refreshChips = new Runnable[2];
            Runnable persistAndRefresh = () -> {
                AutoSplitConfig.save(state);
                optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (refreshChips[0] != null) refreshChips[0].run();
                if (refreshChips[1] != null) refreshChips[1].run();
                if (onChanged != null) onChanged.run();
            };

            addToggleRow(activity, p, rtl, toggleCard, Keys.AutoSplitLongMessages, null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.AutoSplitLongMessagesHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setLineSpacing(CreditsSheet.dp(activity, 2f), 1.0f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintLp.setMargins(CreditsSheet.dp(activity, 16), 0, CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
            toggleCard.addView(hintTv, hintLp);

            content.addView(toggleCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Chunk size chip selector
            String[] sizeLabels = new String[AutoSplitConfig.CHUNK_SIZE_PRESETS.length];
            for (int i = 0; i < AutoSplitConfig.CHUNK_SIZE_PRESETS.length; i++) {
                sizeLabels[i] = String.valueOf(AutoSplitConfig.CHUNK_SIZE_PRESETS[i]);
            }
            refreshChips[0] = addChipPickerRow(
                    activity, p, mediumTf, rtl, optionsCard,
                    Translator.get(Keys.AutoSplitChunkSize),
                    sizeLabels,
                    () -> indexOfInt(AutoSplitConfig.CHUNK_SIZE_PRESETS, state.maxChunkLength, 3),
                    idx -> {
                        state.maxChunkLength = AutoSplitConfig.CHUNK_SIZE_PRESETS[idx];
                        persistAndRefresh.run();
                    });

            // Delay chip selector
            String[] delayLabels = {
                    Translator.get(Keys.AutoSplitDelayInstant),
                    "250ms",
                    "500ms",
                    "1s"
            };
            refreshChips[1] = addChipPickerRow(
                    activity, p, mediumTf, rtl, optionsCard,
                    Translator.get(Keys.AutoSplitChunkDelay),
                    delayLabels,
                    () -> indexOfInt(AutoSplitConfig.DELAY_MS_PRESETS, state.chunkDelayMs, 1),
                    idx -> {
                        state.chunkDelayMs = AutoSplitConfig.DELAY_MS_PRESETS[idx];
                        persistAndRefresh.run();
                    });

            addToggleRow(activity, p, rtl, optionsCard,
                    Keys.AutoSplitReplyFirstOnly, Keys.AutoSplitReplyFirstOnlyDesc,
                    () -> state.replyFirstChunkOnly, v -> state.replyFirstChunkOnly = v,
                    persistAndRefresh, true);

            addToggleRow(activity, p, rtl, optionsCard,
                    Keys.AutoSplitSilentFollowUp, Keys.AutoSplitSilentFollowUpDesc,
                    () -> state.silentFollowUpChunks, v -> state.silentFollowUpChunks = v,
                    persistAndRefresh, true);

            LinearLayout.LayoutParams optLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            optLp.topMargin = CreditsSheet.dp(activity, 12);
            content.addView(optionsCard, optLp);

            optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            if (refreshChips[0] != null) refreshChips[0].run();
            if (refreshChips[1] != null) refreshChips[1].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private interface IntGetter { int get(); }
    private interface IntSetter { void set(int idx); }
    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    private static int indexOfInt(int[] arr, int val, int fallback) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == val) return i;
        }
        return fallback;
    }

    private static Runnable addChipPickerRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            String[] labels,
            IntGetter selectedIdxGetter,
            IntSetter onSelected) {
        card.addView(CreditsSheet.createDivider(activity, p));
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));

        TextView titleTv = new TextView(activity);
        titleTv.setText(label);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        box.addView(titleTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.topMargin = CreditsSheet.dp(activity, 8);

        final TextView[] chips = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(activity);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(CreditsSheet.dp(activity, 8), CreditsSheet.dp(activity, 7),
                    CreditsSheet.dp(activity, 8), CreditsSheet.dp(activity, 7));
            chip.setOnClickListener(v -> onSelected.set(idx));
            chips[i] = chip;

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = CreditsSheet.dp(activity, 6);
            chipRow.addView(chip, lp);
        }
        box.addView(chipRow, crLp);
        card.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return () -> {
            int sel = selectedIdxGetter.get();
            for (int i = 0; i < chips.length; i++) {
                boolean active = (i == sel);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(CreditsSheet.dp(activity, 9));
                bg.setColor(active ? p.accentBlue : p.accentSoft);
                chips[i].setBackground(bg);
                chips[i].setTextColor(active ? Color.WHITE : p.textPrimary);
            }
        };
    }

    private static void addToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String titleKey,
            String descKey,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        if (withDivider) {
            card.addView(CreditsSheet.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (descKey != null) {
            TextView subTv = new TextView(activity);
            subTv.setText(Translator.get(descKey));
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = CreditsSheet.dp(activity, 2);
            textCol.addView(subTv, subLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, getter.get(), p);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = CreditsSheet.dp(activity, 12);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = CreditsSheet.dp(activity, 12);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            boolean next = !getter.get();
            setter.set(next);
            sw.setChecked(next, true);
            onUpdate.run();
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
