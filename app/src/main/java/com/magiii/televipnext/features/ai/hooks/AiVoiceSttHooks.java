package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.text.TextUtils;
import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiMediaResolver;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.features.translator.ChatTranslatePrefs;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Voice &amp; Round Video Note AI Transcription hooks:
 * <ul>
 *     <li>Isolates Telegram's native {@code TranscribeButton} and {@code DictationAsr} from
 *         {@code LocalPremium} so non-Premium accounts keep native weekly trials and local TinyASR
 *         instead of hitting {@code PREMIUM_ACCOUNT_REQUIRED}, and provides clean UI cancel
 *         ({@link #cancelNativeTranscribeForRpc}) so SQLite is never poisoned with
 *         {@code "No words recognized."}.</li>
 *     <li>Injects <b>Transcribe / Summarize Voice</b> ({@code 8353905}) into the message context
 *         menu on voice messages &amp; round video notes.</li>
 * </ul>
 */
public final class AiVoiceSttHooks {

    public static final int OPTION_VOICE_STT = 8353905;

    private static final long AUTO_DOWNLOAD_TIMEOUT_MS = 15_000L;
    private static final long AUTO_DOWNLOAD_POLL_MS = 250L;
    private static final long MAX_AUTO_DOWNLOAD_AUDIO_BYTES = 24L * 1024L * 1024L;
    private static final long MAX_AUTO_DOWNLOAD_VIDEO_BYTES = 48L * 1024L * 1024L;
    private static final int MAX_TRACKED_MESSAGES = 32;

    private static final String EXTRA_REAL_PREMIUM_ENTERED = "televip.stt.realPremiumEntered";

    private static final ThreadLocal<Object> CURRENT_TRANSCRIBE_MSG_OBJ = new ThreadLocal<>();

    private static final Map<String, WeakReference<Object>> RECENT_TRANSCRIBE_MESSAGES =
            new LinkedHashMap<String, WeakReference<Object>>(MAX_TRACKED_MESSAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, WeakReference<Object>> eldest) {
                    return size() > MAX_TRACKED_MESSAGES;
                }
            };

    private static volatile boolean initialized = false;
    private static volatile boolean transcribeButtonHooked = false;
    private static volatile Method cachedTranscribePressedMethod = null;
    private static volatile Field cachedPremiumField = null;
    private static volatile boolean premiumFieldResolved = false;

    private AiVoiceSttHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        hookTranscribeButton();
    }

    // =========================================================================
    // Pure-Java policy helpers (JVM unit-testable)
    // =========================================================================

    static String buildRequestKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    static boolean isDownloadedFileComplete(File file, long expectedSize) {
        if (file == null || !file.isFile() || !file.canRead()) return false;
        long len = file.length();
        if (len <= 0L) return false;
        String name = file.getName();
        if (name.endsWith(".temp") || name.endsWith(".preload")) return false;
        return expectedSize <= 0L || len >= expectedSize;
    }

    static boolean isWithinAutoDownloadCeiling(long expectedSize, boolean isVideo) {
        if (expectedSize <= 0L) return true;
        long limit = isVideo ? MAX_AUTO_DOWNLOAD_VIDEO_BYTES : MAX_AUTO_DOWNLOAD_AUDIO_BYTES;
        return expectedSize <= limit;
    }

    static String formatUserToastError(Throwable t, String fallback) {
        String raw = t != null && t.getMessage() != null
                ? t.getMessage().replace('\n', ' ').trim() : "";
        if (raw.isEmpty()) {
            return fallback != null ? fallback : "Transcription failed";
        }
        return raw.length() > 160 ? (raw.substring(0, 160) + "…") : raw;
    }

    // =========================================================================
    // 1. TranscribeButton Hooks (Local Premium Isolation + Live Msg Capture)
    // =========================================================================

    private static void hookTranscribeButton() {
        if (transcribeButtonHooked) return;
        try {
            Class<?> tbCls = ClassLoad.getClass(ClassNames.TRANSCRIBE_BUTTON, Utils.classLoader, false);
            if (tbCls == null) return;
            transcribeButtonHooked = true;

            Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            Set<Method> hooked = new HashSet<>();

            for (Constructor<?> ctor : tbCls.getDeclaredConstructors()) {
                HMethod.hookConstructor(ctor, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (TelePremium.isLocalPremiumEnabled()) {
                            TelePremium.enterRealPremiumScope();
                            param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                            TelePremium.exitRealPremiumScope();
                        }
                    }
                });
            }

            String onTapName = Obfuscate.getMethodName("TranscribeButton", "onTap");
            if (onTapName != null && !onTapName.isEmpty()) {
                for (Method m : tbCls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                    if (!onTapName.equals(m.getName())) continue;
                    Class<?>[] pt = m.getParameterTypes();
                    if (!(pt.length == 0 || (pt.length == 1 && pt[0] == boolean.class))) continue;
                    if (!hooked.add(m)) continue;
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (TelePremium.isLocalPremiumEnabled()) {
                                int acc = resolveAccountFromTranscribeButton(param.thisObject);
                                setTranscribeButtonPremiumField(
                                        param.thisObject, TelePremium.isRealServerPremium(acc));
                                TelePremium.enterRealPremiumScope();
                                param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                            }
                        }

                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                                TelePremium.exitRealPremiumScope();
                            }
                        }
                    });
                }
            }

            String showLockName = Obfuscate.getMethodName("TranscribeButton", "showTranscribeLock");
            if (showLockName != null && !showLockName.isEmpty()) {
                for (Method m : tbCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                    if (!showLockName.equals(m.getName()) || m.getParameterCount() != 1) continue;
                    if (moCls != null && !m.getParameterTypes()[0].isAssignableFrom(moCls)) continue;
                    if (!hooked.add(m)) continue;
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (TelePremium.isLocalPremiumEnabled()) {
                                TelePremium.enterRealPremiumScope();
                                param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                            }
                        }

                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                                TelePremium.exitRealPremiumScope();
                            }
                        }
                    });
                }
            }

            String staleName = Obfuscate.getMethodName("TranscribeButton", "isLocalStale");
            if (staleName != null && !staleName.isEmpty()) {
                for (Method m : tbCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                    if (!staleName.equals(m.getName()) || m.getParameterCount() != 1) continue;
                    if (moCls != null && !m.getParameterTypes()[0].isAssignableFrom(moCls)) continue;
                    if (!hooked.add(m)) continue;
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (TelePremium.isLocalPremiumEnabled()) {
                                TelePremium.enterRealPremiumScope();
                                param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                            }
                        }

                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                                TelePremium.exitRealPremiumScope();
                            }
                        }
                    });
                }
            }

            Method tpMethod = resolveTranscribePressedMethod(tbCls, moCls);
            if (tpMethod != null && hooked.add(tpMethod)) {
                HMethod.hookMethod(tpMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        Object rawMsgObj = param.args.length > 0 ? param.args[0] : null;
                        boolean open = param.args.length > 1 && Boolean.TRUE.equals(param.args[1]);
                        if (rawMsgObj != null && open) {
                            CURRENT_TRANSCRIBE_MSG_OBJ.set(rawMsgObj);
                            trackRecentMessageObject(rawMsgObj);
                        }
                        if (TelePremium.isLocalPremiumEnabled()) {
                            TelePremium.enterRealPremiumScope();
                            param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        CURRENT_TRANSCRIBE_MSG_OBJ.remove();
                        if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                            TelePremium.exitRealPremiumScope();
                        }
                    }
                });
            }

            hookDictationAsrLocalToggle();
        } catch (Throwable t) {
            transcribeButtonHooked = false;
            Logger.e(t);
        }
    }

    private static void hookDictationAsrLocalToggle() {
        try {
            Class<?> asrCls = ClassLoad.getClass(ClassNames.DICTATION_ASR, Utils.classLoader, false);
            if (asrCls == null) return;
            String mName = Obfuscate.getMethodName("DictationAsr", "isLocalTranscription");
            if (mName == null || mName.isEmpty()) return;
            Method target = ReflectHelper.findMethodExactIfExists(asrCls, mName, int.class);
            if (target == null || !Modifier.isStatic(target.getModifiers())
                    || target.getReturnType() != boolean.class) {
                return;
            }
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (TelePremium.isLocalPremiumEnabled()) {
                        TelePremium.enterRealPremiumScope();
                        param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                        TelePremium.exitRealPremiumScope();
                    }
                }
            });
        } catch (Throwable t) {
            Logger.w("AiVoiceSttHooks.hookDictationAsrLocalToggle failed", t);
        }
    }

    private static Method resolveTranscribePressedMethod(Class<?> tbCls, Class<?> moCls) {
        Method cached = cachedTranscribePressedMethod;
        if (cached != null) return cached;
        if (tbCls == null) return null;
        String mapped = Obfuscate.getMethodName("TranscribeButton", "transcribePressed");
        Method fallback = null;
        for (Method m : tbCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 3 || pt[1] != boolean.class) continue;
            if (moCls != null && !pt[0].isAssignableFrom(moCls)) continue;
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                cachedTranscribePressedMethod = m;
                return m;
            }
            if ("transcribePressed".equals(m.getName()) && fallback == null) {
                fallback = m;
            }
        }
        if (fallback != null) {
            fallback.setAccessible(true);
            cachedTranscribePressedMethod = fallback;
        }
        return fallback;
    }

    private static void setTranscribeButtonPremiumField(Object button, boolean value) {
        if (button == null) return;
        Field f = resolvePremiumField(button.getClass());
        if (f == null) return;
        try {
            f.setBoolean(button, value);
        } catch (Throwable ignored) {}
    }

    private static Field resolvePremiumField(Class<?> tbCls) {
        if (premiumFieldResolved) return cachedPremiumField;
        premiumFieldResolved = true;
        if (tbCls == null) return null;
        String mapped = Obfuscate.getFieldName("TranscribeButton", "premium");
        if (mapped == null || mapped.isEmpty()) return null;
        Field f = ReflectHelper.findFieldIfExists(tbCls, mapped);
        if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == boolean.class) {
            f.setAccessible(true);
            cachedPremiumField = f;
        }
        return cachedPremiumField;
    }

    private static int resolveAccountFromTranscribeButton(Object button) {
        try {
            Object parent = MappedReflect.getObjectOptional(button, "TranscribeButton", "parent");
            if (parent != null) {
                Method getMsg = MappedReflect.resolveMethod(
                        parent.getClass(), "ChatMessageCell", "getMessageObject");
                if (getMsg != null) {
                    Object msgObj = getMsg.invoke(parent);
                    if (msgObj != null) {
                        int acc = MappedReflect.getInt(msgObj, "MessageObject", "currentAccount", -1);
                        if (acc >= 0) return acc;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return UserConfig.getSelectedAccount();
    }

    private static String extractKeyFromMessageObject(Object rawMsgObj) {
        if (rawMsgObj == null) return null;
        try {
            MessageObject mo = new MessageObject(rawMsgObj);
            TLRPC.Message owner = mo.getMessageOwner();
            Object rawTlMsg = owner != null ? owner.get_Message() : null;
            if (rawTlMsg == null) return null;
            int msgId = MappedReflect.getInt(rawTlMsg, "TLRPC$Message", "id", 0);
            if (msgId <= 0) return null;
            int acc = MappedReflect.getInt(rawMsgObj, "MessageObject", "currentAccount", -1);
            if (acc < 0) acc = UserConfig.getSelectedAccount();
            long dialogId = MessageObject.resolveDialogId(rawMsgObj, rawTlMsg);
            if (dialogId == 0L) return null;
            return buildRequestKey(acc, dialogId, msgId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void trackRecentMessageObject(Object rawMsgObj) {
        String key = extractKeyFromMessageObject(rawMsgObj);
        if (key == null) return;
        synchronized (RECENT_TRANSCRIBE_MESSAGES) {
            RECENT_TRANSCRIBE_MESSAGES.put(key, new WeakReference<>(rawMsgObj));
        }
    }

    private static void trackRecentMessageObject(int account, long dialogId, int msgId, Object rawMsgObj) {
        if (rawMsgObj == null || msgId <= 0) return;
        String key = buildRequestKey(account, dialogId, msgId);
        synchronized (RECENT_TRANSCRIBE_MESSAGES) {
            RECENT_TRANSCRIBE_MESSAGES.put(key, new WeakReference<>(rawMsgObj));
        }
    }

    private static Object lookupRecentMessageObject(int account, long dialogId, int msgId) {
        String key = buildRequestKey(account, dialogId, msgId);
        synchronized (RECENT_TRANSCRIBE_MESSAGES) {
            WeakReference<Object> ref = RECENT_TRANSCRIBE_MESSAGES.get(key);
            if (ref != null) {
                Object val = ref.get();
                if (val != null) return val;
            }
            if (dialogId != 0L && msgId > 0) {
                String suffix = ":" + dialogId + ":" + msgId;
                for (Map.Entry<String, WeakReference<Object>> e : RECENT_TRANSCRIBE_MESSAGES.entrySet()) {
                    if (e.getKey() != null && e.getKey().endsWith(suffix)) {
                        Object val = e.getValue() != null ? e.getValue().get() : null;
                        if (val != null) return val;
                    }
                }
            }
            return null;
        }
    }

    /**
     * Cleanly cancels {@code TranscribeButton} UI loading state for a rejected native
     * {@code TL_messages_transcribeAudio} RPC so Telegram never poisons SQLite with
     * {@code "No words recognized."}.
     */
    public static void cancelNativeTranscribeForRpc(int account, Object req) {
        if (req == null) return;
        try {
            Object peer = MappedReflect.getObject(req, "TL_messages_transcribeAudio", "peer");
            int msgId = MappedReflect.getInt(req, "TL_messages_transcribeAudio", "msg_id");
            long dialogId = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            cancelNativeTranscribeUi(resolveVoiceMessageObject(account, dialogId, msgId));
        } catch (Throwable t) {
            Logger.w("AiVoiceSttHooks.cancelNativeTranscribeForRpc failed", t);
        }
    }

    private static Object resolveVoiceMessageObject(int account, long dialogId, int msgId) {
        Object rawMsgObj = CURRENT_TRANSCRIBE_MSG_OBJ.get();
        if (rawMsgObj != null) {
            trackRecentMessageObject(account, dialogId, msgId, rawMsgObj);
        } else {
            rawMsgObj = lookupRecentMessageObject(account, dialogId, msgId);
        }
        if (rawMsgObj == null && msgId > 0) {
            rawMsgObj = lookupMessageObjectInMemory(account, dialogId, msgId);
        }
        return rawMsgObj;
    }

    private static Object lookupMessageObjectInMemory(int account, long dialogId, int msgId) {
        try {
            MessagesController mc = MessagesController.getInstance(account);
            SparseArray<Object> byIds = mc != null ? mc.getDialogMessagesByIds() : null;
            Object candidate = byIds != null ? byIds.get(msgId) : null;
            if (candidate == null) return null;
            TLRPC.Message owner = new MessageObject(candidate).getMessageOwner();
            Object rawTl = owner != null ? owner.get_Message() : null;
            long candDialogId = MessageObject.resolveDialogId(candidate, rawTl);
            if (dialogId == 0L || candDialogId == dialogId) {
                return candidate;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static File resolveOrDownloadMediaFile(int account, Object rawMsgObj, Object rawTlMsg) {
        if (rawTlMsg == null) return null;
        File existing = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
        Object doc = extractDocument(rawTlMsg);
        long expectedSize = doc != null ? MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L) : 0L;
        if (isDownloadedFileComplete(existing, expectedSize)) {
            return existing;
        }
        if (doc == null) {
            return existing;
        }

        boolean isVideo = MessageObject.isRoundVideoDocument(doc) || isVideoDocumentMime(doc);
        if (!isWithinAutoDownloadCeiling(expectedSize, isVideo)) {
            return null;
        }

        FileLoader fl = FileLoader.getInstance(account);
        Object parent = rawMsgObj != null ? rawMsgObj : rawTlMsg;
        if (!fl.loadDocument(doc, parent, 3, 0)) {
            return existing;
        }

        long deadline = System.currentTimeMillis() + AUTO_DOWNLOAD_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(AUTO_DOWNLOAD_POLL_MS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            }
            File candidate = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
            if (isDownloadedFileComplete(candidate, expectedSize)) {
                return candidate;
            }
        }
        File last = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
        return isDownloadedFileComplete(last, expectedSize) ? last : null;
    }

    private static Object extractDocument(Object rawTlMsg) {
        if (rawTlMsg == null) return null;
        try {
            Object media = MappedReflect.getObject(rawTlMsg, "TLRPC$Message", "media");
            if (media == null) return null;
            return MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isVideoDocumentMime(Object doc) {
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        return mime != null && mime.toLowerCase(Locale.US).startsWith("video/");
    }

    private static void cancelNativeTranscribeUi(Object rawMsgObj) {
        if (rawMsgObj == null) return;
        MainThread.post(() -> {
            Class<?> tbCls = ClassLoad.getClass(ClassNames.TRANSCRIBE_BUTTON, Utils.classLoader, false);
            Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            Method tpMethod = resolveTranscribePressedMethod(tbCls, moCls);
            if (tpMethod == null) return;

            try {
                Class<?>[] pt = tpMethod.getParameterTypes();
                Object[] invokeArgs = new Object[pt.length];
                invokeArgs[0] = rawMsgObj;
                invokeArgs[1] = Boolean.FALSE;
                for (int i = 2; i < pt.length; i++) {
                    if (pt[i] == boolean.class) {
                        invokeArgs[i] = Boolean.FALSE;
                    } else if (pt[i] == int.class) {
                        invokeArgs[i] = 0;
                    }
                }
                tpMethod.invoke(null, invokeArgs);
            } catch (Throwable t) {
                Logger.w("AiVoiceSttHooks.cancelNativeTranscribeUi failed", t);
            }
        });
    }

    // =========================================================================
    // 2. Message Context Menu: Transcribe / Summarize Voice & Video Note Helpers
    // =========================================================================

    public static boolean isVoiceMessageAvailable(Object rawMsgObj, int account, long dialogId) {
        if (!AiConfig.isConfigured() || rawMsgObj == null) return false;
        if (!MessageObject.isVoiceOrRoundVideo(rawMsgObj)) return false;
        long did = dialogId != 0L ? dialogId : new MessageObject(rawMsgObj).getDialogId();
        return !PrivacyContext.isAiEntryBlocked(account, did);
    }

    public static void openVoiceSttForMessage(
            Object chatFrag, Object rawMsgObj, int account, long dialogId) {
        if (rawMsgObj == null) return;
        Activity act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;

        final long did = dialogId != 0L ? dialogId : new MessageObject(rawMsgObj).getDialogId();
        if (PrivacyContext.isExternalAiBlockedForModel(account, did, AiTaskSlot.AUDIO_STT, true)) {
            AndroidHelpers.showToast(act, Translator.get(Keys.AiCatchupPrivacyBlocked));
            return;
        }
        if (AiSttEngine.isAudioSttAnthropic()) {
            AndroidHelpers.showToast(act, Translator.get(Keys.AiVoiceAnthropicUnsupported), true);
            return;
        }

        final WeakReference<Activity> actRef = new WeakReference<>(act);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        final boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, did, true);
        AndroidHelpers.showToast(act, Translator.get(Keys.AiVoiceTranscribingToast));
        AiExecutors.io().execute(() -> {
            try {
                MessageObject msgObj = new MessageObject(rawMsgObj);
                TLRPC.Message owner = msgObj.getMessageOwner();
                Object rawTlMsg = owner != null ? owner.get_Message() : null;

                File mediaFile = resolveOrDownloadMediaFile(account, rawMsgObj, rawTlMsg);
                if (mediaFile == null) {
                    AndroidHelpers.showToast(actRef.get(), Translator.get(Keys.AiVoiceNotDownloaded));
                    return;
                }

                Activity curAct = actRef.get();
                File cacheDir = curAct != null ? curAct.getCacheDir() : mediaFile.getParentFile();
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(mediaFile, cacheDir, true, localOnly);

                if (TextUtils.isEmpty(res.transcript)) {
                    AndroidHelpers.showToast(actRef.get(), Translator.get(Keys.AiVoiceEmptyResult));
                    return;
                }

                String langCode = ChatTranslatePrefs.resolveIncomingLang(account, did, TranslatorConfig.getState());
                String lang = TranslatorConfig.resolveLanguagePromptName(langCode);
                AiResponseSheet.ActionOption optSummary = new AiResponseSheet.ActionOption(
                        "voice_summarize",
                        Translator.get(Keys.AiVoiceSummarizeAction),
                        "Summarize this voice message transcript clearly in " + lang
                                + " using crisp bullet points and key action items.",
                        AiTaskSlot.DEEP_SUMMARY);
                AiResponseSheet.ActionOption optTranslate = new AiResponseSheet.ActionOption(
                        "voice_translate",
                        Translator.get(Keys.AiVoiceTranslateAction),
                        "Translate this voice transcript naturally into " + lang
                                + ". Output ONLY the translation.",
                        AiTaskSlot.FAST_TRANSLATE);

                String wrappedTranscript = AiModelUtil.wrapUntrustedData(res.transcript);
                MainThread.post(() -> {
                    Activity a = actRef.get();
                    if (a == null || a.isFinishing()) return;
                    AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                            .title(Translator.get(Keys.AiVoiceTranscriptTitle))
                            .subtitle(res.model + " · " + String.format(Locale.US, "%.1fs", res.latencyMs / 1000.0))
                            .taskSlot(AiTaskSlot.DEFAULT_CHAT)
                            .systemPrompt("You are assisting the user with a transcribed Telegram voice/video note. "
                                    + "Answer follow-up questions accurately based on the transcript.")
                            .addMessage(AiMessage.user("Voice transcript:\n" + wrappedTranscript))
                            .addMessage(AiMessage.assistant(res.transcript))
                            .autoRun(false)
                            .account(account)
                            .dialogId(did)
                            .switchableActions(
                                    Arrays.asList(optSummary, optTranslate),
                                    null,
                                    opt -> "Voice message transcript:\n" + wrappedTranscript)
                            .onInsertToComposer(text -> ComposeTranslateHooks.insertIntoComposer(chatRef.get(), did, text))
                            .build();
                    AiResponseSheet.show(a, spec);
                });
            } catch (Throwable t) {
                Logger.e(t);
                String err = formatUserToastError(t, Translator.get(Keys.AiGenericError));
                AndroidHelpers.showToast(actRef.get(), Translator.get(Keys.AiErrorPrefix, err), true);
            }
        });
    }
}
