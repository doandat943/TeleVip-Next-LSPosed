package com.magiii.televipnext.features.messages.deleted;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultMediaHooks;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.UpdateArrayPipeline;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;

public class ShowDeletedMessages {

    public static final int FLAG_DELETED = 1 << 31;
    public static final int OPTION_LOCAL_DELETE = 99989;
    public static final int OPTION_DELETED_INFO = 99990;

    private static final ConcurrentHashMap<ScopedMsgKey, Long> allowedScopedDeleteIds = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ScopedDialogKey, Long> allowedScopedDialogWipes = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> IN_NATIVE_REPLAY = new ThreadLocal<>();
    private static volatile Method hookedMarkMessagesAsDeletedMethod;
    private static volatile Field cachedFragmentArgsBundleField;
    private static volatile boolean fragmentArgsScanned;
    private static boolean hooksInstalled = false;

    private static final class ScopedMsgKey {
        final int account;
        final long scopeId;
        final int msgId;

        ScopedMsgKey(int account, long scopeId, int msgId) {
            this.account = account;
            this.scopeId = scopeId;
            this.msgId = msgId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ScopedMsgKey)) return false;
            ScopedMsgKey that = (ScopedMsgKey) o;
            return account == that.account && scopeId == that.scopeId && msgId == that.msgId;
        }

        @Override
        public int hashCode() {
            int h = account;
            h = 31 * h + Long.hashCode(scopeId);
            h = 31 * h + msgId;
            return h;
        }
    }

    private static final class ScopedDialogKey {
        final int account;
        final long dialogId;

        ScopedDialogKey(int account, long dialogId) {
            this.account = account;
            this.dialogId = dialogId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ScopedDialogKey)) return false;
            ScopedDialogKey that = (ScopedDialogKey) o;
            return account == that.account && dialogId == that.dialogId;
        }

        @Override
        public int hashCode() {
            return 31 * account + Long.hashCode(dialogId);
        }
    }

    private static long monotonicMs() {
        return System.nanoTime() / 1_000_000L;
    }

    private static <K> void pruneExpired(Map<K, Long> map, long now) {
        Iterator<Map.Entry<K, Long>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) {
                it.remove();
            }
        }
    }

    public static void allowLocalDeleteIds(int account, long scopeId, Collection<?> ids, long durationMs) {
        if (account < 0 || ids == null || ids.isEmpty() || durationMs <= 0L) return;
        long now = monotonicMs();
        long expiry = now + durationMs;
        if (allowedScopedDeleteIds.size() > 256) {
            pruneExpired(allowedScopedDeleteIds, now);
        }
        long normalizedScope = Math.abs(scopeId);
        for (Object item : ids) {
            if (item instanceof Integer) {
                int id = (Integer) item;
                if (id > 0) {
                    allowedScopedDeleteIds.merge(new ScopedMsgKey(account, normalizedScope, id), expiry, Math::max);
                }
            }
        }
    }

    public static void allowLocalDialogWipe(int account, long dialogId, long durationMs) {
        if (account < 0 || dialogId == 0L || durationMs <= 0L) return;
        long now = monotonicMs();
        long expiry = now + durationMs;
        if (allowedScopedDialogWipes.size() > 256) {
            pruneExpired(allowedScopedDialogWipes, now);
        }
        allowedScopedDialogWipes.merge(new ScopedDialogKey(account, dialogId), expiry, Math::max);
    }

    static boolean hasPositiveId(Collection<?> ids) {
        if (ids == null || ids.isEmpty()) return false;
        for (Object item : ids) {
            if (item instanceof Integer && (Integer) item > 0) {
                return true;
            }
        }
        return false;
    }

    static ArrayList<Integer> extractNonPositiveIds(List<?> rawIds) {
        ArrayList<Integer> out = new ArrayList<>();
        if (rawIds == null) return out;
        for (Object item : rawIds) {
            if (item instanceof Integer) {
                int id = (Integer) item;
                if (id <= 0) out.add(id);
            }
        }
        return out;
    }

    static boolean areAllIdsAllowed(int account, long scopeId, List<?> ids) {
        if (ids == null || ids.isEmpty()) return false;
        long now = monotonicMs();
        long normalizedScope = Math.abs(scopeId);
        boolean sawInt = false;
        for (Object item : ids) {
            if (!(item instanceof Integer)) continue;
            sawInt = true;
            int id = (Integer) item;
            // Local unsent, uploading, or failed messages always have id <= 0 and are never remote deletes.
            if (id <= 0) continue;
            if (account < 0) return false;
            Long exp = allowedScopedDeleteIds.get(new ScopedMsgKey(account, normalizedScope, id));
            if (exp == null || exp < now) return false;
        }
        return sawInt;
    }

    static boolean isDialogWipeAllowed(int account, long dialogId) {
        if (account < 0 || dialogId == 0L) return false;
        Long exp = allowedScopedDialogWipes.get(new ScopedDialogKey(account, dialogId));
        return exp != null && exp >= monotonicMs();
    }

    static boolean isNotificationDeleteAllowed(int account, LongSparseArray map) {
        if (account < 0 || map == null) return false;
        int size = map.size();
        if (size < 0) return false;
        if (size == 0) return true;
        for (int i = 0; i < size; i++) {
            long did = map.keyAt(i);
            if (did == 0L) return false;
            if (isDialogWipeAllowed(account, did)) continue;
            Object val = map.valueAt(i);
            if (!(val instanceof List<?>)) return false;
            List<?> ids = (List<?>) val;
            long channelScope = did < 0L ? Math.abs(did) : 0L;
            boolean allowed = areAllIdsAllowed(account, channelScope, ids)
                    || (did < 0L && areAllIdsAllowed(account, 0L, ids));
            if (!allowed) return false;
        }
        return true;
    }

    static void clearLocalDeleteAllowsForTests() {
        allowedScopedDeleteIds.clear();
        allowedScopedDialogWipes.clear();
    }

    static long[] resolveDeleteMessagesScopes(long dialogId, Boolean isChannel) {
        if (dialogId >= 0L) {
            return new long[]{0L};
        }
        long absId = -dialogId;
        if (Boolean.TRUE.equals(isChannel)) {
            return new long[]{absId};
        }
        if (Boolean.FALSE.equals(isChannel)) {
            return new long[]{0L};
        }
        return new long[]{0L, absId};
    }

    private static int resolveControllerAccountFromObj(Object controllerObj) {
        int acc = MessagesStorage.resolveAccountFromController(controllerObj);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    public static boolean isAnyScopeEnabled() {
        return ConfigManager.isShowDeletedAnyEnabled();
    }

    static long toStorageDeleteDialogId(long channelId) {
        return channelId > 0L ? -channelId : channelId;
    }

    static Object[] buildNativeReplayArgs(Class<?>[] paramTypes, long channelId, ArrayList<Integer> ids) {
        if (paramTypes == null || paramTypes.length < 6 || ids == null || ids.isEmpty()) {
            return null;
        }
        if (paramTypes[0] != long.class
                || !ArrayList.class.isAssignableFrom(paramTypes[1])
                || paramTypes[2] != boolean.class
                || paramTypes[3] != boolean.class
                || paramTypes[4] != int.class
                || paramTypes[5] != int.class) {
            return null;
        }
        long signedDialogId = toStorageDeleteDialogId(channelId);
        if (paramTypes.length == 6) {
            return new Object[]{signedDialogId, ids, Boolean.FALSE, Boolean.TRUE, 0, 0};
        }
        if (paramTypes.length == 7 && ArrayList.class.isAssignableFrom(paramTypes[6])) {
            return new Object[]{signedDialogId, ids, Boolean.FALSE, Boolean.TRUE, 0, 0, null};
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static boolean replayNativeUpdateDialogsWithDeletedMessages(
            MessagesStorage ms,
            long dialogId,
            long channelId,
            ArrayList<Integer> ids,
            ArrayList<Long> affectedDialogs) {
        if (ms == null || ids == null || ids.isEmpty()) return false;
        Object msObj = ms.getMessagesStorageObject();
        if (msObj == null) return false;

        Method target = null;
        boolean reorderedArgs = false;
        String mappedName = Obfuscate.getMethodName("MessagesStorage", "updateDialogsWithDeletedMessages");
        for (Method m : msObj.getClass().getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            String name = m.getName();
            if (!"updateDialogsWithDeletedMessages".equals(name)
                    && (mappedName == null || !mappedName.equals(name))) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length != 4) continue;
            boolean standardOrder = pt[0] == long.class
                    && pt[1] == long.class
                    && ArrayList.class.isAssignableFrom(pt[2])
                    && ArrayList.class.isAssignableFrom(pt[3]);
            boolean telegraphOrder = pt[0] == long.class
                    && ArrayList.class.isAssignableFrom(pt[1])
                    && ArrayList.class.isAssignableFrom(pt[2])
                    && pt[3] == long.class;
            if (standardOrder || telegraphOrder) {
                target = m;
                reorderedArgs = telegraphOrder;
                if (mappedName != null && mappedName.equals(name)) break;
            }
        }
        if (target == null) return false;

        long posChannelId = channelId < 0L ? -channelId : channelId;
        long signedDialogId = (dialogId > 0L && posChannelId > 0L) ? -posChannelId : dialogId;
        ArrayList<Long> effAffected = affectedDialogs;
        if (effAffected == null && signedDialogId != 0L) {
            effAffected = new ArrayList<>(1);
            effAffected.add(signedDialogId);
        }

        Boolean prev = IN_NATIVE_REPLAY.get();
        IN_NATIVE_REPLAY.set(Boolean.TRUE);
        try {
            target.setAccessible(true);
            if (reorderedArgs) {
                target.invoke(msObj, signedDialogId, ids, effAffected, posChannelId);
            } else {
                target.invoke(msObj, signedDialogId, posChannelId, ids, effAffected);
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            if (Boolean.TRUE.equals(prev)) {
                IN_NATIVE_REPLAY.set(Boolean.TRUE);
            } else {
                IN_NATIVE_REPLAY.remove();
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static boolean replayNativeMarkMessagesAsDeleted(MessagesStorage ms, long channelId, ArrayList<Integer> ids) {
        if (ms == null || ids == null || ids.isEmpty()) return false;
        Object msObj = ms.getMessagesStorageObject();
        if (msObj == null) return false;

        Method target = hookedMarkMessagesAsDeletedMethod;
        Object[] args = target != null ? buildNativeReplayArgs(target.getParameterTypes(), channelId, ids) : null;
        if (args == null) {
            String mappedName = Obfuscate.getMethodName("MessagesStorage", "markMessagesAsDeleted");
            for (Method m : msObj.getClass().getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                String name = m.getName();
                if (!"markMessagesAsDeleted".equals(name)
                        && (mappedName == null || !mappedName.equals(name))) {
                    continue;
                }
                Object[] candidate = buildNativeReplayArgs(m.getParameterTypes(), channelId, ids);
                if (candidate != null) {
                    target = m;
                    args = candidate;
                    break;
                }
            }
        }
        if (target == null || args == null) return false;

        long posChannelId = channelId < 0L ? -channelId : channelId;
        long signedDialogId = toStorageDeleteDialogId(channelId);
        allowLocalDeleteIds(ms.getCurrentAccount(), posChannelId, ids, 5000L);
        Boolean prev = IN_NATIVE_REPLAY.get();
        IN_NATIVE_REPLAY.set(Boolean.TRUE);
        Object ret;
        try {
            target.setAccessible(true);
            ret = target.invoke(msObj, args);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            if (Boolean.TRUE.equals(prev)) {
                IN_NATIVE_REPLAY.set(Boolean.TRUE);
            } else {
                IN_NATIVE_REPLAY.remove();
            }
        }
        ArrayList<Long> affected = (ret instanceof ArrayList) ? (ArrayList<Long>) ret : null;
        replayNativeUpdateDialogsWithDeletedMessages(ms, signedDialogId, posChannelId, ids, affected);
        return true;
    }

    static boolean shouldSkipStorageDeleteMode(int mode) {
        // Only intercept real message deletions (mode 0); skip scheduled=1, quick replies=5, welcome=9, etc.
        return mode != 0;
    }

    static long classifyStorageDialogId(MessagesController mc, long rawDialogOrChannelId) {
        if (rawDialogOrChannelId == 0L) return 0L;
        if (rawDialogOrChannelId < 0L) return rawDialogOrChannelId;
        if (mc != null) {
            try {
                if (mc.getChat(rawDialogOrChannelId) != null) {
                    return -rawDialogOrChannelId;
                }
                if (mc.getUser(rawDialogOrChannelId) != null) {
                    return rawDialogOrChannelId;
                }
            } catch (Throwable ignored) {}
        }
        return -rawDialogOrChannelId;
    }

    static boolean isSendQueueInternalCleanup(Object[] args) {
        // Telegram 13.4 DEX: only SendMessagesHelper calls markMessagesAsDeleted with (useQueue=false, updateDialogs=false);
        // remote delete updates pass updateDialogs=true.
        return args != null
                && args.length >= 4
                && Boolean.FALSE.equals(args[2])
                && Boolean.FALSE.equals(args[3]);
    }

    public static boolean isOutgoingFlags(int flags) {
        return (flags & 2) != 0;
    }

    static boolean isRemoteDialogWipeMode(int isOnlyHistory) {
        return isOnlyHistory == 2;
    }

    static boolean isLocalDialogWipeMode(int isOnlyHistory) {
        return isOnlyHistory == 0 || isOnlyHistory == 1;
    }

    static boolean shouldKeepChannelFlags(boolean broadcast, boolean megagroup, boolean groupsOn, boolean channelsOn) {
        if (groupsOn == channelsOn) return channelsOn;
        return (broadcast && !megagroup) ? channelsOn : groupsOn;
    }

    static boolean shouldKeepNonChannelFlag(Boolean isPrivate, boolean privOn, boolean grpOn) {
        if (!privOn && !grpOn) return false;
        if (isPrivate != null) return isPrivate ? privOn : grpOn;
        return true;
    }

    public static boolean shouldKeepNonChannelUid(long uid, boolean allowPrivate, boolean allowGroups) {
        if (uid > 0L) return allowPrivate;
        if (uid < 0L) return allowGroups;
        return allowPrivate || allowGroups;
    }

    static ArrayList<Integer> extractPositiveIds(List<?> rawIds) {
        ArrayList<Integer> out = new ArrayList<>();
        if (rawIds == null) return out;
        for (Object item : rawIds) {
            if (item instanceof Integer) {
                int id = (Integer) item;
                if (id > 0) out.add(id);
            }
        }
        return out;
    }

    private static boolean isPrivateScopeEnabled() {
        return ConfigManager.showDeletedPrivate != null && ConfigManager.showDeletedPrivate.isEnable();
    }

    private static boolean isGroupsScopeEnabled() {
        return ConfigManager.showDeletedGroups != null && ConfigManager.showDeletedGroups.isEnable();
    }

    private static boolean isChannelsScopeEnabled() {
        return ConfigManager.showDeletedChannels != null && ConfigManager.showDeletedChannels.isEnable();
    }

    private static boolean shouldKeepDialogByScope(MessagesController mc, long dialogId) {
        DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
        if (dialogId == 0L || !cfg.canDialogEverBeProtected(dialogId)) {
            return false;
        }
        if (cfg.isAllowlistMode()) {
            return true;
        }
        if (dialogId > 0L) {
            return isPrivateScopeEnabled();
        }
        return shouldKeepChannelUpdate(mc, -dialogId);
    }

    private static boolean shouldKeepChannelUpdate(MessagesController mc, long channelId) {
        DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
        if (!cfg.canDialogEverBeProtected(-channelId)) {
            return false;
        }
        if (cfg.isAllowlistMode()) {
            return true;
        }
        boolean groupsOn = isGroupsScopeEnabled();
        boolean channelsOn = isChannelsScopeEnabled();
        if (groupsOn == channelsOn) return channelsOn;

        try {
            Object chat = mc != null ? mc.getChat(channelId) : null;
            if (chat != null) {
                boolean broadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast");
                boolean megagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup");
                return shouldKeepChannelFlags(broadcast, megagroup, groupsOn, channelsOn);
            }
        } catch (Throwable ignored) {}
        return channelsOn || groupsOn;
    }

    private static void markInMemoryChannelMessages(MessagesController mc, long channelId, List<Integer> msgIds) {
        if (mc == null || msgIds == null || msgIds.isEmpty()) return;
        try {
            LongSparseArray dialogMessage = mc.getDialogMessage();
            ArrayList<Object> dialogMessages = dialogMessage != null ? dialogMessage.get(-channelId) : null;
            if (dialogMessages != null) {
                for (final Object msgObj : dialogMessages) {
                    TLRPC.Message owner = new MessageObject(msgObj).getMessageOwner();
                    if (owner != null && msgIds.contains(owner.getId())) {
                        owner.setFlags(owner.getFlags() | FLAG_DELETED);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean areAllNonChannelIdsDisallowed(MessagesController mc, List<?> rawIds, boolean privOn, boolean grpOn) {
        if (rawIds == null || rawIds.isEmpty()) return false;
        if (!privOn && !grpOn) return true;
        if (privOn == grpOn) return false;
        boolean sawId = false;
        for (Object item : rawIds) {
            if (!(item instanceof Integer)) continue;
            int id = (Integer) item;
            if (id <= 0) continue;
            sawId = true;
            Boolean isPrivate = classifyNonChannelMessage(mc, id);
            if (isPrivate == null) return false;
            if (isPrivate ? privOn : grpOn) return false;
        }
        return sawId;
    }

    private static Boolean classifyNonChannelMessage(MessagesController mc, int msgId) {
        try {
            SparseArray<Object> dialogMessages = mc != null ? mc.getDialogMessagesByIds() : null;
            Object msgObj = dialogMessages != null ? dialogMessages.get(msgId) : null;
            if (msgObj == null) return null;
            MessageObject mo = new MessageObject(msgObj);
            TLRPC.Message owner = mo.getMessageOwner();
            if (owner == null || owner.get_Message() == null) return null;
            long did = resolveDialogId(mo, owner.get_Message());
            if (did > 0L) return Boolean.TRUE;
            if (did < 0L) return Boolean.FALSE;
            Object peer = MappedReflect.getObject(owner.get_Message(), "TLRPC$Message", "peer_id");
            if (peer != null) {
                long chatId = MappedReflect.getLong(peer, "TLRPC$Peer", "chat_id");
                if (chatId != 0L) return Boolean.FALSE; // basic group
                long userId = MappedReflect.getLong(peer, "TLRPC$Peer", "user_id");
                if (userId != 0L) return Boolean.TRUE;  // private chat
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean processDeletedMessage(MessagesController messagesController, Object item, boolean updateDeleteChannelMessages, boolean updateDeleteMessages) {
        DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
        if (updateDeleteChannelMessages) {
            TLRPC.TL_updateDeleteChannelMessages channelMessages = new TLRPC.TL_updateDeleteChannelMessages(item);
            long channelId = channelMessages.getChannelID();
            ArrayList<Integer> ids = channelMessages.getMessages();
            int account = resolveControllerAccountFromObj(messagesController.getMessagesControllerObject());
            if (isDialogWipeAllowed(account, -channelId)
                    || (ids != null && areAllIdsAllowed(account, channelId, ids))) {
                return false;
            }
            if (!shouldKeepChannelUpdate(messagesController, channelId)) {
                allowLocalDeleteIds(account, channelId, ids, 3000L);
                return false;
            }

            MessagesStorage ms = messagesController.getMessagesStorage();
            account = ms != null ? ms.getCurrentAccount() : account;
            boolean hasTopicRules = cfg.hasTopicRulesForDialog(-channelId);
            if (!cfg.ignoreBots && !cfg.ignoreOwnMessages && !hasTopicRules) {
                long nowMs = System.currentTimeMillis();
                if (ids != null) {
                    for (Integer id : ids) {
                        if (id != null && id > 0) {
                            VaultDatabase.putTimestampCache(account, -channelId, id, nowMs, true);
                        }
                    }
                }
                markInMemoryChannelMessages(messagesController, channelId, ids);
                if (ids != null && !ids.isEmpty()) {
                    MessageTimeModifier.refreshVisibleDeletedMessages(account, -channelId, ids);
                }
            }
            DeletedMessageStorage.markMessagesDeleted(ms, -channelId, ids);
            return true;
        }

        if (updateDeleteMessages) {
            boolean allowlist = cfg.isAllowlistMode();
            boolean privOn = allowlist || isPrivateScopeEnabled();
            boolean grpOn = allowlist || isGroupsScopeEnabled();
            ArrayList<Integer> messages = new TLRPC.TL_updateDeleteMessages(item).getMessages();
            if ((!privOn && !grpOn) || (allowlist && cfg.allowedTargets.isEmpty())) {
                allowLocalDeleteIds(resolveControllerAccountFromObj(messagesController.getMessagesControllerObject()), 0L, messages, 3000L);
                return false;
            }

            if (messages == null || messages.isEmpty()) return true;

            MessagesStorage ms = messagesController.getMessagesStorage();
            int account = ms != null ? ms.getCurrentAccount() : UserConfig.getSelectedAccount();
            SparseArray<Object> dialogMessages = messagesController.getDialogMessagesByIds();
            ArrayList<Integer> keepIds = new ArrayList<>();
            ArrayList<Integer> passIds = new ArrayList<>();
            ArrayList<Integer> immediateRefreshIds = new ArrayList<>();
            long nowMs = System.currentTimeMillis();
            boolean optimisticAllowed = !cfg.ignoreBots && !cfg.ignoreOwnMessages && !allowlist;

            for (int id : messages) {
                if (areAllIdsAllowed(account, 0L, Collections.singletonList(id))) {
                    passIds.add(id);
                    continue;
                }
                Boolean isPrivate = classifyNonChannelMessage(messagesController, id);
                boolean keep = allowlist || shouldKeepNonChannelFlag(isPrivate, privOn, grpOn);
                Object msgObj = dialogMessages != null ? dialogMessages.get(id) : null;
                long inMemDialogId = 0L;
                boolean verifiedInMem = false;
                if (keep && msgObj != null) {
                    try {
                        MessageObject mo = new MessageObject(msgObj);
                        TLRPC.Message owner = mo.getMessageOwner();
                        if (owner != null && owner.get_Message() != null) {
                            inMemDialogId = resolveDialogId(mo, owner.get_Message());
                            if (inMemDialogId != 0L && !cfg.isTargetProtected(inMemDialogId, 0L)) {
                                keep = false;
                            } else if (cfg.ignoreOwnMessages && isOutgoingFlags(owner.getFlags())) {
                                keep = false;
                            } else if (cfg.ignoreBots && isInMemoryMessageFromBot(messagesController, inMemDialogId, owner.get_Message())) {
                                keep = false;
                            } else {
                                verifiedInMem = true;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                if (keep) {
                    keepIds.add(id);
                    if (optimisticAllowed || verifiedInMem) {
                        VaultDatabase.putTimestampCache(account, inMemDialogId, id, nowMs, false);
                        if (msgObj != null) {
                            TLRPC.Message owner = new MessageObject(msgObj).getMessageOwner();
                            if (owner != null) {
                                owner.setFlags(owner.getFlags() | FLAG_DELETED);
                            }
                        }
                        immediateRefreshIds.add(id);
                    }
                } else {
                    passIds.add(id);
                }
            }

            if (!keepIds.isEmpty()) {
                if (!immediateRefreshIds.isEmpty()) {
                    MessageTimeModifier.refreshVisibleDeletedMessages(account, 0L, immediateRefreshIds);
                }
                DeletedMessageStorage.markMessagesDeleted(ms, 0, keepIds, privOn, grpOn);
            }
            if (passIds.isEmpty()) {
                return true;
            }
            allowLocalDeleteIds(account, 0L, passIds, 3000L);
            messages.clear();
            messages.addAll(passIds);
            return false;
        }
        return false;
    }

    private static boolean isInMemoryMessageFromBot(MessagesController mc, long dialogId, Object rawMsg) {
        if (mc == null || rawMsg == null) return false;
        try {
            if (MappedReflect.getLong(rawMsg, "TLRPC$Message", "via_bot_id") != 0L) return true;
            long senderId = resolveSenderId(rawMsg, dialogId);
            if (senderId <= 0L) return false;
            Object user = mc.getUser(senderId);
            return user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void initProcessUpdateArray() {
        UpdateArrayPipeline.registerBefore("show_deleted_messages", UpdateArrayPipeline.PRIORITY_SHOW_DELETED, ctx -> {
            if (!isAnyScopeEnabled()) return;
            try {
                ArrayList<Object> updates = ctx.getUpdates();
                if (updates == null || updates.isEmpty()) {
                    return;
                }
                MessagesController messagesController = null;
                ArrayList<Object> result = null;

                for (int i = 0, n = updates.size(); i < n; i++) {
                    Object update = updates.get(i);
                    boolean drop = false;
                    if (update != null) {
                        boolean updateDeleteChannelMessages = ClassLoad.isTlInstance(
                                update, ClassNames.TL_UPDATE_DELETE_CHANNEL_MESSAGES, "TL_updateDeleteChannelMessages");
                        boolean updateDeleteMessages = !updateDeleteChannelMessages && ClassLoad.isTlInstance(
                                update, ClassNames.TL_UPDATE_DELETE_MESSAGES, "TL_updateDeleteMessages");

                        if (updateDeleteChannelMessages || updateDeleteMessages) {
                            if (messagesController == null) {
                                messagesController = new MessagesController(ctx.messagesController);
                            }
                            if (processDeletedMessage(messagesController, update,
                                    updateDeleteChannelMessages, updateDeleteMessages)) {
                                drop = true;
                            }
                        }
                    }

                    if (drop) {
                        if (result == null) {
                            result = new ArrayList<>(n);
                            for (int j = 0; j < i; j++) {
                                result.add(updates.get(j));
                            }
                        }
                    } else if (result != null) {
                        result.add(update);
                    }
                }

                if (result != null) {
                    ctx.setUpdates(result);
                }
            } catch (Throwable e) {
                Logger.e(e);
            }
        });
    }

    public static void init() {
        initMenuHooks();
        if (!MessageTimeModifier.loaded) {
            MessageTimeModifier.init();
        }
        VaultMediaHooks.init();
        VaultDatabase.warmCacheAsync();
        DeletedMessageStorage.scheduleStartupVaultTtlPruneIfNeeded();
        if (hooksInstalled) return;
        hooksInstalled = true;

        try {
            Class<?> msClass = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE);
            if (msClass != null) {
                XposedCompat.hookAllMethods(
                        msClass,
                        Obfuscate.getMethodName("MessagesStorage", "markMessagesAsDeleted"),
                        new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (Boolean.TRUE.equals(IN_NATIVE_REPLAY.get())) return;
                                if (!isAnyScopeEnabled()) return;
                                if (param.args == null || param.args.length < 5
                                        || !(param.args[0] instanceof Long)
                                        || !(param.args[1] instanceof ArrayList)) {
                                    return;
                                }
                                if (param.method instanceof Method) {
                                    hookedMarkMessagesAsDeletedMethod = (Method) param.method;
                                }
                                ArrayList<?> ids = (ArrayList<?>) param.args[1];
                                if (ids.isEmpty()) return;
                                ArrayList<Integer> intIds = extractPositiveIds(ids);
                                if (intIds.isEmpty()) return;
                                int mode = (param.args[4] instanceof Integer) ? (Integer) param.args[4] : 0;
                                if (shouldSkipStorageDeleteMode(mode)) return;

                                if (isSendQueueInternalCleanup(param.args)) {
                                    return;
                                }

                                MessagesStorage ms = new MessagesStorage(param.thisObject);
                                int account = ms.getCurrentAccount();
                                MessagesController mc = MessagesController.getInstance(account);
                                long channelIdOrZero = (Long) param.args[0];

                                if (channelIdOrZero != 0L) {
                                    long classifiedDialogId = classifyStorageDialogId(mc, channelIdOrZero);
                                    if (classifiedDialogId < 0L) {
                                        long channelId = -classifiedDialogId;
                                        if (isDialogWipeAllowed(account, -channelId)
                                                || areAllIdsAllowed(account, channelId, intIds)
                                                || areAllIdsAllowed(account, 0L, intIds)) {
                                            return;
                                        }
                                        if (!shouldKeepChannelUpdate(mc, channelId)) {
                                            return;
                                        }
                                        DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
                                        blockStorageDeleteKeepingLocalIds(param, ids);
                                        if (!cfg.ignoreBots && !cfg.ignoreOwnMessages) {
                                            markInMemoryChannelMessages(mc, channelId, intIds);
                                        }
                                        DeletedMessageStorage.markMessagesDeleted(ms, -channelId, intIds);
                                    } else {
                                        if (isDialogWipeAllowed(account, classifiedDialogId)
                                                || (classifiedDialogId > 0L && isDialogWipeAllowed(account, -classifiedDialogId))
                                                || areAllIdsAllowed(account, 0L, intIds)) {
                                            return;
                                        }
                                        if (!shouldKeepDialogByScope(mc, classifiedDialogId)) {
                                            return;
                                        }
                                        blockStorageDeleteKeepingLocalIds(param, ids);
                                        DeletedMessageStorage.markMessagesDeleted(ms, classifiedDialogId, intIds);
                                    }
                                    return;
                                }

                                if (areAllIdsAllowed(account, 0L, intIds)) {
                                    return;
                                }
                                boolean privOn = isPrivateScopeEnabled();
                                boolean grpOn = isGroupsScopeEnabled();
                                if (!privOn && !grpOn) {
                                    return;
                                }
                                blockStorageDeleteKeepingLocalIds(param, ids);
                                DeletedMessageStorage.markMessagesDeleted(ms, 0L, intIds, privOn, grpOn);
                            }
                        }
                );
                hookMarkMessagesAsDeletedMaxId(msClass);
            }

            Class<?> longSparseCls = ClassLoad.getClass(ClassNames.LONG_SPARES_ARRAY);
            if (longSparseCls != null) {
                HMethod.hookMethod(
                        ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER),
                        Obfuscate.getMethodName("NotificationsController", "removeDeletedMessagesFromNotifications"),
                        longSparseCls, boolean.class,
                        new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (!isAnyScopeEnabled()) return;
                                Object mapObj = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                                if (mapObj == null) {
                                    param.setResult(null);
                                    return;
                                }
                                int account = resolveControllerAccountFromObj(param.thisObject);
                                if (isNotificationDeleteAllowed(account, new LongSparseArray(mapObj))) {
                                    return;
                                }
                                param.setResult(null);
                            }
                        });
            }

            Class<?> mcClass = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
            if (mcClass != null) {
                XposedCompat.hookAllMethods(
                        mcClass,
                        Obfuscate.getMethodName("MessagesController", "deleteMessages"),
                        new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (!isAnyScopeEnabled()) return;
                                if (param.args == null || param.args.length < 6 || !(param.args[0] instanceof ArrayList)) {
                                    return;
                                }
                                ArrayList<?> ids = (ArrayList<?>) param.args[0];
                                if (ids.isEmpty()) return;
                                int account = resolveControllerAccountFromObj(param.thisObject);
                                long dialogId = (param.args[3] instanceof Long) ? (Long) param.args[3] : 0L;
                                Boolean isChannel = null;
                                if (dialogId < 0L) {
                                    try {
                                        MessagesController mc = new MessagesController(param.thisObject);
                                        Object chat = mc.getChat(-dialogId);
                                        if (chat != null) {
                                            isChannel = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast")
                                                    || MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup");
                                        }
                                    } catch (Throwable ignored) {}
                                }
                                for (long scope : resolveDeleteMessagesScopes(dialogId, isChannel)) {
                                    allowLocalDeleteIds(account, scope, ids, 5000L);
                                }
                            }
                        }
                );
                hookDeleteDialog7(mcClass);
            }

            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER);
            String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
            Method postMethod = null;
            if (ncCls != null && postName != null) {
                postMethod = ReflectHelper.findMethodExactIfExists(ncCls, postName, int.class, Object[].class);
                if (postMethod == null) {
                    postMethod = ReflectHelper.findMethodExactIfExists(ncCls, postName, Object[].class, int.class);
                }
            }
            final boolean isReversedPostArgs;
            if (postMethod != null) {
                Class<?>[] pt = postMethod.getParameterTypes();
                isReversedPostArgs = pt.length >= 2 && pt[0] == Object[].class && pt[1] == int.class;
            } else {
                isReversedPostArgs = false;
            }
            BaseMethodHook postHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isAnyScopeEnabled() || param.args == null || param.args.length == 0) return;
                    final int id;
                    final Object rawArgs;
                    if (isReversedPostArgs && param.args.length >= 2 && param.args[1] instanceof Integer) {
                        id = (Integer) param.args[1];
                        rawArgs = param.args[0];
                    } else if (param.args[0] instanceof Integer) {
                        id = (Integer) param.args[0];
                        rawArgs = param.args.length > 1 ? param.args[1] : null;
                    } else if (param.args.length >= 2 && param.args[1] instanceof Integer) {
                        id = (Integer) param.args[1];
                        rawArgs = param.args[0];
                    } else {
                        return;
                    }
                    if (id == NotificationCenter.getMessagesDeleted()) {
                        Object[] notifArgs = (rawArgs instanceof Object[]) ? (Object[]) rawArgs : null;
                        ArrayList<?> rawIds = (notifArgs != null && notifArgs.length >= 1
                                && notifArgs[0] instanceof ArrayList)
                                ? (ArrayList<?>) notifArgs[0] : null;
                        if (rawIds != null && !rawIds.isEmpty() && !hasPositiveId(rawIds)) {
                            return;
                        }
                        int account = NotificationCenter.resolveAccount(param.thisObject);
                        long scopeChannelId = (notifArgs != null && notifArgs.length >= 2 && notifArgs[1] instanceof Long)
                                ? (Long) notifArgs[1] : 0L;
                        if (rawIds != null && areAllIdsAllowed(account, scopeChannelId, rawIds)) {
                            return;
                        }
                        if (scopeChannelId != 0L && isDialogWipeAllowed(account, -Math.abs(scopeChannelId))) {
                            return;
                        }
                        MessagesController mc = MessagesController.getInstance(account);
                        if (notifArgs != null && notifArgs.length >= 2 && notifArgs[1] instanceof Long) {
                            long channelId = (Long) notifArgs[1];
                            if (channelId != 0L) {
                                if (!shouldKeepChannelUpdate(mc, Math.abs(channelId))) {
                                    return;
                                }
                            } else {
                                boolean privOn = isPrivateScopeEnabled();
                                boolean grpOn = isGroupsScopeEnabled();
                                if (!privOn && !grpOn) {
                                    return;
                                }
                                if (rawIds != null
                                        && areAllNonChannelIdsDisallowed(mc, rawIds, privOn, grpOn)) {
                                    return;
                                }
                            }
                        }
                        ArrayList<Integer> localOnlyIds = extractNonPositiveIds(rawIds);
                        if (!localOnlyIds.isEmpty()) {
                            notifArgs[0] = localOnlyIds;
                            return;
                        }
                        param.setResult(null);
                    }
                }
            };
            if (postMethod != null) {
                HMethod.hookMethod(postMethod, postHook);
            } else {
                HMethod.hookMethod(ncCls, postName, int.class, Object[].class, postHook);
            }

            ShowDeletedMessages.initProcessUpdateArray();
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    /**
     * Initializes modifier and Vault caches required by deleted message actions.
     */
    public static void initMenuHooks() {
        if (!MessageTimeModifier.loaded) {
            MessageTimeModifier.init();
        }
        VaultDatabase.warmCacheAsync();
    }

    public static boolean isVaultMenuAvailable() {
        return isAnyScopeEnabled()
                || (ConfigManager.editHistory != null && ConfigManager.editHistory.isEnable());
    }

    public static boolean isDeletedMessage(Object rawMsgObj) {
        if (rawMsgObj == null) return false;
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        return message != null && message.get_Message() != null
                && (message.getFlags() & FLAG_DELETED) != 0 && message.getId() > 0;
    }

    public static void openDeletedInfoForMessage(Object rawMsgObj, int account) {
        if (rawMsgObj == null) return;
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        if (message == null || message.get_Message() == null || message.getId() <= 0) return;
        long dialogId = resolveDialogId(messageObject, message.get_Message());
        long channelId = resolveChannelId(message.get_Message());
        long senderId = resolveSenderId(message.get_Message(), dialogId);
        String text = message.getMessage() != null ? message.getMessage() : "";
        String media = DeletedMessageStorage.describeMessageMedia(message.get_Message());
        long sentAtSec = message.getDate();

        Context ctx = Utils.getCurrentActivity();
        if (ctx == null) ctx = HostApplicationContext.getApplicationContext();
        if (ctx != null) {
            DeletedMessageDetailsSheet.show(
                    ctx, account, dialogId, channelId, message.getId(),
                    senderId, text, media, sentAtSec);
        }
    }

    public static void deleteMessageLocally(Object rawMsgObj, int account) {
        if (rawMsgObj == null) return;
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        if (message == null || message.get_Message() == null || message.getId() <= 0) return;
        long dialogId = resolveDialogId(messageObject, message.get_Message());
        long channelId = resolveChannelId(message.get_Message());
        DeletedMessageStorage.deleteLocalMessage(
                MessagesStorage.getInstance(account), dialogId, channelId, message.getId(), null);
    }

    public static void openVaultForChat(Object chatFrag) {
        if (chatFrag == null) return;
        long dialogId = extractChatActivityDialogId(chatFrag);
        int account = UserConfig.getSelectedAccount();
        String title = dialogId != 0L ? DeletedMessageStorage.resolvePeerTitleForAccount(account, dialogId) : "";
        Activity act = Utils.getCurrentActivity();
        if (act != null && !act.isFinishing()) {
            VaultSheet.showForChat(act, dialogId, title, chatFrag);
        }
    }

    private static void hookDeleteDialog7(Class<?> mcClass) {
        if (mcClass == null) return;
        String mapped = Obfuscate.getMethodName("MessagesController", "deleteDialog7");
        Method target = findDeleteDialog7Method(mcClass, mapped);
        if (target == null && !"deleteDialog".equals(mapped)) {
            target = findDeleteDialog7Method(mcClass, "deleteDialog");
        }
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isAnyScopeEnabled()) return;
                if (param.args == null || param.args.length < 3
                        || !(param.args[0] instanceof Long)
                        || !(param.args[1] instanceof Integer)
                        || !(param.args[2] instanceof Integer)) {
                    return;
                }
                long dialogId = (Long) param.args[0];
                int isOnlyHistory = (Integer) param.args[1];
                int maxId = (Integer) param.args[2];

                int account = resolveControllerAccountFromObj(param.thisObject);
                if (isLocalDialogWipeMode(isOnlyHistory)) {
                    allowLocalDialogWipe(account, dialogId, 4000L);
                    return;
                }
                if (!isRemoteDialogWipeMode(isOnlyHistory)) {
                    return;
                }
                if (!isAnyScopeEnabled() || isDialogWipeAllowed(account, dialogId)) {
                    return;
                }
                MessagesController mc = new MessagesController(param.thisObject);
                if (!shouldKeepDialogByScope(mc, dialogId)) {
                    allowLocalDialogWipe(account, dialogId, 3000L);
                    return;
                }
                param.setResult(null);
                DeletedMessageStorage.markDialogMessagesDeletedUpTo(mc.getMessagesStorage(), dialogId, maxId);
            }
        });
    }

    private static Method findDeleteDialog7Method(Class<?> mcClass, String methodName) {
        if (mcClass == null || methodName == null || methodName.isEmpty()) return null;
        for (Method m : mcClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !methodName.equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 7
                    && pt[0] == long.class
                    && pt[1] == int.class
                    && pt[2] == int.class
                    && pt[3] == int.class
                    && pt[4] == boolean.class
                    && !pt[5].isPrimitive()
                    && pt[6] == long.class) {
                return m;
            }
        }
        return null;
    }

    private static void blockStorageDeleteKeepingLocalIds(BaseMethodHook.MethodHookParam param, List<?> rawIds) {
        ArrayList<Integer> localOnlyIds = extractNonPositiveIds(rawIds);
        if (!localOnlyIds.isEmpty() && param.args != null && param.args.length > 1) {
            param.args[1] = localOnlyIds;
            return;
        }
        setBlockedStorageDeleteResult(param);
    }

    private static void setBlockedStorageDeleteResult(BaseMethodHook.MethodHookParam param) {
        if (param.method instanceof Method
                && ((Method) param.method).getReturnType() != void.class
                && ArrayList.class.isAssignableFrom(((Method) param.method).getReturnType())) {
            param.setResult(new ArrayList<>());
        } else {
            param.setResult(null);
        }
    }

    private static void hookMarkMessagesAsDeletedMaxId(Class<?> msClass) {
        if (msClass == null) return;
        String mapped = Obfuscate.getMethodName("MessagesStorage", "markMessagesAsDeletedMaxId");
        Method target = ReflectHelper.findMethodExactIfExists(
                msClass, mapped, long.class, int.class, boolean.class, boolean.class);
        if (target == null && !"markMessagesAsDeleted".equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(
                    msClass, "markMessagesAsDeleted", long.class, int.class, boolean.class, boolean.class);
        }
        if (target == null) return;

        final boolean returnsVoid = target.getReturnType() == void.class;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isAnyScopeEnabled()) return;
                if (param.args == null || param.args.length < 4
                        || !(param.args[0] instanceof Long)
                        || !(param.args[1] instanceof Integer)) {
                    return;
                }
                if (Boolean.TRUE.equals(param.args[2])) {
                    return;
                }
                long rawId = (Long) param.args[0];
                long channelId = Math.abs(rawId);
                int maxId = (Integer) param.args[1];
                if (channelId == 0L || maxId <= 0) return;

                MessagesStorage ms = new MessagesStorage(param.thisObject);
                int account = ms.getCurrentAccount();
                if (isDialogWipeAllowed(account, -channelId)) return;
                MessagesController mc = MessagesController.getInstance(account);
                if (!shouldKeepChannelUpdate(mc, channelId)) return;

                param.setResult(returnsVoid ? null : new ArrayList<>());
                DeletedMessageStorage.markDialogMessagesDeletedUpTo(ms, -channelId, maxId);
            }
        });
    }

    public static long extractChatActivityDialogId(Object chatActivity) {
        if (chatActivity == null) return 0L;
        try {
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

    private static long resolveDialogId(MessageObject messageObject, Object rawMsg) {
        try {
            long did = messageObject.getDialogId();
            if (did != 0L) return did;
        } catch (Throwable ignored) {}
        return TLRPC.Peer.toDialogId(MappedReflect.getObject(rawMsg, "TLRPC$Message", "peer_id"));
    }

    public static long resolveChannelId(Object rawMsg) {
        Object peerId = MappedReflect.getObject(rawMsg, "TLRPC$Message", "peer_id");
        long cid = MappedReflect.getLong(peerId, "TLRPC$Peer", "channel_id");
        return cid > 0L ? cid : 0L;
    }

    private static long resolveSenderId(Object rawMsg, long dialogId) {
        long peerDialogId = TLRPC.Peer.toDialogId(MappedReflect.getObject(rawMsg, "TLRPC$Message", "from_id"));
        if (peerDialogId != 0L) return peerDialogId;
        return dialogId > 0L ? dialogId : 0L;
    }
}