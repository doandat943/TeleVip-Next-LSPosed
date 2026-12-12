package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiPrivacyGuard;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.hooks.SendMessagePipeline;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.io.File;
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
            SendMessagePipeline.register("ai_composer_copilot", SendMessagePipeline.PRIORITY_VOICE_DICTATION, ctx -> {
                AiConfig.State st = AiConfig.getState();
                if (!st.enableVoiceDictation || !st.hasAnyReadyModel()) return;

                Object sendParams = ctx.sendParams;
                if (readMappedObject(sendParams, "SendMessageParams", "retryMessageObject") != null
                        || readMappedObject(sendParams, "SendMessageParams", "editingMessageObject") != null) {
                    return;
                }
                long peerId = readMappedLong(sendParams, "SendMessageParams", "peer", 0L);
                if (com.magiii.televipnext.core.privacy.PrivacyContext.isExternalAiBlockedForModel(
                        ctx.account, peerId, com.magiii.televipnext.features.ai.core.AiTaskSlot.AUDIO_STT, true)) {
                    return;
                }

                Object document = readMappedObject(sendParams, "SendMessageParams", "document");
                if (document != null && isOutgoingVoiceDocument(document)) {
                    String path = readMappedString(sendParams, "SendMessageParams", "path");
                    if (path != null && !path.trim().isEmpty()) {
                        File audioFile = new File(path);
                        if (audioFile.isFile() && audioFile.length() > 0L) {
                            ctx.cancel();
                            handleOutgoingVoiceDictation(audioFile, ctx.account, peerId);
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
            boolean succeeded = false;
            try {
                Activity act = Utils.getCurrentActivity();
                File cacheDir = act != null ? act.getCacheDir() : audioFile.getParentFile();
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(audioFile, cacheDir, true);
                if (res != null && !TextUtils.isEmpty(res.transcript)) {
                    AiMessageMenuHooks.insertIntoComposer(null, dialogId, res.transcript);
                    showShortToast(Translator.get(Keys.AiVoiceDictatedReady));
                    succeeded = true;
                } else {
                    showShortToast(Translator.get(Keys.AiVoiceEmptyResult));
                }
            } catch (Throwable t) {
                Logger.e(t);
                showShortToast(String.format(Locale.US, Translator.get(Keys.AiErrorPrefix),
                        t.getMessage() != null ? t.getMessage() : "Error"));
            } finally {
                // ONLY delete the temporary voice cache file after successful transcription!
                // On error or empty transcript, keep the audio intact so the user never loses a recording.
                if (succeeded) {
                    try {
                        Activity act = Utils.getCurrentActivity();
                        if (act != null && act.getCacheDir() != null) {
                            String cacheCanon = act.getCacheDir().getCanonicalPath();
                            String cachePrefix = cacheCanon.endsWith(File.separator)
                                    ? cacheCanon : (cacheCanon + File.separator);
                            String fileCanon = audioFile.getCanonicalPath();
                            if (fileCanon.startsWith(cachePrefix)) {
                                //noinspection ResultOfMethodCallIgnored
                                audioFile.delete();
                            }
                        }
                    } catch (Throwable ignored) {}
                }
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
        return MappedReflect.getObject(obj, classKey, fieldKey);
    }

    private static String readMappedString(Object obj, String classKey, String fieldKey) {
        return MappedReflect.getString(obj, classKey, fieldKey);
    }

    private static boolean readMappedBoolean(Object obj, String classKey, String fieldKey) {
        return MappedReflect.getBoolean(obj, classKey, fieldKey);
    }

    private static long readMappedLong(Object obj, String classKey, String fieldKey, long def) {
        return MappedReflect.getLong(obj, classKey, fieldKey, def);
    }
}
