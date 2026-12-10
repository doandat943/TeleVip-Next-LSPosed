package com.magiii.televipnext.features.other;

import android.text.TextUtils;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.TimeZone;

/**
 * Builds copy-forward attribution headers, resolves forwarded senders, and clones/shifts Telegram MessageEntity lists.
 */
final class ForwardAsCopyAttribution {

    private ForwardAsCopyAttribution() {}

    static final class ResolvedHeader {
        final CopyAttributionFormatter.FormattedHeader header;
        final Object mc;
        final Object senderUser;

        ResolvedHeader(CopyAttributionFormatter.FormattedHeader header, Object mc, Object senderUser) {
            this.header = header;
            this.mc = mc;
            this.senderUser = senderUser;
        }
    }

    static final class ResolvedSender {
        final String name;
        final String url;
        final Object user;

        ResolvedSender(String name, String url, Object user) {
            this.name = name;
            this.url = url;
            this.user = user;
        }
    }

    static boolean isEmptyStr(String s) {
        return s == null || s.isEmpty();
    }

    static ResolvedSender resolveForwardedSender(Object mc, Object fwdFrom) {
        if (fwdFrom == null) return null;
        Object fromPeer = ForwardAsCopyHelper.getMappedField(fwdFrom, "TLRPC$MessageFwdHeader", "from_id");
        if (fromPeer != null) {
            long fwdUserId = ForwardAsCopyHelper.getMappedLongField(fromPeer, "TLRPC$Peer", "user_id");
            long fwdChannelId = ForwardAsCopyHelper.getMappedLongField(fromPeer, "TLRPC$Peer", "channel_id");
            long fwdChatId = ForwardAsCopyHelper.getMappedLongField(fromPeer, "TLRPC$Peer", "chat_id");
            if (fwdUserId != 0L) {
                Object fwdUser = ForwardAsCopyHelper.getUserById(mc, fwdUserId);
                String name = formatUserName(fwdUser, fwdUserId);
                String su = getActiveUsername(fwdUser, "TLRPC$User");
                String url = !isEmptyStr(su) ? ("https://t.me/" + su) : null;
                return new ResolvedSender(name, url, fwdUser);
            }
            if (fwdChannelId != 0L) {
                Object fwdChat = ForwardAsCopyHelper.getChatById(mc, fwdChannelId);
                if (fwdChat != null) {
                    String title = ForwardAsCopyHelper.getMappedStringField(fwdChat, "TLRPC$Chat", "title");
                    String scu = getActiveUsername(fwdChat, "TLRPC$Chat");
                    String url = !isEmptyStr(scu) ? ("https://t.me/" + scu) : null;
                    if (!isEmptyStr(title)) {
                        return new ResolvedSender(title, url, null);
                    }
                }
                String fwdPostAuthor = ForwardAsCopyHelper.getMappedStringField(fwdFrom, "TLRPC$MessageFwdHeader", "post_author");
                if (!isEmptyStr(fwdPostAuthor)) {
                    return new ResolvedSender(fwdPostAuthor, null, null);
                }
            }
            if (fwdChatId != 0L) {
                Object fwdChat = ForwardAsCopyHelper.getChatById(mc, fwdChatId);
                if (fwdChat != null) {
                    String title = ForwardAsCopyHelper.getMappedStringField(fwdChat, "TLRPC$Chat", "title");
                    if (!isEmptyStr(title)) {
                        return new ResolvedSender(title, null, null);
                    }
                }
            }
        }
        String fromName = ForwardAsCopyHelper.getMappedStringField(fwdFrom, "TLRPC$MessageFwdHeader", "from_name");
        if (!isEmptyStr(fromName)) {
            String trimmed = fromName.trim();
            if (!trimmed.isEmpty()) {
                return new ResolvedSender(trimmed, null, null);
            }
        }
        return null;
    }

    static ResolvedHeader buildAttribution(
            int account,
            Object msgObj,
            Object owner,
            boolean forwardFromMyName,
            CopyAttributionFormatter.Config attrConfig) {
        if (forwardFromMyName || attrConfig == null || !attrConfig.enabled) {
            return null;
        }
        long did = ForwardAsCopyHelper.getMessageDialogId(msgObj, owner);
        if (did == 0L) return null;

        int msgId = ForwardAsCopyHelper.getMappedIntField(owner, "TLRPC$Message", "id");
        long dateEpochSec = ForwardAsCopyHelper.getMappedLongOrIntField(owner, "TLRPC$Message", "date");
        Object fwdFrom = ForwardAsCopyHelper.getMappedField(owner, "TLRPC$Message", "fwd_from");
        if (dateEpochSec <= 0L && fwdFrom != null) {
            dateEpochSec = ForwardAsCopyHelper.getMappedLongOrIntField(fwdFrom, "TLRPC$MessageFwdHeader", "date");
        }
        String chatTitle = null;
        String messageUrl = null;
        String senderName = null;
        String senderUrl = null;
        Object senderUser = null;
        Object mc = null;

        try {
            MessagesController mcWrapper = MessagesController.getInstance(account);
            mc = mcWrapper != null ? mcWrapper.getMessagesControllerObject() : null;
            ResolvedSender fwdSender = resolveForwardedSender(mc, fwdFrom);

            if (did < 0) {
                long chatAbsId = -did;
                Object chat = ForwardAsCopyHelper.getChatById(mc, chatAbsId);
                if (chat != null) {
                    chatTitle = ForwardAsCopyHelper.getMappedStringField(chat, "TLRPC$Chat", "title");
                }

                String chatUsername = getActiveUsername(chat, "TLRPC$Chat");
                Object peerId = ForwardAsCopyHelper.getMappedField(owner, "TLRPC$Message", "peer_id");
                long channelId = peerId != null ? ForwardAsCopyHelper.getMappedLongField(peerId, "TLRPC$Peer", "channel_id") : 0L;
                if (channelId == 0L && chat != null
                        && (ForwardAsCopyHelper.getMappedBooleanField(chat, "TLRPC$Chat", "megagroup")
                        || ForwardAsCopyHelper.getMappedBooleanField(chat, "TLRPC$Chat", "broadcast"))) {
                    channelId = chatAbsId;
                }

                int topicId = 0;
                Object replyTo = ForwardAsCopyHelper.getMappedField(owner, "TLRPC$Message", "reply_to");
                if (replyTo != null && ForwardAsCopyHelper.getMappedBooleanField(replyTo, "TLRPC$MessageReplyHeader", "forum_topic")) {
                    topicId = ForwardAsCopyHelper.getMappedIntField(replyTo, "TLRPC$MessageReplyHeader", "reply_to_top_id");
                    if (topicId <= 0) {
                        topicId = ForwardAsCopyHelper.getMappedIntField(replyTo, "TLRPC$MessageReplyHeader", "reply_to_msg_id");
                    }
                }

                if (msgId > 0) {
                    if (!TextUtils.isEmpty(chatUsername)) {
                        messageUrl = topicId > 0
                                ? ("https://t.me/" + chatUsername + "/" + topicId + "/" + msgId)
                                : ("https://t.me/" + chatUsername + "/" + msgId);
                    } else if (channelId > 0L) {
                        messageUrl = topicId > 0
                                ? ("https://t.me/c/" + channelId + "/" + topicId + "/" + msgId)
                                : ("https://t.me/c/" + channelId + "/" + msgId);
                    }
                }

                if (fwdSender != null && !TextUtils.isEmpty(fwdSender.name)) {
                    senderName = fwdSender.name;
                    senderUrl = fwdSender.url;
                    senderUser = fwdSender.user;
                } else {
                    Object fromPeer = ForwardAsCopyHelper.getMappedField(owner, "TLRPC$Message", "from_id");
                    if (fromPeer != null) {
                        long fromUserId = ForwardAsCopyHelper.getMappedLongField(fromPeer, "TLRPC$Peer", "user_id");
                        long fromChannelId = ForwardAsCopyHelper.getMappedLongField(fromPeer, "TLRPC$Peer", "channel_id");
                        if (fromUserId != 0L) {
                            senderUser = ForwardAsCopyHelper.getUserById(mc, fromUserId);
                            senderName = formatUserName(senderUser, fromUserId);
                            String su = getActiveUsername(senderUser, "TLRPC$User");
                            if (!TextUtils.isEmpty(su)) {
                                senderUrl = "https://t.me/" + su;
                            }
                        } else if (fromChannelId != 0L && fromChannelId != chatAbsId) {
                            Object sChat = ForwardAsCopyHelper.getChatById(mc, fromChannelId);
                            if (sChat != null) {
                                senderName = ForwardAsCopyHelper.getMappedStringField(sChat, "TLRPC$Chat", "title");
                                String scu = getActiveUsername(sChat, "TLRPC$Chat");
                                if (!TextUtils.isEmpty(scu)) {
                                    senderUrl = "https://t.me/" + scu;
                                }
                            }
                        }
                    }
                    if (TextUtils.isEmpty(senderName)) {
                        String postAuthor = ForwardAsCopyHelper.getMappedStringField(owner, "TLRPC$Message", "post_author");
                        if (!TextUtils.isEmpty(postAuthor)) {
                            senderName = postAuthor;
                        }
                    }
                }
                if (senderName != null && senderName.equals(chatTitle)) {
                    senderName = null;
                    senderUser = null;
                    senderUrl = null;
                }
            } else {
                if (fwdSender != null && !TextUtils.isEmpty(fwdSender.name)) {
                    senderName = fwdSender.name;
                    senderUrl = fwdSender.url;
                    senderUser = fwdSender.user;
                } else {
                    long senderUserId = did;
                    if (ForwardAsCopyHelper.getMappedBooleanField(owner, "TLRPC$Message", "out")) {
                        try {
                            UserConfig uc = UserConfig.getInstance(account);
                            long selfId = uc != null ? uc.getClientUserId() : 0L;
                            if (selfId != 0L) senderUserId = selfId;
                        } catch (Throwable ignored) {}
                    }
                    senderUser = ForwardAsCopyHelper.getUserById(mc, senderUserId);
                    senderName = formatUserName(senderUser, senderUserId);
                    String su = getActiveUsername(senderUser, "TLRPC$User");
                    if (!TextUtils.isEmpty(su)) {
                        senderUrl = "https://t.me/" + su;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        boolean hasMentionableUser = senderUser != null
                && (senderUrl != null || isValidInputUser(getInputUser(mc, senderUser)));
        CopyAttributionFormatter.SourceMeta meta = new CopyAttributionFormatter.SourceMeta(
                senderName, senderUrl, hasMentionableUser,
                chatTitle, messageUrl, msgId, dateEpochSec, TimeZone.getDefault());
        CopyAttributionFormatter.FormattedHeader formatted = CopyAttributionFormatter.format(attrConfig, meta);
        if (formatted == null) return null;
        return new ResolvedHeader(formatted, mc, hasMentionableUser ? senderUser : null);
    }

    static ArrayList<Object> combineEntities(
            ResolvedHeader resolved,
            CopyAttributionFormatter.ComposedText composed,
            ArrayList<Object> rawEntities,
            boolean includeBodyEntities) {
        ArrayList<Object> result = new ArrayList<>();
        int totalLen = composed != null && composed.text != null ? composed.text.length() : 0;

        if (resolved != null && resolved.header != null && composed != null) {
            for (CopyAttributionFormatter.EntitySpec spec : resolved.header.entities) {
                int off = spec.offset + composed.headerShift;
                int len = Math.min(spec.length, Math.max(0, totalLen - off));
                if (off < 0 || len <= 0) continue;
                Object ent = instantiateEntitySpec(spec, off, len, resolved.mc, resolved.senderUser);
                if (ent != null) {
                    result.add(ent);
                }
            }
        }

        if (includeBodyEntities && rawEntities != null && !rawEntities.isEmpty()
                && composed != null && composed.bodyLimit > 0) {
            ArrayList<Object> shifted = cloneAndShiftEntities(rawEntities, composed.bodyShift, composed.bodyLimit);
            if (shifted != null) {
                result.addAll(shifted);
            }
        }
        return result.isEmpty() ? null : result;
    }

    private static Object instantiateEntitySpec(
            CopyAttributionFormatter.EntitySpec spec,
            int off,
            int len,
            Object mc,
            Object senderUser) {
        switch (spec.kind) {
            case ITALIC:
                return createSimpleEntity(ClassNames.TLRPC_TL_MESSAGE_ENTITY_ITALIC, off, len);
            case BOLD:
                return createSimpleEntity(ClassNames.TLRPC_TL_MESSAGE_ENTITY_BOLD, off, len);
            case BLOCKQUOTE:
                return createSimpleEntity(ClassNames.TLRPC_TL_MESSAGE_ENTITY_BLOCKQUOTE, off, len);
            case TEXT_URL:
                return createTextUrlEntity(off, len, spec.url);
            case MENTION_NAME:
                return (senderUser != null && mc != null)
                        ? createMentionNameEntity(mc, off, len, senderUser)
                        : null;
            default:
                return null;
        }
    }

    private static Object createSimpleEntity(String className, int offset, int length) {
        try {
            Object ent = ClassLoad.newTlInstance(className);
            if (ent == null) return null;
            ForwardAsCopyHelper.setMappedIntField(ent, "TLRPC$MessageEntity", "offset", offset);
            ForwardAsCopyHelper.setMappedIntField(ent, "TLRPC$MessageEntity", "length", length);
            return ent;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String getActiveUsername(Object obj, String ownerKey) {
        if (obj == null) return null;
        String u = ForwardAsCopyHelper.getMappedStringField(obj, ownerKey, "username");
        if (!isEmptyStr(u)) return u;
        ArrayList<Object> list = ForwardAsCopyHelper.getMappedListField(obj, ownerKey, "usernames");
        if (list != null) {
            for (Object item : list) {
                if (item == null) continue;
                if (ForwardAsCopyHelper.getMappedBooleanField(item, "TLRPC$TL_username", "active")) {
                    String name = ForwardAsCopyHelper.getMappedStringField(item, "TLRPC$TL_username", "username");
                    if (!isEmptyStr(name)) return name;
                }
            }
        }
        return null;
    }

    private static String formatUserName(Object user, long fallbackId) {
        if (user != null) {
            String fn = ForwardAsCopyHelper.getMappedStringField(user, "TLRPC$User", "first_name");
            String ln = ForwardAsCopyHelper.getMappedStringField(user, "TLRPC$User", "last_name");
            String full = ((fn != null ? fn : "") + (ln != null && !ln.isEmpty() ? " " + ln : "")).trim();
            if (!full.isEmpty()) return full;
            String uname = getActiveUsername(user, "TLRPC$User");
            if (!isEmptyStr(uname)) return "@" + uname;
        }
        return fallbackId != 0L ? ("User " + fallbackId) : null;
    }

    private static Object createTextUrlEntity(int offset, int length, String url) {
        try {
            Object ent = ClassLoad.newTlInstance(ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL);
            if (ent == null) return null;
            ForwardAsCopyHelper.setMappedIntField(ent, "TLRPC$MessageEntity", "offset", offset);
            ForwardAsCopyHelper.setMappedIntField(ent, "TLRPC$MessageEntity", "length", length);
            ForwardAsCopyHelper.setMappedObjectField(ent, "TLRPC$MessageEntity", "url", url);
            return ent;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object createMentionNameEntity(Object mc, int offset, int length, Object user) {
        try {
            Object inputUser = getInputUser(mc, user);
            if (!isValidInputUser(inputUser)) return null;
            Object ent = ClassLoad.newTlInstance(ClassNames.TLRPC_TL_INPUT_MESSAGE_ENTITY_MENTION_NAME);
            if (ent == null) return null;
            ForwardAsCopyHelper.setMappedIntField(ent, "TLRPC$MessageEntity", "offset", offset);
            ForwardAsCopyHelper.setMappedIntField(ent, "TLRPC$MessageEntity", "length", length);
            ForwardAsCopyHelper.setMappedObjectField(ent, "TLRPC$TL_inputMessageEntityMentionName", "user_id", inputUser);
            return ent;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean isValidInputUser(Object inputUser) {
        if (inputUser == null) return false;
        if (ClassLoad.isTlInstance(inputUser, ClassNames.TLRPC_TL_INPUT_USER_SELF, "TL_inputUserSelf")) {
            return true;
        }
        if (!ClientManager.isTgnetObfuscated()
                && inputUser.getClass().getSimpleName().contains("Empty")) {
            return false;
        }
        long userId = ForwardAsCopyHelper.getMappedLongField(inputUser, "TLRPC$InputUser", "user_id");
        long accessHash = ForwardAsCopyHelper.getMappedLongField(inputUser, "TLRPC$InputUser", "access_hash");
        return userId != 0L && accessHash != 0L;
    }

    private static Object getInputUser(Object mc, Object user) {
        if (mc == null || user == null) return null;
        Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
        String mapped = Obfuscate.getMethodName("MessagesController", "getInputUser");
        if (mapped != null && userCls != null) {
            Method m = ReflectHelper.findMethodExactIfExists(mc.getClass(), mapped, userCls);
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                try {
                    m.setAccessible(true);
                    return m.invoke(mc, user);
                } catch (Throwable ignored) {}
            }
        }
        Class<?> inputUserCls = ClassLoad.getClass(ClassNames.TLRPC_INPUT_USER, Utils.classLoader, false);
        if (inputUserCls != null && userCls != null) {
            for (Method m : mc.getClass().getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == inputUserCls) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length == 1 && pt[0] == userCls) {
                        try {
                            m.setAccessible(true);
                            return m.invoke(mc, user);
                        } catch (Throwable ignored) {}
                    }
                }
            }
        }
        try {
            return ReflectHelper.callMethod(mc, "getInputUser", user);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static ArrayList<Object> cloneAndShiftEntities(ArrayList<Object> entities, int shift, int bodyLimit) {
        if (entities == null || entities.isEmpty() || bodyLimit <= 0) return null;
        ArrayList<Object> out = new ArrayList<>(entities.size());
        for (Object ent : entities) {
            if (ent == null) continue;
            try {
                int origOff = ForwardAsCopyHelper.getMappedIntField(ent, "TLRPC$MessageEntity", "offset");
                int origLen = ForwardAsCopyHelper.getMappedIntField(ent, "TLRPC$MessageEntity", "length");
                if (origOff < 0 || origOff >= bodyLimit || origLen <= 0) continue;
                int clampedLen = Math.min(origLen, bodyLimit - origOff);
                if (clampedLen <= 0) continue;

                Object copy = ent.getClass().newInstance();
                for (Class<?> c = ent.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) continue;
                        f.setAccessible(true);
                        f.set(copy, f.get(ent));
                    }
                }
                ForwardAsCopyHelper.setMappedIntField(copy, "TLRPC$MessageEntity", "offset", origOff + shift);
                ForwardAsCopyHelper.setMappedIntField(copy, "TLRPC$MessageEntity", "length", clampedLen);
                out.add(copy);
            } catch (Throwable ignored) {}
        }
        return out;
    }

}
