package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.ai.context.ChatContextCollector;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiPrivacyGuard;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.AiResponseSheet;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    /** R8-safe signed-byte overflow menu ID (-128..-2). */
    public static final int ID_AI_CATCHUP = -115;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-catchup");
        t.setDaemon(true);
        return t;
    });
    private static final Set<Class<?>> HOOKED_LISTENERS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static volatile WeakReference<Object> lastActiveChatFragRef;
    private static volatile boolean initialized = false;

    private AiChatCatchupHooks() {}

    static Object getLastActiveChatFragment() {
        WeakReference<Object> ref = lastActiveChatFragRef;
        return ref != null ? ref.get() : null;
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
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

            hookChatActivityOverflowMenu();
            hookUnreadDividerCell();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookChatActivityOverflowMenu() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createViewMethod == null) return;

        HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    ChatActivity chat = new ChatActivity(param.thisObject);
                    long dialogId = chat.getDialogId();
                    if (dialogId == 0L) return;
                    lastActiveChatFragRef = new WeakReference<>(param.thisObject);

                    if (!AiConfig.isConfigured()) return;
                    int account = chat.getCurrentAccount();
                    if (AiPrivacyGuard.isDialogBlocked(account, dialogId)) return;

                    ActionBarMenuItem headerItem = chat.getHeaderItem();
                    if (headerItem.getActionBarMenuItem() != null) {
                        int icon = SettingsIconResolver.resolveDrawableId(
                                "msg_summary", "msg_stars", "msg_info");
                        headerItem.lazilyAddSubItem(
                                ID_AI_CATCHUP, icon, Translator.get(Keys.AiCatchupTitle));
                    }

                    Object actionBar = chat.getActionBar();
                    if (actionBar == null) return;
                    String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                    if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                    Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                    if (listener != null) {
                        hookOnItemClick(listener.getClass());
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void hookOnItemClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_LISTENERS.add(listenerCls)) return;
        String methodName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, methodName, int.class);
        if (m == null && !"onItemClick".equals(methodName)) {
            m = ReflectHelper.findMethodInHierarchy(listenerCls, "onItemClick", int.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) {
                    return;
                }
                int itemId = (Integer) param.args[0];
                if (itemId != ID_AI_CATCHUP) return;
                param.setResult(null);

                Object chatFrag = resolveEnclosingChatActivity(param.thisObject);
                if (chatFrag == null && lastActiveChatFragRef != null) {
                    chatFrag = lastActiveChatFragRef.get();
                }
                if (chatFrag == null) return;

                ChatActivity chat = new ChatActivity(chatFrag);
                final Object finalChat = chatFrag;
                final int acc = chat.getCurrentAccount();
                final long did = chat.getDialogId();
                MAIN.post(() -> openCatchupSheet(Utils.getCurrentActivity(), finalChat, acc, did, false));
            }
        });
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
                            if (did == 0L || AiPrivacyGuard.isDialogBlocked(acc, did)) return;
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
        if (AiPrivacyGuard.isDialogBlocked(account, dialogId)) {
            Toast.makeText(activity, Translator.get(Keys.AiCatchupPrivacyBlocked), Toast.LENGTH_SHORT).show();
            return;
        }

        // Probe unread count asynchronously then show the Catch-up configuration sheet
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        EXECUTOR.execute(() -> {
            ChatContextCollector.UnreadInfo unread = ChatContextCollector.queryUnreadInfo(account, dialogId);
            MAIN.post(() -> {
                Activity a = actRef.get();
                if (a != null && !a.isFinishing()) {
                    showCatchupConfigSheet(a, chatRef.get(), account, dialogId, unread, preferUnread);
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
            boolean preferUnread) {
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        boolean rtl = Translator.isRtl();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupTitle), null, 0.78f, 620);
        sheet.enableKeyboardInsets();

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupScopeHeader),
                Color.rgb(59, 130, 246), UiDesign.ICON_MESSAGES));

        int padH = dp(activity, 16);

        // Range selection: 0 = Unread, else 50 / 100 / 200 / 500
        boolean hasUnread = unread != null && unread.unreadCount > 0;
        final int[] selectedRange = {(preferUnread || hasUnread) ? 0 : 100};
        int[] rangeVals = new int[]{0, 50, 100, 200, 500};
        String[] rangeLabels = new String[]{
                hasUnread
                        ? String.format(Locale.US, Translator.get(Keys.AiCatchupUnreadCount), unread.unreadCount)
                        : Translator.get(Keys.AiCatchupUnread),
                "50", "100", "200", "500"
        };

        WrapChipGroup rangeGroup = new WrapChipGroup(activity, 8f, 8f, rtl);
        TextView[] rangeChips = new TextView[rangeVals.length];
        for (int i = 0; i < rangeVals.length; i++) {
            final int val = rangeVals[i];
            TextView ch = createChoiceChip(activity, p, mediumTf, rangeLabels[i], val == selectedRange[0]);
            rangeChips[i] = ch;
            ch.setOnClickListener(v -> {
                selectedRange[0] = val;
                for (int k = 0; k < rangeVals.length; k++) {
                    styleChoiceChip(activity, p, mediumTf, rangeChips[k], rangeVals[k] == val);
                }
            });
            rangeGroup.addView(ch);
        }
        LinearLayout.LayoutParams rgLp = UiSheetComponents.matchWrap();
        rgLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 12));
        card.addView(rangeGroup, rgLp);

        card.addView(CreditsSheet.createDivider(activity, p));

        // Style selection: Brief / Bullets / Detailed
        TextView styleLbl = new TextView(activity);
        styleLbl.setText(Translator.get(Keys.AiCatchupStyleLabel));
        styleLbl.setTextColor(p.textSecondary);
        styleLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        styleLbl.setTypeface(mediumTf);
        LinearLayout.LayoutParams sllp = UiSheetComponents.matchWrap();
        sllp.setMargins(padH, dp(activity, 10), padH, dp(activity, 6));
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

        WrapChipGroup styleGroup = new WrapChipGroup(activity, 8f, 8f, rtl);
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
        stLp.setMargins(padH, 0, padH, dp(activity, 12));
        card.addView(styleGroup, stLp);

        // Optional focus question
        EditText focusEt = UiSheetComponents.createInput(activity, p, rtl, Translator.get(Keys.AiCatchupFocusHint));
        LinearLayout.LayoutParams flp = UiSheetComponents.matchWrap();
        flp.setMargins(padH, 0, padH, dp(activity, 14));
        card.addView(focusEt, flp);

        // Summarize CTA button
        TextView runBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiCatchupRun), UiSheetComponents.BUTTON_PRIMARY);
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.setMargins(padH, 0, padH, dp(activity, 16));
        runBtn.setOnClickListener(v -> {
            String focus = focusEt.getText() != null ? focusEt.getText().toString().trim() : "";
            int chosenRange = selectedRange[0];
            String chosenStyle = selectedStyle[0];
            sheet.dismiss();
            executeCatchup(activity, chatFrag, account, dialogId, chosenRange, chosenStyle, focus);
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
            String focusQuestion) {
        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        EXECUTOR.execute(() -> {
            ChatContextCollector.CollectedBatch batch = (range == 0)
                    ? ChatContextCollector.collectUnreadMessages(
                            account, dialogId, 300, ChatContextCollector.DEFAULT_MAX_CHARS)
                    : ChatContextCollector.collectLastMessages(
                            account, dialogId, range, ChatContextCollector.DEFAULT_MAX_CHARS);

            if (batch.entries.isEmpty() || TextUtils.isEmpty(batch.formattedTranscript)) {
                MAIN.post(() -> {
                    Activity a = actRef.get();
                    if (a != null && !a.isFinishing()) {
                        Toast.makeText(a, Translator.get(Keys.AiCatchupNoMessages), Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }

            String lang = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH);
            String sys = ChatContextCollector.buildCatchupSystemPrompt(style, lang);
            String usr = ChatContextCollector.buildCatchupUserPrompt(batch.formattedTranscript, focusQuestion);
            String subtitle = String.format(Locale.US, Translator.get(Keys.AiCatchupSubtitle), batch.entries.size());
            double estKTokens = Math.max(0.1, batch.formattedTranscript.length() / 4000.0);
            String chipLabel = String.format(Locale.US, Translator.get(Keys.AiContextChipMessages),
                    batch.entries.size(), estKTokens);

            MAIN.post(() -> {
                Activity a = actRef.get();
                if (a == null || a.isFinishing()) return;
                Object frag = chatRef.get();
                AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                        .title(Translator.get(Keys.AiCatchupTitle))
                        .subtitle(subtitle)
                        .taskSlot(AiTaskSlot.DEEP_SUMMARY)
                        .systemPrompt(sys)
                        .addContextAttachment(new AiResponseSheet.ContextAttachment(
                                chipLabel, batch.formattedTranscript, false))
                        .addMessage(AiMessage.user(usr))
                        .dialogId(dialogId)
                        .onCitationClick(msgId -> {
                            Object cf = chatRef.get();
                            if (cf != null) {
                                new ChatActivity(cf).scrollToMessageId(msgId, 0, true, 0, true, 0);
                            }
                        })
                        .onInsertToComposer(result -> AiMessageMenuHooks.insertIntoComposer(frag, dialogId, result))
                        .build();
                AiResponseSheet.show(a, spec);
            });
        });
    }

    private static Object resolveEnclosingChatActivity(Object listener) {
        if (listener == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        try {
            for (Field f : listener.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object v = f.get(listener);
                if (v != null && chatCls.isInstance(v)) return v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static TextView createChoiceChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String label, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setSingleLine(true);
        tv.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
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
        bg.setCornerRadius(dp(ctx, 14));
        tv.setBackground(bg);
    }

    private static int dp(Context ctx, float dp) {
        return UiSheetComponents.dp(ctx, dp);
    }
}
