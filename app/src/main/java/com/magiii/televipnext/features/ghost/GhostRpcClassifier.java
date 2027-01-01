package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.TlClassDispatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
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
        READ_SAVED_HISTORY,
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
            case READ_SAVED_HISTORY:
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
    private static volatile boolean hasAllowedRequests = false;
    private static final int MAX_ALLOWLIST_SIZE = 128;

    private enum RpcRule {
        ONLINE_STATUS,
        READ_HISTORY_MSG,
        READ_HISTORY_CH,
        READ_ENCRYPTED_HISTORY,
        READ_CONTENTS_MSG,
        READ_CONTENTS_CH,
        READ_DISCUSSION,
        READ_MENTIONS,
        READ_REACTIONS,
        READ_POLL_VOTES,
        READ_SAVED_HISTORY,
        SET_TYPING,
        SET_ENCRYPTED_TYPING,
        STORY_READ,
        STORY_INCREMENT,
        SEND_MESSAGE,
        SEND_MEDIA,
        SEND_MULTI_MEDIA,
        FORWARD_MESSAGES,
        SEND_INLINE_BOT_RESULT,
        EDIT_MESSAGE,
        SEND_VOTE,
        SEND_SCHEDULED_MESSAGES,
        SEND_QUICK_REPLY_MESSAGES,
        SEND_REACTION,
        SEND_PAID_REACTION,
        SEND_ENCRYPTED,
        SEND_ENCRYPTED_FILE,
        DELETE_HISTORY,
        LEAVE_CHANNEL,
        DIALOG_SYNC,
        ONLINE_ACTIVITY
    }

    private static final TlClassDispatch<RpcRule> RPC_DISPATCH = TlClassDispatch.<RpcRule>builder()
            .add(ClassNames.TL_ACCOUNT_UPDATE_STATUS, "TL_account$updateStatus", RpcRule.ONLINE_STATUS)
            .add(ClassNames.TL_MESSAGES_READ_HISTORY, "TL_messages_readHistory", RpcRule.READ_HISTORY_MSG)
            .add(ClassNames.TL_CHANNELS_READ_HISTORY, "TL_channels_readHistory", RpcRule.READ_HISTORY_CH)
            .add(ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY, "TL_messages_readEncryptedHistory", RpcRule.READ_ENCRYPTED_HISTORY)
            .add(ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS, "TL_messages_readMessageContents", RpcRule.READ_CONTENTS_MSG)
            .add(ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS, "TL_channels_readMessageContents", RpcRule.READ_CONTENTS_CH)
            .add(ClassNames.TL_MESSAGES_READ_DISCUSSION, "TL_messages_readDiscussion", RpcRule.READ_DISCUSSION)
            .add(ClassNames.TL_MESSAGES_READ_MENTIONS, "TL_messages_readMentions", RpcRule.READ_MENTIONS)
            .add(ClassNames.TL_MESSAGES_READ_REACTIONS, "TL_messages_readReactions", RpcRule.READ_REACTIONS)
            .add(ClassNames.TL_MESSAGES_READ_POLL_VOTES, "TL_messages_readPollVotes", RpcRule.READ_POLL_VOTES)
            .add(ClassNames.TL_MESSAGES_READ_SAVED_HISTORY, "TL_messages_readSavedHistory", RpcRule.READ_SAVED_HISTORY)
            .add(ClassNames.TL_MESSAGES_SET_TYPING, "TL_messages_setTyping", RpcRule.SET_TYPING)
            .add(ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING, "TL_messages_setEncryptedTyping", RpcRule.SET_ENCRYPTED_TYPING)
            .add(ClassNames.TL_STORIES_READ_STORIES, "TL_stories_readStories", RpcRule.STORY_READ)
            .add(ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS, "TL_stories_incrementStoryViews", RpcRule.STORY_INCREMENT)
            .add(ClassNames.TL_MESSAGES_SEND_MESSAGE, "TL_messages_sendMessage", RpcRule.SEND_MESSAGE)
            .add(ClassNames.TL_MESSAGES_SEND_MEDIA, "TL_messages_sendMedia", RpcRule.SEND_MEDIA)
            .add(ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA, "TL_messages_sendMultiMedia", RpcRule.SEND_MULTI_MEDIA)
            .add(ClassNames.TL_MESSAGES_FORWARD_MESSAGES, "TL_messages_forwardMessages", RpcRule.FORWARD_MESSAGES)
            .add(ClassNames.TL_MESSAGES_SEND_INLINE_BOT_RESULT, "TL_messages_sendInlineBotResult", RpcRule.SEND_INLINE_BOT_RESULT)
            .add(ClassNames.TL_MESSAGES_EDIT_MESSAGE, "TL_messages_editMessage", RpcRule.EDIT_MESSAGE)
            .add(ClassNames.TL_MESSAGES_SEND_VOTE, "TL_messages_sendVote", RpcRule.SEND_VOTE)
            .add(ClassNames.TL_MESSAGES_SEND_SCHEDULED_MESSAGES, "TL_messages_sendScheduledMessages", RpcRule.SEND_SCHEDULED_MESSAGES)
            .add(ClassNames.TL_MESSAGES_SEND_QUICK_REPLY_MESSAGES, "TL_messages_sendQuickReplyMessages", RpcRule.SEND_QUICK_REPLY_MESSAGES)
            .add(ClassNames.TL_MESSAGES_SEND_REACTION, "TL_messages_sendReaction", RpcRule.SEND_REACTION)
            .add(ClassNames.TL_MESSAGES_SEND_PAID_REACTION, "TL_messages_sendPaidReaction", RpcRule.SEND_PAID_REACTION)
            .add(ClassNames.TL_MESSAGES_SEND_ENCRYPTED, "TL_messages_sendEncrypted", RpcRule.SEND_ENCRYPTED)
            .add(ClassNames.TL_MESSAGES_SEND_ENCRYPTED_FILE, "TL_messages_sendEncryptedFile", RpcRule.SEND_ENCRYPTED_FILE)
            .add(ClassNames.TL_MESSAGES_DELETE_HISTORY, "TL_messages_deleteHistory", RpcRule.DELETE_HISTORY)
            .add(ClassNames.TL_CHANNELS_LEAVE_CHANNEL, "TL_channels_leaveChannel", RpcRule.LEAVE_CHANNEL)
            .add(ClassNames.TL_MESSAGES_GET_DIALOGS, "TL_messages_getDialogs", RpcRule.DIALOG_SYNC)
            .add(ClassNames.TL_MESSAGES_GET_PINNED_DIALOGS, "TL_messages_getPinnedDialogs", RpcRule.DIALOG_SYNC)
            .add(ClassNames.TL_MESSAGES_GET_PEER_DIALOGS, "TL_messages_getPeerDialogs", RpcRule.DIALOG_SYNC)
            .add(ClassNames.TL_UPDATES_GET_CHANNEL_DIFFERENCE, "TL_updates_getChannelDifference", RpcRule.DIALOG_SYNC)
            .add(ClassNames.TL_CHANNELS_GET_FULL_CHANNEL, "TL_channels_getFullChannel", RpcRule.DIALOG_SYNC)
            .add(ClassNames.TL_MESSAGES_MARK_DIALOG_UNREAD, "TL_messages_markDialogUnread", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_MESSAGES_UPDATE_PINNED_MESSAGE, "TL_messages_updatePinnedMessage", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_STORIES_SEND_STORY, "TL_stories_sendStory", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_STORIES_SEND_REACTION, "TL_stories_sendReaction", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_PHONE_REQUEST_CALL, "TL_phone$requestCall", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_PHONE_ACCEPT_CALL, "TL_phone$acceptCall", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_PHONE_CONFIRM_CALL, "TL_phone$confirmCall", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_MESSAGES_CREATE_CHAT, "TL_messages_createChat", RpcRule.ONLINE_ACTIVITY)
            .add(ClassNames.TL_CHANNELS_CREATE_CHANNEL, "TL_channels_createChannel", RpcRule.ONLINE_ACTIVITY)
            .build();

    private static final TlClassDispatch<Kind> TYPING_ACTION_DISPATCH = TlClassDispatch.<Kind>builder()
            .add(ClassNames.TL_SEND_MESSAGE_CANCEL_ACTION, "TL_sendMessageCancelAction", Kind.TYPING_CANCEL)
            .add(ClassNames.TL_SEND_MESSAGE_TYPING_ACTION, "TL_sendMessageTypingAction", Kind.TYPING_TEXT)
            .add(ClassNames.TL_SEND_MESSAGE_RECORD_AUDIO_ACTION, "TL_sendMessageRecordAudioAction", Kind.TYPING_RECORDING)
            .add(ClassNames.TL_SEND_MESSAGE_RECORD_VIDEO_ACTION, "TL_sendMessageRecordVideoAction", Kind.TYPING_RECORDING)
            .add(ClassNames.TL_SEND_MESSAGE_RECORD_ROUND_ACTION, "TL_sendMessageRecordRoundAction", Kind.TYPING_RECORDING)
            .build();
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
            hasAllowedRequests = true;
        }
    }

    public static boolean consumeAllowedRequest(Object req) {
        if (req == null || !hasAllowedRequests) return false;
        synchronized (ALLOWED_REQUESTS) {
            boolean removed = ALLOWED_REQUESTS.remove(req);
            hasAllowedRequests = !ALLOWED_REQUESTS.isEmpty();
            return removed;
        }
    }

    /**
     * Briefly permits native read-receipt RPCs for {@code dialogId} on {@code account} (e.g. when
     * the user explicitly taps "Mark as Read" on selected dialogs in {@code DialogsActivity}).
     */
    public static void allowDialogReadBriefly(int account, long dialogId, long durationMs) {
        if (dialogId == 0L || durationMs <= 0L) return;
        long now = System.currentTimeMillis();
        if (BRIEF_ALLOWED_READ_DIALOGS.size() >= MAX_ALLOWLIST_SIZE) {
            BRIEF_ALLOWED_READ_DIALOGS.entrySet().removeIf(e -> e.getValue() == null || now > e.getValue());
            if (BRIEF_ALLOWED_READ_DIALOGS.size() >= MAX_ALLOWLIST_SIZE) {
                BRIEF_ALLOWED_READ_DIALOGS.clear();
            }
        }
        BRIEF_ALLOWED_READ_DIALOGS.put(account + ":" + dialogId, now + durationMs);
    }

    static int getBriefAllowedReadCountForTest() {
        return BRIEF_ALLOWED_READ_DIALOGS.size();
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
        RpcRule rule = RPC_DISPATCH.classify(req);
        if (rule == null) return NONE;

        switch (rule) {
            case ONLINE_STATUS: {
                boolean offline = MappedReflect.getBoolean(req, "TL_account$updateStatus", "offline");
                return new RpcInfo(Kind.ONLINE_STATUS, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, offline);
            }
            case READ_HISTORY_MSG: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readHistory", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                int maxId = MappedReflect.getInt(req, "TLRPC$TL_messages_readHistory", "max_id");
                long selfId = resolveSelfUserId(account);
                Kind kind = (did > 0L && selfId > 0L && did == selfId)
                        ? Kind.READ_SAVED_HISTORY
                        : Kind.READ_HISTORY;
                return new RpcInfo(kind, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, maxId, false);
            }
            case READ_HISTORY_CH: {
                Object ch = MappedReflect.getObject(req, "TLRPC$TL_channels_readHistory", "channel");
                long did = GhostPeerResolver.dialogIdFromInputChannel(ch);
                int maxId = MappedReflect.getInt(req, "TLRPC$TL_channels_readHistory", "max_id");
                return new RpcInfo(Kind.READ_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, ch, false, false, 0, maxId, false);
            }
            case READ_ENCRYPTED_HISTORY: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readEncryptedHistory", "peer");
                long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
                int maxDate = MappedReflect.getInt(req, "TLRPC$TL_messages_readEncryptedHistory", "max_date");
                return new RpcInfo(Kind.READ_ENCRYPTED_HISTORY, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, maxDate, false);
            }
            case READ_CONTENTS_MSG: {
                Object ids = MappedReflect.getObject(req, "TLRPC$TL_messages_readMessageContents", "id");
                long did = GhostPeerResolver.dialogIdFromMessageContentsIds(account, ids);
                return new RpcInfo(Kind.READ_CONTENTS, did, GhostPolicy.ChatScope.UNKNOWN, null, false, false,
                        0, 0, false, 0, copyPositiveIntIds(ids));
            }
            case READ_CONTENTS_CH: {
                Object ch = MappedReflect.getObject(req, "TLRPC$TL_channels_readMessageContents", "channel");
                Object ids = MappedReflect.getObject(req, "TLRPC$TL_channels_readMessageContents", "id");
                long did = GhostPeerResolver.dialogIdFromInputChannel(ch);
                return new RpcInfo(Kind.READ_CONTENTS, did, GhostPolicy.ChatScope.UNKNOWN, ch, false, false,
                        0, 0, false, 0, copyPositiveIntIds(ids));
            }
            case READ_DISCUSSION: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readDiscussion", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                int msgId = MappedReflect.getInt(req, "TLRPC$TL_messages_readDiscussion", "msg_id", 0);
                int readMaxId = MappedReflect.getInt(req, "TLRPC$TL_messages_readDiscussion", "read_max_id", 0);
                return new RpcInfo(Kind.READ_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, readMaxId, false, msgId);
            }
            case READ_MENTIONS: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readMentions", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.READ_SUBCOUNTER, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, true, 1, 0, false);
            }
            case READ_REACTIONS: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readReactions", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.READ_SUBCOUNTER, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, true, 2, 0, false);
            }
            case READ_POLL_VOTES: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readPollVotes", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.READ_SUBCOUNTER, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, true, 3, 0, false);
            }
            case READ_SAVED_HISTORY: {
                Object parentPeer = MappedReflect.getObject(req, "TLRPC$TL_messages_readSavedHistory", "parent_peer");
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_readSavedHistory", "peer");
                long parentDid = GhostPeerResolver.dialogIdFromInputPeer(parentPeer, account);
                long peerDid = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                long did = parentDid != 0L ? parentDid : peerDid;
                return new RpcInfo(Kind.READ_SAVED_HISTORY, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
            }
            case SET_TYPING: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_setTyping", "peer");
                Object action = MappedReflect.getObject(req, "TLRPC$TL_messages_setTyping", "action");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                Kind typingKind = classifyTypingAction(action);
                return new RpcInfo(typingKind, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
            }
            case SET_ENCRYPTED_TYPING: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_setEncryptedTyping", "peer");
                long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
                return new RpcInfo(Kind.TYPING_TEXT, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, 0, false);
            }
            case STORY_READ: {
                Object peer = MappedReflect.getObject(req, "TL_stories$TL_stories_readStories", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.STORY_VIEW, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
            }
            case STORY_INCREMENT: {
                Object peer = MappedReflect.getObject(req, "TL_stories$TL_stories_incrementStoryViews", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.STORY_VIEW, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
            }
            case SEND_MESSAGE:
            case SEND_MEDIA:
            case SEND_MULTI_MEDIA:
            case FORWARD_MESSAGES:
            case SEND_INLINE_BOT_RESULT:
            case EDIT_MESSAGE:
            case SEND_VOTE:
            case SEND_SCHEDULED_MESSAGES:
            case SEND_QUICK_REPLY_MESSAGES: {
                String sendKey = sendKeyForRule(rule);
                String peerField = rule == RpcRule.FORWARD_MESSAGES ? "to_peer" : "peer";
                Object peer = MappedReflect.getObject(req, sendKey, peerField);
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                int topMsgId = extractReplyToTopMsgId(req);
                return new RpcInfo(Kind.OUTGOING_MESSAGE, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false, topMsgId);
            }
            case SEND_REACTION:
            case SEND_PAID_REACTION: {
                String reactionKey = rule == RpcRule.SEND_REACTION
                        ? "TLRPC$TL_messages_sendReaction"
                        : "TLRPC$TL_messages_sendPaidReaction";
                Object peer = MappedReflect.getObject(req, reactionKey, "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.OUTGOING_REACTION, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
            }
            case SEND_ENCRYPTED: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_sendEncrypted", "peer");
                long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
                return new RpcInfo(Kind.OUTGOING_MESSAGE, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, 0, false);
            }
            case SEND_ENCRYPTED_FILE: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_sendEncryptedFile", "peer");
                long did = GhostPeerResolver.dialogIdFromInputEncryptedChat(peer);
                return new RpcInfo(Kind.OUTGOING_MESSAGE, did, GhostPolicy.ChatScope.SECRET, peer, true, false, 0, 0, false);
            }
            case DELETE_HISTORY: {
                Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_deleteHistory", "peer");
                long did = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                return new RpcInfo(Kind.DIALOG_CLEANUP, did, GhostPolicy.ChatScope.UNKNOWN, peer, false, false, 0, 0, false);
            }
            case LEAVE_CHANNEL: {
                Object ch = MappedReflect.getObject(req, "TLRPC$TL_channels_leaveChannel", "channel");
                long did = GhostPeerResolver.dialogIdFromInputChannel(ch);
                return new RpcInfo(Kind.DIALOG_CLEANUP, did, GhostPolicy.ChatScope.UNKNOWN, ch, false, false, 0, 0, false);
            }
            case DIALOG_SYNC:
                return new RpcInfo(Kind.DIALOG_SYNC, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, false);
            case ONLINE_ACTIVITY:
                return new RpcInfo(Kind.ONLINE_ACTIVITY, 0L, GhostPolicy.ChatScope.UNKNOWN, null, false, false, 0, 0, false);
            default:
                return NONE;
        }
    }

    private static String sendKeyForRule(RpcRule rule) {
        switch (rule) {
            case SEND_MESSAGE: return "TLRPC$TL_messages_sendMessage";
            case SEND_MEDIA: return "TLRPC$TL_messages_sendMedia";
            case SEND_MULTI_MEDIA: return "TLRPC$TL_messages_sendMultiMedia";
            case FORWARD_MESSAGES: return "TLRPC$TL_messages_forwardMessages";
            case SEND_INLINE_BOT_RESULT: return "TLRPC$TL_messages_sendInlineBotResult";
            case EDIT_MESSAGE: return "TLRPC$TL_messages_editMessage";
            case SEND_VOTE: return "TLRPC$TL_messages_sendVote";
            case SEND_SCHEDULED_MESSAGES: return "TLRPC$TL_messages_sendScheduledMessages";
            case SEND_QUICK_REPLY_MESSAGES: return "TLRPC$TL_messages_sendQuickReplyMessages";
            default: return "TLRPC$TL_messages_sendMessage";
        }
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
        Kind matched = TYPING_ACTION_DISPATCH.classify(action);
        return matched != null ? matched : Kind.TYPING_MEDIA;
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

    static long resolveSelfUserId(int account) {
        try {
            UserConfig uc = UserConfig.getInstance(account);
            return uc != null ? uc.getClientUserId() : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    static boolean isReadKind(Kind kind) {
        return kind == Kind.READ_HISTORY
                || kind == Kind.READ_ENCRYPTED_HISTORY
                || kind == Kind.READ_CONTENTS
                || kind == Kind.READ_SUBCOUNTER
                || kind == Kind.READ_SAVED_HISTORY;
    }
}
