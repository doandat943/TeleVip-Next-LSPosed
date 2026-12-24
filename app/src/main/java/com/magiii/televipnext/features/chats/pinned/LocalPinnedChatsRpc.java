package com.magiii.televipnext.features.chats.pinned;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.TlClassDispatch;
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
                if (tlObjCls.isAssignableFrom(p[0]) && p[1] == reqDelCls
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

    private enum RpcKind {
        TOGGLE_DIALOG_PIN,
        REORDER_PINNED_DIALOGS,
        GET_PINNED_DIALOGS,
        GET_DIALOGS,
        REORDER_PINNED_SAVED_DIALOGS,
        GET_PINNED_SAVED_DIALOGS,
        GET_SAVED_DIALOGS,
        LEAVE_CHANNEL,
        DELETE_HISTORY
    }

    private static final TlClassDispatch<RpcKind> RPC_DISPATCH = TlClassDispatch.<RpcKind>builder()
            .add(ClassNames.TL_MESSAGES_TOGGLE_DIALOG_PIN, "TL_messages_toggleDialogPin", RpcKind.TOGGLE_DIALOG_PIN)
            .add(ClassNames.TL_MESSAGES_REORDER_PINNED_DIALOGS, "TL_messages_reorderPinnedDialogs", RpcKind.REORDER_PINNED_DIALOGS)
            .add(ClassNames.TL_MESSAGES_GET_PINNED_DIALOGS, "TL_messages_getPinnedDialogs", RpcKind.GET_PINNED_DIALOGS)
            .add(ClassNames.TL_MESSAGES_GET_DIALOGS, "TL_messages_getDialogs", RpcKind.GET_DIALOGS)
            .add(ClassNames.TL_MESSAGES_REORDER_PINNED_SAVED_DIALOGS, "TL_messages_reorderPinnedSavedDialogs", RpcKind.REORDER_PINNED_SAVED_DIALOGS)
            .add(ClassNames.TL_MESSAGES_GET_PINNED_SAVED_DIALOGS, "TL_messages_getPinnedSavedDialogs", RpcKind.GET_PINNED_SAVED_DIALOGS)
            .add(ClassNames.TL_MESSAGES_GET_SAVED_DIALOGS, "TL_messages_getSavedDialogs", RpcKind.GET_SAVED_DIALOGS)
            .add(ClassNames.TL_CHANNELS_LEAVE_CHANNEL, "TL_channels_leaveChannel", RpcKind.LEAVE_CHANNEL)
            .add(ClassNames.TL_MESSAGES_DELETE_HISTORY, "TL_messages_deleteHistory", RpcKind.DELETE_HISTORY)
            .build();

    private static void handleOutgoingRpc(BaseMethodHook.MethodHookParam param) {
        try {
            if (!LocalPinnedChats.isEnabled() || param.args == null || param.args.length < 2) return;
            Object req = param.args[0];
            Object origDelegate = param.args[1];
            if (req == null) return;
            RpcKind kind = RPC_DISPATCH.classify(req);
            if (kind == null) return;
            int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);

            switch (kind) {
                case TOGGLE_DIALOG_PIN:
                    if (Boolean.TRUE.equals(LocalPinnedChats.SUPPRESS_TOGGLE_PIN_RPC.get())) {
                        param.setResult(0);
                        invokeDelegateWithBoolTrue(origDelegate);
                    }
                    return;
                case REORDER_PINNED_DIALOGS: {
                    Integer folder = LocalPinnedChatsReflect.getRequestFolderId(
                            req, "TLRPC$TL_messages_reorderPinnedDialogs");
                    if (folder == null || !LocalPinnedChats.isSupportedFolderId(folder)) return;
                    if (Boolean.TRUE.equals(LocalPinnedChats.SUPPRESS_REORDER_PIN_RPC.get())) {
                        param.setResult(0);
                        invokeDelegateWithBoolTrue(origDelegate);
                        return;
                    }
                    Object orderObj = MappedReflect.getObject(req, "TLRPC$TL_messages_reorderPinnedDialogs", "order");
                    if (orderObj instanceof List<?>) {
                        int limit = LocalPinnedChatsReflect.getRealServerPinLimit(account, folder);
                        LocalPinnedChats.trimListToLimit((List<?>) orderObj, limit);
                    }
                    return;
                }
                case GET_PINNED_DIALOGS:
                    if (origDelegate != null) {
                        Integer folder = LocalPinnedChatsReflect.getRequestFolderId(
                                req, "TLRPC$TL_messages_getPinnedDialogs");
                        if (folder != null && LocalPinnedChats.isSupportedFolderId(folder)) {
                            Object wrapped = wrapGetPinnedDelegate(origDelegate, account, folder);
                            if (wrapped != null) param.args[1] = wrapped;
                        }
                    }
                    return;
                case GET_DIALOGS:
                    if (origDelegate != null) {
                        Integer folder = LocalPinnedChatsReflect.getRequestFolderId(
                                req, "TLRPC$TL_messages_getDialogs");
                        if (folder != null && LocalPinnedChats.isSupportedFolderId(folder)) {
                            Object wrapped = wrapGetDialogsDelegate(origDelegate, account);
                            if (wrapped != null) param.args[1] = wrapped;
                        }
                    }
                    return;
                case REORDER_PINNED_SAVED_DIALOGS:
                    if (LocalSavedPinnedChats.handleOutgoingReorderPinnedSavedDialogs(account, req)) {
                        param.setResult(0);
                        invokeDelegateWithBoolTrue(origDelegate);
                    }
                    return;
                case GET_PINNED_SAVED_DIALOGS:
                    if (origDelegate != null) {
                        Object wrapped = wrapGetSavedDialogsDelegate(origDelegate, account, true);
                        if (wrapped != null) param.args[1] = wrapped;
                    }
                    return;
                case GET_SAVED_DIALOGS:
                    if (origDelegate != null) {
                        boolean firstPage = LocalSavedPinnedChats.isFirstPageSavedDialogsRequest(req);
                        Object wrapped = wrapGetSavedDialogsDelegate(origDelegate, account, firstPage);
                        if (wrapped != null) param.args[1] = wrapped;
                    }
                    return;
                case LEAVE_CHANNEL: {
                    Object channelObj = MappedReflect.getObject(req, "TLRPC$TL_channels_leaveChannel", "channel");
                    long chId = MappedReflect.getLong(channelObj, "TLRPC$InputChannel", "channel_id", 0L);
                    if (chId > 0L) LocalPinnedChats.removeLocalExtraPin(account, -chId);
                    return;
                }
                case DELETE_HISTORY: {
                    if (MappedReflect.getBoolean(req, "TLRPC$TL_messages_deleteHistory", "just_clear", false)) {
                        return;
                    }
                    Object peerObj = MappedReflect.getObject(req, "TLRPC$TL_messages_deleteHistory", "peer");
                    long did = LocalPinnedChatsReflect.extractInputPeerDialogId(peerObj);
                    if (did != 0L) LocalPinnedChats.removeLocalExtraPin(account, did);
                    return;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object wrapGetPinnedDelegate(Object origDelegate, int account, int folderId) {
        return createDelegateProxy(origDelegate, (response, error) -> {
            if (response != null && LocalPinnedChats.isEnabled()
                    && ClassLoad.isTlInstance(response, ClassNames.TL_MESSAGES_PEER_DIALOGS, "TL_messages_peerDialogs")) {
                Object dlgsObj = MappedReflect.getObject(response, "TLRPC$TL_messages_peerDialogs", "dialogs");
                if (dlgsObj instanceof List<?>) {
                    List<Long> serverCloudIds = LocalPinnedChatsReflect.extractNonFolderDialogIds((List<?>) dlgsObj);
                    long scopeKey = LocalPinnedChats.folderScopeKey(account, folderId);
                    synchronized (LocalPinnedChats.LOCK) {
                        LocalPinnedChats.LAST_CLOUD_ORDER.put(scopeKey, serverCloudIds);
                        List<Long> curLocal = LocalPinnedChats.loadLocalExtraPinsLocked(account, folderId);
                        List<Long> reconciled = LocalPinnedChats.reconcileRemoteCloudPins(serverCloudIds, curLocal);
                        if (!reconciled.equals(curLocal)) {
                            LocalPinnedChats.saveLocalExtraPinsLocked(account, folderId, reconciled);
                        }
                    }
                }
            }
        });
    }

    private static Object wrapGetSavedDialogsDelegate(
            Object origDelegate, int account, boolean reconcileCloud) {
        return createDelegateProxy(origDelegate, (response, error) -> {
            if (response != null && LocalPinnedChats.isEnabled()) {
                LocalSavedPinnedChats.handleSavedDialogsResponse(account, response, reconcileCloud);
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
            Object resp = ClassLoad.newTlInstance(ClassNames.TL_BOOL_TRUE);
            if (resp == null) return;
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
