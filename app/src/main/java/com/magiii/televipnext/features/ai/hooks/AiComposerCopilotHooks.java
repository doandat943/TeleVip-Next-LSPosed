package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.text.TextUtils;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;

import java.io.File;

/**
 * Outgoing Voice Dictation hook on {@code SendMessagesHelper#sendMessage(SendMessageParams)}:
 * intercepts recorded outgoing voice messages when opt-in dictation is enabled, cancels audio
 * upload, transcribes via {@link AiSttEngine}, and places clean text into the composer for
 * review before sending.
 */
public final class AiComposerCopilotHooks {
    private static volatile boolean initialized = false;

    private AiComposerCopilotHooks() {}

    public static void init() {
        if (initialized) return;
        SendMessagePipeline.register("ai_composer_copilot", SendMessagePipeline.PRIORITY_VOICE_DICTATION, ctx -> {
            AiConfig.State st = AiConfig.getState();
            if (!st.enableVoiceDictation || !AiSttEngine.isAudioSttSupported()) return;

            Object sendParams = ctx.sendParams;
            if (MappedReflect.getObject(sendParams, "SendMessageParams", "retryMessageObject") != null
                    || MappedReflect.getObjectOptional(sendParams, "SendMessageParams", "editingMessageObject") != null) {
                return;
            }
            long peerId = MappedReflect.getLong(sendParams, "SendMessageParams", "peer", 0L);
            if (PrivacyContext.isExternalAiBlockedForModel(ctx.account, peerId, AiTaskSlot.AUDIO_STT, true)) {
                return;
            }

            Object document = MappedReflect.getObject(sendParams, "SendMessageParams", "document");
            if (document != null && MessageObject.isVoiceDocument(document)) {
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
        initialized = true;
    }

    private static void handleOutgoingVoiceDictation(File audioFile, int account, long dialogId) {
        AndroidHelpers.showToast(null, Translator.get(Keys.AiVoiceDictatingToast));
        Activity initAct = Utils.getCurrentActivity();
        final File appCacheDir = initAct != null ? initAct.getCacheDir() : null;
        AiExecutors.io().execute(() -> {
            boolean succeeded = false;
            try {
                File cacheDir = appCacheDir != null ? appCacheDir : audioFile.getParentFile();
                boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, dialogId, true);
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(audioFile, cacheDir, true, localOnly);
                if (res != null && !TextUtils.isEmpty(res.transcript)) {
                    ComposeTranslateHooks.insertIntoComposer(null, dialogId, res.transcript);
                    AndroidHelpers.showToast(null, Translator.get(Keys.AiVoiceDictatedReady));
                    succeeded = true;
                } else {
                    AndroidHelpers.showToast(null, Translator.get(Keys.AiVoiceEmptyResult));
                }
            } catch (Throwable t) {
                Logger.e(t);
                AndroidHelpers.showToast(null, Translator.get(Keys.AiErrorPrefix,
                        t.getMessage() != null ? t.getMessage() : Translator.get(Keys.AiGenericError)));
            } finally {
                // Only delete the temporary voice cache file after successful transcription.
                // On error or empty transcript, keep the audio intact so the user never loses a recording.
                if (succeeded && appCacheDir != null) {
                    try {
                        String cacheCanon = appCacheDir.getCanonicalPath();
                        String cachePrefix = cacheCanon.endsWith(File.separator)
                                ? cacheCanon : (cacheCanon + File.separator);
                        if (audioFile.getCanonicalPath().startsWith(cachePrefix)) {
                            //noinspection ResultOfMethodCallIgnored
                            audioFile.delete();
                        }
                    } catch (Throwable ignored) {}
                }
            }
        });
    }
}
