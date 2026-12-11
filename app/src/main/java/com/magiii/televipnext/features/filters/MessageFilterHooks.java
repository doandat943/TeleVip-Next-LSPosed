package com.magiii.televipnext.features.filters;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.hooks.MessageBubblePipeline;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.MessageFilterSheet;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Installs runtime hooks for Message Filters across:
 * <ol>
 *   <li>{@code ChatActivity} feed pruning via {@link MessageFilterFeedController}</li>
 *   <li>{@code ChatMessageCell} rendering (Hide / Compact Pill / Blur Overlay) via {@link MessageFilterBubbleRenderer}</li>
 *   <li>{@code DialogCell} (Chat List masked last-message preview)</li>
 *   <li>{@code DownloadController} (Block media auto-download for filtered messages)</li>
 *   <li>{@code NotificationsController} (Suppress notifications for filtered messages)</li>
 *   <li>{@code ChatActivity} message context menu ("Filter...") &amp; 3-dot header menu ("Message Filters")</li>
 * </ol>
 */
public final class MessageFilterHooks {

    // Message context menu option ID (arbitrary positive int unused by Telegram)
    private static final int OPTION_FILTER_MESSAGE = 8353901;
    // Signed byte range (-128..-2) required for Telegram 13.4+ R8 ActionBarMenuItem$Item.id
    private static final int ID_CHAT_MENU_FILTERS = -119;

    private static volatile boolean initialized = false;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    // Live weak registry for instant DialogCell refresh when rules change
    private static final Map<View, Boolean> LIVE_DIALOG_CELLS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> HOOKED_HEADER_CLICK_CLASSES = Collections.synchronizedSet(new HashSet<>());

    // Temporary in-memory reveal set (keyed by "dialogId:msgId")
    private static final Set<String> REVEALED_MESSAGE_KEYS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final AtomicInteger REVEAL_EPOCH = new AtomicInteger(0);

    // Cached reflection handles for DialogCell & BaseFragment args
    private static volatile Field cachedDialogCellMsgField;
    private static volatile Method cachedDialogCellBuildLayout;
    private static volatile boolean dialogCellScanned = false;
    private static volatile Field cachedFragmentArgsBundleField;
    private static volatile boolean fragmentArgsScanned = false;

    // Context passed from fillMessageMenu -> processSelectedOption
    private static volatile MessageSnapshot lastMenuSnapshot;
    private static volatile String lastMenuChatTitle;

    // ThreadLocal restore state for DialogCell#buildLayout masking
    private static final class DialogMaskBackup {
        final Object msgObj;
        final List<Field> swappedFields = new ArrayList<>();
        final List<Object> origValues = new ArrayList<>();
        Object tlMessage;
        Field tlMsgField;
        Object origTlMsg;

        DialogMaskBackup(Object msgObj) {
            this.msgObj = msgObj;
        }

        void restore() {
            for (int i = 0; i < swappedFields.size(); i++) {
                try {
                    swappedFields.get(i).set(msgObj, origValues.get(i));
                } catch (Throwable ignored) {}
            }
            if (tlMessage != null && tlMsgField != null) {
                try {
                    tlMsgField.set(tlMessage, origTlMsg);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static final ThreadLocal<DialogMaskBackup> ACTIVE_DIALOG_MASK = new ThreadLocal<>();

    private MessageFilterHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            MessageFilterConfig.addListener(MessageFilterHooks::refreshVisibleViews);
            MessageFilterFeedController.hookChatActivityFeed();
            hookChatMessageCell();
            hookDialogCell();
            hookDownloadController();
            hookNotificationsController();
            hookChatActivityMenus();
            MessageFilterExtensions.init();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static boolean isSuppressedByNative() {
        return ConfigManager.messageFilters != null && ConfigManager.messageFilters.isNativeBuiltIn();
    }

    static boolean isFeatureEnabled() {
        return !isSuppressedByNative() && MessageFilterConfig.isEnabled();
    }

    static boolean isRuntimeActive(State st) {
        return st != null && !isSuppressedByNative() && st.hasAnyActiveFilterWork();
    }

    public static boolean hasRevealedMessages() {
        return !REVEALED_MESSAGE_KEYS.isEmpty();
    }

    public static void clearRevealedMessages() {
        REVEALED_MESSAGE_KEYS.clear();
        REVEAL_EPOCH.incrementAndGet();
        refreshVisibleViews();
    }

    static void resetRevealedForTests() {
        REVEALED_MESSAGE_KEYS.clear();
        REVEAL_EPOCH.incrementAndGet();
    }

    static int getRevealEpoch() {
        return REVEAL_EPOCH.get();
    }

    static boolean isKeyRevealed(String key) {
        return key != null && REVEALED_MESSAGE_KEYS.contains(key);
    }

    static void revealKeys(List<String> keys) {
        if (keys == null) return;
        REVEALED_MESSAGE_KEYS.addAll(keys);
        REVEAL_EPOCH.incrementAndGet();
    }

    static void unrevealKeys(List<String> keys) {
        if (keys == null) return;
        REVEALED_MESSAGE_KEYS.removeAll(keys);
        REVEAL_EPOCH.incrementAndGet();
    }

    static String revealKey(long dialogId, int msgId) {
        return dialogId + ":" + msgId;
    }

    static boolean isMessageOrAlbumRevealed(MessageSnapshot snap, List<Object> siblings) {
        if (REVEALED_MESSAGE_KEYS.isEmpty()) return false;
        if (REVEALED_MESSAGE_KEYS.contains(revealKey(snap.dialogId, snap.messageId))) {
            return true;
        }
        if (siblings != null && siblings.size() > 1) {
            for (int i = 0, n = siblings.size(); i < n; i++) {
                MessageSnapshotExtractor.FeedItemMeta sm =
                        MessageSnapshotExtractor.extractFeedItemMeta(siblings.get(i));
                if (sm.messageId != 0 && REVEALED_MESSAGE_KEYS.contains(revealKey(snap.dialogId, sm.messageId))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Immediately refreshes all attached {@code ChatMessageCell} and {@code DialogCell} views
     * (plus parent {@code ChatListView} / {@code ChatActivityFragmentView} containers that draw
     * message bubbles and outbounds buttons in their own {@code dispatchDraw}) on the UI thread.
     */
    public static void refreshVisibleViews() {
        MessageFilterEngine.clearRuntimeCache();
        REVEAL_EPOCH.incrementAndGet();
        MessageFilterBubbleRenderer.clearCaches();
        MainHandlerHolder.INSTANCE.post(() -> {
            MessageFilterFeedController.refreshLiveFeeds();
            List<View> msgViews = MessageBubblePipeline.snapshotLiveCells();
            Set<View> containersToRefresh = new HashSet<>();
            for (View v : msgViews) {
                if (v != null && v.isAttachedToWindow()) {
                    try {
                        v.requestLayout();
                        v.invalidate();
                        if (v.getParent() instanceof View) {
                            View p1 = (View) v.getParent();
                            containersToRefresh.add(p1);
                            if (p1.getParent() instanceof View) {
                                containersToRefresh.add((View) p1.getParent());
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
            for (View c : containersToRefresh) {
                try {
                    c.requestLayout();
                    c.invalidate();
                } catch (Throwable ignored) {}
            }
            List<View> dlgViews;
            synchronized (LIVE_DIALOG_CELLS) {
                dlgViews = new ArrayList<>(LIVE_DIALOG_CELLS.keySet());
            }
            Method buildLayout = cachedDialogCellBuildLayout;
            for (View v : dlgViews) {
                if (v != null && v.isAttachedToWindow()) {
                    try {
                        if (buildLayout != null) {
                            buildLayout.invoke(v);
                        }
                        v.invalidate();
                    } catch (Throwable ignored) {}
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // 1. ChatMessageCell: Hide / Compact Pill / Blur Overlay via MessageBubblePipeline
    // -------------------------------------------------------------------------

    private static void hookChatMessageCell() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;
        MessageFilterBubbleRenderer.resolveChatCellAccessors(cellCls);
        MessageBubblePipeline.registerRenderInterceptor(MessageFilterBubbleRenderer.createRenderInterceptor());
        MessageBubblePipeline.registerShapeListener(MessageFilterBubbleRenderer.createShapeListener());
        MessageBubblePipeline.registerCellBindObserver(MessageFilterBubbleRenderer.createCellBindObserver());
    }

    // -------------------------------------------------------------------------
    // 2. DialogCell: Chat List last-message preview masking
    // -------------------------------------------------------------------------

    private static void hookDialogCell() {
        Class<?> dlgCls = ClassLoad.getClass(ClassNames.DIALOG_CELL, Utils.classLoader, false);
        if (dlgCls == null) return;
        resolveDialogCellAccessors(dlgCls);
        if (cachedDialogCellBuildLayout == null || cachedDialogCellMsgField == null) return;

        HMethod.hookMethod(cachedDialogCellBuildLayout, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    View cell = (View) param.thisObject;
                    LIVE_DIALOG_CELLS.put(cell, Boolean.TRUE);
                    State st = MessageFilterConfig.getState();
                    if (!isRuntimeActive(st) || !st.maskChatListPreview) return;

                    Object msgObj = cachedDialogCellMsgField.get(cell);
                    if (msgObj == null) return;

                    MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(msgObj, null);
                    if (snap == null) return;

                    MatchResult res = MessageFilterEngine.evaluateCached(snap);
                    if (!res.isMatched()) return;

                    SpannableString masked = new SpannableString(Translator.get(Keys.FilterMaskedPreview));
                    masked.setSpan(new StyleSpan(Typeface.ITALIC), 0, masked.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    DialogMaskBackup backup = new DialogMaskBackup(msgObj);
                    ACTIVE_DIALOG_MASK.set(backup);
                    for (Field f : MessageSnapshotExtractor.getCharSequenceFields(msgObj.getClass())) {
                        Object val = f.get(msgObj);
                        if (val instanceof CharSequence && ((CharSequence) val).length() > 0) {
                            backup.swappedFields.add(f);
                            backup.origValues.add(val);
                            f.set(msgObj, masked);
                        }
                    }
                    // Also temporarily swap messageOwner.message if non-empty
                    String moFieldName = Obfuscate.getFieldName("MessageObject", "messageOwner");
                    Field moF = ReflectHelper.findFieldIfExists(msgObj.getClass(), moFieldName);
                    if (moF != null) {
                        moF.setAccessible(true);
                        Object tlMsg = moF.get(msgObj);
                        if (tlMsg != null) {
                            String msgFieldName = Obfuscate.getFieldName("TLRPC$Message", "message");
                            Field mf = ReflectHelper.findFieldIfExists(tlMsg.getClass(), msgFieldName);
                            if (mf == null) mf = ReflectHelper.findFieldIfExists(tlMsg.getClass(), "message");
                            if (mf != null && mf.getType() == String.class) {
                                mf.setAccessible(true);
                                Object origStr = mf.get(tlMsg);
                                if (origStr instanceof String && !((String) origStr).isEmpty()) {
                                    backup.tlMessage = tlMsg;
                                    backup.tlMsgField = mf;
                                    backup.origTlMsg = origStr;
                                    mf.set(tlMsg, masked.toString());
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                DialogMaskBackup backup = ACTIVE_DIALOG_MASK.get();
                if (backup != null) {
                    ACTIVE_DIALOG_MASK.remove();
                    backup.restore();
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // 3. DownloadController: Block media auto-download on filtered messages
    // -------------------------------------------------------------------------

    private static void hookDownloadController() {
        Class<?> dlCls = ClassLoad.getClass(ClassNames.DOWNLOAD_CONTROLLER, Utils.classLoader, false);
        if (dlCls == null) return;
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        Class<?> tlMsgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);

        if (msgObjCls != null) {
            String mObjName = Obfuscate.getMethodName("DownloadController", "canDownloadMediaObj");
            Method mObj = ReflectHelper.findMethodExactIfExists(dlCls, mObjName, msgObjCls);
            if (mObj == null) {
                mObj = ReflectHelper.findMethodExactIfExists(dlCls, "canDownloadMedia", msgObjCls);
            }
            if (mObj != null) {
                HMethod.hookMethod(mObj, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            State st = MessageFilterConfig.getState();
                            if (!isRuntimeActive(st) || !st.blockMediaAutoDownload) return;
                            Object mo = param.args != null && param.args.length > 0 ? param.args[0] : null;
                            if (mo == null) return;
                            MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(mo, null);
                            if (snap != null && MessageFilterEngine.evaluateCached(snap).isMatched()) {
                                param.setResult(Boolean.FALSE);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }

        if (tlMsgCls != null) {
            String mMsgName = Obfuscate.getMethodName("DownloadController", "canDownloadMediaMsg");
            Method mMsg = ReflectHelper.findMethodExactIfExists(dlCls, mMsgName, tlMsgCls);
            if (mMsg == null) {
                mMsg = ReflectHelper.findMethodExactIfExists(dlCls, "canDownloadMedia", tlMsgCls);
            }
            if (mMsg != null) {
                HMethod.hookMethod(mMsg, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            State st = MessageFilterConfig.getState();
                            if (!isRuntimeActive(st) || !st.blockMediaAutoDownload) return;
                            Object tlMsg = param.args != null && param.args.length > 0 ? param.args[0] : null;
                            if (tlMsg == null) return;
                            MessageSnapshot snap = MessageSnapshotExtractor.fromTlMessage(tlMsg);
                            if (snap != null && MessageFilterEngine.evaluateCached(snap).isMatched()) {
                                param.setResult(0);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. NotificationsController: Suppress notifications for filtered messages
    // -------------------------------------------------------------------------

    private static void hookNotificationsController() {
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;
        String mName = Obfuscate.getMethodName("NotificationsController", "processNewMessages");
        Method m = ReflectHelper.findMethodExactIfExists(
                ncCls, mName, ArrayList.class, boolean.class, boolean.class, CountDownLatch.class);
        if (m == null && !"processNewMessages".equals(mName)) {
            m = ReflectHelper.findMethodExactIfExists(
                    ncCls, "processNewMessages", ArrayList.class, boolean.class, boolean.class, CountDownLatch.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    State st = MessageFilterConfig.getState();
                    if (!isRuntimeActive(st) || !st.suppressNotifications) return;
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof ArrayList)) return;
                    ArrayList<?> list = (ArrayList<?>) param.args[0];
                    if (list.isEmpty()) return;

                    ArrayList<Object> kept = null;
                    for (int i = 0; i < list.size(); i++) {
                        Object item = list.get(i);
                        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(item, null);
                        boolean filtered = snap != null && MessageFilterEngine.evaluateCached(snap).isMatched();
                        if (filtered) {
                            if (kept == null) {
                                kept = new ArrayList<>(list.size());
                                for (int j = 0; j < i; j++) {
                                    kept.add(list.get(j));
                                }
                            }
                        } else if (kept != null) {
                            kept.add(item);
                        }
                    }
                    if (kept != null) {
                        if (kept.isEmpty()) {
                            // Count down latch if caller waits on it before skipping
                            if (param.args.length >= 4 && param.args[3] instanceof CountDownLatch) {
                                ((CountDownLatch) param.args[3]).countDown();
                            }
                            param.setResult(null);
                        } else {
                            param.args[0] = kept;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    // -------------------------------------------------------------------------
    // 5. ChatActivity: Message context menu ("Filter...") & 3-dot header ("Message Filters")
    // -------------------------------------------------------------------------

    private static void hookChatActivityMenus() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        // 5a. Message tap/long-press context menu
        String fillMenuName = Obfuscate.getMethodName("ChatActivity", "fillMessageMenu");
        if (fillMenuName != null) {
            XposedCompat.hookAllMethods(chatCls, fillMenuName, new BaseMethodHook() {
                @Override
                @SuppressWarnings("unchecked")
                protected void afterMethod(MethodHookParam param) {
                    try {
                        if (!isFeatureEnabled()) return;
                        Object rawMsgObj = extractSelectedMessageObject(param);
                        if (rawMsgObj == null) return;
                        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(rawMsgObj, null);
                        if (snap == null) return;

                        List<ArrayList<?>> allLists = new ArrayList<>();
                        if (param.args != null) {
                            for (Object arg : param.args) {
                                if (arg instanceof ArrayList) allLists.add((ArrayList<?>) arg);
                            }
                        }
                        if (allLists.size() < 2) return;

                        ArrayList<CharSequence> items = null;
                        ArrayList<Integer> icons = null;
                        ArrayList<Integer> options = null;
                        List<ArrayList<Integer>> intLists = new ArrayList<>();

                        for (ArrayList<?> list : allLists) {
                            Object first = firstNonNull(list);
                            if (first instanceof CharSequence) {
                                if (items == null) items = (ArrayList<CharSequence>) list;
                            } else if (first instanceof Integer) {
                                intLists.add((ArrayList<Integer>) list);
                            }
                        }
                        if (items == null) return;

                        for (ArrayList<Integer> intList : intLists) {
                            if (hasResourceId(intList)) {
                                icons = intList;
                            } else if (options == null) {
                                options = intList;
                            }
                        }
                        if (options == null) {
                            for (ArrayList<Integer> intList : intLists) {
                                if (intList != icons) {
                                    options = intList;
                                    break;
                                }
                            }
                        }
                        if (options == null || options.contains(OPTION_FILTER_MESSAGE)) return;

                        lastMenuSnapshot = snap;
                        lastMenuChatTitle = MessageSnapshotExtractor.resolveLocalPeerTitle(snap.dialogId);

                        items.add(Translator.get(Keys.FilterMessageAction));
                        options.add(OPTION_FILTER_MESSAGE);
                        if (icons != null) {
                            int iconRes = resolveFilterIconResId();
                            icons.add(iconRes);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        String processOptName = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
        if (processOptName != null) {
            XposedCompat.hookAllMethods(chatCls, processOptName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        if ((Integer) param.args[0] != OPTION_FILTER_MESSAGE) return;
                        param.setResult(null);

                        MessageSnapshot snap = lastMenuSnapshot;
                        String title = lastMenuChatTitle;
                        if (snap == null) {
                            Object sel = new ChatActivity(param.thisObject).getSelectedObject().getMessageObject();
                            snap = MessageSnapshotExtractor.fromMessageObject(sel, null);
                            if (snap != null) {
                                title = MessageSnapshotExtractor.resolveLocalPeerTitle(snap.dialogId);
                            }
                        }
                        Activity act = Utils.getCurrentActivity();
                        if (act != null && !act.isFinishing() && snap != null) {
                            MessageFilterSheet.showForMessage(act, snap, title, MessageFilterHooks::refreshVisibleViews);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        }

        // 5b. Chat 3-dot overflow menu ("Message Filters")
        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createViewMethod != null) {
            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        if (param.thisObject != null) {
                            MessageFilterFeedController.registerChatActivity(param.thisObject);
                        }
                        if (!isFeatureEnabled()) return;
                        ChatActivity chat = new ChatActivity(param.thisObject);
                        ActionBarMenuItem headerItem = chat.getHeaderItem();
                        if (headerItem.getActionBarMenuItem() != null) {
                            headerItem.lazilyAddSubItem(
                                    ID_CHAT_MENU_FILTERS,
                                    resolveFilterIconResId(),
                                    Translator.get(Keys.MessageFilters));
                        }
                        Object actionBar = chat.getActionBar();
                        if (actionBar == null) return;
                        String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                        if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                        Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                        if (listener != null) {
                            hookHeaderMenuClick(listener.getClass());
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    private static void hookHeaderMenuClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_HEADER_CLICK_CLASSES.add(listenerCls)) return;
        String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodExactIfExists(listenerCls, onItemClickName, int.class);
        if (m == null) {
            HOOKED_HEADER_CLICK_CLASSES.remove(listenerCls);
            return;
        }
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    if ((Integer) param.args[0] != ID_CHAT_MENU_FILTERS) return;
                    param.setResult(null);

                    Object outerChat = resolveOuterChatActivity(param.thisObject);
                    long dialogId = extractChatActivityDialogId(outerChat);
                    String title = dialogId != 0L ? MessageSnapshotExtractor.resolveLocalPeerTitle(dialogId) : null;
                    Activity act = Utils.getCurrentActivity();
                    if (act != null && !act.isFinishing()) {
                        MessageFilterSheet.showForChat(act, dialogId, title, MessageFilterHooks::refreshVisibleViews);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Reflection utilities (DialogCell & ChatActivity menus)
    // -------------------------------------------------------------------------

    private static void resolveDialogCellAccessors(Class<?> dlgCls) {
        if (dialogCellScanned) return;
        dialogCellScanned = true;
        String msgFld = Obfuscate.getFieldName("DialogCell", "message");
        Field f = ReflectHelper.findFieldIfExists(dlgCls, msgFld);
        if (f == null && !"message".equals(msgFld)) {
            f = ReflectHelper.findFieldIfExists(dlgCls, "message");
        }
        if (f != null) {
            f.setAccessible(true);
            cachedDialogCellMsgField = f;
        }
        String buildName = Obfuscate.getMethodName("DialogCell", "buildLayout");
        Method m = ReflectHelper.findMethodInHierarchy(dlgCls, buildName);
        if (m == null && !"buildLayout".equals(buildName)) {
            m = ReflectHelper.findMethodInHierarchy(dlgCls, "buildLayout");
        }
        if (m != null) {
            m.setAccessible(true);
            cachedDialogCellBuildLayout = m;
        }
    }

    private static Object extractSelectedMessageObject(BaseMethodHook.MethodHookParam param) {
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (param.args != null && msgObjCls != null) {
            for (Object arg : param.args) {
                if (arg != null && msgObjCls.isInstance(arg)) return arg;
            }
        }
        try {
            return new ChatActivity(param.thisObject).getSelectedObject().getMessageObject();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object resolveOuterChatActivity(Object listener) {
        if (listener == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        for (Class<?> c = listener.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (chatCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(listener);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static long extractChatActivityDialogId(Object chatActivity) {
        if (chatActivity == null) return 0L;
        try {
            // 1. Unobfuscated forks: getDialogId() / dialog_id
            Method getDialogId = ReflectHelper.findMethodInHierarchy(chatActivity.getClass(), "getDialogId");
            if (getDialogId != null && getDialogId.getReturnType() == long.class) {
                getDialogId.setAccessible(true);
                Object r = getDialogId.invoke(chatActivity);
                if (r instanceof Long && (Long) r != 0L) return (Long) r;
            }
            Field f = ReflectHelper.findFieldIfExists(chatActivity.getClass(), "dialog_id");
            if (f != null && f.getType() == long.class) {
                f.setAccessible(true);
                long v = f.getLong(chatActivity);
                if (v != 0L) return v;
            }

            // 2. R8-safe: BaseFragment#arguments is always android.os.Bundle with stable String keys
            Field cached = cachedFragmentArgsBundleField;
            if (cached != null) {
                Object bObj = cached.get(chatActivity);
                long did = extractDialogIdFromBundle(bObj);
                if (did != 0L) return did;
            }
            for (Class<?> c = chatActivity.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field cand : c.getDeclaredFields()) {
                    if (Modifier.isStatic(cand.getModifiers()) || cand.getType() != Bundle.class) {
                        continue;
                    }
                    cand.setAccessible(true);
                    Object bObj = cand.get(chatActivity);
                    long did = extractDialogIdFromBundle(bObj);
                    if (did != 0L) {
                        if (!fragmentArgsScanned) {
                            fragmentArgsScanned = true;
                            cachedFragmentArgsBundleField = cand;
                        }
                        return did;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static long extractDialogIdFromBundle(Object bundleObj) {
        if (!(bundleObj instanceof Bundle)) return 0L;
        Bundle b = (Bundle) bundleObj;
        long did = readBundleLong(b, "dialog_id");
        if (did != 0L) return did;
        long uid = readBundleLong(b, "user_id");
        if (uid > 0L) return uid;
        long cid = readBundleLong(b, "chat_id");
        if (cid > 0L) return -cid;
        long encId = readBundleLong(b, "enc_id");
        if (encId != 0L) return 0x4000000000000000L | (encId & 0xFFFFFFFFL);
        return 0L;
    }

    @SuppressWarnings("deprecation")
    private static long readBundleLong(Bundle b, String key) {
        if (b == null || !b.containsKey(key)) return 0L;
        Object v = b.get(key);
        return v instanceof Number ? ((Number) v).longValue() : 0L;
    }

    private static Object firstNonNull(List<?> list) {
        if (list == null) return null;
        for (Object o : list) {
            if (o != null) return o;
        }
        return null;
    }

    private static boolean hasResourceId(List<Integer> list) {
        if (list == null) return false;
        for (Integer v : list) {
            if (v != null && (v & 0xFF000000) == 0x7F000000) return true;
        }
        return false;
    }

    private static int resolveFilterIconResId() {
        for (String name : new String[]{"msg_block", "msg_block2", "msg_clear", "msg_settings"}) {
            int res = SettingsIconResolver.resolveDrawableId(name);
            if (res != 0) return res;
        }
        return 0;
    }
}
