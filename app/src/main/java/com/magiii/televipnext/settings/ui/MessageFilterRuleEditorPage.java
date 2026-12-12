package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.PresetPack;
import com.magiii.televipnext.features.filters.MessageFilterEngine;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.KeywordTagEditor;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Unified Rule Editor sub-page &amp; inline form shared by {@link MessageFilterSheet#show},
 * {@link MessageFilterSheet#showForChat}, and {@link MessageFilterSheet#showForMessage}.
 */
final class MessageFilterRuleEditorPage {

    private MessageFilterRuleEditorPage() {}

    static void openRuleEditorPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int errorColor,
            int successColor,
            long chatDialogId,
            String chatTitle,
            FilterRule existingRule,
            PresetPack initialTemplate,
            TextView toastView,
            Handler mainHandler,
            Runnable[] hideToastHolder,
            Runnable onChanged) {
        final boolean isEditing = existingRule != null;
        final EditText[] activeInputHolder = new EditText[1];
        LinearLayout page = sheet.pushPage(
                Translator.get(isEditing ? Keys.FilterEditTitle : Keys.FilterAddTitle),
                () -> MessageFilterSheetWidgets.hideKeyboard(activity, activeInputHolder[0]));
        if (page == null) return;

        populateRuleEditorContent(
                activity, sheet, page, p, mediumTf, rtl, errorColor, successColor,
                chatDialogId, chatTitle, existingRule, initialTemplate, null,
                activeInputHolder, toastView, mainHandler, hideToastHolder,
                onChanged, sheet::popPage);
    }

    static void populateRuleEditorContent(
            Activity activity,
            UiBottomSheet sheet,
            LinearLayout page,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int errorColor,
            int successColor,
            long chatDialogId,
            String chatTitle,
            FilterRule existingRule,
            PresetPack initialTemplate,
            MessageSnapshot sourceSnapshot,
            EditText[] activeInputHolder,
            TextView toastView,
            Handler mainHandler,
            Runnable[] hideToastHolder,
            Runnable onChanged,
            Runnable onAfterSave) {
        final boolean isEditing = existingRule != null;

        // ---------------------------------------------------------------------
        // Card 0 (optional — only when opened from a specific message): Message Preview
        // ---------------------------------------------------------------------
        if (sourceSnapshot != null) {
            String preview = sourceSnapshot.combinedPreviewText();
            if (preview.length() > 160) {
                preview = preview.substring(0, 159) + "\u2026";
            }
            if (!TextUtils.isEmpty(preview) || !TextUtils.isEmpty(sourceSnapshot.senderName)) {
                LinearLayout previewCard = UiSheetComponents.createCard(activity, p);
                previewCard.setPadding(
                        UiSheetComponents.dp(activity, 14),
                        UiSheetComponents.dp(activity, 11),
                        UiSheetComponents.dp(activity, 14),
                        UiSheetComponents.dp(activity, 11));

                StringBuilder meta = new StringBuilder();
                if (!TextUtils.isEmpty(sourceSnapshot.senderName)) {
                    meta.append(sourceSnapshot.senderName);
                } else if (sourceSnapshot.senderId != 0L) {
                    meta.append("ID ").append(MessageFilterConfig.normalizePeerId(sourceSnapshot.senderId));
                }
                if (sourceSnapshot.forwarded && !TextUtils.isEmpty(sourceSnapshot.forwardSourceName)) {
                    if (meta.length() > 0) meta.append(rtl ? "  \u2190  " : "  \u2192  ");
                    meta.append(sourceSnapshot.forwardSourceName);
                }
                if (meta.length() > 0) {
                    TextView metaTv = new TextView(activity);
                    metaTv.setText(meta.toString());
                    metaTv.setTextColor(p.tokens.accentText);
                    metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    metaTv.setTypeface(mediumTf);
                    metaTv.setSingleLine(true);
                    metaTv.setEllipsize(TextUtils.TruncateAt.END);
                    metaTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    metaTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    previewCard.addView(metaTv);
                }
                if (!TextUtils.isEmpty(preview)) {
                    TextView snippetTv = new TextView(activity);
                    snippetTv.setText(preview);
                    snippetTv.setTextColor(p.textSecondary);
                    snippetTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    snippetTv.setMaxLines(3);
                    snippetTv.setEllipsize(TextUtils.TruncateAt.END);
                    snippetTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1f);
                    snippetTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    snippetTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
                    if (meta.length() > 0) sLp.topMargin = UiSheetComponents.dp(activity, 4);
                    previewCard.addView(snippetTv, sLp);
                }
                page.addView(previewCard, UiSheetComponents.matchWrap());
            }
        }

        // Initial form state (unified across Global Settings, In-Chat, and Message Context)
        int initialScopeMask = chatDialogId != 0L
                ? MessageFilterConfig.SCOPE_NONE
                : MessageFilterConfig.SCOPE_DEFAULT;
        Map<Long, String> initialTargetChats = new LinkedHashMap<>();
        if (chatDialogId != 0L) {
            initialTargetChats.put(
                    chatDialogId,
                    UiChatPickerPage.resolveChatDisplayName(chatDialogId, chatTitle));
        }
        final boolean[] caseSensitive = {false};
        final int[] typeMask = {MessageFilterConfig.TYPE_MASK_ANY};
        String initialBlockPattern = "";
        String initialWhitePattern = "";
        String initialLabel = "";

        if (existingRule != null) {
            initialScopeMask = existingRule.getEffectiveChatScopeMask();
            initialTargetChats.clear();
            for (MessageFilterConfig.ChatRef c : existingRule.getIncludedChats()) {
                initialTargetChats.put(
                        c.id,
                        UiChatPickerPage.resolveChatDisplayName(c.id, c.title));
            }
            caseSensitive[0] = existingRule.caseSensitive;
            typeMask[0] = existingRule.getEffectiveTypeMask();
            initialBlockPattern = existingRule.getEffectiveBlockPattern();
            initialWhitePattern = existingRule.getEffectiveWhitelistPattern();
            initialLabel = existingRule.label != null ? existingRule.label : "";
        } else if (initialTemplate != null && initialTemplate.rules != null && !initialTemplate.rules.isEmpty()) {
            FilterRule tpl = initialTemplate.rules.get(0);
            if (chatDialogId == 0L) {
                initialScopeMask = tpl.getEffectiveChatScopeMask();
            }
            caseSensitive[0] = tpl.caseSensitive;
            typeMask[0] = tpl.getEffectiveTypeMask();
            initialBlockPattern = tpl.getEffectiveBlockPattern();
            initialWhitePattern = tpl.getEffectiveWhitelistPattern();
            initialLabel = MessageFilterSheetWidgets.templateDisplayLabel(initialTemplate);
        }

        // ---------------------------------------------------------------------
        // Card 1: Unified Apply to (Channels / Groups / Private + Specific Chats Picker)
        // ---------------------------------------------------------------------
        final TextView[] editorErrorHolder = new TextView[1];
        FilterScopePicker scopePicker = new FilterScopePicker(
                activity, sheet, p, mediumTf, rtl, initialScopeMask, initialTargetChats,
                () -> MessageFilterSheetWidgets.hideKeyboard(activity, activeInputHolder[0]),
                () -> {
                    if (editorErrorHolder[0] != null) editorErrorHolder[0].setVisibility(View.GONE);
                });
        LinearLayout scopeCard = UiSheetComponents.createCard(activity, p);
        scopeCard.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 14));
        scopeCard.addView(scopePicker.root, UiSheetComponents.matchWrap());
        LinearLayout.LayoutParams scopeCardLp = UiSheetComponents.matchWrap();
        if (page.getChildCount() > 0) scopeCardLp.topMargin = UiSheetComponents.dp(activity, 10);
        page.addView(scopeCard, scopeCardLp);

        // ---------------------------------------------------------------------
        // Card 2: Keywords (Dual-Color Tag Editor + Message Suggestions or Presets)
        // ---------------------------------------------------------------------
        LinearLayout kwCard = UiSheetComponents.createCard(activity, p);
        kwCard.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 14));

        LinearLayout kwHeaderRow = new LinearLayout(activity);
        kwHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        kwHeaderRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        kwHeaderRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView kwTitle = MessageFilterSheetWidgets.makeFieldLabel(
                activity, p, mediumTf, rtl, Translator.get(Keys.FilterKeywordsTitle));
        TextView kwCountTv = new TextView(activity);
        kwCountTv.setTextColor(p.textMuted);
        kwCountTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        kwCountTv.setTypeface(mediumTf);
        LinearLayout.LayoutParams kwTitleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        kwTitleLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        kwHeaderRow.addView(kwTitle, kwTitleLp);
        kwHeaderRow.addView(kwCountTv, UiSheetComponents.wrapWrap());
        kwCard.addView(kwHeaderRow, UiSheetComponents.matchWrap());

        TextView editorErrorTv = new TextView(activity);
        editorErrorHolder[0] = editorErrorTv;
        editorErrorTv.setTextColor(errorColor);
        editorErrorTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        editorErrorTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        editorErrorTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        editorErrorTv.setVisibility(View.GONE);

        final List<String> suggestions = sourceSnapshot != null
                ? MessageFilterEngine.extractSuggestedTokens(sourceSnapshot)
                : Collections.emptyList();
        final List<TextView> suggestionChips = new ArrayList<>();
        final LinearLayout[] sugSectionHolder = new LinearLayout[1];
        final KeywordTagEditor[] tagEditorHolder = new KeywordTagEditor[1];

        Runnable syncKeywordCount = () -> {
            if (tagEditorHolder[0] == null) return;
            int blkCnt = tagEditorHolder[0].getBlockCountIncludingPending();
            int whtCnt = tagEditorHolder[0].getWhitelistCount();
            if (blkCnt > 0 || whtCnt > 0) {
                SpannableStringBuilder sb = new SpannableStringBuilder();
                if (blkCnt > 0) {
                    MessageFilterSheetWidgets.appendColoredSegment(sb, String.format(Locale.getDefault(),
                            Translator.get(Keys.FilterRuleBlockCount), blkCnt), errorColor, p.textMuted);
                }
                if (whtCnt > 0) {
                    MessageFilterSheetWidgets.appendColoredSegment(sb, String.format(Locale.getDefault(),
                            Translator.get(Keys.FilterRuleWhitelistCount), whtCnt), successColor, p.textMuted);
                }
                kwCountTv.setText(sb);
                kwCountTv.setVisibility(View.VISIBLE);
            } else {
                kwCountTv.setVisibility(View.GONE);
            }
            if (!suggestionChips.isEmpty()) {
                int visibleCount = 0;
                for (int i = 0; i < suggestionChips.size() && i < suggestions.size(); i++) {
                    String tok = suggestions.get(i);
                    boolean picked = tagEditorHolder[0].hasBlockToken(tok)
                            || tagEditorHolder[0].hasWhitelistToken(tok);
                    suggestionChips.get(i).setVisibility(picked ? View.GONE : View.VISIBLE);
                    if (!picked) visibleCount++;
                }
                if (sugSectionHolder[0] != null) {
                    sugSectionHolder[0].setVisibility(visibleCount > 0 ? View.VISIBLE : View.GONE);
                }
            }
            editorErrorTv.setVisibility(View.GONE);
        };

        KeywordTagEditor tagEditor = new KeywordTagEditor(
                activity, p, mediumTf, rtl, syncKeywordCount,
                () -> UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterHoldPlusHint)));
        tagEditorHolder[0] = tagEditor;
        activeInputHolder[0] = tagEditor.inputEt;
        if (!initialBlockPattern.isEmpty() || !initialWhitePattern.isEmpty()) {
            tagEditor.setPatterns(initialBlockPattern, initialWhitePattern);
        }

        kwCard.addView(tagEditor.root, UiSheetComponents.topMarginLp(activity, 8));
        kwCard.addView(editorErrorTv, UiSheetComponents.topMarginLp(activity, 6));

        // Quick Templates (normal add) OR Auto-Extracted Suggestions (message context)
        final EditText labelEt = MessageFilterSheetWidgets.buildInputField(
                activity, p, rtl, Translator.get(Keys.FilterLabelHint));
        if (!initialLabel.isEmpty()) {
            labelEt.setText(initialLabel);
        }

        boolean hasNonDefaultAdvanced = typeMask[0] != MessageFilterConfig.TYPE_MASK_ANY
                || caseSensitive[0]
                || !initialLabel.isEmpty();
        final boolean[] advExpanded = {hasNonDefaultAdvanced};

        final Runnable[] syncEditorUiHolder = new Runnable[1];
        if (sourceSnapshot != null && !suggestions.isEmpty()) {
            LinearLayout sugSection = new LinearLayout(activity);
            sugSection.setOrientation(LinearLayout.VERTICAL);
            sugSectionHolder[0] = sugSection;

            TextView sugTitle = MessageFilterSheetWidgets.makeFieldLabel(
                    activity, p, mediumTf, rtl, Translator.get(Keys.FilterQuickSuggestions));
            LinearLayout.LayoutParams stLp = UiSheetComponents.matchWrap();
            stLp.bottomMargin = UiSheetComponents.dp(activity, 6);
            sugSection.addView(sugTitle, stLp);

            WrapChipGroup sugGroup = new WrapChipGroup(activity, 6f, 6f, rtl);
            for (String tok : suggestions) {
                TextView chip = MessageFilterSheetWidgets.makeChip(activity, p, mediumTf, tok);
                chip.setMaxWidth(UiSheetComponents.dp(activity, 180));
                chip.setEllipsize(TextUtils.TruncateAt.END);
                MessageFilterSheetWidgets.styleChip(activity, p, chip, false);
                chip.setOnClickListener(v -> tagEditor.toggleBlockToken(tok));
                chip.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    tagEditor.toggleWhitelistToken(tok);
                    return true;
                });
                suggestionChips.add(chip);
                sugGroup.addView(chip);
            }
            sugSection.addView(sugGroup, UiSheetComponents.matchWrap());
            kwCard.addView(sugSection, UiSheetComponents.topMarginLp(activity, 10));
        } else if (sourceSnapshot == null && !isEditing) {
            TextView tplHdr = MessageFilterSheetWidgets.makeFieldLabel(
                    activity, p, mediumTf, rtl, Translator.get(Keys.FilterPresetsTitle));
            LinearLayout.LayoutParams thLp = UiSheetComponents.matchWrap();
            thLp.topMargin = UiSheetComponents.dp(activity, 12);
            thLp.bottomMargin = UiSheetComponents.dp(activity, 6);
            kwCard.addView(tplHdr, thLp);

            HorizontalScrollView tplScroll = new HorizontalScrollView(activity);
            tplScroll.setHorizontalScrollBarEnabled(false);
            tplScroll.setFillViewport(true);
            tplScroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout tplRow = new LinearLayout(activity);
            tplRow.setOrientation(LinearLayout.HORIZONTAL);
            tplRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            tplRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);

            List<PresetPack> packs = MessageFilterConfig.getBuiltinPresets();
            for (int i = 0; i < packs.size(); i++) {
                PresetPack pack = packs.get(i);
                TextView tChip = MessageFilterSheetWidgets.makeChip(
                        activity, p, mediumTf, MessageFilterSheetWidgets.templateDisplayLabel(pack));
                tChip.setOnClickListener(v -> {
                    if (pack.rules == null || pack.rules.isEmpty()) return;
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    FilterRule tpl = pack.rules.get(0);
                    caseSensitive[0] = tpl.caseSensitive;
                    typeMask[0] = tpl.getEffectiveTypeMask();
                    if (typeMask[0] != MessageFilterConfig.TYPE_MASK_ANY) {
                        advExpanded[0] = true;
                    }
                    tagEditor.setPatterns(tpl.getEffectiveBlockPattern(), tpl.getEffectiveWhitelistPattern());
                    labelEt.setText(MessageFilterSheetWidgets.templateDisplayLabel(pack));
                    if (syncEditorUiHolder[0] != null) syncEditorUiHolder[0].run();
                });
                tplRow.addView(tChip, i == 0 ? UiSheetComponents.wrapWrap() : MessageFilterSheetWidgets.startMarginLp(activity, 6));
            }
            tplScroll.addView(tplRow, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            kwCard.addView(tplScroll, UiSheetComponents.matchWrap());
        }

        LinearLayout.LayoutParams kwCardLp = UiSheetComponents.matchWrap();
        if (page.getChildCount() > 0) kwCardLp.topMargin = UiSheetComponents.dp(activity, 10);
        page.addView(kwCard, kwCardLp);

        // ---------------------------------------------------------------------
        // Card 3: Collapsible Advanced Options (Message Types, Case-sensitive, Optional Label)
        // ---------------------------------------------------------------------
        LinearLayout advCard = UiSheetComponents.createCard(activity, p);

        LinearLayout advHeader = new LinearLayout(activity);
        advHeader.setOrientation(LinearLayout.HORIZONTAL);
        advHeader.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        advHeader.setGravity(Gravity.CENTER_VERTICAL);
        advHeader.setMinimumHeight(UiSheetComponents.dp(activity, 48));
        advHeader.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10));
        advHeader.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView advTitleTv = new TextView(activity);
        advTitleTv.setText(Translator.get(Keys.FilterAdvancedTitle));
        advTitleTv.setTextColor(p.textPrimary);
        advTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        advTitleTv.setTypeface(mediumTf);
        advTitleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        advTitleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView advSummaryTv = new TextView(activity);
        advSummaryTv.setTextColor(p.textMuted);
        advSummaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        advSummaryTv.setSingleLine(true);
        advSummaryTv.setEllipsize(TextUtils.TruncateAt.END);
        advSummaryTv.setMaxWidth(UiSheetComponents.dp(activity, 145));

        ImageView advChevron = new ImageView(activity);
        advChevron.setImageDrawable(UiDesign.UiIcons.chevronDown(p.textSecondary));
        advChevron.setScaleType(ImageView.ScaleType.CENTER_INSIDE);

        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        atLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
        LinearLayout.LayoutParams asLp = UiSheetComponents.wrapWrap();
        asLp.setMarginEnd(UiSheetComponents.dp(activity, 6));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16));
        advHeader.addView(advTitleTv, atLp);
        advHeader.addView(advSummaryTv, asLp);
        advHeader.addView(advChevron, acLp);
        advCard.addView(advHeader, UiSheetComponents.matchWrap());

        LinearLayout advBody = new LinearLayout(activity);
        advBody.setOrientation(LinearLayout.VERTICAL);

        // 3a. Multi-select Message Types
        advBody.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout typeBox = new LinearLayout(activity);
        typeBox.setOrientation(LinearLayout.VERTICAL);
        typeBox.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12));

        LinearLayout typeHdrRow = new LinearLayout(activity);
        typeHdrRow.setOrientation(LinearLayout.HORIZONTAL);
        typeHdrRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        typeHdrRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView typeTitleTv = MessageFilterSheetWidgets.makeFieldLabel(
                activity, p, mediumTf, rtl, Translator.get(Keys.FilterTypeConditionTitle));

        float clearPillR = UiSheetComponents.dp(activity, 12);
        TextView typeStatusTv = new TextView(activity);
        typeStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        typeStatusTv.setTypeface(mediumTf);
        typeStatusTv.setGravity(Gravity.CENTER);
        typeStatusTv.setSingleLine(true);
        typeStatusTv.setEllipsize(TextUtils.TruncateAt.END);
        typeStatusTv.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        typeStatusTv.setPadding(
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 8));
        GradientDrawable statusBg = new GradientDrawable();
        statusBg.setColor(p.accentSoft);
        statusBg.setCornerRadius(clearPillR);
        typeStatusTv.setBackground(statusBg);
        typeStatusTv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, clearPillR));
        UiDesign.attachPressScale(typeStatusTv);
        typeStatusTv.setOnClickListener(v -> {
            if (typeMask[0] != MessageFilterConfig.TYPE_MASK_ANY) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                typeMask[0] = MessageFilterConfig.TYPE_MASK_ANY;
                if (syncEditorUiHolder[0] != null) syncEditorUiHolder[0].run();
            }
        });
        LinearLayout.LayoutParams ttLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ttLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        typeHdrRow.addView(typeTitleTv, ttLp);
        typeHdrRow.addView(typeStatusTv, UiSheetComponents.wrapWrap());
        typeBox.addView(typeHdrRow, UiSheetComponents.matchWrap());

        TextView typeDescTv = MessageFilterSheetWidgets.makeFieldHint(
                activity, p, rtl, Translator.get(Keys.FilterTypeConditionDesc));
        typeBox.addView(typeDescTv, UiSheetComponents.topMarginLp(activity, 2));

        final int[] typeBits = {
                MessageFilterConfig.TYPE_BIT_LINK,
                MessageFilterConfig.TYPE_BIT_BUTTON,
                MessageFilterConfig.TYPE_BIT_MEDIA,
                MessageFilterConfig.TYPE_BIT_FORWARDED,
                MessageFilterConfig.TYPE_BIT_STICKER,
                MessageFilterConfig.TYPE_BIT_BOT
        };
        final String[] typeLabels = {
                Translator.get(Keys.FilterTypeLink),
                Translator.get(Keys.FilterTypeButton),
                Translator.get(Keys.FilterTypeMedia),
                Translator.get(Keys.FilterTypeForwarded),
                Translator.get(Keys.FilterTypeSticker),
                Translator.get(Keys.FilterTypeBot)
        };
        WrapChipGroup typeGroup = new WrapChipGroup(activity, 6f, 6f, rtl);
        final TextView[] typeChips = new TextView[typeBits.length];
        for (int i = 0; i < typeBits.length; i++) {
            final int bit = typeBits[i];
            typeChips[i] = MessageFilterSheetWidgets.makeChip(activity, p, mediumTf, typeLabels[i]);
            typeChips[i].setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                typeMask[0] ^= bit;
                if (syncEditorUiHolder[0] != null) syncEditorUiHolder[0].run();
            });
            typeGroup.addView(typeChips[i]);
        }
        typeBox.addView(typeGroup, UiSheetComponents.topMarginLp(activity, 8));
        advBody.addView(typeBox, UiSheetComponents.matchWrap());

        // 3b. Case-sensitive toggle row (unified 48x28dp switch + CLOCK_TICK haptic via UiSheetComponents)
        UiDesign.PillSwitchView caseSw = UiSheetComponents.addToggleRow(
                activity, p, null, rtl, advBody,
                Translator.get(Keys.FilterCaseSensitiveTitle), null,
                () -> caseSensitive[0],
                v -> caseSensitive[0] = v,
                () -> {
                    if (syncEditorUiHolder[0] != null) syncEditorUiHolder[0].run();
                },
                true);

        // 3c. Optional label input
        advBody.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout lblBox = new LinearLayout(activity);
        lblBox.setOrientation(LinearLayout.VERTICAL);
        lblBox.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12));
        lblBox.addView(MessageFilterSheetWidgets.wrapInputWithClear(activity, p, rtl, labelEt), UiSheetComponents.matchWrap());
        advBody.addView(lblBox, UiSheetComponents.matchWrap());

        advCard.addView(advBody, UiSheetComponents.matchWrap());
        advHeader.setOnClickListener(v -> {
            advExpanded[0] = !advExpanded[0];
            if (syncEditorUiHolder[0] != null) syncEditorUiHolder[0].run();
        });

        page.addView(advCard, UiSheetComponents.topMarginLp(activity, 10));

        // ---------------------------------------------------------------------
        // Primary Save Button (+ Confirmed Delete button when editing)
        // ---------------------------------------------------------------------
        TextView saveBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.FilterSaveRule), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setTextColor(p.tokens.onAccentText);
        saveBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
        saveBtn.setOnClickListener(v -> {
            if (!scopePicker.hasAnyTarget()) {
                editorErrorTv.setText(Translator.get(Keys.FilterScopeEmpty));
                editorErrorTv.setVisibility(View.VISIBLE);
                return;
            }
            String blockPattern = tagEditor.getBlockPatternIncludingPending();
            String whitePattern = tagEditor.getWhitelistPattern();
            String rawLbl = labelEt.getText() != null ? labelEt.getText().toString().trim() : "";
            if (blockPattern.isEmpty() && whitePattern.isEmpty() && typeMask[0] == MessageFilterConfig.TYPE_MASK_ANY) {
                editorErrorTv.setText(Translator.get(Keys.FilterEmptyPattern));
                editorErrorTv.setVisibility(View.VISIBLE);
                return;
            }
            FilterRule rule = isEditing ? existingRule.copy() : new FilterRule(blockPattern);
            rule.pattern = blockPattern;
            rule.whitelistPattern = whitePattern;
            rule.label = rawLbl.isEmpty() ? null : rawLbl;
            rule.caseSensitive = caseSensitive[0];
            rule.typeMask = typeMask[0] & MessageFilterConfig.TYPE_MASK_ALL_KNOWN;
            rule.enabled = true;
            scopePicker.applyToRule(rule);
            if (!MessageFilterConfig.isEnabled()) {
                MessageFilterConfig.setEnabled(true);
                MessageFilterHooks.init();
            }
            boolean saved = MessageFilterConfig.addOrUpdateRule(rule);
            if (!saved) {
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterRuleDuplicate));
                return;
            }
            saveBtn.setEnabled(false);
            MessageFilterSheetWidgets.hideKeyboard(activity, tagEditor.inputEt);
            if (onChanged != null) onChanged.run();
            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                    Translator.get(Keys.FilterRuleSaved));
            if (onAfterSave != null) onAfterSave.run();
        });
        page.addView(saveBtn, UiSheetComponents.topMarginLp(activity, 14));

        if (isEditing) {
            TextView delRuleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.FilterDeleteRule), UiSheetComponents.BUTTON_DANGER);
            delRuleBtn.setTextColor(p.tokens.dangerRed);
            delRuleBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            delRuleBtn.setOnClickListener(v -> {
                MessageFilterSheetWidgets.hideKeyboard(activity, tagEditor.inputEt);
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.FilterDeleteRule))
                        .setMessage(existingRule.getDisplayLabel())
                        .setPositiveButton(Translator.get(Keys.FilterDeleteRule), () -> {
                            MessageFilterConfig.removeRule(existingRule.id);
                            if (onChanged != null) onChanged.run();
                            if (onAfterSave != null) onAfterSave.run();
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            });
            page.addView(delRuleBtn, UiSheetComponents.topMarginLp(activity, 8));
        }

        // Sync editor UI state
        syncEditorUiHolder[0] = () -> {
            int selectedTypeCount = 0;
            for (int i = 0; i < typeBits.length; i++) {
                boolean on = (typeMask[0] & typeBits[i]) != 0;
                if (on) selectedTypeCount++;
                MessageFilterSheetWidgets.styleChip(activity, p, typeChips[i], on);
            }
            if (selectedTypeCount == 0) {
                typeStatusTv.setVisibility(View.GONE);
            } else {
                String selText = String.format(Locale.getDefault(),
                        Translator.get(Keys.FilterTypesSelected), selectedTypeCount);
                typeStatusTv.setText(selText + "  \u00D7");
                int statusFg = ContrastGuard.ensureContrast(
                        p.tokens.accentText,
                        ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                        ContrastGuard.MIN_TEXT_CONTRAST);
                typeStatusTv.setTextColor(statusFg);
                typeStatusTv.setVisibility(View.VISIBLE);
            }
            caseSw.setChecked(caseSensitive[0], false);

            advBody.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);
            advChevron.setRotation(advExpanded[0] ? 180f : 0f);

            StringBuilder sum = new StringBuilder();
            if (typeMask[0] != MessageFilterConfig.TYPE_MASK_ANY) {
                MessageFilterSheetWidgets.appendMeta(sum, MessageFilterSheetWidgets.formatTypeMaskShort(typeMask[0]));
            }
            if (caseSensitive[0]) {
                MessageFilterSheetWidgets.appendMeta(sum, Translator.get(Keys.FilterModeCase));
            }
            advSummaryTv.setText(sum.length() > 0 ? sum.toString() : Translator.get(Keys.FilterAdvancedDefault));
            syncKeywordCount.run();
        };

        syncEditorUiHolder[0].run();
    }
}
