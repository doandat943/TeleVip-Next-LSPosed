package com.magiii.televipnext.features.privacy;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.widget.EditText;
import android.widget.Toast;

import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.features.ghost.HideSeen;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Runtime hooks for TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite.
 */
public final class PrivacyShieldHooks {

    public enum RpcVerdict {
        ALLOW,
        DROP_SILENT,
        DROP_WITH_BOOL_TRUE,
        DROP_RECEIVE_ONLY
    }

    private static volatile boolean initialized = false;
    private static volatile boolean lifecycleRegistered = false;
    private static volatile boolean duressSessionActive = false;
    private static volatile boolean checkPasscodeHooked = false;
    private static volatile long lastReceiveOnlyToastMs = 0L;
    private static final ThreadLocal<Boolean> DURESS_TRIGGERED_THIS_UNLOCK = new ThreadLocal<>();
    private static final java.util.Map<Object, Boolean> CAMERA_TAP_UNLOCKED =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static final long MAX_SYNC_CLEAN_BYTES_MAIN_THREAD = 8L * 1024L * 1024L;

    private static final AtomicLong BLOCKED_ANALYTICS = new AtomicLong(0);
    private static final AtomicLong BLOCKED_CALL_DEBUG = new AtomicLong(0);
    private static final AtomicLong BLOCKED_SCREENSHOTS = new AtomicLong(0);
    private static final AtomicLong BLOCKED_DRAFTS_AND_PREVIEWS = new AtomicLong(0);
    private static final AtomicLong BLOCKED_SEARCHES = new AtomicLong(0);
    private static final AtomicLong BLOCKED_OUTGOING_RO = new AtomicLong(0);

    private PrivacyShieldHooks() {}

    public static void init() {
        if (PrivacyShieldConfig.load().disableAppLogging) {
            DisableAppLogging.init();
        }
        if (initialized) return;
        initialized = true;
        try {
            hookConnectionsManager();
            hookContactSyncRead();
            hookSecretChatHelper();
            hookWebViewGeolocation();
            hookCameraPrivacy();
            hookContactAddPrivacy();
            hookEmulatorCheckBypass();
            hookDuressPasscode();
            hookOutgoingMediaMetadataCleaner();
            registerInstantLockLifecycle();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    public static boolean isReceiveOnlyActive() {
        if (duressSessionActive) return true;
        PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
        return cfg != null && cfg.enabled && cfg.receiveOnlyMode;
    }

    public static long getTotalBlockedCount() {
        return BLOCKED_ANALYTICS.get()
                + BLOCKED_CALL_DEBUG.get()
                + BLOCKED_SCREENSHOTS.get()
                + BLOCKED_DRAFTS_AND_PREVIEWS.get()
                + BLOCKED_SEARCHES.get()
                + BLOCKED_OUTGOING_RO.get();
    }

    /**
     * Pure-Java RPC classification policy (unit-testable without Android/Xposed runtime).
     */
    public static RpcVerdict evaluateRpcPolicy(
            PrivacyShieldConfig.State cfg,
            boolean isAnalytics,
            boolean isCallDebug,
            boolean isScreenshotNotice,
            boolean isDraftSave,
            boolean isWebPagePreview,
            boolean isServerSearch,
            boolean isAcceptEncryption,
            boolean isReceiveOnlyBlockedAction) {
        return evaluateRpcPolicy(
                cfg, isAnalytics, isCallDebug, isScreenshotNotice, isDraftSave,
                isWebPagePreview, isServerSearch, isAcceptEncryption,
                isReceiveOnlyBlockedAction, false);
    }

    /**
     * Pure-Java RPC classification policy honoring an active duress session independently
     * of {@code cfg.receiveOnlyMode}.
     */
    public static RpcVerdict evaluateRpcPolicy(
            PrivacyShieldConfig.State cfg,
            boolean isAnalytics,
            boolean isCallDebug,
            boolean isScreenshotNotice,
            boolean isDraftSave,
            boolean isWebPagePreview,
            boolean isServerSearch,
            boolean isAcceptEncryption,
            boolean isReceiveOnlyBlockedAction,
            boolean duressActive) {
        boolean effectiveReceiveOnly = (cfg != null && cfg.enabled && cfg.receiveOnlyMode) || duressActive;
        if (cfg != null && cfg.enabled) {
            if (isAnalytics && cfg.disableAnalytics) return RpcVerdict.DROP_WITH_BOOL_TRUE;
            if (isCallDebug && cfg.disableCallDebugUpload) return RpcVerdict.DROP_WITH_BOOL_TRUE;
            if (isScreenshotNotice && cfg.suppressScreenshotNotice) return RpcVerdict.DROP_WITH_BOOL_TRUE;
            if (isDraftSave && (cfg.keepDraftsLocal || effectiveReceiveOnly)) return RpcVerdict.DROP_WITH_BOOL_TRUE;
            if (isWebPagePreview && cfg.disableDraftLinkPreviews) return RpcVerdict.DROP_SILENT;
            if (isServerSearch && cfg.localOnlySearch) return RpcVerdict.DROP_SILENT;
            if (isAcceptEncryption && cfg.disableIncomingSecretChats) return RpcVerdict.DROP_SILENT;
            if (isReceiveOnlyBlockedAction && effectiveReceiveOnly) return RpcVerdict.DROP_RECEIVE_ONLY;
        } else if (duressActive) {
            if (isDraftSave) return RpcVerdict.DROP_WITH_BOOL_TRUE;
            if (isReceiveOnlyBlockedAction) return RpcVerdict.DROP_RECEIVE_ONLY;
        }
        return RpcVerdict.ALLOW;
    }

    private static final int MASK_READ_HISTORY = 1;
    private static final int MASK_READ_ENCRYPTED = 1 << 1;
    private static final int MASK_ANALYTICS = 1 << 2;
    private static final int MASK_CALL_DEBUG = 1 << 3;
    private static final int MASK_SCREENSHOT = 1 << 4;
    private static final int MASK_DRAFT = 1 << 5;
    private static final int MASK_PREVIEW = 1 << 6;
    private static final int MASK_CONTACTS_SEARCH = 1 << 7;
    private static final int MASK_OTHER_SEARCH = 1 << 8;
    private static final int MASK_ACCEPT_ENC = 1 << 9;
    private static final int MASK_RECEIVE_ONLY = 1 << 10;

    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Integer> RPC_MASK_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Object rpcMaskEpoch;

    private static int resolveRpcMask(Object req) {
        if (req == null) return 0;
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != rpcMaskEpoch) {
            synchronized (RPC_MASK_CACHE) {
                if (cur != rpcMaskEpoch) {
                    RPC_MASK_CACHE.clear();
                    rpcMaskEpoch = cur;
                }
            }
        }
        Class<?> cls = req.getClass();
        Integer cached = RPC_MASK_CACHE.get(cls);
        if (cached != null) return cached;
        int mask = 0;
        if (matches(req, ClassNames.TL_MESSAGES_READ_HISTORY, "TL_messages_readHistory")
                || matches(req, ClassNames.TL_CHANNELS_READ_HISTORY, "TL_channels_readHistory")) {
            mask |= MASK_READ_HISTORY;
        }
        if (matches(req, ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY, "TL_messages_readEncryptedHistory")) {
            mask |= MASK_READ_ENCRYPTED;
        }
        if (matches(req, ClassNames.TL_HELP_SAVE_APP_LOG, "TL_help_saveAppLog")) {
            mask |= MASK_ANALYTICS;
        }
        if (matches(req, ClassNames.TL_PHONE_SAVE_CALL_DEBUG, "saveCallDebug")
                || matches(req, ClassNames.TL_PHONE_SAVE_CALL_LOG, "saveCallLog")) {
            mask |= MASK_CALL_DEBUG;
        }
        if (matches(req, ClassNames.TL_MESSAGES_SEND_SCREENSHOT_NOTIFICATION, "TL_messages_sendScreenshotNotification")) {
            mask |= MASK_SCREENSHOT;
        }
        if (matches(req, ClassNames.TL_MESSAGES_SAVE_DRAFT, "TL_messages_saveDraft")) {
            mask |= MASK_DRAFT;
        }
        if (matches(req, ClassNames.TL_ACCOUNT_GET_WEB_PAGE_PREVIEW, "getWebPagePreview")) {
            mask |= MASK_PREVIEW;
        }
        if (matches(req, ClassNames.TL_CONTACTS_SEARCH, "TL_contacts_search")) {
            mask |= MASK_CONTACTS_SEARCH;
        }
        if (matches(req, ClassNames.TL_MESSAGES_SEARCH_GLOBAL, "TL_messages_searchGlobal")
                || matches(req, ClassNames.TL_CHANNELS_SEARCH_POSTS, "TL_channels_searchPosts")) {
            mask |= MASK_OTHER_SEARCH;
        }
        if (matches(req, ClassNames.TL_MESSAGES_ACCEPT_ENCRYPTION, "TL_messages_acceptEncryption")) {
            mask |= MASK_ACCEPT_ENC;
        }
        if (isReceiveOnlyMutatingRpc(req)) {
            mask |= MASK_RECEIVE_ONLY;
        }
        RPC_MASK_CACHE.putIfAbsent(cls, mask);
        return mask;
    }

    private static void hookConnectionsManager() {
        OutgoingRpcPipeline.register("privacy_shield", OutgoingRpcPipeline.PRIORITY_PRIVACY_SHIELD, ctx -> {
            Object req = ctx.request;
            PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
            boolean duressActive = duressSessionActive;
            if (!cfg.enabled && !duressActive) return;

            // Power-off accounts: pause network traffic on user-paused account slots
            if (cfg.enabled && ctx.rawAccount >= 0 && PrivacyShieldConfig.isAccountPaused(cfg, ctx.rawAccount)) {
                ctx.cancelVoid();
                return;
            }

            int mask = resolveRpcMask(req);
            if (mask == 0) return;

            if (duressActive) {
                if ((mask & MASK_READ_HISTORY) != 0) {
                    HideSeen.sendFakeReadResponse(req, ctx.getDelegate());
                    ctx.cancelVoid();
                    return;
                }
                if ((mask & MASK_READ_ENCRYPTED) != 0) {
                    deliverSyntheticBoolTrue(ctx.getDelegate());
                    ctx.cancelVoid();
                    return;
                }
            }

            boolean isAnalytics = (mask & MASK_ANALYTICS) != 0;
            boolean isCallDebug = (mask & MASK_CALL_DEBUG) != 0;
            boolean isScreenshot = (mask & MASK_SCREENSHOT) != 0;
            boolean isDraft = (mask & MASK_DRAFT) != 0;
            boolean isPreview = (mask & MASK_PREVIEW) != 0;
            boolean isSearch = (mask & (MASK_CONTACTS_SEARCH | MASK_OTHER_SEARCH)) != 0;
            boolean isAcceptEnc = (mask & MASK_ACCEPT_ENC) != 0;
            boolean isReceiveOnlyAct = (mask & MASK_RECEIVE_ONLY) != 0;

            RpcVerdict verdict = evaluateRpcPolicy(
                    cfg, isAnalytics, isCallDebug, isScreenshot, isDraft,
                    isPreview, isSearch, isAcceptEnc, isReceiveOnlyAct, duressActive);
            if (verdict == RpcVerdict.ALLOW) return;

            if (isAnalytics) BLOCKED_ANALYTICS.incrementAndGet();
            else if (isCallDebug) BLOCKED_CALL_DEBUG.incrementAndGet();
            else if (isScreenshot) BLOCKED_SCREENSHOTS.incrementAndGet();
            else if (isDraft || isPreview) BLOCKED_DRAFTS_AND_PREVIEWS.incrementAndGet();
            else if (isSearch) BLOCKED_SEARCHES.incrementAndGet();
            else if (verdict == RpcVerdict.DROP_RECEIVE_ONLY) BLOCKED_OUTGOING_RO.incrementAndGet();

            if (verdict == RpcVerdict.DROP_WITH_BOOL_TRUE) {
                deliverSyntheticBoolTrue(ctx.getDelegate());
            } else if (verdict == RpcVerdict.DROP_SILENT && isSearch) {
                boolean isContactsSearch = (mask & MASK_CONTACTS_SEARCH) != 0;
                deliverSyntheticResponse(ctx.getDelegate(), resolveEmptySearchResponseClassKey(isContactsSearch));
                ctx.cancelWithSyntheticId();
                return;
            } else if (verdict == RpcVerdict.DROP_RECEIVE_ONLY && !duressActive) {
                notifyReceiveOnlyBlocked();
            }
            ctx.cancelVoid();
        });
    }

    static boolean isReceiveOnlyMutatingRpc(Object req) {
        if (req == null) return false;
        return matches(req, ClassNames.TL_MESSAGES_SEND_MESSAGE, "TL_messages_sendMessage")
                || matches(req, ClassNames.TL_MESSAGES_SEND_MEDIA, "TL_messages_sendMedia")
                || matches(req, ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA, "TL_messages_sendMultiMedia")
                || matches(req, ClassNames.TL_MESSAGES_FORWARD_MESSAGES, "TL_messages_forwardMessages")
                || matches(req, ClassNames.TL_MESSAGES_SEND_INLINE_BOT_RESULT, "TL_messages_sendInlineBotResult")
                || matches(req, ClassNames.TL_MESSAGES_EDIT_MESSAGE, "TL_messages_editMessage")
                || matches(req, ClassNames.TL_MESSAGES_SEND_REACTION, "TL_messages_sendReaction")
                || matches(req, ClassNames.TL_MESSAGES_SEND_PAID_REACTION, "TL_messages_sendPaidReaction")
                || matches(req, ClassNames.TL_MESSAGES_SET_TYPING, "TL_messages_setTyping")
                || matches(req, ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING, "TL_messages_setEncryptedTyping")
                || matches(req, ClassNames.TL_MESSAGES_SEND_ENCRYPTED, "TL_messages_sendEncrypted")
                || matches(req, ClassNames.TL_MESSAGES_SEND_ENCRYPTED_FILE, "TL_messages_sendEncryptedFile")
                || matches(req, ClassNames.TL_MESSAGES_DELETE_MESSAGES, "TL_messages_deleteMessages")
                || matches(req, ClassNames.TL_CHANNELS_DELETE_MESSAGES, "TL_channels_deleteMessages")
                || matches(req, ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY, "TL_channels_deleteParticipantHistory")
                || matches(req, ClassNames.TL_MESSAGES_DELETE_HISTORY, "TL_messages_deleteHistory")
                || matches(req, ClassNames.TL_CHANNELS_LEAVE_CHANNEL, "TL_channels_leaveChannel")
                || matches(req, ClassNames.TL_ACCOUNT_RESET_AUTHORIZATION, "resetAuthorization")
                || matches(req, ClassNames.TL_AUTH_LOG_OUT, "TL_auth_logOut")
                || matches(req, ClassNames.TL_ACCOUNT_DELETE_ACCOUNT, "deleteAccount")
                || matches(req, ClassNames.TL_AUTH_ACCEPT_LOGIN_TOKEN, "TL_auth_acceptLoginToken")
                || matches(req, ClassNames.TL_MESSAGES_SEND_VOTE, "TL_messages_sendVote")
                || matches(req, ClassNames.TL_MESSAGES_SEND_SCHEDULED_MESSAGES, "TL_messages_sendScheduledMessages")
                || matches(req, ClassNames.TL_MESSAGES_SEND_QUICK_REPLY_MESSAGES, "TL_messages_sendQuickReplyMessages")
                || matches(req, ClassNames.TL_PHONE_REQUEST_CALL, "requestCall")
                || matches(req, ClassNames.TL_STORIES_SEND_STORY, "TL_stories_sendStory")
                || matches(req, ClassNames.TL_MESSAGES_SEND_ENCRYPTED_SERVICE, "TL_messages_sendEncryptedService");
    }

    private static boolean matches(Object req, String classNameKey, String unobfuscatedNeedle) {
        if (ClassLoad.isTlInstance(req, classNameKey, unobfuscatedNeedle)) {
            return true;
        }
        return !ClientManager.isTgnetObfuscated() && req.getClass().getName().contains(unobfuscatedNeedle);
    }

    public static void deliverSyntheticBoolTrue(Object requestDelegate) {
        deliverSyntheticResponse(requestDelegate, ClassNames.TL_BOOL_TRUE);
    }

    static String resolveEmptySearchResponseClassKey(boolean isContactsSearch) {
        return isContactsSearch
                ? ClassNames.TL_CONTACTS_FOUND
                : ClassNames.TL_MESSAGES_MESSAGES_CONCRETE;
    }

    private static void deliverSyntheticResponse(Object requestDelegate, String responseClassKey) {
        if (requestDelegate == null || responseClassKey == null) return;
        try {
            Object respObj = ClassLoad.newTlInstance(responseClassKey);
            if (respObj == null) {
                Class<?> respCls = ClassLoad.getClass(responseClassKey, Utils.classLoader, false);
                if (respCls != null) {
                    respObj = respCls.getDeclaredConstructor().newInstance();
                }
            }
            if (respObj == null) return;
            final Object resp = respObj;
            String runName = Obfuscate.getMethodName("RequestDelegate", "run");
            for (Method m : requestDelegate.getClass().getMethods()) {
                if ((m.getName().equals(runName) || "run".equals(m.getName()))
                        && m.getParameterCount() == 2) {
                    m.setAccessible(true);
                    final Method target = m;
                    MainThread.post(() -> {
                        try {
                            target.invoke(requestDelegate, resp, null);
                        } catch (Throwable ignored) {}
                    });
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void notifyReceiveOnlyBlocked() {
        long now = System.currentTimeMillis();
        if (now - lastReceiveOnlyToastMs < 2500L) return;
        lastReceiveOnlyToastMs = now;
        MainThread.post(() -> {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx == null) ctx = HostApplicationContext.getApplicationContext();
                if (ctx != null) {
                    Toast.makeText(ctx, Translator.get(Keys.PrivacyShieldReceiveOnlyToast), Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {}
        });
    }

    private static void hookSecretChatHelper() {
        Class<?> schCls = ClassLoad.getClass(ClassNames.SECRET_CHAT_HELPER, Utils.classLoader, false);
        if (schCls == null) return;

        String sendScreenName = Obfuscate.getMethodName("SecretChatHelper", "sendScreenshotMessage");
        if (sendScreenName != null && !sendScreenName.isEmpty()) {
            XposedCompat.hookAllMethods(schCls, sendScreenName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                    if (cfg.enabled && cfg.suppressScreenshotNotice) {
                        BLOCKED_SCREENSHOTS.incrementAndGet();
                        param.setResult(null);
                    }
                }
            });
        }

        // Also intercept performSendEncryptedRequest so screenshot notices are blocked even when R8 inlines sendScreenshotMessage
        String perfSendName = Obfuscate.getMethodName("SecretChatHelper", "performSendEncryptedRequest");
        if (perfSendName != null && !perfSendName.isEmpty()) {
            XposedCompat.hookAllMethods(schCls, perfSendName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                    if (!cfg.enabled || !cfg.suppressScreenshotNotice) return;
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                    if (isScreenshotDecryptedMessage(param.args[0])) {
                        BLOCKED_SCREENSHOTS.incrementAndGet();
                        param.setResult(null);
                    }
                }
            });
        }

        String procEncName = Obfuscate.getMethodName("SecretChatHelper", "processUpdateEncryption");
        if (procEncName != null && !procEncName.isEmpty()) {
            XposedCompat.hookAllMethods(schCls, procEncName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                    if (!cfg.enabled || !cfg.disableIncomingSecretChats) return;
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                    // Inspect the update's chat field: block only incoming TL_encryptedChatRequested
                    if (isEncryptedChatRequestedUpdate(param.args[0])) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    private static boolean isScreenshotDecryptedMessage(Object decryptedMessage) {
        if (decryptedMessage == null) return false;
        try {
            for (Field f : decryptedMessage.getClass().getFields()) {
                Object val = f.get(decryptedMessage);
                if (val != null && matches(val,
                        ClassNames.TL_DECRYPTED_MESSAGE_ACTION_SCREENSHOT_MESSAGES,
                        "TL_decryptedMessageActionScreenshotMessages")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isEncryptedChatRequestedUpdate(Object update) {
        if (update == null) return false;
        try {
            for (Field f : update.getClass().getFields()) {
                Object val = f.get(update);
                if (val != null && matches(val, ClassNames.TL_ENCRYPTED_CHAT_REQUESTED, "TL_encryptedChatRequested")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void hookWebViewGeolocation() {
        try {
            Method geoM = ReflectHelper.findMethodExactIfExists(
                    WebChromeClient.class,
                    "onGeolocationPermissionsShowPrompt",
                    String.class,
                    GeolocationPermissions.Callback.class);
            if (geoM != null) {
                HMethod.hookMethod(geoM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                        if (!cfg.enabled || !cfg.blockMiniAppGeolocation) return;
                        if (param.args != null && param.args.length >= 2
                                && param.args[0] instanceof String
                                && param.args[1] instanceof GeolocationPermissions.Callback) {
                            try {
                                ((GeolocationPermissions.Callback) param.args[1])
                                        .invoke((String) param.args[0], false, false);
                            } catch (Throwable ignored) {}
                            param.setResult(null);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookOutgoingMediaMetadataCleaner() {
        // 1. SendMessagePipeline (small media <= 8 MB immediately so preview/send uses stripped copy without main-thread ANR)
        SendMessagePipeline.register("metadata_cleaner", SendMessagePipeline.PRIORITY_METADATA_CLEANER, ctx -> {
            PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
            if (!cfg.enabled || !cfg.stripMediaMetadata) return;
            try {
                String path = MappedReflect.getString(ctx.sendParams, "SendMessageParams", "path");
                String cleaned = stripOutgoingMediaPath(path, MAX_SYNC_CLEAN_BYTES_MAIN_THREAD);
                if (cleaned != null) {
                    MappedReflect.setObject(ctx.sendParams, "SendMessageParams", "path", cleaned);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });

        // 2. FileUploadOperation#start()V (runs on background fileUploadQueue — handles all gallery + uncompressed uploads up to 256 MB)
        Class<?> fuoCls = ClassLoad.getClass(ClassNames.FILE_UPLOAD_OPERATION, Utils.classLoader, false);
        if (fuoCls == null) return;
        String startName = Obfuscate.getMethodName("FileUploadOperation", "start");
        Method startM = ReflectHelper.findMethodExactIfExists(fuoCls, startName);
        if (startM == null && !"start".equals(startName)) {
            startM = ReflectHelper.findMethodExactIfExists(fuoCls, "start");
        }
        if (startM == null || Modifier.isStatic(startM.getModifiers())) return;

        HMethod.hookMethod(startM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                if (!cfg.enabled || !cfg.stripMediaMetadata) return;
                try {
                    String path = MappedReflect.getString(
                            param.thisObject, "FileUploadOperation", "uploadingFilePath");
                    String cleaned = stripOutgoingMediaPath(path, MediaMetadataCleaner.DEFAULT_MAX_FILE_BYTES);
                    if (cleaned != null) {
                        MappedReflect.setObject(
                                param.thisObject, "FileUploadOperation", "uploadingFilePath", cleaned);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static String stripOutgoingMediaPath(String rawPath, long maxFileBytes) {
        if (rawPath == null || rawPath.isEmpty()) return null;
        Context appCtx = HostApplicationContext.getApplicationContext();
        if (appCtx == null) return null;
        File src = new File(rawPath);
        if (!src.isFile() || src.length() > maxFileBytes) return null;
        File cacheDir = new File(appCtx.getCacheDir(), "televipnext_clean_media");
        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(
                src, cacheDir, MediaMetadataCleaner.DEFAULT_MAX_CACHE_BYTES, maxFileBytes);
        if (res.modified && res.outputFile != null) {
            return res.outputFile.getAbsolutePath();
        }
        return null;
    }

    private static void registerInstantLockLifecycle() {
        if (lifecycleRegistered) return;
        Context appCtx = HostApplicationContext.getApplicationContext();
        if (!(appCtx instanceof Application)) return;
        lifecycleRegistered = true;

        final AtomicInteger startedActivities = new AtomicInteger(0);
        ((Application) appCtx).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {
                startedActivities.incrementAndGet();
            }
            @Override public void onActivityResumed(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {
                if (startedActivities.decrementAndGet() <= 0) {
                    startedActivities.set(0);
                    PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                    if (cfg.enabled && cfg.instantPasscodeLock) {
                        triggerImmediatePasscodeLock();
                    }
                }
            }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    public static boolean isTelegramPasscodeConfigured() {
        try {
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls == null) return false;
            String hashName = Obfuscate.getFieldName("SharedConfig", "passcodeHash");
            Field hashF = ReflectHelper.findFieldIfExists(scCls, hashName);
            if (hashF == null) hashF = ReflectHelper.findFieldIfExists(scCls, "passcodeHash");
            if (hashF == null) return false;
            hashF.setAccessible(true);
            Object hashVal = hashF.get(null);
            return (hashVal instanceof String) && !((String) hashVal).isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void triggerImmediatePasscodeLock() {
        try {
            if (!isTelegramPasscodeConfigured()) return;
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls == null) return;

            String lockedName = Obfuscate.getFieldName("SharedConfig", "appLocked");
            Field lockedF = ReflectHelper.findFieldIfExists(scCls, lockedName);
            if (lockedF == null) lockedF = ReflectHelper.findFieldIfExists(scCls, "appLocked");
            if (lockedF != null && lockedF.getType() == boolean.class) {
                lockedF.setAccessible(true);
                lockedF.setBoolean(null, true);
                saveSharedConfig(scCls);
            }
        } catch (Throwable ignored) {}
    }

    private static void saveSharedConfig(Class<?> scCls) {
        String saveName = Obfuscate.getMethodName("SharedConfig", "saveConfig");
        for (String name : new String[]{saveName, "saveConfig"}) {
            if (name == null || name.isEmpty()) continue;
            Method saveM = ReflectHelper.findMethodExactIfExists(scCls, name);
            if (saveM != null && Modifier.isStatic(saveM.getModifiers()) && saveM.getParameterCount() == 0) {
                try {
                    saveM.setAccessible(true);
                    saveM.invoke(null);
                    return;
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookCameraPrivacy() {
        Class<?> photoLayoutCls = ClassLoad.getClass(ClassNames.CHAT_ATTACH_ALERT_PHOTO_LAYOUT, Utils.classLoader, false);
        if (photoLayoutCls == null) return;

        // 1. Reset camera-tap unlock state whenever attach gallery opens + enforce rear lens default
        String onShowName = Obfuscate.getMethodName("ChatAttachAlertPhotoLayout", "onShow");
        for (Method m : photoLayoutCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if ("onShow".equals(m.getName()) || (onShowName != null && onShowName.equals(m.getName()))) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.thisObject != null) {
                            CAMERA_TAP_UNLOCKED.remove(param.thisObject);
                        }
                        PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                        int camMode = PrivacyShieldConfig.sanitizeGalleryCameraMode(cfg.galleryCameraMode);
                        if (cfg.enabled && cfg.cameraRearLensDefault && camMode != PrivacyShieldConfig.GALLERY_CAMERA_HIDE) {
                            enforceRearCameraPreference();
                        }
                    }
                });
            }
        }

        // 2. Allow camera start after explicit user tap on camera tile
        String openByClick = Obfuscate.getMethodName("ChatAttachAlertPhotoLayout", "openCameraByClick");
        String openWithPerm = Obfuscate.getMethodName("ChatAttachAlertPhotoLayout", "openCameraWithPermissionCheck");
        String openCam = Obfuscate.getMethodName("ChatAttachAlertPhotoLayout", "openCamera");
        String showCam = Obfuscate.getMethodName("ChatAttachAlertPhotoLayout", "showCamera");
        boolean unlockHookInstalled = false;
        for (Method m : photoLayoutCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            String mn = m.getName();
            int pc = m.getParameterCount();
            boolean isOpenCamMatch = ("openCamera".equals(mn)
                    || (openCam != null && openCam.equals(mn)
                            && pc == 1 && m.getParameterTypes()[0] == boolean.class));
            boolean isZeroArgUnlockMatch = pc == 0 && (
                    "openCameraByClick".equals(mn)
                    || "openCameraWithPermissionCheck".equals(mn)
                    || "showCamera".equals(mn)
                    || (openByClick != null && openByClick.equals(mn))
                    || (openWithPerm != null && openWithPerm.equals(mn))
                    || (showCam != null && showCam.equals(mn)));
            if (isOpenCamMatch || isZeroArgUnlockMatch) {
                unlockHookInstalled = true;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                        int camMode = PrivacyShieldConfig.sanitizeGalleryCameraMode(cfg.galleryCameraMode);
                        if (cfg.enabled && cfg.cameraRearLensDefault && camMode != PrivacyShieldConfig.GALLERY_CAMERA_HIDE) {
                            enforceRearCameraPreference();
                        }
                        if (param.thisObject != null) {
                            CAMERA_TAP_UNLOCKED.put(param.thisObject, Boolean.TRUE);
                        }
                    }
                });
            }
        }
        final boolean canGateAutoPreviewSafely = unlockHookInstalled;

        // 3. Guard checkCamera(boolean request): NEVER permanently lock out explicit user taps.
        String checkCamName = Obfuscate.getMethodName("ChatAttachAlertPhotoLayout", "checkCamera");
        Method checkCamM = ReflectHelper.findMethodExactIfExists(photoLayoutCls, checkCamName, boolean.class);
        if (checkCamM == null && !"checkCamera".equals(checkCamName)) {
            checkCamM = ReflectHelper.findMethodExactIfExists(photoLayoutCls, "checkCamera", boolean.class);
        }
        if (checkCamM != null) {
            HMethod.hookMethod(checkCamM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                    if (!cfg.enabled) return;
                    int camMode = PrivacyShieldConfig.sanitizeGalleryCameraMode(cfg.galleryCameraMode);
                    boolean isExplicitRequest = param.args != null && param.args.length > 0
                            && Boolean.TRUE.equals(param.args[0]);
                    if (camMode == PrivacyShieldConfig.GALLERY_CAMERA_HIDE) {
                        param.setResult(null);
                        return;
                    }
                    if (camMode == PrivacyShieldConfig.GALLERY_CAMERA_ON_TAP) {
                        if (isExplicitRequest) {
                            if (param.thisObject != null) {
                                CAMERA_TAP_UNLOCKED.put(param.thisObject, Boolean.TRUE);
                            }
                            if (cfg.cameraRearLensDefault) {
                                enforceRearCameraPreference();
                            }
                            return;
                        }
                        // Only suppress automatic checkCamera(false) preview when an explicit tap-unlock hook
                        // is installed; otherwise fail-open so the user is never locked out of the camera on R8.
                        if (canGateAutoPreviewSafely
                                && !Boolean.TRUE.equals(CAMERA_TAP_UNLOCKED.get(param.thisObject))) {
                            param.setResult(null);
                            return;
                        }
                    }
                    if (cfg.cameraRearLensDefault) {
                        enforceRearCameraPreference();
                    }
                }
            });
        }
    }

    private static void enforceRearCameraPreference() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx != null) {
                ctx.getSharedPreferences("mainconfig", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("frontface", false)
                        .apply();
            }
        } catch (Throwable ignored) {}
    }

    private static void hookContactSyncRead() {
        Class<?> ccCls = ClassLoad.getClass(ClassNames.CONTACTS_CONTROLLER, Utils.classLoader, false);
        if (ccCls == null) return;
        Method readPb = MappedReflect.probeInstanceMethod(
                ccCls, "ContactsController", "readContactsFromPhoneBook");
        if (readPb == null) {
            readPb = ReflectHelper.findMethodExactIfExists(ccCls, "readContactsFromPhoneBook");
        }
        if (readPb == null || readPb.getReturnType() != HashMap.class) return;
        HMethod.hookMethod(readPb, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                if (cfg.enabled && cfg.blockContactSync) {
                    BLOCKED_ANALYTICS.incrementAndGet();
                    param.setResult(new HashMap<>());
                }
            }
        });
    }

    private static void hookContactAddPrivacy() {
        Class<?> addCls = ClassLoad.getClass(ClassNames.CONTACT_ADD_ACTIVITY, Utils.classLoader, false);
        if (addCls == null) return;
        String createViewName = Obfuscate.getMethodName("BaseFragment", "createView");
        Method createView = ReflectHelper.findMethodInHierarchy(addCls, createViewName, Context.class);
        if (createView == null && !"createView".equals(createViewName)) {
            createView = ReflectHelper.findMethodInHierarchy(addCls, "createView", Context.class);
        }
        if (createView == null) return;
        HMethod.hookMethod(createView, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                if (!cfg.enabled || !cfg.dontShareNumberByDefault) return;
                if (param.thisObject == null) return;
                try {
                    // Telegram 13.4+ UniversalRecyclerView path
                    Field checkShareField = MappedReflect.probeField(
                            param.thisObject.getClass(), "ContactAddActivity", "checkShare");
                    if (checkShareField != null && checkShareField.getType() == boolean.class) {
                        checkShareField.setAccessible(true);
                        checkShareField.setBoolean(param.thisObject, false);
                        Object listView = MappedReflect.getObject(
                                param.thisObject, "ContactAddActivity", "listView");
                        Object adapter = listView != null
                                ? MappedReflect.getObject(listView, "UniversalRecyclerView", "adapter")
                                : null;
                        if (adapter != null) {
                            Method updateM = MappedReflect.probeInstanceMethod(
                                    adapter.getClass(), "UniversalAdapter", "update", boolean.class);
                            if (updateM != null) {
                                updateM.invoke(adapter, Boolean.FALSE);
                            }
                        }
                        return;
                    }
                    // Pre-13.4 CheckBoxCell path
                    Class<?> checkBoxCls = ClassLoad.getClass("org.telegram.ui.Cells.CheckBoxCell", Utils.classLoader, false);
                    String setCheckedMapped = Obfuscate.getMethodName("CheckBoxCell", "setChecked");
                    for (Field f : param.thisObject.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers())) continue;
                        if (!View.class.isAssignableFrom(f.getType())) continue;
                        f.setAccessible(true);
                        Object cell = f.get(param.thisObject);
                        if (cell == null) continue;
                        boolean isCheckBox = (checkBoxCls != null && checkBoxCls.isInstance(cell))
                                || cell.getClass().getSimpleName().contains("CheckBoxCell");
                        if (!isCheckBox) continue;
                        Method setChecked = findSetCheckedMethod(cell.getClass(), setCheckedMapped);
                        if (setChecked != null) {
                            setChecked.invoke(cell, false, false);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static Method findSetCheckedMethod(Class<?> cls, String mappedName) {
        if (mappedName != null && !mappedName.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(cls, mappedName, boolean.class, boolean.class);
            if (m != null) return m;
        }
        return ReflectHelper.findMethodExactIfExists(cls, "setChecked", boolean.class, boolean.class);
    }

    private static void hookEmulatorCheckBypass() {
        Class<?> emuCls = ClassLoad.getClass(ClassNames.EMULATOR_DETECTOR, Utils.classLoader, false);
        if (emuCls != null) {
            String detName = Obfuscate.getMethodName("EmulatorDetector", "detect");
            for (Method m : emuCls.getDeclaredMethods()) {
                if (m.getParameterCount() == 0 && m.getReturnType() == boolean.class
                        && ("detect".equals(m.getName()) || (detName != null && detName.equals(m.getName())))) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                            if (cfg.enabled && cfg.bypassEmulatorCheck) {
                                param.setResult(Boolean.FALSE);
                            }
                        }
                    });
                }
            }
        }
        Class<?> rtcCls = ClassLoad.getClass("org.webrtc.audio.WebRtcAudioUtils", Utils.classLoader, false);
        if (rtcCls != null) {
            Method m = ReflectHelper.findMethodExactIfExists(rtcCls, "runningOnEmulator");
            if (m != null) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                        if (cfg.enabled && cfg.bypassEmulatorCheck) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }
    }

    private static void hookDuressPasscode() {
        // Primary R8-safe hook: SharedConfig.checkPasscode(String)Z (unique static (String)Z on SharedConfig).
        // Returning true on duress PIN lets Telegram's own PasscodeView run native unlock + delegate cleanup;
        // returning true on the user's real passcode cleanly resets duressSessionActive.
        Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        if (scCls != null) {
            Method checkPassM = findSharedConfigCheckPasscode(scCls);
            if (checkPassM != null) {
                checkPasscodeHooked = true;
                HMethod.hookMethod(checkPassM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof String)) {
                            return;
                        }
                        String entered = (String) param.args[0];
                        if (entered.isEmpty()) return;
                        PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                        if (shouldAcceptDuressPasscode(cfg, entered, PrivacyContext.isTelegramPasscodeLocked())) {
                            activateDuressSession();
                            DURESS_TRIGGERED_THIS_UNLOCK.set(Boolean.TRUE);
                            param.setResult(Boolean.TRUE);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        // Only reached when beforeMethod did NOT intercept with duress PIN:
                        // a real passcode acceptance cleanly ends any active duress session.
                        if (Boolean.TRUE.equals(param.getResult())) {
                            duressSessionActive = false;
                        }
                    }
                });
            }
        }

        // Secondary defense-in-depth hook on PasscodeView.processDone(boolean) for fingerprint reset
        // and fallback when SharedConfig.checkPasscode is inlined.
        Class<?> pvCls = ClassLoad.getClass(ClassNames.PASSCODE_VIEW, Utils.classLoader, false);
        if (pvCls == null) return;
        String doneName = Obfuscate.getMethodName("PasscodeView", "processDone");
        Method doneM = ReflectHelper.findMethodExactIfExists(pvCls, doneName, boolean.class);
        if (doneM == null && !"processDone".equals(doneName)) {
            doneM = ReflectHelper.findMethodExactIfExists(pvCls, "processDone", boolean.class);
        }
        if (doneM == null) return;

        HMethod.hookMethod(doneM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                DURESS_TRIGGERED_THIS_UNLOCK.remove();
                PrivacyShieldConfig.State cfg = PrivacyShieldConfig.load();
                if (!cfg.enabled || cfg.duressPinHash == null || cfg.duressPinHash.isEmpty()) return;
                if (!(param.thisObject instanceof View)) return;
                String entered = extractEnteredPasscode((View) param.thisObject);
                if (entered == null || entered.isEmpty()) return;
                if (shouldAcceptDuressPasscode(cfg, entered, PrivacyContext.isTelegramPasscodeLocked())) {
                    if (checkPasscodeHooked) {
                        // Let processDone proceed into our hooked SharedConfig.checkPasscode(entered)
                        // so Telegram runs its full native delegate & dismiss animation cleanly.
                        return;
                    }
                    activateDuressSession();
                    DURESS_TRIGGERED_THIS_UNLOCK.set(Boolean.TRUE);
                    clearPasscodeLockAndDismiss((View) param.thisObject);
                    param.setResult(null);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                boolean duressJustTriggered = Boolean.TRUE.equals(DURESS_TRIGGERED_THIS_UNLOCK.get());
                DURESS_TRIGGERED_THIS_UNLOCK.remove();
                if (!duressJustTriggered && duressSessionActive && !isSharedConfigAppLocked()) {
                    // User unlocked with their real passcode or biometric -> cleanly exit duress session
                    duressSessionActive = false;
                }
            }
        });
    }

    static boolean shouldAcceptDuressPasscode(
            PrivacyShieldConfig.State cfg, String entered, boolean appLocked) {
        if (!appLocked || cfg == null || !cfg.enabled || entered == null || entered.isEmpty()) {
            return false;
        }
        if (cfg.duressPinHash == null || cfg.duressPinHash.isEmpty()) {
            return false;
        }
        return PrivacyShieldConfig.matchesDuressPin(cfg, entered);
    }

    private static void activateDuressSession() {
        duressSessionActive = true;
        try {
            HiddenChatsSession.lockNow();
        } catch (Throwable ignored) {}
    }

    static Method findSharedConfigCheckPasscode(Class<?> scCls) {
        if (scCls == null) return null;
        String mapped = Obfuscate.getMethodName("SharedConfig", "checkPasscode");
        for (String name : new String[]{mapped, "checkPasscode"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(scCls, name, String.class);
            if (m != null && Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                return m;
            }
        }
        if (mapped != null && !mapped.isEmpty()) {
            for (Method m : scCls.getDeclaredMethods()) {
                if (mapped.equals(m.getName())
                        && Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == boolean.class
                        && m.getParameterCount() >= 1
                        && m.getParameterTypes()[0] == String.class) {
                    return m;
                }
            }
        }
        Method unique = null;
        for (Method m : scCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == boolean.class
                    && m.getParameterCount() == 1
                    && m.getParameterTypes()[0] == String.class) {
                if (unique != null) return null; // ambiguous
                unique = m;
            }
        }
        return unique;
    }

    private static boolean isSharedConfigAppLocked() {
        try {
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls == null) return false;
            String lockedName = Obfuscate.getFieldName("SharedConfig", "appLocked");
            Field lockedF = ReflectHelper.findFieldIfExists(scCls, lockedName);
            if (lockedF == null) lockedF = ReflectHelper.findFieldIfExists(scCls, "appLocked");
            if (lockedF != null && lockedF.getType() == boolean.class) {
                lockedF.setAccessible(true);
                return lockedF.getBoolean(null);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Extracts entered passcode from both password {@link EditText} and Telegram's 4-digit PIN
     * {@code PasscodeView$AnimatingTextView} (via {@code getString()} or its {@link StringBuilder} field).
     */
    static String extractEnteredPasscode(Object root) {
        if (root == null) return null;
        if (root instanceof EditText) {
            CharSequence t = ((EditText) root).getText();
            return t != null ? t.toString() : "";
        }
        // Check AnimatingTextView-like custom PIN views (getString() or StringBuilder field)
        String fromPin = readAnimatingPinViewText(root);
        if (fromPin != null && !fromPin.isEmpty()) return fromPin;

        // Check direct fields on PasscodeView (covers detached/hidden passwordEditText2)
        try {
            for (Field f : root.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (EditText.class.isAssignableFrom(ft)) {
                    f.setAccessible(true);
                    Object v = f.get(root);
                    if (v instanceof EditText) {
                        CharSequence t = ((EditText) v).getText();
                        if (t != null && t.length() > 0) return t.toString();
                    }
                } else if (View.class.isAssignableFrom(ft) && !(root instanceof ViewGroup && ft == View.class)) {
                    f.setAccessible(true);
                    Object v = f.get(root);
                    if (v != null && v != root) {
                        String pin = readAnimatingPinViewText(v);
                        if (pin != null && !pin.isEmpty()) return pin;
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                String found = extractEnteredPasscode(vg.getChildAt(i));
                if (found != null && !found.isEmpty()) return found;
            }
        }
        return null;
    }

    private static String readAnimatingPinViewText(Object obj) {
        if (obj == null || obj instanceof EditText) return null;
        // Skip PasscodeView itself if it doesn't hold a StringBuilder directly
        try {
            Method getStr = ReflectHelper.findMethodExactIfExists(obj.getClass(), "getString");
            if (getStr != null && !Modifier.isStatic(getStr.getModifiers())
                    && getStr.getReturnType() == String.class) {
                Object res = getStr.invoke(obj);
                if (res instanceof String && !((String) res).isEmpty()) {
                    return (String) res;
                }
            }
            for (Field f : obj.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() == StringBuilder.class) {
                    f.setAccessible(true);
                    Object sb = f.get(obj);
                    if (sb instanceof StringBuilder && ((StringBuilder) sb).length() > 0) {
                        return sb.toString();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void clearPasscodeLockAndDismiss(View passcodeView) {
        try {
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls != null) {
                String lockedName = Obfuscate.getFieldName("SharedConfig", "appLocked");
                Field lockedF = ReflectHelper.findFieldIfExists(scCls, lockedName);
                if (lockedF == null) lockedF = ReflectHelper.findFieldIfExists(scCls, "appLocked");
                if (lockedF != null && lockedF.getType() == boolean.class) {
                    lockedF.setAccessible(true);
                    lockedF.setBoolean(null, false);
                }
            }
            // Clear entered digits from EditText / AnimatingTextView so passcode isn't left in memory
            clearPasscodeInputs(passcodeView);
            // Notify PasscodeViewDelegate#didAcceptedPassword(PasscodeView) for clean host cleanup
            notifyPasscodeDelegate(passcodeView);
            passcodeView.setVisibility(View.GONE);
        } catch (Throwable ignored) {}
    }

    private static void clearPasscodeInputs(Object viewObj) {
        if (viewObj == null) return;
        if (viewObj instanceof EditText) {
            try { ((EditText) viewObj).setText(""); } catch (Throwable ignored) {}
            return;
        }
        try {
            for (Field f : viewObj.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() == StringBuilder.class) {
                    f.setAccessible(true);
                    Object sb = f.get(viewObj);
                    if (sb instanceof StringBuilder) ((StringBuilder) sb).setLength(0);
                }
            }
        } catch (Throwable ignored) {}
        if (viewObj instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) viewObj;
            for (int i = 0; i < vg.getChildCount(); i++) {
                clearPasscodeInputs(vg.getChildAt(i));
            }
        }
    }

    private static void notifyPasscodeDelegate(View passcodeView) {
        if (passcodeView == null) return;
        try {
            Class<?> pvCls = passcodeView.getClass();
            for (Field f : pvCls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !f.getType().isInterface()) continue;
                Method[] ms = f.getType().getDeclaredMethods();
                if (ms.length == 1 && ms[0].getParameterCount() == 1
                        && ms[0].getParameterTypes()[0].isAssignableFrom(pvCls)) {
                    f.setAccessible(true);
                    Object delegate = f.get(passcodeView);
                    if (delegate != null) {
                        ms[0].setAccessible(true);
                        ms[0].invoke(delegate, passcodeView);
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }
}
