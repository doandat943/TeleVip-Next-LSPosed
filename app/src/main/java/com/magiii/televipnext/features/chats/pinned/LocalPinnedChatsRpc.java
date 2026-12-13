package com.magiii.televipnext.features.chats.pinned;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * Package-internal {@code ConnectionsManager.sendRequest} RPC interception and delegate wrapping
 * for {@link LocalPinnedChats}.
 */
final class LocalPinnedChatsRpc {

    private static volatile Class<?> cachedGetPinnedClass;
    private static volatile Class<?> cachedGetDialogsClass;
    private static volatile Class<?> cachedLeaveChannelClass;
    private static volatile Class<?> cachedDeleteHistoryClass;

    private interface DelegateInterceptor {
        void onResponse(Object response, Object error);
    }

    private LocalPinnedChatsRpc() {}

    static void hookConnectionsManager() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;

        Class<?> tlObjCls = ClassLoad.getClass(ClassNames.TL_OBJECT, Utils.classLoader, false);
        Class<?> reqDelCls = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (tlObjCls == null || reqDelCls == null) return;

        // Hook the synchronous 9-arg sendRequest hub on caller's thread so SUPPRESS_* ThreadLocals
        // intercept pin/reorder RPCs before they are posted to Utilities.stageQueue.
        Method hubMethod = findSendRequestHubMethod(cmCls, tlObjCls, reqDelCls);
        if (hubMethod == null) return;
        cachedGetPinnedClass = ClassLoad.getClass(ClassNames.TL_MESSAGES_GET_PINNED_DIALOGS, Utils.classLoader, false);
        cachedGetDialogsClass = ClassLoad.getClass(ClassNames.TL_MESSAGES_GET_DIALOGS, Utils.classLoader, false);
        cachedLeaveChannelClass = ClassLoad.getClass(ClassNames.TL_CHANNELS_LEAVE_CHANNEL, Utils.classLoader, false);
        cachedDeleteHistoryClass = ClassLoad.getClass(ClassNames.TL_MESSAGES_DELETE_HISTORY, Utils.classLoader, false);
        HMethod.hookMethod(hubMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                handleOutgoingRpc(param);
            }
        });
    }

    private static Method findSendRequestHubMethod(
            Class<?> cmCls, Class<?> tlObjCls, Class<?> reqDelCls) {
        Method firstMatch = null;
        for (Method m : cmCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == int.class && m.getParameterCount() == 9) {
                Class<?>[] p = m.getParameterTypes();
                if (p[0] == tlObjCls && p[1] == reqDelCls
                        && p[5] == int.class && p[6] == int.class
                        && p[7] == int.class && p[8] == boolean.class) {
                    m.setAccessible(true);
                    if ("sendRequest".equals(m.getName())) {
                        return m;
                    }
                    if (firstMatch == null) {
                        firstMatch = m;
                    }
                }
            }
        }
        return firstMatch;
    }

    private static void handleOutgoingRpc(BaseMethodHook.MethodHookParam param) {
        try {
            if (!LocalPinnedChats.isEnabled() || param.args == null || param.args.length < 2) return;
            Object req = param.args[0];
            Object origDelegate = param.args[1];
            if (req == null) return;
            int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);

            // 1. Toggle dialog pin RPC
            if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_TOGGLE_DIALOG_PIN, "TL_messages_toggleDialogPin")) {
                if (Boolean.TRUE.equals(LocalPinnedChats.SUPPRESS_TOGGLE_PIN_RPC.get())) {
                    param.setResult(0);
                    invokeDelegateWithBoolTrue(origDelegate);
                }
                return;
            }

            // 2. Reorder pinned dialogs RPC (folder_id == 0)
            if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_REORDER_PINNED_DIALOGS, "TL_messages_reorderPinnedDialogs")) {
                if (MappedReflect.getInt(req, "TLRPC$TL_messages_reorderPinnedDialogs", "folder_id", 0) != 0) return;
                if (Boolean.TRUE.equals(LocalPinnedChats.SUPPRESS_REORDER_PIN_RPC.get())) {
                    param.setResult(0);
                    invokeDelegateWithBoolTrue(origDelegate);
                    return;
                }
                Object orderObj = MappedReflect.getObject(req, "TLRPC$TL_messages_reorderPinnedDialogs", "order");
                if (orderObj instanceof List<?>) {
                    int limit = LocalPinnedChatsReflect.getRealServerPinLimit(account);
                    LocalPinnedChats.trimListToLimit((List<?>) orderObj, limit);
                }
                return;
            }

            // 3. Get pinned dialogs RPC (folder_id == 0)
            if (cachedGetPinnedClass != null && cachedGetPinnedClass.isInstance(req) && origDelegate != null) {
                if (MappedReflect.getInt(req, "TLRPC$TL_messages_getPinnedDialogs", "folder_id", 0) == 0) {
                    Object wrapped = wrapGetPinnedDelegate(origDelegate, account);
                    if (wrapped != null) param.args[1] = wrapped;
                }
                return;
            }

            // 4. Get dialogs RPC (folder_id == 0)
            if (cachedGetDialogsClass != null && cachedGetDialogsClass.isInstance(req) && origDelegate != null) {
                if (MappedReflect.getInt(req, "TLRPC$TL_messages_getDialogs", "folder_id", 0) == 0) {
                    Object wrapped = wrapGetDialogsDelegate(origDelegate, account);
                    if (wrapped != null) param.args[1] = wrapped;
                }
                return;
            }

            // 5. Leave channel / delete history cleanup (preserve pin on just_clear Clear History)
            if (cachedLeaveChannelClass != null && cachedLeaveChannelClass.isInstance(req)) {
                Object channelObj = MappedReflect.getObject(req, "TLRPC$TL_channels_leaveChannel", "channel");
                long chId = MappedReflect.getLong(channelObj, "TLRPC$InputChannel", "channel_id", 0L);
                if (chId > 0L) LocalPinnedChats.removeLocalExtraPin(account, -chId);
                return;
            }

            if (cachedDeleteHistoryClass != null && cachedDeleteHistoryClass.isInstance(req)) {
                if (MappedReflect.getBoolean(req, "TLRPC$TL_messages_deleteHistory", "just_clear", false)) {
                    return;
                }
                Object peerObj = MappedReflect.getObject(req, "TLRPC$TL_messages_deleteHistory", "peer");
                long did = LocalPinnedChatsReflect.extractInputPeerDialogId(peerObj);
                if (did != 0L) LocalPinnedChats.removeLocalExtraPin(account, did);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object wrapGetPinnedDelegate(Object origDelegate, int account) {
        Class<?> peerDialogsCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_PEER_DIALOGS, Utils.classLoader, false);
        return createDelegateProxy(origDelegate, (response, error) -> {
            if (response != null && LocalPinnedChats.isEnabled()
                    && peerDialogsCls != null && peerDialogsCls.isInstance(response)) {
                Object dlgsObj = MappedReflect.getObject(response, "TLRPC$TL_messages_peerDialogs", "dialogs");
                if (dlgsObj instanceof List<?>) {
                    List<Long> serverCloudIds = LocalPinnedChatsReflect.extractNonFolderDialogIds((List<?>) dlgsObj);
                    synchronized (LocalPinnedChats.LOCK) {
                        LocalPinnedChats.LAST_CLOUD_ORDER.put(account, serverCloudIds);
                        List<Long> curLocal = LocalPinnedChats.loadLocalExtraPinsLocked(account);
                        List<Long> reconciled = LocalPinnedChats.reconcileRemoteCloudPins(serverCloudIds, curLocal);
                        if (!reconciled.equals(curLocal)) {
                            LocalPinnedChats.saveLocalExtraPinsLocked(account, reconciled);
                        }
                    }
                }
            }
        });
    }

    private static Object wrapGetDialogsDelegate(Object origDelegate, int account) {
        Class<?> tlDlgsCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_DIALOGS, Utils.classLoader, false);
        return createDelegateProxy(origDelegate, (response, error) -> {
            if (response != null && LocalPinnedChats.isEnabled()
                    && tlDlgsCls != null && tlDlgsCls.isInstance(response)) {
                LocalPinnedChats.restoreLocalPinsInDialogsResponse(account, response, false);
            }
        });
    }

    private static Object createDelegateProxy(Object origDelegate, DelegateInterceptor interceptor) {
        if (origDelegate == null || interceptor == null) return null;
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return null;
        }
        String runMethodName = Obfuscate.getMethodName("RequestDelegate", "run");
        return Proxy.newProxyInstance(
                delegateIface.getClassLoader(),
                new Class<?>[]{delegateIface},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(origDelegate, args);
                    }
                    if (args != null && args.length == 2
                            && (runMethodName == null || runMethodName.equals(method.getName()))) {
                        try {
                            interceptor.onResponse(args[0], args[1]);
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    private static void invokeDelegateWithBoolTrue(Object origDelegate) {
        if (origDelegate == null) return;
        try {
            Class<?> boolTrueCls = ClassLoad.getClass(ClassNames.TL_BOOL_TRUE, Utils.classLoader, false);
            if (boolTrueCls == null) return;
            Object resp = boolTrueCls.getDeclaredConstructor().newInstance();
            String runName = Obfuscate.getMethodName("RequestDelegate", "run");
            for (Method m : origDelegate.getClass().getMethods()) {
                if ((runName == null || runName.equals(m.getName())) && m.getParameterCount() == 2) {
                    m.invoke(origDelegate, resp, null);
                    return;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
