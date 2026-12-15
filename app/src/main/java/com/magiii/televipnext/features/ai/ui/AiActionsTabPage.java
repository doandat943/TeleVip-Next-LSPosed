package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Quick Actions tab and custom/built-in action detail/editor/generator sub-pages
 * extracted from {@link AiPlatformSheet}.
 */
final class AiActionsTabPage {

    private AiActionsTabPage() {}

    static void rebuild(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        page.removeAllViews();
        int padH = AndroidHelpers.dp(activity, 16);

        // Concise top usage hint explaining where these actions appear inside Telegram
        TextView introTv = new TextView(activity);
        introTv.setText(Translator.get(Keys.AiActionsIntroHint));
        introTv.setTextColor(p.textSecondary);
        introTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        introTv.setLineSpacing(AndroidHelpers.dp(activity, 2f), 1f);
        introTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        introTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams introLp = UiSheetComponents.matchWrap();
        introLp.setMargins(AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 2),
                AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 10));
        page.addView(introTv, introLp);

        List<AiAction> all = AiActionRegistry.getAllActions();
        List<AiAction> customList = new ArrayList<>();
        List<AiAction> messageBuiltins = new ArrayList<>();
        List<AiAction> mediaBuiltins = new ArrayList<>();
        for (AiAction a : all) {
            if (!a.builtin) {
                customList.add(a);
            } else if (AiAction.SCOPE_MEDIA.equals(a.scope)) {
                mediaBuiltins.add(a);
            } else {
                messageBuiltins.add(a);
            }
        }

        // Card 1: User Custom Actions + Create / AI Generate / Export / Import
        LinearLayout customCard = UiSheetComponents.createCard(activity, p);
        String customHeader = customList.isEmpty()
                ? Translator.get(Keys.AiActionsCustomSection)
                : (Translator.get(Keys.AiActionsCustomSection) + " (" + customList.size() + ")");
        customCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, customHeader,
                Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES));

        // Primary creation row (+ New Action | AI Generate)
        LinearLayout primaryRow = new LinearLayout(activity);
        primaryRow.setOrientation(LinearLayout.HORIZONTAL);
        primaryRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView newBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, "+ " + Translator.get(Keys.AiAddAction));
        newBtn.setOnClickListener(v -> openActionEditor(
                activity, sheet, p, mediumTf, rtl,
                new AiAction(AiActionRegistry.generateCustomId(), "", "",
                        "", "{{text}}", AiAction.SCOPE_MESSAGE, AiTaskSlot.DEFAULT_CHAT, false, true, false),
                true, showToast, callbacks));

        TextView genBtn = AiPlatformSheet.buildTintedAccentButton(
                activity, p, mediumTf, Translator.get(Keys.AiGenerateAction));
        genBtn.setOnClickListener(v -> openMetaGeneratorPage(
                activity, sheet, p, mediumTf, rtl, main, dismissed, showToast, callbacks));

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.rightMargin = AndroidHelpers.dp(activity, 8);
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            primaryRow.addView(genBtn, b1Lp);
            primaryRow.addView(newBtn, b2Lp);
        } else {
            primaryRow.addView(newBtn, b1Lp);
            primaryRow.addView(genBtn, b2Lp);
        }
        LinearLayout.LayoutParams prLp = UiSheetComponents.matchWrap();
        prLp.setMargins(padH, AndroidHelpers.dp(activity, 2), padH, AndroidHelpers.dp(activity, 10));
        customCard.addView(primaryRow, prLp);

        if (customList.isEmpty()) {
            TextView emptyTv = new TextView(activity);
            emptyTv.setText(Translator.get(Keys.AiActionsCustomEmpty));
            emptyTv.setTextColor(p.textMuted);
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            emptyTv.setLineSpacing(AndroidHelpers.dp(activity, 2f), 1f);
            emptyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            emptyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams elp = UiSheetComponents.matchWrap();
            elp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 10));
            customCard.addView(emptyTv, elp);
        } else {
            for (AiAction action : customList) {
                customCard.addView(UiSheetComponents.createDivider(activity, p));
                customCard.addView(buildActionItemRow(
                        activity, p, mediumTf, rtl, action, true, callbacks,
                        () -> openActionEditor(
                                activity, sheet, p, mediumTf, rtl, action.copy(), false, showToast, callbacks)));
            }
        }

        // Secondary JSON import/export utility row (palette-matched secondary buttons + RTL mirrored)
        customCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout utilRow = new LinearLayout(activity);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        utilRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView expBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiExportActions), UiSheetComponents.BUTTON_SECONDARY);
        expBtn.setOnClickListener(v -> {
            try {
                String json = AiActionRegistry.exportCustomActionsJson();
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("TeleVip Next AI Actions", json));
                    showToast.accept(Translator.get(Keys.AiActionsExported), false);
                }
            } catch (Throwable t) {
                showToast.accept(String.valueOf(t.getMessage()), true);
            }
        });

        TextView impBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiImportActions), UiSheetComponents.BUTTON_SECONDARY);
        impBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                CharSequence clip = (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                        && cm.getPrimaryClip().getItemCount() > 0)
                        ? cm.getPrimaryClip().getItemAt(0).coerceToText(activity) : null;
                int count = AiActionRegistry.importCustomActionsJson(clip != null ? clip.toString() : "");
                if (count > 0) {
                    showToast.accept(String.format(Locale.US, Translator.get(Keys.AiActionsImported), count), false);
                    callbacks.onDataMutated();
                } else {
                    showToast.accept(Translator.get(Keys.AiActionsImportInvalid), true);
                }
            } catch (Throwable t) {
                showToast.accept(Translator.get(Keys.AiActionsImportInvalid), true);
            }
        });

        LinearLayout.LayoutParams u1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        u1Lp.rightMargin = AndroidHelpers.dp(activity, 8);
        LinearLayout.LayoutParams u2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            utilRow.addView(impBtn, u1Lp);
            utilRow.addView(expBtn, u2Lp);
        } else {
            utilRow.addView(expBtn, u1Lp);
            utilRow.addView(impBtn, u2Lp);
        }
        LinearLayout.LayoutParams urLp = UiSheetComponents.matchWrap();
        urLp.setMargins(padH, AndroidHelpers.dp(activity, 10), padH, AndroidHelpers.dp(activity, 12));
        customCard.addView(utilRow, urLp);

        LinearLayout.LayoutParams c1Lp = UiSheetComponents.matchWrap();
        c1Lp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(customCard, c1Lp);

        // Card 2: Built-in Message Actions
        LinearLayout msgCard = buildBuiltinActionGroupCard(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.AiActionsMessageSection),
                Translator.get(Keys.AiActionsMessageSectionHint),
                Color.rgb(59, 130, 246), UiVectorIcons.ICON_MESSAGES,
                messageBuiltins, showToast, callbacks);
        LinearLayout.LayoutParams c2Lp = UiSheetComponents.matchWrap();
        c2Lp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(msgCard, c2Lp);

        // Card 3: Built-in Photo & Vision Actions
        LinearLayout mediaCard = buildBuiltinActionGroupCard(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.AiActionsMediaSection),
                Translator.get(Keys.AiActionsMediaSectionHint),
                Color.rgb(16, 185, 129), UiVectorIcons.ICON_MEDIA,
                mediaBuiltins, showToast, callbacks);
        page.addView(mediaCard, UiSheetComponents.matchWrap());
    }

    private static LinearLayout buildBuiltinActionGroupCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String sectionTitle,
            String sectionHint,
            int iconBgColor,
            int iconType,
            List<AiAction> actions,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, sectionTitle, iconBgColor, iconType));

        if (!TextUtils.isEmpty(sectionHint)) {
            TextView hintTv = new TextView(activity);
            hintTv.setText(sectionHint);
            hintTv.setTextColor(p.textMuted);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hlp = UiSheetComponents.matchWrap();
            hlp.setMargins(AndroidHelpers.dp(activity, 16), 0,
                    AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 8));
            card.addView(hintTv, hlp);
        }

        for (AiAction action : actions) {
            card.addView(UiSheetComponents.createDivider(activity, p));
            card.addView(buildActionItemRow(
                    activity, p, mediumTf, rtl, action, false, callbacks,
                    () -> openBuiltinActionDetail(
                            activity, sheet, p, mediumTf, rtl, action, showToast, callbacks)));
        }
        return card;
    }

    private static View buildActionItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiAction action,
            boolean showScopeBadge,
            AiPlatformSheet.SheetCallbacks callbacks,
            Runnable onTapRow) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 54));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(AiActionRegistry.getDisplayTitle(action));
        titleTv.setTextColor(action.enabled ? p.textPrimary : p.textMuted);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(titleTv, UiSheetComponents.matchWrap());

        String desc = AiActionRegistry.getDisplayDescription(action);
        if (!TextUtils.isEmpty(desc)) {
            TextView subTv = new TextView(activity);
            subTv.setText(desc);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subTv.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams slp = UiSheetComponents.matchWrap();
            slp.topMargin = AndroidHelpers.dp(activity, 2);
            col.addView(subTv, slp);
        }

        if (showScopeBadge) {
            TextView badge = new TextView(activity);
            badge.setText(localizeActionScope(action.scope));
            badge.setTextColor(p.tokens.accentText);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            badge.setTypeface(mediumTf);
            badge.setPadding(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 2),
                    AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 2));
            GradientDrawable bBg = new GradientDrawable();
            bBg.setColor(p.accentSoft);
            bBg.setCornerRadius(AndroidHelpers.dp(activity, 8));
            badge.setBackground(bBg);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = AndroidHelpers.dp(activity, 5);
            blp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
            col.addView(badge, blp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, action.enabled, p);
        FrameLayout swHolder = AiPlatformSheet.wrapSwitchTouchTarget(activity, sw, v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            titleTv.setTextColor(next ? p.textPrimary : p.textMuted);
            AiActionRegistry.setActionEnabled(action.id, next);
            callbacks.onExternalChanged();
        });

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = AndroidHelpers.dp(activity, 10);
            row.addView(swHolder, swLp);
            row.addView(col, colLp);
        } else {
            swLp.leftMargin = AndroidHelpers.dp(activity, 10);
            row.addView(col, colLp);
            row.addView(swHolder, swLp);
        }
        row.setOnClickListener(v -> onTapRow.run());
        return row;
    }

    private static void openBuiltinActionDetail(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiAction action,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        String displayTitle = AiActionRegistry.getDisplayTitle(action);
        String displayDesc = AiActionRegistry.getDisplayDescription(action);
        LinearLayout sub = sheet.pushPage(displayTitle, null);
        if (sub == null) return;

        int padH = AndroidHelpers.dp(activity, 16);
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setPadding(padH, AndroidHelpers.dp(activity, 14), padH, AndroidHelpers.dp(activity, 16));

        // Meta chips: Built-in · Scope · Model Role
        UiWrapFlowLayout metaChips = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        metaChips.addView(buildReadOnlyBadge(activity, p, mediumTf, Translator.get(Keys.AiBuiltinActionBadge), false));
        metaChips.addView(buildReadOnlyBadge(activity, p, mediumTf, localizeActionScope(action.scope), true));
        metaChips.addView(buildReadOnlyBadge(activity, p, mediumTf, localizeTaskSlot(action.resolveTaskSlot()), false));
        card.addView(metaChips, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(displayDesc)) {
            TextView descTv = new TextView(activity);
            descTv.setText(displayDesc);
            descTv.setTextColor(p.textPrimary);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            descTv.setLineSpacing(AndroidHelpers.dp(activity, 2f), 1f);
            descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dlp = UiSheetComponents.matchWrap();
            dlp.topMargin = AndroidHelpers.dp(activity, 10);
            card.addView(descTv, dlp);
        }

        // System prompt preview box
        addReadOnlyPromptBlock(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel), action.systemPrompt);

        // User prompt template preview box
        addReadOnlyPromptBlock(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionTemplateLabel), action.userPromptTemplate);

        // Duplicate & Customize CTA
        TextView dupBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, Translator.get(Keys.AiDuplicateAction));
        dupBtn.setOnClickListener(v -> {
            AiAction copy = action.copy();
            copy.id = AiActionRegistry.generateCustomId();
            copy.builtin = false;
            copy.title = displayTitle;
            copy.description = displayDesc;
            sheet.popPageThen(() ->
                    openActionEditor(activity, sheet, p, mediumTf, rtl, copy, true, showToast, callbacks));
        });
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.topMargin = AndroidHelpers.dp(activity, 14);
        card.addView(dupBtn, blp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    private static TextView buildReadOnlyBadge(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String label, boolean accent) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(accent ? p.tokens.accentText : p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(mediumTf);
        tv.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 4),
                AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 4));
        if (accent) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(p.accentSoft);
            bg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
            tv.setBackground(bg);
        } else {
            tv.setBackground(UiDesign.createPillDrawable(p, AndroidHelpers.dp(ctx, 10)));
        }
        return tv;
    }

    private static void addReadOnlyPromptBlock(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, String body) {
        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        lbl.setTypeface(mediumTf);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams llp = UiSheetComponents.matchWrap();
        llp.topMargin = AndroidHelpers.dp(ctx, 12);
        parent.addView(lbl, llp);

        TextView box = new TextView(ctx);
        box.setText(body != null ? body : "");
        box.setTextColor(p.textPrimary);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        box.setTypeface(Typeface.MONOSPACE);
        box.setLineSpacing(AndroidHelpers.dp(ctx, 2f), 1f);
        box.setTextIsSelectable(true);
        box.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        box.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        box.setPadding(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 10),
                AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 10));
        box.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(ctx, 10)));
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.topMargin = AndroidHelpers.dp(ctx, 4);
        parent.addView(box, blp);
    }

    static String localizeActionScope(String scope) {
        if (AiAction.SCOPE_MEDIA.equals(scope)) return Translator.get(Keys.AiScopeMedia);
        if (AiAction.SCOPE_ALL.equals(scope)) return Translator.get(Keys.AiScopeAll);
        return Translator.get(Keys.AiScopeMessage);
    }

    static String localizeTaskSlot(AiTaskSlot slot) {
        if (slot == AiTaskSlot.FAST_TRANSLATE) return Translator.get(Keys.AiSlotTranslate);
        if (slot == AiTaskSlot.DEEP_TRANSLATE) return Translator.get(Keys.AiSlotDeepTranslate);
        if (slot == AiTaskSlot.DEEP_SUMMARY) return Translator.get(Keys.AiSlotSummary);
        if (slot == AiTaskSlot.VISION_OCR) return Translator.get(Keys.AiSlotVision);
        if (slot == AiTaskSlot.AUDIO_STT) return Translator.get(Keys.AiSlotAudio);
        return Translator.get(Keys.AiSlotDefault);
    }

    private static void openActionEditor(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiAction draft,
            boolean isNew,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        LinearLayout sub = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddAction : Keys.AiEditAction), null);
        if (sub == null) return;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        int padH = AndroidHelpers.dp(activity, 16);

        EditText titleEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionTitleLabel), draft.title, "e.g. Simplify Technical Jargon",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 14));

        EditText descEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionDescLabel), draft.description, "Short subtitle",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 10));

        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionScopeLabel), padH, AndroidHelpers.dp(activity, 12));
        final String[] selectedScope = {
                (AiAction.SCOPE_MEDIA.equals(draft.scope) || AiAction.SCOPE_ALL.equals(draft.scope))
                        ? draft.scope : AiAction.SCOPE_MESSAGE
        };
        UiWrapFlowLayout scopeGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        String[] scopes = new String[]{
                AiAction.SCOPE_MESSAGE, AiAction.SCOPE_MEDIA, AiAction.SCOPE_ALL
        };
        List<TextView> scopeChips = new ArrayList<>();
        for (String sc : scopes) {
            TextView ch = AiPlatformSheet.buildSelectChip(
                    activity, p, mediumTf, localizeActionScope(sc), sc.equals(selectedScope[0]));
            scopeChips.add(ch);
            ch.setOnClickListener(v -> {
                if (!sc.equals(selectedScope[0])) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                selectedScope[0] = sc;
                for (int k = 0; k < scopes.length; k++) {
                    AiPlatformSheet.styleSelectChip(activity, p, mediumTf, scopeChips.get(k), scopes[k].equals(sc));
                }
            });
            scopeGroup.addView(ch);
        }
        LinearLayout.LayoutParams sgLp = UiSheetComponents.matchWrap();
        sgLp.setMargins(padH, 0, padH, 0);
        card.addView(scopeGroup, sgLp);

        // Task Slot selector (matches built-in action detail display)
        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiTabRouting), padH, AndroidHelpers.dp(activity, 12));
        final AiTaskSlot[] selectedSlot = {draft.resolveTaskSlot()};
        UiWrapFlowLayout slotGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        AiTaskSlot[] allSlots = AiTaskSlot.values();
        List<TextView> slotChips = new ArrayList<>();
        for (AiTaskSlot sl : allSlots) {
            TextView ch = AiPlatformSheet.buildSelectChip(
                    activity, p, mediumTf, localizeTaskSlot(sl), sl == selectedSlot[0]);
            slotChips.add(ch);
            ch.setOnClickListener(v -> {
                if (sl != selectedSlot[0]) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                selectedSlot[0] = sl;
                for (int k = 0; k < allSlots.length; k++) {
                    AiPlatformSheet.styleSelectChip(activity, p, mediumTf, slotChips.get(k), allSlots[k] == sl);
                }
            });
            slotGroup.addView(ch);
        }
        LinearLayout.LayoutParams slLp = UiSheetComponents.matchWrap();
        slLp.setMargins(padH, 0, padH, 0);
        card.addView(slotGroup, slLp);

        EditText sysEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel), draft.systemPrompt,
                "System role & rules",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 12));
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        EditText tplEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionTemplateLabel), draft.userPromptTemplate,
                "{{text}}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 12));
        tplEt.setMinLines(2);
        tplEt.setMaxLines(5);
        tplEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        tplEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        UiWrapFlowLayout tagGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        for (String tag : AiActionRegistry.SUPPORTED_TAGS) {
            TextView ch = AiPlatformSheet.buildSelectChip(activity, p, mediumTf, tag, false);
            ch.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                int pos = Math.max(0, tplEt.getSelectionStart());
                if (tplEt.getText() != null) {
                    tplEt.getText().insert(pos, tag);
                }
            });
            tagGroup.addView(ch);
        }
        LinearLayout.LayoutParams tgLp = UiSheetComponents.matchWrap();
        tgLp.setMargins(padH, AndroidHelpers.dp(activity, 8), padH, AndroidHelpers.dp(activity, 14));
        card.addView(tagGroup, tgLp);

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);

        if (!isNew && !draft.builtin) {
            TextView delBtn = AiPlatformSheet.buildDangerButton(
                    activity, p, mediumTf, Translator.get(Keys.AiDeleteAction));
            delBtn.setOnClickListener(v -> {
                String actionName = AiActionRegistry.getDisplayTitle(draft);
                AiPlatformSheet.confirmDelete(
                        activity,
                        Translator.get(Keys.AiDeleteAction),
                        actionName,
                        Translator.get(Keys.AiDeleteAction),
                        () -> {
                            AiActionRegistry.deleteCustomAction(draft.id);
                            sheet.popPage();
                            callbacks.onDataMutated();
                        });
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.setMarginEnd(AndroidHelpers.dp(activity, 8));
            btnBar.addView(delBtn, dlp);
        }

        TextView saveBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveAction));
        saveBtn.setOnClickListener(v -> {
            String t = titleEt.getText() != null ? titleEt.getText().toString().trim() : "";
            if (t.isEmpty()) {
                titleEt.requestFocus();
                titleEt.setError(Translator.get(Keys.AiActionTitleLabel));
                showToast.accept(Translator.get(Keys.AiActionTitleLabel), true);
                return;
            }
            draft.title = t;
            draft.description = descEt.getText() != null ? descEt.getText().toString().trim() : "";
            draft.scope = selectedScope[0];
            draft.taskSlotId = selectedSlot[0].id;
            draft.systemPrompt = sysEt.getText() != null ? sysEt.getText().toString().trim() : "";
            draft.userPromptTemplate = tplEt.getText() != null ? tplEt.getText().toString().trim() : "{{text}}";
            AiActionRegistry.upsertCustomAction(draft);
            sheet.popPage();
            callbacks.onDataMutated();
        });
        btnBar.addView(saveBtn);

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 16));
        card.addView(btnBar, bLp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    private static void openMetaGeneratorPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        LinearLayout sub = sheet.pushPage(Translator.get(Keys.AiGenerateAction), null);
        if (sub == null) return;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        int padH = AndroidHelpers.dp(activity, 16);

        EditText ideaEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiGenerateActionPrompt), "",
                Translator.get(Keys.AiGenerateActionHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 14));
        ideaEt.setMinLines(3);
        ideaEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        ideaEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView runBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, Translator.get(Keys.AiGenerateAction));
        LinearLayout.LayoutParams rlp = UiSheetComponents.matchWrap();
        rlp.setMargins(padH, AndroidHelpers.dp(activity, 12), padH, AndroidHelpers.dp(activity, 16));
        runBtn.setOnClickListener(v -> {
            String idea = ideaEt.getText() != null ? ideaEt.getText().toString().trim() : "";
            if (idea.isEmpty()) return;
            runBtn.setEnabled(false);
            runBtn.setText(Translator.get(Keys.AiThinking));
            AiPlatformSheet.IO_EXECUTOR.execute(() -> {
                try {
                    AiResponse resp = AiHttpClient.execute(AiActionRegistry.buildMetaGeneratorRequest(idea));
                    AiAction generated = AiActionRegistry.parseGeneratedActionJson(resp != null ? resp.text : "");
                    main.post(() -> {
                        if (dismissed.get()) return;
                        runBtn.setEnabled(true);
                        runBtn.setText(Translator.get(Keys.AiGenerateAction));
                        if (generated != null) {
                            sheet.popPageThen(() -> {
                                if (dismissed.get()) return;
                                openActionEditor(activity, sheet, p, mediumTf, rtl, generated, true,
                                        showToast, callbacks);
                            });
                        } else {
                            showToast.accept(Translator.get(Keys.AiActionsImportInvalid), true);
                        }
                    });
                } catch (Throwable t) {
                    main.post(() -> {
                        if (dismissed.get()) return;
                        runBtn.setEnabled(true);
                        runBtn.setText(Translator.get(Keys.AiGenerateAction));
                        showToast.accept(t.getMessage() != null ? t.getMessage() : "Error", true);
                    });
                }
            });
        });
        card.addView(runBtn, rlp);
        sub.addView(card, UiSheetComponents.matchWrap());
    }
}
