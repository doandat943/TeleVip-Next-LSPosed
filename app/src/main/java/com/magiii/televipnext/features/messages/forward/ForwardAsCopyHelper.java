package com.magiii.televipnext.features.messages.forward;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.NativeConfigController;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.media.management.MediaManagementFeature;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Intercepts forwarding in {@code SendMessagesHelper} to bypass restricted-chat copy
 * restrictions when Unlock Content-Saving is enabled and present the interactive
 * {@link ForwardModePickerSheet} (Native Forward / Message Only / With Source Info)
 * with customizable {@link ForwardAttributionFormatter} attribution when enabled.
 * <p>
 * Delegates panel snapshots &amp; picker lifecycle to {@link ForwardAsCopyPanelBridge},
 * media readiness &amp; downloads to {@link ForwardMediaDownloadQueue},
 * tiered copy sending to {@link ForwardAsCopySender}, and direct peer actions to
 * {@link ForwardPeerActions}.
 */
public class ForwardAsCopyHelper {

    static final int RESULT_OK = 0;
    static final int RESULT_MISSING_MEDIA = 1;
    static final int RESULT_SEND_FAILED = 2;

    private static final ThreadLocal<Boolean> BYPASS_INTERCEPT = new ThreadLocal<>();
    private static final int MAX_PRESERVE_SENDER_FORWARDS = 64;
    private static final long PRESERVE_SENDER_TTL_MS = 10_000L;
    private static final Map<String, Long> PRESERVE_SENDER_FORWARDS =
            Collections.synchronizedMap(new LinkedHashMap<String, Long>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_PRESERVE_SENDER_FORWARDS;
                }
            });
    private static boolean initialized = false;
    private static volatile Field cachedOwnerField = null;
    private static volatile boolean ownerFieldScanned = false;

    static boolean canBypassRestrictedForward(
            boolean removeSaving, boolean attrEnabled, boolean nativeClientBypass) {
        return removeSaving || (attrEnabled && nativeClientBypass);
    }

    private static boolean hasNativeRestrictedForwardSupport() {
        ClientManager.Client current = ClientManager.getCurrent();
        if (current == ClientManager.Client.NagramXF
                || current == ClientManager.Client.NagramXTurbo
                || current == ClientManager.Client.Hihigram
                || current == ClientManager.Client.AyuGram) {
            return true;
        }
        Context ctx = HostApplicationContext.getApplicationContext();
        if (ctx == null) {
            ctx = Utils.getCurrentActivity();
        }
        return ConfigManager.unlockContentSaving != null
                && ConfigManager.unlockContentSaving.hasNativeEquivalent()
                && Boolean.TRUE.equals(NativeConfigController.getNativeEnabled(
                        ctx,
                        ConfigManager.unlockContentSaving.getNativeTarget()));
    }

    static boolean isBypassInterceptActive() {
        return Boolean.TRUE.equals(BYPASS_INTERCEPT.get());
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

    /** Exempts the next outgoing native auto-forward to {@code targetDialogId} from default sender-stripping. */
    public static void markPreserveSenderForward(int account, long targetDialogId) {
        if (targetDialogId == 0L) return;
        PRESERVE_SENDER_FORWARDS.put(account + ":" + targetDialogId, System.currentTimeMillis());
    }

    private static boolean consumePreserveSenderForward(int account, long targetDialogId) {
        if (targetDialogId == 0L || PRESERVE_SENDER_FORWARDS.isEmpty()) return false;
        long now = System.currentTimeMillis();
        synchronized (PRESERVE_SENDER_FORWARDS) {
            Iterator<Map.Entry<String, Long>> it = PRESERVE_SENDER_FORWARDS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Long> e = it.next();
                if (e.getValue() == null || (now - e.getValue()) > PRESERVE_SENDER_TTL_MS) {
                    it.remove();
                }
            }
            return PRESERVE_SENDER_FORWARDS.remove(account + ":" + targetDialogId) != null;
        }
    }

    private static long resolveInputPeerDialogId(int account, Object toPeer) {
        if (toPeer == null) return 0L;
        long uid = MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "user_id", 0L);
        if (uid > 0L) return uid;
        long cid = MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "channel_id", 0L);
        if (cid > 0L) return -cid;
        long gid = MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "chat_id", 0L);
        if (gid > 0L) return -gid;
        if (!ClientManager.isTgnetObfuscated() && toPeer.getClass().getSimpleName().contains("Self")) {
            return UserConfig.getInstance(account).getClientUserId();
        }
        return 0L;
    }

    private static boolean isSelfInputPeer(int account, Object toPeer) {
        try {
            long selfId = UserConfig.getInstance(account).getClientUserId();
            if (selfId <= 0L) return false;
            return MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "user_id", 0L) == selfId;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void hookDefaultHideSenderForward() {
        OutgoingRpcPipeline.register("fwd_default_hide_sender", OutgoingRpcPipeline.PRIORITY_CHAT_UX, ctx -> {
            if (!ForwardAttributionConfig.getDefaultHideSender()) return;
            Object req = ctx.request;
            if (!ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_FORWARD_MESSAGES, "TL_messages_forwardMessages")) {
                return;
            }
            try {
                Object toPeer = MappedReflect.getObject(req, "TLRPC$TL_messages_forwardMessages", "to_peer");
                if (toPeer != null && ((!ClientManager.isTgnetObfuscated() && toPeer.getClass().getSimpleName().contains("Self"))
                        || isSelfInputPeer(ctx.account, toPeer))) {
                    return;
                }
                long targetDid = resolveInputPeerDialogId(ctx.account, toPeer);
                if (targetDid != 0L && consumePreserveSenderForward(ctx.account, targetDid)) {
                    return;
                }
                MappedReflect.setBoolean(req, "TLRPC$TL_messages_forwardMessages", "drop_author", true);
            } catch (Throwable ignored) {}
        });
    }

    public static void init() {
        if (initialized) return;
        initialized = true;

        try {
            hookDefaultHideSenderForward();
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
                    if (MediaManagementFeature.interceptForward(
                            param,
                            ForwardAsCopyHelper::resolveAccount,
                            ForwardAsCopyHelper::isRestrictedMessage,
                            msg -> AndroidHelpers.showToast(null, msg))) {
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

                    ForwardOptions opts = new ForwardOptions(
                            param.thisObject, account, peer, forwardFromMyName, hideCaption,
                            notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                            copyNormalFallback, false, attrConfig);
                    sendCopies(copyBatch, opts);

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
            ForwardMediaDownloadQueue.initFileLoadNotificationHook();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void initForwardFromMyNameHook(Class<?> smhClass) {
        try {
            Method target = resolveProcessForwardFromMyNameMethod(smhClass);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 2) return;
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
            if (isValidInstanceVoidMethod(mapped)) return mapped;
        }
        if (!"processForwardFromMyName".equals(mappedName)) {
            Method raw = ReflectHelper.findMethodExactIfExists(
                    smhClass, "processForwardFromMyName", ArrayList.class, long.class);
            if (isValidInstanceVoidMethod(raw)) return raw;
        }
        Method uniqueCandidate = null;
        for (Method m : smhClass.getDeclaredMethods()) {
            if (!isValidInstanceVoidMethod(m) || m.isSynthetic() || m.isBridge()) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && pt[0] == ArrayList.class && pt[1] == long.class) {
                if (uniqueCandidate != null) return null;
                uniqueCandidate = m;
            }
        }
        return uniqueCandidate;
    }

    private static boolean isValidInstanceVoidMethod(Method m) {
        return m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class;
    }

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
                    if (param.args == null || param.args.length < 5) return;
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
        if (Boolean.TRUE.equals(BYPASS_INTERCEPT.get())) return;
        boolean removeSaving = ConfigManager.unlockContentSaving != null
                && ConfigManager.unlockContentSaving.isEnable();
        if (param.args == null || param.args.length < 2
                || !(param.args[0] instanceof ArrayList)
                || !(param.args[1] instanceof Long)) {
            return;
        }

        @SuppressWarnings("unchecked")
        ArrayList<Object> messages = (ArrayList<Object>) param.args[0];
        if (messages == null || messages.isEmpty()) return;

        int account = resolveAccount(param.thisObject);
        ArrayList<Object> restrictedCopy = new ArrayList<>();
        ArrayList<Object> passthrough = new ArrayList<>();
        for (Object msgObj : messages) {
            if (msgObj == null) continue;
            if (isDeletedMessage(msgObj, account) || (removeSaving && isRestrictedMessage(msgObj, account))) {
                restrictedCopy.add(msgObj);
            } else {
                passthrough.add(msgObj);
            }
        }
        if (restrictedCopy.isEmpty()) return;

        Object smh = useThisAsSmh
                ? param.thisObject
                : ForwardSendBridge.getSendMessagesHelperInstance(smhClass, account);
        if (smh == null) return;

        long peer = (Long) param.args[1];
        ForwardOptions opts = new ForwardOptions(
                smh, account, peer, true, false, notify, scheduleDate, 0,
                replyToTopMsg, 0L, false, false, null);
        sendCopies(restrictedCopy, opts);

        if (passthrough.isEmpty()) {
            param.setResult(null);
        } else {
            param.args[0] = passthrough;
        }
    }

    static void sendCopies(List<Object> messages, ForwardOptions opts) {
        List<List<Object>> orderedBuckets = buildAlbumBuckets(messages);
        if (orderedBuckets.isEmpty() || opts == null) return;

        int idx = 0;
        boolean missingMediaNotified = false;
        boolean sendFailedNotified = false;
        while (idx < orderedBuckets.size()) {
            List<Object> bucket = orderedBuckets.get(idx);
            ForwardOptions bucketOpts = opts.withDelivery(
                    resolveBucketAllowServerRef(bucket, opts.account, opts.allowServerMediaRef), false);
            if (!ForwardMediaDownloadQueue.isBucketReadyForOptions(bucket, bucketOpts, false)) {
                break;
            }
            if (ForwardMediaDownloadQueue.hasUncachedVideoThumbnail(bucket, bucketOpts, false)) {
                break;
            }
            int r = ForwardAsCopySender.sendBucket(bucket, bucketOpts);
            if (r == RESULT_MISSING_MEDIA) missingMediaNotified = true;
            else if (r == RESULT_SEND_FAILED) sendFailedNotified = true;
            idx++;
        }

        if (idx >= orderedBuckets.size()) {
            ForwardMediaDownloadQueue.notifyErrorToast(missingMediaNotified, sendFailedNotified);
            return;
        }

        boolean startedAny = false;
        boolean hasUncachedThumb = false;
        for (int i = idx; i < orderedBuckets.size(); i++) {
            List<Object> b = orderedBuckets.get(i);
            ForwardOptions bucketOpts = opts.withAllowServerMediaRef(
                    resolveBucketAllowServerRef(b, opts.account, opts.allowServerMediaRef));
            if (!ForwardMediaDownloadQueue.isBucketReadyForOptions(b, bucketOpts, false)) {
                if (ForwardMediaDownloadQueue.triggerDownloadsForBucket(b, opts.account)) {
                    startedAny = true;
                }
            } else if (ForwardMediaDownloadQueue.hasUncachedVideoThumbnail(b, bucketOpts, false)) {
                hasUncachedThumb = true;
            }
        }

        if (!startedAny && !hasUncachedThumb) {
            for (int i = idx; i < orderedBuckets.size(); i++) {
                List<Object> b = orderedBuckets.get(i);
                boolean bucketAllowRef = resolveBucketAllowServerRef(b, opts.account, opts.allowServerMediaRef);
                List<Object> readyItems = new ArrayList<>();
                List<Object> unreadyItems = new ArrayList<>();
                ForwardMediaDownloadQueue.partitionBucketReadiness(
                        b, opts.account, bucketAllowRef, true, readyItems, unreadyItems);
                if (!readyItems.isEmpty()) {
                    int r = ForwardAsCopySender.sendBucket(readyItems, opts.withDelivery(bucketAllowRef, true));
                    if (r == RESULT_MISSING_MEDIA) missingMediaNotified = true;
                    else if (r == RESULT_SEND_FAILED) sendFailedNotified = true;
                }
                if (!unreadyItems.isEmpty()) {
                    missingMediaNotified = true;
                }
            }
            ForwardMediaDownloadQueue.notifyErrorToast(missingMediaNotified, sendFailedNotified);
            return;
        }

        if (startedAny) {
            AndroidHelpers.showToast(null, Translator.get(Keys.DownloadingMediaToForward));
        }
        ForwardMediaDownloadQueue.enqueuePendingBuckets(orderedBuckets, idx, opts, hasUncachedThumb && !startedAny);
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

    static int extractMessageId(Object msgObj) {
        Object owner = getOwner(msgObj);
        return owner != null ? MappedReflect.getInt(owner, "TLRPC$Message", "id", 0) : 0;
    }

    static boolean isRestrictedBucket(List<Object> bucket, int account) {
        if (bucket == null) return false;
        for (Object msgObj : bucket) {
            if (isDeletedMessage(msgObj, account) || isRestrictedMessage(msgObj, account)) {
                return true;
            }
        }
        return false;
    }

    static boolean isDeletedBucket(List<Object> bucket, int account) {
        if (bucket == null) return false;
        for (Object msgObj : bucket) {
            if (isDeletedMessage(msgObj, account)) {
                return true;
            }
        }
        return false;
    }

    static boolean resolveBucketAllowServerRef(
            List<Object> bucket, int account, boolean allowServerMediaRef) {
        return allowServerMediaRef && !isRestrictedBucket(bucket, account);
    }

    static int resolveAccount(Object controllerObj) {
        if (controllerObj != null) {
            try {
                Field f = MappedReflect.resolveField(controllerObj.getClass(), "BaseController", "currentAccount");
                if (f != null && f.getType() == int.class) {
                    f.setAccessible(true);
                    int acc = f.getInt(controllerObj);
                    if (acc >= 0) return acc;
                }
            } catch (Throwable ignored) {}
        }
        return UserConfig.getSelectedAccount();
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
                if (longCount == 2) return (Long) args[i];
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
        return lookupControllerById(mc, "getChat", chatId);
    }

    static Object getUserById(Object mc, long userId) {
        return lookupControllerById(mc, "getUser", userId);
    }

    private static Object getUserFullById(Object mc, long userId) {
        Object res = lookupControllerById(mc, "getUserFull", userId);
        if (res != null || mc == null) return res;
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

    private static Object lookupControllerById(Object mc, String logicalMethod, long id) {
        if (mc == null) return null;
        String mapped = Obfuscate.getMethodName("MessagesController", logicalMethod);
        for (String name : new String[]{mapped, logicalMethod}) {
            if (ForwardAsCopyAttribution.isEmptyStr(name)) continue;
            Method mBoxed = ReflectHelper.findMethodExactIfExists(mc.getClass(), name, Long.class);
            if (mBoxed != null) {
                try { return mBoxed.invoke(mc, Long.valueOf(id)); } catch (Throwable ignored) {}
            }
            Method mLong = ReflectHelper.findMethodExactIfExists(mc.getClass(), name, long.class);
            if (mLong != null) {
                try { return mLong.invoke(mc, id); } catch (Throwable ignored) {}
            }
        }
        return null;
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
            try { return fallback.get(msgObj); } catch (Throwable ignored) {}
        }
        return null;
    }
}
