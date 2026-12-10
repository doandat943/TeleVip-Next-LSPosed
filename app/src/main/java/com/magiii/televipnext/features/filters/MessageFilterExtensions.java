package com.magiii.televipnext.features.filters;

import android.text.TextUtils;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.hooks.MessageBubblePipeline;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Extended Message Filter hooks:
 * <ul>
 *     <li><b>Quote Mask (FR-067)</b>: hides quoted reply preview text/author when replying to a
 *         shadow-banned user.</li>
 *     <li><b>Block User Reactions (FR-068)</b>: strips {@code recent_reactions} authored by
 *         shadow-banned users (anti-reaction spam).</li>
 *     <li><b>Public / Hashtag Search Channel Blocker (FR-064)</b>: prunes messages from
 *         shadow-banned channels and matching spam rules out of {@code TL_messages_searchGlobal}
 *         and {@code TL_channels_searchPosts} RPC responses.</li>
 * </ul>
 */
public final class MessageFilterExtensions {

    private static volatile boolean initialized = false;

    private MessageFilterExtensions() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookQuoteMaskAndReactions();
            hookPublicSearchResponses();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookQuoteMaskAndReactions() {
        MessageBubblePipeline.registerCellBindObserver((cell, messageObject) -> {
            if (messageObject == null) return;
            State st = MessageFilterConfig.getState();
            if (!st.enabled) return;

            if (st.quoteMaskEnabled) {
                applyQuoteMask(messageObject, st);
            }
            if (st.blockShadowBannedReactions) {
                stripShadowBannedReactions(messageObject, st);
            }
        });
    }

    private static void applyQuoteMask(Object messageObject, State st) {
        try {
            Object replyMo = MappedReflect.getObject(messageObject, "MessageObject", "replyMessageObject");
            if (replyMo == null) return;
            Object replyOwner = MappedReflect.getObject(replyMo, "MessageObject", "messageOwner");
            if (replyOwner == null) return;
            long senderId = extractPeerId(MappedReflect.getObject(replyOwner, "TLRPC$Message", "from_id"));
            if (senderId == 0L) {
                senderId = extractPeerId(MappedReflect.getObject(replyOwner, "TLRPC$Message", "peer_id"));
            }
            if (senderId == 0L || !st.isShadowBanned(senderId)) return;

            String maskText = Translator.get(Keys.FilterQuoteMaskedPlaceholder);
            MappedReflect.setObject(replyMo, "MessageObject", "messageText", maskText);
            MappedReflect.setObject(replyMo, "MessageObject", "caption", maskText);
            MappedReflect.setObject(replyOwner, "TLRPC$Message", "message", maskText);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("unchecked")
    private static void stripShadowBannedReactions(Object messageObject, State st) {
        try {
            Object owner = MappedReflect.getObject(messageObject, "MessageObject", "messageOwner");
            if (owner == null) return;
            Object reactions = MappedReflect.getObject(owner, "TLRPC$Message", "reactions");
            if (reactions == null) return;
            Object recentObj = MappedReflect.getObject(reactions, "TLRPC$MessageReactions", "recent_reactions");
            if (!(recentObj instanceof List)) return;
            List<?> recent = (List<?>) recentObj;
            if (recent.isEmpty()) return;
            for (Iterator<?> it = recent.iterator(); it.hasNext(); ) {
                Object peerReaction = it.next();
                if (peerReaction == null) continue;
                Object peerId = MappedReflect.getObject(peerReaction, "TLRPC$MessagePeerReaction", "peer_id");
                long pid = extractPeerId(peerId);
                if (pid != 0L && st.isShadowBanned(pid)) {
                    it.remove();
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void hookPublicSearchResponses() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (cmCls == null || delegateIface == null) return;

        String sendReqName = Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal");
        for (Method m : cmCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (!sendReqName.equals(m.getName()) && !"sendRequestInternal".equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            int delegateIdx = -1;
            for (int i = 0; i < pt.length; i++) {
                if (pt[i] == delegateIface) { delegateIdx = i; break; }
            }
            if (delegateIdx < 0) continue;

            final int dIdx = delegateIdx;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    State st = MessageFilterConfig.getState();
                    if (!st.enabled || !st.filterPublicSearchChannels) return;
                    if (param.args == null || param.args.length <= dIdx || param.args[0] == null) return;
                    Object req = param.args[0];
                    if (!isPublicSearchRequest(req)) return;
                    Object origDelegate = param.args[dIdx];
                    if (origDelegate == null) return;

                    param.args[dIdx] = Proxy.newProxyInstance(
                            delegateIface.getClassLoader(),
                            new Class<?>[]{delegateIface},
                            (proxy, method, args) -> {
                                if (args != null && args.length >= 1 && args[0] != null) {
                                    pruneSearchResponseMessages(args[0], MessageFilterConfig.getState());
                                }
                                return method.invoke(origDelegate, args);
                            });
                }
            });
        }
    }

    static boolean isPublicSearchRequest(Object req) {
        if (req == null) return false;
        String name = req.getClass().getSimpleName();
        return name.contains("searchGlobal")
                || name.contains("searchPosts")
                || name.contains("searchPublicPosts");
    }

    private static void pruneSearchResponseMessages(Object response, State st) {
        if (response == null || st == null || !st.enabled) return;
        try {
            Object msgsObj = MappedReflect.getObject(response, "TLRPC$messages_Messages", "messages");
            if (!(msgsObj instanceof List)) return;
            List<?> msgs = (List<?>) msgsObj;
            if (msgs.isEmpty()) return;

            for (Iterator<?> it = msgs.iterator(); it.hasNext(); ) {
                Object tlMsg = it.next();
                if (tlMsg == null) continue;
                long peerId = extractPeerId(MappedReflect.getObject(tlMsg, "TLRPC$Message", "peer_id"));
                long fromId = extractPeerId(MappedReflect.getObject(tlMsg, "TLRPC$Message", "from_id"));
                if ((peerId != 0L && st.isShadowBanned(peerId))
                        || (fromId != 0L && st.isShadowBanned(fromId))) {
                    it.remove();
                    continue;
                }
                String text = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
                if (!TextUtils.isEmpty(text) && matchesAnyActiveKeywordRule(text, st)) {
                    it.remove();
                }
            }
        } catch (Throwable ignored) {}
    }

    static boolean matchesAnyActiveKeywordRule(String text, State st) {
        if (text == null || text.isEmpty() || st == null || st.rules == null) return false;
        MessageFilterEngine.MessageSnapshot snap = new MessageFilterEngine.MessageSnapshot();
        snap.text = text;
        snap.dialogId = -1000000000001L;
        snap.broadcastChannel = true;
        MessageFilterEngine.MatchResult res = MessageFilterEngine.evaluate(st, snap);
        return res != null && res.isMatched();
    }

    private static long extractPeerId(Object peerObj) {
        if (peerObj == null) return 0L;
        long uid = MappedReflect.getLong(peerObj, "TLRPC$Peer", "user_id", 0L);
        if (uid > 0L) return uid;
        long chid = MappedReflect.getLong(peerObj, "TLRPC$Peer", "channel_id", 0L);
        if (chid > 0L) return chid;
        long cid = MappedReflect.getLong(peerObj, "TLRPC$Peer", "chat_id", 0L);
        return cid > 0L ? cid : 0L;
    }
}
