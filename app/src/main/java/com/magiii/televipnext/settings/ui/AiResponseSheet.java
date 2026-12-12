package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.TextUtils;
import android.text.method.ArrowKeyMovementMethod;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiPrivacyGuard;
import com.magiii.televipnext.features.ai.core.AiRequest;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiStreamListener;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.core.AiToolStepEvent;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Reusable SSE streaming AI response bottom sheet with:
 * <ul>
 *     <li>Live Profile/Model switcher &amp; optional Action/Role switcher chips in the pinned header.</li>
 *     <li>40ms UI coalesced Markdown streaming via {@link AiMarkdownFormatter} with collapsible
 *         {@code Thinking...} reasoning drawer and live latency/token telemetry.</li>
 *     <li>Clickable {@code [#msgId]} jump-back citations (inline spans + quick-tap chips).</li>
 *     <li>Stop, Retry, Copy, Insert into Composer, and Insert as Quote actions.</li>
 *     <li>Sticky pinned-footer multi-turn <i>Ask follow-up...</i> bar with automatic
 *         {@link AiCallHandle#cancel()} on sheet dismissal.</li>
 * </ul>
 */
public final class AiResponseSheet {

    private static final long COALESCE_MS = 40L;
    private static final int COLLAPSE_USER_PREVIEW_CHARS = 220;

    /**
     * Optional modular Tools / Remote MCP runtime hook populated by AiMcpClient.
     */
    public interface ToolRuntimeHook {
        boolean isAvailable();
        AiCallHandle streamWithTools(AiRequest request, AiStreamListener listener);
    }

    private static volatile ToolRuntimeHook toolRuntimeHook;

    public static void setToolRuntimeHook(ToolRuntimeHook hook) {
        toolRuntimeHook = hook;
    }

    private static boolean hasAnyToolRuntime() {
        ToolRuntimeHook th = toolRuntimeHook;
        return th != null && th.isAvailable();
    }

    private static boolean isDialogPrivacyBlocked(int specAccount, long dialogId, AiTaskSlot slot) {
        if (dialogId == 0L) return false;
        int account = specAccount;
        if (account < 0) {
            try {
                account = UserConfig.getSelectedAccount();
            } catch (Throwable ignored) {
                account = 0;
            }
        }
        return com.magiii.televipnext.core.privacy.PrivacyContext
                .isExternalAiBlockedForModel(account, dialogId, slot, false);
    }

    private static boolean isToolsPrivacyBlocked(int specAccount, long dialogId) {
        if (dialogId == 0L) return false;
        int account = specAccount;
        if (account < 0) {
            try {
                account = UserConfig.getSelectedAccount();
            } catch (Throwable ignored) {
                account = 0;
            }
        }
        return com.magiii.televipnext.core.privacy.PrivacyContext.isExternalAiBlocked(account, dialogId);
    }

    /**
     * Preserves full native text selection handles ({@link ArrowKeyMovementMethod}) while still
     * dispatching quick taps on {@link ClickableSpan} (citations and links).
     */
    private static final class SelectableLinkMovementMethod extends ArrowKeyMovementMethod {
        private float downX;
        private float downY;
        private boolean moved;

        @Override
        public boolean onTouchEvent(TextView widget, Spannable buffer, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                moved = false;
            } else if (action == MotionEvent.ACTION_MOVE) {
                int slop = ViewConfiguration.get(widget.getContext()).getScaledTouchSlop();
                if (Math.abs(event.getX() - downX) > slop || Math.abs(event.getY() - downY) > slop) {
                    moved = true;
                }
            } else if (action == MotionEvent.ACTION_UP && !moved) {
                long pressDuration = event.getEventTime() - event.getDownTime();
                boolean hasSelection = Selection.getSelectionStart(buffer) != Selection.getSelectionEnd(buffer);
                if (!hasSelection && pressDuration < ViewConfiguration.getLongPressTimeout()) {
                    Layout layout = widget.getLayout();
                    if (layout != null) {
                        int x = (int) event.getX() - widget.getTotalPaddingLeft() + widget.getScrollX();
                        int y = (int) event.getY() - widget.getTotalPaddingTop() + widget.getScrollY();
                        if (y >= 0 && y < layout.getHeight()) {
                            int line = layout.getLineForVertical(y);
                            if (x >= layout.getLineLeft(line) && x <= layout.getLineRight(line)) {
                                int off = layout.getOffsetForHorizontal(line, x);
                                ClickableSpan[] links = buffer.getSpans(off, off, ClickableSpan.class);
                                if (links != null && links.length > 0) {
                                    links[0].onClick(widget);
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
            return super.onTouchEvent(widget, buffer, event);
        }
    }

    /**
     * Represents a switchable Action/Role pill in the sheet header.
     */
    public static final class ActionOption {
        public final String id;
        public final String title;
        public final String systemPrompt;
        public final AiTaskSlot taskSlot;

        public ActionOption(String id, String title, String systemPrompt, AiTaskSlot taskSlot) {
            this.id = id != null ? id : "";
            this.title = title != null ? title : "";
            this.systemPrompt = systemPrompt != null ? systemPrompt : "";
            this.taskSlot = taskSlot != null ? taskSlot : AiTaskSlot.DEFAULT_CHAT;
        }
    }

    /**
     * Represents a visible, inspectable context attachment chip (e.g., chat transcript, recent
     * messages, or attached image) displayed cleanly in the session header.
     */
    public static final class ContextAttachment {
        public final String label;
        public final String previewText;
        public final boolean removable;

        public ContextAttachment(String label, String previewText, boolean removable) {
            this.label = label != null ? label.trim() : "";
            this.previewText = previewText != null ? previewText : "";
            this.removable = removable;
        }
    }

    /**
     * Immutable launch configuration for {@link AiResponseSheet#show(Context, LaunchSpec)}.
     */
    public static final class LaunchSpec {
        public final String title;
        public final String subtitle;
        public final AiTaskSlot taskSlot;
        public final AiResolvedModel initialModel;
        public final String systemPrompt;
        public final String reasoningOverride;
        public final Float temperatureOverride;
        public final Integer maxTokensOverride;
        public final List<AiMessage> initialMessages;
        public final List<ContextAttachment> contextAttachments;
        public final boolean autoRun;
        public final List<ActionOption> switchableActions;
        public final String activeActionId;
        public final Function<ActionOption, String> actionUserPromptBuilder;
        public final IntConsumer onCitationClick;
        public final Consumer<String> onInsertToComposer;
        public final Consumer<String> onInsertAsQuote;
        public final boolean webSearchInitial;
        public final int account;
        public final long dialogId;

        private LaunchSpec(Builder b) {
            this.title = b.title != null && !b.title.isEmpty() ? b.title : Translator.get(Keys.AiPlatform);
            this.subtitle = b.subtitle;
            this.taskSlot = b.taskSlot != null ? b.taskSlot : AiTaskSlot.DEFAULT_CHAT;
            this.initialModel = b.initialModel;
            this.systemPrompt = b.systemPrompt != null ? b.systemPrompt : "";
            this.reasoningOverride = b.reasoningOverride;
            this.temperatureOverride = b.temperatureOverride;
            this.maxTokensOverride = b.maxTokensOverride;
            this.initialMessages = Collections.unmodifiableList(new ArrayList<>(b.initialMessages));
            this.contextAttachments = Collections.unmodifiableList(new ArrayList<>(b.contextAttachments));
            this.autoRun = b.autoRun;
            this.switchableActions = Collections.unmodifiableList(new ArrayList<>(b.switchableActions));
            this.activeActionId = b.activeActionId;
            this.actionUserPromptBuilder = b.actionUserPromptBuilder;
            this.onCitationClick = b.onCitationClick;
            this.onInsertToComposer = b.onInsertToComposer;
            this.onInsertAsQuote = b.onInsertAsQuote;
            this.webSearchInitial = b.webSearchInitial;
            this.account = b.account;
            this.dialogId = b.dialogId;
        }

        public static Builder builder() {
            return new Builder();
        }

        public static final class Builder {
            private String title;
            private String subtitle;
            private AiTaskSlot taskSlot = AiTaskSlot.DEFAULT_CHAT;
            private AiResolvedModel initialModel;
            private String systemPrompt = "";
            private String reasoningOverride;
            private Float temperatureOverride;
            private Integer maxTokensOverride;
            private final List<AiMessage> initialMessages = new ArrayList<>();
            private final List<ContextAttachment> contextAttachments = new ArrayList<>();
            private boolean autoRun = true;
            private final List<ActionOption> switchableActions = new ArrayList<>();
            private String activeActionId;
            private Function<ActionOption, String> actionUserPromptBuilder;
            private IntConsumer onCitationClick;
            private Consumer<String> onInsertToComposer;
            private Consumer<String> onInsertAsQuote;
            private boolean webSearchInitial = false;
            private int account = -1;
            private long dialogId = 0L;

            public Builder title(String title) { this.title = title; return this; }
            public Builder subtitle(String subtitle) { this.subtitle = subtitle; return this; }
            public Builder taskSlot(AiTaskSlot slot) { this.taskSlot = slot; return this; }
            public Builder initialModel(AiResolvedModel model) { this.initialModel = model; return this; }
            public Builder systemPrompt(String prompt) { this.systemPrompt = prompt; return this; }
            public Builder reasoningOverride(String mode) { this.reasoningOverride = mode; return this; }
            public Builder temperatureOverride(Float temp) { this.temperatureOverride = temp; return this; }
            public Builder maxTokensOverride(Integer maxTokens) { this.maxTokensOverride = maxTokens; return this; }
            public Builder addContextAttachment(ContextAttachment att) {
                if (att != null && !att.label.isEmpty()) this.contextAttachments.add(att);
                return this;
            }
            public Builder addMessage(AiMessage msg) {
                if (msg != null) this.initialMessages.add(msg);
                return this;
            }
            public Builder messages(List<AiMessage> list) {
                this.initialMessages.clear();
                if (list != null) this.initialMessages.addAll(list);
                return this;
            }
            public Builder userText(String text) {
                this.initialMessages.add(AiMessage.user(text));
                return this;
            }
            public Builder autoRun(boolean autoRun) { this.autoRun = autoRun; return this; }
            public Builder switchableActions(List<ActionOption> actions, String activeId,
                                             Function<ActionOption, String> promptBuilder) {
                this.switchableActions.clear();
                if (actions != null) this.switchableActions.addAll(actions);
                this.activeActionId = activeId;
                this.actionUserPromptBuilder = promptBuilder;
                return this;
            }
            public Builder onCitationClick(IntConsumer cb) { this.onCitationClick = cb; return this; }
            public Builder onInsertToComposer(Consumer<String> cb) { this.onInsertToComposer = cb; return this; }
            public Builder onInsertAsQuote(Consumer<String> cb) { this.onInsertAsQuote = cb; return this; }
            public Builder webSearchInitial(boolean enabled) { this.webSearchInitial = enabled; return this; }
            public Builder account(int account) { this.account = account; return this; }
            public Builder dialogId(long dialogId) { this.dialogId = dialogId; return this; }

            public LaunchSpec build() {
                return new LaunchSpec(this);
            }
        }
    }

    private AiResponseSheet() {}

    public static void show(Context ctx, LaunchSpec spec) {
        if (spec == null) return;
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        if (isDialogPrivacyBlocked(spec.account, spec.dialogId, spec.taskSlot)) {
            Toast.makeText(activity, Translator.get(Keys.AiCatchupPrivacyBlocked), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            new SessionController(activity, spec).present();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // =========================================================================
    // LIVE SESSION CONTROLLER
    // =========================================================================

    private static final class SessionController {
        final Activity activity;
        final LaunchSpec spec;
        final UiDesign.Palette p;
        final Typeface mediumTf;
        final boolean rtl;
        final float density;
        final Handler main = new Handler(Looper.getMainLooper());
        final AtomicBoolean dismissed = new AtomicBoolean(false);
        final AtomicLong streamGen = new AtomicLong(0L);
        final int errorColor;

        final UiBottomSheet sheet;
        final TextView toastView;
        final Runnable[] hideToastRef = new Runnable[1];

        final List<AiMessage> history = new ArrayList<>();
        final List<ContextAttachment> activeContextChips = new ArrayList<>();
        final List<String> removedContextPreviews = new ArrayList<>();
        AiResolvedModel activeModel;
        AiTaskSlot activeSlot;
        String activeSystemPrompt;
        String activeActionId;
        String sessionReasoningOverride;
        Float sessionTemperatureOverride;
        Integer sessionMaxTokensOverride;
        boolean webSearchEnabled;

        AiCallHandle activeHandle;
        Runnable activeTimerRunnable;
        boolean streaming;
        AssistantTurnCard activeStreamingCard;
        StringBuilder activeStreamingTextBuf;
        StringBuilder activeStreamingThinkBuf;
        int activeStreamingHistoryIndex = -1;

        // UI widgets
        TextView profileChipTv;
        LinearLayout contextChipsRow;
        LinearLayout actionChipsRow;
        LinearLayout conversationContainer;
        EditText followUpEt;
        TextView reasoningChipTv;
        TextView webChipTv;
        TextView paramsChipTv;
        TextView sendBtnTv;

        SessionController(Activity activity, LaunchSpec spec) {
            this.activity = activity;
            this.spec = spec;
            this.p = UiDesign.Palette.of(Theme.isLight());
            this.mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            this.rtl = Translator.isRtl();
            this.density = activity.getResources().getDisplayMetrics().density;
            this.errorColor = p.tokens.dangerRed;

            this.activeSlot = spec.taskSlot;
            this.activeModel = spec.initialModel != null
                    ? spec.initialModel.copy()
                    : AiConfig.resolveModel(activeSlot);
            this.activeSystemPrompt = spec.systemPrompt;
            this.activeActionId = spec.activeActionId;
            this.sessionReasoningOverride = spec.reasoningOverride;
            this.sessionTemperatureOverride = spec.temperatureOverride;
            this.sessionMaxTokensOverride = spec.maxTokensOverride;
            this.webSearchEnabled = spec.webSearchInitial && !isToolsPrivacyBlocked(spec.account, spec.dialogId);
            this.history.addAll(spec.initialMessages);
            this.activeContextChips.addAll(spec.contextAttachments);

            this.sheet = UiBottomSheet.create(
                    activity, p, mediumTf, spec.title, spec.subtitle, 0.90f, 740)
                    .setFixedHeight(true);
            this.sheet.enableKeyboardInsets();
            this.toastView = this.sheet.attachToastOverlay();
        }

        void present() {
            buildPinnedHeader();
            buildConversationBody();
            buildPinnedFooter();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                cancelActiveStream();
                toastView.animate().cancel();
                if (hideToastRef[0] != null) {
                    main.removeCallbacks(hideToastRef[0]);
                    hideToastRef[0] = null;
                }
                main.removeCallbacksAndMessages(null);
            });

            sheet.present(p.light);

            if (activeModel == null || !activeModel.isReady()) {
                renderNotConfiguredCard();
                return;
            }

            if (spec.autoRun && !history.isEmpty()
                    && AiMessage.ROLE_USER.equals(history.get(history.size() - 1).role)) {
                renderExistingTurns(history.size());
                streamForCurrentHistory();
            } else {
                renderExistingTurns(history.size());
            }
        }

        private void buildPinnedHeader() {
            LinearLayout headerWrap = new LinearLayout(activity);
            headerWrap.setOrientation(LinearLayout.VERTICAL);
            headerWrap.setPadding(dp(14), 0, dp(14), dp(8));

            // Row 1: Unified Model Picker pill
            HorizontalScrollView topHsv = new HorizontalScrollView(activity);
            topHsv.setHorizontalScrollBarEnabled(false);
            topHsv.setFillViewport(true);
            LinearLayout topRow = new LinearLayout(activity);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

            profileChipTv = createPillChip(formatProfileChipLabel(), true);
            profileChipTv.setOnClickListener(v -> openProfilePickerSubPage());
            topRow.addView(profileChipTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            topHsv.addView(topRow, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            headerWrap.addView(topHsv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Row 2: Optional inspectable Context Attachment chips
            if (!activeContextChips.isEmpty()) {
                HorizontalScrollView ctxHsv = new HorizontalScrollView(activity);
                ctxHsv.setHorizontalScrollBarEnabled(false);
                ctxHsv.setFillViewport(true);
                contextChipsRow = new LinearLayout(activity);
                contextChipsRow.setOrientation(LinearLayout.HORIZONTAL);
                contextChipsRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                ctxHsv.addView(contextChipsRow, new HorizontalScrollView.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.topMargin = dp(6);
                headerWrap.addView(ctxHsv, cLp);
                rebuildContextChips();
            }

            // Row 3: Optional switchable Quick Action / Writing Tools chips
            if (!spec.switchableActions.isEmpty()) {
                HorizontalScrollView hsv = new HorizontalScrollView(activity);
                hsv.setHorizontalScrollBarEnabled(false);
                hsv.setFillViewport(true);
                actionChipsRow = new LinearLayout(activity);
                actionChipsRow.setOrientation(LinearLayout.HORIZONTAL);
                actionChipsRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                hsv.addView(actionChipsRow, new HorizontalScrollView.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams hsvLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hsvLp.topMargin = dp(8);
                headerWrap.addView(hsv, hsvLp);
                rebuildActionChips();
            }

            sheet.addPinnedHeader(headerWrap, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private void rebuildContextChips() {
            if (contextChipsRow == null) return;
            contextChipsRow.removeAllViews();
            View parentHsv = contextChipsRow.getParent() instanceof View ? (View) contextChipsRow.getParent() : null;
            if (activeContextChips.isEmpty()) {
                contextChipsRow.setVisibility(View.GONE);
                if (parentHsv != null) parentHsv.setVisibility(View.GONE);
                return;
            }
            if (parentHsv != null) parentHsv.setVisibility(View.VISIBLE);
            contextChipsRow.setVisibility(View.VISIBLE);
            for (int i = 0; i < activeContextChips.size(); i++) {
                final ContextAttachment att = activeContextChips.get(i);
                String text = "\uD83D\uDCCE " + att.label + (att.removable ? "  \u00D7" : "");
                TextView chip = createPillChip(text, false);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.setMarginStart(dp(6));
                chip.setOnClickListener(v -> openContextPreviewSubPage(att));
                contextChipsRow.addView(chip, lp);
            }
        }

        private void openContextPreviewSubPage(ContextAttachment att) {
            LinearLayout page = sheet.pushPage(Translator.get(Keys.AiContextAttachedTitle), null);
            if (page == null) return;

            LinearLayout card = UiSheetComponents.createCard(activity, p);
            card.setPadding(dp(14), dp(12), dp(14), dp(14));

            TextView title = new TextView(activity);
            title.setText(att.label);
            title.setTextColor(p.tokens.accentText);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            title.setTypeface(mediumTf);
            title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            card.addView(title, UiSheetComponents.matchWrap());

            if (!TextUtils.isEmpty(att.previewText)) {
                TextView body = new TextView(activity);
                body.setText(att.previewText);
                body.setTextColor(p.textSecondary);
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                body.setLineSpacing(dp(2), 1f);
                body.setTextIsSelectable(true);
                body.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                body.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bLp.topMargin = dp(8);
                card.addView(body, bLp);
            }

            if (att.removable && activeContextChips.contains(att)) {
                float r = dp(12);
                TextView detachBtn = new TextView(activity);
                detachBtn.setText(Translator.get(Keys.AiDeleteAction));
                detachBtn.setTextColor(errorColor);
                detachBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                detachBtn.setTypeface(mediumTf);
                detachBtn.setGravity(Gravity.CENTER);
                detachBtn.setMinimumHeight(dp(42));
                detachBtn.setPadding(dp(14), dp(10), dp(14), dp(10));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(ContrastGuard.withAlpha(errorColor, p.light ? 26 : 40));
                bg.setCornerRadius(r);
                detachBtn.setBackground(bg);
                detachBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
                UiDesign.attachPressScale(detachBtn);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dLp.topMargin = dp(12);
                detachBtn.setOnClickListener(v -> {
                    activeContextChips.remove(att);
                    if (!TextUtils.isEmpty(att.previewText)) {
                        if (!removedContextPreviews.contains(att.previewText)) {
                            removedContextPreviews.add(att.previewText);
                        }
                        stripRemovedContextFromHistory(att.previewText);
                    }
                    rebuildContextChips();
                    if (!streaming) {
                        renderExistingTurns(history.size());
                    }
                    sheet.popPage();
                    showToast(Translator.get(Keys.AiContextRemoved), false);
                });
                card.addView(detachBtn, dLp);
            }
            page.addView(card, UiSheetComponents.matchWrap());
        }

        private void stripRemovedContextFromHistory(String preview) {
            if (TextUtils.isEmpty(preview)) return;
            for (int i = 0; i < history.size(); i++) {
                AiMessage msg = history.get(i);
                if (msg == null || !AiMessage.ROLE_USER.equals(msg.role) || TextUtils.isEmpty(msg.text)) {
                    continue;
                }
                String cleaned = stripRemovedContextFromText(msg.text, preview);
                if (!cleaned.equals(msg.text)) {
                    history.set(i, msg.hasImage()
                            ? AiMessage.userWithImage(cleaned, msg.imageBase64, msg.imageMimeType)
                            : AiMessage.user(cleaned));
                }
            }
        }

        private String applyRemovedContexts(String text) {
            if (TextUtils.isEmpty(text) || removedContextPreviews.isEmpty()) return text;
            String out = text;
            for (String preview : removedContextPreviews) {
                out = stripRemovedContextFromText(out, preview);
            }
            return out;
        }

        private static String stripRemovedContextFromText(String text, String preview) {
            if (TextUtils.isEmpty(text) || TextUtils.isEmpty(preview)) return text;
            String target = "Recent chat context:\n" + preview + "\n\nTarget message:\n";
            if (text.contains(target)) {
                return text.replace(target, "").trim();
            }
            String prefixed = "Recent chat context:\n" + preview + "\n\n";
            if (text.contains(prefixed)) {
                return text.replace(prefixed, "").trim();
            }
            if (text.contains(preview)) {
                return text.replace(preview, "").replaceAll("\n{3,}", "\n\n").trim();
            }
            return text;
        }

        private void rebuildActionChips() {
            if (actionChipsRow == null) return;
            actionChipsRow.removeAllViews();
            for (int i = 0; i < spec.switchableActions.size(); i++) {
                final ActionOption opt = spec.switchableActions.get(i);
                boolean selected = opt.id.equals(activeActionId);
                TextView chip = createPillChip(opt.title, selected);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.setMarginStart(dp(6));
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    switchAction(opt);
                });
                actionChipsRow.addView(chip, lp);
            }
        }

        private void switchAction(ActionOption opt) {
            if (opt == null) return;
            if (isDialogPrivacyBlocked(spec.account, spec.dialogId, opt.taskSlot)) {
                cancelActiveStream();
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return;
            }
            cancelActiveStream();
            activeActionId = opt.id;
            activeSystemPrompt = opt.systemPrompt;
            activeSlot = opt.taskSlot;
            AiResolvedModel slotModel = AiConfig.resolveModel(activeSlot);
            if (slotModel != null && slotModel.isReady()) {
                activeModel = slotModel;
                refreshProfileChip();
            }
            sheet.setRootHeader(opt.title, spec.subtitle);
            rebuildActionChips();

            // Rebuild initial user message if a builder was provided, preserving any image attachment
            AiMessage firstUser = null;
            for (AiMessage m : spec.initialMessages) {
                if (AiMessage.ROLE_USER.equals(m.role)) {
                    firstUser = m;
                    break;
                }
            }
            String newPrompt = spec.actionUserPromptBuilder != null
                    ? spec.actionUserPromptBuilder.apply(opt)
                    : (firstUser != null ? firstUser.text : "");
            newPrompt = applyRemovedContexts(newPrompt);
            history.clear();
            if (firstUser != null && firstUser.hasImage()) {
                history.add(AiMessage.userWithImage(newPrompt, firstUser.imageBase64, firstUser.imageMimeType));
            } else if (!TextUtils.isEmpty(newPrompt)) {
                history.add(AiMessage.user(newPrompt));
            }
            conversationContainer.removeAllViews();
            if (activeModel == null || !activeModel.isReady()) {
                renderNotConfiguredCard();
                return;
            }
            renderExistingTurns(history.size());
            if (!history.isEmpty()) {
                streamForCurrentHistory();
            }
        }

        private void buildConversationBody() {
            conversationContainer = new LinearLayout(activity);
            conversationContainer.setOrientation(LinearLayout.VERTICAL);
            sheet.content.addView(conversationContainer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private void buildPinnedFooter() {
            LinearLayout footerCol = new LinearLayout(activity);
            footerCol.setOrientation(LinearLayout.VERTICAL);

            // Row 1: Inline Per-Turn Controls (Reasoning / Tools / Session Params)
            HorizontalScrollView ctrlHsv = new HorizontalScrollView(activity);
            ctrlHsv.setHorizontalScrollBarEnabled(false);
            ctrlHsv.setFillViewport(true);
            LinearLayout ctrlRow = new LinearLayout(activity);
            ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
            ctrlRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

            reasoningChipTv = createPillChip("", false);
            reasoningChipTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            reasoningChipTv.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                cycleReasoningOverride();
            });
            ctrlRow.addView(reasoningChipTv);

            if (hasAnyToolRuntime()) {
                webChipTv = createPillChip("", webSearchEnabled);
                webChipTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                wLp.setMarginStart(dp(6));
                webChipTv.setOnClickListener(v -> {
                    if (isToolsPrivacyBlocked(spec.account, spec.dialogId)) {
                        webSearchEnabled = false;
                        syncInlineControlChips();
                        showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                        return;
                    }
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    webSearchEnabled = !webSearchEnabled;
                    syncInlineControlChips();
                });
                ctrlRow.addView(webChipTv, wLp);
            }

            paramsChipTv = createPillChip("", false);
            paramsChipTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.setMarginStart(dp(6));
            paramsChipTv.setOnClickListener(v -> openSessionParamsSubPage());
            ctrlRow.addView(paramsChipTv, pLp);

            syncInlineControlChips();
            ctrlHsv.addView(ctrlRow, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chLp.bottomMargin = dp(7);
            footerCol.addView(ctrlHsv, chLp);

            // Row 2: Input EditText + Send / Stop button
            LinearLayout footerRow = new LinearLayout(activity);
            footerRow.setOrientation(LinearLayout.HORIZONTAL);
            footerRow.setGravity(Gravity.CENTER_VERTICAL);

            followUpEt = new EditText(activity);
            followUpEt.setHint(Translator.get(Keys.AiFollowUpHint));
            followUpEt.setHintTextColor(p.textMuted);
            followUpEt.setTextColor(p.textPrimary);
            followUpEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            // Omit TYPE_TEXT_FLAG_MULTI_LINE + disable horizontal scrolling so IME shows Send while wrapping up to 3 lines
            followUpEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            followUpEt.setHorizontallyScrolling(false);
            followUpEt.setMaxLines(3);
            followUpEt.setImeOptions(EditorInfo.IME_ACTION_SEND);
            followUpEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            followUpEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            followUpEt.setMinimumHeight(dp(42));
            followUpEt.setPadding(dp(12), dp(9), dp(12), dp(9));
            followUpEt.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(16)));
            followUpEt.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    submitFollowUp();
                    return true;
                }
                return false;
            });
            footerRow.addView(followUpEt, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            sendBtnTv = new TextView(activity);
            sendBtnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            sendBtnTv.setTypeface(mediumTf);
            sendBtnTv.setGravity(Gravity.CENTER);
            sendBtnTv.setSingleLine(true);
            sendBtnTv.setEllipsize(TextUtils.TruncateAt.END);
            sendBtnTv.setMinimumHeight(dp(42));
            sendBtnTv.setMinimumWidth(dp(56));
            sendBtnTv.setPadding(dp(16), dp(10), dp(16), dp(10));
            UiDesign.attachPressScale(sendBtnTv);
            syncSendButton();

            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.setMarginStart(dp(8));
            sendBtnTv.setOnClickListener(v -> {
                if (streaming) {
                    stopActiveStreamByUser();
                } else {
                    submitFollowUp();
                }
            });
            footerRow.addView(sendBtnTv, sLp);

            footerCol.addView(footerRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            sheet.addPinnedFooter(footerCol, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private void cycleReasoningOverride() {
            String[] cycle = new String[]{
                    null,
                    AiModelEntry.REASONING_OFF,
                    AiModelEntry.REASONING_LOW,
                    AiModelEntry.REASONING_MEDIUM,
                    AiModelEntry.REASONING_HIGH
            };
            int cur = 0;
            for (int i = 0; i < cycle.length; i++) {
                if ((cycle[i] == null && sessionReasoningOverride == null)
                        || (cycle[i] != null && cycle[i].equals(sessionReasoningOverride))) {
                    cur = i;
                    break;
                }
            }
            sessionReasoningOverride = cycle[(cur + 1) % cycle.length];
            syncInlineControlChips();
        }

        private void syncInlineControlChips() {
            if (reasoningChipTv != null) {
                boolean active = sessionReasoningOverride != null;
                String rLbl;
                if (AiModelEntry.REASONING_OFF.equals(sessionReasoningOverride)) {
                    rLbl = Translator.get(Keys.AiReasoningOff);
                } else if (AiModelEntry.REASONING_LOW.equals(sessionReasoningOverride)) {
                    rLbl = Translator.get(Keys.AiReasoningLow);
                } else if (AiModelEntry.REASONING_MEDIUM.equals(sessionReasoningOverride)) {
                    rLbl = Translator.get(Keys.AiReasoningMedium);
                } else if (AiModelEntry.REASONING_HIGH.equals(sessionReasoningOverride)) {
                    rLbl = Translator.get(Keys.AiReasoningHigh);
                } else {
                    rLbl = Translator.get(Keys.AiReasoningAuto);
                }
                reasoningChipTv.setText(Translator.get(Keys.AiCapReasoning) + ": " + rLbl);
                stylePillChip(reasoningChipTv, active);
            }
            if (webChipTv != null) {
                webChipTv.setText(webSearchEnabled
                        ? Translator.get(Keys.AiToolsToggleOn)
                        : Translator.get(Keys.AiToolsToggleOff));
                stylePillChip(webChipTv, webSearchEnabled);
            }
            if (paramsChipTv != null) {
                boolean hasCustom = sessionTemperatureOverride != null || sessionMaxTokensOverride != null;
                if (hasCustom) {
                    StringBuilder sb = new StringBuilder();
                    if (sessionTemperatureOverride != null) sb.append("T ").append(sessionTemperatureOverride);
                    if (sessionMaxTokensOverride != null) {
                        if (sb.length() > 0) sb.append(" \u00B7 ");
                        sb.append("Max ").append(sessionMaxTokensOverride);
                    }
                    paramsChipTv.setText(sb.toString());
                } else {
                    paramsChipTv.setText(Translator.get(Keys.AiInlineParams));
                }
                stylePillChip(paramsChipTv, hasCustom);
            }
        }

        private void openSessionParamsSubPage() {
            LinearLayout page = sheet.pushPage(Translator.get(Keys.AiSessionParamsTitle), null);
            if (page == null) return;

            LinearLayout card = UiSheetComponents.createCard(activity, p);
            card.setPadding(dp(16), dp(14), dp(16), dp(16));

            TextView tLbl = createSubPageLabel(Translator.get(Keys.AiTemperatureLabel));
            card.addView(tLbl, UiSheetComponents.matchWrap());

            EditText tempEt = createSubPageInput(
                    sessionTemperatureOverride != null ? String.valueOf(sessionTemperatureOverride) : "",
                    "Auto", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            LinearLayout.LayoutParams tLp = UiSheetComponents.matchWrap();
            tLp.topMargin = dp(4);
            card.addView(tempEt, tLp);

            TextView mLbl = createSubPageLabel(Translator.get(Keys.AiMaxTokensLabel));
            LinearLayout.LayoutParams mlLp = UiSheetComponents.matchWrap();
            mlLp.topMargin = dp(10);
            card.addView(mLbl, mlLp);

            EditText maxEt = createSubPageInput(
                    sessionMaxTokensOverride != null ? String.valueOf(sessionMaxTokensOverride) : "",
                    "Auto", InputType.TYPE_CLASS_NUMBER);
            LinearLayout.LayoutParams mLp = UiSheetComponents.matchWrap();
            mLp.topMargin = dp(4);
            card.addView(maxEt, mLp);

            TextView sLbl = createSubPageLabel(Translator.get(Keys.AiActionSystemPromptLabel));
            LinearLayout.LayoutParams slLp = UiSheetComponents.matchWrap();
            slLp.topMargin = dp(10);
            card.addView(sLbl, slLp);

            EditText sysEt = createSubPageInput(
                    activeSystemPrompt, "System prompt",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            sysEt.setMinLines(3);
            sysEt.setMaxLines(6);
            sysEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
            sysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams syLp = UiSheetComponents.matchWrap();
            syLp.topMargin = dp(4);
            card.addView(sysEt, syLp);

            LinearLayout btnRow = new LinearLayout(activity);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.END);
            LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
            brLp.topMargin = dp(14);

            TextView resetBtn = createPillChip(Translator.get(Keys.AiSessionParamsReset), false);
            resetBtn.setOnClickListener(v -> {
                sessionReasoningOverride = null;
                sessionTemperatureOverride = null;
                sessionMaxTokensOverride = null;
                activeSystemPrompt = spec.systemPrompt;
                syncInlineControlChips();
                sheet.popPage();
            });
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.setMarginEnd(dp(8));
            btnRow.addView(resetBtn, rLp);

            TextView applyBtn = createPrimaryButton(Translator.get(Keys.AiSaveProfile));
            applyBtn.setOnClickListener(v -> {
                String ts = tempEt.getText() != null ? tempEt.getText().toString().trim() : "";
                if (ts.isEmpty()) {
                    sessionTemperatureOverride = null;
                } else {
                    try { sessionTemperatureOverride = Float.parseFloat(ts); } catch (Throwable ignored) {}
                }
                String ms = maxEt.getText() != null ? maxEt.getText().toString().trim() : "";
                if (ms.isEmpty()) {
                    sessionMaxTokensOverride = null;
                } else {
                    try { sessionMaxTokensOverride = Integer.parseInt(ms); } catch (Throwable ignored) {}
                }
                activeSystemPrompt = sysEt.getText() != null ? sysEt.getText().toString().trim() : "";
                syncInlineControlChips();
                sheet.popPage();
            });
            btnRow.addView(applyBtn);
            card.addView(btnRow, brLp);

            page.addView(card, UiSheetComponents.matchWrap());
        }

        private TextView createSubPageLabel(String text) {
            TextView lbl = new TextView(activity);
            lbl.setText(text);
            lbl.setTextColor(p.textSecondary);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            lbl.setTypeface(mediumTf);
            lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            return lbl;
        }

        private EditText createSubPageInput(String initial, String hint, int inputType) {
            EditText et = new EditText(activity);
            et.setText(initial != null ? initial : "");
            et.setHint(hint);
            et.setHintTextColor(p.textMuted);
            et.setTextColor(p.textPrimary);
            et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            et.setInputType(inputType);
            et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            et.setMinimumHeight(dp(42));
            et.setPadding(dp(12), dp(9), dp(12), dp(9));
            et.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(10)));
            return et;
        }

        private TextView createPrimaryButton(String text) {
            float r = dp(12);
            TextView btn = new TextView(activity);
            btn.setText(text);
            btn.setTextColor(p.tokens.onAccentText);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            btn.setTypeface(mediumTf);
            btn.setGravity(Gravity.CENTER);
            btn.setSingleLine(true);
            btn.setEllipsize(TextUtils.TruncateAt.END);
            btn.setMinimumHeight(dp(42));
            btn.setPadding(dp(16), dp(10), dp(16), dp(10));
            btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
            btn.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
            UiDesign.attachPressScale(btn);
            return btn;
        }

        private void syncSendButton() {
            if (sendBtnTv == null) return;
            float r = dp(16);
            if (streaming) {
                int stopBgColor = p.tokens.dangerRed;
                int stopFg = ContrastGuard.bestOnColor(stopBgColor);
                sendBtnTv.setText(Translator.get(Keys.AiStop));
                sendBtnTv.setTextColor(stopFg);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(r);
                bg.setColor(stopBgColor);
                sendBtnTv.setBackground(bg);
                sendBtnTv.setForeground(UiDesign.createPillRippleOverlay(
                        ContrastGuard.withAlpha(stopFg, 46), r));
            } else {
                sendBtnTv.setText(Translator.get(Keys.AiSend));
                sendBtnTv.setTextColor(p.tokens.onAccentText);
                sendBtnTv.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
                sendBtnTv.setForeground(UiDesign.createPillRippleOverlay(
                        ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
            }
        }

        private void submitFollowUp() {
            if (streaming || followUpEt == null) return;
            String q = followUpEt.getText() != null ? followUpEt.getText().toString().trim() : "";
            if (q.isEmpty()) return;

            if (isDialogPrivacyBlocked(spec.account, spec.dialogId, activeSlot)) {
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return;
            }

            if (activeModel == null || !activeModel.isReady()) {
                activeModel = AiConfig.resolveModel(activeSlot);
                refreshProfileChip();
            }
            if (activeModel == null || !activeModel.isReady()) {
                showToast(Translator.get(Keys.AiNotConfiguredTitle), true);
                return;
            }

            followUpEt.setText("");
            int userIdx = history.size();
            AiMessage userMsg = AiMessage.user(q);
            history.add(userMsg);
            conversationContainer.addView(buildUserTurnView(userIdx, userMsg, false));
            sheet.scrollToBottom(true);
            streamForCurrentHistory();
        }

        private void renderExistingTurns(int count) {
            conversationContainer.removeAllViews();
            int limit = Math.min(count, history.size());
            for (int i = 0; i < limit; i++) {
                AiMessage msg = history.get(i);
                if (AiMessage.ROLE_USER.equals(msg.role)) {
                    boolean collapseIfLong = (i == 0);
                    conversationContainer.addView(buildUserTurnView(i, msg, collapseIfLong));
                } else {
                    AssistantTurnCard card = createAssistantCard(i);
                    card.setCompletedStatic(msg.text);
                    conversationContainer.addView(card.root);
                }
            }
        }

        private void renderNotConfiguredCard() {
            conversationContainer.removeAllViews();
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            card.setPadding(dp(16), dp(16), dp(16), dp(16));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(10);
            card.setLayoutParams(clp);

            TextView title = new TextView(activity);
            title.setText(Translator.get(Keys.AiNotConfiguredTitle));
            title.setTextColor(p.textPrimary);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            title.setTypeface(mediumTf);
            title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            card.addView(title, UiSheetComponents.matchWrap());

            TextView desc = new TextView(activity);
            desc.setText(Translator.get(Keys.AiNotConfiguredDesc));
            desc.setTextColor(p.textSecondary);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            desc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            desc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(6);
            card.addView(desc, dlp);

            TextView btn = createPrimaryButton(Translator.get(Keys.AiOpenPlatform));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(12);
            btn.setOnClickListener(v -> AiPlatformSheet.show(activity, p, () -> {
                AiResolvedModel resolved = AiConfig.resolveModel(activeSlot);
                if (resolved != null && resolved.isReady()) {
                    activeModel = resolved;
                    refreshProfileChip();
                    conversationContainer.removeAllViews();
                    renderExistingTurns(history.size());
                    if (!history.isEmpty() && AiMessage.ROLE_USER.equals(history.get(history.size() - 1).role)) {
                        streamForCurrentHistory();
                    }
                }
            }));
            card.addView(btn, blp);

            conversationContainer.addView(card);
        }

        private View buildUserTurnView(int turnIndex, AiMessage msg, boolean collapseIfLong) {
            LinearLayout wrap = new LinearLayout(activity);
            wrap.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.bottomMargin = dp(8);
            wrap.setLayoutParams(wlp);

            wrap.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(12)));
            wrap.setPadding(dp(12), dp(6), dp(6), dp(6));

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            String displayText = msg.text != null ? msg.text.trim() : "";
            if (msg.hasImage()) {
                displayText = displayText.isEmpty() ? "[Image]" : ("[Image] " + displayText);
            }

            final TextView tv = new TextView(activity);
            tv.setTextColor(p.textSecondary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            tv.setLineSpacing(dp(2), 1f);
            tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            tv.setPadding(0, dp(4), 0, dp(4));

            if (collapseIfLong && displayText.length() > COLLAPSE_USER_PREVIEW_CHARS) {
                final String full = displayText;
                final String collapsed = String.format(Locale.US, Translator.get(Keys.AiContextPreview), full.length());
                final boolean[] expanded = {false};
                tv.setText(collapsed);
                tv.setTypeface(mediumTf);
                tv.setOnClickListener(v -> {
                    expanded[0] = !expanded[0];
                    tv.setText(expanded[0] ? full : collapsed);
                    tv.setTypeface(expanded[0] ? Typeface.DEFAULT : mediumTf);
                });
            } else {
                tv.setText(displayText);
            }
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView editBtn = new TextView(activity);
            editBtn.setText("\u270E");
            editBtn.setTextColor(p.textMuted);
            editBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            editBtn.setGravity(Gravity.CENTER);
            editBtn.setMinimumWidth(dp(40));
            editBtn.setMinimumHeight(dp(40));
            editBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(20)));
            UiDesign.attachPressScale(editBtn);
            editBtn.setOnClickListener(v -> openEditUserPromptSubPage(turnIndex));
            LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(dp(40), dp(40));
            editLp.setMarginStart(dp(4));
            row.addView(editBtn, editLp);

            wrap.addView(row);
            return wrap;
        }

        private void openEditUserPromptSubPage(int turnIndex) {
            if (turnIndex < 0 || turnIndex >= history.size()) return;
            AiMessage orig = history.get(turnIndex);
            if (!AiMessage.ROLE_USER.equals(orig.role)) return;

            LinearLayout page = sheet.pushPage(Translator.get(Keys.AiEditPromptTitle), null);
            if (page == null) return;

            LinearLayout card = UiSheetComponents.createCard(activity, p);
            card.setPadding(dp(16), dp(14), dp(16), dp(16));

            EditText editEt = createSubPageInput(
                    orig.text, Translator.get(Keys.AiFollowUpHint),
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            editEt.setMinLines(3);
            editEt.setMaxLines(10);
            editEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
            editEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            card.addView(editEt, UiSheetComponents.matchWrap());

            TextView resendBtn = createPrimaryButton(Translator.get(Keys.AiEditResend));
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            rLp.topMargin = dp(12);
            resendBtn.setOnClickListener(v -> {
                String updated = editEt.getText() != null ? editEt.getText().toString().trim() : "";
                if (updated.isEmpty()) return;
                sheet.popPage();
                cancelActiveStream();
                while (history.size() > turnIndex) {
                    history.remove(history.size() - 1);
                }
                history.add(orig.hasImage()
                        ? AiMessage.userWithImage(updated, orig.imageBase64, orig.imageMimeType)
                        : AiMessage.user(updated));
                renderExistingTurns(history.size());
                streamForCurrentHistory();
            });
            card.addView(resendBtn, rLp);
            page.addView(card, UiSheetComponents.matchWrap());
        }

        private void switchModelAndRetryTurn(int assistantIndex) {
            AiModelRef currentRef = activeModel != null ? activeModel.toRef() : null;
            AiModelPickerPage.push(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.AiTryAnotherModel),
                    currentRef, null, true, picked -> {
                        if (picked == null || picked.isEmpty()) return;
                        AiResolvedModel resolved = AiConfig.resolveModel(picked);
                        if (resolved == null || !resolved.isReady()) return;
                        activeModel = resolved;
                        AiConfig.recordRecentModel(picked);
                        refreshProfileChip();
                        retryFromTurn(assistantIndex);
                    });
        }

        private void trimContextAndRetryTurn(int assistantIndex) {
            cancelActiveStream();
            while (history.size() > assistantIndex) {
                history.remove(history.size() - 1);
            }
            if (history.size() > 2) {
                AiMessage latest = history.get(history.size() - 1);
                history.clear();
                history.add(latest);
            } else if (!history.isEmpty()) {
                AiMessage last = history.get(history.size() - 1);
                if (last.text != null && last.text.length() > 1600) {
                    String trimmed = last.text.substring(0, last.text.length() / 2) + "\n...[trimmed]";
                    history.set(history.size() - 1, last.hasImage()
                            ? AiMessage.userWithImage(trimmed, last.imageBase64, last.imageMimeType)
                            : AiMessage.user(trimmed));
                }
            }
            renderExistingTurns(history.size());
            if (!history.isEmpty()) {
                streamForCurrentHistory();
            }
        }

        private void streamForCurrentHistory() {
            cancelActiveStream();
            if (isDialogPrivacyBlocked(spec.account, spec.dialogId, activeSlot)) {
                webSearchEnabled = false;
                syncInlineControlChips();
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return;
            }
            if (activeModel == null || !activeModel.isReady()) {
                renderNotConfiguredCard();
                return;
            }

            final long gen = streamGen.incrementAndGet();
            streaming = true;
            syncSendButton();

            final int assistantHistoryIndex = history.size();
            final AssistantTurnCard card = createAssistantCard(assistantHistoryIndex);
            conversationContainer.addView(card.root);
            sheet.scrollToBottom(true);

            final List<AiMessage> requestMessages = new ArrayList<>(history);
            final AiResolvedModel chosenModel = activeModel.copy();
            final ToolRuntimeHook activeToolHook = toolRuntimeHook;
            final boolean allowTools = webSearchEnabled && !isToolsPrivacyBlocked(spec.account, spec.dialogId);
            final boolean useNativeTools = allowTools && activeToolHook != null && activeToolHook.isAvailable();
            final long startMs = System.currentTimeMillis();

            // Live elapsed timer strictly scoped to stream generation
            final Runnable[] timerRef = new Runnable[1];
            timerRef[0] = () -> {
                if (dismissed.get() || !streaming || streamGen.get() != gen) {
                    if (activeTimerRunnable == timerRef[0]) activeTimerRunnable = null;
                    return;
                }
                double elapsedSec = (System.currentTimeMillis() - startMs) / 1000.0;
                card.updateLiveElapsed(elapsedSec);
                main.postDelayed(timerRef[0], 200L);
            };
            activeTimerRunnable = timerRef[0];
            main.postDelayed(timerRef[0], 200L);

            Runnable launchHttp = () -> {
                if (dismissed.get() || streamGen.get() != gen) return;
                if (isDialogPrivacyBlocked(spec.account, spec.dialogId, activeSlot)) {
                    stopElapsedTimer();
                    streaming = false;
                    activeHandle = null;
                    syncSendButton();
                    conversationContainer.removeView(card.root);
                    showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                    return;
                }
                AiRequest req = AiRequest.builder()
                        .model(chosenModel)
                        .taskSlot(activeSlot)
                        .systemPrompt(activeSystemPrompt)
                        .messages(requestMessages)
                        .reasoning(sessionReasoningOverride)
                        .temperature(sessionTemperatureOverride)
                        .maxTokens(sessionMaxTokensOverride)
                        .build();

                final StringBuilder textBuf = new StringBuilder();
                final StringBuilder thinkBuf = new StringBuilder();
                activeStreamingCard = card;
                activeStreamingTextBuf = textBuf;
                activeStreamingThinkBuf = thinkBuf;
                activeStreamingHistoryIndex = assistantHistoryIndex;
                final AtomicBoolean uiFlushPending = new AtomicBoolean(false);

                Runnable flushUi = () -> {
                    uiFlushPending.set(false);
                    if (dismissed.get() || streamGen.get() != gen) return;
                    String snapshotText;
                    String snapshotThink;
                    synchronized (textBuf) {
                        snapshotText = textBuf.toString();
                        snapshotThink = thinkBuf.toString();
                    }
                    boolean shouldScroll = sheet.isNearBottom(dp(120));
                    card.renderStreaming(snapshotText, snapshotThink);
                    if (shouldScroll) {
                        sheet.scrollToBottom(false);
                    }
                };

                AiStreamListener streamCb = new AiStreamListener() {
                    @Override
                    public void onToolStep(AiToolStepEvent step) {
                        if (dismissed.get() || streamGen.get() != gen || step == null) return;
                        main.post(() -> {
                            if (dismissed.get() || streamGen.get() != gen) return;
                            card.upsertToolStep(step);
                            if (sheet.isNearBottom(dp(140))) {
                                sheet.scrollToBottom(false);
                            }
                        });
                    }

                    @Override
                    public void onThinking(String thoughtDelta) {
                        if (dismissed.get() || streamGen.get() != gen
                                || thoughtDelta == null || thoughtDelta.isEmpty()) return;
                        synchronized (textBuf) {
                            thinkBuf.append(thoughtDelta);
                        }
                        if (uiFlushPending.compareAndSet(false, true)) {
                            main.postDelayed(flushUi, COALESCE_MS);
                        }
                    }

                    @Override
                    public void onDelta(String textDelta) {
                        if (dismissed.get() || streamGen.get() != gen
                                || textDelta == null || textDelta.isEmpty()) return;
                        synchronized (textBuf) {
                            textBuf.append(textDelta);
                        }
                        if (uiFlushPending.compareAndSet(false, true)) {
                            main.postDelayed(flushUi, COALESCE_MS);
                        }
                    }

                    @Override
                    public void onComplete(AiResponse response) {
                        if (dismissed.get() || streamGen.get() != gen) return;
                        main.post(() -> {
                            if (dismissed.get() || streamGen.get() != gen) return;
                            stopElapsedTimer();
                            streaming = false;
                            activeHandle = null;
                            syncSendButton();
                            String rawFinalText;
                            String rawFinalThink;
                            synchronized (textBuf) {
                                rawFinalText = response != null && !TextUtils.isEmpty(response.text)
                                        ? response.text : textBuf.toString();
                                rawFinalThink = response != null && !TextUtils.isEmpty(response.thinking)
                                        ? response.thinking : thinkBuf.toString();
                            }
                            String finalText = AiModelUtil.stripLeakedNonceTags(rawFinalText).trim();
                            String finalThink = AiModelUtil.stripLeakedNonceTags(rawFinalThink).trim();
                            if (assistantHistoryIndex == history.size()) {
                                history.add(AiMessage.assistant(finalText));
                            } else if (assistantHistoryIndex < history.size()) {
                                history.set(assistantHistoryIndex, AiMessage.assistant(finalText));
                            }
                            activeStreamingCard = null;
                            activeStreamingTextBuf = null;
                            activeStreamingThinkBuf = null;
                            activeStreamingHistoryIndex = -1;
                            boolean shouldScroll = sheet.isNearBottom(dp(160));
                            card.renderComplete(finalText, finalThink, response);
                            if (shouldScroll) {
                                sheet.scrollToBottom(false);
                            }
                        });
                    }

                    @Override
                    public void onError(Throwable error) {
                        if (dismissed.get() || streamGen.get() != gen) return;
                        main.post(() -> {
                            if (dismissed.get() || streamGen.get() != gen) return;
                            stopElapsedTimer();
                            streaming = false;
                            activeHandle = null;
                            syncSendButton();
                            String partial;
                            synchronized (textBuf) {
                                partial = AiModelUtil.stripLeakedNonceTags(textBuf.toString());
                            }
                            activeStreamingCard = null;
                            activeStreamingTextBuf = null;
                            activeStreamingThinkBuf = null;
                            activeStreamingHistoryIndex = -1;
                            card.renderError(partial, error);
                        });
                    }
                };

                activeHandle = useNativeTools
                        ? activeToolHook.streamWithTools(req, streamCb)
                        : AiHttpClient.stream(req, streamCb);
            };

            launchHttp.run();
        }

        private void stopElapsedTimer() {
            if (activeTimerRunnable != null) {
                main.removeCallbacks(activeTimerRunnable);
                activeTimerRunnable = null;
            }
        }

        private void cancelActiveStream() {
            streamGen.incrementAndGet();
            stopElapsedTimer();
            AiCallHandle h = activeHandle;
            activeHandle = null;
            activeStreamingCard = null;
            activeStreamingTextBuf = null;
            activeStreamingThinkBuf = null;
            activeStreamingHistoryIndex = -1;
            if (h != null) h.cancel();
            if (streaming) {
                streaming = false;
                syncSendButton();
            }
        }

        private void stopActiveStreamByUser() {
            AssistantTurnCard card = activeStreamingCard;
            StringBuilder tBuf = activeStreamingTextBuf;
            StringBuilder thBuf = activeStreamingThinkBuf;
            int histIdx = activeStreamingHistoryIndex;
            String partialText = "";
            String partialThink = "";
            if (tBuf != null) {
                synchronized (tBuf) {
                    partialText = tBuf.toString();
                    partialThink = thBuf != null ? thBuf.toString() : "";
                }
            }
            cancelActiveStream();
            String cleanText = AiModelUtil.stripLeakedNonceTags(partialText).trim();
            String cleanThink = AiModelUtil.stripLeakedNonceTags(partialThink).trim();
            if (!cleanText.isEmpty() && histIdx >= 0) {
                if (histIdx == history.size()) {
                    history.add(AiMessage.assistant(cleanText));
                } else if (histIdx < history.size()) {
                    history.set(histIdx, AiMessage.assistant(cleanText));
                }
            }
            if (card != null && !card.finished) {
                card.renderStopped(cleanText, cleanThink);
            }
        }

        private void retryFromTurn(int assistantIndex) {
            cancelActiveStream();
            while (history.size() > assistantIndex) {
                history.remove(history.size() - 1);
            }
            renderExistingTurns(history.size());
            if (!history.isEmpty()) {
                streamForCurrentHistory();
            }
        }

        private AssistantTurnCard createAssistantCard(int assistantIndex) {
            return new AssistantTurnCard(assistantIndex);
        }

        private void openProfilePickerSubPage() {
            AiModelRef currentRef = activeModel != null ? activeModel.toRef() : null;
            AiModelPickerPage.push(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.AiPickModelTitle),
                    currentRef, null, true, picked -> {
                        if (picked == null || picked.isEmpty()) return;
                        AiResolvedModel resolved = AiConfig.resolveModel(picked);
                        if (resolved == null || !resolved.isReady()) return;
                        activeModel = resolved;
                        AiConfig.recordRecentModel(picked);
                        refreshProfileChip();
                        if (!streaming && !history.isEmpty()
                                && AiMessage.ROLE_USER.equals(history.get(history.size() - 1).role)) {
                            streamForCurrentHistory();
                        }
                    });
        }

        private String formatProfileChipLabel() {
            if (activeModel == null) return Translator.get(Keys.AiStatusUnconfigured) + " \u25BE";
            return activeModel.getDisplayLabel() + " \u25BE";
        }

        private void refreshProfileChip() {
            if (profileChipTv != null) {
                profileChipTv.setText(formatProfileChipLabel());
            }
        }

        private TextView createPillChip(String label, boolean active) {
            TextView tv = new TextView(activity);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tv.setTypeface(mediumTf);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setMinimumHeight(dp(40));
            tv.setPadding(dp(12), dp(8), dp(12), dp(8));
            stylePillChip(tv, active);
            tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(14)));
            UiDesign.attachPressScale(tv);
            return tv;
        }

        private void stylePillChip(TextView tv, boolean active) {
            float r = dp(14);
            if (active) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(r);
                bg.setColor(p.nativeChipBg);
                bg.setStroke(Math.max(1, dp(1f)), p.nativeChipBorder);
                tv.setBackground(bg);
                tv.setTextColor(p.tokens.accentText);
            } else {
                tv.setBackground(UiDesign.createPillDrawable(p, r));
                tv.setTextColor(p.textSecondary);
            }
        }

        private void copyToClipboard(String text) {
            if (TextUtils.isEmpty(text)) return;
            try {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("TeleVip Next AI", text));
                    showToast(Translator.get(Keys.AiCopied), false);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        private void handleCitationTap(int msgId) {
            if (spec.onCitationClick == null || msgId <= 0) return;
            final IntConsumer cb = spec.onCitationClick;
            final Runnable jump = () -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                try {
                    cb.accept(msgId);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            };
            sheet.dismiss();
            // Post on activity decor view (not sheet's main handler) so onDismiss cleanup never cancels the jump
            View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
            if (decor != null) {
                decor.postDelayed(jump, 140L);
            } else {
                new Handler(Looper.getMainLooper()).postDelayed(jump, 140L);
            }
        }

        private void showToast(String message, boolean isErr) {
            if (dismissed.get() || TextUtils.isEmpty(message)) return;
            toastView.animate().cancel();
            if (hideToastRef[0] != null) {
                main.removeCallbacks(hideToastRef[0]);
                hideToastRef[0] = null;
            }
            if (isErr) {
                int errBg = p.tokens.dangerRed;
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(20));
                bg.setColor(errBg);
                toastView.setBackground(bg);
                toastView.setTextColor(ContrastGuard.bestOnColor(errBg));
                int slidePx = dp(12);
                toastView.setText(message);
                toastView.setVisibility(View.VISIBLE);
                toastView.setAlpha(0f);
                toastView.setTranslationY(slidePx);
                toastView.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(180)
                        .start();
                Runnable hide = () -> {
                    if (dismissed.get()) return;
                    toastView.animate()
                            .alpha(0f)
                            .translationY(slidePx)
                            .setDuration(160)
                            .withEndAction(() -> toastView.setVisibility(View.GONE))
                            .start();
                };
                hideToastRef[0] = hide;
                main.postDelayed(hide, 2200L);
            } else {
                toastView.setBackground(UiDesign.createFloatingToastDrawable(p, dp(20)));
                toastView.setTextColor(Color.WHITE);
                UiBottomSheet.showToast(toastView, main, hideToastRef, message);
            }
        }

        private int dp(float v) {
            return UiSheetComponents.dp(activity, v);
        }

        // =====================================================================
        // ASSISTANT TURN CARD
        // =====================================================================

        final class AssistantTurnCard {
            final int assistantIndex;
            final LinearLayout root;
            final TextView statusTv;
            final WrapChipGroup toolStepsGroup;
            final Map<String, TextView> toolStepViews = new LinkedHashMap<>();
            final TextView thinkingToggleTv;
            final TextView thinkingBodyTv;
            final TextView streamingBodyTv;
            final LinearLayout segmentsContainer;
            final LinearLayout citationsSection;
            final WrapChipGroup citationsGroup;
            final TextView metaTv;
            final WrapChipGroup actionsRow;

            String currentText = "";
            String currentThinking = "";
            boolean thinkingExpanded = false;
            boolean userToggledThinking = false;
            boolean autoCollapsedThinking = false;
            long thinkingStartMs = 0L;
            long thinkingEndMs = 0L;
            boolean finished = false;
            Throwable lastError = null;

            AssistantTurnCard(int assistantIndex) {
                this.assistantIndex = assistantIndex;

                root = UiSheetComponents.createCard(activity, p);
                root.setPadding(dp(14), dp(12), dp(14), dp(12));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(10);
                root.setLayoutParams(rlp);

                // Live status label (Thinking... / Generating...)
                statusTv = new TextView(activity);
                statusTv.setText(Translator.get(Keys.AiThinking));
                statusTv.setTextColor(p.tokens.accentText);
                statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                statusTv.setTypeface(mediumTf);
                statusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                root.addView(statusTv, UiSheetComponents.matchWrap());

                // Live Tool / MCP execution step pills
                toolStepsGroup = new WrapChipGroup(activity, 6f, 6f, rtl);
                toolStepsGroup.setVisibility(View.GONE);
                LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tslp.topMargin = dp(6);
                root.addView(toolStepsGroup, tslp);

                // Collapsible reasoning accordion ("Thinking... 3.2s" -> auto-collapses to "Thought for 3.2s ▾")
                thinkingToggleTv = new TextView(activity);
                thinkingToggleTv.setTextColor(p.textMuted);
                thinkingToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                thinkingToggleTv.setTypeface(mediumTf);
                thinkingToggleTv.setGravity(Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
                thinkingToggleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                thinkingToggleTv.setMinimumHeight(dp(40));
                thinkingToggleTv.setPadding(dp(8), dp(8), dp(8), dp(8));
                thinkingToggleTv.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(10)));
                UiDesign.attachPressScale(thinkingToggleTv);
                thinkingToggleTv.setVisibility(View.GONE);
                LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ttlp.topMargin = dp(4);
                root.addView(thinkingToggleTv, ttlp);

                thinkingBodyTv = new TextView(activity);
                thinkingBodyTv.setTextColor(p.textSecondary);
                thinkingBodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                thinkingBodyTv.setTypeface(Typeface.MONOSPACE);
                thinkingBodyTv.setLineSpacing(dp(2), 1f);
                thinkingBodyTv.setPadding(dp(10), dp(8), dp(10), dp(8));
                thinkingBodyTv.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(10)));
                thinkingBodyTv.setVisibility(View.GONE);
                LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tblp.topMargin = dp(6);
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
                blp.topMargin = dp(6);
                root.addView(streamingBodyTv, blp);

                // Segmented body for completed replies containing copyable code-block cards
                segmentsContainer = new LinearLayout(activity);
                segmentsContainer.setOrientation(LinearLayout.VERTICAL);
                segmentsContainer.setVisibility(View.GONE);
                LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sclp.topMargin = dp(6);
                root.addView(segmentsContainer, sclp);

                // Clickable [#msgId] citations section
                citationsSection = new LinearLayout(activity);
                citationsSection.setOrientation(LinearLayout.VERTICAL);
                citationsSection.setVisibility(View.GONE);
                LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cslp.topMargin = dp(10);
                TextView citHeader = new TextView(activity);
                citHeader.setText(Translator.get(Keys.AiCitationsLabel));
                citHeader.setTextColor(p.textMuted);
                citHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                citHeader.setTypeface(mediumTf);
                citHeader.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                citHeader.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                citationsSection.addView(citHeader, UiSheetComponents.matchWrap());

                citationsGroup = new WrapChipGroup(activity, 6f, 6f, rtl);
                LinearLayout.LayoutParams cglp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cglp.topMargin = dp(6);
                citationsSection.addView(citationsGroup, cglp);
                root.addView(citationsSection, cslp);

                // Meta info footer (model · latency · tokens)
                metaTv = new TextView(activity);
                metaTv.setTextColor(p.textMuted);
                metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                metaTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                metaTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                metaTv.setVisibility(View.GONE);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.topMargin = dp(8);
                root.addView(metaTv, mlp);

                // Wrap-aware action buttons row (Copy / Insert / Quote / Retry / Switch Model / Error Recovery)
                actionsRow = new WrapChipGroup(activity, 6f, 6f, rtl);
                actionsRow.setVisibility(View.GONE);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                alp.topMargin = dp(10);
                root.addView(actionsRow, alp);
            }

            private TextView createProseTextView() {
                TextView tv = new TextView(activity);
                tv.setTextColor(p.textPrimary);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                tv.setLineSpacing(dp(3), 1f);
                tv.setTextIsSelectable(true);
                tv.setMovementMethod(new SelectableLinkMovementMethod());
                tv.setHighlightColor(p.accentSoft);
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
                    pill = createPillChip(label, step.status != AiToolStepEvent.Status.ERROR);
                    pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                    toolStepViews.put(step.stepId, pill);
                    toolStepsGroup.addView(pill);
                } else {
                    pill.setText(label);
                    stylePillChip(pill, step.status == AiToolStepEvent.Status.DONE);
                }
                if (step.status == AiToolStepEvent.Status.ERROR) {
                    pill.setTextColor(errorColor);
                }
                if (step.status == AiToolStepEvent.Status.RUNNING) {
                    statusTv.setText(String.format(Locale.US, Translator.get(Keys.AiToolRunning), step.toolName));
                }
                if (!TextUtils.isEmpty(step.outputText)) {
                    final String outTitle = step.toolName;
                    final String outBody = step.outputText;
                    pill.setOnClickListener(v -> openToolOutputSubPage(outTitle, outBody));
                }
            }

            private void openToolOutputSubPage(String toolName, String output) {
                LinearLayout page = sheet.pushPage(Translator.get(Keys.AiToolOutputTitle), null);
                if (page == null) return;
                LinearLayout card = UiSheetComponents.createCard(activity, p);
                card.setPadding(dp(14), dp(12), dp(14), dp(14));

                TextView h = new TextView(activity);
                h.setText(toolName);
                h.setTextColor(p.tokens.accentText);
                h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                h.setTypeface(mediumTf);
                h.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                h.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                card.addView(h, UiSheetComponents.matchWrap());

                TextView b = new TextView(activity);
                b.setText(output);
                b.setTextColor(p.textSecondary);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                b.setLineSpacing(dp(2), 1f);
                b.setTextIsSelectable(true);
                b.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                b.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
                blp.topMargin = dp(8);
                card.addView(b, blp);

                page.addView(card, UiSheetComponents.matchWrap());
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
                            currentText, p,
                            spec.onCitationClick != null ? SessionController.this::handleCitationTap : null,
                            density));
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
                statusTv.setTextColor(p.textMuted);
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
                statusTv.setTextColor(errorColor);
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
                IntConsumer citCb = spec.onCitationClick != null ? SessionController.this::handleCitationTap : null;
                if (!hasCodeBlock) {
                    segmentsContainer.setVisibility(View.GONE);
                    streamingBodyTv.setVisibility(View.VISIBLE);
                    streamingBodyTv.setText(AiMarkdownFormatter.format(markdown, p, citCb, density));
                    return;
                }

                streamingBodyTv.setVisibility(View.GONE);
                segmentsContainer.removeAllViews();
                segmentsContainer.setVisibility(View.VISIBLE);

                for (int i = 0; i < segs.size(); i++) {
                    AiMarkdownFormatter.Segment seg = segs.get(i);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) lp.topMargin = dp(8);
                    if (seg.isCode) {
                        segmentsContainer.addView(buildCodeBlockCard(seg.language, seg.code), lp);
                    } else {
                        TextView tv = createProseTextView();
                        tv.setText(AiMarkdownFormatter.formatBlocks(seg.proseBlocks, p, citCb, density));
                        segmentsContainer.addView(tv, lp);
                    }
                }
            }

            private View buildCodeBlockCard(String language, String code) {
                LinearLayout box = new LinearLayout(activity);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(10)));

                // Header bar: [lang]  ....  [Copy]
                LinearLayout hdr = new LinearLayout(activity);
                hdr.setOrientation(LinearLayout.HORIZONTAL);
                hdr.setGravity(Gravity.CENTER_VERTICAL);
                hdr.setPadding(dp(12), dp(4), dp(8), dp(4));

                TextView langTv = new TextView(activity);
                langTv.setText(!TextUtils.isEmpty(language) ? language : "code");
                langTv.setTextColor(p.textMuted);
                langTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                langTv.setTypeface(mediumTf);
                langTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                langTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                hdr.addView(langTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                float copyR = dp(10);
                TextView copyCodeBtn = new TextView(activity);
                copyCodeBtn.setText(Translator.get(Keys.AiCopy));
                copyCodeBtn.setTextColor(p.tokens.accentText);
                copyCodeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                copyCodeBtn.setTypeface(mediumTf);
                copyCodeBtn.setGravity(Gravity.CENTER);
                copyCodeBtn.setMinimumHeight(dp(40));
                copyCodeBtn.setMinimumWidth(dp(48));
                copyCodeBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
                GradientDrawable cBg = new GradientDrawable();
                cBg.setColor(p.accentSoft);
                cBg.setCornerRadius(copyR);
                copyCodeBtn.setBackground(cBg);
                copyCodeBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, copyR));
                UiDesign.attachPressScale(copyCodeBtn);
                copyCodeBtn.setOnClickListener(v -> copyToClipboard(code));
                hdr.addView(copyCodeBtn);
                box.addView(hdr, UiSheetComponents.matchWrap());

                View divider = new View(activity);
                divider.setBackgroundColor(p.divider);
                box.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.75f))));

                HorizontalScrollView hsv = new HorizontalScrollView(activity);
                hsv.setHorizontalScrollBarEnabled(false);
                TextView codeTv = new TextView(activity);
                codeTv.setText(code);
                codeTv.setTextColor(p.textPrimary);
                codeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                codeTv.setTypeface(Typeface.MONOSPACE);
                codeTv.setLineSpacing(dp(2), 1f);
                codeTv.setTextIsSelectable(true);
                codeTv.setPadding(dp(12), dp(8), dp(12), dp(10));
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
                if (spec.onCitationClick == null) return;
                List<Integer> ids = AiMarkdownFormatter.extractCitationIds(text);
                if (ids.isEmpty()) {
                    citationsSection.setVisibility(View.GONE);
                    return;
                }
                citationsGroup.removeAllViews();
                int cap = Math.min(ids.size(), 16);
                for (int i = 0; i < cap; i++) {
                    final int msgId = ids.get(i);
                    TextView chip = createPillChip("#" + msgId, true);
                    chip.setOnClickListener(v -> handleCitationTap(msgId));
                    citationsGroup.addView(chip);
                }
                citationsSection.setVisibility(View.VISIBLE);
            }

            private void populateActions(boolean hasSuccessText) {
                actionsRow.removeAllViews();
                actionsRow.setVisibility(View.VISIBLE);

                if (hasSuccessText && !TextUtils.isEmpty(currentText)) {
                    actionsRow.addView(createActionButton(Translator.get(Keys.AiCopy), false,
                            () -> copyToClipboard(currentText)));

                    if (spec.onInsertToComposer != null) {
                        actionsRow.addView(createActionButton(Translator.get(Keys.AiInsertComposer), true, () -> {
                            sheet.dismiss();
                            spec.onInsertToComposer.accept(currentText);
                        }));
                    }

                    if (spec.onInsertAsQuote != null) {
                        actionsRow.addView(createActionButton(Translator.get(Keys.AiInsertQuote), false, () -> {
                            sheet.dismiss();
                            spec.onInsertAsQuote.accept(currentText);
                        }));
                    }

                    actionsRow.addView(createActionButton(Translator.get(Keys.AiRetry), false,
                            () -> retryFromTurn(assistantIndex)));

                    actionsRow.addView(createActionButton(Translator.get(Keys.AiTryAnotherModel), false,
                            () -> switchModelAndRetryTurn(assistantIndex)));
                    return;
                }

                // Interactive Error Recovery actions
                if (lastError instanceof AiHttpClient.HttpStatusException) {
                    AiHttpClient.HttpStatusException hse = (AiHttpClient.HttpStatusException) lastError;
                    if (hse.isAuthError()) {
                        String provId = !hse.providerId.isEmpty()
                                ? hse.providerId
                                : (activeModel != null ? activeModel.getProviderId() : "");
                        actionsRow.addView(createActionButton(Translator.get(Keys.AiFixProvider), true, () ->
                                AiPlatformSheet.openProviderDirect(activity, p, provId, () -> {
                                    if (activeModel != null) {
                                        AiResolvedModel refreshed = AiConfig.resolveModel(activeModel.toRef());
                                        if (refreshed != null && refreshed.isReady()) {
                                            activeModel = refreshed;
                                            refreshProfileChip();
                                        }
                                    }
                                })));
                    } else if (hse.isContextLengthError()) {
                        actionsRow.addView(createActionButton(Translator.get(Keys.AiTrimAndRetry), true,
                                () -> trimContextAndRetryTurn(assistantIndex)));
                    }
                }

                actionsRow.addView(createActionButton(Translator.get(Keys.AiTryAnotherModel), false,
                        () -> switchModelAndRetryTurn(assistantIndex)));
                actionsRow.addView(createActionButton(Translator.get(Keys.AiRetry), false,
                        () -> retryFromTurn(assistantIndex)));
            }

            private TextView createActionButton(String label, boolean primary, Runnable onClick) {
                float r = dp(12);
                TextView btn = new TextView(activity);
                btn.setText(label);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                btn.setTypeface(mediumTf);
                btn.setGravity(Gravity.CENTER);
                btn.setSingleLine(true);
                btn.setEllipsize(TextUtils.TruncateAt.END);
                btn.setMinimumHeight(dp(40));
                btn.setPadding(dp(14), dp(8), dp(14), dp(8));
                if (primary) {
                    btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
                    btn.setTextColor(p.tokens.onAccentText);
                    btn.setForeground(UiDesign.createPillRippleOverlay(
                            ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
                } else {
                    btn.setBackground(UiDesign.createPillDrawable(p, r));
                    btn.setTextColor(p.textPrimary);
                    btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
                }
                UiDesign.attachPressScale(btn);
                btn.setOnClickListener(v -> onClick.run());
                return btn;
            }
        }
    }
}
