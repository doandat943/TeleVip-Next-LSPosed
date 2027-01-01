package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.ghost.GhostRpcClassifier;
import com.magiii.televipnext.features.ghost.LocalReadWatermark;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Collects unread dialogs grouped by peer type (Personal, Bot, Channel, Group) and marks a chosen
 * category as read in paced batches to avoid server FLOOD_WAIT spikes.
 */
public final class MarkAllReadEngine {

    public enum Category {
        PERSONAL,
        BOTS,
        CHANNELS,
        GROUPS
    }

    public static final int BATCH_SIZE = 4;
    public static final long BATCH_DELAY_MS = 220L;
    private static final long ALLOW_READ_WINDOW_MS = 12_000L;

    private static final ConcurrentHashMap<Integer, Boolean> RUNNING_ACCOUNTS =
            new ConcurrentHashMap<>();

    public static final class DialogCandidate {
        public final long dialogId;
        public final int topMessage;
        public final int lastMessageDate;
        public final int unreadCount;
        public final int unreadMentions;
        public final int unreadReactions;
        public final int unreadPollVotes;
        public final boolean unreadMark;
        public final Category category;

        public DialogCandidate(
                long dialogId,
                int topMessage,
                int lastMessageDate,
                int unreadCount,
                int unreadMentions,
                int unreadReactions,
                int unreadPollVotes,
                boolean unreadMark,
                Category category) {
            this.dialogId = dialogId;
            this.topMessage = topMessage;
            this.lastMessageDate = lastMessageDate;
            this.unreadCount = unreadCount;
            this.unreadMentions = unreadMentions;
            this.unreadReactions = unreadReactions;
            this.unreadPollVotes = unreadPollVotes;
            this.unreadMark = unreadMark;
            this.category = category;
        }
    }

    private static final class McMethods {
        final Method getDialogs;
        final Method markDialogAsRead;
        final Method isForum;
        final Method markAllTopicsAsRead;
        final Method markMentionsAsRead2;
        final Method markMentionsAsRead1;
        final Method markReactionsAsRead2;
        final Method markReactionsAsRead1;
        final Method markPollVotesAsRead2;
        final Method markPollVotesAsRead1;

        McMethods(Class<?> cls) {
            this.getDialogs = resolveInstance(cls, "getDialogs", List.class, int.class);
            this.markDialogAsRead = resolveInstance(
                    cls, "markDialogAsRead", void.class,
                    long.class, int.class, int.class, int.class,
                    boolean.class, long.class, int.class, boolean.class, int.class);
            this.isForum = resolveInstance(cls, "isForum", boolean.class, long.class);
            this.markAllTopicsAsRead = resolveInstance(cls, "markAllTopicsAsRead", void.class, long.class);
            this.markMentionsAsRead2 = resolveInstance(cls, "markMentionsAsRead", void.class, long.class, long.class);
            this.markMentionsAsRead1 = resolveInstance(cls, "markMentionsAsRead", void.class, long.class);
            this.markReactionsAsRead2 = resolveInstance(cls, "markReactionsAsRead", void.class, long.class, long.class);
            this.markReactionsAsRead1 = resolveInstance(cls, "markReactionsAsRead", void.class, long.class);
            this.markPollVotesAsRead2 = resolveInstance(cls, "markPollVotesAsRead", void.class, long.class, long.class);
            this.markPollVotesAsRead1 = resolveInstance(cls, "markPollVotesAsRead", void.class, long.class);
        }

        private static Method resolveInstance(
                Class<?> cls, String rawName, Class<?> retType, Class<?>... params) {
            if (cls == null) return null;
            String mapped = Obfuscate.getMethodName("MessagesController", rawName);
            Object[] sig = params != null ? params : new Object[0];
            Method m = mapped != null ? ReflectHelper.findMethodExactIfExists(cls, mapped, sig) : null;
            if (m == null && !rawName.equals(mapped)) {
                m = ReflectHelper.findMethodExactIfExists(cls, rawName, sig);
            }
            if (m == null || Modifier.isStatic(m.getModifiers())) return null;
            if (retType != null && !retType.isAssignableFrom(m.getReturnType())) return null;
            m.setAccessible(true);
            return m;
        }
    }

    private MarkAllReadEngine() {}

    static Category classifyDialog(
            long dialogId,
            boolean isEncrypted,
            boolean isUserBot,
            boolean isChatBroadcast,
            boolean isChatMegagroup) {
        if (dialogId == 0L) return null;
        if (isEncrypted) return Category.PERSONAL;
        if (dialogId > 0L) {
            return isUserBot ? Category.BOTS : Category.PERSONAL;
        }
        return (isChatBroadcast && !isChatMegagroup) ? Category.CHANNELS : Category.GROUPS;
    }

    static boolean needsMarkAsRead(
            int unreadCount,
            int unreadMentions,
            int unreadReactions,
            int unreadPollVotes,
            boolean unreadMark) {
        return unreadCount > 0
                || unreadMentions > 0
                || unreadReactions > 0
                || unreadPollVotes > 0
                || unreadMark;
    }

    static int countCategory(List<DialogCandidate> candidates, Category category) {
        if (candidates == null || category == null) return 0;
        int count = 0;
        for (int i = 0, n = candidates.size(); i < n; i++) {
            DialogCandidate c = candidates.get(i);
            if (c != null && c.category == category) {
                count++;
            }
        }
        return count;
    }

    static List<DialogCandidate> filterCategory(List<DialogCandidate> candidates, Category category) {
        if (candidates == null || category == null) return Collections.emptyList();
        List<DialogCandidate> out = new ArrayList<>();
        for (int i = 0, n = candidates.size(); i < n; i++) {
            DialogCandidate c = candidates.get(i);
            if (c != null && c.category == category) {
                out.add(c);
            }
        }
        return out;
    }

    static int resolveEffectiveMaxDate(int lastMessageDate, boolean isEncrypted, int nowSec) {
        if (lastMessageDate > 0) return lastMessageDate;
        return isEncrypted ? nowSec : 0;
    }

    public static boolean isRunning(int account) {
        return Boolean.TRUE.equals(RUNNING_ACCOUNTS.get(account));
    }

    public static List<DialogCandidate> collectUnreadCandidates(int account) {
        try {
            MessagesController mcWrap = MessagesController.getInstance(account);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return Collections.emptyList();
            McMethods methods = new McMethods(mc.getClass());
            if (methods.getDialogs == null) return Collections.emptyList();

            Object listObj = methods.getDialogs.invoke(mc, 0);
            if (!(listObj instanceof List<?>)) return Collections.emptyList();
            List<?> rawDialogs = (List<?>) listObj;
            if (rawDialogs.isEmpty()) return Collections.emptyList();

            Class<?> folderDialogCls = ClassLoad.getClass(ClassNames.TLRPC_TL_DIALOG_FOLDER, Utils.classLoader, false);
            List<DialogCandidate> out = new ArrayList<>();
            for (Object d : rawDialogs) {
                if (d == null) continue;
                if (isDialogFolderPlaceholder(d, folderDialogCls)) continue;

                long did = MappedReflect.getLong(d, "TLRPC$Dialog", "id", 0L);
                if (did == 0L) continue;

                int topMsg = MappedReflect.getInt(d, "TLRPC$Dialog", "top_message", 0);
                int unreadCount = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_count", 0);
                int unreadMentions = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_mentions_count", 0);
                int unreadReactions = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_reactions_count", 0);
                int unreadPollVotes = readOptionalDialogInt(d, "unread_poll_votes_count");
                boolean unreadMark = MappedReflect.getBoolean(d, "TLRPC$Dialog", "unread_mark", false);
                if (!needsMarkAsRead(unreadCount, unreadMentions, unreadReactions, unreadPollVotes, unreadMark)) {
                    continue;
                }

                boolean isEncrypted = GhostPeerResolver.isEncryptedDialog(did);
                boolean isUserBot = false;
                boolean isChatBroadcast = false;
                boolean isChatMegagroup = false;

                if (!isEncrypted) {
                    if (did > 0L) {
                        Object user = mcWrap.getUser(did);
                        if (user == null) continue;
                        isUserBot = MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
                    } else {
                        Object chat = mcWrap.getChat(-did);
                        if (chat == null) continue;
                        isChatBroadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
                        isChatMegagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
                    }
                }

                Category cat = classifyDialog(did, isEncrypted, isUserBot, isChatBroadcast, isChatMegagroup);
                if (cat == null) continue;
                int lastDate = readOptionalDialogInt(d, "last_message_date");
                out.add(new DialogCandidate(
                        did, topMsg, lastDate, unreadCount, unreadMentions,
                        unreadReactions, unreadPollVotes, unreadMark, cat));
            }
            return out;
        } catch (Throwable t) {
            Logger.e(t);
            return Collections.emptyList();
        }
    }

    public static boolean markCategoryAsRead(
            int account,
            List<DialogCandidate> targets,
            Runnable onComplete) {
        if (targets == null || targets.isEmpty()) {
            return true;
        }
        if (RUNNING_ACCOUNTS.putIfAbsent(account, Boolean.TRUE) != null) {
            return false;
        }
        try {
            MessagesController mcWrap = MessagesController.getInstance(account);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) {
                RUNNING_ACCOUNTS.remove(account);
                return false;
            }
            McMethods methods = new McMethods(mc.getClass());
            if (methods.markDialogAsRead == null) {
                RUNNING_ACCOUNTS.remove(account);
                return false;
            }

            final List<DialogCandidate> snapshot = new ArrayList<>(targets);
            final int total = snapshot.size();
            final int[] indexHolder = {0};

            final Runnable[] stepRef = new Runnable[1];
            stepRef[0] = () -> {
                try {
                    int end = Math.min(total, indexHolder[0] + BATCH_SIZE);
                    int nowSec = (int) (System.currentTimeMillis() / 1_000L);
                    for (int i = indexHolder[0]; i < end; i++) {
                        markSingleDialog(account, mc, methods, snapshot.get(i), nowSec);
                    }
                    indexHolder[0] = end;
                    if (end < total) {
                        MainThread.postDelayed(stepRef[0], BATCH_DELAY_MS);
                    } else {
                        finishRun(account, total, onComplete);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                    finishRun(account, indexHolder[0], onComplete);
                }
            };
            MainThread.post(stepRef[0]);
            return true;
        } catch (Throwable t) {
            RUNNING_ACCOUNTS.remove(account);
            Logger.e(t);
            return false;
        }
    }

    private static void finishRun(int account, int processedCount, Runnable onComplete) {
        RUNNING_ACCOUNTS.remove(account);
        Context ctx = Utils.getCurrentActivity();
        if (ctx != null) {
            Toast.makeText(
                    ctx,
                    Translator.get(Keys.MarkAllReadDoneToast, processedCount),
                    Toast.LENGTH_SHORT).show();
        }
        if (onComplete != null) {
            try {
                onComplete.run();
            } catch (Throwable ignored) {}
        }
    }

    private static void markSingleDialog(
            int account,
            Object mc,
            McMethods methods,
            DialogCandidate c,
            int nowSec) {
        if (c == null || c.dialogId == 0L) return;
        long did = c.dialogId;
        GhostRpcClassifier.allowDialogReadBriefly(account, did, ALLOW_READ_WINDOW_MS);
        LocalReadWatermark.removeWatermark(account, did);

        try {
            if (methods.isForum != null && methods.markAllTopicsAsRead != null
                    && Boolean.TRUE.equals(methods.isForum.invoke(mc, did))) {
                methods.markAllTopicsAsRead.invoke(mc, did);
            }
        } catch (Throwable ignored) {}

        if (c.unreadMentions > 0) {
            invokeSubCounter(mc, methods.markMentionsAsRead2, methods.markMentionsAsRead1, did);
        }
        if (c.unreadReactions > 0) {
            invokeSubCounter(mc, methods.markReactionsAsRead2, methods.markReactionsAsRead1, did);
        }
        if (c.unreadPollVotes > 0) {
            invokeSubCounter(mc, methods.markPollVotesAsRead2, methods.markPollVotesAsRead1, did);
        }

        try {
            int maxDate = resolveEffectiveMaxDate(
                    c.lastMessageDate, GhostPeerResolver.isEncryptedDialog(did), nowSec);
            methods.markDialogAsRead.invoke(
                    mc,
                    did,
                    c.topMessage,
                    Math.max(0, c.topMessage),
                    maxDate,
                    false,
                    0L,
                    0,
                    false,
                    0);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void invokeSubCounter(Object mc, Method twoArg, Method oneArg, long did) {
        try {
            if (twoArg != null) {
                twoArg.invoke(mc, did, 0L);
            } else if (oneArg != null) {
                oneArg.invoke(mc, did);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isDialogFolderPlaceholder(Object dialog, Class<?> folderDialogCls) {
        if (folderDialogCls != null && folderDialogCls.isInstance(dialog)) {
            return true;
        }
        return MappedReflect.probeField(dialog.getClass(), "TLRPC$TL_dialogFolder", "folder") != null;
    }

    private static int readOptionalDialogInt(Object dialog, String rawFieldName) {
        Field f = MappedReflect.probeField(dialog.getClass(), "TLRPC$Dialog", rawFieldName);
        if (f == null || f.getType() != int.class) return 0;
        try {
            return f.getInt(dialog);
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
