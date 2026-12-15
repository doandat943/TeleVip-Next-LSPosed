package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.text.TextUtils;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Outgoing Voice Dictation hook on {@code SendMessagesHelper#sendMessage(SendMessageParams)}:
 * intercepts recorded outgoing voice messages when opt-in dictation is enabled, cancels audio
 * upload, transcribes via {@link AiSttEngine}, and places clean text into the composer for
 * review before sending.
 */
public final class AiComposerCopilotHooks {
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
                if (!st.enableVoiceDictation || !AiSttEngine.isAudioSttSupported()) return;

                Object sendParams = ctx.sendParams;
                if (MappedReflect.getObject(sendParams, "SendMessageParams", "retryMessageObject") != null
                        || MappedReflect.getObject(sendParams, "SendMessageParams", "editingMessageObject") != null) {
                    return;
                }
                long peerId = MappedReflect.getLong(sendParams, "SendMessageParams", "peer", 0L);
                if (com.magiii.televipnext.core.privacy.PrivacyContext.isExternalAiBlockedForModel(
                        ctx.account, peerId, com.magiii.televipnext.features.ai.core.AiTaskSlot.AUDIO_STT, true)) {
                    return;
                }

                Object document = MappedReflect.getObject(sendParams, "SendMessageParams", "document");
                if (document != null && isOutgoingVoiceDocument(document)) {
                    String path = MappedReflect.getString(sendParams, "SendMessageParams", "path");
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
                boolean localOnly = com.magiii.televipnext.core.privacy.PrivacyContext
                        .isLocalOnlyRequired(account, dialogId, true);
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(audioFile, cacheDir, true, localOnly);
                if (res != null && !TextUtils.isEmpty(res.transcript)) {
                    AiMessageMenuHooks.insertIntoComposer(null, dialogId, res.transcript);
                    showShortToast(Translator.get(Keys.AiVoiceDictatedReady));
                    succeeded = true;
                } else {
                    showShortToast(Translator.get(Keys.AiVoiceEmptyResult));
                }
            } catch (Throwable t) {
                Logger.e(t);
                showShortToast(Translator.get(Keys.AiErrorPrefix,
                        t.getMessage() != null ? t.getMessage() : Translator.get(Keys.AiGenericError)));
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
            Object attrs = MappedReflect.getObject(document, "TLRPC$Document", "attributes");
            if (!(attrs instanceof List)) return false;
            Class<?> audioAttrCls = ClassLoad.getClass(
                    ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, Utils.classLoader, false);
            for (Object a : (List<?>) attrs) {
                if (a != null && audioAttrCls != null && audioAttrCls.isInstance(a)) {
                    if (MappedReflect.getBoolean(a, "TLRPC$DocumentAttribute", "voice")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void showShortToast(String msg) {
        if (msg == null || msg.trim().isEmpty()) return;
        MainThread.post(() -> {
            try {
                Activity act = Utils.getCurrentActivity();
                if (act != null) Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

}
