package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiTimeRangePicker;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.design.uikit.UiValuePickerRow;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.context.ChatContextCollector;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.ui.AiLanguagePickerPage;
import com.magiii.televipnext.features.ai.ui.AiModelPickerPage;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;
import com.magiii.televipnext.features.translator.ChatTranslatePrefs;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

/**
 * Chat &amp; Unread Catch-up Summarizer hooks:
 * <ul>
 *     <li>Exposed to {@code ChatMenuHubHooks} for instant chat summarization
 *         (Unread / 50 / 100 / 200 / 500 / Custom messages) with optional sender filtering.</li>
 *     <li>Attaches an optional click listener on {@code ChatUnreadCell} (the "N Unread Messages"
 *         divider banner) so tapping it launches Unread AI Catch-up immediately.</li>
 * </ul>
 */
public final class AiChatCatchupHooks {

    private static volatile boolean initialized = false;

    private AiChatCatchupHooks() {}

    public static boolean isCatchupAvailable(int account, long dialogId) {
        return dialogId != 0L && AiConfig.isConfigured() && !PrivacyContext.isAiEntryBlocked(account, dialogId);
    }

    public static void openCatchupForChat(Object chatFrag, int account, long dialogId) {
        ActiveChatTracker.record(chatFrag, account, dialogId);
        MainThread.post(() -> openCatchupSheet(Utils.getCurrentActivity(), chatFrag, account, dialogId, false));
    }

    public static void init() {
        if (initialized) return;
        ActiveChatTracker.ensureInitialized();
        hookUnreadDividerCell();
        initialized = true;
    }

    private static void hookUnreadDividerCell() {
        Class<?> unreadCellCls = ClassLoad.getClass(
                "org.telegram.ui.Cells.ChatUnreadCell", Utils.classLoader, false);
        if (unreadCellCls == null) return;
        BaseMethodHook ctorHook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    if (!(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    cell.setClickable(true);
                    cell.setOnClickListener(v -> {
                        if (!AiConfig.isConfigured()) return;
                        Object chatFrag = ActiveChatTracker.getActiveChatFragment();
                        if (chatFrag == null) return;
                        ChatActivity chat = new ChatActivity(chatFrag);
                        int acc = chat.getCurrentAccount();
                        long did = chat.getDialogId();
                        if (did == 0L || PrivacyContext.isAiEntryBlocked(acc, did)) return;
                        openCatchupSheet(Utils.getCurrentActivity(), chatFrag, acc, did, true);
                    });
                } catch (Throwable ignored) {}
            }
        };
        for (Constructor<?> ctor : unreadCellCls.getDeclaredConstructors()) {
            XposedCompat.hookConstructor(ctor, ctorHook);
        }
    }

    private static void openCatchupSheet(
            Activity activity, Object chatFrag, int account, long dialogId, boolean preferUnread) {
        if (activity == null || activity.isFinishing() || dialogId == 0L) return;
        if (PrivacyContext.isAiEntryBlocked(account, dialogId)) {
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiCatchupPrivacyBlocked));
            return;
        }

        final long topicId = chatFrag != null ? new ChatActivity(chatFrag).getTopicId() : 0L;
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        AiExecutors.io().execute(() -> {
            ChatContextCollector.UnreadInfo unread = ChatContextCollector.queryUnreadInfo(account, dialogId);
            List<TelegramMessageStore.SenderSummary> recentSenders =
                    ChatContextCollector.collectRecentSenders(account, dialogId, topicId, 200, 8);
            MainThread.post(() -> {
                Activity a = actRef.get();
                if (a != null && !a.isFinishing()) {
                    showCatchupConfigSheet(
                            a, chatRef.get(), account, dialogId, topicId, unread, recentSenders, preferUnread);
                }
            });
        });
    }

    private static void showCatchupConfigSheet(
            Activity activity,
            Object chatFrag,
            int account,
            long dialogId,
            long topicId,
            ChatContextCollector.UnreadInfo unread,
            List<TelegramMessageStore.SenderSummary> recentSenders,
            boolean preferUnread) {
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupTitle), null, 0.78f, 620);
        sheet.enableKeyboardInsets();

        boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, dialogId, true);
        final AiModelRef[] selectedModelRef = {null};
        final String[] selectedLangCode = {
                ChatTranslatePrefs.resolveIncomingLang(account, dialogId, TranslatorConfig.getState())
        };

        LinearLayout pinnedBar = new LinearLayout(activity);
        pinnedBar.setOrientation(LinearLayout.VERTICAL);
        pinnedBar.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 2),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 8));

        HorizontalScrollView ctrlHsv = new HorizontalScrollView(activity);
        ctrlHsv.setHorizontalScrollBarEnabled(false);
        ctrlHsv.setFillViewport(true);
        LinearLayout ctrlRow = new LinearLayout(activity);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

        TextView modelChip = UiSheetComponents.createCompactChip(activity, p, mediumTf, "", true);
        TextView langChip = UiSheetComponents.createCompactChip(activity, p, mediumTf, "", false);

        Runnable syncControlBar = () -> {
            AiResolvedModel resolved = selectedModelRef[0] != null
                    ? AiConfig.resolveModel(selectedModelRef[0])
                    : AiConfig.resolveModel(AiTaskSlot.DEEP_SUMMARY);
            if (localOnly && resolved != null && !resolved.isLocalEndpoint()) {
                resolved = null;
            }
            String modelLbl = resolved != null
                    ? resolved.getDisplayLabel()
                    : Translator.get(Keys.AiPickModelTitle);
            modelChip.setText(modelLbl + " \u25BE");
            UiSheetComponents.styleSelectChip(activity, p, mediumTf, modelChip, resolved != null);

            String autoLbl = Translator.get(Keys.TranslatorTargetLangAuto);
            String langLbl = TranslatorConfig.getTargetLangLabel(selectedLangCode[0], autoLbl);
            langChip.setText("\u2192 " + langLbl + " \u25BE");
            UiSheetComponents.styleSelectChip(activity, p, mediumTf, langChip, !selectedLangCode[0].isEmpty());
        };
        syncControlBar.run();

        modelChip.setOnClickListener(v -> AiModelPickerPage.push(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.AiPickModelTitle),
                selectedModelRef[0],
                Translator.get(Keys.AiInheritDefault),
                true,
                localOnly,
                picked -> {
                    selectedModelRef[0] = picked;
                    syncControlBar.run();
                }));

        langChip.setOnClickListener(v -> AiLanguagePickerPage.push(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.AiOutputLanguage),
                selectedLangCode[0],
                Translator.get(Keys.TranslatorTargetLangAuto),
                picked -> {
                    selectedLangCode[0] = picked != null ? picked.trim() : "";
                    syncControlBar.run();
                }));

        ctrlRow.addView(modelChip, UiSheetComponents.wrapWrap());
        LinearLayout.LayoutParams langLp = UiSheetComponents.wrapWrap();
        langLp.setMarginStart(AndroidHelpers.dp(activity, 6));
        ctrlRow.addView(langChip, langLp);

        ctrlHsv.addView(ctrlRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pinnedBar.addView(ctrlHsv, UiSheetComponents.matchWrap());
        sheet.addPinnedHeader(pinnedBar, UiSheetComponents.matchWrap());

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupScopeHeader),
                Color.rgb(59, 130, 246), UiVectorIcons.ICON_MESSAGES));

        int padH = AndroidHelpers.dp(activity, 16);

        // Scope mode switcher: By count (UiValuePickerRow) | By time (UiTimeRangePicker)
        final int[] scopeMode = {0}; // 0 = message count, 1 = time window
        String[] scopeTabs = {
                Translator.get(Keys.PickerModeMessages),
                Translator.get(Keys.PickerModeTime)
        };
        UiDesign.SegmentedTabBar scopeTabBar = new UiDesign.SegmentedTabBar(activity, scopeTabs, p, 0);
        LinearLayout.LayoutParams stbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 36));
        stbLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        card.addView(scopeTabBar, stbLp);

        // Panel A: Message count via unified UiValuePickerRow (Unread / 50 / 100 / 200 / 500 + slider + tap-to-edit)
        boolean hasUnread = unread != null && unread.unreadCount > 0;
        final int[] selectedRange = {(preferUnread || hasUnread) ? 0 : 100};
        final String unreadLabel = hasUnread
                ? Translator.get(Keys.AiCatchupUnreadCount, unread.unreadCount)
                : Translator.get(Keys.AiCatchupUnread);
        int[] rangeVals = new int[]{0, 50, 100, 200, 500};
        String[] rangeLabels = new String[]{unreadLabel, "50", "100", "200", "500"};

        LinearLayout countPanel = new LinearLayout(activity);
        countPanel.setOrientation(LinearLayout.VERTICAL);
        UiValuePickerRow.Spec countSpec = UiValuePickerRow.Spec
                .builder(null, 1, 500, selectedRange[0])
                .step(10)
                .sentinel(0, true)
                .presets(rangeVals, rangeLabels)
                .sliderBounds(10, 500, 10)
                .stepper(true)
                .directEdit(true)
                .inputHint(Translator.get(Keys.AiContextCustomCountHint))
                .formatter(v -> v <= 0 ? unreadLabel : String.valueOf(v))
                .onChanged((val, fromUser, finished) -> {
                    if (fromUser) selectedRange[0] = val;
                })
                .build();
        UiValuePickerRow.Handle countHandle = UiValuePickerRow.addTo(
                activity, p, mediumTf, rtl, countPanel, countSpec, false);
        countHandle.container.setPadding(
                padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 10));
        card.addView(countPanel, UiSheetComponents.matchWrap());

        // Panel B: Time range via unified UiTimeRangePicker (1h / 6h / 24h / 3d / 7d + custom duration + iOS Wheels)
        int nowSec = (int) Math.max(1L, System.currentTimeMillis() / 1000L);
        final UiTimeRangeSelection[] selectedTimeWindow = {
                UiTimeRangeSelection.relative(24, DurationUnit.HOURS)
        };
        LinearLayout timePanel = new LinearLayout(activity);
        timePanel.setOrientation(LinearLayout.VERTICAL);
        timePanel.setPadding(padH, AndroidHelpers.dp(activity, 6), padH, AndroidHelpers.dp(activity, 12));
        timePanel.setVisibility(View.GONE);
        UiTimeRangePicker.Config timeCfg = UiTimeRangePicker.Config
                .builder(UiTimeRangePicker.Mode.TIME_RANGE)
                .nowSec(nowSec)
                .bounds(UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC, nowSec)
                .initialSelection(selectedTimeWindow[0])
                .allSummaryLabel(Translator.get(Keys.ExportTimeRangeAll))
                .quickPresets(
                        new UiTimeRangePicker.Preset(
                                UiTimeRangePicker.formatDurationAmount(1, DurationUnit.HOURS),
                                UiTimeRangeSelection.relative(1, DurationUnit.HOURS)),
                        new UiTimeRangePicker.Preset(
                                UiTimeRangePicker.formatDurationAmount(6, DurationUnit.HOURS),
                                UiTimeRangeSelection.relative(6, DurationUnit.HOURS)),
                        new UiTimeRangePicker.Preset(
                                UiTimeRangePicker.formatDurationAmount(24, DurationUnit.HOURS),
                                UiTimeRangeSelection.relative(24, DurationUnit.HOURS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 3),
                                UiTimeRangeSelection.relative(3, DurationUnit.DAYS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 7),
                                UiTimeRangeSelection.relative(7, DurationUnit.DAYS)))
                .onSelectionChanged(sel -> selectedTimeWindow[0] = sel)
                .build();
        UiTimeRangePicker.Handle timeHandle = UiTimeRangePicker.create(activity, p, mediumTf, rtl, timeCfg);
        timePanel.addView(timeHandle.root, UiSheetComponents.matchWrap());
        card.addView(timePanel, UiSheetComponents.matchWrap());

        scopeTabBar.setOnTabSelectedListener(idx -> {
            scopeMode[0] = idx;
            countPanel.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
            timePanel.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        });

        final long[] selectedSenderId = {0L};
        if (recentSenders != null && recentSenders.size() >= 2) {
            card.addView(UiSheetComponents.createDivider(activity, p));
            TextView senderLbl = new TextView(activity);
            senderLbl.setText(Translator.get(Keys.AiCatchupSenderFilterLabel));
            senderLbl.setTextColor(p.textSecondary);
            senderLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            senderLbl.setTypeface(mediumTf);
            LinearLayout.LayoutParams sdlp = UiSheetComponents.matchWrap();
            sdlp.setMargins(padH, AndroidHelpers.dp(activity, 10), padH, AndroidHelpers.dp(activity, 6));
            card.addView(senderLbl, sdlp);

            UiWrapFlowLayout senderGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
            final List<Long> senderIds = new ArrayList<>(recentSenders.size() + 1);
            final List<TextView> senderChips = new ArrayList<>(recentSenders.size() + 1);
            Runnable refreshSenderChips = () -> {
                for (int k = 0; k < senderIds.size(); k++) {
                    UiSheetComponents.styleSelectChip(
                            activity, p, mediumTf, senderChips.get(k), senderIds.get(k) == selectedSenderId[0]);
                }
            };
            senderIds.add(0L);
            TextView allChip = UiSheetComponents.createSelectChip(
                    activity, p, mediumTf, Translator.get(Keys.AiContextFilterAll), true);
            allChip.setOnClickListener(v -> {
                selectedSenderId[0] = 0L;
                refreshSenderChips.run();
            });
            senderChips.add(allChip);
            senderGroup.addView(allChip);

            for (final TelegramMessageStore.SenderSummary ss : recentSenders) {
                senderIds.add(ss.senderId);
                TextView sc = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf, ss.name + " (" + ss.messageCount + ")", false);
                sc.setOnClickListener(v -> {
                    selectedSenderId[0] = ss.senderId;
                    refreshSenderChips.run();
                });
                senderChips.add(sc);
                senderGroup.addView(sc);
            }
            LinearLayout.LayoutParams sgLp = UiSheetComponents.matchWrap();
            sgLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 12));
            card.addView(senderGroup, sgLp);
        }

        card.addView(UiSheetComponents.createDivider(activity, p));

        // Style selection: Brief / Bullets / Detailed
        TextView styleLbl = new TextView(activity);
        styleLbl.setText(Translator.get(Keys.AiCatchupStyleLabel));
        styleLbl.setTextColor(p.textSecondary);
        styleLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        styleLbl.setTypeface(mediumTf);
        LinearLayout.LayoutParams sllp = UiSheetComponents.matchWrap();
        sllp.setMargins(padH, AndroidHelpers.dp(activity, 10), padH, AndroidHelpers.dp(activity, 6));
        card.addView(styleLbl, sllp);

        final String[] selectedStyle = {ChatContextCollector.STYLE_BULLETS};
        String[] styleVals = new String[]{
                ChatContextCollector.STYLE_BRIEF,
                ChatContextCollector.STYLE_BULLETS,
                ChatContextCollector.STYLE_DETAILED
        };
        String[] styleLabels = new String[]{
                Translator.get(Keys.AiCatchupStyleBrief),
                Translator.get(Keys.AiCatchupStyleBullets),
                Translator.get(Keys.AiCatchupStyleDetailed)
        };

        UiWrapFlowLayout styleGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        TextView[] styleChips = new TextView[styleVals.length];
        for (int i = 0; i < styleVals.length; i++) {
            final String val = styleVals[i];
            TextView ch = UiSheetComponents.createSelectChip(
                    activity, p, mediumTf, styleLabels[i], val.equals(selectedStyle[0]));
            styleChips[i] = ch;
            ch.setOnClickListener(v -> {
                selectedStyle[0] = val;
                for (int k = 0; k < styleVals.length; k++) {
                    UiSheetComponents.styleSelectChip(
                            activity, p, mediumTf, styleChips[k], styleVals[k].equals(val));
                }
            });
            styleGroup.addView(ch);
        }
        LinearLayout.LayoutParams stLp = UiSheetComponents.matchWrap();
        stLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 12));
        card.addView(styleGroup, stLp);

        // Optional focus question
        EditText focusEt = UiSheetComponents.createInput(activity, p, rtl, Translator.get(Keys.AiCatchupFocusHint));
        LinearLayout.LayoutParams flp = UiSheetComponents.matchWrap();
        flp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 14));
        card.addView(focusEt, flp);

        // Summarize CTA button
        TextView runBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupRun), UiSheetComponents.BUTTON_PRIMARY);
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 16));
        runBtn.setOnClickListener(v -> {
            String focus = focusEt.getText() != null ? focusEt.getText().toString().trim() : "";
            int chosenRange = countHandle.getValue();
            UiTimeRangeSelection chosenTime = scopeMode[0] == 1 ? timeHandle.getSelection() : null;
            String chosenStyle = selectedStyle[0];
            long chosenSenderId = selectedSenderId[0];
            AiModelRef chosenModel = selectedModelRef[0];
            String chosenLang = selectedLangCode[0];
            sheet.dismiss();
            executeCatchup(activity, chatFrag, account, dialogId, topicId,
                    chosenRange, chosenTime, chosenStyle, chosenSenderId, focus, chosenModel, chosenLang);
        });
        card.addView(runBtn, blp);

        sheet.content.addView(card, UiSheetComponents.matchWrap());
        sheet.present(p.light);
    }

    private static void executeCatchup(
            Activity activity,
            Object chatFrag,
            int account,
            long dialogId,
            long topicId,
            int range,
            UiTimeRangeSelection timeWindow,
            String style,
            long filterSenderId,
            String focusQuestion,
            AiModelRef explicitModelRef,
            String targetLangCode) {
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        AiExecutors.io().execute(() -> {
            ChatContextCollector.CollectedBatch batch;
            if (timeWindow != null && !timeWindow.isAll()) {
                long nowSec = System.currentTimeMillis() / 1000L;
                int minSec = timeWindow.resolveMinDateSec(nowSec);
                int maxSec = timeWindow.resolveMaxDateSec();
                batch = ChatContextCollector.collectMessagesInTimeRangeFiltered(
                        account, dialogId, topicId, minSec, maxSec, 500,
                        ChatContextCollector.DEFAULT_MAX_CHARS, filterSenderId);
            } else if (range == 0) {
                batch = ChatContextCollector.collectUnreadMessagesFiltered(
                        account, dialogId, topicId, 300, ChatContextCollector.DEFAULT_MAX_CHARS, filterSenderId);
            } else {
                batch = ChatContextCollector.collectLastMessagesFiltered(
                        account, dialogId, topicId, range, ChatContextCollector.DEFAULT_MAX_CHARS, filterSenderId);
            }

            if (batch.entries.isEmpty() || TextUtils.isEmpty(batch.formattedTranscript)) {
                AndroidHelpers.showToast(actRef.get(), Translator.get(Keys.AiCatchupNoMessages));
                return;
            }

            String lang = TranslatorConfig.resolveLanguagePromptName(targetLangCode);
            String sys = ChatContextCollector.buildCatchupSystemPrompt(style, lang);
            String usr = ChatContextCollector.buildCatchupUserPrompt(batch.formattedTranscript, focusQuestion);
            String subtitle = Translator.get(Keys.AiCatchupSubtitle, batch.entries.size());
            double estKTokens = Math.max(0.1, batch.formattedTranscript.length() / 4000.0);
            String chipLabel = Translator.get(Keys.AiContextChipMessages, batch.entries.size(), estKTokens);

            MainThread.post(() -> {
                Activity a = actRef.get();
                if (a == null || a.isFinishing()) return;
                AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                        .title(Translator.get(Keys.AiCatchupTitle))
                        .subtitle(subtitle)
                        .taskSlot(AiTaskSlot.DEEP_SUMMARY)
                        .explicitModel(explicitModelRef)
                        .initialLanguageCode(targetLangCode)
                        .languageSystemPromptBuilder(langName -> ChatContextCollector.buildCatchupSystemPrompt(style, langName))
                        .systemPrompt(sys)
                        .addContextAttachment(new AiResponseSheet.ContextAttachment(
                                chipLabel, batch.formattedTranscript, false))
                        .addMessage(AiMessage.user(usr))
                        .account(account)
                        .dialogId(dialogId)
                        .onCitationClick(msgId -> {
                            Object cf = chatRef.get();
                            if (cf != null) {
                                new ChatActivity(cf).scrollToMessageId(msgId, 0, true, 0, true, 0);
                            }
                        })
                        .onInsertToComposer(result -> ComposeTranslateHooks.insertIntoComposer(chatRef.get(), dialogId, result))
                        .build();
                AiResponseSheet.show(a, spec);
            });
        });
    }
}
