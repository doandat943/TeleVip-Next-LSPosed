package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.text.TextUtils;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiMediaResolver;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;
import com.magiii.televipnext.features.translator.ChatTranslatePrefs;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Locale;

public final class AiVoiceSttHooks {

    public static final int OPTION_VOICE_STT = 8353905;

    private static final long AUTO_DOWNLOAD_TIMEOUT_MS = 15_000L;
    private static final long AUTO_DOWNLOAD_POLL_MS = 250L;
    private static final long MAX_AUTO_DOWNLOAD_AUDIO_BYTES = 24L * 1024L * 1024L;
    private static final long MAX_AUTO_DOWNLOAD_VIDEO_BYTES = 48L * 1024L * 1024L;

    private AiVoiceSttHooks() {}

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

    private static File resolveOrDownloadMediaFile(
            int account, Object rawMsgObj, Object rawTlMsg, AiCallHandle handle) {
        if (rawTlMsg == null || (handle != null && handle.isCancelled())) return null;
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
            if (handle != null && handle.isCancelled()) return null;
            try {
                Thread.sleep(AUTO_DOWNLOAD_POLL_MS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            }
            if (handle != null && handle.isCancelled()) return null;
            File candidate = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
            if (isDownloadedFileComplete(candidate, expectedSize)) {
                return candidate;
            }
        }
        if (handle != null && handle.isCancelled()) return null;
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

        final WeakReference<Activity> actRef = new WeakReference<>(act);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        final String langCode = ChatTranslatePrefs.resolveIncomingLang(account, did, TranslatorConfig.getState());

        AiResponseSheet.ActionOption optTranscript = new AiResponseSheet.ActionOption(
                "voice_transcript",
                Translator.get(Keys.AiVoiceTranscriptTitle),
                "You are assisting the user with a transcribed Telegram voice/video note. "
                        + "Answer follow-up questions accurately based on the transcript.",
                AiTaskSlot.AUDIO_STT);
        AiResponseSheet.ActionOption optSummary = new AiResponseSheet.ActionOption(
                "voice_summarize",
                Translator.get(Keys.AiVoiceSummarizeAction),
                "Summarize this voice message transcript clearly using crisp bullet points and key action items.",
                AiTaskSlot.DEEP_SUMMARY);
        AiResponseSheet.ActionOption optTranslate = new AiResponseSheet.ActionOption(
                "voice_translate",
                Translator.get(Keys.AiVoiceTranslateAction),
                "Translate this voice transcript naturally into the target output language. Output ONLY the translation.",
                AiTaskSlot.FAST_TRANSLATE);

        AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                .title(Translator.get(Keys.AiVoiceTranscriptTitle))
                .taskSlot(AiTaskSlot.AUDIO_STT)
                .initialLanguageCode(langCode)
                .systemPrompt(optTranscript.systemPrompt)
                .account(account)
                .dialogId(did)
                .switchableActions(
                        Arrays.asList(optTranscript, optSummary, optTranslate),
                        optTranscript.id,
                        null)
                .initialTurnRunner(
                        optTranscript.id,
                        Translator.get(Keys.AiVoiceTranscribingToast),
                        (model, localOnly, handle) -> {
                            if (model != null && model.resolveProtocol() == AiProtocol.ANTHROPIC
                                    && !AiSttEngine.isDeepSeekHost(model.getBaseUrl())) {
                                throw new IOException(Translator.get(Keys.AiVoiceAnthropicUnsupported));
                            }
                            MessageObject msgObj = new MessageObject(rawMsgObj);
                            TLRPC.Message owner = msgObj.getMessageOwner();
                            Object rawTlMsg = owner != null ? owner.get_Message() : null;

                            File mediaFile = resolveOrDownloadMediaFile(account, rawMsgObj, rawTlMsg, handle);
                            if (handle != null && handle.isCancelled()) {
                                throw new IOException("Cancelled");
                            }
                            if (mediaFile == null) {
                                throw new IOException(Translator.get(Keys.AiVoiceNotDownloaded));
                            }

                            Activity curAct = actRef.get();
                            File cacheDir = curAct != null ? curAct.getCacheDir() : mediaFile.getParentFile();
                            AiSttEngine.SttResult res = AiSttEngine.transcribeFile(
                                    mediaFile, cacheDir, model, localOnly, handle);
                            if (TextUtils.isEmpty(res.transcript)) {
                                throw new IOException(Translator.get(Keys.AiVoiceEmptyResult));
                            }

                            String wrapped = AiModelUtil.wrapUntrustedData(res.transcript);
                            AiResponse meta = new AiResponse(
                                    res.transcript, "", res.model, res.latencyMs, 0, 0, false);
                            return new AiResponseSheet.InitialTurnResult(
                                    res.transcript,
                                    "Voice message transcript:\n" + wrapped,
                                    meta,
                                    AiTaskSlot.DEFAULT_CHAT);
                        })
                .onInsertToComposer(text -> ComposeTranslateHooks.insertIntoComposer(chatRef.get(), did, text))
                .build();
        AiResponseSheet.show(act, spec);
    }
}
