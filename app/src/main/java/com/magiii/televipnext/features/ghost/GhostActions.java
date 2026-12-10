package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.callback.IntCallback;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;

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
                dispatchCloudRead(account, dialogId, rawPeer, targetMax, onSuccess, onFailure);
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
                long accessHash = GhostPeerResolver.readMappedLong(encChat, "TLRPC$EncryptedChat", "access_hash");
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
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {}));
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void queryDialogMaxMessageId(MessagesStorage storage, long dialogId, IntCallback callback) {
        if (callback == null) return;
        DispatchQueue queue = storage != null ? storage.getStorageQueue() : null;
        if (queue == null) {
            AndroidUtilities.runOnUIThread(() -> callback.run(0));
            return;
        }
        queue.postRunnable(() -> {
            int max = queryMaxInt(storage, "SELECT MAX(mid) FROM messages_v2 WHERE uid = " + dialogId);
            if (max <= 0) {
                max = queryMaxInt(storage, "SELECT MAX(mid) FROM messages_topics WHERE uid = " + dialogId);
            }
            final int resolved = max;
            AndroidUtilities.runOnUIThread(() -> callback.run(resolved));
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

    private static void runUi(Runnable r) {
        if (r == null) return;
        AndroidUtilities.runOnUIThread(r);
    }
}
