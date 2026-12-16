package com.magiii.televipnext.features.ai.ui;

import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(14));

        TextView title = new TextView(host.activity);
        title.setText(att.label);
        title.setTextColor(host.p.tokens.accentText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        title.setTypeface(host.mediumTf);
        title.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(title, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(att.previewText)) {
            TextView body = new TextView(host.activity);
            body.setText(att.previewText);
            body.setTextColor(host.p.textSecondary);
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            body.setLineSpacing(host.dp(2), 1f);
            body.setTextIsSelectable(true);
            body.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
            body.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
            bLp.topMargin = host.dp(8);
            card.addView(body, bLp);
        }

        if (att.removable && host.activeContextChips.contains(att)) {
            TextView detachBtn = UiSheetComponents.createActionButton(
                    host.activity, host.p, host.mediumTf,
                    Translator.get(Keys.AiDeleteAction), UiSheetComponents.BUTTON_DANGER);
            LinearLayout.LayoutParams dLp = UiSheetComponents.matchWrap();
            dLp.topMargin = host.dp(12);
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
                    host.renderExistingTurns(host.history.size());
                }
                host.sheet.popPage();
                host.showToast(Translator.get(Keys.AiContextRemoved), false);
            });
            card.addView(detachBtn, dLp);
        }
        page.addView(card, UiSheetComponents.matchWrap());
    }

    static void openSessionParams(AiResponseSheet.SessionController host) {
        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiSessionParamsTitle), null);
        if (page == null) return;

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(16));

        String autoHint = Translator.get(Keys.AiReasoningAuto);

        card.addView(createSubPageLabel(host, Translator.get(Keys.AiTemperatureLabel)),
                UiSheetComponents.matchWrap());

        EditText tempEt = UiSheetComponents.createInput(host.activity, host.p, host.rtl, autoHint);
        tempEt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (host.sessionTemperatureOverride != null) {
            tempEt.setText(String.valueOf(host.sessionTemperatureOverride));
        }
        LinearLayout.LayoutParams tLp = UiSheetComponents.matchWrap();
        tLp.topMargin = host.dp(4);
        card.addView(tempEt, tLp);

        LinearLayout.LayoutParams mlLp = UiSheetComponents.matchWrap();
        mlLp.topMargin = host.dp(10);
        card.addView(createSubPageLabel(host, Translator.get(Keys.AiMaxTokensLabel)), mlLp);

        EditText maxEt = UiSheetComponents.createInput(host.activity, host.p, host.rtl, autoHint);
        maxEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (host.sessionMaxTokensOverride != null) {
            maxEt.setText(String.valueOf(host.sessionMaxTokensOverride));
        }
        LinearLayout.LayoutParams mLp = UiSheetComponents.matchWrap();
        mLp.topMargin = host.dp(4);
        card.addView(maxEt, mLp);

        LinearLayout.LayoutParams slLp = UiSheetComponents.matchWrap();
        slLp.topMargin = host.dp(10);
        card.addView(createSubPageLabel(host, Translator.get(Keys.AiActionSystemPromptLabel)), slLp);

        EditText sysEt = UiSheetComponents.createInput(
                host.activity, host.p, host.rtl, Translator.get(Keys.AiActionSystemPromptLabel));
        sysEt.setSingleLine(false);
        sysEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        if (!TextUtils.isEmpty(host.activeSystemPrompt)) {
            sysEt.setText(host.activeSystemPrompt);
        }
        LinearLayout.LayoutParams syLp = UiSheetComponents.matchWrap();
        syLp.topMargin = host.dp(4);
        card.addView(sysEt, syLp);

        LinearLayout btnRow = new LinearLayout(host.activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
        brLp.topMargin = host.dp(14);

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
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.setMarginEnd(host.dp(8));
        btnRow.addView(resetBtn, rLp);

        TextView applyBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);
        applyBtn.setOnClickListener(v -> {
            String ts = tempEt.getText() != null ? tempEt.getText().toString().trim() : "";
            if (ts.isEmpty()) {
                host.sessionTemperatureOverride = null;
            } else {
                Float normTemp = normalizeSessionTemperature(ts);
                if (normTemp != null) {
                    host.sessionTemperatureOverride = normTemp;
                }
            }
            String ms = maxEt.getText() != null ? maxEt.getText().toString().trim() : "";
            if (ms.isEmpty()) {
                host.sessionMaxTokensOverride = null;
            } else {
                Integer normMax = normalizeSessionMaxTokens(ms);
                if (normMax != null) {
                    host.sessionMaxTokensOverride = normMax;
                }
            }
            host.activeSystemPrompt = sysEt.getText() != null ? sysEt.getText().toString().trim() : "";
            host.syncInlineControlChips();
            host.sheet.popPage();
        });
        btnRow.addView(applyBtn);
        card.addView(btnRow, brLp);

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
        LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
        rLp.topMargin = host.dp(12);
        resendBtn.setOnClickListener(v -> {
            String updated = editEt.getText() != null ? editEt.getText().toString().trim() : "";
            if (updated.isEmpty()) return;
            host.sheet.popPage();
            host.cancelActiveStream();
            while (host.history.size() > turnIndex) {
                host.history.remove(host.history.size() - 1);
            }
            host.pruneTurnMetaFrom(turnIndex);
            host.history.add(orig.hasImage()
                    ? AiMessage.userWithImage(updated, orig.imageBase64, orig.imageMimeType)
                    : AiMessage.user(updated));
            host.renderExistingTurns(host.history.size());
            host.streamForCurrentHistory();
        });
        card.addView(resendBtn, rLp);
        page.addView(card, UiSheetComponents.matchWrap());
    }

    static void openProfilePicker(AiResponseSheet.SessionController host) {
        AiModelRef currentRef = host.activeModel != null ? host.activeModel.toRef() : null;
        boolean localOnly = AiResponseSheet.isDialogLocalOnly(host.spec.account, host.spec.dialogId);
        AiModelPickerPage.push(
                host.activity, host.sheet, host.p, host.mediumTf, host.rtl,
                Translator.get(Keys.AiPickModelTitle),
                currentRef, null, true, localOnly, picked -> {
                    if (!host.applyPickedModel(picked, localOnly)) return;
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
        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(14));

        TextView h = new TextView(host.activity);
        h.setText(toolName);
        h.setTextColor(host.p.tokens.accentText);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        h.setTypeface(host.mediumTf);
        h.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        h.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(h, UiSheetComponents.matchWrap());

        TextView b = new TextView(host.activity);
        b.setText(output);
        b.setTextColor(host.p.textSecondary);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        b.setLineSpacing(host.dp(2), 1f);
        b.setTextIsSelectable(true);
        b.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        b.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.topMargin = host.dp(8);
        card.addView(b, blp);

        page.addView(card, UiSheetComponents.matchWrap());
    }

    private static TextView createSubPageLabel(AiResponseSheet.SessionController host, String text) {
        TextView lbl = new TextView(host.activity);
        lbl.setText(text);
        lbl.setTextColor(host.p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        lbl.setTypeface(host.mediumTf);
        lbl.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return lbl;
    }
}
