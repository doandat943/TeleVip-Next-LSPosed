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
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.filters.FilterListImporter;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.features.filters.MessageFilterConfig.PresetPack;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ShadowBanEntry;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.filters.MessageSnapshotExtractor;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.tgnet.TelegramChannelClient;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Unified configuration bottom sheet for Message Filters, providing three entry points:
 * {@link #show} (Global Settings), {@link #showForChat} (in-chat manager), and
 * {@link #showForMessage} (direct message-context rule composer with keyword suggestions
 * and 1-tap Shadow Ban). Rule editing is delegated to {@link MessageFilterRuleEditorPage}.
 */
public final class MessageFilterSheet {

    @FunctionalInterface
    private interface BoolGetter {
        boolean get(State s);
    }

    @FunctionalInterface
    private interface BoolSetter {
        void set(State s, boolean value);
    }

    @FunctionalInterface
    private interface RuleEditorOpener {
        void open(FilterRule existingRule, PresetPack template);
    }

    private MessageFilterSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        showInternal(ctx, p != null ? p : UiDesign.Palette.of(Theme.isLight()), 0L, null, onChanged);
    }

    public static void showForChat(Context ctx, long dialogId, String chatTitle, Runnable onChanged) {
        showInternal(ctx, UiDesign.Palette.of(Theme.isLight()), dialogId, chatTitle, onChanged);
    }

    /**
     * Opens the unified rule composer directly for a tapped message (in-chat context menu "Filter..."),
     * attaching a message preview, auto-extracted keyword suggestions, 1-tap Shadow Ban actions,
     * and a shortcut to the full 3-tab filter manager.
     */
    public static void showForMessage(Context ctx, MessageSnapshot snapshot, String chatTitle, Runnable onChanged) {
        if (snapshot == null) return;
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            int errorColor = p.tokens.dangerRed;
            int successColor = p.tokens.successGreen;
            Handler mainHandler = new Handler(Looper.getMainLooper());
            Runnable[] hideToastHolder = new Runnable[1];
            EditText[] activeInputHolder = new EditText[1];

            long dialogId = MessageFilterConfig.normalizeDialogId(snapshot.dialogId);
            String resolvedTitle = !TextUtils.isEmpty(chatTitle)
                    ? chatTitle.trim()
                    : (dialogId != 0L ? MessageSnapshotExtractor.resolveLocalPeerTitle(dialogId) : null);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.FilterQuickTitle), resolvedTitle, 0.88f, 680)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            TextView toastView = sheet.attachToastOverlay();
            LinearLayout content = sheet.content;

            final Runnable autoDismiss = sheet::dismiss;
            MessageFilterRuleEditorPage.populateRuleEditorContent(
                    activity, sheet, content, p, mediumTf, rtl, errorColor, successColor,
                    dialogId, resolvedTitle, null, null, snapshot,
                    activeInputHolder, toastView, mainHandler, hideToastHolder,
                    onChanged, () -> mainHandler.postDelayed(autoDismiss, 450));

            // One-Tap Shadow Ban Card (Sender + Forward Source)
            long normSender = MessageFilterConfig.normalizePeerId(snapshot.senderId);
            long normForward = MessageFilterConfig.normalizePeerId(snapshot.forwardPeerId);
            boolean showSenderBan = normSender > 0L && !snapshot.outgoing;
            boolean showForwardBan = normForward > 0L && normForward != normSender;
            if (showSenderBan || showForwardBan) {
                LinearLayout banCard = UiSheetComponents.createCard(activity, p);
                if (showSenderBan) {
                    String sName = !TextUtils.isEmpty(snapshot.senderName)
                            ? snapshot.senderName
                            : ("ID " + normSender);
                    String sUn = MessageSnapshotExtractor.resolveLocalPeerUsername(snapshot.senderId);
                    banCard.addView(buildQuickShadowBanRow(
                            activity, p, mediumTf, rtl, normSender, sUn, sName, false,
                            toastView, mainHandler, hideToastHolder, onChanged));
                }
                if (showSenderBan && showForwardBan) {
                    banCard.addView(UiSheetComponents.createDivider(activity, p));
                }
                if (showForwardBan) {
                    String fName = !TextUtils.isEmpty(snapshot.forwardSourceName)
                            ? snapshot.forwardSourceName
                            : ("ID " + normForward);
                    String fUn = MessageSnapshotExtractor.resolveLocalPeerUsername(snapshot.forwardPeerId);
                    banCard.addView(buildQuickShadowBanRow(
                            activity, p, mediumTf, rtl, normForward, fUn, fName, true,
                            toastView, mainHandler, hideToastHolder, onChanged));
                }
                content.addView(banCard, UiSheetComponents.topMarginLp(activity, 10));
            }

            // Shortcut to Full Filter Manager
            LinearLayout openAllCard = UiSheetComponents.createCard(activity, p);
            LinearLayout openAllRow = new LinearLayout(activity);
            openAllRow.setOrientation(LinearLayout.HORIZONTAL);
            openAllRow.setGravity(Gravity.CENTER);
            openAllRow.setMinimumHeight(UiSheetComponents.dp(activity, 46));
            openAllRow.setBackground(UiDesign.createRowRipple(p.ripple));
            TextView openAllTv = new TextView(activity);
            openAllTv.setText(Translator.get(Keys.FilterQuickOpenAll));
            openAllTv.setTextColor(p.tokens.accentText);
            openAllTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            openAllTv.setTypeface(mediumTf);
            openAllRow.addView(openAllTv);
            openAllRow.setOnClickListener(v -> {
                hideKeyboard(activity, activeInputHolder[0]);
                sheet.dismiss();
                mainHandler.postDelayed(() -> showForChat(activity, dialogId, resolvedTitle, onChanged), 180);
            });
            openAllCard.addView(openAllRow, UiSheetComponents.matchWrap());
            content.addView(openAllCard, UiSheetComponents.topMarginLp(activity, 10));

            sheet.dialog.setOnDismissListener(d -> {
                mainHandler.removeCallbacks(autoDismiss);
                View focused = sheet.dialog.getCurrentFocus();
                hideKeyboard(activity, focused != null ? focused : activeInputHolder[0]);
                if (hideToastHolder[0] != null) {
                    mainHandler.removeCallbacks(hideToastHolder[0]);
                    hideToastHolder[0] = null;
                }
            });

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void showInternal(
            Context ctx,
            UiDesign.Palette p,
            long contextDialogId,
            String contextChatTitle,
            Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            final long chatDialogId = MessageFilterConfig.normalizeDialogId(contextDialogId);
            final String chatTitle = !TextUtils.isEmpty(contextChatTitle)
                    ? contextChatTitle.trim()
                    : (chatDialogId != 0L ? MessageSnapshotExtractor.resolveLocalPeerTitle(chatDialogId) : null);
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final boolean rtl = Translator.isRtl();
            final int errorColor = p.tokens.dangerRed;
            final int successColor = p.tokens.successGreen;
            final int warnColor = p.tokens.warningOrange;
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            final Runnable[] hideToastHolder = new Runnable[1];
            final Runnable[] deferredRenderHolder = new Runnable[1];
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final AtomicBoolean fileImportBusy = new AtomicBoolean(false);
            final TelegramChannelClient.Handle[] activeResolve = new TelegramChannelClient.Handle[1];

            String subtitle = chatDialogId != 0L
                    ? (!TextUtils.isEmpty(chatTitle) ? chatTitle : ("Chat " + chatDialogId))
                    : null;
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.MessageFilters), subtitle, 0.92f, 760);
            sheet.enableKeyboardInsets();
            TextView toastView = sheet.attachToastOverlay();

            final Runnable[] renderAllHolder = new Runnable[1];
            final Runnable notifyChanged = () -> {
                if (deferredRenderHolder[0] != null) {
                    mainHandler.removeCallbacks(deferredRenderHolder[0]);
                    deferredRenderHolder[0] = null;
                }
                if (renderAllHolder[0] != null) renderAllHolder[0].run();
                if (onChanged != null) onChanged.run();
            };

            final Runnable notifyRuleSwitchToggled = () -> {
                if (onChanged != null) onChanged.run();
                if (deferredRenderHolder[0] != null) {
                    mainHandler.removeCallbacks(deferredRenderHolder[0]);
                }
                Runnable deferred = () -> {
                    deferredRenderHolder[0] = null;
                    if (!dismissed.get() && !activity.isFinishing() && renderAllHolder[0] != null) {
                        renderAllHolder[0].run();
                    }
                };
                deferredRenderHolder[0] = deferred;
                mainHandler.postDelayed(deferred, 210L);
            };

            // =================================================================
            // 1. Pinned Master Toggle Card (with session hit count + Re-hide pill)
            // =================================================================
            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            UiDesign.PillSwitchView masterSwitch = UiSheetComponents.addToggleRow(
                    activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.MessageFilters), null,
                    MessageFilterConfig::isEnabled,
                    next -> {
                        MessageFilterConfig.setEnabled(next);
                        if (next) MessageFilterHooks.init();
                    },
                    notifyChanged,
                    false);

            LinearLayout statsRow = new LinearLayout(activity);
            statsRow.setOrientation(LinearLayout.HORIZONTAL);
            statsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            statsRow.setGravity(Gravity.CENTER_VERTICAL);
            statsRow.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    0,
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 12));

            TextView descTv = new TextView(activity);
            descTv.setText(Translator.get(Keys.MessageFilters + "Desc"));
            descTv.setTextColor(p.textSecondary);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            descTv.setLineSpacing(UiSheetComponents.dp(activity, 1.5f), 1f);
            descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            statsRow.addView(descTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView hitsPill = new TextView(activity);
            int hitsFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText,
                    ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                    ContrastGuard.MIN_TEXT_CONTRAST);
            hitsPill.setTextColor(hitsFg);
            hitsPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            hitsPill.setTypeface(mediumTf);
            hitsPill.setSingleLine(true);
            hitsPill.setEllipsize(TextUtils.TruncateAt.END);
            hitsPill.setPadding(
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 4),
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 4));
            GradientDrawable hitsBg = new GradientDrawable();
            hitsBg.setColor(p.accentSoft);
            hitsBg.setCornerRadius(UiSheetComponents.dp(activity, 9));
            hitsPill.setBackground(hitsBg);
            LinearLayout.LayoutParams hitsLp = UiSheetComponents.wrapWrap();
            hitsLp.setMarginStart(UiSheetComponents.dp(activity, 8));
            statsRow.addView(hitsPill, hitsLp);

            TextView rehideBtn = new TextView(activity);
            rehideBtn.setText(Translator.get(Keys.FilterRehideAll));
            rehideBtn.setTextColor(p.textPrimary);
            rehideBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            rehideBtn.setTypeface(mediumTf);
            rehideBtn.setGravity(Gravity.CENTER);
            rehideBtn.setSingleLine(true);
            rehideBtn.setEllipsize(TextUtils.TruncateAt.END);
            rehideBtn.setMinimumHeight(UiSheetComponents.dp(activity, 40));
            rehideBtn.setPadding(
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 8));
            float rehideRadius = UiSheetComponents.dp(activity, 10);
            rehideBtn.setBackground(UiDesign.createPillDrawable(p, rehideRadius));
            rehideBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, rehideRadius));
            UiDesign.attachPressScale(rehideBtn);
            rehideBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                MessageFilterHooks.clearRevealedMessages();
                notifyChanged.run();
            });
            LinearLayout.LayoutParams rehideLp = UiSheetComponents.wrapWrap();
            rehideLp.setMarginStart(UiSheetComponents.dp(activity, 6));
            statsRow.addView(rehideBtn, rehideLp);

            masterCard.addView(statsRow, UiSheetComponents.matchWrap());
            LinearLayout.LayoutParams masterPinLp = UiSheetComponents.matchWrap();
            masterPinLp.setMargins(
                    UiSheetComponents.dp(activity, 14),
                    0,
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 10));
            sheet.addPinnedHeader(masterCard, masterPinLp);

            // =================================================================
            // 2. Pinned Segmented Tab Bar + Swipeable Independent Tab Pages
            // =================================================================
            UiBottomSheet.TabController tabs = sheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.FilterTabRules),
                            Translator.get(Keys.FilterTabShadowBan),
                            Translator.get(Keys.FilterTabOptions)
                    },
                    0);
            LinearLayout rulesTab = tabs.pages[0];
            LinearLayout shadowTab = tabs.pages[1];
            LinearLayout optionsTab = tabs.pages[2];

            // =================================================================
            // 3. Chat-Context Whitelist Banner (when opened from a Chat)
            // =================================================================
            final LinearLayout[] chatBannerHolder = new LinearLayout[1];
            final UiDesign.PillSwitchView[] chatWhitelistSwitchHolder = new UiDesign.PillSwitchView[1];
            if (chatDialogId != 0L) {
                LinearLayout chatBanner = UiSheetComponents.createCard(activity, p);
                chatBannerHolder[0] = chatBanner;
                chatWhitelistSwitchHolder[0] = UiSheetComponents.addToggleRow(
                        activity, p, mediumTf, rtl, chatBanner,
                        Translator.get(Keys.FilterChatWhitelist),
                        Translator.get(Keys.FilterChatWhitelistDesc),
                        () -> MessageFilterConfig.getState().isChatWhitelisted(chatDialogId),
                        next -> MessageFilterConfig.setChatWhitelisted(chatDialogId, chatTitle, next),
                        notifyChanged,
                        false);
                LinearLayout.LayoutParams bannerLp = UiSheetComponents.matchWrap();
                bannerLp.bottomMargin = UiSheetComponents.dp(activity, 10);
                rulesTab.addView(chatBanner, bannerLp);
            }

            // Sub-page Rule Editor launcher
            final RuleEditorOpener openRuleEditor = (existingRule, templatePack) ->
                    MessageFilterRuleEditorPage.openRuleEditorPage(
                            activity, sheet, p, mediumTf, rtl, errorColor, successColor,
                            chatDialogId, chatTitle, existingRule, templatePack,
                            toastView, mainHandler, hideToastHolder, notifyChanged);

            // =================================================================
            // TAB 0: RULES (List-first: [+ Add Rule] [Test] + Collapsible Test + Rules List)
            // =================================================================
            LinearLayout topActionsRow = new LinearLayout(activity);
            topActionsRow.setOrientation(LinearLayout.HORIZONTAL);
            topActionsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            topActionsRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView addRuleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    "+ " + Translator.get(Keys.FilterAddRuleBtn),
                    UiSheetComponents.BUTTON_PRIMARY);
            addRuleBtn.setTextColor(p.tokens.onAccentText);
            addRuleBtn.setOnClickListener(v -> openRuleEditor.open(null, null));

            TextView testToggleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.FilterTestToggle),
                    UiSheetComponents.BUTTON_SECONDARY);

            LinearLayout.LayoutParams addBtnLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            addBtnLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            LinearLayout.LayoutParams testBtnLp = UiSheetComponents.wrapWrap();
            topActionsRow.addView(addRuleBtn, addBtnLp);
            topActionsRow.addView(testToggleBtn, testBtnLp);
            rulesTab.addView(topActionsRow, UiSheetComponents.matchWrap());

            // Collapsible Live Test Sandbox Card (hidden by default to keep tab clean)
            LinearLayout sandboxCard = UiSheetComponents.createCard(activity, p);
            sandboxCard.setVisibility(View.GONE);
            sandboxCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterTestTitle),
                    Color.rgb(16, 185, 129), UiDesign.ICON_SPARKLES));
            sandboxCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout sandboxBody = new LinearLayout(activity);
            sandboxBody.setOrientation(LinearLayout.VERTICAL);
            sandboxBody.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12));

            EditText testEt = buildInputField(activity, p, rtl, Translator.get(Keys.FilterTestHint));
            testEt.setSingleLine(false);
            testEt.setMaxLines(3);
            LinearLayout testPill = wrapInputWithClear(activity, p, rtl, testEt);
            sandboxBody.addView(testPill, UiSheetComponents.matchWrap());

            TextView verdictTv = new TextView(activity);
            verdictTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            verdictTv.setTypeface(mediumTf);
            verdictTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            verdictTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            verdictTv.setVisibility(View.GONE);
            sandboxBody.addView(verdictTv, UiSheetComponents.topMarginLp(activity, 8));

            Runnable runSandboxTest = () -> {
                String sample = testEt.getText() != null ? testEt.getText().toString() : "";
                if (sample.trim().isEmpty()) {
                    verdictTv.setVisibility(View.GONE);
                    return;
                }
                State testState = MessageFilterConfig.getMutableCopy();
                testState.enabled = true;
                String urls = MessageFilterEngine.extractUrlsFromText(sample);
                MatchResult res;
                if (chatDialogId != 0L) {
                    MessageSnapshot snap = new MessageSnapshot();
                    snap.dialogId = chatDialogId;
                    snap.privateChat = chatDialogId > 0L;
                    snap.broadcastChannel = chatDialogId < 0L
                            && MessageSnapshotExtractor.isLocalBroadcastChannel(chatDialogId);
                    snap.text = sample;
                    snap.urls = urls;
                    res = MessageFilterEngine.evaluate(testState, snap);
                } else {
                    res = MatchResult.NOT_MATCHED;
                    long[] probeIds = {-1001L, -1001L, 1001L};
                    boolean[] probeBroadcast = {true, false, false};
                    for (int i = 0; i < probeIds.length && !res.isMatched(); i++) {
                        MessageSnapshot snap = new MessageSnapshot();
                        snap.dialogId = probeIds[i];
                        snap.privateChat = probeIds[i] > 0L;
                        snap.broadcastChannel = probeBroadcast[i];
                        snap.text = sample;
                        snap.urls = urls;
                        res = MessageFilterEngine.evaluate(testState, snap);
                    }
                    if (!res.isMatched() && testState.rules != null) {
                        Set<Long> probedTargets = new LinkedHashSet<>();
                        for (FilterRule r : testState.rules) {
                            if (r == null || !r.enabled) continue;
                            for (MessageFilterConfig.ChatRef chat : r.getIncludedChats()) {
                                long tid = chat.id;
                                if (tid == 0L || !probedTargets.add(tid)) continue;
                                MessageSnapshot snap = new MessageSnapshot();
                                snap.dialogId = tid;
                                snap.privateChat = tid > 0L;
                                snap.broadcastChannel = tid < 0L
                                        && MessageSnapshotExtractor.isLocalBroadcastChannel(tid);
                                snap.text = sample;
                                snap.urls = urls;
                                res = MessageFilterEngine.evaluate(testState, snap);
                                if (res.isMatched()) break;
                            }
                            if (res.isMatched()) break;
                        }
                    }
                }
                verdictTv.setVisibility(View.VISIBLE);
                if (res.isMatched()) {
                    String ms = String.format(Locale.US, "%.2f", res.elapsedMicros / 1000.0);
                    String reason = !TextUtils.isEmpty(res.reason)
                            ? res.reason : Translator.get(Keys.FilterBannerLabel);
                    verdictTv.setTextColor(errorColor);
                    verdictTv.setText(String.format(Locale.getDefault(),
                            Translator.get(Keys.FilterTestMatched), reason, ms));
                } else {
                    verdictTv.setTextColor(successColor);
                    verdictTv.setText(Translator.get(Keys.FilterTestAllowed));
                }
            };
            testEt.addTextChangedListener(new SimpleTextWatcher(runSandboxTest));

            testToggleBtn.setOnClickListener(v -> {
                boolean show = sandboxCard.getVisibility() != View.VISIBLE;
                sandboxCard.setVisibility(show ? View.VISIBLE : View.GONE);
                testToggleBtn.setTextColor(show ? p.tokens.accentText : p.textPrimary);
                if (!show) hideKeyboard(activity, testEt);
            });

            sandboxCard.addView(sandboxBody, UiSheetComponents.matchWrap());
            rulesTab.addView(sandboxCard, UiSheetComponents.topMarginLp(activity, 10));

            // Dynamic Rules List Container
            LinearLayout rulesListContainer = new LinearLayout(activity);
            rulesListContainer.setOrientation(LinearLayout.VERTICAL);
            rulesTab.addView(rulesListContainer, UiSheetComponents.topMarginLp(activity, 12));

            // =================================================================
            // TAB 1: SHADOW BAN & BLOCKED USERS
            // =================================================================
            LinearLayout blockedCard = UiSheetComponents.createCard(activity, p);
            UiDesign.PillSwitchView hideBlockedSwitch = addStateToggleRow(
                    activity, p, rtl, blockedCard,
                    Translator.get(Keys.FilterHideBlockedTitle),
                    Translator.get(Keys.FilterHideBlockedDesc),
                    s -> s.hideBlockedUsers,
                    (s, val) -> s.hideBlockedUsers = val,
                    notifyChanged,
                    false);
            UiDesign.PillSwitchView swForward = addStateToggleRow(
                    activity, p, rtl, blockedCard,
                    Translator.get(Keys.FilterOptFilterForward),
                    Translator.get(Keys.FilterOptFilterForwardDesc),
                    s -> s.filterForwardSource,
                    (s, val) -> s.filterForwardSource = val,
                    notifyChanged,
                    true);
            shadowTab.addView(blockedCard, UiSheetComponents.matchWrap());

            LinearLayout banCard = UiSheetComponents.createCard(activity, p);
            banCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterTabShadowBan),
                    Color.rgb(229, 72, 77), UiDesign.ICON_GHOST));
            banCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout banComposer = new LinearLayout(activity);
            banComposer.setOrientation(LinearLayout.VERTICAL);
            banComposer.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12));

            EditText banInputEt = buildInputField(activity, p, rtl, Translator.get(Keys.FilterShadowBanHint));
            LinearLayout banInputPill = wrapInputWithClear(activity, p, rtl, banInputEt);

            TextView banAddBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.FilterShadowBanAdd), UiSheetComponents.BUTTON_PRIMARY);
            banAddBtn.setTextColor(p.tokens.onAccentText);
            banAddBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
            banAddBtn.setPadding(
                    UiSheetComponents.dp(activity, 18),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 18),
                    UiSheetComponents.dp(activity, 10));

            LinearLayout banRow = new LinearLayout(activity);
            banRow.setOrientation(LinearLayout.HORIZONTAL);
            banRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            banRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            biLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            banRow.addView(banInputPill, biLp);
            banRow.addView(banAddBtn, UiSheetComponents.wrapWrap());
            banComposer.addView(banRow, UiSheetComponents.matchWrap());

            TextView banStatusTv = new TextView(activity);
            banStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            banStatusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            banStatusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            banStatusTv.setVisibility(View.GONE);
            banComposer.addView(banStatusTv, UiSheetComponents.topMarginLp(activity, 6));

            Runnable submitBan = () -> {
                String raw = banInputEt.getText() != null ? banInputEt.getText().toString().trim() : "";
                if (raw.isEmpty()) return;
                hideKeyboard(activity, banInputEt);

                String stripped = raw.startsWith("#") ? raw.substring(1).trim() : raw;
                try {
                    long parsedId = Long.parseLong(stripped);
                    long norm = MessageFilterConfig.normalizePeerId(parsedId);
                    if (norm > 0L) {
                        String title = MessageSnapshotExtractor.resolveLocalPeerTitle(parsedId);
                        String un = MessageSnapshotExtractor.resolveLocalPeerUsername(parsedId);
                        if (!MessageFilterConfig.isEnabled()) {
                            MessageFilterConfig.setEnabled(true);
                            MessageFilterHooks.init();
                        }
                        MessageFilterConfig.addShadowBan(norm, un, title);
                        banInputEt.setText("");
                        banStatusTv.setVisibility(View.GONE);
                        notifyChanged.run();
                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                Translator.get(Keys.FilterShadowBanAdded));
                        return;
                    }
                } catch (NumberFormatException ignored) {}

                String normUn = TelegramChannelClient.normalizeUsername(raw);
                if (normUn == null) {
                    banStatusTv.setTextColor(errorColor);
                    banStatusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                    banStatusTv.setVisibility(View.VISIBLE);
                    return;
                }
                MessageSnapshotExtractor.LocalPeerInfo local =
                        MessageSnapshotExtractor.resolveLocalPeerByUsername(normUn);
                if (local != null && local.peerId > 0L) {
                    if (!MessageFilterConfig.isEnabled()) {
                        MessageFilterConfig.setEnabled(true);
                        MessageFilterHooks.init();
                    }
                    MessageFilterConfig.addShadowBan(local.peerId, local.username, local.displayName);
                    banInputEt.setText("");
                    banStatusTv.setVisibility(View.GONE);
                    notifyChanged.run();
                    UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                            Translator.get(Keys.FilterShadowBanAdded));
                    return;
                }

                banStatusTv.setTextColor(p.tokens.accentText);
                banStatusTv.setText(Translator.get(Keys.FilterShadowBanResolving));
                banStatusTv.setVisibility(View.VISIBLE);
                banAddBtn.setEnabled(false);
                if (activeResolve[0] != null) activeResolve[0].cancel();
                activeResolve[0] = TelegramChannelClient.resolveChannel(normUn, false, info -> {
                    activeResolve[0] = null;
                    if (dismissed.get() || activity.isFinishing()) return;
                    banAddBtn.setEnabled(MessageFilterConfig.isEnabled());
                    if (info != null && info.channelId > 0L) {
                        if (!MessageFilterConfig.isEnabled()) {
                            MessageFilterConfig.setEnabled(true);
                            MessageFilterHooks.init();
                        }
                        String localName = MessageSnapshotExtractor.resolveLocalPeerTitle(-info.channelId);
                        MessageFilterConfig.addShadowBan(info.channelId, info.username, localName);
                        banInputEt.setText("");
                        banStatusTv.setVisibility(View.GONE);
                        notifyChanged.run();
                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                Translator.get(Keys.FilterShadowBanAdded));
                    } else {
                        banStatusTv.setTextColor(errorColor);
                        banStatusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                        banStatusTv.setVisibility(View.VISIBLE);
                    }
                });
            };
            banAddBtn.setOnClickListener(v -> submitBan.run());
            banInputEt.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submitBan.run();
                    return true;
                }
                return false;
            });

            banCard.addView(banComposer, UiSheetComponents.matchWrap());
            LinearLayout banListContainer = new LinearLayout(activity);
            banListContainer.setOrientation(LinearLayout.VERTICAL);
            banCard.addView(banListContainer, UiSheetComponents.matchWrap());
            shadowTab.addView(banCard, UiSheetComponents.topMarginLp(activity, 12));

            // =================================================================
            // TAB 2: OPTIONS, WHITELISTED CHATS & IMPORT/EXPORT
            // =================================================================
            LinearLayout displayCard = UiSheetComponents.createCard(activity, p);
            displayCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterDisplayModeTitle),
                    Color.rgb(175, 82, 222), UiDesign.ICON_UI));
            displayCard.addView(UiSheetComponents.createDivider(activity, p));

            final int[] displayModeVals = {
                    MessageFilterConfig.MODE_HIDE,
                    MessageFilterConfig.MODE_COMPACT,
                    MessageFilterConfig.MODE_BLUR
            };
            final String[] displayModeLabels = {
                    Translator.get(Keys.FilterDisplayHide),
                    Translator.get(Keys.FilterDisplayCompact),
                    Translator.get(Keys.FilterDisplayBlur)
            };
            LinearLayout dmWrap = new LinearLayout(activity);
            dmWrap.setOrientation(LinearLayout.HORIZONTAL);
            dmWrap.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            dmWrap.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12));
            final TextView[] dmChips = new TextView[displayModeVals.length];
            for (int i = 0; i < displayModeVals.length; i++) {
                final int mode = displayModeVals[i];
                TextView ch = makeChip(activity, p, mediumTf, displayModeLabels[i]);
                ch.setGravity(Gravity.CENTER);
                ch.setOnClickListener(v -> {
                    State s = MessageFilterConfig.getMutableCopy();
                    if (s.displayMode == mode) return;
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    s.displayMode = mode;
                    MessageFilterConfig.saveState(s);
                    notifyChanged.run();
                });
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) dlp.setMarginStart(UiSheetComponents.dp(activity, 8));
                dmWrap.addView(ch, dlp);
                dmChips[i] = ch;
            }
            displayCard.addView(dmWrap, UiSheetComponents.matchWrap());
            optionsTab.addView(displayCard, UiSheetComponents.matchWrap());

            LinearLayout behaviorCard = UiSheetComponents.createCard(activity, p);
            UiDesign.PillSwitchView swMaskList = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptMaskChatList), null,
                    s -> s.maskChatListPreview, (s, val) -> s.maskChatListPreview = val,
                    notifyChanged, false);
            UiDesign.PillSwitchView swBlockMedia = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptBlockMedia), null,
                    s -> s.blockMediaAutoDownload, (s, val) -> s.blockMediaAutoDownload = val,
                    notifyChanged, true);
            UiDesign.PillSwitchView swNotif = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptSuppressNotif), null,
                    s -> s.suppressNotifications, (s, val) -> s.suppressNotifications = val,
                    notifyChanged, true);
            UiDesign.PillSwitchView swOwn = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptNeverOwn), null,
                    s -> s.neverFilterOwnMessages, (s, val) -> s.neverFilterOwnMessages = val,
                    notifyChanged, true);
            UiDesign.PillSwitchView swQuoteMask = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptQuoteMask),
                    Translator.get(Keys.FilterOptQuoteMaskDesc),
                    s -> s.quoteMaskEnabled, (s, val) -> s.quoteMaskEnabled = val,
                    notifyChanged, true);
            UiDesign.PillSwitchView swBlockReact = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptBlockReactions),
                    Translator.get(Keys.FilterOptBlockReactionsDesc),
                    s -> s.blockShadowBannedReactions, (s, val) -> s.blockShadowBannedReactions = val,
                    notifyChanged, true);
            UiDesign.PillSwitchView swPublicSearch = addStateToggleRow(
                    activity, p, rtl, behaviorCard,
                    Translator.get(Keys.FilterOptPublicSearch),
                    Translator.get(Keys.FilterOptPublicSearchDesc),
                    s -> s.filterPublicSearchChannels, (s, val) -> s.filterPublicSearchChannels = val,
                    notifyChanged, true);
            optionsTab.addView(behaviorCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout whitelistChatsCard = UiSheetComponents.createCard(activity, p);
            whitelistChatsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterWhitelistedChatsTitle),
                    Color.rgb(16, 185, 129), UiDesign.ICON_MESSAGES));
            LinearLayout whitelistChatsList = new LinearLayout(activity);
            whitelistChatsList.setOrientation(LinearLayout.VERTICAL);
            whitelistChatsCard.addView(whitelistChatsList, UiSheetComponents.matchWrap());
            optionsTab.addView(whitelistChatsCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout ioCard = UiSheetComponents.createCard(activity, p);
            ioCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterImportExportTitle),
                    Color.rgb(14, 165, 233), UiDesign.ICON_CONNECTIONS));
            ioCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout ioBody = new LinearLayout(activity);
            ioBody.setOrientation(LinearLayout.VERTICAL);
            ioBody.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12));

            LinearLayout ioBtnRow = new LinearLayout(activity);
            ioBtnRow.setOrientation(LinearLayout.HORIZONTAL);
            ioBtnRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

            TextView impClipBtn = makeActionPill(activity, p, mediumTf, Translator.get(Keys.FilterImportClipboard), true);
            TextView expJsonBtn = makeActionPill(activity, p, mediumTf, Translator.get(Keys.FilterExportJson), false);

            impClipBtn.setOnClickListener(v -> {
                String clip = readClipboard(activity);
                if (TextUtils.isEmpty(clip)) {
                    UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                            Translator.get(Keys.FilterImportNone));
                    return;
                }
                ImportResult res = MessageFilterConfig.importFromJson(clip);
                if (res.totalAdded() > 0 && !MessageFilterConfig.isEnabled()) {
                    MessageFilterConfig.setEnabled(true);
                    MessageFilterHooks.init();
                }
                notifyChanged.run();
                String msg = res.totalAdded() > 0
                        ? String.format(Locale.getDefault(), Translator.get(Keys.FilterImportResult), res.totalAdded())
                        : Translator.get(Keys.FilterImportNone);
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
            });

            expJsonBtn.setOnClickListener(v -> {
                copyClipboard(activity, "TeleVip Next Filters JSON",
                        MessageFilterConfig.exportJson(MessageFilterConfig.getState()));
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterCopiedToClipboard));
            });

            LinearLayout.LayoutParams ioBtnLp1 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams ioBtnLp2 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ioBtnLp2.setMarginStart(UiSheetComponents.dp(activity, 8));
            ioBtnRow.addView(impClipBtn, ioBtnLp1);
            ioBtnRow.addView(expJsonBtn, ioBtnLp2);
            ioBody.addView(ioBtnRow, UiSheetComponents.matchWrap());

            // Row 2: Import Local File (.txt / .json) + Sync Remote Filter URL (FR-063)
            LinearLayout ioBtnRow2 = new LinearLayout(activity);
            ioBtnRow2.setOrientation(LinearLayout.HORIZONTAL);
            ioBtnRow2.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            TextView impFileBtn = makeActionPill(activity, p, mediumTf, Translator.get(Keys.FilterImportFile), false);
            TextView impUrlBtn = makeActionPill(activity, p, mediumTf, Translator.get(Keys.FilterSyncUrl), false);

            impFileBtn.setOnClickListener(v -> {
                if (fileImportBusy.get()) return;
                UiFilePicker.openDocument(activity, "*/*", null, uri -> {
                    if (uri == null || !fileImportBusy.compareAndSet(false, true)) return;
                    impFileBtn.setEnabled(false);
                    impFileBtn.setAlpha(0.55f);
                    Thread worker = new Thread(() -> {
                        ImportResult res = null;
                        try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                            if (is != null) {
                                byte[] buf = new byte[Math.min(8192, FilterListImporter.MAX_REMOTE_BYTES)];
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                int n;
                                while ((n = is.read(buf)) > 0 && baos.size() < FilterListImporter.MAX_REMOTE_BYTES) {
                                    baos.write(buf, 0, Math.min(n, FilterListImporter.MAX_REMOTE_BYTES - baos.size()));
                                }
                                String text = new String(baos.toByteArray(), StandardCharsets.UTF_8);
                                res = FilterListImporter.importFromTextOrJson(text, "File");
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                        final ImportResult finalRes = res;
                        mainHandler.post(() -> {
                            fileImportBusy.set(false);
                            if (dismissed.get() || activity.isFinishing()) return;
                            impFileBtn.setEnabled(MessageFilterConfig.isEnabled());
                            impFileBtn.setAlpha(1f);
                            if (finalRes != null && finalRes.totalAdded() > 0) {
                                if (!MessageFilterConfig.isEnabled()) {
                                    MessageFilterConfig.setEnabled(true);
                                    MessageFilterHooks.init();
                                }
                                notifyChanged.run();
                                String msg = String.format(Locale.getDefault(),
                                        Translator.get(Keys.FilterImportResult), finalRes.totalAdded());
                                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                            } else {
                                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                        Translator.get(Keys.FilterImportNone));
                            }
                        });
                    }, "tv-filter-file-import");
                    worker.setDaemon(true);
                    worker.start();
                });
            });

            impUrlBtn.setOnClickListener(v -> {
                EditText urlEt = UiDialog.createEditText(activity, "https://example.com/anti-ad.txt",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.FilterSyncUrl))
                        .setView(urlEt)
                        .setPositiveButton(Translator.get(Keys.Done), () -> {
                            String url = urlEt.getText().toString().trim();
                            FilterListImporter.fetchAndImportUrl(url, res -> {
                                if (dismissed.get() || activity.isFinishing()) return;
                                if (res.totalAdded() > 0 && !MessageFilterConfig.isEnabled()) {
                                    MessageFilterConfig.setEnabled(true);
                                    MessageFilterHooks.init();
                                }
                                notifyChanged.run();
                                String msg = res.totalAdded() > 0
                                        ? String.format(Locale.getDefault(),
                                        Translator.get(Keys.FilterImportResult), res.totalAdded())
                                        : Translator.get(Keys.FilterImportNone);
                                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                            }, err -> {
                                if (dismissed.get() || activity.isFinishing()) return;
                                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, err);
                            });
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            });

            LinearLayout.LayoutParams io2Lp1 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams io2Lp2 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            io2Lp2.setMarginStart(UiSheetComponents.dp(activity, 8));
            ioBtnRow2.addView(impFileBtn, io2Lp1);
            ioBtnRow2.addView(impUrlBtn, io2Lp2);
            ioBody.addView(ioBtnRow2, UiSheetComponents.topMarginLp(activity, 8));

            ioCard.addView(ioBody, UiSheetComponents.matchWrap());

            ioCard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout clearAllRow = new LinearLayout(activity);
            clearAllRow.setOrientation(LinearLayout.HORIZONTAL);
            clearAllRow.setGravity(Gravity.CENTER);
            clearAllRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));
            clearAllRow.setBackground(UiDesign.createRowRipple(p.ripple));
            TextView clearAllTv = new TextView(activity);
            clearAllTv.setText(Translator.get(Keys.FilterClearAll));
            clearAllTv.setTextColor(errorColor);
            clearAllTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            clearAllTv.setTypeface(mediumTf);
            clearAllRow.addView(clearAllTv);
            clearAllRow.setOnClickListener(v -> new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.FilterClearAll))
                    .setMessage(Translator.get(Keys.FilterClearAllConfirm))
                    .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                        MessageFilterConfig.clearAllRulesAndBans();
                        notifyChanged.run();
                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                Translator.get(Keys.FilterClearAllDone));
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show());
            ioCard.addView(clearAllRow, UiSheetComponents.matchWrap());
            optionsTab.addView(ioCard, UiSheetComponents.topMarginLp(activity, 12));

            // =================================================================
            // MASTER RE-RENDER CALLBACK
            // =================================================================
            renderAllHolder[0] = () -> {
                State st = MessageFilterConfig.getState();
                masterSwitch.setChecked(st.enabled, false);
                if (chatWhitelistSwitchHolder[0] != null) {
                    chatWhitelistSwitchHolder[0].setChecked(st.isChatWhitelisted(chatDialogId), false);
                }

                int hits = MessageFilterEngine.getSessionHitCount();
                if (hits > 0) {
                    hitsPill.setVisibility(View.VISIBLE);
                    hitsPill.setText(String.format(Locale.getDefault(),
                            Translator.get(Keys.FilterSessionHits), hits));
                } else {
                    hitsPill.setVisibility(View.GONE);
                }
                rehideBtn.setVisibility(MessageFilterHooks.hasRevealedMessages() ? View.VISIBLE : View.GONE);

                for (int i = 0; i < displayModeVals.length; i++) {
                    styleChip(activity, p, dmChips[i], st.displayMode == displayModeVals[i]);
                }

                hideBlockedSwitch.setChecked(st.hideBlockedUsers, false);
                swMaskList.setChecked(st.maskChatListPreview, false);
                swBlockMedia.setChecked(st.blockMediaAutoDownload, false);
                swNotif.setChecked(st.suppressNotifications, false);
                swForward.setChecked(st.filterForwardSource, false);
                swOwn.setChecked(st.neverFilterOwnMessages, false);
                swQuoteMask.setChecked(st.quoteMaskEnabled, false);
                swBlockReact.setChecked(st.blockShadowBannedReactions, false);
                swPublicSearch.setChecked(st.filterPublicSearchChannels, false);

                // Rebuild Rules List
                rulesListContainer.removeAllViews();
                List<FilterRule> chatRules = new ArrayList<>();
                List<FilterRule> globalRules = new ArrayList<>();
                for (FilterRule r : st.rules) {
                    if (r == null) continue;
                    if (chatDialogId != 0L) {
                        if (r.includesChat(chatDialogId)) chatRules.add(r);
                        else if (r.hasCategoryScope()) globalRules.add(r);
                    } else {
                        globalRules.add(r);
                    }
                }

                if (chatRules.isEmpty() && globalRules.isEmpty()) {
                    LinearLayout emptyCard = UiSheetComponents.createCard(activity, p);
                    emptyCard.setPadding(
                            UiSheetComponents.dp(activity, 16),
                            UiSheetComponents.dp(activity, 18),
                            UiSheetComponents.dp(activity, 16),
                            UiSheetComponents.dp(activity, 16));

                    TextView emptyTv = new TextView(activity);
                    emptyTv.setText(Translator.get(Keys.FilterNoRules));
                    emptyTv.setTextColor(p.textSecondary);
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    emptyTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1f);
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyCard.addView(emptyTv, UiSheetComponents.matchWrap());

                    TextView tplLabel = new TextView(activity);
                    tplLabel.setText(Translator.get(Keys.FilterPresetsTitle));
                    tplLabel.setTextColor(p.textMuted);
                    tplLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                    tplLabel.setTypeface(mediumTf);
                    tplLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    tplLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams tlLp = UiSheetComponents.matchWrap();
                    tlLp.topMargin = UiSheetComponents.dp(activity, 14);
                    tlLp.bottomMargin = UiSheetComponents.dp(activity, 8);
                    emptyCard.addView(tplLabel, tlLp);

                    WrapChipGroup tplGroup = new WrapChipGroup(activity, 7f, 7f, rtl);
                    for (PresetPack pack : MessageFilterConfig.getBuiltinPresets()) {
                        TextView tChip = makeChip(activity, p, mediumTf, "+ " + templateDisplayLabel(pack));
                        styleChip(activity, p, tChip, true);
                        tChip.setOnClickListener(v -> openRuleEditor.open(null, pack));
                        tplGroup.addView(tChip);
                    }
                    emptyCard.addView(tplGroup, UiSheetComponents.matchWrap());
                    rulesListContainer.addView(emptyCard, UiSheetComponents.matchWrap());
                } else {
                    if (chatDialogId != 0L && !chatRules.isEmpty()) {
                        LinearLayout chatCard = UiSheetComponents.createCard(activity, p);
                        chatCard.addView(CreditsSheet.createSectionHeaderRow(
                                activity, p, mediumTf,
                                Translator.get(Keys.FilterSectionChatRules) + " (" + chatRules.size() + ")",
                                Color.rgb(59, 130, 246), UiDesign.ICON_MESSAGES));
                        for (FilterRule r : chatRules) {
                            chatCard.addView(UiSheetComponents.createDivider(activity, p));
                            chatCard.addView(buildRuleRow(
                                    activity, p, mediumTf, rtl, errorColor, warnColor, successColor,
                                    r, chatDialogId, chatTitle, false,
                                    () -> openRuleEditor.open(r, null), notifyChanged, notifyRuleSwitchToggled));
                        }
                        rulesListContainer.addView(chatCard, UiSheetComponents.matchWrap());
                    }

                    if (!globalRules.isEmpty()) {
                        LinearLayout gCard = UiSheetComponents.createCard(activity, p);
                        String rulesHdrKey = chatDialogId != 0L
                                ? Keys.FilterSectionGlobalRules
                                : Keys.FilterTabRules;
                        gCard.addView(CreditsSheet.createSectionHeaderRow(
                                activity, p, mediumTf,
                                Translator.get(rulesHdrKey) + " (" + globalRules.size() + ")",
                                Color.rgb(139, 92, 246), UiDesign.ICON_MESSAGES));
                        for (FilterRule r : globalRules) {
                            gCard.addView(UiSheetComponents.createDivider(activity, p));
                            boolean allowPerChatMute = chatDialogId != 0L
                                    && r.hasCategoryScope() && !r.includesChat(chatDialogId);
                            gCard.addView(buildRuleRow(
                                    activity, p, mediumTf, rtl, errorColor, warnColor, successColor,
                                    r, chatDialogId, chatTitle, allowPerChatMute,
                                    () -> openRuleEditor.open(r, null), notifyChanged, notifyRuleSwitchToggled));
                        }
                        LinearLayout.LayoutParams gcLp = UiSheetComponents.matchWrap();
                        if (rulesListContainer.getChildCount() > 0) {
                            gcLp.topMargin = UiSheetComponents.dp(activity, 12);
                        }
                        rulesListContainer.addView(gCard, gcLp);
                    }
                }

                // Rebuild Shadow Ban List
                banListContainer.removeAllViews();
                if (st.shadowBans.isEmpty()) {
                    banListContainer.addView(UiSheetComponents.createDivider(activity, p));
                    TextView emptyBan = new TextView(activity);
                    emptyBan.setText(Translator.get(Keys.FilterShadowBanEmpty));
                    emptyBan.setTextColor(p.textSecondary);
                    emptyBan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    emptyBan.setGravity(Gravity.CENTER);
                    emptyBan.setPadding(
                            UiSheetComponents.dp(activity, 16),
                            UiSheetComponents.dp(activity, 16),
                            UiSheetComponents.dp(activity, 16),
                            UiSheetComponents.dp(activity, 16));
                    banListContainer.addView(emptyBan, UiSheetComponents.matchWrap());
                } else {
                    for (ShadowBanEntry b : st.shadowBans) {
                        banListContainer.addView(UiSheetComponents.createDivider(activity, p));
                        final long banPeerId = b.peerId;
                        final String banLabel = b.getDisplayLabel();
                        banListContainer.addView(buildRemovableItemRow(
                                activity, p, rtl,
                                banLabel,
                                "ID " + banPeerId,
                                () -> new UiDialog.Builder(activity)
                                        .setTitle(Translator.get(Keys.FilterTabShadowBan))
                                        .setMessage(banLabel + " (ID " + banPeerId + ")")
                                        .setPositiveButton(Translator.get(Keys.AiDeleteAction), () -> {
                                            MessageFilterConfig.removeShadowBan(banPeerId);
                                            notifyChanged.run();
                                            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                                    Translator.get(Keys.FilterShadowBanRemoved));
                                        })
                                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                                        .show()));
                    }
                }

                // Rebuild Whitelisted Chats Card
                whitelistChatsList.removeAllViews();
                if (st.whitelistedChats.isEmpty()) {
                    whitelistChatsCard.setVisibility(View.GONE);
                } else {
                    whitelistChatsCard.setVisibility(View.VISIBLE);
                    for (MessageFilterConfig.ChatRef chat : st.whitelistedChats) {
                        if (chat == null || chat.id == 0L) continue;
                        final long did = chat.id;
                        String title = chat.title;
                        if (TextUtils.isEmpty(title)) {
                            title = MessageSnapshotExtractor.resolveLocalPeerTitle(did);
                        }
                        if (TextUtils.isEmpty(title)) {
                            title = "Chat " + did;
                        }
                        final String finalTitle = title;
                        whitelistChatsList.addView(UiSheetComponents.createDivider(activity, p));
                        whitelistChatsList.addView(buildRemovableItemRow(
                                activity, p, rtl, finalTitle, "ID " + did,
                                () -> new UiDialog.Builder(activity)
                                        .setTitle(Translator.get(Keys.FilterWhitelistedChatsTitle))
                                        .setMessage(finalTitle + " (ID " + did + ")")
                                        .setPositiveButton(Translator.get(Keys.AiDeleteAction), () -> {
                                            MessageFilterConfig.setChatWhitelisted(did, null, false);
                                            notifyChanged.run();
                                        })
                                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                                        .show()));
                    }
                }

                // Apply master-OFF dimming & interactive disable across all 3 tabs
                boolean masterOn = st.enabled;
                applyMasterEnabledState(topActionsRow, masterOn);
                applyMasterEnabledState(sandboxCard, masterOn);
                applyMasterEnabledState(rulesListContainer, masterOn);
                if (chatBannerHolder[0] != null) {
                    applyMasterEnabledState(chatBannerHolder[0], masterOn);
                }
                applyMasterEnabledState(blockedCard, masterOn);
                applyMasterEnabledState(banCard, masterOn);
                if (activeResolve[0] != null) {
                    banAddBtn.setEnabled(false);
                }
                applyMasterEnabledState(displayCard, masterOn);
                applyMasterEnabledState(behaviorCard, masterOn);
                applyMasterEnabledState(whitelistChatsCard, masterOn);
                applyMasterEnabledState(ioCard, masterOn);
                if (fileImportBusy.get()) {
                    impFileBtn.setEnabled(false);
                }

                runSandboxTest.run();
            };

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
                View focused = sheet.dialog.getCurrentFocus();
                hideKeyboard(activity, focused != null ? focused : testEt);
                if (activeResolve[0] != null) {
                    activeResolve[0].cancel();
                    activeResolve[0] = null;
                }
                if (deferredRenderHolder[0] != null) {
                    mainHandler.removeCallbacks(deferredRenderHolder[0]);
                    deferredRenderHolder[0] = null;
                }
                if (hideToastHolder[0] != null) {
                    mainHandler.removeCallbacks(hideToastHolder[0]);
                    hideToastHolder[0] = null;
                }
            });

            renderAllHolder[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyMasterEnabledState(View container, boolean enabled) {
        if (container == null) return;
        container.setAlpha(enabled ? 1f : 0.45f);
        setSubtreeEnabled(container, enabled);
    }

    private static void setSubtreeEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                setSubtreeEnabled(vg.getChildAt(i), enabled);
            }
        }
    }

    private static View buildQuickShadowBanRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            long peerId,
            String username,
            String displayName,
            boolean isForwardSource,
            TextView toastView,
            Handler mainHandler,
            Runnable[] hideToastHolder,
            Runnable onChanged) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 52));
        row.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView subTv = new TextView(activity);
        subTv.setText(displayName + (username != null ? " (@" + username + ")" : ""));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);
        textCol.addView(subTv);

        TextView badgeTv = new TextView(activity);
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        badgeTv.setTypeface(mediumTf);
        badgeTv.setSingleLine(true);
        badgeTv.setEllipsize(TextUtils.TruncateAt.END);
        badgeTv.setPadding(
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(UiSheetComponents.dp(activity, 11));
        badgeTv.setBackground(badgeBg);

        final int dangerBg = ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 38);
        final int dangerBadgeFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed,
                ContrastGuard.compositeOver(dangerBg, p.cardFillTop),
                ContrastGuard.MIN_TEXT_CONTRAST);
        final int accentBadgeFg = ContrastGuard.ensureContrast(
                p.tokens.accentText,
                ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                ContrastGuard.MIN_TEXT_CONTRAST);

        Runnable syncBanUi = () -> {
            State st = MessageFilterConfig.getState();
            boolean banned = st.isShadowBanned(peerId);
            if (isForwardSource) {
                titleTv.setText(Translator.get(banned ? Keys.FilterUnbanForward : Keys.FilterShadowBanForward));
            } else {
                titleTv.setText(Translator.get(banned ? Keys.FilterUnbanSender : Keys.FilterShadowBanSender));
            }
            titleTv.setTextColor(banned ? p.textPrimary : p.tokens.dangerRed);
            badgeTv.setText(banned ? Translator.get(Keys.FilterReasonShadowBan) : Translator.get(Keys.FilterShadowBanAdd));
            badgeTv.setTextColor(banned ? accentBadgeFg : dangerBadgeFg);
            badgeBg.setColor(banned ? p.accentSoft : dangerBg);
        };
        syncBanUi.run();

        row.setOnClickListener(v -> {
            State st = MessageFilterConfig.getState();
            if (st.isShadowBanned(peerId)) {
                MessageFilterConfig.removeShadowBan(peerId);
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterShadowBanRemoved));
            } else {
                if (!MessageFilterConfig.isEnabled()) {
                    MessageFilterConfig.setEnabled(true);
                    MessageFilterHooks.init();
                }
                MessageFilterConfig.addShadowBan(peerId, username, displayName);
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterShadowBanAdded));
            }
            syncBanUi.run();
            if (onChanged != null) onChanged.run();
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
        row.addView(textCol, tLp);
        row.addView(badgeTv, UiSheetComponents.wrapWrap());
        return row;
    }

    // =========================================================================
    // Rule List Row & Helpers
    // =========================================================================

    private static View buildRuleRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int errorColor,
            int warnColor,
            int successColor,
            FilterRule rule,
            long contextDialogId,
            String contextChatTitle,
            boolean allowPerChatMute,
            Runnable onEdit,
            Runnable onHardChanged,
            Runnable onSwitchToggled) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 56));
        row.setPaddingRelative(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, allowPerChatMute ? 14 : 6),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onEdit.run());

        final boolean[] ruleEnabledState = {rule.enabled};
        final boolean[] mutedInChatState = {allowPerChatMute && rule.excludesChat(contextDialogId)};

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setText(rule.getDisplayLabel());
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(subTv);

        final int blkCount = MessageFilterConfig.parseKeywordTokens(rule.getEffectiveBlockPattern()).size();
        final int whtCount = MessageFilterConfig.parseKeywordTokens(rule.getEffectiveWhitelistPattern()).size();
        final int effTypeMask = rule.getEffectiveTypeMask();
        final String scopeSum = FilterScopePicker.formatScopeSummary(rule);

        Runnable syncRowVisuals = () -> {
            boolean dimmed = !ruleEnabledState[0] || mutedInChatState[0];
            titleTv.setTextColor(dimmed ? p.textMuted : p.textPrimary);
            int mutedMetaColor = dimmed ? p.textMuted : p.textSecondary;

            SpannableStringBuilder meta = new SpannableStringBuilder();
            if (blkCount > 0) {
                appendColoredSegment(meta,
                        String.format(Locale.getDefault(), Translator.get(Keys.FilterRuleBlockCount), blkCount),
                        dimmed ? p.textMuted : errorColor, mutedMetaColor);
            }
            if (whtCount > 0) {
                appendColoredSegment(meta,
                        String.format(Locale.getDefault(), Translator.get(Keys.FilterRuleWhitelistCount), whtCount),
                        dimmed ? p.textMuted : successColor, mutedMetaColor);
            }
            if (effTypeMask != MessageFilterConfig.TYPE_MASK_ANY) {
                appendColoredSegment(meta, formatTypeMaskShort(effTypeMask), mutedMetaColor, mutedMetaColor);
            }
            if (rule.caseSensitive) {
                appendColoredSegment(meta, Translator.get(Keys.FilterModeCase), mutedMetaColor, mutedMetaColor);
            }
            if (!scopeSum.isEmpty()) {
                appendColoredSegment(meta, scopeSum, mutedMetaColor, mutedMetaColor);
            }
            if (mutedInChatState[0]) {
                appendColoredSegment(meta, Translator.get(Keys.FilterExcludedInChat), warnColor, mutedMetaColor);
            }
            if (meta.length() > 0) {
                subTv.setText(meta);
                subTv.setTextColor(mutedMetaColor);
                subTv.setVisibility(View.VISIBLE);
            } else {
                subTv.setVisibility(View.GONE);
            }
        };
        syncRowVisuals.run();

        boolean initialSwitchChecked = allowPerChatMute
                ? (ruleEnabledState[0] && !mutedInChatState[0])
                : ruleEnabledState[0];
        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialSwitchChecked, p);
        sw.setOnClickListener(v -> {
            boolean nextChecked;
            if (allowPerChatMute) {
                if (!ruleEnabledState[0]) {
                    ruleEnabledState[0] = true;
                    mutedInChatState[0] = false;
                    MessageFilterConfig.setRuleEnabled(rule.id, true);
                    MessageFilterConfig.setRuleExcludedInChat(rule.id, contextDialogId, contextChatTitle, false);
                } else {
                    mutedInChatState[0] = !mutedInChatState[0];
                    MessageFilterConfig.setRuleExcludedInChat(
                            rule.id, contextDialogId, contextChatTitle, mutedInChatState[0]);
                }
                nextChecked = ruleEnabledState[0] && !mutedInChatState[0];
            } else {
                ruleEnabledState[0] = !ruleEnabledState[0];
                MessageFilterConfig.setRuleEnabled(rule.id, ruleEnabledState[0]);
                nextChecked = ruleEnabledState[0];
            }
            sw.setChecked(nextChecked, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            syncRowVisuals.run();
            onSwitchToggled.run();
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
        row.addView(textCol, tLp);
        row.addView(sw, swLp);

        if (!allowPerChatMute) {
            swLp.setMarginEnd(UiSheetComponents.dp(activity, 12));
            ImageView delBtn = new ImageView(activity);
            delBtn.setImageDrawable(UiDesign.UiIcons.closeIcon(p.textSecondary));
            delBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int iconPad = UiSheetComponents.dp(activity, 11);
            delBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
            delBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 20)));
            delBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.FilterDeleteRule))
                    .setMessage(rule.getDisplayLabel())
                    .setPositiveButton(Translator.get(Keys.FilterDeleteRule), () -> {
                        MessageFilterConfig.removeRule(rule.id);
                        onHardChanged.run();
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show());
            LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
            row.addView(delBtn, delLp);
        }
        return row;
    }

    private static View buildRemovableItemRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            String title,
            String subtitle,
            Runnable onRemove) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
        row.setPaddingRelative(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 6),
                UiSheetComponents.dp(activity, 8));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setSingleLine(true);
        tTv.setEllipsize(TextUtils.TruncateAt.END);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(tTv);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sTv = new TextView(activity);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setSingleLine(true);
            sTv.setEllipsize(TextUtils.TruncateAt.END);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            col.addView(sTv);
        }

        ImageView remBtn = new ImageView(activity);
        remBtn.setImageDrawable(UiDesign.UiIcons.closeIcon(p.textSecondary));
        remBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconPad = UiSheetComponents.dp(activity, 11);
        remBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
        remBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 20)));
        remBtn.setOnClickListener(v -> onRemove.run());

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
        row.addView(col, cLp);
        row.addView(remBtn, bLp);
        return row;
    }

    private static UiDesign.PillSwitchView addStateToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String title,
            String subtitle,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onChanged,
            boolean withDivider) {
        return UiSheetComponents.addToggleRow(
                activity, p, null, rtl, card, title, subtitle,
                () -> getter.get(MessageFilterConfig.getState()),
                next -> {
                    State s = MessageFilterConfig.getMutableCopy();
                    setter.set(s, next);
                    MessageFilterConfig.saveState(s);
                },
                onChanged,
                withDivider);
    }

    // -------------------------------------------------------------------------
    // Shared package-private UI & IO helpers (used by MessageFilterRuleEditorPage)
    // -------------------------------------------------------------------------

    static TextView makeFieldLabel(Context ctx, UiDesign.Palette p, Typeface tf, boolean rtl, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(tf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    static TextView makeFieldHint(Context ctx, UiDesign.Palette p, boolean rtl, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.textMuted);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setLineSpacing(UiSheetComponents.dp(ctx, 1.5f), 1f);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    static EditText buildInputField(Context ctx, UiDesign.Palette p, boolean rtl, String hint) {
        EditText et = new EditText(ctx);
        et.setBackground(null);
        et.setHint(hint);
        et.setTextColor(p.textPrimary);
        et.setHintTextColor(p.textMuted);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setPadding(
                UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 8),
                UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 8));
        return et;
    }

    static LinearLayout wrapInputWithClear(Context ctx, UiDesign.Palette p, boolean rtl, EditText et) {
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(UiSheetComponents.dp(ctx, 44));
        pill.setPaddingRelative(
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 4),
                UiSheetComponents.dp(ctx, 2));
        pill.setBackground(UiDesign.createInsetSurfaceDrawable(
                p, UiSheetComponents.dp(ctx, p.usesFloatingChrome ? 14f : 10f)));

        ImageView clear = new ImageView(ctx);
        clear.setImageDrawable(UiDesign.UiIcons.closeIcon(p.textSecondary));
        clear.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int clearPad = UiSheetComponents.dp(ctx, 12);
        clear.setPadding(clearPad, clearPad, clearPad, clearPad);
        clear.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 20)));
        clear.setVisibility(et.getText() != null && et.getText().length() > 0 ? View.VISIBLE : View.GONE);
        clear.setOnClickListener(v -> et.setText(""));
        et.addTextChangedListener(new SimpleTextWatcher(() ->
                clear.setVisibility(et.getText() != null && et.getText().length() > 0 ? View.VISIBLE : View.GONE)));

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etLp.setMarginEnd(UiSheetComponents.dp(ctx, 4));
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(ctx, 40), UiSheetComponents.dp(ctx, 40));
        pill.addView(et, etLp);
        pill.addView(clear, clLp);
        return pill;
    }

    static TextView makeChip(Context ctx, UiDesign.Palette p, Typeface tf, String text) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setTypeface(tf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(ctx, 40));
        chip.setPadding(
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 8),
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 8));
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 13)));
        chip.setClipToOutline(true);
        UiDesign.attachPressScale(chip);
        styleChip(ctx, p, chip, false);
        return chip;
    }

    static TextView makeActionPill(Context ctx, UiDesign.Palette p, Typeface tf, String text, boolean primary) {
        TextView tv = UiSheetComponents.createActionButton(
                ctx, p, tf, text, primary ? UiSheetComponents.BUTTON_PRIMARY : UiSheetComponents.BUTTON_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        if (primary) {
            tv.setTextColor(p.tokens.onAccentText);
        }
        return tv;
    }

    static void styleChip(Context ctx, UiDesign.Palette p, TextView chip, boolean selected) {
        float radius = UiSheetComponents.dp(ctx, 13);
        if (selected) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radius);
            bg.setColor(p.accentSoft);
            bg.setStroke(
                    Math.max(1, UiSheetComponents.dp(ctx, 0.8f)),
                    ContrastGuard.withAlpha(p.accentBlue, 95));
            chip.setBackground(bg);
            int selFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText,
                    ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                    ContrastGuard.MIN_TEXT_CONTRAST);
            chip.setTextColor(selFg);
        } else {
            chip.setBackground(UiDesign.createPillDrawable(p, radius));
            chip.setTextColor(p.textPrimary);
        }
    }

    static String templateDisplayLabel(PresetPack pack) {
        if (pack == null) return "";
        if (!TextUtils.isEmpty(pack.labelKey)) {
            String t = Translator.get(pack.labelKey);
            if (!TextUtils.isEmpty(t) && !pack.labelKey.equals(t)) return t;
        }
        return pack.label != null ? pack.label : "";
    }

    static void appendMeta(StringBuilder sb, String part) {
        if (TextUtils.isEmpty(part)) return;
        if (sb.length() > 0) sb.append(" \u00B7 ");
        sb.append(part);
    }

    static void appendColoredSegment(
            SpannableStringBuilder sb, String text, int textColor, int sepColor) {
        if (TextUtils.isEmpty(text)) return;
        if (sb.length() > 0) {
            int sepStart = sb.length();
            sb.append(" \u00B7 ");
            sb.setSpan(new ForegroundColorSpan(sepColor), sepStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(textColor), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    static String formatTypeMaskShort(int typeMask) {
        int m = typeMask & MessageFilterConfig.TYPE_MASK_ALL_KNOWN;
        if (m == 0) return "";
        int[] bits = {
                MessageFilterConfig.TYPE_BIT_LINK,
                MessageFilterConfig.TYPE_BIT_BUTTON,
                MessageFilterConfig.TYPE_BIT_MEDIA,
                MessageFilterConfig.TYPE_BIT_FORWARDED,
                MessageFilterConfig.TYPE_BIT_STICKER,
                MessageFilterConfig.TYPE_BIT_BOT
        };
        String[] labels = {
                Translator.get(Keys.FilterTypeLink),
                Translator.get(Keys.FilterTypeButton),
                Translator.get(Keys.FilterTypeMedia),
                Translator.get(Keys.FilterTypeForwarded),
                Translator.get(Keys.FilterTypeSticker),
                Translator.get(Keys.FilterTypeBot)
        };
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (int i = 0; i < bits.length; i++) {
            if ((m & bits[i]) != 0) {
                if (count < 2) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(labels[i]);
                }
                count++;
            }
        }
        if (count > 2) {
            sb.append(" +").append(count - 2);
        }
        return sb.toString();
    }

    private static String readClipboard(Context ctx) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence cs = clip.getItemAt(0).coerceToText(ctx);
            return cs != null ? cs.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void copyClipboard(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && text != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
            }
        } catch (Throwable ignored) {}
    }

    static void hideKeyboard(Context ctx, View v) {
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    static LinearLayout.LayoutParams startMarginLp(Context ctx, float dpVal) {
        LinearLayout.LayoutParams lp = UiSheetComponents.wrapWrap();
        lp.setMarginStart(UiSheetComponents.dp(ctx, dpVal));
        return lp;
    }

    private static final class SimpleTextWatcher implements TextWatcher {
        private final Runnable onAfter;

        SimpleTextWatcher(Runnable onAfter) {
            this.onAfter = onAfter;
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override public void afterTextChanged(Editable s) { onAfter.run(); }
    }
}
