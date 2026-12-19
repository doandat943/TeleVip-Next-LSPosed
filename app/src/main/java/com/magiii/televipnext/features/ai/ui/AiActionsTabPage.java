package com.magiii.televipnext.features.ai.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Quick Actions tab and custom/built-in action detail, editor, and AI meta-generator sub-pages
 * built directly on {@link AiSettingsSheet.SettingsHost} and shared UIKit components.
 */
final class AiActionsTabPage {

    private static final AiTaskSlot[] ACTION_SLOTS = {
            AiTaskSlot.DEFAULT_CHAT,
            AiTaskSlot.DEEP_SUMMARY,
            AiTaskSlot.VISION_OCR,
            AiTaskSlot.DEEP_TRANSLATE
    };

    private AiActionsTabPage() {}

    static int resolveActionAccentColor(String actionId, int fallbackAccent) {
        if ("builtin_explain".equals(actionId)) return Color.rgb(59, 130, 246);
        if ("builtin_summarize_msg".equals(actionId)) return Color.rgb(16, 185, 129);
        if ("builtin_draft_reply".equals(actionId)) return Color.rgb(139, 92, 246);
        if ("builtin_fact_check".equals(actionId)) return Color.rgb(245, 158, 11);
        if ("builtin_ocr".equals(actionId) || "builtin_explain_image".equals(actionId)) {
            return Color.rgb(14, 165, 233);
        }
        return fallbackAccent;
    }

    static int resolveActionIconType(String actionId) {
        if ("builtin_explain".equals(actionId)) return UiVectorIcons.ICON_SPARKLES;
        if ("builtin_summarize_msg".equals(actionId)) return UiVectorIcons.ICON_MESSAGES;
        if ("builtin_draft_reply".equals(actionId)) return UiVectorIcons.ICON_TELEGRAM;
        if ("builtin_fact_check".equals(actionId)) return UiVectorIcons.ICON_EXPERIMENTAL;
        if ("builtin_ocr".equals(actionId) || "builtin_explain_image".equals(actionId)) {
            return UiVectorIcons.ICON_MEDIA;
        }
        return UiVectorIcons.ICON_SPARKLES;
    }

    static View createActionLeadingIcon(Context ctx, UiDesign.Palette p, String actionId) {
        int accent = resolveActionAccentColor(actionId, p.accentBlue);
        int iconType = resolveActionIconType(actionId);
        int boxPx = AndroidHelpers.dp(ctx, 34);
        FrameLayout box = new FrameLayout(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
        bg.setColor(ContrastGuard.withAlpha(accent, p.light ? 26 : 46));
        box.setBackground(bg);

        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(UiVectorIcons.iconDrawable(iconType, accent));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconPx = AndroidHelpers.dp(ctx, 18);
        box.addView(iv, new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        box.setLayoutParams(new LinearLayout.LayoutParams(boxPx, boxPx));
        return box;
    }

    static void rebuild(AiSettingsSheet.SettingsHost host, LinearLayout page) {
        page.removeAllViews();
        int padH = host.dp(16);

        List<AiAction> customList = new ArrayList<>();
        List<AiAction> messageBuiltins = new ArrayList<>();
        List<AiAction> mediaBuiltins = new ArrayList<>();
        for (AiAction a : AiActionRegistry.getAllActions()) {
            if (!a.builtin) {
                customList.add(a);
            } else if (AiAction.SCOPE_MEDIA.equals(a.scope)) {
                mediaBuiltins.add(a);
            } else {
                messageBuiltins.add(a);
            }
        }

        // Card 1: User Custom Actions + Create / AI Generate + compact Import/Export bar
        LinearLayout customCard = UiSheetComponents.createCard(host.activity, host.p);
        String customHeader = customList.isEmpty()
                ? Translator.get(Keys.AiActionsCustomSection)
                : Translator.get(Keys.CommonCountBadge, Translator.get(Keys.AiActionsCustomSection), customList.size());
        customCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, customHeader,
                Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES));

        LinearLayout primaryRow = new LinearLayout(host.activity);
        primaryRow.setOrientation(LinearLayout.HORIZONTAL);
        primaryRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView newBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, "+ " + Translator.get(Keys.AiAddAction), UiSheetComponents.BUTTON_PRIMARY);
        newBtn.setOnClickListener(v -> openActionEditor(
                host,
                new AiAction(AiActionRegistry.generateCustomId(), "", "",
                        "", "{{text}}", AiAction.SCOPE_MESSAGE, AiTaskSlot.DEFAULT_CHAT, false, true, false),
                true));
        host.ui.bind(newBtn, AiSettingsSheet.OPT_ADD_ACTION);

        TextView genBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiGenerateAction), UiSheetComponents.BUTTON_ACCENT_SOFT);
        genBtn.setOnClickListener(v -> openMetaGeneratorPage(host));
        host.ui.bind(genBtn, AiSettingsSheet.OPT_GENERATE_ACTION);

        addPairedRow(host, primaryRow, newBtn, genBtn);
        LinearLayout.LayoutParams prLp = UiSheetComponents.matchWrap();
        prLp.setMargins(padH, host.dp(2), padH, host.dp(10));
        customCard.addView(primaryRow, prLp);

        if (customList.isEmpty()) {
            TextView emptyTv = new TextView(host.activity);
            emptyTv.setText(Translator.get(Keys.AiActionsCustomEmpty));
            emptyTv.setTextColor(host.p.textMuted);
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            emptyTv.setLineSpacing(host.dp(2f), 1f);
            AiSettingsSheet.applyRtlGravity(emptyTv, host.rtl);
            LinearLayout.LayoutParams elp = UiSheetComponents.matchWrap();
            elp.setMargins(padH, 0, padH, host.dp(10));
            customCard.addView(emptyTv, elp);
        } else {
            for (AiAction action : customList) {
                customCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
                customCard.addView(buildActionItemRow(host, action, true,
                        () -> openActionEditor(host, action.copy(), false)));
            }
        }

        // Compact secondary utility strip for JSON backup/restore
        customCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
        LinearLayout utilRow = new LinearLayout(host.activity);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        utilRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        utilRow.setGravity(Gravity.CENTER_VERTICAL | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));

        boolean canExport = !customList.isEmpty();
        TextView expBtn = UiSheetComponents.createCompactChip(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiExportActions), false);
        expBtn.setAlpha(canExport ? 1f : 0.45f);
        expBtn.setEnabled(canExport);
        expBtn.setOnClickListener(v -> {
            try {
                String json = AiActionRegistry.exportCustomActionsJson();
                if (AndroidHelpers.copyToClipboard(host.activity, "TeleVip Next AI Actions", json)) {
                    host.showToast(Translator.get(Keys.AiActionsExported), false);
                }
            } catch (Throwable t) {
                host.showToast(String.valueOf(t.getMessage()), true);
            }
        });
        host.ui.bind(expBtn, AiSettingsSheet.OPT_EXPORT_ACTIONS);

        TextView impBtn = UiSheetComponents.createCompactChip(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiImportActions), false);
        impBtn.setOnClickListener(v -> {
            try {
                String clip = AndroidHelpers.readClipboardText(host.activity);
                int count = AiActionRegistry.importCustomActionsJson(clip != null ? clip : "");
                if (count > 0) {
                    host.showToast(Translator.get(Keys.AiActionsImported, count), false);
                    host.callbacks.onDataMutated();
                } else {
                    host.showToast(Translator.get(Keys.AiActionsImportInvalid), true);
                }
            } catch (Throwable t) {
                host.showToast(Translator.get(Keys.AiActionsImportInvalid), true);
            }
        });
        host.ui.bind(impBtn, AiSettingsSheet.OPT_IMPORT_ACTIONS);

        LinearLayout.LayoutParams uLp1 = UiSheetComponents.wrapWrap();
        uLp1.rightMargin = host.dp(8);
        LinearLayout.LayoutParams uLp2 = UiSheetComponents.wrapWrap();
        if (host.rtl) {
            utilRow.addView(impBtn, uLp1);
            utilRow.addView(expBtn, uLp2);
        } else {
            utilRow.addView(expBtn, uLp1);
            utilRow.addView(impBtn, uLp2);
        }
        LinearLayout.LayoutParams urLp = UiSheetComponents.matchWrap();
        urLp.setMargins(padH, host.dp(8), padH, host.dp(10));
        customCard.addView(utilRow, urLp);

        LinearLayout.LayoutParams c1Lp = UiSheetComponents.matchWrap();
        c1Lp.bottomMargin = host.dp(10);
        page.addView(customCard, c1Lp);

        // Card 2: Built-in Message Actions
        LinearLayout msgCard = buildBuiltinActionGroupCard(
                host,
                Translator.get(Keys.AiActionsMessageSection),
                Translator.get(Keys.AiActionsMessageSectionHint),
                Color.rgb(59, 130, 246), UiVectorIcons.ICON_MESSAGES,
                messageBuiltins);
        LinearLayout.LayoutParams c2Lp = UiSheetComponents.matchWrap();
        c2Lp.bottomMargin = host.dp(10);
        page.addView(msgCard, c2Lp);

        // Card 3: Built-in Photo & Vision Actions
        LinearLayout mediaCard = buildBuiltinActionGroupCard(
                host,
                Translator.get(Keys.AiActionsMediaSection),
                Translator.get(Keys.AiActionsMediaSectionHint),
                Color.rgb(16, 185, 129), UiVectorIcons.ICON_MEDIA,
                mediaBuiltins);
        page.addView(mediaCard, UiSheetComponents.matchWrap());
    }

    private static void addPairedRow(
            AiSettingsSheet.SettingsHost host, LinearLayout row, View first, View second) {
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = host.dp(8);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (host.rtl) {
            row.addView(second, lp1);
            row.addView(first, lp2);
        } else {
            row.addView(first, lp1);
            row.addView(second, lp2);
        }
    }

    private static LinearLayout buildBuiltinActionGroupCard(
            AiSettingsSheet.SettingsHost host,
            String sectionTitle,
            String sectionHint,
            int iconBgColor,
            int iconType,
            List<AiAction> actions) {
        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, sectionTitle, iconBgColor, iconType));

        if (!TextUtils.isEmpty(sectionHint)) {
            TextView hintTv = new TextView(host.activity);
            hintTv.setText(sectionHint);
            hintTv.setTextColor(host.p.textMuted);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            AiSettingsSheet.applyRtlGravity(hintTv, host.rtl);
            LinearLayout.LayoutParams hlp = UiSheetComponents.matchWrap();
            hlp.setMargins(host.dp(16), 0, host.dp(16), host.dp(8));
            card.addView(hintTv, hlp);
        }

        for (AiAction action : actions) {
            card.addView(UiSheetComponents.createDivider(host.activity, host.p));
            card.addView(buildActionItemRow(host, action, false,
                    () -> openBuiltinActionDetail(host, action)));
        }
        return card;
    }

    private static View buildActionItemRow(
            AiSettingsSheet.SettingsHost host,
            AiAction action,
            boolean showScopeBadge,
            Runnable onTapRow) {
        View extraBelow = null;
        if (showScopeBadge) {
            UiWrapFlowLayout badges = new UiWrapFlowLayout(host.activity, 5f, 4f, host.rtl);
            badges.addView(createMetaBadge(host.activity, host.p, host.rtl, localizeActionScope(action.scope), true));
            if (action.supportsWebSearch) {
                badges.addView(createMetaBadge(host.activity, host.p, host.rtl, Translator.get(Keys.AiCapTools), false));
            }
            LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
            blp.topMargin = host.dp(5);
            badges.setLayoutParams(blp);
            extraBelow = badges;
        }

        View leadingIcon = createActionLeadingIcon(host.activity, host.p, action.id);
        return AiSettingsSheet.buildSwitchItemRow(
                host.activity, host.p, host.mediumTf, host.rtl,
                leadingIcon,
                AiActionRegistry.getDisplayTitle(action),
                AiActionRegistry.getDisplayDescription(action),
                0, 2, extraBelow, action.enabled, onTapRow,
                next -> {
                    AiActionRegistry.setActionEnabled(action.id, next);
                    host.callbacks.onExternalChanged();
                });
    }

    private static void openBuiltinActionDetail(AiSettingsSheet.SettingsHost host, AiAction action) {
        String displayTitle = AiActionRegistry.getDisplayTitle(action);
        String displayDesc = AiActionRegistry.getDisplayDescription(action);
        LinearLayout sub = host.sheet.pushPage(displayTitle, null);
        if (sub == null) return;

        int padH = host.dp(16);
        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(padH, host.dp(14), padH, host.dp(16));

        LinearLayout headerRow = new LinearLayout(host.activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        View iconBadge = createActionLeadingIcon(host.activity, host.p, action.id);
        UiWrapFlowLayout metaChips = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        metaChips.addView(createMetaBadge(host.activity, host.p, host.rtl, Translator.get(Keys.AiBuiltinActionBadge), false));
        metaChips.addView(createMetaBadge(host.activity, host.p, host.rtl, localizeActionScope(action.scope), true));
        metaChips.addView(createMetaBadge(host.activity, host.p, host.rtl,
                AiSettingsSheet.localizeTaskSlot(action.resolveTaskSlot()), false));
        if (action.supportsWebSearch) {
            metaChips.addView(createMetaBadge(host.activity, host.p, host.rtl, Translator.get(Keys.AiCapTools), true));
        }
        LinearLayout.LayoutParams iLp = (LinearLayout.LayoutParams) iconBadge.getLayoutParams();
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (host.rtl) {
            iLp.leftMargin = host.dp(10);
            headerRow.addView(metaChips, mLp);
            headerRow.addView(iconBadge, iLp);
        } else {
            iLp.rightMargin = host.dp(10);
            headerRow.addView(iconBadge, iLp);
            headerRow.addView(metaChips, mLp);
        }
        card.addView(headerRow, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(displayDesc)) {
            TextView descTv = new TextView(host.activity);
            descTv.setText(displayDesc);
            descTv.setTextColor(host.p.textPrimary);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            descTv.setLineSpacing(host.dp(2f), 1f);
            AiSettingsSheet.applyRtlGravity(descTv, host.rtl);
            card.addView(descTv, UiSheetComponents.topMarginLp(host.activity, 10));
        }

        addReadOnlyPromptBlock(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel), action.systemPrompt);
        addReadOnlyPromptBlock(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionTemplateLabel), action.userPromptTemplate);

        TextView dupBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiDuplicateAction), UiSheetComponents.BUTTON_PRIMARY);
        dupBtn.setOnClickListener(v -> {
            AiAction copy = action.copy();
            copy.id = AiActionRegistry.generateCustomId();
            copy.builtin = false;
            copy.title = displayTitle;
            copy.description = displayDesc;
            host.sheet.popPageThen(() -> openActionEditor(host, copy, true));
        });
        card.addView(dupBtn, UiSheetComponents.topMarginLp(host.activity, 14));

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    private static View createMetaBadge(
            Context ctx, UiDesign.Palette p, boolean rtl, String label, boolean accent) {
        UiDesign.InlineBadge badge = UiDesign.createInlineBadge(ctx, null, label, rtl);
        if (accent) {
            badge.applyColors(
                    p.accentSoft,
                    ContrastGuard.withAlpha(p.accentBlue, p.light ? 56 : 74),
                    p.tokens.accentText);
        } else {
            badge.applyColors(p.nativeChipBg, p.nativeChipBorder, p.textSecondary);
        }
        return badge.root;
    }

    private static void addReadOnlyPromptBlock(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, String body) {
        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        lbl.setTypeface(mediumTf);
        AiSettingsSheet.applyRtlGravity(lbl, rtl);
        parent.addView(lbl, UiSheetComponents.topMarginLp(ctx, 12));

        TextView box = new TextView(ctx);
        box.setText(body != null ? body : "");
        box.setTextColor(p.textPrimary);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        box.setTypeface(Typeface.MONOSPACE);
        box.setLineSpacing(AndroidHelpers.dp(ctx, 2f), 1f);
        box.setTextIsSelectable(true);
        AiSettingsSheet.applyRtlGravity(box, rtl);
        box.setPadding(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 10),
                AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 10));
        box.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(ctx, 10)));
        parent.addView(box, UiSheetComponents.topMarginLp(ctx, 4));
    }

    private static String localizeActionScope(String scope) {
        if (AiAction.SCOPE_MEDIA.equals(scope)) return Translator.get(Keys.AiScopeMedia);
        if (AiAction.SCOPE_ALL.equals(scope)) return Translator.get(Keys.AiScopeAll);
        return Translator.get(Keys.AiScopeMessage);
    }

    private static AiTaskSlot normalizeEditorSlot(AiTaskSlot slot) {
        if (slot == AiTaskSlot.FAST_TRANSLATE) {
            return AiTaskSlot.DEEP_TRANSLATE;
        }
        for (AiTaskSlot allowed : ACTION_SLOTS) {
            if (allowed == slot) {
                return slot;
            }
        }
        return AiTaskSlot.DEFAULT_CHAT;
    }

    private static void openActionEditor(AiSettingsSheet.SettingsHost host, AiAction draft, boolean isNew) {
        LinearLayout sub = host.sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddAction : Keys.AiEditAction), null);
        if (sub == null) return;

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        int padH = host.dp(16);

        EditText titleEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionTitleLabel), draft.title, Translator.get(Keys.AiActionTitleHint),
                InputType.TYPE_CLASS_TEXT, padH, host.dp(14));

        EditText descEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionDescLabel), draft.description, Translator.get(Keys.AiActionDescHint),
                InputType.TYPE_CLASS_TEXT, padH, host.dp(10));

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionScopeLabel), padH, host.dp(12));
        final String[] selectedScope = {
                (AiAction.SCOPE_MEDIA.equals(draft.scope) || AiAction.SCOPE_ALL.equals(draft.scope))
                        ? draft.scope : AiAction.SCOPE_MESSAGE
        };
        final AiTaskSlot[] selectedSlot = {normalizeEditorSlot(draft.resolveTaskSlot())};
        final boolean[] slotTouchedByUser = {!isNew};
        final Runnable[] syncSlotUiRef = new Runnable[1];

        UiWrapFlowLayout scopeGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        String[] scopes = {AiAction.SCOPE_MESSAGE, AiAction.SCOPE_MEDIA, AiAction.SCOPE_ALL};
        List<TextView> scopeChips = new ArrayList<>(scopes.length);
        for (String sc : scopes) {
            TextView ch = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf, localizeActionScope(sc), sc.equals(selectedScope[0]));
            scopeChips.add(ch);
            ch.setOnClickListener(v -> {
                if (!sc.equals(selectedScope[0])) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                selectedScope[0] = sc;
                for (int k = 0; k < scopes.length; k++) {
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, scopeChips.get(k), scopes[k].equals(sc));
                }
                if (!slotTouchedByUser[0]) {
                    selectedSlot[0] = AiAction.SCOPE_MEDIA.equals(sc)
                            ? AiTaskSlot.VISION_OCR : AiTaskSlot.DEFAULT_CHAT;
                    if (syncSlotUiRef[0] != null) syncSlotUiRef[0].run();
                }
            });
            scopeGroup.addView(ch);
        }
        LinearLayout.LayoutParams sgLp = UiSheetComponents.matchWrap();
        sgLp.setMargins(padH, 0, padH, 0);
        card.addView(scopeGroup, sgLp);

        EditText sysEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel), draft.systemPrompt,
                Translator.get(Keys.AiActionSystemPromptHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(12));
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        EditText tplEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionTemplateLabel), draft.userPromptTemplate,
                "{{text}}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(12));
        tplEt.setMinLines(2);
        tplEt.setMaxLines(5);
        tplEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        tplEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        UiWrapFlowLayout tagGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        for (String tag : AiActionRegistry.SUPPORTED_TAGS) {
            TextView ch = UiSheetComponents.createSelectChip(host.activity, host.p, host.mediumTf, tag, false);
            ch.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                Editable editable = tplEt.getText();
                if (editable != null) {
                    int sel = tplEt.isFocused() ? tplEt.getSelectionStart() : -1;
                    int pos = sel >= 0 ? Math.min(sel, editable.length()) : editable.length();
                    editable.insert(pos, tag);
                    tplEt.requestFocus();
                    tplEt.setSelection(Math.min(pos + tag.length(), editable.length()));
                }
            });
            tagGroup.addView(ch);
        }
        LinearLayout.LayoutParams tgLp = UiSheetComponents.matchWrap();
        tgLp.setMargins(padH, host.dp(8), padH, host.dp(10));
        card.addView(tagGroup, tgLp);

        // Allow Web Search & Tools toggle (supportsWebSearch)
        final boolean[] webSearchEnabled = {draft.supportsWebSearch};
        UiSheetComponents.addToggleRow(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionWebSearchLabel),
                Translator.get(Keys.AiActionWebSearchDesc),
                () -> webSearchEnabled[0],
                val -> webSearchEnabled[0] = val,
                null, true);

        // Collapsible Routing slot selector (only relevant action slots; defaults cleanly to Default AI / Vision)
        final boolean[] routingExpanded = {selectedSlot[0] != AiTaskSlot.DEFAULT_CHAT};
        LinearLayout routingToggleRow = new LinearLayout(host.activity);
        routingToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        routingToggleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        routingToggleRow.setGravity(Gravity.CENTER_VERTICAL);
        routingToggleRow.setMinimumHeight(host.dp(44));
        routingToggleRow.setPadding(padH, host.dp(8), padH, host.dp(8));
        routingToggleRow.setBackground(UiDesign.createRowRipple(host.p.ripple));

        TextView routingToggleTv = new TextView(host.activity);
        routingToggleTv.setTextColor(host.p.tokens.accentText);
        routingToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        routingToggleTv.setTypeface(host.mediumTf);
        AiSettingsSheet.applyRtlGravity(routingToggleTv, host.rtl);
        routingToggleRow.addView(routingToggleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(UiSheetComponents.createDivider(host.activity, host.p));
        card.addView(routingToggleRow, UiSheetComponents.matchWrap());

        LinearLayout slotSection = new LinearLayout(host.activity);
        slotSection.setOrientation(LinearLayout.VERTICAL);
        slotSection.setVisibility(routingExpanded[0] ? View.VISIBLE : View.GONE);

        UiWrapFlowLayout slotGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        List<TextView> slotChips = new ArrayList<>(ACTION_SLOTS.length);
        Runnable syncSlotUi = () -> {
            for (int k = 0; k < ACTION_SLOTS.length; k++) {
                UiSheetComponents.styleSelectChip(
                        host.activity, host.p, host.mediumTf, slotChips.get(k), ACTION_SLOTS[k] == selectedSlot[0]);
            }
            String arrow = routingExpanded[0] ? "\u25B4" : "\u25BE";
            routingToggleTv.setText(Translator.get(Keys.AiTabRouting) + ": "
                    + AiSettingsSheet.localizeTaskSlot(selectedSlot[0]) + "  " + arrow);
        };
        syncSlotUiRef[0] = syncSlotUi;
        for (AiTaskSlot sl : ACTION_SLOTS) {
            TextView ch = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf,
                    AiSettingsSheet.localizeTaskSlot(sl), sl == selectedSlot[0]);
            slotChips.add(ch);
            ch.setOnClickListener(v -> {
                if (sl != selectedSlot[0]) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                selectedSlot[0] = sl;
                slotTouchedByUser[0] = true;
                syncSlotUi.run();
            });
            slotGroup.addView(ch);
        }
        LinearLayout.LayoutParams slLp = UiSheetComponents.matchWrap();
        slLp.setMargins(padH, host.dp(2), padH, host.dp(10));
        slotSection.addView(slotGroup, slLp);
        syncSlotUi.run();

        routingToggleRow.setOnClickListener(v -> {
            routingExpanded[0] = !routingExpanded[0];
            slotSection.setVisibility(routingExpanded[0] ? View.VISIBLE : View.GONE);
            syncSlotUi.run();
        });
        card.addView(slotSection, UiSheetComponents.matchWrap());

        LinearLayout btnBar = new LinearLayout(host.activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);

        if (!isNew && !draft.builtin) {
            TextView delBtn = UiSheetComponents.createActionButton(
                    host.activity, host.p, host.mediumTf, Translator.get(Keys.AiDeleteAction), UiSheetComponents.BUTTON_DANGER);
            delBtn.setOnClickListener(v -> AiSettingsSheet.confirmDelete(
                    host.activity,
                    Translator.get(Keys.AiDeleteAction),
                    AiActionRegistry.getDisplayTitle(draft),
                    Translator.get(Keys.AiDeleteAction),
                    () -> {
                        AiActionRegistry.deleteCustomAction(draft.id);
                        host.sheet.popPage();
                        host.callbacks.onDataMutated();
                    }));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.setMarginEnd(host.dp(8));
            btnBar.addView(delBtn, dlp);
        }

        TextView saveBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiSaveAction), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setOnClickListener(v -> {
            String t = AiSettingsSheet.trimmedText(titleEt);
            if (t.isEmpty()) {
                titleEt.requestFocus();
                host.showToast(Translator.get(Keys.AiActionTitleLabel), true);
                return;
            }
            draft.title = t;
            draft.description = AiSettingsSheet.trimmedText(descEt);
            draft.scope = selectedScope[0];
            draft.taskSlotId = selectedSlot[0].id;
            draft.supportsWebSearch = webSearchEnabled[0];
            draft.systemPrompt = AiSettingsSheet.trimmedText(sysEt);
            String tpl = AiSettingsSheet.trimmedText(tplEt);
            draft.userPromptTemplate = tpl.isEmpty() ? "{{text}}" : tpl;
            AiActionRegistry.upsertCustomAction(draft);
            host.sheet.popPage();
            host.callbacks.onDataMutated();
        });
        btnBar.addView(saveBtn);

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, host.dp(8), padH, host.dp(16));
        card.addView(btnBar, bLp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    private static void openMetaGeneratorPage(AiSettingsSheet.SettingsHost host) {
        LinearLayout sub = host.sheet.pushPage(Translator.get(Keys.AiGenerateAction), null);
        if (sub == null) return;

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        int padH = host.dp(16);
        boolean aiReady = AiConfig.isConfigured();

        if (!aiReady) {
            TextView warnTv = new TextView(host.activity);
            warnTv.setText(Translator.get(Keys.AiNotConfiguredDesc));
            warnTv.setTextColor(host.p.tokens.warningOrange);
            warnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            warnTv.setLineSpacing(host.dp(2f), 1f);
            AiSettingsSheet.applyRtlGravity(warnTv, host.rtl);
            LinearLayout.LayoutParams wlp = UiSheetComponents.matchWrap();
            wlp.setMargins(padH, host.dp(14), padH, 0);
            card.addView(warnTv, wlp);
        }

        EditText ideaEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiGenerateActionPrompt), "",
                Translator.get(Keys.AiGenerateActionHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(aiReady ? 14 : 10));
        ideaEt.setMinLines(3);
        ideaEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        ideaEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiGeneratorExamplesLabel), padH, host.dp(12));
        String[] sampleIdeas = {
                Translator.get(Keys.AiGeneratorExample1),
                Translator.get(Keys.AiGeneratorExample2),
                Translator.get(Keys.AiGeneratorExample3)
        };
        UiWrapFlowLayout examplesGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        for (String sample : sampleIdeas) {
            TextView exChip = UiSheetComponents.createCompactChip(
                    host.activity, host.p, host.mediumTf, sample, false);
            exChip.setSingleLine(false);
            exChip.setMaxLines(2);
            exChip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                ideaEt.setText(sample);
                ideaEt.setSelection(sample.length());
            });
            examplesGroup.addView(exChip);
        }
        LinearLayout.LayoutParams exLp = UiSheetComponents.matchWrap();
        exLp.setMargins(padH, host.dp(2), padH, 0);
        card.addView(examplesGroup, exLp);

        TextView runBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiGenerateAction), UiSheetComponents.BUTTON_PRIMARY);
        runBtn.setEnabled(aiReady);
        runBtn.setAlpha(aiReady ? 1f : 0.45f);
        LinearLayout.LayoutParams rlp = UiSheetComponents.matchWrap();
        rlp.setMargins(padH, host.dp(14), padH, host.dp(16));
        runBtn.setOnClickListener(v -> {
            String idea = AiSettingsSheet.trimmedText(ideaEt);
            if (idea.isEmpty()) return;
            runBtn.setEnabled(false);
            runBtn.setText(Translator.get(Keys.AiThinking));
            AiExecutors.io().execute(() -> {
                try {
                    AiResponse resp = AiHttpClient.execute(AiActionRegistry.buildMetaGeneratorRequest(idea));
                    AiAction generated = AiActionRegistry.parseGeneratedActionJson(resp != null ? resp.text : "");
                    host.main.post(() -> {
                        if (!host.isAlive()) return;
                        runBtn.setEnabled(true);
                        runBtn.setText(Translator.get(Keys.AiGenerateAction));
                        if (generated != null) {
                            host.sheet.popPageThen(() -> {
                                if (host.isAlive()) {
                                    openActionEditor(host, generated, true);
                                }
                            });
                        } else {
                            host.showToast(Translator.get(Keys.AiGenericError), true);
                        }
                    });
                } catch (Throwable t) {
                    host.main.post(() -> {
                        if (!host.isAlive()) return;
                        runBtn.setEnabled(true);
                        runBtn.setText(Translator.get(Keys.AiGenerateAction));
                        host.showToast(t.getMessage() != null ? t.getMessage() : Translator.get(Keys.AiGenericError), true);
                    });
                }
            });
        });
        card.addView(runBtn, rlp);
        sub.addView(card, UiSheetComponents.matchWrap());
    }
}
