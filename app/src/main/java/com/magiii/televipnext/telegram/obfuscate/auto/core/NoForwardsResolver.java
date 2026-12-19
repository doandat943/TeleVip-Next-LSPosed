package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;


/**
 * Resolves obfuscated {@code isChatNoForwards}, {@code isUserNoForwards}, {@code isPeerNoForwards}, and related guards.
 */
public final class NoForwardsResolver {

    private NoForwardsResolver() {}

    public static void resolveObfuscatedNoForwardsMethods(
            MappingContext ctx, DexScanner scanner, String msgObjDesc, String chatActDesc) {
        String tlMsgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String msgNfField = ctx.fieldMap.get("TLRPC$Message#noforwards");
        if (tlMsgDesc == null || msgNfField == null) return;

        if (msgObjDesc != null && !ctx.methodMap.containsKey("MessageObject#canForwardMessage")) {
            DexScanner.MethodInfo bestCanFwd = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsNf = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, tlMsgDesc)) {
                    if (msgNfField.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                        readsNf = true;
                        break;
                    }
                }
                if (readsNf && (bestCanFwd == null || m.getInsnsSize() < bestCanFwd.getInsnsSize())) {
                    bestCanFwd = m;
                }
            }
            if (bestCanFwd != null) {
                ctx.addMethod("MessageObject", "canForwardMessage", bestCanFwd.name);
            }
        }

        if (chatActDesc != null && !ctx.methodMap.containsKey("ChatActivity#hasSelectedNoforwardsMessage")) {
            DexScanner.MethodInfo bestHasNf = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsNf = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        chatActDesc, m.name, m.paramDescs, tlMsgDesc)) {
                    if (msgNfField.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                        readsNf = true;
                        break;
                    }
                }
                if (readsNf && (bestHasNf == null || m.getInsnsSize() < bestHasNf.getInsnsSize())) {
                    bestHasNf = m;
                }
            }
            if (bestHasNf != null) {
                ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", bestHasNf.name);
            }
        }
    }

    public static String resolveIsChatNoForwards(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String tlChatDesc) {
        if (msgCtrlDesc == null || tlChatDesc == null) return null;
        String mappedNf = ctx.fieldMap.get("TLRPC$Chat#noforwards");
        String namedMatch = null;
        int namedCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && tlChatDesc.equals(m.paramDescs[0])) {
                boolean readsNf = m.readsFieldNamed("noforwards");
                if (!readsNf && mappedNf != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgCtrlDesc, m.name, m.paramDescs, tlChatDesc)) {
                        if (mappedNf.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                            readsNf = true;
                            break;
                        }
                    }
                }
                if (readsNf) {
                    if ("isChatNoForwards".equals(m.name)) return m.name;
                    namedMatch = m.name;
                    namedCount++;
                }
            }
        }
        return namedCount == 1 ? namedMatch : null;
    }

    public static String resolveIsUserNoForwards(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String userFullDesc) {
        if (msgCtrlDesc == null || userFullDesc == null) return null;
        String mappedPeer = ctx.fieldMap.get("TLRPC$UserFull#noforwards_peer_enabled");
        String mappedMy = ctx.fieldMap.get("TLRPC$UserFull#noforwards_my_enabled");
        String match = null;
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if ("Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && userFullDesc.equals(m.paramDescs[0])) {
                boolean readsNf = m.readsFieldNamed("noforwards_peer_enabled")
                        || m.readsFieldNamed("noforwards_my_enabled");
                if (!readsNf && (mappedPeer != null || mappedMy != null)) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgCtrlDesc, m.name, m.paramDescs, userFullDesc)) {
                        if ("Z".equals(rf.typeDesc)
                                && ((mappedPeer != null && mappedPeer.equals(rf.name))
                                || (mappedMy != null && mappedMy.equals(rf.name)))) {
                            readsNf = true;
                            break;
                        }
                    }
                }
                if (readsNf) {
                    if ("isUserNoForwards".equals(m.name)) return m.name;
                    match = m.name;
                    count++;
                }
            }
        }
        return count == 1 ? match : null;
    }

    public static String resolveIsPeerNoForwards(
            DexScanner scanner,
            String msgCtrlDesc,
            String isChatNoForwardsM,
            String isUserNoForwardsM,
            String getUserFullM) {
        if (msgCtrlDesc == null) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "isPeerNoForwards".equals(m.name)
                    && "Z".equals(m.returnDesc) && m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])) {
                return m.name;
            }
        }
        if (isChatNoForwardsM == null || (isUserNoForwardsM == null && getUserFullM == null)) {
            return null;
        }
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            boolean callsChatNf = false;
            boolean callsUserNf = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if (isChatNoForwardsM.equals(ref.name)) callsChatNf = true;
                if ((isUserNoForwardsM != null && isUserNoForwardsM.equals(ref.name))
                        || (getUserFullM != null && getUserFullM.equals(ref.name))) {
                    callsUserNf = true;
                }
            }
            if (callsChatNf && callsUserNf
                    && (best == null || m.getInsnsSize() < best.getInsnsSize())) {
                best = m;
            }
        }
        return best != null ? best.name : null;
    }

    public static String resolveIsChatNoForwardsById(
            DexScanner scanner,
            String msgCtrlDesc,
            String isChatNoForwardsM,
            String getChatM,
            String isUserNoForwardsM) {
        if (msgCtrlDesc == null || isChatNoForwardsM == null || getChatM == null) return null;
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1
                    || !"J".equals(m.paramDescs[0]) || m.getInsnsSize() > 35) {
                continue;
            }
            boolean callsChatNf = false;
            boolean callsGetChat = false;
            boolean callsUserNf = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if (isChatNoForwardsM.equals(ref.name)) callsChatNf = true;
                if (getChatM.equals(ref.name)) callsGetChat = true;
                if (isUserNoForwardsM != null && isUserNoForwardsM.equals(ref.name)) callsUserNf = true;
            }
            if (callsChatNf && callsGetChat && !callsUserNf) {
                if ("isChatNoForwards".equals(m.name)) return m.name;
                if (best == null || m.getInsnsSize() < best.getInsnsSize()) {
                    best = m;
                }
            }
        }
        return best != null ? best.name : null;
    }

    public static String resolveIsUserNoForwardsById(
            DexScanner scanner,
            String msgCtrlDesc,
            String isUserNoForwardsM,
            String getUserFullM,
            String isChatNoForwardsM) {
        if (msgCtrlDesc == null || isUserNoForwardsM == null || getUserFullM == null) return null;
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1
                    || !"J".equals(m.paramDescs[0]) || m.getInsnsSize() > 35) {
                continue;
            }
            boolean callsUserNf = false;
            boolean callsGetUserFull = false;
            boolean callsChatNf = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if (isUserNoForwardsM.equals(ref.name)) callsUserNf = true;
                if (getUserFullM.equals(ref.name)) callsGetUserFull = true;
                if (isChatNoForwardsM != null && isChatNoForwardsM.equals(ref.name)) callsChatNf = true;
            }
            if (callsUserNf && callsGetUserFull && !callsChatNf) {
                if ("isUserNoForwards".equals(m.name)) return m.name;
                if (best == null || m.getInsnsSize() < best.getInsnsSize()) {
                    best = m;
                }
            }
        }
        return best != null ? best.name : null;
    }
}
