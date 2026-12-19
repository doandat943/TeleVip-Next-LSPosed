package com.magiii.televipnext.features.filters.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.PresetPack;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ShadowBanEntry;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.filters.MessageSnapshotExtractor;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Unified configuration bottom sheet for Message Filters, providing three entry points:
 * {@link #show} (Global Settings), {@link #showForChat} (in-chat manager), and
 * {@link #showForMessage} (direct message-context rule composer with keyword suggestions
 * and 1-tap Shadow Ban). Rule editing is delegated to {@link MessageFilterRuleEditorPage}.
 */
public final class MessageFiltersSheet {

    private static final UiOptionSpec OPT_ADD_RULE = UiOptionSpec.of("AddRule", Keys.FilterAddRule);
    private static final UiOptionSpec OPT_HIDE_BLOCKED = UiOptionSpec.of("HideBlocked", Keys.FilterHideBlocked);
    private static final UiOptionSpec OPT_FILTER_FORWARD = UiOptionSpec.of(
            "FilterForward", Keys.FilterOptFilterForward, Keys.FilterOptFilterForwardDesc);
    private static final UiOptionSpec OPT_SHADOW_BAN_ADD = UiOptionSpec.of("ShadowBanAdd", Keys.FilterShadowBanAdd);
    private static final UiOptionSpec OPT_DISPLAY_MODE = UiOptionSpec.of("DisplayMode", Keys.FilterDisplayMode);
    private static final UiOptionSpec OPT_MASK_CHAT_LIST = UiOptionSpec.of("MaskChatList", Keys.FilterOptMaskChatList);
    private static final UiOptionSpec OPT_BLOCK_MEDIA = UiOptionSpec.of("BlockMedia", Keys.FilterOptBlockMedia);
    private static final UiOptionSpec OPT_SUPPRESS_NOTIF = UiOptionSpec.of("SuppressNotif", Keys.FilterOptSuppressNotif);
    private static final UiOptionSpec OPT_NEVER_OWN = UiOptionSpec.of("NeverOwn", Keys.FilterOptNeverOwn);
    private static final UiOptionSpec OPT_QUOTE_MASK = UiOptionSpec.of("QuoteMask", Keys.FilterOptQuoteMask);
    private static final UiOptionSpec OPT_BLOCK_REACTIONS = UiOptionSpec.of("BlockReactions", Keys.FilterOptBlockReactions);
    private static final UiOptionSpec OPT_PUBLIC_SEARCH = UiOptionSpec.of("PublicSearch", Keys.FilterOptPublicSearch);
    private static final UiOptionSpec OPT_ZALGO = UiOptionSpec.of("ZalgoText", Keys.FilterZalgoText, Keys.FilterZalgoTextDesc);
    private static final UiOptionSpec OPT_WHITELISTED_CHATS = UiOptionSpec.of("WhitelistedChats", Keys.FilterWhitelistedChats);
    private static final UiOptionSpec OPT_IMPORT_EXPORT = UiOptionSpec.of("ImportExport", Keys.FilterImportExport);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.MessageFilters, UiSheetSpec.TAB_CHATS, Keys.FiltersAutomationSettings)
            .keywords("keyword filter anti-ad shadow ban block spam quote mask reactions zalgo glitch text")
            .options(
                    OPT_ADD_RULE,
                    OPT_HIDE_BLOCKED,
                    OPT_FILTER_FORWARD,
                    OPT_SHADOW_BAN_ADD,
                    OPT_DISPLAY_MODE,
                    OPT_MASK_CHAT_LIST,
                    OPT_BLOCK_MEDIA,
                    OPT_SUPPRESS_NOTIF,
                    OPT_NEVER_OWN,
                    OPT_QUOTE_MASK,
                    OPT_BLOCK_REACTIONS,
                    OPT_PUBLIC_SEARCH,
                    OPT_ZALGO,
                    OPT_WHITELISTED_CHATS,
                    OPT_IMPORT_EXPORT)
            .build();

    @FunctionalInterface
    private interface RuleEditorOpener {
        void open(FilterRule existingRule, PresetPack template);
    }

    private MessageFiltersSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        showInternal(ctx, p != null ? p : UiDesign.Palette.of(Theme.isLight()), 0L, null, onChanged, true);
    }

    public static void showForChat(Context ctx, long dialogId, String chatTitle, Runnable onChanged) {
        showInternal(ctx, UiDesign.Palette.of(Theme.isLight()), dialogId, chatTitle, onChanged, false);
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
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            int errorColor = p.tokens.dangerRed;
            int successColor = p.tokens.successGreen;
            EditText[] activeInputHolder = new EditText[1];

            long dialogId = snapshot.dialogId;
            String resolvedTitle = !TextUtils.isEmpty(chatTitle)
                    ? chatTitle.trim()
                    : (dialogId != 0L ? MessageSnapshotExtractor.resolveLocalPeerTitle(dialogId) : null);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.FilterQuickTitle), resolvedTitle, 0.88f, 680)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final Runnable autoDismiss = sheet::dismiss;
            MessageFilterRuleEditorPage.populateRuleEditorContent(
                    activity, sheet, content, p, mediumTf, rtl, errorColor, successColor,
                    dialogId, resolvedTitle, null, null, snapshot,
                    activeInputHolder,
                    onChanged, () -> MainThread.postDelayed(autoDismiss, 450));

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
                    banCard.addView(MessageFilterSheetWidgets.buildQuickShadowBanRow(
                            activity, sheet, p, mediumTf, rtl, normSender, sUn, sName, false,
                            onChanged));
                }
                if (showSenderBan && showForwardBan) {
                    banCard.addView(UiSheetComponents.createDivider(activity, p));
                }
                if (showForwardBan) {
                    String fName = !TextUtils.isEmpty(snapshot.forwardSourceName)
                            ? snapshot.forwardSourceName
                            : ("ID " + normForward);
                    String fUn = MessageSnapshotExtractor.resolveLocalPeerUsername(snapshot.forwardPeerId);
                    banCard.addView(MessageFilterSheetWidgets.buildQuickShadowBanRow(
                            activity, sheet, p, mediumTf, rtl, normForward, fUn, fName, true,
                            onChanged));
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
                AndroidHelpers.hideKeyboard(activity, activeInputHolder[0]);
                sheet.dismiss();
                MainThread.postDelayed(() -> showForChat(activity, dialogId, resolvedTitle, onChanged), 180);
            });
            openAllCard.addView(openAllRow, UiSheetComponents.matchWrap());
            content.addView(openAllCard, UiSheetComponents.topMarginLp(activity, 10));

            sheet.dialog.setOnDismissListener(d -> {
                MainThread.removeCallbacks(autoDismiss);
                View focused = sheet.dialog.getCurrentFocus();
                AndroidHelpers.hideKeyboard(activity, focused != null ? focused : activeInputHolder[0]);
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
            Runnable onChanged,
            boolean bindDeepLinks) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            final long chatDialogId = contextDialogId;
            final String chatTitle = !TextUtils.isEmpty(contextChatTitle)
                    ? contextChatTitle.trim()
                    : (chatDialogId != 0L ? MessageSnapshotExtractor.resolveLocalPeerTitle(chatDialogId) : null);
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();
            final int errorColor = p.tokens.dangerRed;
            final int successColor = p.tokens.successGreen;
            final int warnColor = p.tokens.warningOrange;
            final Runnable[] deferredRenderHolder = new Runnable[1];
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final TelegramChannelClient.Handle[] activeResolve = new TelegramChannelClient.Handle[1];

            String subtitle = chatDialogId != 0L
                    ? (!TextUtils.isEmpty(chatTitle) ? chatTitle : ("Chat " + chatDialogId))
                    : null;
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.MessageFilters), subtitle, 0.92f, 760);
            UiSheetScope ui = bindDeepLinks ? UiSheetScope.of(sheet, mediumTf) : null;
            sheet.enableKeyboardInsets();

            final Runnable[] renderAllHolder = new Runnable[1];
            final Runnable notifyChanged = () -> {
                if (deferredRenderHolder[0] != null) {
                    MainThread.removeCallbacks(deferredRenderHolder[0]);
                    deferredRenderHolder[0] = null;
                }
                if (renderAllHolder[0] != null) renderAllHolder[0].run();
                if (onChanged != null) onChanged.run();
            };

            final Runnable notifyRuleSwitchToggled = () -> {
                if (onChanged != null) onChanged.run();
                if (deferredRenderHolder[0] != null) {
                    MainThread.removeCallbacks(deferredRenderHolder[0]);
                }
                Runnable deferred = () -> {
                    deferredRenderHolder[0] = null;
                    if (!dismissed.get() && !activity.isFinishing() && renderAllHolder[0] != null) {
                        renderAllHolder[0].run();
                    }
                };
                deferredRenderHolder[0] = deferred;
                MainThread.postDelayed(deferred, 210L);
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
            if (ui != null) ui.bindMaster(masterSwitch);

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
            UiBottomSheet.TabController tabs = ui != null
                    ? ui.tabs(Keys.FilterTabRules, Keys.FilterTabShadowBan, Keys.FilterTabOptions)
                    : sheet.setupTabs(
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
                            chatDialogId, chatTitle, existingRule, templatePack, notifyChanged);

            // =================================================================
            // TAB 0: RULES (List-first: [+ Add Rule] [Test] + Collapsible Test + Rules List)
            // =================================================================
            LinearLayout topActionsRow = new LinearLayout(activity);
            topActionsRow.setOrientation(LinearLayout.HORIZONTAL);
            topActionsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            topActionsRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView addRuleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    "+ " + Translator.get(Keys.FilterAddRule),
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
            sandboxCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterTestTitle),
                    Color.rgb(16, 185, 129), UiVectorIcons.ICON_SPARKLES));
            sandboxCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout sandboxBody = new LinearLayout(activity);
            sandboxBody.setOrientation(LinearLayout.VERTICAL);
            sandboxBody.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12));

            EditText testEt = MessageFilterSheetWidgets.buildInputField(activity, p, rtl, Translator.get(Keys.FilterTestHint));
            testEt.setSingleLine(false);
            testEt.setMaxLines(3);
            LinearLayout testPill = MessageFilterSheetWidgets.wrapInputWithClear(activity, p, rtl, testEt);
            sandboxBody.addView(testPill, UiSheetComponents.matchWrap());

            TextView verdictTv = new TextView(activity);
            verdictTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            verdictTv.setTypeface(mediumTf);
            verdictTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            verdictTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            verdictTv.setVisibility(View.GONE);
            sandboxBody.addView(verdictTv, UiSheetComponents.topMarginLp(activity, 8));

            final int[] cachedSandboxVersion = {-1};
            final MessageFilterEngine.CompiledEvaluator[] cachedSandboxEvaluator = {null};
            Runnable runSandboxTest = () -> {
                String sample = testEt.getText() != null ? testEt.getText().toString() : "";
                if (sample.trim().isEmpty()) {
                    verdictTv.setVisibility(View.GONE);
                    return;
                }
                int curVer = MessageFilterConfig.getVersion();
                if (cachedSandboxEvaluator[0] == null || cachedSandboxVersion[0] != curVer) {
                    State testState = MessageFilterConfig.getMutableCopy();
                    testState.enabled = true;
                    cachedSandboxEvaluator[0] = MessageFilterEngine.compile(testState);
                    cachedSandboxVersion[0] = curVer;
                }
                MessageFilterEngine.CompiledEvaluator evaluator = cachedSandboxEvaluator[0];
                State liveState = MessageFilterConfig.getState();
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
                    res = evaluator.evaluate(snap);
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
                        res = evaluator.evaluate(snap);
                    }
                    if (!res.isMatched() && liveState != null && liveState.rules != null) {
                        Set<Long> probedTargets = new LinkedHashSet<>();
                        for (FilterRule r : liveState.rules) {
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
                                res = evaluator.evaluate(snap);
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
                    verdictTv.setText(Translator.get(Keys.FilterTestMatched, reason, ms));
                } else {
                    verdictTv.setTextColor(successColor);
                    verdictTv.setText(Translator.get(Keys.FilterTestAllowed));
                }
            };
            testEt.addTextChangedListener(new MessageFilterSheetWidgets.SimpleTextWatcher(runSandboxTest));

            testToggleBtn.setOnClickListener(v -> {
                boolean show = sandboxCard.getVisibility() != View.VISIBLE;
                sandboxCard.setVisibility(show ? View.VISIBLE : View.GONE);
                testToggleBtn.setTextColor(show ? p.tokens.accentText : p.textPrimary);
                if (!show) AndroidHelpers.hideKeyboard(activity, testEt);
            });
            if (ui != null) {
                ui.bind(addRuleBtn, OPT_ADD_RULE);
                ui.bind(testToggleBtn, Keys.FilterTestToggle);
            }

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
            UiDesign.PillSwitchView hideBlockedSwitch = MessageFilterSheetWidgets.addStateToggleRow(
                    activity, p, rtl, blockedCard,
                    Translator.get(Keys.FilterHideBlocked),
                    Translator.get(Keys.FilterHideBlockedDesc),
                    s -> s.hideBlockedUsers,
                    (s, val) -> s.hideBlockedUsers = val,
                    notifyChanged,
                    false);
            bindSwitchRow(ui, hideBlockedSwitch, OPT_HIDE_BLOCKED);
            UiDesign.PillSwitchView swForward = MessageFilterSheetWidgets.addStateToggleRow(
                    activity, p, rtl, blockedCard,
                    Translator.get(Keys.FilterOptFilterForward),
                    Translator.get(Keys.FilterOptFilterForwardDesc),
                    s -> s.filterForwardSource,
                    (s, val) -> s.filterForwardSource = val,
                    notifyChanged,
                    true);
            bindSwitchRow(ui, swForward, OPT_FILTER_FORWARD);
            shadowTab.addView(blockedCard, UiSheetComponents.matchWrap());

            LinearLayout banCard = UiSheetComponents.createCard(activity, p);
            banCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.FilterTabShadowBan),
                    Color.rgb(229, 72, 77), UiVectorIcons.ICON_GHOST));
            banCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout banComposer = new LinearLayout(activity);
            banComposer.setOrientation(LinearLayout.VERTICAL);
            banComposer.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 12));

            EditText banInputEt = MessageFilterSheetWidgets.buildInputField(activity, p, rtl, Translator.get(Keys.FilterShadowBanHint));
            LinearLayout banInputPill = MessageFilterSheetWidgets.wrapInputWithClear(activity, p, rtl, banInputEt);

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
                AndroidHelpers.hideKeyboard(activity, banInputEt);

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
                        sheet.showToast(Translator.get(Keys.FilterShadowBanAdded));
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
                    sheet.showToast(Translator.get(Keys.FilterShadowBanAdded));
                    return;
                }

                banStatusTv.setTextColor(p.tokens.accentText);
                banStatusTv.setText(Translator.get(Keys.FilterShadowBanResolving));
                banStatusTv.setVisibility(View.VISIBLE);
                banAddBtn.setEnabled(false);
                if (activeResolve[0] != null) activeResolve[0].cancel();
                final int account = UserConfig.getSelectedAccount();
                final java.util.function.BiConsumer<Long, String> acceptResolvedPeer = (dialogId, resolvedUsername) -> {
                    if (HiddenChatsSession.shouldConcealDialog(account, dialogId)) {
                        banStatusTv.setTextColor(errorColor);
                        banStatusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                        banStatusTv.setVisibility(View.VISIBLE);
                        return;
                    }
                    if (!MessageFilterConfig.isEnabled()) {
                        MessageFilterConfig.setEnabled(true);
                        MessageFilterHooks.init();
                    }
                    String localName = MessageSnapshotExtractor.resolveLocalPeerTitle(dialogId);
                    MessageFilterConfig.addShadowBan(dialogId, resolvedUsername, localName);
                    banInputEt.setText("");
                    banStatusTv.setVisibility(View.GONE);
                    notifyChanged.run();
                    sheet.showToast(Translator.get(Keys.FilterShadowBanAdded));
                };
                activeResolve[0] = TelegramChannelClient.resolveChannel(account, normUn, false, info -> {
                    activeResolve[0] = null;
                    if (dismissed.get() || activity.isFinishing()) return;
                    if (info != null && info.channelId > 0L) {
                        banAddBtn.setEnabled(true);
                        acceptResolvedPeer.accept(-info.channelId, info.username);
                        return;
                    }
                    activeResolve[0] = TelegramChannelClient.resolveUser(account, normUn, false, userInfo -> {
                        activeResolve[0] = null;
                        if (dismissed.get() || activity.isFinishing()) return;
                        banAddBtn.setEnabled(true);
                        if (userInfo != null && userInfo.userId > 0L) {
                            acceptResolvedPeer.accept(userInfo.userId, userInfo.username);
                        } else {
                            banStatusTv.setTextColor(errorColor);
                            banStatusTv.setText(Translator.get(Keys.FilterShadowBanNotFound));
                            banStatusTv.setVisibility(View.VISIBLE);
                        }
                    });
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
            if (ui != null) {
                ui.bind(banCard, OPT_SHADOW_BAN_ADD, Translator.get(Keys.FilterTabShadowBan));
            }
            shadowTab.addView(banCard, UiSheetComponents.topMarginLp(activity, 12));

            final MessageFilterOptionsTab.Refs optRefs = MessageFilterOptionsTab.build(
                    activity, sheet, p, mediumTf, rtl, errorColor, optionsTab,
                    dismissed, notifyChanged);
            if (ui != null) {
                ui.bind(optRefs.displayCard, OPT_DISPLAY_MODE);
                bindSwitchRow(ui, optRefs.swMaskList, OPT_MASK_CHAT_LIST);
                bindSwitchRow(ui, optRefs.swBlockMedia, OPT_BLOCK_MEDIA);
                bindSwitchRow(ui, optRefs.swNotif, OPT_SUPPRESS_NOTIF);
                bindSwitchRow(ui, optRefs.swOwn, OPT_NEVER_OWN);
                bindSwitchRow(ui, optRefs.swQuoteMask, OPT_QUOTE_MASK);
                bindSwitchRow(ui, optRefs.swBlockReact, OPT_BLOCK_REACTIONS);
                bindSwitchRow(ui, optRefs.swPublicSearch, OPT_PUBLIC_SEARCH);
                bindSwitchRow(ui, optRefs.swZalgo, OPT_ZALGO);
                ui.bind(optRefs.whitelistChatsCard, OPT_WHITELISTED_CHATS);
                if (optRefs.ioCard.getChildCount() > 0) {
                    ui.bind(optRefs.ioCard.getChildAt(optRefs.ioCard.getChildCount() - 1), Keys.FilterClearAll);
                }
                ui.bind(optRefs.ioCard, OPT_IMPORT_EXPORT);
            }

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
                    hitsPill.setText(Translator.get(Keys.FilterSessionHits, hits));
                } else {
                    hitsPill.setVisibility(View.GONE);
                }
                rehideBtn.setVisibility(MessageFilterHooks.hasRevealedMessages() ? View.VISIBLE : View.GONE);

                hideBlockedSwitch.setChecked(st.hideBlockedUsers, false);
                swForward.setChecked(st.filterForwardSource, false);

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

                    UiWrapFlowLayout tplGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
                    for (PresetPack pack : MessageFilterConfig.getBuiltinPresets()) {
                        TextView tChip = MessageFilterSheetWidgets.makeChip(
                                activity, p, mediumTf, "+ " + MessageFilterSheetWidgets.templateDisplayLabel(pack));
                        MessageFilterSheetWidgets.styleChip(activity, p, tChip, true);
                        tChip.setOnClickListener(v -> openRuleEditor.open(null, pack));
                        tplGroup.addView(tChip);
                    }
                    emptyCard.addView(tplGroup, UiSheetComponents.matchWrap());
                    rulesListContainer.addView(emptyCard, UiSheetComponents.matchWrap());
                } else {
                    if (chatDialogId != 0L && !chatRules.isEmpty()) {
                        LinearLayout chatCard = UiSheetComponents.createCard(activity, p);
                        chatCard.addView(UiSheetComponents.createSectionHeaderRow(
                                activity, p, mediumTf,
                                Translator.get(Keys.CommonCountBadge, Translator.get(Keys.FilterSectionChatRules), chatRules.size()),
                                Color.rgb(59, 130, 246), UiVectorIcons.ICON_MESSAGES));
                        for (FilterRule r : chatRules) {
                            chatCard.addView(UiSheetComponents.createDivider(activity, p));
                            chatCard.addView(MessageFilterSheetWidgets.buildRuleRow(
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
                        gCard.addView(UiSheetComponents.createSectionHeaderRow(
                                activity, p, mediumTf,
                                Translator.get(Keys.CommonCountBadge, Translator.get(rulesHdrKey), globalRules.size()),
                                Color.rgb(139, 92, 246), UiVectorIcons.ICON_MESSAGES));
                        for (FilterRule r : globalRules) {
                            gCard.addView(UiSheetComponents.createDivider(activity, p));
                            boolean allowPerChatMute = chatDialogId != 0L
                                    && r.hasCategoryScope() && !r.includesChat(chatDialogId);
                            gCard.addView(MessageFilterSheetWidgets.buildRuleRow(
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
                        banListContainer.addView(MessageFilterSheetWidgets.buildRemovableItemRow(
                                activity, p, rtl,
                                banLabel,
                                "ID " + banPeerId,
                                () -> new UiDialog.Builder(activity)
                                        .setTitle(Translator.get(Keys.FilterTabShadowBan))
                                        .setMessage(banLabel + " (ID " + banPeerId + ")")
                                        .setPositiveButton(Translator.get(Keys.AiDeleteAction), () -> {
                                            MessageFilterConfig.removeShadowBan(banPeerId);
                                            notifyChanged.run();
                                            sheet.showToast(Translator.get(Keys.FilterShadowBanRemoved));
                                        })
                                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                                        .show()));
                    }
                }

                MessageFilterOptionsTab.renderState(activity, p, rtl, optRefs, st, notifyChanged);

                // Apply master-OFF dimming & interactive disable across Tab 0 & Tab 1
                boolean masterOn = st.enabled;
                MessageFilterSheetWidgets.applyMasterEnabledState(topActionsRow, masterOn);
                MessageFilterSheetWidgets.applyMasterEnabledState(sandboxCard, masterOn);
                MessageFilterSheetWidgets.applyMasterEnabledState(rulesListContainer, masterOn);
                if (chatBannerHolder[0] != null) {
                    MessageFilterSheetWidgets.applyMasterEnabledState(chatBannerHolder[0], masterOn);
                }
                MessageFilterSheetWidgets.applyMasterEnabledState(blockedCard, masterOn);
                MessageFilterSheetWidgets.applyMasterEnabledState(banCard, masterOn);
                if (activeResolve[0] != null) {
                    banAddBtn.setEnabled(false);
                }

                runSandboxTest.run();
            };

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
                View focused = sheet.dialog.getCurrentFocus();
                AndroidHelpers.hideKeyboard(activity, focused != null ? focused : testEt);
                if (activeResolve[0] != null) {
                    activeResolve[0].cancel();
                    activeResolve[0] = null;
                }
                if (deferredRenderHolder[0] != null) {
                    MainThread.removeCallbacks(deferredRenderHolder[0]);
                    deferredRenderHolder[0] = null;
                }
            });

            renderAllHolder[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void bindSwitchRow(
            UiSheetScope ui, UiDesign.PillSwitchView sw, UiOptionSpec opt) {
        if (ui != null && sw != null && sw.getParent() instanceof View) {
            ui.bind((View) sw.getParent(), opt);
        }
    }
}
