package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
/**
 * Single-pass classifier for outbound Telegram RPC objects intercepted in
 * {@code ConnectionsManager#sendRequestInternal}, plus the unified Ghost Mode allowlist
 * for explicit user-initiated requests (Mark as Read, Mark Read After Send, Mark as Viewed, Send Offline).
 */
public final class GhostRpcClassifier {

    public enum Kind {
        NONE,
        ONLINE_STATUS,
        READ_HISTORY,
        READ_ENCRYPTED_HISTORY,
        READ_CONTENTS,
        READ_SUBCOUNTER,
        TYPING_TEXT,
        TYPING_RECORDING,
        TYPING_MEDIA,
        TYPING_CANCEL,
        STORY_VIEW,
        OUTGOING_MESSAGE,
        OUTGOING_REACTION,
        ONLINE_ACTIVITY,
        DIALOG_SYNC,
        DIALOG_CLEANUP
    }

    public static final class RpcInfo {
        public final Kind kind;
        public final long dialogId;
        public final GhostPolicy.ChatScope scopeHint;
        public final Object peer;
        public final boolean encrypted;
        public final boolean affectedHistoryResponse;
        public final int subCounterKind; // 1=mentions, 2=reactions, 3=pollVotes
        public final int maxId;
        public final boolean offlineFlag;
        public final int topMsgId;
        public final List<Integer> contentMessageIds;
        public final boolean triggersServerOnline;

        RpcInfo(
                Kind kind,
                long dialogId,
                GhostPolicy.ChatScope scopeHint,
                Object peer,
                boolean encrypted,
                boolean affectedHistoryResponse,
                int subCounterKind,
                int maxId,
                boolean offlineFlag) {
            this(kind, dialogId, scopeHint, peer, encrypted, affectedHistoryResponse,
                    subCounterKind, maxId, offlineFlag, 0, null);
        }

        RpcInfo(
                Kind kind,
                long dialogId,
                GhostPolicy.ChatScope scopeHint,
                Object peer,
                boolean encrypted,
                boolean affectedHistoryResponse,
                int subCounterKind,
                int maxId,
                boolean offlineFlag,
                int topMsgId) {
            this(kind, dialogId, scopeHint, peer, encrypted, affectedHistoryResponse,
                    subCounterKind, maxId, offlineFlag, topMsgId, null);
        }

        RpcInfo(
                Kind kind,
                long dialogId,
                GhostPolicy.ChatScope scopeHint,
                Object peer,
                boolean encrypted,
                boolean affectedHistoryResponse,
                int subCounterKind,
                int maxId,
                boolean offlineFlag,
                int topMsgId,
                List<Integer> contentMessageIds) {
            this.kind = kind;
            this.dialogId = dialogId;
            this.scopeHint = scopeHint;
            this.peer = peer;
            this.encrypted = encrypted;
            this.affectedHistoryResponse = affectedHistoryResponse;
            this.subCounterKind = subCounterKind;
            this.maxId = maxId;
            this.offlineFlag = offlineFlag;
            this.topMsgId = topMsgId;
            this.contentMessageIds = contentMessageIds;
            this.triggersServerOnline = doesKindTriggerServerOnline(kind);
        }
    }

    static boolean doesKindTriggerServerOnline(Kind kind) {
        if (kind == null) return false;
        switch (kind) {
            case READ_HISTORY:
            case READ_ENCRYPTED_HISTORY:
            case READ_CONTENTS:
            case READ_SUBCOUNTER:
            case TYPING_TEXT:
            case TYPING_RECORDING:
            case TYPING_MEDIA:
            case STORY_VIEW:
            case OUTGOING_MESSAGE:
            case OUTGOING_REACTION:
            case ONLINE_ACTIVITY:
            case DIALOG_CLEANUP:
                return true;
            case NONE:
            case ONLINE_STATUS:
            case TYPING_CANCEL:
            case DIALOG_SYNC:
            default:
                return false;
        }
    }

    public static final RpcInfo NONE = new RpcInfo(
            Kind.NONE, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, false);

    private static final Set<Object> ALLOWED_REQUESTS =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private static final int MAX_ALLOWLIST_SIZE = 128;
    private static final Map<String, Long> BRIEF_ALLOWED_READ_DIALOGS = new ConcurrentHashMap<>();
    private static final Map<String, Integer> BLOCKED_DISCUSSION_TOP_IDS = new ConcurrentHashMap<>();
    private static final int MAX_BLOCKED_DISCUSSIONS = 64;
    private static final ThreadLocal<Boolean> ALLOW_CONTENT_READ_ONCE = new ThreadLocal<>();

    private GhostRpcClassifier() {}

    public static void allowRequest(Object req) {
        if (req == null) return;
        synchronized (ALLOWED_REQUESTS) {
            if (ALLOWED_REQUESTS.size() >= MAX_ALLOWLIST_SIZE) {
                ALLOWED_REQUESTS.clear();
            }
            ALLOWED_REQUESTS.add(req);
        }
    }

    public static boolean consumeAllowedRequest(Object req) {
        if (req == null) return false;
        synchronized (ALLOWED_REQUESTS) {
            return ALLOWED_REQUESTS.remove(req);
        }
    }

    /**
     * Briefly permits native read-receipt RPCs for {@code dialogId} on {@code account} (e.g. when
     * the user explicitly taps "Mark as Read" on selected dialogs in {@code DialogsActivity}).
     */
    public static void allowDialogReadBriefly(int account, long dialogId, long durationMs) {
        if (dialogId == 0L || durationMs <= 0L) return;
        if (BRIEF_ALLOWED_READ_DIALOGS.size() >= MAX_ALLOWLIST_SIZE) {
            BRIEF_ALLOWED_READ_DIALOGS.clear();
        }
        BRIEF_ALLOWED_READ_DIALOGS.put(account + ":" + dialogId, System.currentTimeMillis() + durationMs);
    }

    public static void allowDialogReadBriefly(long dialogId, long durationMs) {
        allowDialogReadBriefly(0, dialogId, durationMs);
    }

    public static boolean isDialogReadAllowedBriefly(int account, long dialogId) {
        if (dialogId == 0L) return false;
        String key = account + ":" + dialogId;
        Long expires = BRIEF_ALLOWED_READ_DIALOGS.get(key);
        if (expires == null) return false;
        if (System.currentTimeMillis() <= expires) {
            return true;
        }
        BRIEF_ALLOWED_READ_DIALOGS.remove(key, expires);
        return false;
    }

    public static boolean isDialogReadAllowedBriefly(long dialogId) {
        return isDialogReadAllowedBriefly(0, dialogId);
    }

    public static void setAllowContentReadOnCurrentThread(boolean allow) {
        if (allow) {
            ALLOW_CONTENT_READ_ONCE.set(Boolean.TRUE);
        } else {
            ALLOW_CONTENT_READ_ONCE.remove();
        }
    }

    public static boolean isContentReadAllowedOnCurrentThread() {
        return Boolean.TRUE.equals(ALLOW_CONTENT_READ_ONCE.get());
    }

    static void clearBriefDialogReadsForTest() {
        BRIEF_ALLOWED_READ_DIALOGS.clear();
    }

    public static RpcInfo classify(Object req, int account) {
        if (req == null) return NONE;

        // 1. Online status
        if (ClassLoad.isTlInstance(req, ClassNames.TL_ACCOUNT_UPDATE_STATUS, "TL_account$updateStatus")) {
            boolean offline = MappedReflect.getBoolean(req, "TL_account$updateStatus", "offline");
            return new RpcInfo(Kind.ONLINE_STATUS, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, offline);
        }

        // 2. Read receipts (cloud history, channels, encrypted, contents, sub-counters)
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_HISTORY, "TL_messages_readHistory")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readHistory", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            int maxId = MappedReflect.getInt(req, "TLRPC$TL_messages_readHistory", "max_id");
            return new RpcInfo(Kind.READ_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, maxId, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_READ_HISTORY, "TL_channels_readHistory")) {
            Object ch = MappedReflect.getObject(req, "TLRPC$TL_channels_readHistory", "channel");
            long did = GhostPeerResolver.dialogIdFromInputChannel(ch);
            int maxId = MappedReflect.getInt(req, "TLRPC$TL_channels_readHistory", "max_id");
            return new RpcInfo(Kind.READ_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, ch, false, false, 0, maxId, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY, "TL_messages_readEncryptedHistory")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readEncryptedHistory", "peer");
            long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
            int maxDate = MappedReflect.getInt(req, "TLRPC$TL_messages_readEncryptedHistory", "max_date");
            return new RpcInfo(Kind.READ_ENCRYPTED_HISTORY, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, maxDate, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS, "TL_messages_readMessageContents")) {
            Object ids = MappedReflect.getObject(req, "TLRPC$TL_messages_readMessageContents", "id");
            long did = GhostPeerResolver.dialogIdFromMessageContentsIds(account, ids);
            return new RpcInfo(Kind.READ_CONTENTS, did, GhostPolicy.ChatScope.UNKNOWN, null, false, false,
                    0, 0, false, 0, copyPositiveIntIds(ids));
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS, "TL_channels_readMessageContents")) {
            Object ch = MappedReflect.getObject(req, "TLRPC$TL_channels_readMessageContents", "channel");
            Object ids = MappedReflect.getObject(req, "TLRPC$TL_channels_readMessageContents", "id");
            long did = GhostPeerResolver.dialogIdFromInputChannel(ch);
            return new RpcInfo(Kind.READ_CONTENTS, did, GhostPolicy.ChatScope.UNKNOWN, ch, false, false,
                    0, 0, false, 0, copyPositiveIntIds(ids));
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_DISCUSSION, "TL_messages_readDiscussion")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readDiscussion", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            int msgId = MappedReflect.getInt(req, "TLRPC$TL_messages_readDiscussion", "msg_id", 0);
            int readMaxId = MappedReflect.getInt(req, "TLRPC$TL_messages_readDiscussion", "read_max_id", 0);
            return new RpcInfo(Kind.READ_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, readMaxId, false, msgId);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_MENTIONS, "TL_messages_readMentions")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readMentions", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.READ_SUBCOUNTER, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, true, 1, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_REACTIONS, "TL_messages_readReactions")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readReactions", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.READ_SUBCOUNTER, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, true, 2, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_POLL_VOTES, "TL_messages_readPollVotes")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readPollVotes", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.READ_SUBCOUNTER, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, true, 3, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_READ_SAVED_HISTORY, "TL_messages_readSavedHistory")) {
            Object parentPeer = MappedReflect.getObject(req, "TLRPC$TL_messages_readSavedHistory", "parent_peer");
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readSavedHistory", "peer");
            long parentDid = GhostPeerResolver.dialogIdFromInputPeer(parentPeer, account);
            long peerDid = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            long did = parentDid != 0L ? parentDid : peerDid;
            return new RpcInfo(Kind.READ_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
        }

        // 3. Typing & upload/recording status
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SET_TYPING, "TL_messages_setTyping")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_setTyping", "peer");
            Object action = MappedReflect.getObject(req, "TLRPC$TL_messages_setTyping", "action");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            Kind typingKind = classifyTypingAction(action);
            return new RpcInfo(typingKind, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING, "TL_messages_setEncryptedTyping")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_setEncryptedTyping", "peer");
            long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
            return new RpcInfo(Kind.TYPING_TEXT, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, 0, false);
        }

        // 4. Story views
        if (ClassLoad.isTlInstance(req, ClassNames.TL_STORIES_READ_STORIES, "TL_stories_readStories")) {
            Object peer = MappedReflect.getObject(req, "TL_stories$TL_stories_readStories", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.STORY_VIEW, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS, "TL_stories_incrementStoryViews")) {
            Object peer = MappedReflect.getObject(req, "TL_stories$TL_stories_incrementStoryViews", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.STORY_VIEW, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
        }

        // 5. Outgoing user messages & reactions (triggers MarkReadAfterSend / MarkReadOnReaction + SendOffline)
        String sendKey = matchCloudMessageSendKey(req);
        if (sendKey != null) {
            String peerField = "TLRPC$TL_messages_forwardMessages".equals(sendKey) ? "to_peer" : "peer";
            Object peer = MappedReflect.getObject(req, sendKey, peerField);
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            int topMsgId = extractReplyToTopMsgId(req);
            return new RpcInfo(Kind.OUTGOING_MESSAGE, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false, topMsgId);
        }
        String reactionKey = matchReactionSendKey(req);
        if (reactionKey != null) {
            Object peer = MappedReflect.getObject(req, reactionKey, "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.OUTGOING_REACTION, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_ENCRYPTED, "TL_messages_sendEncrypted")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_sendEncrypted", "peer");
            long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
            return new RpcInfo(Kind.OUTGOING_MESSAGE, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_ENCRYPTED_FILE, "TL_messages_sendEncryptedFile")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_sendEncryptedFile", "peer");
            long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
            return new RpcInfo(Kind.OUTGOING_MESSAGE, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, 0, false);
        }

        // 6. Dialog cleanup (deleteHistory / leaveChannel)
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_DELETE_HISTORY, "TL_messages_deleteHistory")) {
            Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_deleteHistory", "peer");
            long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            return new RpcInfo(Kind.DIALOG_CLEANUP, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_LEAVE_CHANNEL, "TL_channels_leaveChannel")) {
            Object ch = MappedReflect.getObject(req, "TLRPC$TL_channels_leaveChannel", "channel");
            long did = GhostPeerResolver.dialogIdFromInputChannel(ch);
            return new RpcInfo(Kind.DIALOG_CLEANUP, did, GhostPolicy.ChatScope.UNKNOWN, ch, false, false, 0, 0, false);
        }

        // 7. Dialog sync (watermark reconciliation)
        if (isDialogSyncRequest(req)) {
            return new RpcInfo(Kind.DIALOG_SYNC, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, false);
        }

        // 8. Other server-side online-triggering activities (never blocked, only bounced offline when HideOnline is ON)
        if (isOnlineActivityRequest(req)) {
            return new RpcInfo(Kind.ONLINE_ACTIVITY, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, false);
        }

        return NONE;
    }

    private static List<Integer> copyPositiveIntIds(Object idsObj) {
        if (!(idsObj instanceof List<?>)) return null;
        List<?> raw = (List<?>) idsObj;
        if (raw.isEmpty()) return null;
        List<Integer> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Integer) {
                int mid = (Integer) item;
                if (mid > 0) out.add(mid);
            }
        }
        return out.isEmpty() ? null : out;
    }

    static Kind classifyTypingAction(Object action) {
        if (action == null) return Kind.TYPING_TEXT;
        if (ClassLoad.isTlInstance(action, ClassNames.TL_SEND_MESSAGE_CANCEL_ACTION, "TL_sendMessageCancelAction")) {
            return Kind.TYPING_CANCEL;
        }
        if (ClassLoad.isTlInstance(action, ClassNames.TL_SEND_MESSAGE_TYPING_ACTION, "TL_sendMessageTypingAction")) {
            return Kind.TYPING_TEXT;
        }
        if (ClassLoad.isTlInstance(action, ClassNames.TL_SEND_MESSAGE_RECORD_AUDIO_ACTION, "TL_sendMessageRecordAudioAction")
                || ClassLoad.isTlInstance(action, ClassNames.TL_SEND_MESSAGE_RECORD_VIDEO_ACTION, "TL_sendMessageRecordVideoAction")
                || ClassLoad.isTlInstance(action, ClassNames.TL_SEND_MESSAGE_RECORD_ROUND_ACTION, "TL_sendMessageRecordRoundAction")) {
            return Kind.TYPING_RECORDING;
        }
        return Kind.TYPING_MEDIA;
    }

    private static String matchCloudMessageSendKey(Object req) {
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_MESSAGE, "TL_messages_sendMessage")) {
            return "TLRPC$TL_messages_sendMessage";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_MEDIA, "TL_messages_sendMedia")) {
            return "TLRPC$TL_messages_sendMedia";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA, "TL_messages_sendMultiMedia")) {
            return "TLRPC$TL_messages_sendMultiMedia";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_FORWARD_MESSAGES, "TL_messages_forwardMessages")) {
            return "TLRPC$TL_messages_forwardMessages";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_INLINE_BOT_RESULT, "TL_messages_sendInlineBotResult")) {
            return "TLRPC$TL_messages_sendInlineBotResult";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_EDIT_MESSAGE, "TL_messages_editMessage")) {
            return "TLRPC$TL_messages_editMessage";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_VOTE, "TL_messages_sendVote")) {
            return "TLRPC$TL_messages_sendVote";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_SCHEDULED_MESSAGES, "TL_messages_sendScheduledMessages")) {
            return "TLRPC$TL_messages_sendScheduledMessages";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_QUICK_REPLY_MESSAGES, "TL_messages_sendQuickReplyMessages")) {
            return "TLRPC$TL_messages_sendQuickReplyMessages";
        }
        return null;
    }

    private static String matchReactionSendKey(Object req) {
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_REACTION, "TL_messages_sendReaction")) {
            return "TLRPC$TL_messages_sendReaction";
        }
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEND_PAID_REACTION, "TL_messages_sendPaidReaction")) {
            return "TLRPC$TL_messages_sendPaidReaction";
        }
        return null;
    }

    private static boolean isDialogSyncRequest(Object req) {
        return ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_GET_DIALOGS, "TL_messages_getDialogs")
                || ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_GET_PINNED_DIALOGS, "TL_messages_getPinnedDialogs")
                || ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_GET_PEER_DIALOGS, "TL_messages_getPeerDialogs")
                || ClassLoad.isTlInstance(req, ClassNames.TL_UPDATES_GET_CHANNEL_DIFFERENCE, "TL_updates_getChannelDifference")
                || ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_GET_FULL_CHANNEL, "TL_channels_getFullChannel");
    }

    private static boolean isOnlineActivityRequest(Object req) {
        return ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_MARK_DIALOG_UNREAD, "TL_messages_markDialogUnread")
                || ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_UPDATE_PINNED_MESSAGE, "TL_messages_updatePinnedMessage")
                || ClassLoad.isTlInstance(req, ClassNames.TL_STORIES_SEND_STORY, "TL_stories_sendStory")
                || ClassLoad.isTlInstance(req, ClassNames.TL_STORIES_SEND_REACTION, "TL_stories_sendReaction")
                || ClassLoad.isTlInstance(req, ClassNames.TL_PHONE_REQUEST_CALL, "TL_phone$requestCall")
                || ClassLoad.isTlInstance(req, ClassNames.TL_PHONE_ACCEPT_CALL, "TL_phone$acceptCall")
                || ClassLoad.isTlInstance(req, ClassNames.TL_PHONE_CONFIRM_CALL, "TL_phone$confirmCall")
                || ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_CREATE_CHAT, "TL_messages_createChat")
                || ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_CREATE_CHANNEL, "TL_channels_createChannel");
    }

    static void recordBlockedDiscussionTopic(int account, long dialogId, int topMsgId) {
        if (dialogId == 0L || topMsgId <= 0) return;
        if (BLOCKED_DISCUSSION_TOP_IDS.size() >= MAX_BLOCKED_DISCUSSIONS) {
            BLOCKED_DISCUSSION_TOP_IDS.clear();
        }
        BLOCKED_DISCUSSION_TOP_IDS.put(account + ":" + dialogId, topMsgId);
    }

    static int getBlockedDiscussionTopic(int account, long dialogId) {
        if (dialogId == 0L) return 0;
        Integer v = BLOCKED_DISCUSSION_TOP_IDS.get(account + ":" + dialogId);
        return v != null ? v : 0;
    }

    static void clearBlockedDiscussionTopic(int account, long dialogId) {
        if (dialogId == 0L) return;
        BLOCKED_DISCUSSION_TOP_IDS.remove(account + ":" + dialogId);
    }

    static void clearBlockedDiscussionTopicsForTests() {
        BLOCKED_DISCUSSION_TOP_IDS.clear();
    }

    static int extractReplyToTopMsgId(Object req) {
        if (req == null) return 0;
        Object replyTo = readFieldValue(req, "reply_to");
        if (replyTo != null) {
            int topId = readIntFieldValue(replyTo, "top_msg_id");
            if (topId > 0) return topId;
        }
        return readIntFieldValue(req, "top_msg_id");
    }

    private static Object readFieldValue(Object target, String fieldName) {
        try {
            Field f = ReflectHelper.findFieldIfExists(target.getClass(), fieldName);
            if (f != null && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                return f.get(target);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int readIntFieldValue(Object target, String fieldName) {
        try {
            Field f = ReflectHelper.findFieldIfExists(target.getClass(), fieldName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                f.setAccessible(true);
                int v = f.getInt(target);
                return v > 0 ? v : 0;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    static boolean isReadKind(Kind kind) {
        return kind == Kind.READ_HISTORY
                || kind == Kind.READ_ENCRYPTED_HISTORY
                || kind == Kind.READ_CONTENTS
                || kind == Kind.READ_SUBCOUNTER;
    }
}
