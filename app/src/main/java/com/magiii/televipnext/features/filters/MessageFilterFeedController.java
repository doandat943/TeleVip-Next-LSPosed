package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.filters.ChatFeedPruner.FeedViewState;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.WeakHashMap;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Manages {@code ChatActivity} data-level feed pruning ({@code MODE_HIDE} shadow-snapshot swap),
 * live feed reconciliation, and {@code ChatActivityAdapter} synchronization for Message Filters.
 */
final class MessageFilterFeedController {

    private static final int EXT_REBIND_QUOTE_MASK = 1;
    private static final int EXT_REBIND_BLOCK_REACTIONS = 1 << 1;

    // Live weak registry for instant ChatActivity feed refresh when rules or display modes change
    private static final Map<Object, FeedViewState<Object>> LIVE_CHAT_ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> LAST_EXT_REBIND_FLAGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_FEED_RECONCILE = new ThreadLocal<>();

    // Cached reflection handles for ChatActivity & ChatActivityAdapter
    private static volatile Field cachedChatMessagesField;
    private static volatile Field cachedChatAdapterField;
    private static volatile Field cachedChatEndReachedField;
    private static volatile boolean chatFeedFieldsScanned = false;
    private static volatile Method cachedAdapterGetMessages;
    private static volatile Method cachedAdapterNotifyChangedBool;
    private static volatile boolean chatAdapterMethodsScanned = false;

    private MessageFilterFeedController() {}

    static void hookChatActivityFeed() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        ensureChatFeedFields(chatCls);
        if (cachedChatMessagesField == null) return;

        Method didRec = ReflectHelper.findMethodInHierarchy(
                chatCls, "didReceivedNotification", int.class, int.class, Object[].class);
        if (didRec == null) return;

        HMethod.hookMethod(didRec, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!MainThread.isMainThread()) return;
                Object chatActivity = param.thisObject;
                if (chatActivity == null) return;
                onBeforeDidReceivedNotification(chatActivity, extractNotificationArgs(param));
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!MainThread.isMainThread()) return;
                Object chatActivity = param.thisObject;
                if (chatActivity == null) return;
                onAfterDidReceivedNotification(chatActivity, extractNotificationArgs(param));
            }
        });
    }

    static void registerChatActivity(Object chatActivity) {
        if (chatActivity == null) return;
        getOrCreateFeedState(chatActivity);
        recordExtensionRebindFlags(chatActivity, computeExtensionRebindFlags(MessageFilterConfig.getState()));
    }

    static void refreshLiveFeeds() {
        List<Object> chatActivities;
        synchronized (LIVE_CHAT_ACTIVITIES) {
            chatActivities = new ArrayList<>(LIVE_CHAT_ACTIVITIES.keySet());
        }
        for (Object chat : chatActivities) {
            if (chat != null) {
                FeedViewState<Object> state = getOrCreateFeedState(chat);
                if (state.didRecDepth == 0) {
                    reconcileChatFeed(chat, state, true, false);
                }
            }
        }
    }

    static Object[] extractNotificationArgs(BaseMethodHook.MethodHookParam param) {
        if (param.args != null && param.args.length >= 3 && param.args[2] instanceof Object[]) {
            return (Object[]) param.args[2];
        }
        return null;
    }

    static boolean couldMutateMessages(Object[] notifArgs) {
        if (notifArgs == null || notifArgs.length == 0) return false;
        for (int i = 0; i < notifArgs.length; i++) {
            if (notifArgs[i] instanceof List) return true;
        }
        // removeAllMessagesFromDialog / historyCleared: [Long dialogId, Boolean|Integer, ...]
        if (notifArgs.length >= 2 && notifArgs[0] instanceof Long
                && (notifArgs[1] instanceof Boolean || notifArgs[1] instanceof Integer)) {
            return true;
        }
        // messageReceivedByServer / messageSendError: [Integer oldId, Integer newId / Long dialogId, ...]
        if (notifArgs.length >= 2 && notifArgs[0] instanceof Integer
                && (notifArgs[1] instanceof Integer || notifArgs[1] instanceof Long)) {
            return true;
        }
        return false;
    }

    static int computeExtensionRebindFlags(State st) {
        if (st == null || !st.enabled) {
            return 0;
        }
        int flags = 0;
        if (st.quoteMaskEnabled) {
            flags |= EXT_REBIND_QUOTE_MASK;
        }
        if (st.blockShadowBannedReactions) {
            flags |= EXT_REBIND_BLOCK_REACTIONS;
        }
        return flags;
    }

    static FeedViewState<Object> getOrCreateFeedState(Object chatActivity) {
        synchronized (LIVE_CHAT_ACTIVITIES) {
            FeedViewState<Object> state = LIVE_CHAT_ACTIVITIES.get(chatActivity);
            if (state == null) {
                state = new FeedViewState<>();
                LIVE_CHAT_ACTIVITIES.put(chatActivity, state);
            }
            return state;
        }
    }

    private static int getRecordedExtensionRebindFlags(Object chatActivity) {
        synchronized (LAST_EXT_REBIND_FLAGS) {
            Integer v = LAST_EXT_REBIND_FLAGS.get(chatActivity);
            return v != null ? v : 0;
        }
    }

    private static void recordExtensionRebindFlags(Object chatActivity, int flags) {
        synchronized (LAST_EXT_REBIND_FLAGS) {
            LAST_EXT_REBIND_FLAGS.put(chatActivity, flags);
        }
    }

    private static void onBeforeDidReceivedNotification(Object chatActivity, Object[] notifArgs) {
        if (Boolean.TRUE.equals(IN_FEED_RECONCILE.get())) return;
        FeedViewState<Object> state = getOrCreateFeedState(chatActivity);
        state.didRecDepth++;
        if (state.didRecDepth > 1) return;

        state.swappedForNotification = false;
        if (!state.isPrunedActive() || !couldMutateMessages(notifArgs)) {
            return;
        }

        List<Object> msgs = getChatMessagesList(chatActivity);
        if (msgs == null) return;
        state.swappedForNotification = ChatFeedPruner.prepareForTelegramMutation(msgs, state);
    }

    private static void onAfterDidReceivedNotification(Object chatActivity, Object[] notifArgs) {
        if (Boolean.TRUE.equals(IN_FEED_RECONCILE.get())) return;
        FeedViewState<Object> state;
        synchronized (LIVE_CHAT_ACTIVITIES) {
            state = LIVE_CHAT_ACTIVITIES.get(chatActivity);
        }
        if (state == null) return;

        if (state.didRecDepth > 0) {
            state.didRecDepth--;
        }
        if (state.didRecDepth > 0) return;

        boolean swapped = state.swappedForNotification;
        state.swappedForNotification = false;

        State st = MessageFilterConfig.getState();
        int account = resolveChatAccount(chatActivity);
        long dialogId = MessageFilterHooks.extractChatActivityDialogId(chatActivity);
        boolean filterHideActive = MessageFilterHooks.isRuntimeActive(st) && st.displayMode == MessageFilterConfig.MODE_HIDE;
        boolean localHideActive = dialogId != 0L
                ? LocalHiddenMessagesStore.hasHiddenInDialog(account, dialogId)
                : LocalHiddenMessagesStore.count() > 0;
        boolean hideActive = filterHideActive || localHideActive;
        int cfgVer = MessageFilterConfig.getVersion();
        int mode = st != null ? st.displayMode : MessageFilterConfig.MODE_COMPACT;
        int revEpoch = MessageFilterHooks.getRevealEpoch();
        int hiddenVer = LocalHiddenMessagesStore.getVersion();
        boolean rulesChanged = (state.lastConfigVersion != cfgVer)
                || (state.lastDisplayMode != mode)
                || (state.lastRevealEpoch != revEpoch)
                || (state.lastHiddenVersion != hiddenVer);

        // O(1) fast exit when MODE_HIDE is inactive and nothing is pruned or capped
        if (!hideActive && !state.isPrunedActive() && !state.cappedEndReached && !swapped) {
            state.lastConfigVersion = cfgVer;
            state.lastDisplayMode = mode;
            state.lastRevealEpoch = revEpoch;
            state.lastHiddenVersion = hiddenVer;
            recordExtensionRebindFlags(chatActivity, computeExtensionRebindFlags(st));
            return;
        }
        // O(1) fast exit for UI-only notifications that cannot mutate ChatActivity.messages
        if (!swapped && !rulesChanged && !couldMutateMessages(notifArgs)) {
            return;
        }

        reconcileChatFeed(chatActivity, state, false, swapped);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> getChatMessagesList(Object chatActivity) {
        if (chatActivity == null) return null;
        ensureChatFeedFields(chatActivity.getClass());
        Field fMsgs = cachedChatMessagesField;
        if (fMsgs == null) return null;
        try {
            Object obj = fMsgs.get(chatActivity);
            return obj instanceof List ? (List<Object>) obj : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void reconcileChatFeed(
            Object chatActivity, FeedViewState<Object> state, boolean force, boolean rawWasSwappedIn) {
        if (chatActivity == null || state == null || Boolean.TRUE.equals(IN_FEED_RECONCILE.get())) return;
        List<Object> msgs = getChatMessagesList(chatActivity);
        if (msgs == null) return;

        State st = MessageFilterConfig.getState();
        int account = resolveChatAccount(chatActivity);
        long dialogId = MessageFilterHooks.extractChatActivityDialogId(chatActivity);
        boolean filterHideActive = MessageFilterHooks.isRuntimeActive(st) && st.displayMode == MessageFilterConfig.MODE_HIDE;
        boolean localHideActive = dialogId != 0L
                ? LocalHiddenMessagesStore.hasHiddenInDialog(account, dialogId)
                : LocalHiddenMessagesStore.count() > 0;
        boolean hideActive = filterHideActive || localHideActive;
        int cfgVer = MessageFilterConfig.getVersion();
        int mode = st != null ? st.displayMode : MessageFilterConfig.MODE_COMPACT;
        int revEpoch = MessageFilterHooks.getRevealEpoch();
        int hiddenVer = LocalHiddenMessagesStore.getVersion();
        boolean rulesChanged = force
                || (state.lastConfigVersion != cfgVer)
                || (state.lastDisplayMode != mode)
                || (state.lastRevealEpoch != revEpoch)
                || (state.lastHiddenVersion != hiddenVer);

        int extFlags = computeExtensionRebindFlags(st);
        int prevExtFlags = getRecordedExtensionRebindFlags(chatActivity);
        boolean extNeedsRebind = force
                && (rulesChanged || extFlags != prevExtFlags)
                && (extFlags != 0 || prevExtFlags != 0);

        if (!hideActive && !state.isPrunedActive() && !state.cappedEndReached && !rawWasSwappedIn) {
            state.lastConfigVersion = cfgVer;
            state.lastDisplayMode = mode;
            state.lastRevealEpoch = revEpoch;
            state.lastHiddenVersion = hiddenVer;
            recordExtensionRebindFlags(chatActivity, extFlags);
            if (extNeedsRebind) {
                IN_FEED_RECONCILE.set(Boolean.TRUE);
                try {
                    syncChatAdapterIfActive(chatActivity, msgs);
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    IN_FEED_RECONCILE.remove();
                }
            }
            return;
        }

        IN_FEED_RECONCILE.set(Boolean.TRUE);
        try {
            TimeZone tz = TimeZone.getDefault();
            ChatFeedPruner.PruneResult result;
            boolean endReachedChanged = false;

            if (hideActive) {
                if (rulesChanged && state.cappedEndReached) {
                    if (setChatEndReached0(chatActivity, false)) {
                        endReachedChanged = true;
                    }
                    state.cappedEndReached = false;
                }

                // Ultra-fast path: notification didn't mutate msgs and rules didn't change
                if (rawWasSwappedIn && !rulesChanged
                        && ChatFeedPruner.restorePrunedViewIfRawUnchanged(msgs, state)) {
                    state.lastConfigVersion = cfgVer;
                    state.lastDisplayMode = mode;
                    state.lastRevealEpoch = revEpoch;
                    state.lastHiddenVersion = hiddenVer;
                    recordExtensionRebindFlags(chatActivity, extFlags);
                    return;
                }
                {
                    // Ensure msgs holds the complete unpruned list before building album sibling map
                    boolean hasFullRaw = rawWasSwappedIn;
                    if (!hasFullRaw && state.isPrunedActive()) {
                        hasFullRaw = ChatFeedPruner.prepareForTelegramMutation(msgs, state);
                    }

                    final IdentityHashMap<Object, MessageSnapshotExtractor.FeedItemMeta> metaCache =
                            new IdentityHashMap<>(msgs.size() + 8);
                    Map<Long, List<Object>> albumSiblings = buildAlbumSiblingMap(msgs, metaCache);
                    Map<Long, Boolean> albumDecisionCache = albumSiblings.isEmpty() ? null : new HashMap<>();

                    ChatFeedPruner.ItemInspector<Object> inspector = createFeedInspector(metaCache);
                    ChatFeedPruner.HidePredicate<Object> predicate = item ->
                            shouldHideFeedMessage(account, item, metaCache, albumSiblings, albumDecisionCache, filterHideActive);

                    result = ChatFeedPruner.applyHideView(
                            msgs, state, inspector, predicate, rulesChanged, hasFullRaw,
                            ChatFeedPruner.DEFAULT_MAX_EMPTY_PRUNE_PAGES, tz);

                    if (result.shouldCapEndReached && !state.cappedEndReached) {
                        if (setChatEndReached0(chatActivity, true)) {
                            state.cappedEndReached = true;
                            endReachedChanged = true;
                        }
                    }
                }
            } else {
                IdentityHashMap<Object, MessageSnapshotExtractor.FeedItemMeta> metaCache =
                        new IdentityHashMap<>(msgs.size() + 8);
                result = ChatFeedPruner.restoreFullView(
                        msgs, state, createFeedInspector(metaCache), rawWasSwappedIn);
                if (state.cappedEndReached) {
                    if (setChatEndReached0(chatActivity, false)) {
                        endReachedChanged = true;
                    }
                    state.cappedEndReached = false;
                }
            }

            state.lastConfigVersion = cfgVer;
            state.lastDisplayMode = mode;
            state.lastRevealEpoch = revEpoch;
            state.lastHiddenVersion = hiddenVer;
            recordExtensionRebindFlags(chatActivity, extFlags);

            if (result.needsAdapterSync || endReachedChanged || extNeedsRebind) {
                syncChatAdapterIfActive(chatActivity, msgs);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            IN_FEED_RECONCILE.remove();
        }
    }

    private static ChatFeedPruner.ItemInspector<Object> createFeedInspector(
            IdentityHashMap<Object, MessageSnapshotExtractor.FeedItemMeta> metaCache) {
        return new ChatFeedPruner.ItemInspector<Object>() {
            private MessageSnapshotExtractor.FeedItemMeta meta(Object item) {
                MessageSnapshotExtractor.FeedItemMeta m = metaCache.get(item);
                if (m == null) {
                    m = MessageSnapshotExtractor.extractFeedItemMeta(item);
                    metaCache.put(item, m);
                }
                return m;
            }

            @Override
            public ChatFeedPruner.ItemKind getKind(Object item) {
                return meta(item).kind;
            }

            @Override
            public int getMessageId(Object item) {
                return meta(item).messageId;
            }

            @Override
            public int getDateSeconds(Object item) {
                return meta(item).dateSeconds;
            }
        };
    }

    private static void syncChatAdapterIfActive(Object chatActivity, List<Object> msgs) {
        Field fAdap = cachedChatAdapterField;
        if (fAdap == null) return;
        Object adapter;
        try {
            adapter = fAdap.get(chatActivity);
        } catch (Throwable ignored) {
            return;
        }
        if (adapter == null) return;
        ensureChatAdapterMethods(adapter.getClass());
        // Skip notifyDataSetChanged while adapter is frozen (transition) or in Telegram's search filter
        Method mGetMsgs = cachedAdapterGetMessages;
        if (mGetMsgs != null) {
            try {
                Object activeList = mGetMsgs.invoke(adapter);
                if (activeList != null && activeList != msgs) {
                    return;
                }
            } catch (Throwable ignored) {}
        }
        invokeAdapterNotifyDataSetChanged(adapter);
    }

    private static Map<Long, List<Object>> buildAlbumSiblingMap(
            List<Object> fullMsgs,
            IdentityHashMap<Object, MessageSnapshotExtractor.FeedItemMeta> metaCache) {
        Map<Long, List<Object>> albums = Collections.emptyMap();
        for (int i = 0, n = fullMsgs.size(); i < n; i++) {
            Object item = fullMsgs.get(i);
            if (item == null) continue;
            MessageSnapshotExtractor.FeedItemMeta meta = MessageSnapshotExtractor.extractFeedItemMeta(item);
            metaCache.put(item, meta);
            if (meta.kind == ChatFeedPruner.ItemKind.REAL_MESSAGE && meta.groupedId != 0L) {
                if (albums.isEmpty()) albums = new HashMap<>();
                albums.computeIfAbsent(meta.groupedId, k -> new ArrayList<>(4)).add(item);
            }
        }
        return albums;
    }

    private static int resolveChatAccount(Object chatActivity) {
        int acc = MessagesStorage.resolveAccountFromController(chatActivity);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    private static boolean shouldHideFeedMessage(
            int account,
            Object rawMsgObj,
            IdentityHashMap<Object, MessageSnapshotExtractor.FeedItemMeta> metaCache,
            Map<Long, List<Object>> albumSiblings,
            Map<Long, Boolean> albumDecisionCache,
            boolean filterHideActive) {
        MessageSnapshotExtractor.FeedItemMeta meta = metaCache.get(rawMsgObj);
        if (meta == null) {
            meta = MessageSnapshotExtractor.extractFeedItemMeta(rawMsgObj);
            metaCache.put(rawMsgObj, meta);
        }
        long gid = meta.groupedId;
        if (gid != 0L && albumDecisionCache != null) {
            Boolean cached = albumDecisionCache.get(gid);
            if (cached != null) return cached;
        }

        List<Object> siblings = (gid != 0L) ? albumSiblings.get(gid) : null;
        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObjectWithSiblings(account, rawMsgObj, siblings);
        boolean hide = false;
        if (snap != null) {
            if (LocalHiddenMessagesStore.isHidden(account, snap.dialogId, snap.messageId)) {
                hide = true;
            } else if (filterHideActive && MessageFilterEngine.evaluateCachedForChatView(snap).isMatched()) {
                hide = !MessageFilterHooks.isMessageOrAlbumRevealed(snap, siblings);
            }
        }

        if (gid != 0L && albumDecisionCache != null) {
            albumDecisionCache.put(gid, hide);
        }
        return hide;
    }

    private static void ensureChatFeedFields(Class<?> chatCls) {
        if (chatFeedFieldsScanned || chatCls == null) return;
        chatFeedFieldsScanned = true;
        cachedChatMessagesField = findMappedInstanceField(chatCls, "ChatActivity", "messages", List.class);
        cachedChatAdapterField = findMappedInstanceField(chatCls, "ChatActivity", "chatAdapter", null);
        cachedChatEndReachedField = findMappedInstanceField(chatCls, "ChatActivity", "endReached", boolean[].class);
    }

    private static void ensureChatAdapterMethods(Class<?> adapterCls) {
        if (chatAdapterMethodsScanned || adapterCls == null) return;
        chatAdapterMethodsScanned = true;
        String getMsgsName = Obfuscate.getMethodName("ChatActivityAdapter", "getMessages");
        Method mGet = ReflectHelper.findMethodInHierarchy(adapterCls, getMsgsName);
        if (mGet == null && !"getMessages".equals(getMsgsName)) {
            mGet = ReflectHelper.findMethodInHierarchy(adapterCls, "getMessages");
        }
        if (mGet != null && !Modifier.isStatic(mGet.getModifiers()) && mGet.getParameterTypes().length == 0) {
            mGet.setAccessible(true);
            cachedAdapterGetMessages = mGet;
        }

        String ndscName = Obfuscate.getMethodName("ChatActivityAdapter", "notifyDataSetChangedBool");
        Method mNdsc = ReflectHelper.findMethodInHierarchy(adapterCls, ndscName, boolean.class);
        if (mNdsc == null && !"notifyDataSetChanged".equals(ndscName)) {
            mNdsc = ReflectHelper.findMethodInHierarchy(adapterCls, "notifyDataSetChanged", boolean.class);
        }
        if (mNdsc != null && !Modifier.isStatic(mNdsc.getModifiers())) {
            mNdsc.setAccessible(true);
            cachedAdapterNotifyChangedBool = mNdsc;
        }
    }

    private static Field findMappedInstanceField(
            Class<?> cls, String owner, String name, Class<?> assignableTo) {
        String mapped = Obfuscate.getFieldName(owner, name);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && !name.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, name);
        }
        if (f != null && !Modifier.isStatic(f.getModifiers())
                && (assignableTo == null || assignableTo.isAssignableFrom(f.getType()))) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static boolean setChatEndReached0(Object chatActivity, boolean value) {
        Field f = cachedChatEndReachedField;
        if (f == null || chatActivity == null) return false;
        try {
            Object arrObj = f.get(chatActivity);
            if (arrObj instanceof boolean[]) {
                boolean[] arr = (boolean[]) arrObj;
                if (arr.length > 0 && arr[0] != value) {
                    arr[0] = value;
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void invokeAdapterNotifyDataSetChanged(Object adapter) {
        Method m = cachedAdapterNotifyChangedBool;
        if (m == null || adapter == null) return;
        try {
            m.invoke(adapter, Boolean.FALSE);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
