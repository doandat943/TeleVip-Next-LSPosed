package com.magiii.televipnext.features.filters.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
/**
 * Unified "Apply to" scope selector used by {@link MessageFilterSheet} across Global Settings,
 * in-chat rule management, and direct message-context filtering. Lets every rule target any combination
 * of chat categories ({@code Channels}, {@code Groups}, {@code Private Chats}) and/or one or more
 * specific chats chosen via an in-sheet searchable Telegram dialog picker.
 */
final class FilterScopePicker {

    private static final int[] CATEGORY_BITS = {
            MessageFilterConfig.SCOPE_CHANNELS,
            MessageFilterConfig.SCOPE_GROUPS,
            MessageFilterConfig.SCOPE_PRIVATE
    };

    final LinearLayout root;

    private final Activity activity;
    private final UiBottomSheet sheet;
    private final UiDesign.Palette p;
    private final Typeface mediumTf;
    private final boolean rtl;
    private final Runnable beforeOpenPicker;
    private final Runnable onChanged;

    private final TextView summaryTv;
    private final TextView[] categoryChips = new TextView[CATEGORY_BITS.length];
    private final UiWrapFlowLayout chatsChipGroup;

    private int chatScopeMask;
    private final LinkedHashMap<Long, String> selectedChats = new LinkedHashMap<>();

    FilterScopePicker(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int initialScopeMask,
            Map<Long, String> initialTargetChats,
            Runnable beforeOpenPicker,
            Runnable onChanged) {
        this.activity = activity;
        this.sheet = sheet;
        this.p = p;
        this.mediumTf = mediumTf;
        this.rtl = rtl;
        this.beforeOpenPicker = beforeOpenPicker;
        this.onChanged = onChanged;
        this.chatScopeMask = initialScopeMask & MessageFilterConfig.SCOPE_ALL;
        if (initialTargetChats != null) {
            for (Map.Entry<Long, String> e : initialTargetChats.entrySet()) {
                if (e.getKey() != null && e.getKey() != 0L) {
                    selectedChats.put(e.getKey(), UiChatPickerPage.resolveChatDisplayName(e.getKey(), e.getValue()));
                }
            }
        }

        this.root = new LinearLayout(activity);
        this.root.setOrientation(LinearLayout.VERTICAL);

        // Header row: "Apply to" + concise live summary
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(Keys.FilterScopeTitle));
        titleTv.setTextColor(p.textMuted);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        this.summaryTv = new TextView(activity);
        this.summaryTv.setTextColor(p.tokens.accentText);
        this.summaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        this.summaryTv.setTypeface(mediumTf);
        this.summaryTv.setSingleLine(true);
        this.summaryTv.setEllipsize(TextUtils.TruncateAt.END);
        this.summaryTv.setMaxWidth(AndroidHelpers.dp(activity, 180));

        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
        headerRow.addView(titleTv, titleLp);
        headerRow.addView(summaryTv, wrapWrap());
        this.root.addView(headerRow, matchWrap());

        // Row 1: Chat category toggle chips (Channels / Groups / Private Chats)
        String[] catLabels = {
                Translator.get(Keys.FilterScopeChannels),
                Translator.get(Keys.FilterScopeGroups),
                Translator.get(Keys.FilterScopePrivate)
        };
        UiWrapFlowLayout categoryGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        for (int i = 0; i < CATEGORY_BITS.length; i++) {
            final int bit = CATEGORY_BITS[i];
            TextView chip = MessageFilterSheetWidgets.makeChip(activity, p, mediumTf, catLabels[i]);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                chatScopeMask ^= bit;
                render();
                if (this.onChanged != null) this.onChanged.run();
            });
            categoryChips[i] = chip;
            categoryGroup.addView(chip);
        }
        LinearLayout.LayoutParams catLp = matchWrap();
        catLp.topMargin = AndroidHelpers.dp(activity, 8);
        this.root.addView(categoryGroup, catLp);

        // Row 2: Specific target chat chips + "+ Add chats…" button
        this.chatsChipGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        LinearLayout.LayoutParams chatsLp = matchWrap();
        chatsLp.topMargin = AndroidHelpers.dp(activity, 8);
        this.root.addView(this.chatsChipGroup, chatsLp);

        render();
    }

    boolean hasAnyTarget() {
        return (chatScopeMask & MessageFilterConfig.SCOPE_ALL) != 0 || !selectedChats.isEmpty();
    }

    void applyToRule(FilterRule rule) {
        if (rule == null) return;
        rule.includedChats = new ArrayList<>();
        for (Map.Entry<Long, String> e : selectedChats.entrySet()) {
            rule.addIncludedChat(e.getKey(), e.getValue());
        }
        rule.chatScopeMask = chatScopeMask & MessageFilterConfig.SCOPE_ALL;
    }

    private void render() {
        for (int i = 0; i < CATEGORY_BITS.length; i++) {
            MessageFilterSheetWidgets.styleChip(activity, p, categoryChips[i], (chatScopeMask & CATEGORY_BITS[i]) != 0);
        }

        chatsChipGroup.removeAllViews();
        for (Map.Entry<Long, String> e : selectedChats.entrySet()) {
            final long did = e.getKey();
            final String title = e.getValue();
            chatsChipGroup.addView(buildRemovableChatChip(did, title));
        }
        chatsChipGroup.addView(buildAddChatChip());

        String summary = formatScopeSummary(chatScopeMask, selectedChats);
        if (summary.isEmpty()) {
            summaryTv.setVisibility(View.GONE);
        } else {
            summaryTv.setText(summary);
            summaryTv.setVisibility(View.VISIBLE);
        }
    }

    private View buildRemovableChatChip(long dialogId, String title) {
        LinearLayout chip = new LinearLayout(activity);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(AndroidHelpers.dp(activity, 40));
        chip.setPaddingRelative(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));

        int chipBgCol = ContrastGuard.withAlpha(p.accentBlue, p.light ? 24 : 40);
        int chipStrokeCol = ContrastGuard.withAlpha(p.accentBlue, p.light ? 88 : 115);
        int effBg = ContrastGuard.compositeOver(chipBgCol, p.cardFillTop);
        int safeAccentFg = ContrastGuard.ensureContrast(
                p.tokens.accentText, effBg, ContrastGuard.MIN_TEXT_CONTRAST);

        float radius = AndroidHelpers.dp(activity, 16);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(chipBgCol);
        bg.setStroke(AndroidHelpers.dp(activity, 1), chipStrokeCol);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(chip);

        TextView labelTv = new TextView(activity);
        labelTv.setText(truncate(title, 22));
        labelTv.setTextColor(safeAccentFg);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        labelTv.setTypeface(mediumTf);
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setMaxWidth(AndroidHelpers.dp(activity, 200));

        TextView removeTv = new TextView(activity);
        removeTv.setText("\u00D7");
        removeTv.setTextColor(safeAccentFg);
        removeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        removeTv.setTypeface(mediumTf);
        LinearLayout.LayoutParams xLp = wrapWrap();
        xLp.setMarginStart(AndroidHelpers.dp(activity, 6));

        chip.addView(labelTv, wrapWrap());
        chip.addView(removeTv, xLp);
        chip.setOnClickListener(v -> {
            selectedChats.remove(dialogId);
            render();
            if (onChanged != null) onChanged.run();
        });
        return chip;
    }

    private View buildAddChatChip() {
        int bgCol = ContrastGuard.withAlpha(p.accentBlue, p.light ? 12 : 22);
        int strokeCol = ContrastGuard.withAlpha(p.accentBlue, p.light ? 105 : 130);
        int effBg = ContrastGuard.compositeOver(bgCol, p.cardFillTop);
        int safeAccentFg = ContrastGuard.ensureContrast(
                p.tokens.accentText, effBg, ContrastGuard.MIN_TEXT_CONTRAST);

        TextView btn = new TextView(activity);
        btn.setText("+ " + Translator.get(Keys.FilterAddChats));
        btn.setTextColor(safeAccentFg);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 40));
        btn.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));

        float radius = AndroidHelpers.dp(activity, 16);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(bgCol);
        bg.setStroke(AndroidHelpers.dp(activity, 1), strokeCol);
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> openChatPickerPage());
        return btn;
    }

    // -------------------------------------------------------------------------
    // In-Sheet Searchable Chat Picker Sub-Page
    // -------------------------------------------------------------------------

    private void openChatPickerPage() {
        if (beforeOpenPicker != null) beforeOpenPicker.run();
        UiChatPickerPage.open(
                activity,
                sheet,
                p,
                mediumTf,
                rtl,
                null,
                UiChatPickerPage.forMap(selectedChats),
                () -> {
                    render();
                    if (onChanged != null) onChanged.run();
                });
    }

    // -------------------------------------------------------------------------
    // Shared Scope Summary Formatting (used by FilterScopePicker & Rule List)
    // -------------------------------------------------------------------------

    static String formatScopeSummary(FilterRule rule) {
        if (rule == null) return "";
        int mask = rule.getEffectiveChatScopeMask();
        LinkedHashMap<Long, String> chats = new LinkedHashMap<>();
        for (MessageFilterConfig.ChatRef c : rule.getIncludedChats()) {
            chats.put(c.id, UiChatPickerPage.resolveChatDisplayName(c.id, c.title));
        }
        return formatScopeSummary(mask, chats);
    }

    static String formatScopeSummary(int mask, Map<Long, String> targetChats) {
        int m = mask & MessageFilterConfig.SCOPE_ALL;
        String catSummary = "";
        if (m == MessageFilterConfig.SCOPE_ALL) {
            catSummary = Translator.get(Keys.FilterScopeAllChats);
        } else if (m != 0) {
            List<String> parts = new ArrayList<>();
            if ((m & MessageFilterConfig.SCOPE_CHANNELS) != 0) parts.add(Translator.get(Keys.FilterScopeChannels));
            if ((m & MessageFilterConfig.SCOPE_GROUPS) != 0) parts.add(Translator.get(Keys.FilterScopeGroups));
            if ((m & MessageFilterConfig.SCOPE_PRIVATE) != 0) parts.add(Translator.get(Keys.FilterScopePrivate));
            catSummary = TextUtils.join(", ", parts);
        }

        int chatCount = targetChats != null ? targetChats.size() : 0;
        if (chatCount == 0) {
            return catSummary;
        }
        if (!catSummary.isEmpty()) {
            if (chatCount == 1) {
                String first = targetChats.values().iterator().next();
                return catSummary + " + " + truncate(first, 18);
            }
            return catSummary + " +" + chatCount;
        }
        List<String> names = new ArrayList<>();
        for (String name : targetChats.values()) {
            names.add(truncate(name, 20));
            if (names.size() >= 2) break;
        }
        String joined = TextUtils.join(", ", names);
        if (chatCount > 2) {
            return joined + " (+" + (chatCount - 2) + ")";
        }
        return joined;
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private static String truncate(String s, int maxLen) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > maxLen ? t.substring(0, maxLen - 1) + "\u2026" : t;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
