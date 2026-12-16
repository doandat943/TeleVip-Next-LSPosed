package com.magiii.televipnext.features.ai.ui;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiToolStepEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Package-internal streaming &amp; completed assistant turn card rendered inside
 * {@link AiResponseSheet}. Renders prose, fenced code blocks, and GFM tables incrementally
 * into one unified segment stack so streaming completes with zero layout jump.
 */
final class AiAssistantTurnCard {

    static final class TurnMeta {
        final String thinking;
        final long thinkingDurationMs;
        final List<AiToolStepEvent> toolSteps;
        final String metaText;
        final boolean stopped;

        TurnMeta(
                String thinking,
                long thinkingDurationMs,
                List<AiToolStepEvent> toolSteps,
                String metaText,
                boolean stopped) {
            this.thinking = thinking != null ? thinking : "";
            this.thinkingDurationMs = Math.max(0L, thinkingDurationMs);
            this.toolSteps = toolSteps != null ? new ArrayList<>(toolSteps) : Collections.emptyList();
            this.metaText = metaText != null ? metaText : "";
            this.stopped = stopped;
        }
    }

    private static final class SegmentSlot {
        final AiMarkdownFormatter.SegmentKind kind;
        final View rootView;
        final TextView proseTv;
        final TextView codeLangTv;
        final TextView codeBodyTv;
        final String[] codeRef;
        final TableLayout tableLayout;
        String lastSignature = "";

        SegmentSlot(
                AiMarkdownFormatter.SegmentKind kind,
                View rootView,
                TextView proseTv,
                TextView codeLangTv,
                TextView codeBodyTv,
                String[] codeRef,
                TableLayout tableLayout) {
            this.kind = kind;
            this.rootView = rootView;
            this.proseTv = proseTv;
            this.codeLangTv = codeLangTv;
            this.codeBodyTv = codeBodyTv;
            this.codeRef = codeRef;
            this.tableLayout = tableLayout;
        }
    }

    private final AiResponseSheet.SessionController host;
    final int assistantIndex;
    final LinearLayout root;
    final TextView statusTv;
    final UiWrapFlowLayout toolStepsGroup;
    final Map<String, TextView> toolStepViews = new LinkedHashMap<>();
    final Map<String, AiToolStepEvent> toolStepEvents = new LinkedHashMap<>();
    final TextView thinkingToggleTv;
    final TextView thinkingBodyTv;
    final LinearLayout segmentsContainer;
    final List<SegmentSlot> renderedSlots = new ArrayList<>();
    final LinearLayout citationsSection;
    final UiWrapFlowLayout citationsGroup;
    final TextView metaTv;
    final UiWrapFlowLayout actionsRow;

    String currentText = "";
    String currentThinking = "";
    String currentMetaText = "";
    boolean thinkingExpanded = false;
    boolean userToggledThinking = false;
    boolean autoCollapsedThinking = false;
    long thinkingStartMs = 0L;
    long thinkingEndMs = 0L;
    long restoredThinkingDurationMs = 0L;
    boolean finished = false;
    boolean stoppedByUser = false;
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

        statusTv = new TextView(host.activity);
        statusTv.setText(Translator.get(Keys.AiThinking));
        statusTv.setTextColor(host.p.tokens.accentText);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusTv.setTypeface(host.mediumTf);
        statusTv.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        root.addView(statusTv, UiSheetComponents.matchWrap());

        toolStepsGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        toolStepsGroup.setVisibility(View.GONE);
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = host.dp(6);
        root.addView(toolStepsGroup, tslp);

        thinkingToggleTv = new TextView(host.activity);
        thinkingToggleTv.setTextColor(host.p.textMuted);
        thinkingToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        thinkingToggleTv.setTypeface(host.mediumTf);
        thinkingToggleTv.setGravity(Gravity.CENTER_VERTICAL | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        thinkingToggleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        thinkingToggleTv.setMinimumHeight(host.dp(36));
        thinkingToggleTv.setPadding(host.dp(8), host.dp(6), host.dp(8), host.dp(6));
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

        segmentsContainer = new LinearLayout(host.activity);
        segmentsContainer.setOrientation(LinearLayout.VERTICAL);
        segmentsContainer.setVisibility(View.GONE);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = host.dp(6);
        root.addView(segmentsContainer, sclp);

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
        if (step == null) return;
        toolStepEvents.put(step.stepId, step);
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
        if (step.status == AiToolStepEvent.Status.RUNNING && !finished) {
            statusTv.setText(Translator.get(Keys.AiToolRunning, step.toolName));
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
            statusTv.setText(Translator.get(Keys.AiThinkingElapsed, sec));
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
            if (!currentThinking.isEmpty() && thinkingEndMs == 0L) {
                thinkingEndMs = System.currentTimeMillis();
                if (!userToggledThinking && !autoCollapsedThinking) {
                    autoCollapsedThinking = true;
                    thinkingExpanded = false;
                    thinkingBodyTv.setVisibility(View.GONE);
                }
                updateThinkingToggleLabel();
            }
            syncSegments(currentText);
        }
    }

    void renderComplete(String text, String thinking, AiResponse resp) {
        finished = true;
        stoppedByUser = false;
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

        syncSegments(currentText);
        populateCitationChips(currentText);

        if (resp != null) {
            double sec = resp.latencyMs / 1000.0;
            int totalTok = resp.promptTokens + resp.completionTokens;
            String meta = totalTok > 0
                    ? Translator.get(Keys.AiMetaTokens, resp.model, sec, totalTok)
                    : Translator.get(Keys.AiMetaLatency, resp.model, sec);
            if (resp.usedFallback) {
                meta = meta + " \u00B7 " + Translator.get(Keys.AiFallbackTag);
            }
            currentMetaText = meta;
            metaTv.setText(meta);
            metaTv.setVisibility(View.VISIBLE);
        }

        populateActions(true);
    }

    void restoreCompleted(String text, TurnMeta meta) {
        finished = true;
        lastError = null;
        currentText = AiModelUtil.stripLeakedNonceTags(text != null ? text : "");

        if (meta != null) {
            stoppedByUser = meta.stopped;
            currentThinking = AiModelUtil.stripLeakedNonceTags(meta.thinking);
            restoredThinkingDurationMs = meta.thinkingDurationMs;
            currentMetaText = meta.metaText;

            for (AiToolStepEvent ev : meta.toolSteps) {
                upsertToolStep(ev);
            }
            if (!currentThinking.isEmpty()) {
                thinkingExpanded = false;
                thinkingBodyTv.setVisibility(View.GONE);
                thinkingToggleTv.setVisibility(View.VISIBLE);
                thinkingBodyTv.setText(currentThinking);
                updateThinkingToggleLabel();
            }
            if (!currentMetaText.isEmpty()) {
                metaTv.setText(currentMetaText);
                metaTv.setVisibility(View.VISIBLE);
            }
            if (stoppedByUser) {
                statusTv.setVisibility(View.VISIBLE);
                statusTv.setTextColor(host.p.textMuted);
                statusTv.setText(Translator.get(Keys.AiStopped));
            } else {
                statusTv.setVisibility(View.GONE);
            }
        } else {
            statusTv.setVisibility(View.GONE);
        }

        syncSegments(currentText);
        populateCitationChips(currentText);
        populateActions(!currentText.trim().isEmpty());
    }

    TurnMeta snapshotMeta() {
        long thinkDur = restoredThinkingDurationMs;
        if (thinkingStartMs > 0L) {
            long endRef = thinkingEndMs > 0L ? thinkingEndMs : System.currentTimeMillis();
            thinkDur = Math.max(0L, endRef - thinkingStartMs);
        }
        return new TurnMeta(
                currentThinking,
                thinkDur,
                new ArrayList<>(toolStepEvents.values()),
                currentMetaText,
                stoppedByUser);
    }

    void renderStopped(String partialText, String partialThink) {
        finished = true;
        stoppedByUser = true;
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
            syncSegments(currentText);
            populateCitationChips(currentText);
        } else {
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
        statusTv.setText(Translator.get(Keys.AiErrorPrefix, errorMsg));
        if (!currentText.isEmpty()) {
            syncSegments(currentText);
        }
        populateActions(false);
    }

    /**
     * Incrementally reconciles parsed Markdown segments against {@link #renderedSlots}.
     * Finalized earlier segments skip re-parsing and view churn (O(1)); only changed or
     * trailing segments update in place, eliminating end-of-stream layout jumps.
     */
    private void syncSegments(String markdown) {
        List<AiMarkdownFormatter.Segment> segs = AiMarkdownFormatter.splitSegments(markdown);
        if (segs.isEmpty()) {
            segmentsContainer.setVisibility(View.GONE);
            return;
        }
        segmentsContainer.setVisibility(View.VISIBLE);
        IntConsumer citCb = host.spec.onCitationClick != null ? host::handleCitationTap : null;

        for (int i = 0; i < segs.size(); i++) {
            AiMarkdownFormatter.Segment seg = segs.get(i);
            String sig = segmentSignature(seg);

            if (i < renderedSlots.size() && renderedSlots.get(i).kind == seg.kind) {
                SegmentSlot slot = renderedSlots.get(i);
                if (sig.equals(slot.lastSignature)) {
                    continue;
                }
                updateSlot(slot, seg, citCb);
                slot.lastSignature = sig;
            } else {
                removeSlotsFrom(i);
                SegmentSlot slot = createSlot(seg.kind);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.topMargin = host.dp(8);
                segmentsContainer.addView(slot.rootView, lp);
                renderedSlots.add(slot);
                updateSlot(slot, seg, citCb);
                slot.lastSignature = sig;
            }
        }
        removeSlotsFrom(segs.size());
    }

    private void removeSlotsFrom(int fromIndex) {
        while (renderedSlots.size() > fromIndex) {
            int last = renderedSlots.size() - 1;
            renderedSlots.remove(last);
            if (last < segmentsContainer.getChildCount()) {
                segmentsContainer.removeViewAt(last);
            }
        }
    }

    private SegmentSlot createSlot(AiMarkdownFormatter.SegmentKind kind) {
        if (kind == AiMarkdownFormatter.SegmentKind.CODE) {
            return createCodeSlot();
        }
        if (kind == AiMarkdownFormatter.SegmentKind.TABLE) {
            return createTableSlot();
        }
        TextView tv = createProseTextView();
        return new SegmentSlot(AiMarkdownFormatter.SegmentKind.PROSE, tv, tv, null, null, null, null);
    }

    private void updateSlot(SegmentSlot slot, AiMarkdownFormatter.Segment seg, IntConsumer citCb) {
        if (slot.kind == AiMarkdownFormatter.SegmentKind.CODE) {
            slot.codeRef[0] = seg.code;
            slot.codeLangTv.setText(!TextUtils.isEmpty(seg.language)
                    ? seg.language : Translator.get(Keys.AiCodeBlockLabel));
            slot.codeBodyTv.setText(seg.code);
        } else if (slot.kind == AiMarkdownFormatter.SegmentKind.TABLE) {
            populateTableLayout(slot.tableLayout, seg.tableRows, citCb);
        } else {
            slot.proseTv.setText(AiMarkdownFormatter.formatBlocks(
                    seg.proseBlocks, host.p, citCb, host.density));
        }
    }

    private static String segmentSignature(AiMarkdownFormatter.Segment seg) {
        if (seg.kind == AiMarkdownFormatter.SegmentKind.CODE) {
            return "C:" + seg.language + ":" + seg.code.length() + ":" + seg.code.hashCode();
        }
        if (seg.kind == AiMarkdownFormatter.SegmentKind.TABLE) {
            StringBuilder sb = new StringBuilder("T:").append(seg.tableRows.size());
            for (List<String> row : seg.tableRows) {
                sb.append('|').append(row.size()).append(':').append(row.hashCode());
            }
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder("P:");
        if (seg.proseBlocks != null) {
            sb.append(seg.proseBlocks.size());
            for (AiMarkdownFormatter.Block b : seg.proseBlocks) {
                sb.append(';').append(b.type.ordinal()).append(':')
                        .append(b.meta).append(':').append(b.text.length()).append(':')
                        .append(b.text.hashCode());
            }
        }
        return sb.toString();
    }

    private SegmentSlot createCodeSlot() {
        LinearLayout box = new LinearLayout(host.activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiDesign.createInsetSurfaceDrawable(host.p, host.dp(10)));

        LinearLayout hdr = new LinearLayout(host.activity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(host.dp(12), host.dp(4), host.dp(6), host.dp(4));

        TextView langTv = new TextView(host.activity);
        langTv.setTextColor(host.p.textMuted);
        langTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        langTv.setTypeface(host.mediumTf);
        langTv.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
        langTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        hdr.addView(langTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final String[] codeRef = new String[]{""};
        final TextView copyCodeBtn = createCompactActionButton(
                Translator.get(Keys.AiCopy), UiSheetComponents.BUTTON_ACCENT_SOFT);
        copyCodeBtn.setMinimumHeight(host.dp(34));
        copyCodeBtn.setPadding(host.dp(11), host.dp(5), host.dp(11), host.dp(5));
        copyCodeBtn.setOnClickListener(v -> {
            host.copyToClipboard(codeRef[0]);
            flashCopiedState(copyCodeBtn, Translator.get(Keys.AiCopy), host.p.tokens.accentText);
        });
        hdr.addView(copyCodeBtn);
        box.addView(hdr, UiSheetComponents.matchWrap());

        View divider = new View(host.activity);
        divider.setBackgroundColor(host.p.divider);
        box.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, host.dp(0.75f))));

        HorizontalScrollView hsv = new HorizontalScrollView(host.activity);
        hsv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        hsv.setHorizontalScrollBarEnabled(false);

        TextView codeTv = new TextView(host.activity);
        codeTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        codeTv.setTextColor(host.p.textPrimary);
        codeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        codeTv.setTypeface(Typeface.MONOSPACE);
        codeTv.setLineSpacing(host.dp(2), 1f);
        codeTv.setTextIsSelectable(true);
        codeTv.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(10));
        hsv.addView(codeTv);
        box.addView(hsv, UiSheetComponents.matchWrap());

        return new SegmentSlot(AiMarkdownFormatter.SegmentKind.CODE, box, null, langTv, codeTv, codeRef, null);
    }

    private SegmentSlot createTableSlot() {
        LinearLayout box = new LinearLayout(host.activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiDesign.createInsetSurfaceDrawable(host.p, host.dp(10)));
        box.setClipToOutline(true);

        HorizontalScrollView hsv = new HorizontalScrollView(host.activity);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setFillViewport(true);

        TableLayout table = new TableLayout(host.activity);
        table.setStretchAllColumns(true);
        hsv.addView(table, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(hsv, UiSheetComponents.matchWrap());

        return new SegmentSlot(AiMarkdownFormatter.SegmentKind.TABLE, box, null, null, null, null, table);
    }

    private void populateTableLayout(
            TableLayout table, List<List<String>> rows, IntConsumer citCb) {
        table.removeAllViews();
        if (rows == null || rows.isEmpty()) return;

        int headerBg = ContrastGuard.withAlpha(host.p.tokens.accentBlue, host.p.light ? 20 : 34);
        int zebraBg = ContrastGuard.withAlpha(host.p.textPrimary, host.p.light ? 8 : 14);
        int cellPadH = host.dp(10);
        int cellPadV = host.dp(7);

        for (int r = 0; r < rows.size(); r++) {
            if (r > 0) {
                View div = new View(host.activity);
                div.setBackgroundColor(host.p.divider);
                table.addView(div, new TableLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, host.dp(0.75f))));
            }
            TableRow tr = new TableRow(host.activity);
            if (r == 0) {
                tr.setBackgroundColor(headerBg);
            } else if (r % 2 == 0) {
                tr.setBackgroundColor(zebraBg);
            }
            List<String> cells = rows.get(r);
            for (int c = 0; c < cells.size(); c++) {
                TextView cellTv = new TextView(host.activity);
                cellTv.setTextColor(host.p.textPrimary);
                cellTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, r == 0 ? 12.5f : 13f);
                if (r == 0) cellTv.setTypeface(host.mediumTf);
                cellTv.setPadding(cellPadH, cellPadV, cellPadH, cellPadV);
                cellTv.setGravity(host.rtl ? Gravity.RIGHT : Gravity.LEFT);
                cellTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                cellTv.setTextIsSelectable(true);
                cellTv.setMovementMethod(new AiResponseSheet.SelectableLinkMovementMethod());
                AiMarkdownFormatter.Block cellBlock = new AiMarkdownFormatter.Block(
                        AiMarkdownFormatter.BlockType.PARAGRAPH, cells.get(c), "");
                cellTv.setText(AiMarkdownFormatter.formatBlocks(
                        Collections.singletonList(cellBlock), host.p, citCb, host.density));
                tr.addView(cellTv);
            }
            table.addView(tr, new TableLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void flashCopiedState(TextView btn, String originalLabel, int originalTextColor) {
        btn.setText("\u2713 " + Translator.get(Keys.AiCopied));
        btn.setTextColor(host.p.tokens.successGreen);
        host.main.postDelayed(() -> {
            if (host.dismissed.get()) return;
            btn.setText(originalLabel);
            btn.setTextColor(originalTextColor);
        }, 1400L);
    }

    private void updateThinkingToggleLabel() {
        String arrow = thinkingExpanded ? " \u25B4" : " \u25BE";
        long elapsedMs = 0L;
        if (thinkingStartMs > 0L) {
            long endRef = thinkingEndMs > 0L ? thinkingEndMs : System.currentTimeMillis();
            elapsedMs = Math.max(0L, endRef - thinkingStartMs);
        } else if (restoredThinkingDurationMs > 0L) {
            elapsedMs = restoredThinkingDurationMs;
        }
        if (elapsedMs > 0L) {
            double sec = Math.max(0.1, elapsedMs / 1000.0);
            String base = (thinkingStartMs > 0L && thinkingEndMs == 0L && !finished)
                    ? Translator.get(Keys.AiThinkingElapsed, sec)
                    : Translator.get(Keys.AiThoughtForSec, sec);
            thinkingToggleTv.setText(base + arrow);
        } else {
            thinkingToggleTv.setText(
                    Translator.get(Keys.AiThoughtProcess, currentThinking.length()) + arrow);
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
            final String copyLbl = Translator.get(Keys.AiCopy);
            final TextView copyBtn = createCompactActionButton(copyLbl, UiSheetComponents.BUTTON_SECONDARY);
            copyBtn.setOnClickListener(v -> {
                host.copyToClipboard(currentText);
                flashCopiedState(copyBtn, copyLbl, host.p.textPrimary);
            });
            actionsRow.addView(copyBtn);

            if (host.spec.onInsertToComposer != null) {
                TextView insertBtn = createCompactActionButton(
                        Translator.get(Keys.AiInsertComposer), UiSheetComponents.BUTTON_PRIMARY);
                insertBtn.setOnClickListener(v -> {
                    host.sheet.dismiss();
                    host.spec.onInsertToComposer.accept(currentText);
                });
                actionsRow.addView(insertBtn);
            }

            if (host.spec.onInsertAsQuote != null) {
                TextView quoteBtn = createCompactActionButton(
                        Translator.get(Keys.AiInsertQuote), UiSheetComponents.BUTTON_SECONDARY);
                quoteBtn.setOnClickListener(v -> {
                    host.sheet.dismiss();
                    host.spec.onInsertAsQuote.accept(currentText);
                });
                actionsRow.addView(quoteBtn);
            }

            TextView retryBtn = createCompactActionButton(
                    Translator.get(Keys.AiRetry), UiSheetComponents.BUTTON_SECONDARY);
            retryBtn.setOnClickListener(v -> host.retryFromTurn(assistantIndex));
            actionsRow.addView(retryBtn);

            TextView switchBtn = createCompactActionButton(
                    Translator.get(Keys.AiTryAnotherModel), UiSheetComponents.BUTTON_SECONDARY);
            switchBtn.setOnClickListener(v -> host.switchModelAndRetryTurn(assistantIndex));
            actionsRow.addView(switchBtn);
            return;
        }

        // Interactive Error Recovery actions
        if (lastError instanceof AiHttpClient.HttpStatusException) {
            AiHttpClient.HttpStatusException hse = (AiHttpClient.HttpStatusException) lastError;
            if (hse.isAuthError()) {
                String provId = !hse.providerId.isEmpty()
                        ? hse.providerId
                        : (host.activeModel != null ? host.activeModel.getProviderId() : "");
                TextView fixBtn = createCompactActionButton(
                        Translator.get(Keys.AiFixProvider), UiSheetComponents.BUTTON_PRIMARY);
                fixBtn.setOnClickListener(v -> AiSettingsSheet.openProviderDirect(
                        host.activity, host.p, provId, () -> {
                            if (host.dismissed.get() || host.activity.isFinishing() || host.activity.isDestroyed()) return;
                            if (host.activeModel != null) {
                                AiResolvedModel refreshed = AiConfig.resolveModel(host.activeModel.toRef());
                                if (refreshed != null && refreshed.isReady()) {
                                    host.activeModel = refreshed;
                                    host.refreshProfileChip();
                                }
                            }
                        }));
                actionsRow.addView(fixBtn);
            } else if (hse.isContextLengthError()) {
                TextView trimBtn = createCompactActionButton(
                        Translator.get(Keys.AiTrimAndRetry), UiSheetComponents.BUTTON_PRIMARY);
                trimBtn.setOnClickListener(v -> host.trimContextAndRetryTurn(assistantIndex));
                actionsRow.addView(trimBtn);
            }
        }

        TextView switchBtn = createCompactActionButton(
                Translator.get(Keys.AiTryAnotherModel), UiSheetComponents.BUTTON_SECONDARY);
        switchBtn.setOnClickListener(v -> host.switchModelAndRetryTurn(assistantIndex));
        actionsRow.addView(switchBtn);

        TextView retryBtn = createCompactActionButton(
                Translator.get(Keys.AiRetry), UiSheetComponents.BUTTON_SECONDARY);
        retryBtn.setOnClickListener(v -> host.retryFromTurn(assistantIndex));
        actionsRow.addView(retryBtn);
    }

    private TextView createCompactActionButton(String label, int style) {
        TextView btn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, label, style);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setSingleLine(true);
        btn.setMinimumHeight(host.dp(38));
        btn.setPadding(host.dp(13), host.dp(7), host.dp(13), host.dp(7));
        return btn;
    }
}
