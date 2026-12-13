package com.magiii.televipnext.features.ai.ui;

import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;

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
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = host.dp(8);
            card.addView(body, bLp);
        }

        if (att.removable && host.activeContextChips.contains(att)) {
            float r = host.dp(12);
            TextView detachBtn = new TextView(host.activity);
            detachBtn.setText(Translator.get(Keys.AiDeleteAction));
            detachBtn.setTextColor(host.errorColor);
            detachBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            detachBtn.setTypeface(host.mediumTf);
            detachBtn.setGravity(Gravity.CENTER);
            detachBtn.setMinimumHeight(host.dp(42));
            detachBtn.setPadding(host.dp(14), host.dp(10), host.dp(14), host.dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(ContrastGuard.withAlpha(host.errorColor, host.p.light ? 26 : 40));
            bg.setCornerRadius(r);
            detachBtn.setBackground(bg);
            detachBtn.setForeground(UiDesign.createPillRippleOverlay(host.p.ripple, r));
            UiDesign.attachPressScale(detachBtn);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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

        TextView tLbl = createSubPageLabel(host, Translator.get(Keys.AiTemperatureLabel));
        card.addView(tLbl, UiSheetComponents.matchWrap());

        EditText tempEt = createSubPageInput(
                host,
                host.sessionTemperatureOverride != null ? String.valueOf(host.sessionTemperatureOverride) : "",
                "Auto", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout.LayoutParams tLp = UiSheetComponents.matchWrap();
        tLp.topMargin = host.dp(4);
        card.addView(tempEt, tLp);

        TextView mLbl = createSubPageLabel(host, Translator.get(Keys.AiMaxTokensLabel));
        LinearLayout.LayoutParams mlLp = UiSheetComponents.matchWrap();
        mlLp.topMargin = host.dp(10);
        card.addView(mLbl, mlLp);

        EditText maxEt = createSubPageInput(
                host,
                host.sessionMaxTokensOverride != null ? String.valueOf(host.sessionMaxTokensOverride) : "",
                "Auto", InputType.TYPE_CLASS_NUMBER);
        LinearLayout.LayoutParams mLp = UiSheetComponents.matchWrap();
        mLp.topMargin = host.dp(4);
        card.addView(maxEt, mLp);

        TextView sLbl = createSubPageLabel(host, Translator.get(Keys.AiActionSystemPromptLabel));
        LinearLayout.LayoutParams slLp = UiSheetComponents.matchWrap();
        slLp.topMargin = host.dp(10);
        card.addView(sLbl, slLp);

        EditText sysEt = createSubPageInput(
                host,
                host.activeSystemPrompt, "System prompt",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams syLp = UiSheetComponents.matchWrap();
        syLp.topMargin = host.dp(4);
        card.addView(sysEt, syLp);

        LinearLayout btnRow = new LinearLayout(host.activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
        brLp.topMargin = host.dp(14);

        TextView resetBtn = host.createPillChip(Translator.get(Keys.AiSessionParamsReset), false);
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

        TextView applyBtn = createPrimaryButton(host, Translator.get(Keys.AiSaveProfile));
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

        EditText editEt = createSubPageInput(
                host,
                orig.text, Translator.get(Keys.AiFollowUpHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editEt.setMinLines(3);
        editEt.setMaxLines(10);
        editEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        editEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(editEt, UiSheetComponents.matchWrap());

        TextView resendBtn = createPrimaryButton(host, Translator.get(Keys.AiEditResend));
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
                    if (host.dismissed.get() || host.activity.isFinishing() || host.activity.isDestroyed()) return;
                    if (picked == null || picked.isEmpty()) return;
                    AiResolvedModel resolved = AiConfig.resolveModel(picked);
                    if (resolved == null || !resolved.isReady()) return;
                    if (localOnly && !resolved.isLocalEndpoint()) return;
                    host.activeModel = resolved;
                    AiConfig.recordRecentModel(picked);
                    host.refreshProfileChip();
                    if (!host.streaming && !host.history.isEmpty()
                            && AiMessage.ROLE_USER.equals(host.history.get(host.history.size() - 1).role)) {
                        host.renderExistingTurns(host.history.size());
                        host.streamForCurrentHistory();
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

    private static EditText createSubPageInput(
            AiResponseSheet.SessionController host, String initial, String hint, int inputType) {
        EditText et = new EditText(host.activity);
        et.setText(initial != null ? initial : "");
        et.setHint(hint);
        et.setHintTextColor(host.p.textMuted);
        et.setTextColor(host.p.textPrimary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setInputType(inputType);
        et.setGravity((host.rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setMinimumHeight(host.dp(42));
        et.setPadding(host.dp(12), host.dp(9), host.dp(12), host.dp(9));
        et.setBackground(UiDesign.createInsetSurfaceDrawable(host.p, host.dp(10)));
        return et;
    }

    static TextView createPrimaryButton(AiResponseSheet.SessionController host, String text) {
        float r = host.dp(12);
        TextView btn = new TextView(host.activity);
        btn.setText(text);
        btn.setTextColor(host.p.tokens.onAccentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(host.mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(host.dp(42));
        btn.setPadding(host.dp(16), host.dp(10), host.dp(16), host.dp(10));
        btn.setBackground(UiDesign.createPrimaryButtonDrawable(host.p, r));
        btn.setForeground(UiDesign.createPillRippleOverlay(
                ContrastGuard.withAlpha(host.p.tokens.onAccentText, 46), r));
        UiDesign.attachPressScale(btn);
        return btn;
    }
}
