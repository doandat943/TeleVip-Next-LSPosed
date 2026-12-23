package com.magiii.televipnext.features.filters;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;
import com.magiii.televipnext.xposed.pipelines.NotificationsPipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.features.filters.ui.MessageFiltersSheet;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.xposed.ReflectHelper;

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
import java.util.concurrent.atomic.AtomicInteger;

import com.magiii.televipnext.core.utils.MainThread;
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
    public static final int OPTION_FILTER_MESSAGE = 8353901;

    private static volatile boolean initialized = false;
    private static volatile boolean feedHooksInstalled = false;
    private static volatile boolean coreRuntimeHooksInstalled = false;
    private static volatile boolean dialogCellHookInstalled = false;
    private static volatile boolean downloadHookInstalled = false;

    private static final int TAG_DIALOG_CELL_REGISTERED = 0x54564644;
    private static final int TAG_DIALOG_DECISION = 0x54564645;

    private static final class DialogDecisionCache {
        Object msgObj;
        int cfgVer;
        boolean matched;
    }

    // Live weak registry for instant DialogCell refresh when rules change
    private static final Map<View, Boolean> LIVE_DIALOG_CELLS = Collections.synchronizedMap(new WeakHashMap<>());

    // Temporary in-memory reveal set (keyed by "dialogId:msgId")
    private static final Set<String> REVEALED_MESSAGE_KEYS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final AtomicInteger REVEAL_EPOCH = new AtomicInteger(0);

    // Cached reflection handles for DialogCell & BaseFragment args
    private static volatile Field cachedDialogCellMsgField;
    private static volatile Method cachedDialogCellBuildLayout;
    private static volatile boolean dialogCellScanned = false;
    private static volatile Field cachedFragmentArgsBundleField;
    private static volatile boolean fragmentArgsScanned = false;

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

    private static final String EXTRA_DIALOG_MASK_BACKUP = "tv_dialog_mask_backup";

    private MessageFilterHooks() {}

    public static void init() {
        if (!initialized) {
            synchronized (MessageFilterHooks.class) {
                if (!initialized) {
                    initialized = true;
                    MessageFilterConfig.addListener(MessageFilterHooks::onConfigChanged);
                }
            }
        }
        syncRuntimeHooks(MessageFilterConfig.getState());
    }

    private static void onConfigChanged() {
        syncRuntimeHooks(MessageFilterConfig.getState());
        refreshVisibleViews();
    }

    private static void syncRuntimeHooks(State st) {
        if (st == null) return;
        boolean runtimeActive = isRuntimeActive(st);
        boolean needFeed = needsFeedHooks(st, LocalHiddenMessagesStore.count()) && !feedHooksInstalled;
        boolean needCore = runtimeActive && !coreRuntimeHooksInstalled;
        boolean needDialog = runtimeActive && st.maskChatListPreview && !dialogCellHookInstalled;
        boolean needDownload = runtimeActive && st.blockMediaAutoDownload && !downloadHookInstalled;
        if (needFeed || needCore || needDialog || needDownload) {
            synchronized (MessageFilterHooks.class) {
                try {
                    if (needsFeedHooks(st, LocalHiddenMessagesStore.count()) && !feedHooksInstalled) {
                        feedHooksInstalled = true;
                        MessageFilterFeedController.hookChatActivityFeed();
                        hookChatActivityMenus();
                    }
                    if (runtimeActive && !coreRuntimeHooksInstalled) {
                        coreRuntimeHooksInstalled = true;
                        hookChatMessageCell();
                        MessageBubblePipeline.registerSideButton(
                                MessageFilterBubbleRenderer.createRehideSideButtonAction());
                        hookNotificationsController();
                    }
                    if (runtimeActive && st.maskChatListPreview && !dialogCellHookInstalled) {
                        dialogCellHookInstalled = true;
                        hookDialogCell();
                    }
                    if (runtimeActive && st.blockMediaAutoDownload && !downloadHookInstalled) {
                        downloadHookInstalled = true;
                        hookDownloadController();
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }
        MessageFilterExtensions.syncHooks(st);
    }

    public static void onLocalHiddenMessagesChanged(Object chatActivity) {
        init();
        if (chatActivity != null) {
            MessageFilterFeedController.registerChatActivity(chatActivity);
        }
        refreshVisibleViews();
    }

    public static boolean isFeatureEnabled() {
        return MessageFilterConfig.isEnabled();
    }

    static boolean isRuntimeActive(State st) {
        return st != null && st.hasAnyActiveFilterWork();
    }

    static boolean needsFeedHooks(State st, int localHiddenCount) {
        return isRuntimeActive(st) || localHiddenCount > 0;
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
        MainThread.post(() -> {
            MessageFilterBubbleRenderer.clearCaches();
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
                    if (!Boolean.TRUE.equals(cell.getTag(TAG_DIALOG_CELL_REGISTERED))) {
                        cell.setTag(TAG_DIALOG_CELL_REGISTERED, Boolean.TRUE);
                        LIVE_DIALOG_CELLS.put(cell, Boolean.TRUE);
                    }
                    State st = MessageFilterConfig.getState();
                    if (!isRuntimeActive(st) || !st.maskChatListPreview) return;

                    Object msgObj = cachedDialogCellMsgField.get(cell);
                    if (msgObj == null) return;

                    int cfgVer = MessageFilterConfig.getVersion();
                    Object tag = cell.getTag(TAG_DIALOG_DECISION);
                    DialogDecisionCache dc = tag instanceof DialogDecisionCache ? (DialogDecisionCache) tag : null;
                    boolean matched;
                    if (dc != null && dc.msgObj == msgObj && dc.cfgVer == cfgVer) {
                        matched = dc.matched;
                    } else {
                        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(msgObj, null);
                        if (snap == null) return;
                        matched = MessageFilterEngine.evaluateCached(snap).isMatched();
                        if (dc == null) {
                            dc = new DialogDecisionCache();
                            cell.setTag(TAG_DIALOG_DECISION, dc);
                        }
                        dc.msgObj = msgObj;
                        dc.cfgVer = cfgVer;
                        dc.matched = matched;
                    }
                    if (!matched) return;

                    SpannableString masked = new SpannableString(Translator.get(Keys.FilterMaskedPreview));
                    masked.setSpan(new StyleSpan(Typeface.ITALIC), 0, masked.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    DialogMaskBackup backup = new DialogMaskBackup(msgObj);
                    param.setObjectExtra(EXTRA_DIALOG_MASK_BACKUP, backup);
                    for (Field f : MessageSnapshotExtractor.getCharSequenceFields(msgObj.getClass())) {
                        Object val = f.get(msgObj);
                        if (val instanceof CharSequence && ((CharSequence) val).length() > 0) {
                            backup.swappedFields.add(f);
                            backup.origValues.add(val);
                            f.set(msgObj, masked);
                        }
                    }
                    // Also temporarily swap messageOwner.message if non-empty
                    Field moF = MappedReflect.resolveField(msgObj.getClass(), "MessageObject", "messageOwner");
                    if (moF != null) {
                        Object tlMsg = moF.get(msgObj);
                        if (tlMsg != null) {
                            Field mf = MappedReflect.resolveField(tlMsg.getClass(), "TLRPC$Message", "message");
                            if (mf != null && !Modifier.isFinal(mf.getModifiers()) && mf.getType() == String.class) {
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
                Object extra = param.getObjectExtra(EXTRA_DIALOG_MASK_BACKUP);
                if (extra instanceof DialogMaskBackup) {
                    param.setObjectExtra(EXTRA_DIALOG_MASK_BACKUP, null);
                    ((DialogMaskBackup) extra).restore();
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
                            int account = MessagesStorage.resolveAccountFromController(param.thisObject);
                            MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(account, mo, null);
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
                            int account = MessagesStorage.resolveAccountFromController(param.thisObject);
                            MessageSnapshot snap = MessageSnapshotExtractor.fromTlMessage(account, tlMsg);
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
        NotificationsPipeline.registerFilter(
                "message_filter",
                NotificationsPipeline.PRIORITY_MESSAGE_FILTER,
                ctx -> {
                    State st = MessageFilterConfig.getState();
                    if (!isRuntimeActive(st) || !st.suppressNotifications) return;
                    ctx.dropCompletely(item -> {
                        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(ctx.account, item, null);
                        return snap != null && MessageFilterEngine.evaluateCached(snap).isMatched();
                    });
                });
    }

    // -------------------------------------------------------------------------
    // 5. ChatActivity: Feed controller registration & Message/Chat filter helpers
    // -------------------------------------------------------------------------

    public static boolean isFilterMessageAvailable(Object rawMsgObj) {
        return isFeatureEnabled() && rawMsgObj != null
                && MessageSnapshotExtractor.fromMessageObject(rawMsgObj, null) != null;
    }

    public static void openFilterForMessage(Object rawMsgObj) {
        if (!isFeatureEnabled() || rawMsgObj == null) return;
        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObject(rawMsgObj, null);
        if (snap == null) return;
        int account = MappedReflect.getInt(rawMsgObj, "MessageObject", "currentAccount", -1);
        String title = MessageSnapshotExtractor.resolveLocalPeerTitle(account, snap.dialogId);
        Activity act = Utils.getCurrentActivity();
        if (act != null && !act.isFinishing()) {
            MessageFiltersSheet.showForMessage(act, snap, title, MessageFilterHooks::refreshVisibleViews);
        }
    }

    public static void openFilterForChat(Object chatFrag) {
        long dialogId = extractChatActivityDialogId(chatFrag);
        int account = MessagesStorage.resolveAccountFromController(chatFrag);
        String title = dialogId != 0L ? MessageSnapshotExtractor.resolveLocalPeerTitle(account, dialogId) : null;
        Activity act = Utils.getCurrentActivity();
        if (act != null && !act.isFinishing()) {
            MessageFiltersSheet.showForChat(act, dialogId, title, MessageFilterHooks::refreshVisibleViews);
        }
    }

    private static void hookChatActivityMenus() {
        ActiveChatTracker.registerCreateViewAnyListener((chatFrag, account, dialogId) -> {
            try {
                if (chatFrag != null) {
                    MessageFilterFeedController.registerChatActivity(chatFrag);
                }
            } catch (Throwable ignored) {}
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

    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Field> CHAT_DIALOG_ID_FIELD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method> CHAT_GET_DIALOG_ID_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Field[]> CHAT_BUNDLE_FIELDS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Field MISSING_FIELD_MARKER;
    private static final Method MISSING_METHOD_MARKER;

    static {
        Field mf = null;
        Method mm = null;
        try {
            mf = MessageFilterHooks.class.getDeclaredField("MISSING_FIELD_MARKER");
            mm = MessageFilterHooks.class.getDeclaredMethod("extractChatActivityDialogId", Object.class);
        } catch (Throwable ignored) {}
        MISSING_FIELD_MARKER = mf;
        MISSING_METHOD_MARKER = mm;
    }

    static long extractChatActivityDialogId(Object chatActivity) {
        if (chatActivity == null) return 0L;
        try {
            long mappedDid = MappedReflect.getLong(chatActivity, "ChatActivity", "dialog_id", 0L);
            if (mappedDid != 0L) return mappedDid;

            Class<?> cls = chatActivity.getClass();

            // 1. Unobfuscated forks: getDialogId() / dialog_id
            Method getDialogId = CHAT_GET_DIALOG_ID_CACHE.get(cls);
            if (getDialogId == null) {
                Method resolved = ReflectHelper.findMethodInHierarchy(cls, "getDialogId");
                if (resolved != null && resolved.getReturnType() == long.class) {
                    resolved.setAccessible(true);
                    getDialogId = resolved;
                } else {
                    getDialogId = MISSING_METHOD_MARKER;
                }
                if (getDialogId != null) {
                    CHAT_GET_DIALOG_ID_CACHE.put(cls, getDialogId);
                }
            }
            if (getDialogId != null && getDialogId != MISSING_METHOD_MARKER) {
                Object r = getDialogId.invoke(chatActivity);
                if (r instanceof Long && (Long) r != 0L) return (Long) r;
            }
            Field f = CHAT_DIALOG_ID_FIELD_CACHE.get(cls);
            if (f == null) {
                Field resolved = ReflectHelper.findFieldIfExists(cls, "dialog_id");
                if (resolved != null && resolved.getType() == long.class) {
                    resolved.setAccessible(true);
                    f = resolved;
                } else {
                    f = MISSING_FIELD_MARKER;
                }
                if (f != null) {
                    CHAT_DIALOG_ID_FIELD_CACHE.put(cls, f);
                }
            }
            if (f != null && f != MISSING_FIELD_MARKER) {
                long v = f.getLong(chatActivity);
                if (v != 0L) return v;
            }

            // 2. R8-safe: BaseFragment#arguments is always android.os.Bundle with stable String keys
            Field cached = cachedFragmentArgsBundleField;
            if (cached != null && cached.getDeclaringClass().isAssignableFrom(cls)) {
                Object bObj = cached.get(chatActivity);
                long did = extractDialogIdFromBundle(bObj);
                if (did != 0L) return did;
            }
            Field[] bundleFields = CHAT_BUNDLE_FIELDS_CACHE.get(cls);
            if (bundleFields == null) {
                java.util.List<Field> found = new java.util.ArrayList<>();
                for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field cand : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(cand.getModifiers()) && cand.getType() == Bundle.class) {
                            cand.setAccessible(true);
                            found.add(cand);
                        }
                    }
                }
                bundleFields = found.toArray(new Field[0]);
                CHAT_BUNDLE_FIELDS_CACHE.put(cls, bundleFields);
            }
            for (Field cand : bundleFields) {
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

}
