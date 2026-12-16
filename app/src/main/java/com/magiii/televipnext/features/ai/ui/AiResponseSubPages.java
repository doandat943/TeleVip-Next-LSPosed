package com.magiii.televipnext.features.ai.ui;

import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelRef;

/**
 * Package-internal sub-pages pushed onto {@link AiResponseSheet}'s bottom sheet stack:
 * attached context preview/removal, session parameters editor, user prompt editor,
 * model/profile picker, and tool execution output viewer.
 */
final class AiResponseSubPages {

    private AiResponseSubPages() {}

    static void openContextPreview(
            AiResponseSheet.SessionController host, AiResponseSheet.ContextAttachment att) {
        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiContextAttachedTitle), null);
        if (page == null) return;

        LinearLayout card = buildReadOnlyDetailCard(host, att.label, att.previewText);

        if (att.removable && host.activeContextChips.contains(att)) {
            TextView detachBtn = UiSheetComponents.createActionButton(
                    host.activity, host.p, host.mediumTf,
                    Translator.get(Keys.AiDeleteAction), UiSheetComponents.BUTTON_DANGER);
            detachBtn.setOnClickListener(v -> {
                host.activeContextChips.remove(att);
                if (!TextUtils.isEmpty(att.previewText)) {
                    if (!host.removedContextPreviews.contains(att.previewText)) {
                        host.removedContextPreviews.add(att.previewText);
                    }
                    host.stripRemovedContextFromHistory(att.previewText);
                }
                host.rebuildContextChips();
                if (!host.streaming) {
                    host.renderExistingTurns();
                }
                host.sheet.popPage();
                host.showToast(Translator.get(Keys.AiContextRemoved), false);
            });
            card.addView(detachBtn, UiSheetComponents.topMarginLp(host.activity, 12));
        }
        page.addView(card, UiSheetComponents.matchWrap());
    }

    static void openSessionParams(AiResponseSheet.SessionController host) {
        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiSessionParamsTitle), null);
        if (page == null) return;

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(16));

        String autoHint = Translator.get(Keys.AiReasoningAuto);
        EditText tempEt = AiSettingsSheet.addLabeledField(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiTemperatureLabel),
                host.sessionTemperatureOverride != null ? String.valueOf(host.sessionTemperatureOverride) : "",
                autoHint,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 0, 0);

        EditText maxEt = AiSettingsSheet.addLabeledField(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiMaxTokensLabel),
                host.sessionMaxTokensOverride != null ? String.valueOf(host.sessionMaxTokensOverride) : "",
                autoHint,
                InputType.TYPE_CLASS_NUMBER, 0, host.dp(10));

        EditText sysEt = AiSettingsSheet.addLabeledField(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel),
                host.activeSystemPrompt,
                Translator.get(Keys.AiActionSystemPromptLabel),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0, host.dp(10));
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        LinearLayout btnRow = new LinearLayout(host.activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView resetBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSessionParamsReset), UiSheetComponents.BUTTON_SECONDARY);
        resetBtn.setOnClickListener(v -> {
            host.sessionReasoningOverride = null;
            host.sessionTemperatureOverride = null;
            host.sessionMaxTokensOverride = null;
            host.activeSystemPrompt = host.spec.systemPrompt;
            host.syncInlineControlChips();
            host.sheet.popPage();
        });
        LinearLayout.LayoutParams rLp = UiSheetComponents.wrapWrap();
        rLp.setMarginEnd(host.dp(8));
        btnRow.addView(resetBtn, rLp);

        TextView applyBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);
        applyBtn.setOnClickListener(v -> {
            String ts = AiSettingsSheet.trimmedText(tempEt);
            if (ts.isEmpty()) {
                host.sessionTemperatureOverride = null;
            } else {
                Float normTemp = normalizeSessionTemperature(ts);
                if (normTemp != null) host.sessionTemperatureOverride = normTemp;
            }
            String ms = AiSettingsSheet.trimmedText(maxEt);
            if (ms.isEmpty()) {
                host.sessionMaxTokensOverride = null;
            } else {
                Integer normMax = normalizeSessionMaxTokens(ms);
                if (normMax != null) host.sessionMaxTokensOverride = normMax;
            }
            host.activeSystemPrompt = AiSettingsSheet.trimmedText(sysEt);
            host.syncInlineControlChips();
            host.sheet.popPage();
        });
        btnRow.addView(applyBtn);
        card.addView(btnRow, UiSheetComponents.topMarginLp(host.activity, 14));

        page.addView(card, UiSheetComponents.matchWrap());
    }

    static Float normalizeSessionTemperature(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            float v = Float.parseFloat(raw.trim());
            if (!Float.isFinite(v)) return null;
            float clamped = Math.max(0f, Math.min(2f, v));
            return Math.round(clamped * 10f) / 10f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Integer normalizeSessionMaxTokens(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            int v = Integer.parseInt(raw.trim());
            if (v <= 0) return null;
            return Math.min(131072, v);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void openEditUserPrompt(AiResponseSheet.SessionController host, int turnIndex) {
        if (turnIndex < 0 || turnIndex >= host.history.size()) return;
        AiMessage orig = host.history.get(turnIndex);
        if (!AiMessage.ROLE_USER.equals(orig.role)) return;

        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiEditPromptTitle), null);
        if (page == null) return;

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(16));

        EditText editEt = UiSheetComponents.createInput(
                host.activity, host.p, host.rtl, Translator.get(Keys.AiFollowUpHint));
        editEt.setSingleLine(false);
        editEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editEt.setMinLines(3);
        editEt.setMaxLines(10);
        editEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        editEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        editEt.setText(orig.text != null ? orig.text : "");
        card.addView(editEt, UiSheetComponents.matchWrap());

        TextView resendBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiEditResend), UiSheetComponents.BUTTON_PRIMARY);
        resendBtn.setOnClickListener(v -> {
            String updated = AiSettingsSheet.trimmedText(editEt);
            if (updated.isEmpty()) return;
            host.sheet.popPage();
            host.cancelActiveStream();
            host.truncateHistoryFrom(turnIndex);
            host.history.add(orig.hasImage()
                    ? AiMessage.userWithImage(updated, orig.imageBase64, orig.imageMimeType)
                    : AiMessage.user(updated));
            host.renderExistingTurns();
            host.streamForCurrentHistory();
        });
        card.addView(resendBtn, UiSheetComponents.topMarginLp(host.activity, 12));
        page.addView(card, UiSheetComponents.matchWrap());
    }

    static void openProfilePicker(AiResponseSheet.SessionController host) {
        AiModelRef currentRef = host.activeModel != null ? host.activeModel.toRef() : null;
        boolean localOnly = AiResponseSheet.isDialogLocalOnly(host.spec.account, host.spec.dialogId);
        AiModelPickerPage.push(
                host.activity, host.sheet, host.p, host.mediumTf, host.rtl,
                Translator.get(Keys.AiPickModelTitle),
                currentRef, null, true, localOnly, picked -> {
                    if (!host.applyPickedModel(picked)) return;
                    boolean modelChanged = currentRef == null || !picked.equals(currentRef);
                    boolean pendingUserTurn = !host.streaming && !host.history.isEmpty()
                            && AiMessage.ROLE_USER.equals(host.history.get(host.history.size() - 1).role);
                    if (modelChanged || pendingUserTurn) {
                        host.regenerateAfterModelSwitch();
                    }
                });
    }

    static void openToolOutput(
            AiResponseSheet.SessionController host, String toolName, String output) {
        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiToolOutputTitle), null);
        if (page == null) return;
        page.addView(buildReadOnlyDetailCard(host, toolName, output), UiSheetComponents.matchWrap());
    }

    private static LinearLayout buildReadOnlyDetailCard(
            AiResponseSheet.SessionController host, String heading, String bodyText) {
        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(14));

        TextView title = new TextView(host.activity);
        title.setText(heading);
        title.setTextColor(host.p.tokens.accentText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        title.setTypeface(host.mediumTf);
        AiSettingsSheet.applyRtlGravity(title, host.rtl);
        card.addView(title, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(bodyText)) {
            TextView body = new TextView(host.activity);
            body.setText(bodyText);
            body.setTextColor(host.p.textSecondary);
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            body.setLineSpacing(host.dp(2), 1f);
            body.setTextIsSelectable(true);
            AiSettingsSheet.applyRtlGravity(body, host.rtl);
            card.addView(body, UiSheetComponents.topMarginLp(host.activity, 8));
        }
        return card;
    }
}
