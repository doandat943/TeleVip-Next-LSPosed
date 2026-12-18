package com.magiii.televipnext.features.connections.proxy;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;

/**
 * MTProto TL request builders and response extractors for {@link ProxyScraper}.
 */
final class ProxyScraperMtproto {

    private ProxyScraperMtproto() {}

    static Object buildResolveUsernameRequest(String username) {
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.TL_CONTACTS_RESOLVE_USERNAME, Utils.classLoader, false);
            if (cls == null) return null;
            Object req = ClassLoad.instantiateTlClass(
                    cls, Obfuscate.getTlDiscriminator(ClassNames.TL_CONTACTS_RESOLVE_USERNAME));
            if (req == null) return null;
            Field f = MappedReflect.resolveField(cls, "TL_contacts_resolveUsername", "username");
            if (f == null) return null;
            f.set(req, username);
            return req;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static ProxyScraper.ResolvedChannel extractChannelFromResolvedPeer(Object resolvedPeer) {
        try {
            Class<?> cls = resolvedPeer.getClass();
            Field chatsField = MappedReflect.resolveField(cls, "TL_contacts_resolvedPeer", "chats");
            List<?> chats = null;
            if (chatsField != null) {
                Object v = chatsField.get(resolvedPeer);
                if (v instanceof List) chats = (List<?>) v;
            }
            if (chats == null || chats.isEmpty()) {
                Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
                chats = findFirstTypedListField(resolvedPeer, chatCls);
            }
            if (chats == null || chats.isEmpty()) return null;

            Object chat = chats.get(0);
            if (chat == null) return null;

            long id = MappedReflect.getLong(chat, "TLRPC$Chat", "id", 0L);
            long accessHash = MappedReflect.getLong(chat, "TLRPC$Chat", "access_hash", 0L);
            if (id == 0L) return null;
            String canonicalUsername = MappedReflect.getString(chat, "TLRPC$Chat", "username");
            if (canonicalUsername != null) {
                canonicalUsername = ProxyScraperConfig.normalizeChannelToken(canonicalUsername);
            }
            return new ProxyScraper.ResolvedChannel(id, accessHash, canonicalUsername);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static Object buildGetHistoryRequest(long channelId, long accessHash, int limit) {
        try {
            Class<?> inputPeerCls = ClassLoad.getClass(ClassNames.TL_INPUT_PEER_CHANNEL, Utils.classLoader, false);
            Class<?> reqCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_GET_HISTORY, Utils.classLoader, false);
            if (inputPeerCls == null || reqCls == null) return null;

            Object inputPeer = ClassLoad.instantiateTlClass(
                    inputPeerCls, Obfuscate.getTlDiscriminator(ClassNames.TL_INPUT_PEER_CHANNEL));
            if (inputPeer == null) return null;
            if (!MappedReflect.setLong(inputPeer, "TLRPC$InputPeer", "channel_id", channelId)) return null;
            MappedReflect.setLong(inputPeer, "TLRPC$InputPeer", "access_hash", accessHash);

            Object req = ClassLoad.instantiateTlClass(
                    reqCls, Obfuscate.getTlDiscriminator(ClassNames.TL_MESSAGES_GET_HISTORY));
            if (req == null) return null;
            Field peerField = MappedReflect.resolveField(reqCls, "TL_messages_getHistory", "peer");
            if (peerField == null) {
                for (Field f : reqCls.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType().isAssignableFrom(inputPeerCls)) {
                        f.setAccessible(true);
                        peerField = f;
                        break;
                    }
                }
            }
            if (peerField == null) return null;
            peerField.set(req, inputPeer);

            Field limitField = MappedReflect.resolveField(reqCls, "TL_messages_getHistory", "limit");
            if (limitField != null) {
                limitField.setInt(req, limit);
            }
            return req;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static List<?> extractMessagesList(Object response) {
        if (response == null) return Collections.emptyList();
        try {
            Field f = MappedReflect.resolveField(response.getClass(), "TLRPC$messages_Messages", "messages");
            if (f != null) {
                Object v = f.get(response);
                if (v instanceof List) return (List<?>) v;
            }
            Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
            List<?> found = findFirstTypedListField(response, msgCls);
            if (found != null) return found;
        } catch (Throwable t) {
            Logger.e(t);
        }
        return Collections.emptyList();
    }

    static String extractTlErrorText(Object error) {
        if (error == null) return "";
        try {
            String text = MappedReflect.getString(error, "TL_error", "text");
            if (text != null) return text;
        } catch (Throwable ignored) {}
        return error.toString();
    }

    static String formatTlError(Object error) {
        if (error == null) return "null";
        try {
            Field codeF = MappedReflect.resolveField(error.getClass(), "TL_error", "code");
            Field textF = MappedReflect.resolveField(error.getClass(), "TL_error", "text");
            if (codeF != null && textF != null) {
                return codeF.get(error) + " " + textF.get(error);
            }
        } catch (Throwable ignored) {}
        return error.toString();
    }

    static int resolveAccountIndex(Object activity) {
        if (activity != null) {
            int acct = MappedReflect.getInt(activity, "BaseFragment", "currentAccount", -1);
            if (acct >= 0) return acct;
        }
        try {
            return UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    static long resolveUserId(int account) {
        try {
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null) {
                long uid = uc.getClientUserId();
                if (uid > 0L) return uid;
            }
        } catch (Throwable ignored) {}
        return account;
    }

    private static List<?> findFirstTypedListField(Object owner, Class<?> elemCls) {
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field cand : c.getDeclaredFields()) {
                if (Modifier.isStatic(cand.getModifiers()) || !List.class.isAssignableFrom(cand.getType())) {
                    continue;
                }
                try {
                    cand.setAccessible(true);
                    Object v = cand.get(owner);
                    if (v instanceof List && !((List<?>) v).isEmpty()) {
                        Object first = ((List<?>) v).get(0);
                        if (elemCls == null || elemCls.isInstance(first)) {
                            return (List<?>) v;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }
}
