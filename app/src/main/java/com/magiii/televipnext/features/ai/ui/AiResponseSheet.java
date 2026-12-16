package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.TextUtils;
import android.text.TextWatcher;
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
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiRequest;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiStreamListener;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.core.AiToolStepEvent;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Reusable SSE streaming AI response bottom sheet with compact unified chrome,
 * incremental Markdown/code/table streaming, collapsible reasoning &amp; tool traces,
 * clickable {@code [#msgId]} jump-back citations, and multi-turn follow-up composer.
 */
public final class AiResponseSheet {

    private static final long COALESCE_MS = 40L;
    private static final int COLLAPSE_USER_PREVIEW_CHARS = 220;

    static void reconcileUnansweredTrailingUserTurn(List<AiMessage> history, String placeholderAssistantText) {
        if (history == null || history.isEmpty()) return;
        AiMessage last = history.get(history.size() - 1);
        if (last != null && AiMessage.ROLE_USER.equals(last.role)) {
            String fallback = (placeholderAssistantText != null && !placeholderAssistantText.trim().isEmpty())
                    ? placeholderAssistantText.trim()
                    : "[No response]";
            history.add(AiMessage.assistant(fallback));
        }
    }

    static void popTrailingAssistantTurns(List<AiMessage> history) {
        if (history == null) return;
        while (!history.isEmpty()) {
            AiMessage tail = history.get(history.size() - 1);
            if (tail == null || AiMessage.ROLE_ASSISTANT.equals(tail.role)) {
                history.remove(history.size() - 1);
            } else {
                break;
            }
        }
    }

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

    private static int resolvePrivacyAccount(int specAccount) {
        int account = specAccount;
        if (account < 0) {
            try {
                account = UserConfig.getSelectedAccount();
            } catch (Throwable ignored) {
                account = 0;
            }
        }
        return account;
    }

    static boolean isDialogLocalOnly(int specAccount, long dialogId) {
        return com.magiii.televipnext.core.privacy.PrivacyContext
                .isLocalOnlyRequired(resolvePrivacyAccount(specAccount), dialogId, true);
    }

    static boolean isModelPrivacyBlocked(int specAccount, long dialogId, AiResolvedModel concreteModel) {
        return com.magiii.televipnext.core.privacy.PrivacyContext
                .isExternalAiBlockedForModel(resolvePrivacyAccount(specAccount), dialogId, concreteModel, true);
    }

    private static boolean isToolsPrivacyBlocked(int specAccount, long dialogId) {
        return isDialogLocalOnly(specAccount, dialogId);
    }

    /**
     * Preserves full native text selection handles ({@link ArrowKeyMovementMethod}) while still
     * dispatching quick taps on {@link ClickableSpan} (citations and links).
     */
    static final class SelectableLinkMovementMethod extends ArrowKeyMovementMethod {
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
        public final boolean supportsWebSearch;

        public ActionOption(String id, String title, String systemPrompt, AiTaskSlot taskSlot) {
            this(id, title, systemPrompt, taskSlot, false);
        }

        public ActionOption(
                String id,
                String title,
                String systemPrompt,
                AiTaskSlot taskSlot,
                boolean supportsWebSearch) {
            this.id = id != null ? id : "";
            this.title = title != null ? title : "";
            this.systemPrompt = systemPrompt != null ? systemPrompt : "";
            this.taskSlot = taskSlot != null ? taskSlot : AiTaskSlot.DEFAULT_CHAT;
            this.supportsWebSearch = supportsWebSearch;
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
        public final String systemPrompt;
        public final String reasoningOverride;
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
            this.title = b.title != null && !b.title.isEmpty() ? b.title : Translator.get(Keys.AiSettings);
            this.subtitle = b.subtitle;
            this.taskSlot = b.taskSlot != null ? b.taskSlot : AiTaskSlot.DEFAULT_CHAT;
            this.systemPrompt = b.systemPrompt != null ? b.systemPrompt : "";
            this.reasoningOverride = b.reasoningOverride;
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
            private String systemPrompt = "";
            private String reasoningOverride;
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
            public Builder systemPrompt(String prompt) { this.systemPrompt = prompt; return this; }
            public Builder reasoningOverride(String mode) { this.reasoningOverride = mode; return this; }
            public Builder addContextAttachment(ContextAttachment att) {
                if (att != null && !att.label.isEmpty()) this.contextAttachments.add(att);
                return this;
            }
            public Builder addMessage(AiMessage msg) {
                if (msg != null) this.initialMessages.add(msg);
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
        AiResolvedModel launchModel = AiConfig.resolveModel(spec.taskSlot);
        if (isModelPrivacyBlocked(spec.account, spec.dialogId, launchModel)) {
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

    static final class SessionController {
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

        final List<AiMessage> history = new ArrayList<>();
        final Map<Integer, AiAssistantTurnCard.TurnMeta> turnMetaByIndex = new LinkedHashMap<>();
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
        boolean optionsTrayExpanded = false;

        AiCallHandle activeHandle;
        Runnable activeTimerRunnable;
        boolean streaming;
        AiAssistantTurnCard activeStreamingCard;
        StringBuilder activeStreamingTextBuf;
        StringBuilder activeStreamingThinkBuf;
        int activeStreamingHistoryIndex = -1;

        // UI widgets
        LinearLayout pinnedHeaderWrap;
        TextView profileChipTv;
        LinearLayout contextChipsRow;
        LinearLayout actionChipsRow;
        LinearLayout conversationContainer;
        HorizontalScrollView optionsTrayHsv;
        ImageView optionsIconIv;
        View optionsActiveDot;
        EditText followUpEt;
        TextView reasoningChipTv;
        TextView webChipTv;
        TextView paramsChipTv;
        TextView sendBtnTv;

        SessionController(Activity activity, LaunchSpec spec) {
            this.activity = activity;
            this.spec = spec;
            this.p = UiDesign.Palette.of(Theme.isLight());
            this.mediumTf = AndroidHelpers.mediumTypeface();
            this.rtl = Translator.isRtl();
            this.density = activity.getResources().getDisplayMetrics().density;
            this.errorColor = p.tokens.dangerRed;

            this.activeSlot = spec.taskSlot;
            this.activeModel = AiConfig.resolveModel(activeSlot);
            this.activeSystemPrompt = spec.systemPrompt;
            this.activeActionId = spec.activeActionId;
            this.sessionReasoningOverride = spec.reasoningOverride;
            this.webSearchEnabled = spec.webSearchInitial && !isToolsPrivacyBlocked(spec.account, spec.dialogId);
            this.history.addAll(spec.initialMessages);
            this.activeContextChips.addAll(spec.contextAttachments);

            this.sheet = UiBottomSheet.create(
                    activity, p, mediumTf, spec.title, spec.subtitle, 0.90f, 740)
                    .setFixedHeight(true);
            this.sheet.enableKeyboardInsets();
        }

        void present() {
            buildPinnedHeader();
            buildConversationBody();
            buildPinnedFooter();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                cancelActiveStream();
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
            pinnedHeaderWrap = new LinearLayout(activity);
            pinnedHeaderWrap.setOrientation(LinearLayout.VERTICAL);
            pinnedHeaderWrap.setPadding(dp(14), 0, dp(14), dp(6));

            // Row 1: Single unified horizontal strip [Model Picker pill] + [Context chips]
            HorizontalScrollView topHsv = new HorizontalScrollView(activity);
            topHsv.setHorizontalScrollBarEnabled(false);
            topHsv.setFillViewport(true);
            LinearLayout topRow = new LinearLayout(activity);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

            profileChipTv = createCompactPillChip(formatProfileChipLabel(), true);
            profileChipTv.setOnClickListener(v -> AiResponseSubPages.openProfilePicker(this));
            topRow.addView(profileChipTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            contextChipsRow = new LinearLayout(activity);
            contextChipsRow.setOrientation(LinearLayout.HORIZONTAL);
            contextChipsRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            topRow.addView(contextChipsRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            rebuildContextChips();

            topHsv.addView(topRow, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            pinnedHeaderWrap.addView(topHsv, UiSheetComponents.matchWrap());

            // Row 2 (only when present): Switchable Actions rail
            if (!spec.switchableActions.isEmpty()) {
                HorizontalScrollView hsv = new HorizontalScrollView(activity);
                hsv.setHorizontalScrollBarEnabled(false);
                hsv.setFillViewport(true);
                actionChipsRow = new LinearLayout(activity);
                actionChipsRow.setOrientation(LinearLayout.HORIZONTAL);
                actionChipsRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                hsv.addView(actionChipsRow, new HorizontalScrollView.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams hsvLp = UiSheetComponents.matchWrap();
                hsvLp.topMargin = dp(6);
                pinnedHeaderWrap.addView(hsv, hsvLp);
                rebuildActionChips();
            }

            sheet.addPinnedHeader(pinnedHeaderWrap, UiSheetComponents.matchWrap());
        }

        void rebuildContextChips() {
            if (contextChipsRow == null) return;
            contextChipsRow.removeAllViews();
            if (activeContextChips.isEmpty()) {
                contextChipsRow.setVisibility(View.GONE);
                return;
            }
            contextChipsRow.setVisibility(View.VISIBLE);
            for (ContextAttachment att : activeContextChips) {
                String text = "\uD83D\uDCCE " + att.label + (att.removable ? " \u00D7" : "");
                TextView chip = createCompactPillChip(text, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginStart(dp(6));
                chip.setOnClickListener(v -> AiResponseSubPages.openContextPreview(this, att));
                contextChipsRow.addView(chip, lp);
            }
        }

        void stripRemovedContextFromHistory(String preview) {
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
                TextView chip = createCompactPillChip(opt.title, selected);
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
            AiResolvedModel slotModel = AiConfig.resolveModel(opt.taskSlot);
            boolean localOnly = isDialogLocalOnly(spec.account, spec.dialogId);
            AiResolvedModel candidateModel = (slotModel != null && slotModel.isReady()) ? slotModel : activeModel;
            if (isModelPrivacyBlocked(spec.account, spec.dialogId, candidateModel)
                    || (localOnly && candidateModel != null && !candidateModel.isLocalEndpoint())) {
                cancelActiveStream();
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return;
            }
            cancelActiveStream();
            activeActionId = opt.id;
            activeSystemPrompt = opt.systemPrompt;
            activeSlot = opt.taskSlot;
            webSearchEnabled = opt.supportsWebSearch && !isToolsPrivacyBlocked(spec.account, spec.dialogId);
            syncInlineControlChips();
            if (slotModel != null && slotModel.isReady() && (!localOnly || slotModel.isLocalEndpoint())) {
                activeModel = slotModel;
                refreshProfileChip();
            }
            sheet.setRootHeader(opt.title, spec.subtitle);
            rebuildActionChips();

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
            turnMetaByIndex.clear();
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
            sheet.content.addView(conversationContainer, UiSheetComponents.matchWrap());
        }

        private void buildPinnedFooter() {
            LinearLayout footerCol = new LinearLayout(activity);
            footerCol.setOrientation(LinearLayout.VERTICAL);

            // Collapsible Per-Turn Options Tray (hidden by default to maximize reading viewport)
            optionsTrayHsv = new HorizontalScrollView(activity);
            optionsTrayHsv.setHorizontalScrollBarEnabled(false);
            optionsTrayHsv.setFillViewport(true);
            optionsTrayHsv.setVisibility(View.GONE);
            LinearLayout ctrlRow = new LinearLayout(activity);
            ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
            ctrlRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

            reasoningChipTv = createCompactPillChip("", false);
            reasoningChipTv.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                cycleReasoningOverride();
            });
            ctrlRow.addView(reasoningChipTv);

            if (hasAnyToolRuntime()) {
                webChipTv = createCompactPillChip("", webSearchEnabled);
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

            paramsChipTv = createCompactPillChip("", false);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.setMarginStart(dp(6));
            paramsChipTv.setOnClickListener(v -> AiResponseSubPages.openSessionParams(this));
            ctrlRow.addView(paramsChipTv, pLp);

            optionsTrayHsv.addView(ctrlRow, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams chLp = UiSheetComponents.matchWrap();
            chLp.bottomMargin = dp(8);
            footerCol.addView(optionsTrayHsv, chLp);

            // Single-Row Composer: [Sliders toggle w/ active dot] + [Input] + [Send/Stop]
            LinearLayout footerRow = new LinearLayout(activity);
            footerRow.setOrientation(LinearLayout.HORIZONTAL);
            footerRow.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout optionsBtn = new FrameLayout(activity);
            optionsBtn.setBackground(UiDesign.createPillDrawable(p, dp(16)));
            optionsBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(16)));
            UiDesign.attachPressScale(optionsBtn);

            optionsIconIv = new ImageView(activity);
            optionsIconIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams icoLp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER);
            optionsBtn.addView(optionsIconIv, icoLp);

            optionsActiveDot = new View(activity);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(p.tokens.accentBlue);
            optionsActiveDot.setBackground(dotBg);
            FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END);
            dotLp.setMargins(0, dp(6), dp(6), 0);
            optionsBtn.addView(optionsActiveDot, dotLp);

            optionsBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                optionsTrayExpanded = !optionsTrayExpanded;
                optionsTrayHsv.setVisibility(optionsTrayExpanded ? View.VISIBLE : View.GONE);
                syncInlineControlChips();
            });
            LinearLayout.LayoutParams optBtnLp = new LinearLayout.LayoutParams(dp(40), dp(40));
            optBtnLp.setMarginEnd(dp(8));
            footerRow.addView(optionsBtn, optBtnLp);

            followUpEt = new EditText(activity);
            followUpEt.setHint(Translator.get(Keys.AiFollowUpHint));
            followUpEt.setHintTextColor(p.textMuted);
            followUpEt.setTextColor(p.textPrimary);
            followUpEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            followUpEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            followUpEt.setHorizontallyScrolling(false);
            followUpEt.setMaxLines(3);
            followUpEt.setImeOptions(EditorInfo.IME_ACTION_SEND);
            followUpEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            followUpEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            followUpEt.setMinimumHeight(dp(40));
            followUpEt.setPadding(dp(12), dp(8), dp(12), dp(8));
            followUpEt.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(16)));
            followUpEt.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && !dismissed.get()) {
                    if (!sheet.isExpanded()) sheet.expand();
                    sheet.scrollToBottom(true);
                }
            });
            followUpEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) { syncSendButton(); }
            });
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
            sendBtnTv.setMinimumHeight(dp(40));
            sendBtnTv.setMinimumWidth(dp(54));
            sendBtnTv.setPadding(dp(15), dp(9), dp(15), dp(9));
            UiDesign.attachPressScale(sendBtnTv);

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

            footerCol.addView(footerRow, UiSheetComponents.matchWrap());
            syncInlineControlChips();
            syncSendButton();
            sheet.addPinnedFooter(footerCol, UiSheetComponents.matchWrap());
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

        void syncInlineControlChips() {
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
            boolean hasCustomParams = sessionTemperatureOverride != null
                    || sessionMaxTokensOverride != null
                    || !TextUtils.equals(activeSystemPrompt, spec.systemPrompt);
            if (paramsChipTv != null) {
                if (sessionTemperatureOverride != null || sessionMaxTokensOverride != null) {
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
                stylePillChip(paramsChipTv, hasCustomParams);
            }
            boolean hasAnyOverride = sessionReasoningOverride != null
                    || webSearchEnabled
                    || hasCustomParams;
            if (optionsIconIv != null) {
                optionsIconIv.setImageDrawable(UiVectorIcons.slidersIcon(
                        (optionsTrayExpanded || hasAnyOverride) ? p.tokens.accentText : p.textSecondary));
            }
            if (optionsActiveDot != null) {
                optionsActiveDot.setVisibility(hasAnyOverride ? View.VISIBLE : View.GONE);
            }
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
                sendBtnTv.setAlpha(1f);
                sendBtnTv.setEnabled(true);
            } else {
                boolean hasText = followUpEt != null
                        && followUpEt.getText() != null
                        && !followUpEt.getText().toString().trim().isEmpty();
                sendBtnTv.setText(Translator.get(Keys.AiSend));
                sendBtnTv.setTextColor(p.tokens.onAccentText);
                sendBtnTv.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
                sendBtnTv.setForeground(UiDesign.createPillRippleOverlay(
                        ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
                sendBtnTv.setAlpha(hasText ? 1f : 0.45f);
                sendBtnTv.setEnabled(hasText);
            }
        }

        private void submitFollowUp() {
            if (streaming || followUpEt == null) return;
            String q = followUpEt.getText() != null ? followUpEt.getText().toString().trim() : "";
            if (q.isEmpty()) return;

            if (activeModel == null || !activeModel.isReady()) {
                activeModel = AiConfig.resolveModel(activeSlot);
                refreshProfileChip();
            }
            if (isModelPrivacyBlocked(spec.account, spec.dialogId, activeModel)) {
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return;
            }
            if (activeModel == null || !activeModel.isReady()) {
                showToast(Translator.get(Keys.AiNotConfiguredTitle), true);
                return;
            }

            followUpEt.setText("");
            reconcileUnansweredTrailingUserTurn(history, "[No response]");
            int userIdx = history.size();
            AiMessage userMsg = AiMessage.user(q);
            history.add(userMsg);
            conversationContainer.addView(buildUserTurnView(userIdx, userMsg, false));
            sheet.scrollToBottom(true);
            streamForCurrentHistory();
        }

        void renderExistingTurns(int count) {
            if (pinnedHeaderWrap != null) {
                pinnedHeaderWrap.setVisibility(View.VISIBLE);
            }
            conversationContainer.removeAllViews();
            int limit = Math.min(count, history.size());
            for (int i = 0; i < limit; i++) {
                AiMessage msg = history.get(i);
                if (AiMessage.ROLE_USER.equals(msg.role)) {
                    boolean collapseIfLong = (i == 0);
                    conversationContainer.addView(buildUserTurnView(i, msg, collapseIfLong));
                } else {
                    AiAssistantTurnCard card = new AiAssistantTurnCard(this, i);
                    card.restoreCompleted(
                            AiModelUtil.stripLeakedNonceTags(msg.text).trim(),
                            turnMetaByIndex.get(i));
                    conversationContainer.addView(card.root);
                }
            }
        }

        void pruneTurnMetaFrom(int fromIndex) {
            Iterator<Map.Entry<Integer, AiAssistantTurnCard.TurnMeta>> it =
                    turnMetaByIndex.entrySet().iterator();
            while (it.hasNext()) {
                if (it.next().getKey() >= fromIndex) {
                    it.remove();
                }
            }
        }

        private void renderNotConfiguredCard() {
            if (pinnedHeaderWrap != null) {
                pinnedHeaderWrap.setVisibility(View.GONE);
            }
            conversationContainer.removeAllViews();
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            card.setPadding(dp(16), dp(16), dp(16), dp(16));
            LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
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
            LinearLayout.LayoutParams dlp = UiSheetComponents.matchWrap();
            dlp.topMargin = dp(6);
            card.addView(desc, dlp);

            TextView btn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.AiOpenPlatform), UiSheetComponents.BUTTON_PRIMARY);
            LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
            blp.topMargin = dp(12);
            btn.setOnClickListener(v -> AiSettingsSheet.show(activity, p, null, () -> {
                if (dismissed.get() || streaming || activity.isFinishing() || activity.isDestroyed()) return;
                AiResolvedModel resolved = AiConfig.resolveModel(activeSlot);
                if (resolved != null && resolved.isReady()) {
                    activeModel = resolved;
                    refreshProfileChip();
                    if (pinnedHeaderWrap != null) {
                        pinnedHeaderWrap.setVisibility(View.VISIBLE);
                    }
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
            LinearLayout.LayoutParams wlp = UiSheetComponents.matchWrap();
            wlp.bottomMargin = dp(8);
            wrap.setLayoutParams(wlp);

            wrap.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(12)));
            wrap.setPadding(dp(12), dp(6), dp(6), dp(6));

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            String displayText = AiModelUtil.stripLeakedNonceTags(msg.text).trim();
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
                final String collapsed = Translator.get(Keys.AiContextPreview, full.length());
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

            FrameLayout editBtn = new FrameLayout(activity);
            editBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(19)));
            UiDesign.attachPressScale(editBtn);
            ImageView editIv = new ImageView(activity);
            editIv.setImageDrawable(UiVectorIcons.editIcon(p.textMuted));
            editIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            editBtn.addView(editIv, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
            editBtn.setOnClickListener(v -> AiResponseSubPages.openEditUserPrompt(this, turnIndex));
            LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(dp(38), dp(38));
            editLp.setMarginStart(dp(4));
            row.addView(editBtn, editLp);

            wrap.addView(row);
            return wrap;
        }

        boolean applyPickedModel(AiModelRef picked, boolean localOnly) {
            if (dismissed.get() || activity.isFinishing() || activity.isDestroyed()) return false;
            if (picked == null || picked.isEmpty()) return false;
            AiResolvedModel resolved = AiConfig.resolveModel(picked);
            if (resolved == null || !resolved.isReady()) return false;
            if ((localOnly && !resolved.isLocalEndpoint())
                    || isModelPrivacyBlocked(spec.account, spec.dialogId, resolved)) {
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return false;
            }
            activeModel = resolved;
            AiConfig.recordRecentModel(picked);
            refreshProfileChip();
            return true;
        }

        void switchModelAndRetryTurn(int assistantIndex) {
            AiModelRef currentRef = activeModel != null ? activeModel.toRef() : null;
            boolean localOnly = isDialogLocalOnly(spec.account, spec.dialogId);
            AiModelPickerPage.push(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.AiTryAnotherModel),
                    currentRef, null, true, localOnly, picked -> {
                        if (applyPickedModel(picked, localOnly)) {
                            retryFromTurn(assistantIndex);
                        }
                    });
        }

        void trimContextAndRetryTurn(int assistantIndex) {
            cancelActiveStream();
            while (history.size() > assistantIndex) {
                history.remove(history.size() - 1);
            }
            pruneTurnMetaFrom(assistantIndex);
            if (history.size() > 2) {
                AiMessage latest = history.get(history.size() - 1);
                history.clear();
                turnMetaByIndex.clear();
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
            rerunCurrentHistory();
        }

        void streamForCurrentHistory() {
            cancelActiveStream();
            if (activeModel == null || !activeModel.isReady()) {
                if (isDialogLocalOnly(spec.account, spec.dialogId)) {
                    showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                    return;
                }
                renderNotConfiguredCard();
                return;
            }
            if (isModelPrivacyBlocked(spec.account, spec.dialogId, activeModel)) {
                webSearchEnabled = false;
                syncInlineControlChips();
                showToast(Translator.get(Keys.AiCatchupPrivacyBlocked), true);
                return;
            }
            if (pinnedHeaderWrap != null) {
                pinnedHeaderWrap.setVisibility(View.VISIBLE);
            }

            final long gen = streamGen.incrementAndGet();
            streaming = true;
            syncSendButton();

            final int assistantHistoryIndex = history.size();
            final AiAssistantTurnCard card = new AiAssistantTurnCard(this, assistantHistoryIndex);
            conversationContainer.addView(card.root);
            sheet.scrollToBottom(true);

            final List<AiMessage> requestMessages = new ArrayList<>(history);
            final AiResolvedModel chosenModel = activeModel.copy();
            final ToolRuntimeHook activeToolHook = toolRuntimeHook;
            final boolean allowTools = webSearchEnabled && !isToolsPrivacyBlocked(spec.account, spec.dialogId);
            final boolean useNativeTools = allowTools && activeToolHook != null && activeToolHook.isAvailable();
            final boolean localOnly = isDialogLocalOnly(spec.account, spec.dialogId);
            final long startMs = System.currentTimeMillis();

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

            AiRequest req = AiRequest.builder()
                    .model(chosenModel)
                    .taskSlot(activeSlot)
                    .systemPrompt(activeSystemPrompt)
                    .messages(requestMessages)
                    .reasoning(sessionReasoningOverride)
                    .temperature(sessionTemperatureOverride)
                    .maxTokens(sessionMaxTokensOverride)
                    .localOnly(localOnly)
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
                        turnMetaByIndex.put(assistantHistoryIndex, card.snapshotMeta());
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
        }

        private void stopElapsedTimer() {
            if (activeTimerRunnable != null) {
                main.removeCallbacks(activeTimerRunnable);
                activeTimerRunnable = null;
            }
        }

        void cancelActiveStream() {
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
            AiAssistantTurnCard card = activeStreamingCard;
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
                if (!cleanText.isEmpty() && histIdx >= 0) {
                    turnMetaByIndex.put(histIdx, card.snapshotMeta());
                }
            }
        }

        void regenerateAfterModelSwitch() {
            cancelActiveStream();
            popTrailingAssistantTurns(history);
            pruneTurnMetaFrom(history.size());
            rerunCurrentHistory();
        }

        void retryFromTurn(int assistantIndex) {
            cancelActiveStream();
            while (history.size() > assistantIndex) {
                history.remove(history.size() - 1);
            }
            pruneTurnMetaFrom(assistantIndex);
            rerunCurrentHistory();
        }

        private void rerunCurrentHistory() {
            renderExistingTurns(history.size());
            if (!history.isEmpty()) {
                streamForCurrentHistory();
            }
        }

        private String formatProfileChipLabel() {
            if (activeModel == null) return Translator.get(Keys.AiStatusUnconfigured) + " \u25BE";
            return activeModel.getDisplayLabel() + " \u25BE";
        }

        void refreshProfileChip() {
            if (profileChipTv != null) {
                profileChipTv.setText(formatProfileChipLabel());
            }
        }

        TextView createCompactPillChip(String label, boolean active) {
            TextView tv = new TextView(activity);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tv.setTypeface(mediumTf);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setMinimumHeight(dp(34));
            tv.setPadding(dp(11), dp(6), dp(11), dp(6));
            stylePillChip(tv, active);
            tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(14)));
            UiDesign.attachPressScale(tv);
            return tv;
        }

        TextView createPillChip(String label, boolean active) {
            TextView tv = new TextView(activity);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tv.setTypeface(mediumTf);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setMinimumHeight(dp(36));
            tv.setPadding(dp(12), dp(7), dp(12), dp(7));
            stylePillChip(tv, active);
            tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(14)));
            UiDesign.attachPressScale(tv);
            return tv;
        }

        void stylePillChip(TextView tv, boolean active) {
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

        void copyToClipboard(String text) {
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

        void handleCitationTap(int msgId) {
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
            View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
            if (decor != null) {
                decor.postDelayed(jump, 140L);
            } else {
                MainThread.postDelayed(jump, 140L);
            }
        }

        void showToast(String message, boolean isErr) {
            if (!dismissed.get()) {
                sheet.showToast(message, isErr);
            }
        }

        int dp(float v) {
            return UiSheetComponents.dp(activity, v);
        }
    }
}
