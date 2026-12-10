package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiPrivacyGuard;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Outgoing Voice Dictation hook on {@code SendMessagesHelper#sendMessage(SendMessageParams)}:
 * intercepts recorded outgoing voice messages when opt-in dictation is enabled, cancels audio
 * upload, transcribes via {@link AiSttEngine}, and places clean text into the composer for
 * review before sending.
 */
public final class AiComposerCopilotHooks {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-copilot");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean initialized = false;

    private AiComposerCopilotHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (smhCls == null || paramsCls == null) return;

            String sendName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
            Method target = null;
            for (String candidate : new String[]{sendName, "sendMessage"}) {
                if (candidate == null || candidate.isEmpty() || "sendMessageParams".equals(candidate)) continue;
                try {
                    Method m = smhCls.getDeclaredMethod(candidate, paramsCls);
                    if (!Modifier.isStatic(m.getModifiers())) {
                        target = m;
                        break;
                    }
                } catch (Throwable ignored) {}
            }
            if (target == null) {
                for (Method m : smhCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers())
                            && m.getReturnType() == void.class
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == paramsCls) {
                        target = m;
                        break;
                    }
                }
            }
            if (target == null) {
                Logger.w("AiComposerCopilotHooks: SendMessagesHelper#sendMessage(SendMessageParams) not found");
                return;
            }
            target.setAccessible(true);

            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    AiConfig.State st = AiConfig.getState();
                    if (!st.enableVoiceDictation || !st.hasAnyReadyModel()) return;
                    if (param.args == null || param.args.length < 1 || param.args[0] == null) return;

                    Object sendParams = param.args[0];
                    if (readMappedObject(sendParams, "SendMessageParams", "retryMessageObject") != null
                            || readMappedObject(sendParams, "SendMessageParams", "editingMessageObject") != null) {
                        return;
                    }
                    long peerId = readMappedLong(sendParams, "SendMessageParams", "peer", 0L);
                    int account = MessagesStorage.resolveAccountFromController(param.thisObject);
                    if (account < 0) account = UserConfig.getSelectedAccount();
                    if (AiPrivacyGuard.isDialogBlocked(account, peerId)) return;

                    Object document = readMappedObject(sendParams, "SendMessageParams", "document");
                    if (document != null && isOutgoingVoiceDocument(document)) {
                        String path = readMappedString(sendParams, "SendMessageParams", "path");
                        if (path != null && !path.trim().isEmpty()) {
                            File audioFile = new File(path);
                            if (audioFile.isFile() && audioFile.length() > 0L) {
                                param.setResult(null);
                                handleOutgoingVoiceDictation(audioFile, account, peerId);
                            }
                        }
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void handleOutgoingVoiceDictation(File audioFile, int account, long dialogId) {
        showShortToast(Translator.get(Keys.AiVoiceDictatingToast));
        EXECUTOR.execute(() -> {
            try {
                Activity act = Utils.getCurrentActivity();
                File cacheDir = act != null ? act.getCacheDir() : audioFile.getParentFile();
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(audioFile, cacheDir, true);
                if (res != null && !TextUtils.isEmpty(res.transcript)) {
                    AiMessageMenuHooks.insertIntoComposer(null, dialogId, res.transcript);
                    showShortToast(Translator.get(Keys.AiVoiceDictatedReady));
                } else {
                    showShortToast(Translator.get(Keys.AiVoiceEmptyResult));
                }
            } catch (Throwable t) {
                Logger.e(t);
                showShortToast(String.format(Locale.US, Translator.get(Keys.AiErrorPrefix),
                        t.getMessage() != null ? t.getMessage() : "Error"));
            } finally {
                // Safely delete the discarded voice draft if inside app cache
                try {
                    Activity act = Utils.getCurrentActivity();
                    if (act != null && act.getCacheDir() != null) {
                        String cacheCanon = act.getCacheDir().getCanonicalPath();
                        String fileCanon = audioFile.getCanonicalPath();
                        if (fileCanon.startsWith(cacheCanon)) {
                            //noinspection ResultOfMethodCallIgnored
                            audioFile.delete();
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static boolean isOutgoingVoiceDocument(Object document) {
        if (document == null) return false;
        try {
            Object attrs = readMappedObject(document, "TLRPC$Document", "attributes");
            if (!(attrs instanceof List)) return false;
            Class<?> audioAttrCls = ClassLoad.getClass(
                    ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, Utils.classLoader, false);
            for (Object a : (List<?>) attrs) {
                if (a != null && audioAttrCls != null && audioAttrCls.isInstance(a)) {
                    if (readMappedBoolean(a, "TLRPC$DocumentAttribute", "voice")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void showShortToast(String msg) {
        if (msg == null || msg.trim().isEmpty()) return;
        MAIN.post(() -> {
            try {
                Activity act = Utils.getCurrentActivity();
                if (act != null) Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

    private static Object readMappedObject(Object obj, String classKey, String fieldKey) {
        if (obj == null) return null;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) {
                    f.setAccessible(true);
                    Object v = f.get(obj);
                    if (v != null) return v;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static String readMappedString(Object obj, String classKey, String fieldKey) {
        Object v = readMappedObject(obj, classKey, fieldKey);
        return v instanceof String ? (String) v : null;
    }

    private static boolean readMappedBoolean(Object obj, String classKey, String fieldKey) {
        if (obj == null) return false;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null && f.getType() == boolean.class) {
                    f.setAccessible(true);
                    return f.getBoolean(obj);
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static long readMappedLong(Object obj, String classKey, String fieldKey, long def) {
        if (obj == null) return def;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) {
                    f.setAccessible(true);
                    return f.getLong(obj);
                }
            } catch (Throwable ignored) {}
        }
        return def;
    }
}
