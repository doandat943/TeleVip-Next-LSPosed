package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.util.function.IntConsumer;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
/**
 * Active user-initiated and automatic Ghost Mode RPC operations:
 * <ul>
 *     <li>{@link #markDialogReadNow} — unified server catch-up for Manual Mark Read and Mark Read After Send
 *     (cloud private chats, groups, channels, and secret chats + locally cleared sub-counters).</li>
 *     <li>{@link #sendOfflineNow} — sends a single allowed {@code account.updateStatus(offline=true)}
 *     immediately after real outgoing activity or when enabling Hide Online.</li>
 * </ul>
 */
public final class GhostActions {

    private GhostActions() {}

    /**
     * Marks {@code dialogId} as read on Telegram's servers (bypassing Ghost Mode via
     * {@link GhostRpcClassifier#allowRequest}), synchronizes {@code pts}, clears any local
     * {@link LocalReadWatermark}, and flushes locally-cleared mention/reaction/poll badges.
     */
    public static void markDialogReadNow(
            int account,
            long dialogId,
            Object knownPeer,
            Runnable onSuccess,
            Runnable onFailure) {
        markDialogReadNow(
                account,
                dialogId,
                knownPeer,
                GhostRpcClassifier.getBlockedDiscussionTopic(account, dialogId),
                onSuccess,
                onFailure);
    }

    public static void markDialogReadNow(
            int account,
            long dialogId,
            Object knownPeer,
            int discussionTopMsgId,
            Runnable onSuccess,
            Runnable onFailure) {
        if (dialogId == 0L) {
            runUi(onFailure);
            return;
        }
        try {
            if (GhostPeerResolver.isEncryptedDialog(dialogId)) {
                markSecretDialogReadNow(account, dialogId, knownPeer, onSuccess, onFailure);
                return;
            }
            Object rawPeer = knownPeer != null
                    ? knownPeer
                    : MessagesController.getInstance(account).getInputPeer(dialogId);
            if (rawPeer == null) {
                runUi(onFailure);
                return;
            }

            int wmMax = LocalReadWatermark.getRecordedReadMaxId(account, dialogId);
            MessagesStorage storage = MessagesStorage.getInstance(account);
            queryDialogMaxMessageId(storage, dialogId, dbMax -> {
                int targetMax = Math.max(dbMax, wmMax);
                if (targetMax <= 0) {
                    runUi(onFailure);
                    return;
                }
                dispatchCloudRead(account, dialogId, rawPeer, targetMax, discussionTopMsgId, onSuccess, onFailure);
            });
        } catch (Throwable t) {
            Logger.e(t);
            runUi(onFailure);
        }
    }

    private static void dispatchCloudRead(
            int account,
            long dialogId,
            Object rawPeer,
            int maxId,
            int discussionTopMsgId,
            Runnable onSuccess,
            Runnable onFailure) {
        try {
            Object req;
            if (GhostPeerResolver.isInputPeerChannel(rawPeer)) {
                req = ClassLoad.newTlInstance(ClassNames.TL_CHANNELS_READ_HISTORY);
                if (req == null) {
                    runUi(onFailure);
                    return;
                }
                Object inputChannel = GhostPeerResolver.buildInputChannelFromInputPeer(rawPeer);
                if (inputChannel == null) {
                    inputChannel = MessagesController.getInputChannel(new TLRPC.InputPeer(rawPeer));
                }
                if (inputChannel == null) {
                    runUi(onFailure);
                    return;
                }
                GhostPeerResolver.setMappedObject(req, "TLRPC$TL_channels_readHistory", "channel", inputChannel);
                GhostPeerResolver.setMappedInt(req, "TLRPC$TL_channels_readHistory", "max_id", maxId);
            } else {
                req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_READ_HISTORY);
                if (req == null) {
                    runUi(onFailure);
                    return;
                }
                GhostPeerResolver.setMappedObject(req, "TLRPC$TL_messages_readHistory", "peer", rawPeer);
                GhostPeerResolver.setMappedInt(req, "TLRPC$TL_messages_readHistory", "max_id", maxId);
            }

            int subMask = LocalReadWatermark.getClearedSubCounterMask(account, dialogId);
            GhostRpcClassifier.allowRequest(req);
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((response, error) -> {
                if (error == null) {
                    try {
                        Class<?> affectedCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_AFFECTED);
                        if (response != null && affectedCls != null && affectedCls.isInstance(response)) {
                            TLRPC.TL_messages_affectedMessages res = new TLRPC.TL_messages_affectedMessages(response);
                            MessagesController.getInstance(account).processNewDifferenceParams(-1, res.getPts(), -1, res.getPtsCount());
                        }
                    } catch (Throwable ignored) {}
                    LocalReadWatermark.onServerCaughtUp(account, dialogId, maxId);
                    flushSubCounters(account, dialogId, rawPeer, subMask);
                    if (discussionTopMsgId > 0) {
                        sendAllowedDiscussionRead(account, dialogId, rawPeer, discussionTopMsgId, maxId);
                    }
                    runUi(onSuccess);
                } else {
                    runUi(onFailure);
                }
            }));
        } catch (Throwable t) {
            Logger.e(t);
            runUi(onFailure);
        }
    }

    private static void flushSubCounters(int account, long dialogId, Object rawPeer, int subMask) {
        if (subMask == 0 || rawPeer == null) return;
        if ((subMask & 1) != 0) {
            sendAllowedPeerSubCounter(account, ClassNames.TL_MESSAGES_READ_MENTIONS, "TLRPC$TL_messages_readMentions", rawPeer);
        }
        if ((subMask & 2) != 0) {
            sendAllowedPeerSubCounter(account, ClassNames.TL_MESSAGES_READ_REACTIONS, "TLRPC$TL_messages_readReactions", rawPeer);
        }
        if ((subMask & 4) != 0) {
            sendAllowedPeerSubCounter(account, ClassNames.TL_MESSAGES_READ_POLL_VOTES, "TLRPC$TL_messages_readPollVotes", rawPeer);
        }
        LocalReadWatermark.removeWatermark(account, dialogId);
    }

    private static void sendAllowedPeerSubCounter(int account, String className, String mapKey, Object rawPeer) {
        try {
            Object req = ClassLoad.newTlInstance(className);
            if (req == null) return;
            GhostPeerResolver.setMappedObject(req, mapKey, "peer", rawPeer);
            GhostRpcClassifier.allowRequest(req);
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {}));
        } catch (Throwable ignored) {}
    }

    private static void sendAllowedDiscussionRead(
            int account, long dialogId, Object rawPeer, int topMsgId, int maxId) {
        if (topMsgId <= 0 || maxId <= 0 || rawPeer == null) return;
        try {
            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_READ_DISCUSSION);
            if (req == null) return;
            GhostPeerResolver.setMappedObject(req, "TLRPC$TL_messages_readDiscussion", "peer", rawPeer);
            GhostPeerResolver.setMappedInt(req, "TLRPC$TL_messages_readDiscussion", "msg_id", topMsgId);
            GhostPeerResolver.setMappedInt(req, "TLRPC$TL_messages_readDiscussion", "read_max_id", maxId);
            GhostRpcClassifier.allowRequest(req);
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {}));
            GhostRpcClassifier.clearBlockedDiscussionTopic(account, dialogId);
        } catch (Throwable ignored) {}
    }

    private static void markSecretDialogReadNow(
            int account,
            long dialogId,
            Object knownEncPeer,
            Runnable onSuccess,
            Runnable onFailure) {
        try {
            Object encPeer = knownEncPeer;
            if (encPeer == null) {
                int chatId = GhostPeerResolver.getEncryptedChatId(dialogId);
                Object encChat = MessagesController.getInstance(account).getEncryptedChat(chatId);
                if (encChat == null) {
                    runUi(onFailure);
                    return;
                }
                long accessHash = MappedReflect.getLong(encChat, "TLRPC$EncryptedChat", "access_hash");
                encPeer = GhostPeerResolver.buildInputEncryptedChat(chatId, accessHash);
            }
            if (encPeer == null) {
                runUi(onFailure);
                return;
            }
            final Object finalEncPeer = encPeer;
            MessagesStorage storage = MessagesStorage.getInstance(account);
            DispatchQueue queue = storage != null ? storage.getStorageQueue() : null;
            if (queue == null) {
                dispatchSecretRead(account, finalEncPeer, (int) (System.currentTimeMillis() / 1000L), onSuccess, onFailure);
                return;
            }
            queue.postRunnable(() -> {
                int maxDate = queryMaxInt(storage, "SELECT MAX(date) FROM messages_v2 WHERE uid = " + dialogId);
                if (maxDate <= 0) {
                    maxDate = (int) (System.currentTimeMillis() / 1000L);
                }
                dispatchSecretRead(account, finalEncPeer, maxDate, onSuccess, onFailure);
            });
        } catch (Throwable t) {
            Logger.e(t);
            runUi(onFailure);
        }
    }

    private static void dispatchSecretRead(
            int account,
            Object encPeer,
            int maxDate,
            Runnable onSuccess,
            Runnable onFailure) {
        try {
            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY);
            if (req == null) {
                runUi(onFailure);
                return;
            }
            GhostPeerResolver.setMappedObject(req, "TLRPC$TL_messages_readEncryptedHistory", "peer", encPeer);
            GhostPeerResolver.setMappedInt(req, "TLRPC$TL_messages_readEncryptedHistory", "max_date", maxDate);
            GhostRpcClassifier.allowRequest(req);
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {
                if (err == null) {
                    runUi(onSuccess);
                } else {
                    runUi(onFailure);
                }
            }));
        } catch (Throwable t) {
            Logger.e(t);
            runUi(onFailure);
        }
    }

    /**
     * Immediately sends a single allowed {@code account.updateStatus(offline=true)} packet so
     * Telegram drops the green "online" indicator right after an outgoing message/reaction or
     * when the user turns Hide Online on.
     */
    public static void sendOfflineNow(int account) {
        try {
            Object req = ClassLoad.newTlInstance(ClassNames.TL_ACCOUNT_UPDATE_STATUS);
            if (req == null) return;
            GhostPeerResolver.setMappedBoolean(req, "TL_account$updateStatus", "offline", true);
            GhostRpcClassifier.allowRequest(req);
            com.magiii.televipnext.features.ui.profile.EditOnlineTextView.recordOfflineTimestamp(
                    account, (int) (System.currentTimeMillis() / 1000L));
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {}));
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void queryDialogMaxMessageId(MessagesStorage storage, long dialogId, IntConsumer callback) {
        if (callback == null) return;
        DispatchQueue queue = storage != null ? storage.getStorageQueue() : null;
        if (queue == null) {
            MainThread.post(() -> callback.accept(0));
            return;
        }
        queue.postRunnable(() -> {
            int maxV2 = queryMaxInt(storage, "SELECT MAX(mid) FROM messages_v2 WHERE uid = " + dialogId);
            int maxTopics = queryMaxInt(storage, "SELECT MAX(mid) FROM messages_topics WHERE uid = " + dialogId);
            final int resolved = Math.max(maxV2, maxTopics);
            MainThread.post(() -> callback.accept(resolved));
        });
    }

    private static int queryMaxInt(MessagesStorage storage, String sql) {
        SQLiteCursor cursor = null;
        try {
            SQLiteDatabase db = storage.getDatabase();
            if (db == null) return 0;
            cursor = db.queryFinalized(sql, new Object[]{});
            if (cursor != null && cursor.next()) {
                return cursor.intValue(0);
            }
        } catch (Throwable e) {
            Logger.e(e);
        } finally {
            if (cursor != null) {
                try {
                    cursor.dispose();
                } catch (Throwable ignored) {}
            }
        }
        return 0;
    }

    /**
     * Marks a cloud chat read up to a specific {@code maxId} message (used by per-message
     * "Send Read Receipt" in Ghost Mode without disabling Ghost Mode globally).
     */
    public static void markDialogReadUpTo(
            int account,
            long dialogId,
            int maxId,
            Runnable onSuccess,
            Runnable onFailure) {
        if (dialogId == 0L || maxId <= 0 || GhostPeerResolver.isEncryptedDialog(dialogId)) {
            runUi(onFailure);
            return;
        }
        try {
            Object rawPeer = MessagesController.getInstance(account).getInputPeer(dialogId);
            if (rawPeer == null) {
                runUi(onFailure);
                return;
            }
            dispatchCloudRead(
                    account,
                    dialogId,
                    rawPeer,
                    maxId,
                    GhostRpcClassifier.getBlockedDiscussionTopic(account, dialogId),
                    onSuccess,
                    onFailure);
        } catch (Throwable t) {
            Logger.e(t);
            runUi(onFailure);
        }
    }

    private static final java.util.Map<String, Runnable> ACTIVE_FAKE_TYPING =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long FAKE_TYPING_DURATION_MS = 10L * 60L * 1000L;
    private static final long FAKE_TYPING_INTERVAL_MS = 4500L;
    public static boolean isFakeTypingActive(int account, long dialogId) {
        return dialogId != 0L && ACTIVE_FAKE_TYPING.containsKey(account + ":" + dialogId);
    }

    /**
     * Toggles a 10-minute periodic fake "typing..." indicator for {@code dialogId},
     * bypassing Hide Typing via {@link GhostRpcClassifier#allowRequest}.
     */
    public static boolean toggleFakeTyping(int account, long dialogId) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId)) return false;
        String key = account + ":" + dialogId;
        Runnable existing = ACTIVE_FAKE_TYPING.remove(key);
        if (existing != null) {
            MainThread.removeCallbacks(existing);
            return false;
        }
        final long endAtMs = System.currentTimeMillis() + FAKE_TYPING_DURATION_MS;
        final Runnable[] tickRef = new Runnable[1];
        tickRef[0] = () -> {
            if (!ACTIVE_FAKE_TYPING.containsKey(key) || System.currentTimeMillis() >= endAtMs) {
                ACTIVE_FAKE_TYPING.remove(key);
                return;
            }
            sendSingleTypingPulse(account, dialogId);
            MainThread.postDelayed(tickRef[0], FAKE_TYPING_INTERVAL_MS);
        };
        ACTIVE_FAKE_TYPING.put(key, tickRef[0]);
        tickRef[0].run();
        return true;
    }

    private static void sendSingleTypingPulse(int account, long dialogId) {
        try {
            Object rawPeer = MessagesController.getInstance(account).getInputPeer(dialogId);
            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_SET_TYPING);
            Object act = ClassLoad.newTlInstance(ClassNames.TL_SEND_MESSAGE_TYPING_ACTION);
            if (rawPeer == null || req == null || act == null) return;
            GhostPeerResolver.setMappedObject(req, "TLRPC$TL_messages_setTyping", "peer", rawPeer);
            GhostPeerResolver.setMappedObject(req, "TLRPC$TL_messages_setTyping", "action", act);
            GhostRpcClassifier.allowRequest(req);
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {}));
        } catch (Throwable ignored) {}
    }

    private static void runUi(Runnable r) {
        if (r == null) return;
        MainThread.post(r);
    }
}
