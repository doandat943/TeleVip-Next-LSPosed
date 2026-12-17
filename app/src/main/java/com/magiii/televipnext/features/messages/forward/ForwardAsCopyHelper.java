package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.NativeConfigController;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionConfig;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionFormatter;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.vault.VaultDatabase;
/**
 * Intercepts forwarding in {@code SendMessagesHelper} to bypass restricted-chat copy
 * restrictions when Removes Content-Saving is enabled and present the interactive
 * {@link ForwardModePickerSheet} (Native Forward /
 * Message Only / With Source Info) with customizable {@link ForwardAttributionFormatter}
 * attribution when enabled.
 * <p>
 * Delegates chat-panel snapshot &amp; picker lifecycle to {@link ForwardAsCopyPanelBridge}
 * and single/album sending &amp; download pipelines to {@link ForwardAsCopySender}.
 */
public class ForwardAsCopyHelper {

    static final int RESULT_OK = 0;
    static final int RESULT_MISSING_MEDIA = 1;
    static final int RESULT_SEND_FAILED = 2;

    private static final long POLL_INTERVAL_MS = 400L;
    private static final long RETRIGGER_DOWNLOAD_MS = 15_000L;
    private static final long DEFAULT_DOWNLOAD_TIMEOUT_MS = 90_000L;
    private static final long LARGE_DOWNLOAD_TIMEOUT_MS = 180_000L;
    private static final long DELETED_DOWNLOAD_TIMEOUT_MS = 12_000L;

    private static final ScheduledExecutorService DOWNLOAD_POLL_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "TeleVipNext-ForwardDownload");
                t.setDaemon(true);
                return t;
            });

    private static final ThreadLocal<Boolean> BYPASS_INTERCEPT = new ThreadLocal<>();
    private static final CopyOnWriteArrayList<PendingForwardTask> ACTIVE_PENDING_TASKS = new CopyOnWriteArrayList<>();
    private static boolean initialized = false;
    private static volatile Field cachedOwnerField = null;
    private static volatile boolean ownerFieldScanned = false;

    static boolean canBypassRestrictedForward(
            boolean removeSaving, boolean attrEnabled, boolean nativeClientBypass) {
        return removeSaving || (attrEnabled && nativeClientBypass);
    }

    private static boolean hasNativeRestrictedForwardSupport() {
        ClientManager.Client current = ClientManager.getCurrent();
        if (current == ClientManager.Client.NagramXF || current == ClientManager.Client.AyuGram) {
            return true;
        }
        return ConfigManager.unlockContentSaving != null
                && ConfigManager.unlockContentSaving.hasNativeEquivalent()
                && Boolean.TRUE.equals(NativeConfigController.getNativeEnabled(
                        Utils.getCurrentActivity(),
                        ConfigManager.unlockContentSaving.getNativeTarget()));
    }

    static boolean isBypassInterceptActive() {
        return Boolean.TRUE.equals(BYPASS_INTERCEPT.get());
    }

    static void setBypassIntercept(boolean active) {
        if (active) {
            BYPASS_INTERCEPT.set(Boolean.TRUE);
        } else {
            BYPASS_INTERCEPT.remove();
        }
    }

    static void clearBypassIntercept() {
        BYPASS_INTERCEPT.remove();
    }

    /** Executes an action while bypassing Forward-As-Copy / attribution sheet interception on this thread. */
    public static void runWithBypassIntercept(Runnable action) {
        if (action == null) return;
        boolean wasBypass = Boolean.TRUE.equals(BYPASS_INTERCEPT.get());
        if (!wasBypass) {
            BYPASS_INTERCEPT.set(Boolean.TRUE);
        }
        try {
            action.run();
        } finally {
            if (!wasBypass) {
                BYPASS_INTERCEPT.remove();
            }
        }
    }

    public static void init() {
        if (initialized) return;
        initialized = true;

        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return;

            String fwdName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageForward");
            if (fwdName == null || "sendMessageForward".equals(fwdName)) {
                fwdName = "sendMessage";
            }

            XposedCompat.hookAllMethods(smhClass, fwdName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(BYPASS_INTERCEPT.get())) {
                        return;
                    }
                    if (param.args == null || param.args.length < 6) return;
                    if (!(param.args[0] instanceof ArrayList) || !(param.args[1] instanceof Long)
                            || !(param.args[2] instanceof Boolean) || !(param.args[3] instanceof Boolean)) {
                        return;
                    }

                    @SuppressWarnings("unchecked")
                    ArrayList<Object> messages = (ArrayList<Object>) param.args[0];
                    if (messages == null || messages.isEmpty()) return;

                    boolean removeSaving = ConfigManager.unlockContentSaving != null
                            && ConfigManager.unlockContentSaving.isEnable();
                    ForwardAttributionFormatter.Config attrConfig = ForwardAttributionConfig.load();
                    boolean attrEnabled = attrConfig.enabled;
                    boolean canBypassRestricted = canBypassRestrictedForward(
                            removeSaving, attrEnabled, attrEnabled && !removeSaving && hasNativeRestrictedForwardSupport());
                    int account = resolveAccount(param.thisObject);
                    boolean hasDeleted = false;
                    for (Object msgObj : messages) {
                        if (msgObj != null && isDeletedMessage(msgObj, account)) {
                            hasDeleted = true;
                            break;
                        }
                    }
                    if (!removeSaving && !attrEnabled && !hasDeleted) {
                        return;
                    }

                    long peer = (Long) param.args[1];
                    boolean forwardFromMyName = (Boolean) param.args[2];
                    boolean hideCaption = (Boolean) param.args[3];
                    boolean notify = param.args.length > 4 && param.args[4] instanceof Boolean ? (Boolean) param.args[4] : true;
                    int scheduleDate = param.args.length > 5 && param.args[5] instanceof Integer ? (Integer) param.args[5] : 0;
                    int scheduleRepeat = param.args.length > 6 && param.args[6] instanceof Integer ? (Integer) param.args[6] : 0;
                    Object replyToTopMsg = extractReplyToTopMsg(param.args);
                    long monoForumPeer = extractMonoForumPeer(param.args);

                    boolean copyNormalFallback = attrEnabled && !forwardFromMyName;
                    boolean checkRestrictions = canBypassRestricted || attrEnabled;

                    ArrayList<Object> restrictedMsgs = new ArrayList<>();
                    ArrayList<Object> normalMsgs = new ArrayList<>();
                    ArrayList<Object> copyBatch = new ArrayList<>();
                    ArrayList<Object> passthrough = new ArrayList<>();
                    for (Object msgObj : messages) {
                        if (msgObj == null) continue;
                        boolean deleted = hasDeleted && isDeletedMessage(msgObj, account);
                        boolean restricted = checkRestrictions && isRestrictedMessage(msgObj, account);
                        if (deleted || restricted) {
                            restrictedMsgs.add(msgObj);
                            if (deleted || canBypassRestricted) {
                                copyBatch.add(msgObj);
                            } else {
                                passthrough.add(msgObj);
                            }
                        } else {
                            normalMsgs.add(msgObj);
                            if (copyNormalFallback) {
                                copyBatch.add(msgObj);
                            } else {
                                passthrough.add(msgObj);
                            }
                        }
                    }

                    if (ForwardAttributionFormatter.shouldShowForwardPicker(attrConfig.enabled, forwardFromMyName)) {
                        boolean allowNative = !normalMsgs.isEmpty();
                        boolean hasAnyHandled = allowNative || (!restrictedMsgs.isEmpty() && (canBypassRestricted || hasDeleted));
                        Method hookedMethod = param.method instanceof Method ? (Method) param.method : null;
                        if (hasAnyHandled && hookedMethod != null && ForwardAsCopyPanelBridge.showInteractiveForwardPicker(
                                param.thisObject, hookedMethod, param.args, messages, restrictedMsgs, normalMsgs,
                                canBypassRestricted, allowNative, peer, hideCaption, notify,
                                scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer, attrConfig)) {
                            param.setResult(0);
                            return;
                        }
                    }

                    if (copyBatch.isEmpty()) return;

                    sendCopies(param.thisObject, copyBatch, peer, forwardFromMyName, hideCaption,
                            notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                            copyNormalFallback, attrConfig);

                    if (passthrough.isEmpty()) {
                        param.setResult(0);
                    } else {
                        param.args[0] = passthrough;
                    }
                }
            });
            initForwardFromMyNameHook(smhClass);
            initPlusShareForwardHook(smhClass);
            ForwardAsCopyPanelBridge.initChatForwardPanelHook();
            initFileLoadNotificationHook();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int readNotificationEventId(Class<?> ncCls, String rawFieldName) {
        try {
            String mapped = Obfuscate.getFieldName("NotificationCenter", rawFieldName);
            for (String candidate : new String[]{mapped, rawFieldName}) {
                if (ForwardAsCopyAttribution.isEmptyStr(candidate)) continue;
                Field f = ReflectHelper.findFieldIfExists(ncCls, candidate);
                if (f != null && Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                    f.setAccessible(true);
                    return f.getInt(null);
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    private static void initFileLoadNotificationHook() {
        try {
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls == null) return;
            final int fileLoadedId = readNotificationEventId(ncCls, "fileLoaded");
            final int fileLoadFailedId = readNotificationEventId(ncCls, "fileLoadFailed");
            String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
            if (ForwardAsCopyAttribution.isEmptyStr(postName)) postName = "postNotificationName";
            XposedCompat.hookAllMethods(ncCls, postName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (ACTIVE_PENDING_TASKS.isEmpty() || param.args == null || param.args.length < 2) {
                        return;
                    }
                    int notifId = (param.args[0] instanceof Integer) ? (Integer) param.args[0] : -1;
                    if (fileLoadedId >= 0 && fileLoadFailedId >= 0 && notifId >= 0
                            && notifId != fileLoadedId && notifId != fileLoadFailedId) {
                        return;
                    }
                    Object[] payload = null;
                    if (param.args[1] instanceof Object[]) {
                        payload = (Object[]) param.args[1];
                    } else if (param.args[0] instanceof Object[]) {
                        payload = (Object[]) param.args[0];
                    }
                    if (payload == null || payload.length < 2 || !(payload[0] instanceof String)) {
                        return;
                    }
                    String fileName = (String) payload[0];
                    int notifAccount = NotificationCenter.resolveAccountFromObject(param.thisObject);
                    if (payload[1] instanceof File
                            && (notifId < 0 || fileLoadedId < 0 || notifId == fileLoadedId)) {
                        for (PendingForwardTask task : ACTIVE_PENDING_TASKS) {
                            if (notifAccount >= 0 && task.account != notifAccount) continue;
                            task.onFileLoaded(fileName);
                        }
                    } else if (payload[1] instanceof Integer
                            && (notifId < 0 || fileLoadFailedId < 0 || notifId == fileLoadFailedId)) {
                        int state = (Integer) payload[1];
                        for (PendingForwardTask task : ACTIVE_PENDING_TASKS) {
                            if (notifAccount >= 0 && task.account != notifAccount) continue;
                            task.onFileLoadFailed(fileName, state);
                        }
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Intercepts Plus Messenger's custom {@code processForwardFromMyName(ArrayList, long)} path
     * ("Forward without quote") only for restricted ({@code noforwards}) messages so they are
     * copied and re-uploaded locally, while leaving non-restricted messages on the native fast path.
     */
    private static void initForwardFromMyNameHook(Class<?> smhClass) {
        try {
            Method target = resolveProcessForwardFromMyNameMethod(smhClass);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 2) {
                        return;
                    }
                    interceptRestrictedCopyForward(param, smhClass, true, true, 0, null);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static Method resolveProcessForwardFromMyNameMethod(Class<?> smhClass) {
        if (smhClass == null) return null;
        return resolveProcessForwardFromMyNameMethod(
                smhClass, Obfuscate.getMethodName("SendMessagesHelper", "processForwardFromMyName"));
    }

    static Method resolveProcessForwardFromMyNameMethod(Class<?> smhClass, String mappedName) {
        if (smhClass == null) return null;
        if (!ForwardAsCopyAttribution.isEmptyStr(mappedName)) {
            Method mapped = ReflectHelper.findMethodExactIfExists(
                    smhClass, mappedName, ArrayList.class, long.class);
            if (isValidInstanceVoidMethod(mapped)) {
                return mapped;
            }
        }
        if (!"processForwardFromMyName".equals(mappedName)) {
            Method raw = ReflectHelper.findMethodExactIfExists(
                    smhClass, "processForwardFromMyName", ArrayList.class, long.class);
            if (isValidInstanceVoidMethod(raw)) {
                return raw;
            }
        }
        // R8 fallback: accept only a unique non-static void (ArrayList, long) method on SendMessagesHelper.
        // Official Telegram does not declare this 2-arg overload (0 matches -> returns null cleanly);
        // Plus Messenger declares exactly one (the obfuscated processForwardFromMyName method).
        Method uniqueCandidate = null;
        for (Method m : smhClass.getDeclaredMethods()) {
            if (!isValidInstanceVoidMethod(m) || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && pt[0] == ArrayList.class && pt[1] == long.class) {
                if (uniqueCandidate != null) {
                    return null;
                }
                uniqueCandidate = m;
            }
        }
        return uniqueCandidate;
    }

    private static boolean isValidInstanceVoidMethod(Method m) {
        return m != null
                && !Modifier.isStatic(m.getModifiers())
                && m.getReturnType() == void.class;
    }

    /**
     * Intercepts Plus Messenger's {@code ShareAlert} copy-forward helper
     * ({@code PlusForwardHelper.processForwardFromMyName(ArrayList, long, boolean, int, MessageObject)})
     * triggered whenever Quote is unchecked or Edit is checked, routing restricted messages through
     * {@link #sendCopies} while keeping non-restricted messages on the native path.
     */
    private static void initPlusShareForwardHook(final Class<?> smhClass) {
        try {
            Class<?> helperCls = ClassLoad.getClass(ClassNames.PLUS_FORWARD_HELPER, Utils.classLoader, false);
            if (helperCls == null) return;
            String methodName = Obfuscate.getMethodName("PlusForwardHelper", "processForwardFromMyName");
            Method target = resolvePlusShareForwardMethod(helperCls, methodName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 5) {
                        return;
                    }
                    boolean notify = !(param.args[2] instanceof Boolean) || (Boolean) param.args[2];
                    int scheduleDate = param.args[3] instanceof Integer ? (Integer) param.args[3] : 0;
                    Object replyToTopMsg = isMessageObjectInstance(param.args[4]) ? param.args[4] : null;
                    interceptRestrictedCopyForward(param, smhClass, false, notify, scheduleDate, replyToTopMsg);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static Method resolvePlusShareForwardMethod(Class<?> helperCls, String mappedName) {
        if (helperCls == null) return null;
        Method rawMatch = null;
        Method uniqueFallback = null;
        int fallbackCount = 0;
        for (Method m : helperCls.getDeclaredMethods()) {
            if (!isValidInstanceVoidMethod(m) || m.isSynthetic() || m.isBridge()) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 5 && pt[0] == ArrayList.class && pt[1] == long.class
                    && pt[2] == boolean.class && pt[3] == int.class && !pt[4].isPrimitive()) {
                if (!ForwardAsCopyAttribution.isEmptyStr(mappedName) && m.getName().equals(mappedName)) {
                    return m;
                }
                if ("processForwardFromMyName".equals(m.getName())) {
                    rawMatch = m;
                }
                uniqueFallback = m;
                fallbackCount++;
            }
        }
        if (rawMatch != null) return rawMatch;
        return fallbackCount == 1 ? uniqueFallback : null;
    }

    private static void interceptRestrictedCopyForward(
            BaseMethodHook.MethodHookParam param,
            Class<?> smhClass,
            boolean useThisAsSmh,
            boolean notify,
            int scheduleDate,
            Object replyToTopMsg) {
        if (Boolean.TRUE.equals(BYPASS_INTERCEPT.get())) {
            return;
        }
        boolean removeSaving = ConfigManager.unlockContentSaving != null
                && ConfigManager.unlockContentSaving.isEnable();
        if (param.args == null || param.args.length < 2
                || !(param.args[0] instanceof ArrayList)
                || !(param.args[1] instanceof Long)) {
            return;
        }

        @SuppressWarnings("unchecked")
        ArrayList<Object> messages = (ArrayList<Object>) param.args[0];
        if (messages == null || messages.isEmpty()) {
            return;
        }

        int account = resolveAccount(param.thisObject);
        ArrayList<Object> restrictedCopy = new ArrayList<>();
        ArrayList<Object> passthrough = new ArrayList<>();
        partitionRestrictedMessages(messages, account, removeSaving, restrictedCopy, passthrough);
        if (restrictedCopy.isEmpty()) {
            return;
        }

        Object smh = useThisAsSmh
                ? param.thisObject
                : getSendMessagesHelperInstance(smhClass, account);
        if (smh == null) {
            return;
        }

        long peer = (Long) param.args[1];
        sendCopies(smh, restrictedCopy, peer, true, false,
                notify, scheduleDate, 0, replyToTopMsg, 0L, false, null);

        if (passthrough.isEmpty()) {
            param.setResult(null);
        } else {
            param.args[0] = passthrough;
        }
    }

    static int resolveAccount(Object controllerObj) {
        if (controllerObj != null) {
            try {
                Field f = MappedReflect.resolveField(controllerObj.getClass(), "BaseController", "currentAccount");
                if (f != null && f.getType() == int.class) {
                    f.setAccessible(true);
                    int acc = f.getInt(controllerObj);
                    if (acc >= 0) {
                        return acc;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return UserConfig.getSelectedAccount();
    }

    private static void partitionRestrictedMessages(
            ArrayList<Object> messages,
            int account,
            boolean removeSaving,
            ArrayList<Object> restrictedOut,
            ArrayList<Object> passthroughOut) {
        for (Object msgObj : messages) {
            if (msgObj == null) continue;
            if (isDeletedMessage(msgObj, account)
                    || (removeSaving && isRestrictedMessage(msgObj, account))) {
                restrictedOut.add(msgObj);
            } else {
                passthroughOut.add(msgObj);
            }
        }
    }

    private static Object getSendMessagesHelperInstance(Class<?> smhClass, int account) {
        if (smhClass == null) return null;
        String getInst = Obfuscate.getMethodName("SendMessagesHelper", "getInstance");
        String methodName = ForwardAsCopyAttribution.isEmptyStr(getInst) ? "getInstance" : getInst;
        try {
            Method m = ReflectHelper.findMethodExactIfExists(smhClass, methodName, int.class);
            if (m == null && !"getInstance".equals(methodName)) {
                m = ReflectHelper.findMethodExactIfExists(smhClass, "getInstance", int.class);
            }
            if (m == null) {
                Method unique = null;
                for (Method cand : smhClass.getDeclaredMethods()) {
                    if (Modifier.isStatic(cand.getModifiers()) && cand.getReturnType() == smhClass
                            && !cand.isSynthetic() && !cand.isBridge()) {
                        Class<?>[] pt = cand.getParameterTypes();
                        if (pt.length == 1 && pt[0] == int.class) {
                            if (unique != null) {
                                unique = null;
                                break;
                            }
                            unique = cand;
                        }
                    }
                }
                m = unique;
            }
            if (m != null && Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m.invoke(null, account);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return null;
    }

    static Object extractReplyToTopMsg(Object[] args) {
        if (args == null) return null;
        for (int i = 5; i < args.length; i++) {
            Object arg = args[i];
            if (arg != null && isMessageObjectInstance(arg)) {
                return arg;
            }
        }
        return null;
    }

    static long extractMonoForumPeer(Object[] args) {
        if (args == null) return 0L;
        if (args.length == 7 && args[6] instanceof Long) {
            return (Long) args[6];
        }
        int longCount = 0;
        for (int i = 6; i < args.length; i++) {
            if (args[i] instanceof Long) {
                longCount++;
                if (longCount == 2) {
                    return (Long) args[i];
                }
            }
        }
        return 0L;
    }

    static boolean isMessageObjectInstance(Object arg) {
        if (arg == null) return false;
        Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (moCls != null && moCls.isInstance(arg)) return true;
        return arg.getClass().getName().contains("MessageObject");
    }

    static boolean isDeletedFlags(int flags) {
        return (flags & ShowDeletedMessages.FLAG_DELETED) != 0;
    }

    static boolean isDeletedMessage(Object msgObj, int account) {
        try {
            Object owner = getOwner(msgObj);
            if (owner == null) return false;
            if (isDeletedFlags(MappedReflect.getInt(owner, "TLRPC$Message", "flags", 0))) {
                return true;
            }
            int msgId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
            if (msgId > 0) {
                long dialogId = getMessageDialogId(msgObj, owner);
                boolean isChannel = ShowDeletedMessages.resolveChannelId(owner) > 0L;
                return VaultDatabase.getCachedDeletedAtMs(account, dialogId, msgId, isChannel) > 0L;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isRestrictedMessage(Object msgObj, int account) {
        try {
            Object owner = getOwner(msgObj);
            if (owner != null && MappedReflect.getBoolean(owner, "TLRPC$Message", "noforwards", false)) {
                return true;
            }
            long dialogId = getMessageDialogId(msgObj, owner);
            MessagesController mcWrapper = MessagesController.getInstance(account);
            Object mc = mcWrapper != null ? mcWrapper.getMessagesControllerObject() : null;
            if (dialogId < 0) {
                Object chat = getChatById(mc, -dialogId);
                if (chat != null && MappedReflect.getBoolean(chat, "TLRPC$Chat", "noforwards", false)) {
                    return true;
                }
            } else if (dialogId > 0) {
                Object userFull = getUserFullById(mc, dialogId);
                if (userFull != null && (MappedReflect.getBoolean(userFull, "TLRPC$UserFull", "noforwards_peer_enabled", false)
                        || MappedReflect.getBoolean(userFull, "TLRPC$UserFull", "noforwards_my_enabled", false))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static long getMessageDialogId(Object msgObj, Object owner) {
        try {
            com.magiii.televipnext.telegram.virtuals.messenger.MessageObject mo =
                    new com.magiii.televipnext.telegram.virtuals.messenger.MessageObject(msgObj);
            long did = mo.getDialogId();
            if (did != 0L) return did;
        } catch (Throwable ignored) {}
        if (owner != null) {
            long did = MappedReflect.getLong(owner, MappingKeys.OWNER_TLRPC_MESSAGE, MappingKeys.FIELD_DIALOG_ID, 0L);
            if (did != 0L) return did;
            Object peerId = MappedReflect.getObject(owner, "TLRPC$Message", "peer_id");
            if (peerId != null) {
                long channelId = MappedReflect.getLong(peerId, "TLRPC$Peer", "channel_id", 0L);
                if (channelId != 0L) return -channelId;
                long chatId = MappedReflect.getLong(peerId, "TLRPC$Peer", "chat_id", 0L);
                if (chatId != 0L) return -chatId;
                long userId = MappedReflect.getLong(peerId, "TLRPC$Peer", "user_id", 0L);
                if (userId != 0L) return userId;
            }
        }
        return 0L;
    }

    static Object getChatById(Object mc, long chatId) {
        if (mc == null) return null;
        String getChatName = Obfuscate.getMethodName("MessagesController", "getChat");
        if (getChatName != null && !"getChat".equals(getChatName)) {
            Method mBoxed = ReflectHelper.findMethodExactIfExists(mc.getClass(), getChatName, Long.class);
            if (mBoxed != null) {
                try { return mBoxed.invoke(mc, Long.valueOf(chatId)); } catch (Throwable ignored) {}
            }
            Method mLong = ReflectHelper.findMethodExactIfExists(mc.getClass(), getChatName, long.class);
            if (mLong != null) {
                try { return mLong.invoke(mc, chatId); } catch (Throwable ignored) {}
            }
        }
        Method mBoxedFb = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getChat", Long.class);
        if (mBoxedFb != null) {
            try { return mBoxedFb.invoke(mc, Long.valueOf(chatId)); } catch (Throwable ignored) {}
        }
        Method mLongFb = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getChat", long.class);
        if (mLongFb != null) {
            try { return mLongFb.invoke(mc, chatId); } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Object getUserFullById(Object mc, long userId) {
        if (mc == null) return null;
        String getFull = Obfuscate.getMethodName("MessagesController", "getUserFull");
        if (getFull != null && !"getUserFull".equals(getFull)) {
            Method mLong = ReflectHelper.findMethodExactIfExists(mc.getClass(), getFull, long.class);
            if (mLong != null) {
                try { return mLong.invoke(mc, userId); } catch (Throwable ignored) {}
            }
            Method mBoxed = ReflectHelper.findMethodExactIfExists(mc.getClass(), getFull, Long.class);
            if (mBoxed != null) {
                try { return mBoxed.invoke(mc, Long.valueOf(userId)); } catch (Throwable ignored) {}
            }
        }
        Method mLongFb = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getUserFull", long.class);
        if (mLongFb != null) {
            try { return mLongFb.invoke(mc, userId); } catch (Throwable ignored) {}
        }
        Class<?> userFullCls = ClassLoad.getClass(ClassNames.TLRPC_USER_FULL, Utils.classLoader, false);
        if (userFullCls != null) {
            for (Method m : mc.getClass().getDeclaredMethods()) {
                Class<?>[] pt = m.getParameterTypes();
                if (!Modifier.isStatic(m.getModifiers()) && pt.length == 1
                        && (pt[0] == long.class || pt[0] == Long.class)
                        && userFullCls.isAssignableFrom(m.getReturnType())) {
                    try {
                        m.setAccessible(true);
                        return m.invoke(mc, pt[0] == Long.class ? Long.valueOf(userId) : userId);
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    static Object getUserById(Object mc, long userId) {
        if (mc == null) return null;
        String getUserName = Obfuscate.getMethodName("MessagesController", "getUser");
        if (getUserName != null && !"getUser".equals(getUserName)) {
            Method mBoxed = ReflectHelper.findMethodExactIfExists(mc.getClass(), getUserName, Long.class);
            if (mBoxed != null) {
                try { return mBoxed.invoke(mc, Long.valueOf(userId)); } catch (Throwable ignored) {}
            }
            Method mLong = ReflectHelper.findMethodExactIfExists(mc.getClass(), getUserName, long.class);
            if (mLong != null) {
                try { return mLong.invoke(mc, userId); } catch (Throwable ignored) {}
            }
        }
        Method mBoxedFb = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getUser", Long.class);
        if (mBoxedFb != null) {
            try { return mBoxedFb.invoke(mc, Long.valueOf(userId)); } catch (Throwable ignored) {}
        }
        Method mLongFb = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getUser", long.class);
        if (mLongFb != null) {
            try { return mLongFb.invoke(mc, userId); } catch (Throwable ignored) {}
        }
        return null;
    }

    /**
     * Copies a single Telegram {@code MessageObject} directly to {@code targetPeer} (Saved Messages,
     * current chat for Repeat +1, or any chosen dialog for Forward Without Quote/Caption).
     * Works for both restricted and unrestricted chats, with automatic media download if needed.
     */
    public static boolean copyMessageToPeer(
            int account, Object rawMsgObj, long targetPeer, boolean hideCaption) {
        return copyMessageToPeer(account, rawMsgObj, targetPeer, true, hideCaption, false);
    }

    /** Copies a single message or full album (when {@code chatFrag} contains sibling items). */
    public static boolean copyMessageOrAlbumToPeer(
            int account, Object chatFrag, Object rawMsgObj, long targetPeer, boolean hideCaption) {
        return copyMessageOrAlbumToPeer(account, chatFrag, rawMsgObj, targetPeer, true, hideCaption, false);
    }

    /** Copies or forwards a single message or full album to {@code targetPeer} with explicit quote/caption/silent flags. */
    public static boolean copyMessageOrAlbumToPeer(
            int account, Object chatFrag, Object rawMsgObj, long targetPeer,
            boolean removeQuote, boolean hideCaption, boolean silent) {
        if (rawMsgObj == null || targetPeer == 0L) return false;
        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return false;
            Object smh = getSendMessagesHelperInstance(smhClass, account);
            if (smh == null) return false;
            List<Object> items = collectAlbumFromChatFragment(chatFrag, rawMsgObj);
            if (items.isEmpty()) items = Collections.singletonList(rawMsgObj);
            boolean restricted = isRestrictedBucket(items, account);
            boolean notify = !silent;
            if (!removeQuote && !restricted
                    && invokeNativeForwardList(smh, smhClass, items, targetPeer, hideCaption, notify)) {
                return true;
            }
            boolean allowServerRef = !restricted;
            ForwardAttributionFormatter.Config attrCfg = removeQuote
                    ? new ForwardAttributionFormatter.Config(false, false, false, false, false, false, false, 0, 0, 0, 0)
                    : ForwardAttributionConfig.load();
            sendCopies(smh, items, targetPeer, removeQuote, hideCaption, notify, 0, 0,
                    null, 0L, allowServerRef, attrCfg);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public static boolean sendPlainTextToPeer(int account, long targetPeer, String text, boolean notify) {
        if (targetPeer == 0L || text == null || text.isEmpty()) return false;
        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return false;
            Object smh = getSendMessagesHelperInstance(smhClass, account);
            if (smh == null) return false;
            return ForwardAsCopySender.sendTextParams(smh, text, targetPeer, null, 0L, null, null, notify, 0, 0);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    /**
     * Sends archived local text and/or a local media file directly inside Telegram to {@code targetPeer}
     * using native {@code SendMessagesHelper} pipelines (photo, video, voice note, document, or text).
     */
    public static boolean sendLocalContentToPeer(
            int account,
            long targetPeer,
            File mediaFile,
            String text,
            String mediaSummary,
            boolean notify) {
        if (targetPeer == 0L) return false;
        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return false;
            Object smh = getSendMessagesHelperInstance(smhClass, account);
            if (smh == null) return false;
            return ForwardAsCopySender.sendLocalContentToPeer(
                    smh, account, targetPeer, mediaFile, text, mediaSummary, notify);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    /**
     * Generates and caches a video thumbnail on a background thread before dispatching video sends
     * so {@code SendMessagesHelper.prepareSendingMedia} preserves video playback metadata.
     */
    public static void prewarmLocalMediaThumbnailIfNeeded(File mediaFile, String mediaSummary) {
        if (mediaFile == null || !mediaFile.isFile()) return;
        if (ForwardAsCopySender.classifyLocalMediaKind(mediaFile.getName(), mediaSummary)
                == ForwardAsCopySender.LOCAL_MEDIA_VIDEO) {
            ForwardAsCopySender.ensureVideoThumbnail(mediaFile);
        }
    }

    /**
     * Copies or forwards a single message to {@code targetPeer} with explicit quote, caption, and silent flags.
     */
    public static boolean copyMessageToPeer(
            int account, Object rawMsgObj, long targetPeer, boolean removeQuote, boolean hideCaption, boolean silent) {
        return copyMessageOrAlbumToPeer(account, null, rawMsgObj, targetPeer, removeQuote, hideCaption, silent);
    }

    static List<Object> collectAlbumFromChatFragment(Object chatFrag, Object rawMsgObj) {
        if (rawMsgObj == null) return Collections.emptyList();
        Object owner = getOwner(rawMsgObj);
        long groupedId = owner != null ? MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L) : 0L;
        if (groupedId == 0L || chatFrag == null) {
            return Collections.singletonList(rawMsgObj);
        }
        long targetDialogId = getMessageDialogId(rawMsgObj, owner);
        List<Object> bestMatch = null;
        for (Class<?> c = chatFrag.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!List.class.isAssignableFrom(f.getType()) && f.getType() != Object.class) continue;
                Object val;
                try {
                    f.setAccessible(true);
                    val = f.get(chatFrag);
                } catch (Throwable ignored) {
                    continue;
                }
                if (!(val instanceof List<?>)) continue;
                List<?> list = (List<?>) val;
                if (list.size() < 2) continue;
                LinkedHashMap<Integer, Object> byId = new LinkedHashMap<>();
                List<Object> zeroIdExtras = null;
                boolean sawMessageType = false;
                for (int i = 0, n = list.size(); i < n; i++) {
                    Object el = list.get(i);
                    if (el == null) continue;
                    if (!sawMessageType) {
                        if (!rawMsgObj.getClass().isInstance(el) && getOwner(el) == null) {
                            break;
                        }
                        sawMessageType = true;
                    }
                    Object elOwner = getOwner(el);
                    if (elOwner == null) continue;
                    long gid = MappedReflect.getLong(elOwner, "TLRPC$Message", "grouped_id", 0L);
                    if (gid != groupedId) continue;
                    if (targetDialogId != 0L) {
                        long elDialogId = getMessageDialogId(el, elOwner);
                        if (elDialogId != 0L && elDialogId != targetDialogId) continue;
                    }
                    int id = extractMessageId(el);
                    if (id != 0) {
                        if (!byId.containsKey(id)) {
                            byId.put(id, el);
                        }
                    } else {
                        if (zeroIdExtras == null) zeroIdExtras = new ArrayList<>(2);
                        if (!zeroIdExtras.contains(el)) zeroIdExtras.add(el);
                    }
                    if (byId.size() + (zeroIdExtras != null ? zeroIdExtras.size() : 0) >= 20) {
                        break;
                    }
                }
                int total = byId.size() + (zeroIdExtras != null ? zeroIdExtras.size() : 0);
                if (total > 1 && (bestMatch == null || total > bestMatch.size())) {
                    List<Object> combined = new ArrayList<>(total);
                    combined.addAll(byId.values());
                    if (zeroIdExtras != null) combined.addAll(zeroIdExtras);
                    bestMatch = combined;
                }
            }
        }
        if (bestMatch == null || bestMatch.size() <= 1) {
            return Collections.singletonList(rawMsgObj);
        }
        int selfId = extractMessageId(rawMsgObj);
        if (selfId != 0) {
            boolean hasSelf = false;
            for (Object item : bestMatch) {
                if (extractMessageId(item) == selfId) {
                    hasSelf = true;
                    break;
                }
            }
            if (!hasSelf) bestMatch.add(rawMsgObj);
        } else if (!bestMatch.contains(rawMsgObj)) {
            bestMatch.add(rawMsgObj);
        }
        bestMatch.sort((a, b) -> Integer.compare(extractMessageId(a), extractMessageId(b)));
        return bestMatch;
    }

    private static boolean invokeNativeForwardList(
            Object smh, Class<?> smhClass, List<Object> rawMsgs, long targetPeer, boolean hideCaption, boolean notify) {
        if (rawMsgs == null || rawMsgs.isEmpty()) return false;
        try {
            String fwdName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageForward");
            if (ForwardAsCopyAttribution.isEmptyStr(fwdName) || "sendMessageForward".equals(fwdName)) {
                fwdName = "sendMessage";
            }
            Method best = null;
            for (Method m : smhClass.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || !fwdName.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 5 && pt[0] == ArrayList.class && pt[1] == long.class
                        && pt[2] == boolean.class && pt[3] == boolean.class && pt[4] == boolean.class) {
                    if (best == null || pt.length < best.getParameterTypes().length) {
                        best = m;
                    }
                }
            }
            if (best == null) return false;
            Class<?>[] pt = best.getParameterTypes();
            Object[] args = new Object[pt.length];
            args[0] = new ArrayList<>(rawMsgs);
            args[1] = targetPeer;
            args[2] = Boolean.FALSE;
            args[3] = hideCaption;
            args[4] = notify;
            for (int i = 5; i < pt.length; i++) {
                if (pt[i] == int.class) args[i] = 0;
                else if (pt[i] == long.class) args[i] = 0L;
                else if (pt[i] == boolean.class) args[i] = Boolean.FALSE;
            }
            BYPASS_INTERCEPT.set(Boolean.TRUE);
            try {
                best.setAccessible(true);
                best.invoke(smh, args);
                return true;
            } finally {
                BYPASS_INTERCEPT.remove();
            }
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    /** Resolves an existing local cached media file for a Telegram {@code MessageObject}, or null. */
    public static File resolveLocalMediaFile(int account, Object rawMsgObj) {
        return ForwardAsCopyMediaResolver.resolveLocalMediaFile(account, rawMsgObj);
    }

    static List<List<Object>> buildAlbumBuckets(List<Object> messages) {
        if (messages == null || messages.isEmpty()) return Collections.emptyList();
        List<List<Object>> orderedBuckets = new ArrayList<>(messages.size());
        Map<Long, List<Object>> groupedBuckets = new HashMap<>();
        for (Object msgObj : messages) {
            if (msgObj == null) continue;
            Object owner = getOwner(msgObj);
            long groupedId = owner != null ? MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L) : 0L;
            if (groupedId != 0L) {
                List<Object> bucket = groupedBuckets.get(groupedId);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    groupedBuckets.put(groupedId, bucket);
                    orderedBuckets.add(bucket);
                }
                bucket.add(msgObj);
            } else {
                List<Object> single = new ArrayList<>(1);
                single.add(msgObj);
                orderedBuckets.add(single);
            }
        }
        for (List<Object> bucket : orderedBuckets) {
            if (bucket.size() > 1) {
                bucket.sort((a, b) -> Integer.compare(extractMessageId(a), extractMessageId(b)));
            }
        }
        return orderedBuckets;
    }

    private static int extractMessageId(Object msgObj) {
        Object owner = getOwner(msgObj);
        return owner != null ? MappedReflect.getInt(owner, "TLRPC$Message", "id", 0) : 0;
    }

    private static boolean isRestrictedBucket(List<Object> bucket, int account) {
        if (bucket == null) return false;
        for (Object msgObj : bucket) {
            if (isDeletedMessage(msgObj, account) || isRestrictedMessage(msgObj, account)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDeletedBucket(List<Object> bucket, int account) {
        if (bucket == null) return false;
        for (Object msgObj : bucket) {
            if (isDeletedMessage(msgObj, account)) {
                return true;
            }
        }
        return false;
    }

    private static boolean resolveBucketAllowServerRef(
            List<Object> bucket, int account, boolean allowServerMediaRef) {
        return allowServerMediaRef && !isRestrictedBucket(bucket, account);
    }

    private static boolean isBucketReadyForSend(
            List<Object> bucket,
            int account,
            long peer,
            boolean forwardFromMyName,
            long monoForumPeer,
            boolean bucketAllowRef,
            ForwardAttributionFormatter.Config attrConfig) {
        if (ForwardAsCopyServerFastPath.canUseForBucket(
                bucket, peer, forwardFromMyName, monoForumPeer, bucketAllowRef, attrConfig)) {
            return true;
        }
        return ForwardAsCopySender.isBucketReady(bucket, account, bucketAllowRef, false);
    }

    static void sendCopies(Object smh, List<Object> messages, long peer,
                           boolean forwardFromMyName, boolean hideCaption,
                           boolean notify, int scheduleDate, int scheduleRepeat,
                           Object replyToTopMsg, long monoForumPeer, boolean allowServerMediaRef,
                           ForwardAttributionFormatter.Config attrConfig) {
        List<List<Object>> orderedBuckets = buildAlbumBuckets(messages);
        if (orderedBuckets.isEmpty()) return;

        int account = resolveAccount(smh);

        int idx = 0;
        boolean missingMediaNotified = false;
        boolean sendFailedNotified = false;
        while (idx < orderedBuckets.size()) {
            List<Object> bucket = orderedBuckets.get(idx);
            boolean bucketAllowRef = resolveBucketAllowServerRef(bucket, account, allowServerMediaRef);
            boolean fastServerForward = ForwardAsCopyServerFastPath.canUseForBucket(
                    bucket, peer, forwardFromMyName, monoForumPeer, bucketAllowRef, attrConfig);
            if (!fastServerForward) {
                if (!ForwardAsCopySender.isBucketReady(bucket, account, bucketAllowRef, false)) {
                    break;
                }
                if (ForwardAsCopySender.hasUncachedVideoThumbnail(bucket, account, bucketAllowRef, false)) {
                    break;
                }
            }
            int r = ForwardAsCopySender.sendBucket(smh, account, bucket, peer, forwardFromMyName, hideCaption,
                    notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer, bucketAllowRef, false, attrConfig);
            if (r == RESULT_MISSING_MEDIA) missingMediaNotified = true;
            else if (r == RESULT_SEND_FAILED) sendFailedNotified = true;
            idx++;
        }

        if (idx >= orderedBuckets.size()) {
            notifyErrorToast(missingMediaNotified, sendFailedNotified);
            return;
        }

        boolean startedAny = false;
        boolean hasUncachedThumb = false;
        for (int i = idx; i < orderedBuckets.size(); i++) {
            List<Object> b = orderedBuckets.get(i);
            boolean bucketAllowRef = resolveBucketAllowServerRef(b, account, allowServerMediaRef);
            if (!isBucketReadyForSend(b, account, peer, forwardFromMyName, monoForumPeer, bucketAllowRef, attrConfig)) {
                if (ForwardAsCopySender.triggerDownloadsForBucket(b, account)) {
                    startedAny = true;
                }
            } else if (!ForwardAsCopyServerFastPath.canUseForBucket(
                    b, peer, forwardFromMyName, monoForumPeer, bucketAllowRef, attrConfig)
                    && ForwardAsCopySender.hasUncachedVideoThumbnail(b, account, bucketAllowRef, false)) {
                hasUncachedThumb = true;
            }
        }

        if (!startedAny && !hasUncachedThumb) {
            for (int i = idx; i < orderedBuckets.size(); i++) {
                List<Object> b = orderedBuckets.get(i);
                boolean bucketAllowRef = resolveBucketAllowServerRef(b, account, allowServerMediaRef);
                List<Object> readyItems = new ArrayList<>();
                List<Object> unreadyItems = new ArrayList<>();
                ForwardAsCopySender.partitionBucketReadiness(b, account, bucketAllowRef, true, readyItems, unreadyItems);
                if (!readyItems.isEmpty()) {
                    int r = ForwardAsCopySender.sendBucket(smh, account, readyItems, peer, forwardFromMyName, hideCaption,
                            notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer, bucketAllowRef, true, attrConfig);
                    if (r == RESULT_MISSING_MEDIA) missingMediaNotified = true;
                    else if (r == RESULT_SEND_FAILED) sendFailedNotified = true;
                }
                if (!unreadyItems.isEmpty()) {
                    missingMediaNotified = true;
                }
            }
            notifyErrorToast(missingMediaNotified, sendFailedNotified);
            return;
        }

        if (startedAny) {
            AndroidHelpers.showToast(null, Translator.get(Keys.DownloadingMediaToForward));
        }
        PendingForwardTask task = new PendingForwardTask(
                smh, account, orderedBuckets, idx, peer, forwardFromMyName, hideCaption,
                notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer, allowServerMediaRef, attrConfig);
        task.start(hasUncachedThumb && !startedAny);
    }

    private static final class PendingForwardTask {
        final Object smh;
        final int account;
        final List<List<Object>> buckets;
        final long peer;
        final boolean forwardFromMyName;
        final boolean hideCaption;
        final boolean notify;
        final int scheduleDate;
        final int scheduleRepeat;
        final Object replyToTopMsg;
        final long monoForumPeer;
        final boolean allowServerMediaRef;
        final ForwardAttributionFormatter.Config attrConfig;

        int nextIdx;
        long bucketStartMs;
        boolean retriggered;
        int headFailCount;
        Set<String> headExpectedFiles;
        boolean missingToastShown;
        boolean failedToastShown;
        volatile boolean finished;
        volatile ScheduledFuture<?> future;

        PendingForwardTask(Object smh, int account, List<List<Object>> buckets, int startIdx, long peer,
                           boolean forwardFromMyName, boolean hideCaption, boolean notify,
                           int scheduleDate, int scheduleRepeat, Object replyToTopMsg,
                           long monoForumPeer, boolean allowServerMediaRef, ForwardAttributionFormatter.Config attrConfig) {
            this.smh = smh;
            this.account = account;
            this.buckets = buckets;
            this.nextIdx = startIdx;
            this.peer = peer;
            this.forwardFromMyName = forwardFromMyName;
            this.hideCaption = hideCaption;
            this.notify = notify;
            this.scheduleDate = scheduleDate;
            this.scheduleRepeat = scheduleRepeat;
            this.replyToTopMsg = replyToTopMsg;
            this.monoForumPeer = monoForumPeer;
            this.allowServerMediaRef = allowServerMediaRef;
            this.attrConfig = attrConfig;
            this.bucketStartMs = System.currentTimeMillis();
            this.headExpectedFiles = ForwardAsCopySender.collectExpectedFileNames(
                    startIdx < buckets.size() ? buckets.get(startIdx) : null, account);
        }

        void start(boolean immediateTick) {
            ACTIVE_PENDING_TASKS.add(this);
            future = DOWNLOAD_POLL_EXECUTOR.scheduleAtFixedRate(
                    this::pollTick, POLL_INTERVAL_MS, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
            if (immediateTick) {
                DOWNLOAD_POLL_EXECUTOR.execute(this::pollTick);
            }
        }

        void onFileLoaded(String fileName) {
            if (finished || ForwardAsCopyAttribution.isEmptyStr(fileName)) return;
            DOWNLOAD_POLL_EXECUTOR.execute(() -> {
                if (finished) return;
                if (headExpectedFiles == null || headExpectedFiles.isEmpty()
                        || headExpectedFiles.contains(fileName)) {
                    pollTick();
                }
            });
        }

        void onFileLoadFailed(String fileName, int state) {
            if (finished || ForwardAsCopyAttribution.isEmptyStr(fileName)) return;
            DOWNLOAD_POLL_EXECUTOR.execute(() -> {
                if (finished || nextIdx >= buckets.size()) return;
                if (headExpectedFiles == null || !headExpectedFiles.contains(fileName)) {
                    return;
                }
                List<Object> head = buckets.get(nextIdx);
                boolean bucketAllowRef = resolveBucketAllowServerRef(head, account, allowServerMediaRef);
                if (ForwardAsCopySender.isBucketReady(head, account, bucketAllowRef, false)) {
                    pollTick();
                    return;
                }
                headFailCount++;
                if (!retriggered && state != 1) {
                    retriggered = true;
                    MainThread.post(() -> ForwardAsCopySender.triggerDownloadsForBucket(head, account));
                    return;
                }
                if (state == 1 || headFailCount >= 2) {
                    dispatchReadyOnlyAndAdvance(head, bucketAllowRef);
                    pollTick();
                }
            });
        }

        private void pollTick() {
            if (finished) return;
            try {
                while (nextIdx < buckets.size()) {
                    List<Object> head = buckets.get(nextIdx);
                    boolean bucketAllowRef = resolveBucketAllowServerRef(head, account, allowServerMediaRef);
                    if (isBucketReadyForSend(head, account, peer, forwardFromMyName, monoForumPeer, bucketAllowRef, attrConfig)) {
                        dispatchBucket(head, bucketAllowRef, false);
                        advance();
                        continue;
                    }

                    long elapsed = System.currentTimeMillis() - bucketStartMs;
                    long timeoutMs = isDeletedBucket(head, account)
                            ? DELETED_DOWNLOAD_TIMEOUT_MS
                            : (ForwardAsCopySender.hasLargeMedia(head) ? LARGE_DOWNLOAD_TIMEOUT_MS : DEFAULT_DOWNLOAD_TIMEOUT_MS);
                    if (!retriggered && elapsed >= RETRIGGER_DOWNLOAD_MS) {
                        retriggered = true;
                        MainThread.post(() -> ForwardAsCopySender.triggerDownloadsForBucket(head, account));
                    }
                    if (elapsed >= timeoutMs) {
                        dispatchReadyOnlyAndAdvance(head, bucketAllowRef);
                        continue;
                    }
                    break;
                }

                if (nextIdx >= buckets.size()) {
                    finish();
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        private void dispatchReadyOnlyAndAdvance(List<Object> head, boolean bucketAllowRef) {
            List<Object> readyItems = new ArrayList<>();
            List<Object> unreadyItems = new ArrayList<>();
            ForwardAsCopySender.partitionBucketReadiness(head, account, bucketAllowRef, true, readyItems, unreadyItems);
            if (!readyItems.isEmpty()) {
                dispatchBucket(readyItems, bucketAllowRef, true);
            }
            if (!unreadyItems.isEmpty()) {
                MainThread.post(() -> {
                    if (!missingToastShown) {
                        missingToastShown = true;
                        AndroidHelpers.showToast(null, Translator.get(Keys.DownloadMediaForForwardFailed));
                    }
                });
            }
            advance();
        }

        private void dispatchBucket(List<Object> items, boolean bucketAllowRef, boolean allowFallbackPhotoSize) {
            if (!ForwardAsCopyServerFastPath.canUseForBucket(
                    items, peer, forwardFromMyName, monoForumPeer, bucketAllowRef, attrConfig)) {
                ForwardAsCopySender.prewarmVideoThumbnailsForBucket(items, account, bucketAllowRef, allowFallbackPhotoSize);
            }
            MainThread.post(() -> {
                int r = ForwardAsCopySender.sendBucket(smh, account, items, peer, forwardFromMyName, hideCaption,
                        notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                        bucketAllowRef, allowFallbackPhotoSize, attrConfig);
                if (r == RESULT_MISSING_MEDIA && !missingToastShown) {
                    missingToastShown = true;
                    AndroidHelpers.showToast(null, Translator.get(Keys.DownloadMediaForForwardFailed));
                } else if (r == RESULT_SEND_FAILED && !failedToastShown) {
                    failedToastShown = true;
                    AndroidHelpers.showToast(null, Translator.get(Keys.ForwardRestrictedFailed));
                }
            });
        }

        private void advance() {
            nextIdx++;
            bucketStartMs = System.currentTimeMillis();
            retriggered = false;
            headFailCount = 0;
            headExpectedFiles = nextIdx < buckets.size()
                    ? ForwardAsCopySender.collectExpectedFileNames(buckets.get(nextIdx), account)
                    : Collections.emptySet();
        }

        private void finish() {
            finished = true;
            ACTIVE_PENDING_TASKS.remove(this);
            ScheduledFuture<?> f = future;
            if (f != null) f.cancel(false);
        }
    }

    private static void notifyErrorToast(boolean missingMedia, boolean sendFailed) {
        if (missingMedia) {
            AndroidHelpers.showToast(null, Translator.get(Keys.DownloadMediaForForwardFailed));
        } else if (sendFailed) {
            AndroidHelpers.showToast(null, Translator.get(Keys.ForwardRestrictedFailed));
        }
    }

    static Object getOwner(Object msgObj) {
        if (msgObj == null) return null;
        Object val = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (val != null) return val;
        Field fallback = cachedOwnerField;
        if (fallback == null && !ownerFieldScanned) {
            synchronized (ForwardAsCopyHelper.class) {
                if (!ownerFieldScanned) {
                    Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
                    if (msgCls != null) {
                        for (Class<?> c = msgObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                            for (Field f : c.getDeclaredFields()) {
                                if (!Modifier.isStatic(f.getModifiers()) && msgCls.isAssignableFrom(f.getType())) {
                                    f.setAccessible(true);
                                    cachedOwnerField = f;
                                    break;
                                }
                            }
                            if (cachedOwnerField != null) break;
                        }
                    }
                    ownerFieldScanned = true;
                    fallback = cachedOwnerField;
                }
            }
        }
        if (fallback != null) {
            try {
                return fallback.get(msgObj);
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
