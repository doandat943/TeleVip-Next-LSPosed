package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.messenger.Utilities;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Facade for Hide Seen fake-response synthesis and compatibility helpers.
 * Core routing, policy decisions, peer extraction, and server catch-up now live in
 * {@link GhostPolicy}, {@link GhostPeerResolver}, {@link GhostRpcClassifier}, and {@link GhostActions}.
 */
public class HideSeen {

    public static void markAllowedReadRequest(Object req) {
        GhostRpcClassifier.allowRequest(req);
    }

    public static boolean isHideSeenEnabled() {
        return GhostPolicy.isHideReadPotentiallyActive();
    }

    public static void sendFakeReadResponse(Object onCompleteOrig) {
        sendFakeReadResponse(null, onCompleteOrig);
    }

    public static void sendFakeReadResponse(Object request, Object onCompleteOrig) {
        if (onCompleteOrig == null) return;
        try {
            Object fakeResObj = buildFakeReadResponse(request);
            if (fakeResObj == null) return;
            RequestDelegate onComplete = new RequestDelegate(onCompleteOrig);
            Runnable runnable = () -> {
                try {
                    if (onComplete.requestDelegate != null) {
                        onComplete.run(fakeResObj, null);
                    }
                } catch (Throwable e) {
                    Logger.e(e);
                }
            };
            DispatchQueue queue = Utilities.getStageQueue();
            if (queue == null) {
                try {
                    queue = MessagesStorage.getMessagesStorage().getStorageQueue();
                } catch (Throwable ignored) {}
            }
            if (queue != null) {
                queue.postRunnable(runnable);
            } else {
                MainThread.post(runnable);
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private static Object buildFakeReadResponse(Object request) {
        if (request != null && isAffectedHistoryReadRequest(request)) {
            Object history = createFakeAffectedHistory();
            if (history != null) {
                return history;
            }
        }
        TLRPC.TL_messages_affectedMessages fakeRes = new TLRPC.TL_messages_affectedMessages();
        if (fakeRes.getTL_messages_affectedMessages() == null) return null;
        fakeRes.setPts(-1);
        fakeRes.setPtsCount(0);
        return fakeRes.getTL_messages_affectedMessages();
    }

    static boolean isAffectedHistoryReadRequest(Object object) {
        return ClassLoad.isTlInstance(object, ClassNames.TL_MESSAGES_READ_MENTIONS, "TL_messages_readMentions")
                || ClassLoad.isTlInstance(object, ClassNames.TL_MESSAGES_READ_REACTIONS, "TL_messages_readReactions")
                || ClassLoad.isTlInstance(object, ClassNames.TL_MESSAGES_READ_POLL_VOTES, "TL_messages_readPollVotes");
    }

    private static Object createFakeAffectedHistory() {
        try {
            Object instance = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_AFFECTED_HISTORY);
            if (instance == null) return null;
            GhostPeerResolver.setMappedInt(instance, "TLRPC$TL_messages_affectedHistory", "pts", -1);
            GhostPeerResolver.setMappedInt(instance, "TLRPC$TL_messages_affectedHistory", "pts_count", 0);
            GhostPeerResolver.setMappedInt(instance, "TLRPC$TL_messages_affectedHistory", "offset", 0);
            return instance;
        } catch (Throwable e) {
            Logger.e(e);
            return null;
        }
    }

    public static boolean isReadMessageRequest(Object object) {
        if (object == null) return false;
        int account = 0;
        try {
            account = UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {}
        GhostRpcClassifier.RpcInfo info = GhostRpcClassifier.classify(object, account);
        if (!GhostRpcClassifier.isReadKind(info.kind)) return false;
        GhostPolicy.ChatScope scope = info.scopeHint;
        if (scope == GhostPolicy.ChatScope.UNKNOWN) {
            if (info.dialogId == 0L) {
                scope = GhostPolicy.ChatScope.PRIVATE;
            } else if (info.dialogId > 0L) {
                scope = GhostPolicy.ChatScope.PRIVATE;
            } else {
                scope = GhostPeerResolver.resolveChatScope(account, info.dialogId);
            }
        }
        return GhostPolicy.shouldHideWithScope(account, info.dialogId, scope, GhostPolicy.Capability.READ_RECEIPT);
    }

    static boolean shouldHidePeerScopedRead(boolean privateHide, boolean channelHide, boolean isChannelOrGroup) {
        if (privateHide && channelHide) return true;
        if (privateHide) return !isChannelOrGroup;
        if (channelHide) return isChannelOrGroup;
        return false;
    }
}
