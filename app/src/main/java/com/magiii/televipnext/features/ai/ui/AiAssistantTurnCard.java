package com.magiii.televipnext.features.ai.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiToolStepEvent;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;

/**
 * Package-internal streaming &amp; completed assistant turn card rendered inside
 * {@link AiResponseSheet}.
 */
final class AiAssistantTurnCard {

    private final AiResponseSheet.SessionController host;
    final int assistantIndex;
    final LinearLayout root;
    final TextView statusTv;
    final UiWrapFlowLayout toolStepsGroup;
    final Map<String, TextView> toolStepViews = new LinkedHashMap<>();
    final TextView thinkingToggleTv;
    final TextView thinkingBodyTv;
    final TextView streamingBodyTv;
    final LinearLayout segmentsContainer;
    final LinearLayout citationsSection;
    final UiWrapFlowLayout citationsGroup;
    final TextView metaTv;
    final UiWrapFlowLayout actionsRow;

    String currentText = "";
    String currentThinking = "";
    boolean thinkingExpanded = false;
    boolean userToggledThinking = false;
    boolean autoCollapsedThinking = false;
    long thinkingStartMs = 0L;
    long thinkingEndMs = 0L;
    boolean finished = false;
    Throwable lastError = null;

    AiAssistantTurnCard(AiResponseSheet.SessionController host, int assistantIndex) {
        this.host = host;
        this.assistantIndex = assistantIndex;

        root = UiSheetComponents.createCard(host.activity, host.p);
        root.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(12));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = host.dp(10);
        root.setLayoutParams(rlp);

        // Live status label (Thinking... / Generating...)
        statusTv = new TextView(host.activity);
        statusTv.setText(Translator.get(Keys.AiThinking));
        statusTv.setTextColor(host.p.tokens.accentText);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusTv.setTypeface(host.mediumTf);
        statusTv.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        root.addView(statusTv, UiSheetComponents.matchWrap());

        // Live Tool / MCP execution step pills
        toolStepsGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        toolStepsGroup.setVisibility(View.GONE);
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = host.dp(6);
        root.addView(toolStepsGroup, tslp);

        // Collapsible reasoning accordion ("Thinking... 3.2s" -> auto-collapses to "Thought for 3.2s ▾")
        thinkingToggleTv = new TextView(host.activity);
        thinkingToggleTv.setTextColor(host.p.textMuted);
        thinkingToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        thinkingToggleTv.setTypeface(host.mediumTf);
        thinkingToggleTv.setGravity(Gravity.CENTER_VERTICAL | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        thinkingToggleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        thinkingToggleTv.setMinimumHeight(host.dp(40));
        thinkingToggleTv.setPadding(host.dp(8), host.dp(8), host.dp(8), host.dp(8));
        thinkingToggleTv.setBackground(UiDesign.createPillRippleOverlay(host.p.ripple, host.dp(10)));
        UiDesign.attachPressScale(thinkingToggleTv);
        thinkingToggleTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttlp.topMargin = host.dp(4);
        root.addView(thinkingToggleTv, ttlp);

        thinkingBodyTv = new TextView(host.activity);
        thinkingBodyTv.setTextColor(host.p.textSecondary);
        thinkingBodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        thinkingBodyTv.setTypeface(Typeface.MONOSPACE);
        thinkingBodyTv.setTextIsSelectable(true);
        thinkingBodyTv.setLineSpacing(host.dp(2), 1f);
        thinkingBodyTv.setPadding(host.dp(10), host.dp(8), host.dp(10), host.dp(8));
        thinkingBodyTv.setBackground(UiDesign.createInsetSurfaceDrawable(host.p, host.dp(10)));
        thinkingBodyTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tblp.topMargin = host.dp(6);
        root.addView(thinkingBodyTv, tblp);

        thinkingToggleTv.setOnClickListener(v -> {
            userToggledThinking = true;
            thinkingExpanded = !thinkingExpanded;
            thinkingBodyTv.setVisibility(thinkingExpanded ? View.VISIBLE : View.GONE);
            updateThinkingToggleLabel();
        });

        // Fast single-TextView streaming body (zero view churn while tokens stream in)
        streamingBodyTv = createProseTextView();
        streamingBodyTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = host.dp(6);
        root.addView(streamingBodyTv, blp);

        // Segmented body for completed replies containing copyable code-block cards
        segmentsContainer = new LinearLayout(host.activity);
        segmentsContainer.setOrientation(LinearLayout.VERTICAL);
        segmentsContainer.setVisibility(View.GONE);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = host.dp(6);
        root.addView(segmentsContainer, sclp);

        // Clickable [#msgId] citations section
        citationsSection = new LinearLayout(host.activity);
        citationsSection.setOrientation(LinearLayout.VERTICAL);
        citationsSection.setVisibility(View.GONE);
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cslp.topMargin = host.dp(10);
        TextView citHeader = new TextView(host.activity);
        citHeader.setText(Translator.get(Keys.AiCitationsLabel));
        citHeader.setTextColor(host.p.textMuted);
        citHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        citHeader.setTypeface(host.mediumTf);
        citHeader.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        citHeader.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        citationsSection.addView(citHeader, UiSheetComponents.matchWrap());

        citationsGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        LinearLayout.LayoutParams cglp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cglp.topMargin = host.dp(6);
        citationsSection.addView(citationsGroup, cglp);
        root.addView(citationsSection, cslp);

        // Meta info footer (model · latency · tokens)
        metaTv = new TextView(host.activity);
        metaTv.setTextColor(host.p.textMuted);
        metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        metaTv.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        metaTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        metaTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = host.dp(8);
        root.addView(metaTv, mlp);

        // Wrap-aware action buttons row (Copy / Insert / Quote / Retry / Switch Model / Error Recovery)
        actionsRow = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        actionsRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = host.dp(10);
        root.addView(actionsRow, alp);
    }

    private TextView createProseTextView() {
        TextView tv = new TextView(host.activity);
        tv.setTextColor(host.p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setLineSpacing(host.dp(3), 1f);
        tv.setTextIsSelectable(true);
        tv.setMovementMethod(new AiResponseSheet.SelectableLinkMovementMethod());
        tv.setHighlightColor(host.p.accentSoft);
        return tv;
    }

    void upsertToolStep(AiToolStepEvent step) {
        toolStepsGroup.setVisibility(View.VISIBLE);
        String prefix;
        if (step.status == AiToolStepEvent.Status.DONE) {
            prefix = "\u2713 ";
        } else if (step.status == AiToolStepEvent.Status.ERROR) {
            prefix = "\u2715 ";
        } else {
            prefix = "\u23F3 ";
        }
        String label = prefix + step.toolName
                + (!TextUtils.isEmpty(step.summary) ? (": " + step.summary) : "");

        TextView pill = toolStepViews.get(step.stepId);
        if (pill == null) {
            pill = host.createPillChip(label, step.status != AiToolStepEvent.Status.ERROR);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            toolStepViews.put(step.stepId, pill);
            toolStepsGroup.addView(pill);
        } else {
            pill.setText(label);
            host.stylePillChip(pill, step.status == AiToolStepEvent.Status.DONE);
        }
        if (step.status == AiToolStepEvent.Status.ERROR) {
            pill.setTextColor(host.errorColor);
        }
        if (step.status == AiToolStepEvent.Status.RUNNING) {
            statusTv.setText(String.format(Locale.US, Translator.get(Keys.AiToolRunning), step.toolName));
        }
        if (!TextUtils.isEmpty(step.outputText)) {
            final String outTitle = step.toolName;
            final String outBody = step.outputText;
            pill.setOnClickListener(v -> AiResponseSubPages.openToolOutput(host, outTitle, outBody));
        }
    }

    void updateLiveElapsed(double sec) {
        if (finished) return;
        if (!currentThinking.isEmpty() && TextUtils.isEmpty(currentText)) {
            statusTv.setText(String.format(Locale.US, Translator.get(Keys.AiThinkingElapsed), sec));
            updateThinkingToggleLabel();
        } else {
            String base = TextUtils.isEmpty(currentText)
                    ? Translator.get(Keys.AiThinking)
                    : Translator.get(Keys.AiStreaming);
            statusTv.setText(String.format(Locale.US, "%s (%.1fs)", base, sec));
        }
    }

    void renderStreaming(String text, String thinking) {
        if (finished) return;
        currentText = AiModelUtil.stripLeakedNonceTags(text != null ? text : "");
        currentThinking = AiModelUtil.stripLeakedNonceTags(thinking != null ? thinking : "");
        if (!currentThinking.isEmpty()) {
            if (thinkingStartMs == 0L) thinkingStartMs = System.currentTimeMillis();
            thinkingToggleTv.setVisibility(View.VISIBLE);
            thinkingBodyTv.setText(currentThinking);
            if (currentText.isEmpty() && !userToggledThinking && !thinkingExpanded) {
                thinkingExpanded = true;
                thinkingBodyTv.setVisibility(View.VISIBLE);
            }
            updateThinkingToggleLabel();
        }
        if (!currentText.isEmpty()) {
            // Auto-collapse reasoning drawer the moment main answer text starts arriving
            if (!currentThinking.isEmpty() && thinkingEndMs == 0L) {
                thinkingEndMs = System.currentTimeMillis();
                if (!userToggledThinking && !autoCollapsedThinking) {
                    autoCollapsedThinking = true;
                    thinkingExpanded = false;
                    thinkingBodyTv.setVisibility(View.GONE);
                }
                updateThinkingToggleLabel();
            }
            segmentsContainer.setVisibility(View.GONE);
            streamingBodyTv.setVisibility(View.VISIBLE);
            streamingBodyTv.setText(AiMarkdownFormatter.format(
                    currentText, host.p,
                    host.spec.onCitationClick != null ? host::handleCitationTap : null,
                    host.density));
        }
    }

    void renderComplete(String text, String thinking, AiResponse resp) {
        finished = true;
        lastError = null;
        currentText = AiModelUtil.stripLeakedNonceTags(text != null ? text : "");
        currentThinking = AiModelUtil.stripLeakedNonceTags(thinking != null ? thinking : "");
        statusTv.setVisibility(View.GONE);

        if (!currentThinking.isEmpty()) {
            if (thinkingStartMs == 0L) thinkingStartMs = System.currentTimeMillis();
            if (thinkingEndMs == 0L) thinkingEndMs = System.currentTimeMillis();
            if (!userToggledThinking) {
                thinkingExpanded = false;
                thinkingBodyTv.setVisibility(View.GONE);
            }
            thinkingToggleTv.setVisibility(View.VISIBLE);
            thinkingBodyTv.setText(currentThinking);
            updateThinkingToggleLabel();
        }

        renderFormattedBody(currentText);
        populateCitationChips(currentText);

        if (resp != null) {
            double sec = resp.latencyMs / 1000.0;
            int totalTok = resp.promptTokens + resp.completionTokens;
            String meta = totalTok > 0
                    ? String.format(Locale.US, Translator.get(Keys.AiMetaTokens), resp.model, sec, totalTok)
                    : String.format(Locale.US, Translator.get(Keys.AiMetaLatency), resp.model, sec);
            if (resp.usedFallback) {
                meta = meta + " \u00B7 " + Translator.get(Keys.AiFallbackTag);
            }
            metaTv.setText(meta);
            metaTv.setVisibility(View.VISIBLE);
        }

        populateActions(true);
    }

    void setCompletedStatic(String text) {
        finished = true;
        lastError = null;
        currentText = AiModelUtil.stripLeakedNonceTags(text != null ? text : "");
        statusTv.setVisibility(View.GONE);
        renderFormattedBody(currentText);
        populateCitationChips(currentText);
        populateActions(true);
    }

    void renderStopped(String partialText, String partialThink) {
        finished = true;
        lastError = null;
        currentText = AiModelUtil.stripLeakedNonceTags(partialText != null ? partialText : "");
        currentThinking = AiModelUtil.stripLeakedNonceTags(partialThink != null ? partialThink : "");
        statusTv.setVisibility(View.VISIBLE);
        statusTv.setTextColor(host.p.textMuted);
        statusTv.setText(Translator.get(Keys.AiStopped));

        if (!currentThinking.isEmpty()) {
            if (thinkingStartMs == 0L) thinkingStartMs = System.currentTimeMillis();
            if (thinkingEndMs == 0L) thinkingEndMs = System.currentTimeMillis();
            if (!userToggledThinking) {
                thinkingExpanded = false;
                thinkingBodyTv.setVisibility(View.GONE);
            }
            thinkingToggleTv.setVisibility(View.VISIBLE);
            thinkingBodyTv.setText(currentThinking);
            updateThinkingToggleLabel();
        }

        boolean hasText = !currentText.trim().isEmpty();
        if (hasText) {
            renderFormattedBody(currentText);
            populateCitationChips(currentText);
        } else {
            streamingBodyTv.setVisibility(View.GONE);
            segmentsContainer.setVisibility(View.GONE);
        }
        populateActions(hasText);
    }

    void renderError(String partialText, Throwable error) {
        finished = true;
        lastError = error;
        currentText = AiModelUtil.stripLeakedNonceTags(partialText != null ? partialText : "");
        String errorMsg = error != null && error.getMessage() != null
                ? error.getMessage() : "Unknown error";
        statusTv.setVisibility(View.VISIBLE);
        statusTv.setTextColor(host.errorColor);
        statusTv.setText(String.format(Locale.US, Translator.get(Keys.AiErrorPrefix), errorMsg));
        if (!currentText.isEmpty()) {
            renderFormattedBody(currentText);
        }
        populateActions(false);
    }

    private void renderFormattedBody(String markdown) {
        List<AiMarkdownFormatter.Segment> segs = AiMarkdownFormatter.splitSegments(markdown);
        boolean hasCodeBlock = false;
        for (AiMarkdownFormatter.Segment s : segs) {
            if (s.isCode) {
                hasCodeBlock = true;
                break;
            }
        }
        IntConsumer citCb = host.spec.onCitationClick != null ? host::handleCitationTap : null;
        if (!hasCodeBlock) {
            segmentsContainer.setVisibility(View.GONE);
            streamingBodyTv.setVisibility(View.VISIBLE);
            streamingBodyTv.setText(AiMarkdownFormatter.format(markdown, host.p, citCb, host.density));
            return;
        }

        streamingBodyTv.setVisibility(View.GONE);
        segmentsContainer.removeAllViews();
        segmentsContainer.setVisibility(View.VISIBLE);

        for (int i = 0; i < segs.size(); i++) {
            AiMarkdownFormatter.Segment seg = segs.get(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = host.dp(8);
            if (seg.isCode) {
                segmentsContainer.addView(buildCodeBlockCard(seg.language, seg.code), lp);
            } else {
                TextView tv = createProseTextView();
                tv.setText(AiMarkdownFormatter.formatBlocks(seg.proseBlocks, host.p, citCb, host.density));
                segmentsContainer.addView(tv, lp);
            }
        }
    }

    private View buildCodeBlockCard(String language, String code) {
        LinearLayout box = new LinearLayout(host.activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiDesign.createInsetSurfaceDrawable(host.p, host.dp(10)));

        // Header bar: [lang]  ....  [Copy]
        LinearLayout hdr = new LinearLayout(host.activity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(host.dp(12), host.dp(4), host.dp(8), host.dp(4));

        TextView langTv = new TextView(host.activity);
        langTv.setText(!TextUtils.isEmpty(language) ? language : "code");
        langTv.setTextColor(host.p.textMuted);
        langTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        langTv.setTypeface(host.mediumTf);
        langTv.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        langTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        hdr.addView(langTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        float copyR = host.dp(10);
        TextView copyCodeBtn = new TextView(host.activity);
        copyCodeBtn.setText(Translator.get(Keys.AiCopy));
        copyCodeBtn.setTextColor(host.p.tokens.accentText);
        copyCodeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        copyCodeBtn.setTypeface(host.mediumTf);
        copyCodeBtn.setGravity(Gravity.CENTER);
        copyCodeBtn.setMinimumHeight(host.dp(40));
        copyCodeBtn.setMinimumWidth(host.dp(48));
        copyCodeBtn.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(8));
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(host.p.accentSoft);
        cBg.setCornerRadius(copyR);
        copyCodeBtn.setBackground(cBg);
        copyCodeBtn.setForeground(UiDesign.createPillRippleOverlay(host.p.ripple, copyR));
        UiDesign.attachPressScale(copyCodeBtn);
        copyCodeBtn.setOnClickListener(v -> host.copyToClipboard(code));
        hdr.addView(copyCodeBtn);
        box.addView(hdr, UiSheetComponents.matchWrap());

        View divider = new View(host.activity);
        divider.setBackgroundColor(host.p.divider);
        box.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, host.dp(0.75f))));

        HorizontalScrollView hsv = new HorizontalScrollView(host.activity);
        hsv.setHorizontalScrollBarEnabled(false);
        TextView codeTv = new TextView(host.activity);
        codeTv.setText(code);
        codeTv.setTextColor(host.p.textPrimary);
        codeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        codeTv.setTypeface(Typeface.MONOSPACE);
        codeTv.setLineSpacing(host.dp(2), 1f);
        codeTv.setTextIsSelectable(true);
        codeTv.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(10));
        hsv.addView(codeTv);
        box.addView(hsv, UiSheetComponents.matchWrap());
        return box;
    }

    private void updateThinkingToggleLabel() {
        String arrow = thinkingExpanded ? " \u25B4" : " \u25BE";
        if (thinkingStartMs > 0L) {
            long endRef = thinkingEndMs > 0L ? thinkingEndMs : System.currentTimeMillis();
            double sec = Math.max(0.1, (endRef - thinkingStartMs) / 1000.0);
            String base = (thinkingEndMs == 0L && !finished)
                    ? String.format(Locale.US, Translator.get(Keys.AiThinkingElapsed), sec)
                    : String.format(Locale.US, Translator.get(Keys.AiThoughtForSec), sec);
            thinkingToggleTv.setText(base + arrow);
        } else {
            thinkingToggleTv.setText(
                    String.format(Locale.US, Translator.get(Keys.AiThoughtProcess), currentThinking.length()) + arrow);
        }
    }

    private void populateCitationChips(String text) {
        if (host.spec.onCitationClick == null) return;
        List<Integer> ids = AiMarkdownFormatter.extractCitationIds(text);
        if (ids.isEmpty()) {
            citationsSection.setVisibility(View.GONE);
            return;
        }
        citationsGroup.removeAllViews();
        int cap = Math.min(ids.size(), 16);
        for (int i = 0; i < cap; i++) {
            final int msgId = ids.get(i);
            TextView chip = host.createPillChip("#" + msgId, true);
            chip.setOnClickListener(v -> host.handleCitationTap(msgId));
            citationsGroup.addView(chip);
        }
        citationsSection.setVisibility(View.VISIBLE);
    }

    private void populateActions(boolean hasSuccessText) {
        actionsRow.removeAllViews();
        actionsRow.setVisibility(View.VISIBLE);

        if (hasSuccessText && !TextUtils.isEmpty(currentText)) {
            actionsRow.addView(createActionButton(Translator.get(Keys.AiCopy), false,
                    () -> host.copyToClipboard(currentText)));

            if (host.spec.onInsertToComposer != null) {
                actionsRow.addView(createActionButton(Translator.get(Keys.AiInsertComposer), true, () -> {
                    host.sheet.dismiss();
                    host.spec.onInsertToComposer.accept(currentText);
                }));
            }

            if (host.spec.onInsertAsQuote != null) {
                actionsRow.addView(createActionButton(Translator.get(Keys.AiInsertQuote), false, () -> {
                    host.sheet.dismiss();
                    host.spec.onInsertAsQuote.accept(currentText);
                }));
            }

            actionsRow.addView(createActionButton(Translator.get(Keys.AiRetry), false,
                    () -> host.retryFromTurn(assistantIndex)));

            actionsRow.addView(createActionButton(Translator.get(Keys.AiTryAnotherModel), false,
                    () -> host.switchModelAndRetryTurn(assistantIndex)));
            return;
        }

        // Interactive Error Recovery actions
        if (lastError instanceof AiHttpClient.HttpStatusException) {
            AiHttpClient.HttpStatusException hse = (AiHttpClient.HttpStatusException) lastError;
            if (hse.isAuthError()) {
                String provId = !hse.providerId.isEmpty()
                        ? hse.providerId
                        : (host.activeModel != null ? host.activeModel.getProviderId() : "");
                actionsRow.addView(createActionButton(Translator.get(Keys.AiFixProvider), true, () ->
                        AiPlatformSheet.openProviderDirect(host.activity, host.p, provId, () -> {
                            if (host.dismissed.get() || host.activity.isFinishing() || host.activity.isDestroyed()) return;
                            if (host.activeModel != null) {
                                AiResolvedModel refreshed = AiConfig.resolveModel(host.activeModel.toRef());
                                if (refreshed != null && refreshed.isReady()) {
                                    host.activeModel = refreshed;
                                    host.refreshProfileChip();
                                }
                            }
                        })));
            } else if (hse.isContextLengthError()) {
                actionsRow.addView(createActionButton(Translator.get(Keys.AiTrimAndRetry), true,
                        () -> host.trimContextAndRetryTurn(assistantIndex)));
            }
        }

        actionsRow.addView(createActionButton(Translator.get(Keys.AiTryAnotherModel), false,
                () -> host.switchModelAndRetryTurn(assistantIndex)));
        actionsRow.addView(createActionButton(Translator.get(Keys.AiRetry), false,
                () -> host.retryFromTurn(assistantIndex)));
    }

    private TextView createActionButton(String label, boolean primary, Runnable onClick) {
        float r = host.dp(12);
        TextView btn = new TextView(host.activity);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(host.mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(host.dp(40));
        btn.setPadding(host.dp(14), host.dp(8), host.dp(14), host.dp(8));
        if (primary) {
            btn.setBackground(UiDesign.createPrimaryButtonDrawable(host.p, r));
            btn.setTextColor(host.p.tokens.onAccentText);
            btn.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(host.p.tokens.onAccentText, 46), r));
        } else {
            btn.setBackground(UiDesign.createPillDrawable(host.p, r));
            btn.setTextColor(host.p.textPrimary);
            btn.setForeground(UiDesign.createPillRippleOverlay(host.p.ripple, r));
        }
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }
}
