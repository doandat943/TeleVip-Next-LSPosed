package com.magiii.televipnext.features.connections.proxy;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;

/**
 * MTProto TL request builders, response extractors, and ConnectionsManager invocation helpers for {@link ProxyScraper}.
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
                // Fallback: find any non-empty List containing a TLRPC$Chat instance
                Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
                for (Field f : cls.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || !List.class.isAssignableFrom(f.getType())) continue;
                    f.setAccessible(true);
                    Object v = f.get(resolvedPeer);
                    if (v instanceof List && !((List<?>) v).isEmpty()) {
                        Object first = ((List<?>) v).get(0);
                        if (chatCls == null || chatCls.isInstance(first)) {
                            chats = (List<?>) v;
                            break;
                        }
                    }
                }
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
            Class<?> cls = response.getClass();
            Field f = MappedReflect.resolveField(cls, "TLRPC$messages_Messages", "messages");
            if (f != null) {
                Object v = f.get(response);
                if (v instanceof List) return (List<?>) v;
            }
            Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field cand : c.getDeclaredFields()) {
                    if (Modifier.isStatic(cand.getModifiers()) || !List.class.isAssignableFrom(cand.getType())) {
                        continue;
                    }
                    cand.setAccessible(true);
                    Object v = cand.get(response);
                    if (v instanceof List && !((List<?>) v).isEmpty()) {
                        Object first = ((List<?>) v).get(0);
                        if (msgCls == null || msgCls.isInstance(first)) {
                            return (List<?>) v;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return Collections.emptyList();
    }

    static Object getConnectionsManagerInstance(int account) {
        try {
            Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
            if (cmCls == null) return null;
            String getInst = Obfuscate.getMethodName("ConnectionsManager", "getInstance");
            Method m = ReflectHelper.findMethodExactIfExists(cmCls, getInst, int.class);
            if (m == null && !"getInstance".equals(getInst)) {
                m = ReflectHelper.findMethodExactIfExists(cmCls, "getInstance", int.class);
            }
            if (m == null) return null;
            m.setAccessible(true);
            return m.invoke(null, account);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static int sendMtprotoRequest(Object connMgr, Object req, Object delegate) {
        if (connMgr == null || req == null || delegate == null) return -1;
        try {
            Class<?> tlObjCls = ClassLoad.getClass(ClassNames.TL_OBJECT, Utils.classLoader, false);
            Class<?> delCls = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
            String sendName = Obfuscate.getMethodName("ConnectionsManager", "sendRequest");
            Method m = null;
            if (tlObjCls != null && delCls != null) {
                m = ReflectHelper.findMethodExactIfExists(connMgr.getClass(), sendName, tlObjCls, delCls);
                if (m == null && !"sendRequest".equals(sendName)) {
                    m = ReflectHelper.findMethodExactIfExists(connMgr.getClass(), "sendRequest", tlObjCls, delCls);
                }
            }
            if (m == null) {
                Object res = ReflectHelper.callMethod(connMgr, sendName, req, delegate);
                return res instanceof Integer ? (Integer) res : 0;
            }
            m.setAccessible(true);
            Object res = m.invoke(connMgr, req, delegate);
            return res instanceof Integer ? (Integer) res : 0;
        } catch (Throwable t) {
            Logger.e(t);
            return -1;
        }
    }

    static void cancelMtprotoRequest(Object connMgr, int reqId) {
        if (connMgr == null || reqId <= 0) return;
        try {
            String mapped = Obfuscate.getMethodName("ConnectionsManager", "cancelRequest");
            Method cancel = (mapped != null && !mapped.isEmpty())
                    ? ReflectHelper.findMethodExactIfExists(connMgr.getClass(), mapped, int.class, boolean.class)
                    : null;
            if (cancel == null && !"cancelRequest".equals(mapped)) {
                cancel = ReflectHelper.findMethodExactIfExists(
                        connMgr.getClass(), "cancelRequest", int.class, boolean.class);
            }
            if (cancel != null) {
                cancel.setAccessible(true);
                cancel.invoke(connMgr, reqId, true);
            }
        } catch (Throwable ignored) {}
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
            String mapped = Obfuscate.getFieldName("BaseFragment", "currentAccount");
            for (String fieldName : new String[]{mapped, "currentAccount"}) {
                if (fieldName == null || fieldName.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(activity.getClass(), fieldName);
                if (f != null && f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) {
                    try {
                        f.setAccessible(true);
                        int acct = f.getInt(activity);
                        if (acct >= 0) return acct;
                    } catch (Throwable ignored) {}
                }
            }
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

}
