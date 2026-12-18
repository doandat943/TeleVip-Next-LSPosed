package com.magiii.televipnext.features.ai.ui;

import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiModelUtil;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Package-internal focused overlays and sub-pages for {@link AiResponseSheet}:
 * content-hugging Session Parameters (with native sliders and collapsible System Prompt),
 * clean Edit Prompt (separating auto-attached chat context and XML nonce delimiters),
 * attachment/tool detail previews, and the searchable Model Picker page.
 */
final class AiResponseSubPages {

    private static final Pattern NONCE_TAG_PATTERN =
            Pattern.compile("<((?:msg_data_|data-)[0-9a-fA-F]{6,})>");
    private static final Pattern NONCE_CONTENT_PATTERN =
            Pattern.compile("<((?:msg_data_|data-)[0-9a-fA-F]{6,})>\\s*([\\s\\S]*?)\\s*</\\1>");
    private static final String CTX_HEADER = "Recent chat context:\n";
    private static final String TARGET_MARKER = "\n\nTarget message:\n";
    static final int[] MAX_TOKEN_STOPS = {0, 512, 1024, 2048, 4096, 8192, 16384, 32768};

    private AiResponseSubPages() {}

    static void openContextPreview(
            AiResponseSheet.SessionController host, AiResponseSheet.ContextAttachment att) {
        if (att == null) return;
        UiBottomSheet modal = UiBottomSheet.create(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiContextAttachedTitle), null, 0.80f, 560)
                .setFixedHeight(false);

        modal.content.addView(buildReadOnlyDetailCard(host, att.label, att.previewText), UiSheetComponents.matchWrap());
        if (att.removable) {
            TextView rmBtn = UiSheetComponents.createActionButton(
                    host.activity, host.p, host.mediumTf,
                    Translator.get(Keys.AiDeleteAction), UiSheetComponents.BUTTON_DANGER);
            rmBtn.setOnClickListener(v -> {
                host.activeContextChips.remove(att);
                if (att == host.loadedDynamicContext) {
                    host.loadedDynamicContext = null;
                    host.selectedContextCount = 0;
                    host.selectedContextSenderId = 0L;
                }
                if (!TextUtils.isEmpty(att.previewText)) {
                    host.removedContextPreviews.add(att.previewText);
                    host.stripRemovedContextFromHistory(att.previewText);
                }
                host.rebuildContextChips();
                host.syncControlBar();
                modal.dismiss();
                host.showToast(Translator.get(Keys.AiContextRemoved), false);
            });
            modal.content.addView(rmBtn, UiSheetComponents.topMarginLp(host.activity, 10));
        }
        modal.present(host.p.light);
    }

    static void openSessionParams(AiResponseSheet.SessionController host) {
        UiBottomSheet modal = UiBottomSheet.create(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSessionParamsTitle), null, 0.85f, 640)
                .setFixedHeight(false);
        modal.enableKeyboardInsets();

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);

        // 1. Reasoning / Thinking chips
        LinearLayout reasonSection = new LinearLayout(host.activity);
        reasonSection.setOrientation(LinearLayout.VERTICAL);
        reasonSection.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(12));

        TextView reasonLbl = new TextView(host.activity);
        reasonLbl.setText(Translator.get(Keys.AiReasoningLabel));
        reasonLbl.setTextColor(host.p.textPrimary);
        reasonLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        reasonLbl.setTypeface(host.mediumTf);
        AiSettingsSheet.applyRtlGravity(reasonLbl, host.rtl);
        reasonSection.addView(reasonLbl, UiSheetComponents.matchWrap());

        final String[] selectedReasoning = {host.sessionReasoningOverride};
        final String[] reasonVals = {
                null, AiModelEntry.REASONING_OFF, AiModelEntry.REASONING_LOW,
                AiModelEntry.REASONING_MEDIUM, AiModelEntry.REASONING_HIGH
        };
        final String[] reasonLabels = {
                Translator.get(Keys.AiReasoningAuto),
                Translator.get(Keys.AiReasoningOff),
                Translator.get(Keys.AiReasoningLow),
                Translator.get(Keys.AiReasoningMedium),
                Translator.get(Keys.AiReasoningHigh)
        };
        UiWrapFlowLayout reasonGroup = new UiWrapFlowLayout(host.activity, 7f, 7f, host.rtl);
        TextView[] reasonChips = new TextView[reasonVals.length];
        for (int i = 0; i < reasonVals.length; i++) {
            final String val = reasonVals[i];
            boolean sel = TextUtils.equals(selectedReasoning[0], val);
            TextView ch = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf, reasonLabels[i], sel);
            reasonChips[i] = ch;
            ch.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                selectedReasoning[0] = val;
                for (int k = 0; k < reasonVals.length; k++) {
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, reasonChips[k],
                            TextUtils.equals(selectedReasoning[0], reasonVals[k]));
                }
            });
            reasonGroup.addView(ch);
        }
        reasonSection.addView(reasonGroup, UiSheetComponents.topMarginLp(host.activity, 8));
        card.addView(reasonSection, UiSheetComponents.matchWrap());

        // 2. Temperature Apple-style slider (0 = Auto, 1..20 = 0.1..2.0) with inline decimal entry
        final String autoLbl = Translator.get(Keys.AiReasoningAuto);
        int initTempStep = host.sessionTemperatureOverride != null
                ? Math.max(1, Math.min(20, Math.round(host.sessionTemperatureOverride * 10f)))
                : 0;
        final int[] chosenTempStep = {initTempStep};
        UiSheetComponents.SliderRow tempRow = UiSheetComponents.addSliderRow(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiTemperatureLabel), null,
                0, 20, 1, initTempStep,
                v -> v <= 0 ? autoLbl : String.format(Locale.US, "%.1f", v / 10f),
                v -> v <= 0 ? "0" : String.format(Locale.US, "%.1f", v / 10f),
                AiResponseSubPages::parseTemperatureStepInput,
                true,
                "0.0 \u2013 2.0",
                (v, fromUser, finished) -> chosenTempStep[0] = v,
                true);

        // 3. Max Tokens Apple-style slider across clean stops (Auto, 512..32k) with inline token entry
        int initTokIdx = nearestMaxTokenStopIndex(host.sessionMaxTokensOverride);
        final int[] chosenTokIdx = {initTokIdx};
        UiSheetComponents.SliderRow tokRow = UiSheetComponents.addSliderRow(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiMaxTokensLabel), null,
                0, MAX_TOKEN_STOPS.length - 1, 1, initTokIdx,
                idx -> formatMaxTokensStop(idx, autoLbl),
                idx -> (idx <= 0 || idx >= MAX_TOKEN_STOPS.length) ? "0" : String.valueOf(MAX_TOKEN_STOPS[idx]),
                AiResponseSubPages::parseMaxTokensStopInput,
                false,
                "0 = " + autoLbl,
                (idx, fromUser, finished) -> chosenTokIdx[0] = idx,
                true);

        // 4. Collapsible System Prompt (tucked cleanly out of the way until tapped)
        card.addView(UiSheetComponents.createDivider(host.activity, host.p));
        LinearLayout sysHeader = new LinearLayout(host.activity);
        sysHeader.setOrientation(LinearLayout.HORIZONTAL);
        sysHeader.setGravity(Gravity.CENTER_VERTICAL);
        sysHeader.setMinimumHeight(host.dp(48));
        sysHeader.setPadding(host.dp(16), host.dp(10), host.dp(16), host.dp(10));
        sysHeader.setBackground(UiDesign.createRowRipple(host.p.ripple));

        TextView sysTitleTv = new TextView(host.activity);
        sysTitleTv.setText(Translator.get(Keys.AiActionSystemPromptLabel));
        sysTitleTv.setTextColor(host.p.textPrimary);
        sysTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        sysTitleTv.setTypeface(host.mediumTf);
        AiSettingsSheet.applyRtlGravity(sysTitleTv, host.rtl);
        sysHeader.addView(sysTitleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sysBadgeTv = new TextView(host.activity);
        sysBadgeTv.setText(host.customSystemPromptEdited ? "\u270E" : autoLbl);
        sysBadgeTv.setTextColor(host.customSystemPromptEdited ? host.p.tokens.accentText : host.p.textMuted);
        sysBadgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        sysBadgeTv.setTypeface(host.mediumTf);
        LinearLayout.LayoutParams sbLp = UiSheetComponents.wrapWrap();
        sbLp.setMarginEnd(host.dp(6));
        sysHeader.addView(sysBadgeTv, sbLp);

        ImageView sysChev = new ImageView(host.activity);
        sysChev.setImageDrawable(UiVectorIcons.chevronDown(host.p.textMuted));
        sysHeader.addView(sysChev, new LinearLayout.LayoutParams(host.dp(16), host.dp(16)));
        card.addView(sysHeader, UiSheetComponents.matchWrap());

        LinearLayout sysBodyWrap = new LinearLayout(host.activity);
        sysBodyWrap.setOrientation(LinearLayout.VERTICAL);
        sysBodyWrap.setPadding(host.dp(16), 0, host.dp(16), host.dp(14));
        sysBodyWrap.setVisibility(View.GONE);

        EditText sysEt = UiSheetComponents.createInput(
                host.activity, host.p, host.rtl, Translator.get(Keys.AiActionSystemPromptLabel));
        sysEt.setSingleLine(false);
        sysEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        sysEt.setText(host.activeSystemPrompt != null ? host.activeSystemPrompt : "");
        sysBodyWrap.addView(sysEt, UiSheetComponents.matchWrap());
        card.addView(sysBodyWrap, UiSheetComponents.matchWrap());

        boolean[] sysExpanded = {false};
        sysHeader.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            sysExpanded[0] = !sysExpanded[0];
            sysBodyWrap.setVisibility(sysExpanded[0] ? View.VISIBLE : View.GONE);
            sysChev.setImageDrawable(sysExpanded[0]
                    ? UiVectorIcons.chevronUp(host.p.textMuted)
                    : UiVectorIcons.chevronDown(host.p.textMuted));
        });

        modal.content.addView(card, UiSheetComponents.matchWrap());

        // Action row cleanly beneath card
        LinearLayout btnRow = new LinearLayout(host.activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView resetBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSessionParamsReset), UiSheetComponents.BUTTON_SECONDARY);
        resetBtn.setOnClickListener(v -> {
            selectedReasoning[0] = null;
            chosenTempStep[0] = 0;
            chosenTokIdx[0] = 0;
            tempRow.syncValue(0);
            tokRow.syncValue(0);
            host.sessionReasoningOverride = null;
            host.sessionTemperatureOverride = null;
            host.sessionMaxTokensOverride = null;
            host.activeSystemPrompt = host.spec.systemPrompt;
            host.customSystemPromptEdited = false;
            host.syncControlBar();
            modal.dismiss();
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rLp.setMarginEnd(host.dp(8));
        btnRow.addView(resetBtn, rLp);

        TextView applyBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);
        applyBtn.setOnClickListener(v -> {
            host.sessionReasoningOverride = selectedReasoning[0];
            host.sessionTemperatureOverride = chosenTempStep[0] <= 0 ? null : (chosenTempStep[0] / 10f);
            int tokVal = (chosenTokIdx[0] > 0 && chosenTokIdx[0] < MAX_TOKEN_STOPS.length)
                    ? MAX_TOKEN_STOPS[chosenTokIdx[0]] : 0;
            host.sessionMaxTokensOverride = tokVal > 0 ? tokVal : null;
            if (sysExpanded[0]) {
                String newSys = AiSettingsSheet.trimmedText(sysEt);
                if (!TextUtils.equals(newSys, host.activeSystemPrompt)) {
                    host.activeSystemPrompt = newSys;
                    host.customSystemPromptEdited = !TextUtils.equals(newSys, host.spec.systemPrompt);
                }
            }
            host.syncControlBar();
            modal.dismiss();
        });
        btnRow.addView(applyBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        modal.content.addView(btnRow, UiSheetComponents.topMarginLp(host.activity, 12));

        modal.present(host.p.light);
    }

    static int nearestMaxTokenStopIndex(Integer tokens) {
        if (tokens == null || tokens <= 0) return 0;
        int bestIdx = 1;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 1; i < MAX_TOKEN_STOPS.length; i++) {
            int diff = Math.abs(MAX_TOKEN_STOPS[i] - tokens);
            if (diff < bestDiff) {
                bestDiff = diff;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    static String formatMaxTokensStop(int index, String autoLabel) {
        if (index <= 0 || index >= MAX_TOKEN_STOPS.length) return autoLabel;
        int tok = MAX_TOKEN_STOPS[index];
        return tok >= 1024 ? ((tok / 1024) + "k") : String.valueOf(tok);
    }

    static Integer parseTemperatureStepInput(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String clean = raw.trim().replace(',', '.');
        try {
            float v = Float.parseFloat(clean);
            if (v <= 0f) return 0;
            return Math.max(1, Math.min(20, Math.round(v * 10f)));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static Integer parseMaxTokensStopInput(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String clean = raw.trim().toLowerCase(Locale.US).replace(",", "").replace(" ", "");
        try {
            int tokens;
            if (clean.endsWith("k")) {
                float k = Float.parseFloat(clean.substring(0, clean.length() - 1));
                tokens = Math.round(k * 1024f);
            } else {
                tokens = Integer.parseInt(clean);
            }
            return tokens <= 0 ? 0 : nearestMaxTokenStopIndex(tokens);
        } catch (NumberFormatException ignored) {
            return null;
        }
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

    static String extractNonceTag(String raw) {
        if (raw == null) return null;
        Matcher m = NONCE_TAG_PATTERN.matcher(raw);
        return m.find() ? m.group(1) : null;
    }

    /**
     * Extracts any auto-prepended chat history prefix ({@code Recent chat context:\n...\n\nTarget message:\n})
     * so {@link #openEditUserPrompt} can keep it out of the user's editor and seamlessly preserve it on Resend.
     */
    static String extractLeadingContextPrefix(String raw) {
        if (raw == null || !raw.startsWith(CTX_HEADER)) return "";
        int markerIdx = raw.indexOf(TARGET_MARKER);
        if (markerIdx > CTX_HEADER.length()) {
            return raw.substring(0, markerIdx + TARGET_MARKER.length());
        }
        return "";
    }

    /**
     * Extracts purely the quoted source message for compact turn previews (stripping both chat history
     * prefix and internal action-template boilerplate like "Summarize the following message:").
     */
    static String extractDisplayUserQuote(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String body = raw;
        String prefix = extractLeadingContextPrefix(raw);
        if (!prefix.isEmpty()) {
            body = raw.substring(prefix.length());
        }
        Matcher m = NONCE_CONTENT_PATTERN.matcher(body);
        if (m.find()) {
            String inner = m.group(2);
            if (inner != null && !inner.trim().isEmpty()) {
                return AiModelUtil.stripLeakedNonceTags(inner).trim();
            }
        }
        return AiModelUtil.stripLeakedNonceTags(body).trim();
    }

    /**
     * Strips auto-prepended chat context logs and XML nonce delimiters so UI surfaces display only
     * the clean human-readable message or prompt.
     */
    static String extractCleanUserPrompt(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String body = raw;
        String prefix = extractLeadingContextPrefix(raw);
        if (!prefix.isEmpty()) {
            body = raw.substring(prefix.length());
        }
        return AiModelUtil.stripLeakedNonceTags(body).trim();
    }

    static void openEditUserPrompt(AiResponseSheet.SessionController host, int turnIndex) {
        if (turnIndex < 0 || turnIndex >= host.history.size()) return;
        AiMessage orig = host.history.get(turnIndex);
        if (!AiMessage.ROLE_USER.equals(orig.role)) return;

        UiBottomSheet modal = UiBottomSheet.create(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiEditPromptTitle), null, 0.80f, 560)
                .setFixedHeight(false);
        modal.enableKeyboardInsets();

        final String leadingCtxPrefix = extractLeadingContextPrefix(orig.text);
        final String origTag = extractNonceTag(
                leadingCtxPrefix.isEmpty() ? orig.text : orig.text.substring(leadingCtxPrefix.length()));
        final String cleanDisplay = extractCleanUserPrompt(orig.text);

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.setPadding(host.dp(14), host.dp(14), host.dp(14), host.dp(14));

        EditText editEt = UiSheetComponents.createInput(
                host.activity, host.p, host.rtl, Translator.get(Keys.AiFollowUpHint));
        editEt.setSingleLine(false);
        editEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editEt.setMinLines(3);
        editEt.setMaxLines(9);
        editEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        editEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        editEt.setText(cleanDisplay);
        editEt.setSelection(cleanDisplay.length());
        card.addView(editEt, UiSheetComponents.matchWrap());

        if (!leadingCtxPrefix.isEmpty() && host.selectedContextCount > 0) {
            TextView ctxNote = new TextView(host.activity);
            ctxNote.setText(Translator.get(Keys.AiContextChipRecent, host.selectedContextCount));
            ctxNote.setTextColor(host.p.textMuted);
            ctxNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            ctxNote.setTypeface(host.mediumTf);
            AiSettingsSheet.applyRtlGravity(ctxNote, host.rtl);
            card.addView(ctxNote, UiSheetComponents.topMarginLp(host.activity, 8));
        }

        modal.content.addView(card, UiSheetComponents.matchWrap());

        TextView resendBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiEditResend), UiSheetComponents.BUTTON_PRIMARY);
        resendBtn.setOnClickListener(v -> {
            String updated = AiSettingsSheet.trimmedText(editEt);
            if (updated.isEmpty()) return;
            String bodyPayload = (origTag != null && host.resolveEffectiveSystemPrompt().contains("<" + origTag + ">"))
                    ? AiModelUtil.wrapWithTag(origTag, updated)
                    : updated;
            String fullPayload = leadingCtxPrefix.isEmpty() ? bodyPayload : (leadingCtxPrefix + bodyPayload);
            modal.dismiss();
            host.cancelActiveStream();
            host.truncateHistoryFrom(turnIndex);
            host.history.add(orig.hasImage()
                    ? AiMessage.userWithImage(fullPayload, orig.imageBase64, orig.imageMimeType)
                    : AiMessage.user(fullPayload));
            host.renderExistingTurns();
            host.streamForCurrentHistory();
        });
        modal.content.addView(resendBtn, UiSheetComponents.topMarginLp(host.activity, 12));

        modal.present(host.p.light);
    }

    static void openProfilePicker(AiResponseSheet.SessionController host) {
        AiModelRef currentRef = host.activeModel != null ? host.activeModel.toRef() : null;
        boolean localOnly = AiResponseSheet.isDialogLocalOnly(host.spec.account, host.spec.dialogId);
        AiModelPickerPage.push(
                host.activity, host.sheet, host.p, host.mediumTf, host.rtl,
                Translator.get(Keys.AiPickModelTitle),
                currentRef, null, true, localOnly, picked -> {
                    if (!host.applyPickedModel(picked)) return;
                    if (!host.sessionStarted) return;
                    boolean modelChanged = currentRef == null || !picked.equals(currentRef);
                    boolean pendingUserTurn = !host.streaming && !host.history.isEmpty()
                            && AiMessage.ROLE_USER.equals(host.history.get(host.history.size() - 1).role);
                    if (modelChanged || pendingUserTurn) {
                        host.regenerateAfterControlChange();
                    }
                });
    }

    static void openToolOutput(
            AiResponseSheet.SessionController host, String toolName, String output) {
        UiBottomSheet modal = UiBottomSheet.create(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiToolOutputTitle), null, 0.80f, 560)
                .setFixedHeight(false);
        modal.content.addView(buildReadOnlyDetailCard(host, toolName, output), UiSheetComponents.matchWrap());
        modal.present(host.p.light);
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
