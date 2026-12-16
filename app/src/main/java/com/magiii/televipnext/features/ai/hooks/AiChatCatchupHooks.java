package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ai.context.ChatContextCollector;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Chat &amp; Unread Catch-up Summarizer hooks:
 * <ul>
 *     <li>Injects a signed-byte overflow action ({@code -115}) in {@code ChatActivity} 3-dot menu
 *         for instant chat summarization (Unread / 50 / 100 / 200 / 500 messages).</li>
 *     <li>Attaches an optional click listener on {@code ChatUnreadCell} (the "N Unread Messages"
 *         divider banner) so tapping it launches Unread AI Catch-up immediately.</li>
 *     <li>Registers {@link ChatContextCollector} as {@link AiMessageMenuHooks.RecentContextProvider}
 *         so single-message AI actions can attach the last 10 messages on demand.</li>
 * </ul>
 */
public final class AiChatCatchupHooks {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-catchup");
        t.setDaemon(true);
        return t;
    });
    private static volatile WeakReference<Object> lastActiveChatFragRef;
    private static volatile boolean initialized = false;

    public static void recordActiveChatFragment(Object chatFrag) {
        if (chatFrag != null) {
            lastActiveChatFragRef = new WeakReference<>(chatFrag);
        }
    }

    public static boolean isCatchupAvailable(int account, long dialogId) {
        return dialogId != 0L && AiConfig.isConfigured() && !PrivacyContext.isAiEntryBlocked(account, dialogId);
    }

    public static void openCatchupForChat(Object chatFrag, int account, long dialogId) {
        recordActiveChatFragment(chatFrag);
        MainThread.post(() -> openCatchupSheet(Utils.getCurrentActivity(), chatFrag, account, dialogId, false));
    }

    private AiChatCatchupHooks() {}

    public static long getActiveChatDialogId() {
        WeakReference<Object> ref = lastActiveChatFragRef;
        Object chatFrag = ref != null ? ref.get() : null;
        if (chatFrag == null) return 0L;
        try {
            return new ChatActivity(chatFrag).getDialogId();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    static Object getLastActiveChatFragment() {
        WeakReference<Object> ref = lastActiveChatFragRef;
        return ref != null ? ref.get() : null;
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls != null) {
                String onResumeName = Obfuscate.getMethodName(MappingKeys.OWNER_BASE_FRAGMENT, MappingKeys.METHOD_ON_RESUME);
                if (onResumeName == null || onResumeName.isEmpty()) onResumeName = "onResume";
                XposedCompat.hookAllMethods(chatCls, onResumeName, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        recordActiveChatFragment(param.thisObject);
                    }
                });
                String onDestroyName = Obfuscate.getMethodName("BaseFragment", "onFragmentDestroy");
                if (onDestroyName == null || onDestroyName.isEmpty()) onDestroyName = "onFragmentDestroy";
                XposedCompat.hookAllMethods(chatCls, onDestroyName, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        WeakReference<Object> cur = lastActiveChatFragRef;
                        if (cur != null && cur.get() == param.thisObject) {
                            lastActiveChatFragRef = null;
                        }
                    }
                });
            }
            // Wire recent-context provider (with sender filter & real count) into Message AI Menu
            AiMessageMenuHooks.setRecentContextProvider(new AiMessageMenuHooks.RecentContextProvider() {
                @Override
                public String loadRecentContextBlocking(int account, long dialogId, int limit) {
                    return ChatContextCollector.collectLastMessages(account, dialogId, limit, 8_000).formattedTranscript;
                }

                @Override
                public AiMessageMenuHooks.ContextResult loadRecentContextFiltered(
                        int account, long dialogId, int limit, long filterSenderId) {
                    ChatContextCollector.CollectedBatch batch = ChatContextCollector
                            .collectLastMessagesFiltered(account, dialogId, limit, 8_000, filterSenderId);
                    return new AiMessageMenuHooks.ContextResult(batch.formattedTranscript, batch.entries.size());
                }
            });

            hookUnreadDividerCell();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookUnreadDividerCell() {
        try {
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
                            Object chatFrag = lastActiveChatFragRef != null ? lastActiveChatFragRef.get() : null;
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
        } catch (Throwable ignored) {}
    }

    public static void openCatchupSheet(
            Activity activity, Object chatFrag, int account, long dialogId, boolean preferUnread) {
        if (activity == null || activity.isFinishing() || dialogId == 0L) return;
        if (PrivacyContext.isAiEntryBlocked(account, dialogId)) {
            Toast.makeText(activity, Translator.get(Keys.AiCatchupPrivacyBlocked), Toast.LENGTH_SHORT).show();
            return;
        }

        final long topicId = chatFrag != null ? new ChatActivity(chatFrag).getTopicId() : 0L;
        // Probe unread count asynchronously then show the Catch-up configuration sheet
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        EXECUTOR.execute(() -> {
            ChatContextCollector.UnreadInfo unread = ChatContextCollector.queryUnreadInfo(account, dialogId);
            List<ChatContextCollector.SenderSummary> recentSenders =
                    ChatContextCollector.collectRecentSenders(account, dialogId, topicId, 200, 8);
            MainThread.post(() -> {
                Activity a = actRef.get();
                if (a != null && !a.isFinishing()) {
                    showCatchupConfigSheet(a, chatRef.get(), account, dialogId, unread, recentSenders, preferUnread);
                }
            });
        });
    }

    private static void showCatchupConfigSheet(
            Activity activity,
            Object chatFrag,
            int account,
            long dialogId,
            ChatContextCollector.UnreadInfo unread,
            List<ChatContextCollector.SenderSummary> recentSenders,
            boolean preferUnread) {
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupTitle), null, 0.78f, 620);
        sheet.enableKeyboardInsets();

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupScopeHeader),
                Color.rgb(59, 130, 246), UiVectorIcons.ICON_MESSAGES));

        int padH = AndroidHelpers.dp(activity, 16);

        // Range selection: 0 = Unread, else 50 / 100 / 200 / 500
        boolean hasUnread = unread != null && unread.unreadCount > 0;
        final int[] selectedRange = {(preferUnread || hasUnread) ? 0 : 100};
        int[] rangeVals = new int[]{0, 50, 100, 200, 500};
        String[] rangeLabels = new String[]{
                hasUnread
                        ? Translator.get(Keys.AiCatchupUnreadCount, unread.unreadCount)
                        : Translator.get(Keys.AiCatchupUnread),
                "50", "100", "200", "500"
        };

        UiWrapFlowLayout rangeGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        TextView[] rangeChips = new TextView[rangeVals.length];
        final TextView[] customRangeChipRef = new TextView[1];
        Runnable refreshRangeChips = () -> {
            boolean matchesPreset = false;
            for (int k = 0; k < rangeVals.length; k++) {
                boolean sel = rangeVals[k] == selectedRange[0];
                if (sel) matchesPreset = true;
                styleChoiceChip(activity, p, mediumTf, rangeChips[k], sel);
            }
            if (customRangeChipRef[0] != null) {
                boolean customSel = !matchesPreset && selectedRange[0] > 0;
                customRangeChipRef[0].setText(customSel
                        ? Translator.get(Keys.AiContextCustomCountValue, selectedRange[0])
                        : Translator.get(Keys.AiContextCustomCount));
                styleChoiceChip(activity, p, mediumTf, customRangeChipRef[0], customSel);
            }
        };
        for (int i = 0; i < rangeVals.length; i++) {
            final int val = rangeVals[i];
            TextView ch = createChoiceChip(activity, p, mediumTf, rangeLabels[i], val == selectedRange[0]);
            rangeChips[i] = ch;
            ch.setOnClickListener(v -> {
                selectedRange[0] = val;
                refreshRangeChips.run();
            });
            rangeGroup.addView(ch);
        }
        customRangeChipRef[0] = createChoiceChip(
                activity, p, mediumTf, Translator.get(Keys.AiContextCustomCount), false);
        customRangeChipRef[0].setOnClickListener(v -> AiMessageMenuHooks.promptCustomMessageCount(
                activity,
                selectedRange[0] > 0 ? selectedRange[0] : 100,
                chosen -> {
                    selectedRange[0] = chosen;
                    refreshRangeChips.run();
                }));
        rangeGroup.addView(customRangeChipRef[0]);

        LinearLayout.LayoutParams rgLp = UiSheetComponents.matchWrap();
        rgLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 12));
        card.addView(rangeGroup, rgLp);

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
                    styleChoiceChip(activity, p, mediumTf, senderChips.get(k),
                            senderIds.get(k) == selectedSenderId[0]);
                }
            };
            senderIds.add(0L);
            TextView allChip = createChoiceChip(activity, p, mediumTf, Translator.get(Keys.AiContextFilterAll), true);
            allChip.setOnClickListener(v -> {
                selectedSenderId[0] = 0L;
                refreshSenderChips.run();
            });
            senderChips.add(allChip);
            senderGroup.addView(allChip);

            for (final ChatContextCollector.SenderSummary ss : recentSenders) {
                senderIds.add(ss.senderId);
                TextView sc = createChoiceChip(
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
            TextView ch = createChoiceChip(activity, p, mediumTf, styleLabels[i], val.equals(selectedStyle[0]));
            styleChips[i] = ch;
            ch.setOnClickListener(v -> {
                selectedStyle[0] = val;
                for (int k = 0; k < styleVals.length; k++) {
                    styleChoiceChip(activity, p, mediumTf, styleChips[k], styleVals[k].equals(val));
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
            int chosenRange = selectedRange[0];
            String chosenStyle = selectedStyle[0];
            long chosenSenderId = selectedSenderId[0];
            sheet.dismiss();
            executeCatchup(activity, chatFrag, account, dialogId, chosenRange, chosenStyle, chosenSenderId, focus);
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
            int range,
            String style,
            long filterSenderId,
            String focusQuestion) {
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        final long topicId = chatFrag != null ? new ChatActivity(chatFrag).getTopicId() : 0L;
        EXECUTOR.execute(() -> {
            ChatContextCollector.CollectedBatch batch = (range == 0)
                    ? ChatContextCollector.collectUnreadMessagesFiltered(
                            account, dialogId, topicId, 300, ChatContextCollector.DEFAULT_MAX_CHARS, filterSenderId)
                    : ChatContextCollector.collectLastMessagesFiltered(
                            account, dialogId, topicId, range, ChatContextCollector.DEFAULT_MAX_CHARS, filterSenderId);

            if (batch.entries.isEmpty() || TextUtils.isEmpty(batch.formattedTranscript)) {
                MainThread.post(() -> {
                    Activity a = actRef.get();
                    if (a != null && !a.isFinishing()) {
                        Toast.makeText(a, Translator.get(Keys.AiCatchupNoMessages), Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }

            String lang = AiModelUtil.resolvePreferredLanguageName();
            String sys = ChatContextCollector.buildCatchupSystemPrompt(style, lang);
            String usr = ChatContextCollector.buildCatchupUserPrompt(batch.formattedTranscript, focusQuestion);
            String subtitle = Translator.get(Keys.AiCatchupSubtitle, batch.entries.size());
            double estKTokens = Math.max(0.1, batch.formattedTranscript.length() / 4000.0);
            String chipLabel = Translator.get(Keys.AiContextChipMessages,
                    batch.entries.size(), estKTokens);

            MainThread.post(() -> {
                Activity a = actRef.get();
                if (a == null || a.isFinishing()) return;
                AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                        .title(Translator.get(Keys.AiCatchupTitle))
                        .subtitle(subtitle)
                        .taskSlot(AiTaskSlot.DEEP_SUMMARY)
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
                        .onInsertToComposer(result -> AiMessageMenuHooks.insertIntoComposer(chatRef.get(), dialogId, result))
                        .build();
                AiResponseSheet.show(a, spec);
            });
        });
    }

    private static TextView createChoiceChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String label, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setSingleLine(true);
        tv.setPadding(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 6), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 6));
        styleChoiceChip(ctx, p, mediumTf, tv, selected);
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private static void styleChoiceChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, TextView tv, boolean selected) {
        tv.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        tv.setTextColor(selected ? Color.WHITE : p.textPrimary);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(selected ? p.accentBlue : p.accentSoft);
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 14));
        tv.setBackground(bg);
    }

}
