package com.magiii.televipnext.features.ai.ui;

import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiModelUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Package-internal sub-pages pushed onto {@link AiResponseSheet}'s bottom sheet stack:
 * dynamic context selector, attached context preview/removal, session parameters (including
 * reasoning mode), clean user prompt editor, model/profile picker, and tool output viewer.
 */
final class AiResponseSubPages {

    private static final Pattern NONCE_TAG_PATTERN = Pattern.compile("<((?:msg_data_|data-)[0-9a-fA-F]{6,})>");

    private AiResponseSubPages() {}

    static void openContextSelector(AiResponseSheet.SessionController host) {
        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiIncludeRecentContext), null);
        if (page == null) return;

        int padH = host.dp(16);
        AiResponseSheet.ContextConfig cfg = host.spec.contextConfig;

        if (cfg != null) {
            LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
            card.setPadding(padH, host.dp(14), padH, host.dp(16));

            TextView desc = new TextView(host.activity);
            desc.setText(Translator.get(Keys.AiIncludeRecentContextDesc));
            desc.setTextColor(host.p.textSecondary);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            AiSettingsSheet.applyRtlGravity(desc, host.rtl);
            card.addView(desc, UiSheetComponents.matchWrap());

            final int[] chosenCount = {host.selectedContextCount};
            final long[] chosenSender = {host.selectedContextSenderId};

            int[] counts = {0, 10, 20, 40};
            UiWrapFlowLayout countGroup = new UiWrapFlowLayout(host.activity, 7f, 7f, host.rtl);
            List<TextView> countChips = new ArrayList<>(counts.length);
            TextView customChip = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf, Translator.get(Keys.AiContextCustomCount), false);

            final TextView[] senderAllRef = new TextView[1];
            final TextView[] senderOnlyRef = new TextView[1];
            final LinearLayout[] senderSectionRef = new LinearLayout[1];

            Runnable syncUi = () -> {
                boolean matchedPreset = false;
                for (int i = 0; i < counts.length; i++) {
                    boolean sel = counts[i] == chosenCount[0];
                    if (sel) matchedPreset = true;
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, countChips.get(i), sel);
                }
                boolean customSel = chosenCount[0] > 0 && !matchedPreset;
                customChip.setText(customSel
                        ? Translator.get(Keys.AiContextCustomCountValue, chosenCount[0])
                        : Translator.get(Keys.AiContextCustomCount));
                UiSheetComponents.styleSelectChip(host.activity, host.p, host.mediumTf, customChip, customSel);
                if (senderSectionRef[0] != null) {
                    senderSectionRef[0].setVisibility(chosenCount[0] > 0 ? View.VISIBLE : View.GONE);
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, senderAllRef[0], chosenSender[0] == 0L);
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, senderOnlyRef[0], chosenSender[0] != 0L);
                }
            };

            for (int n : counts) {
                TextView ch = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf,
                        n == 0 ? Translator.get(Keys.CopyAttrOff) : String.valueOf(n), false);
                ch.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    chosenCount[0] = n;
                    if (n == 0) chosenSender[0] = 0L;
                    syncUi.run();
                });
                countChips.add(ch);
                countGroup.addView(ch);
            }
            customChip.setOnClickListener(v -> AiSettingsSheet.promptCustomMessageCount(
                    host.activity,
                    chosenCount[0] > 0 ? chosenCount[0] : 20,
                    val -> {
                        chosenCount[0] = val;
                        syncUi.run();
                    }));
            countGroup.addView(customChip);
            card.addView(countGroup, UiSheetComponents.topMarginLp(host.activity, 10));

            if (cfg.messageSenderId != 0L) {
                LinearLayout senderSec = new LinearLayout(host.activity);
                senderSec.setOrientation(LinearLayout.VERTICAL);
                senderSectionRef[0] = senderSec;

                UiWrapFlowLayout senderGroup = new UiWrapFlowLayout(host.activity, 7f, 7f, host.rtl);
                senderAllRef[0] = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf, Translator.get(Keys.AiContextFilterAll), true);
                senderAllRef[0].setOnClickListener(v -> {
                    chosenSender[0] = 0L;
                    syncUi.run();
                });
                senderOnlyRef[0] = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf, Translator.get(Keys.AiContextFilterSender), false);
                senderOnlyRef[0].setOnClickListener(v -> {
                    chosenSender[0] = cfg.messageSenderId;
                    syncUi.run();
                });
                senderGroup.addView(senderAllRef[0]);
                senderGroup.addView(senderOnlyRef[0]);
                senderSec.addView(senderGroup, UiSheetComponents.topMarginLp(host.activity, 10));
                card.addView(senderSec, UiSheetComponents.matchWrap());
            }

            syncUi.run();

            TextView applyBtn = UiSheetComponents.createActionButton(
                    host.activity, host.p, host.mediumTf,
                    Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
            applyBtn.setOnClickListener(v -> {
                host.sheet.popPage();
                host.applyDynamicContextSelection(chosenCount[0], chosenSender[0]);
            });
            card.addView(applyBtn, UiSheetComponents.topMarginLp(host.activity, 14));
            page.addView(card, UiSheetComponents.matchWrap());
        }

        // Also show any existing attachments (e.g., Photo attached or loaded recent transcript)
        for (AiResponseSheet.ContextAttachment att : host.activeContextChips) {
            LinearLayout attCard = buildReadOnlyDetailCard(host, att.label, att.previewText);
            page.addView(attCard, UiSheetComponents.topMarginLp(host.activity, 10));
        }
    }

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

        // 1. Reasoning / Thinking chips unified right inside Session Parameters
        AiSettingsSheet.addFieldLabel(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiReasoningLabel), 0, 0);
        String[] modes = {
                null,
                AiModelEntry.REASONING_OFF,
                AiModelEntry.REASONING_LOW,
                AiModelEntry.REASONING_MEDIUM,
                AiModelEntry.REASONING_HIGH
        };
        final String[] selectedReasoning = {host.sessionReasoningOverride};
        UiWrapFlowLayout reasonGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        List<TextView> reasonChips = new ArrayList<>(modes.length);
        for (String mode : modes) {
            boolean active = (mode == null && selectedReasoning[0] == null)
                    || (mode != null && mode.equals(selectedReasoning[0]));
            TextView ch = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf,
                    AiSettingsSheet.localizeReasoningMode(mode), active);
            reasonChips.add(ch);
            ch.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                selectedReasoning[0] = mode;
                for (int i = 0; i < modes.length; i++) {
                    boolean sel = (modes[i] == null && mode == null)
                            || (modes[i] != null && modes[i].equals(mode));
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, reasonChips.get(i), sel);
                }
            });
            reasonGroup.addView(ch);
        }
        card.addView(reasonGroup, UiSheetComponents.topMarginLp(host.activity, 2));

        String autoHint = Translator.get(Keys.AiReasoningAuto);
        EditText tempEt = AiSettingsSheet.addLabeledField(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiTemperatureLabel),
                host.sessionTemperatureOverride != null ? String.valueOf(host.sessionTemperatureOverride) : "",
                autoHint,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 0, host.dp(12));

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
            host.customSystemPromptEdited = false;
            host.syncControlBar();
            host.sheet.popPage();
        });
        LinearLayout.LayoutParams rLp = UiSheetComponents.wrapWrap();
        rLp.setMarginEnd(host.dp(8));
        btnRow.addView(resetBtn, rLp);

        TextView applyBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);
        applyBtn.setOnClickListener(v -> {
            host.sessionReasoningOverride = selectedReasoning[0];
            String ts = AiSettingsSheet.trimmedText(tempEt);
            host.sessionTemperatureOverride = ts.isEmpty() ? null : normalizeSessionTemperature(ts);
            String ms = AiSettingsSheet.trimmedText(maxEt);
            host.sessionMaxTokensOverride = ms.isEmpty() ? null : normalizeSessionMaxTokens(ms);
            String newSys = AiSettingsSheet.trimmedText(sysEt);
            if (!TextUtils.equals(newSys, host.activeSystemPrompt)) {
                host.activeSystemPrompt = newSys;
                host.customSystemPromptEdited = !TextUtils.equals(newSys, host.spec.systemPrompt);
            }
            host.syncControlBar();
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

    static String extractNonceTag(String raw) {
        if (raw == null) return null;
        Matcher m = NONCE_TAG_PATTERN.matcher(raw);
        return m.find() ? m.group(1) : null;
    }

    static void openEditUserPrompt(AiResponseSheet.SessionController host, int turnIndex) {
        if (turnIndex < 0 || turnIndex >= host.history.size()) return;
        AiMessage orig = host.history.get(turnIndex);
        if (!AiMessage.ROLE_USER.equals(orig.role)) return;

        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiEditPromptTitle), null);
        if (page == null) return;

        final String origTag = extractNonceTag(orig.text);
        String cleanDisplay = AiModelUtil.stripLeakedNonceTags(orig.text != null ? orig.text : "").trim();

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
        editEt.setText(cleanDisplay);
        card.addView(editEt, UiSheetComponents.matchWrap());

        TextView resendBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiEditResend), UiSheetComponents.BUTTON_PRIMARY);
        resendBtn.setOnClickListener(v -> {
            String updated = AiSettingsSheet.trimmedText(editEt);
            if (updated.isEmpty()) return;
            String payload = (origTag != null && host.resolveEffectiveSystemPrompt().contains("<" + origTag + ">"))
                    ? AiModelUtil.wrapWithTag(origTag, updated)
                    : updated;
            host.sheet.popPage();
            host.cancelActiveStream();
            host.truncateHistoryFrom(turnIndex);
            host.history.add(orig.hasImage()
                    ? AiMessage.userWithImage(payload, orig.imageBase64, orig.imageMimeType)
                    : AiMessage.user(payload));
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
