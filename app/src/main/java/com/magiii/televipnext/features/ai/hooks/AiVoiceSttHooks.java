package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.text.TextUtils;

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
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Locale;

/**
 * Voice &amp; Round Video Note AI Transcription hooks:
 * <ul>
 *     <li>Hijacks Telegram's native {@code ->A} voice transcription RPC
 *         ({@code TL_messages_transcribeAudio}, {@code 0x269e9a49}) when enabled in AI Platform,
 *         returning a synthetic {@code TL_messages_transcribedAudio} inline under the voice bubble.</li>
 *     <li>Injects <b>Transcribe / Summarize Voice</b> ({@code 8353905}) into the message context
 *         menu on voice messages &amp; round video notes, opening {@link AiResponseSheet} with
 *         verbatim transcript + 1-tap AI summary and follow-up Q&amp;A.</li>
 * </ul>
 */
public final class AiVoiceSttHooks {

    public static final int OPTION_VOICE_STT = 8353905;

    private static volatile boolean initialized = false;

    private AiVoiceSttHooks() {}

    public static void init() {
        if (initialized) return;
        OutgoingRpcPipeline.register("ai_voice_stt", OutgoingRpcPipeline.PRIORITY_VOICE_STT, ctx -> {
            AiConfig.State st = AiConfig.getState();
            if (!st.hijackNativeTranscribe || !AiSttEngine.isAudioSttSupported()) return;
            Object req = ctx.request;
            Object delegate = ctx.getDelegate();
            if (req == null || delegate == null) return;

            if (!ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_TRANSCRIBE_AUDIO,
                    "TL_messages_transcribeAudio")) {
                return;
            }
            ctx.cancelWithSyntheticId();
            handleNativeTranscribeRequest(req, delegate, ctx.account);
        });
        initialized = true;
    }

    // =========================================================================
    // 1. Native ->A Voice Transcribe RPC Hijack
    // =========================================================================

    private static void handleNativeTranscribeRequest(Object req, Object delegate, int account) {
        final Object peer = MappedReflect.getObject(req, "TL_messages_transcribeAudio", "peer");
        final int msgId = MappedReflect.getInt(req, "TL_messages_transcribeAudio", "msg_id");
        final long dialogId = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
        final boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, dialogId, true);

        AiExecutors.io().execute(() -> {
            try {
                if (PrivacyContext.isExternalAiBlockedForModel(
                        account, dialogId, AiTaskSlot.AUDIO_STT, true)) {
                    new RequestDelegate(delegate).run(null, TLRPC.buildTlError(403, "TELEVIP_AI_PRIVACY_BLOCKED"));
                    return;
                }
                TLRPC.Message loaded = TelegramMessageStore.loadSingleMessage(account, dialogId, msgId);
                Object rawTlMsg = loaded != null ? loaded.get_Message() : null;
                File mediaFile = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
                if (mediaFile == null) {
                    new RequestDelegate(delegate).run(null,
                            TLRPC.buildTlError(404, "AUDIO_NOT_DOWNLOADED_PLAY_FIRST"));
                    return;
                }

                Activity act = Utils.getCurrentActivity();
                File cacheDir = act != null ? act.getCacheDir() : mediaFile.getParentFile();
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(mediaFile, cacheDir, true, localOnly);

                Object resp = createTranscribedAudioResponse(res.transcript);
                if (resp != null) {
                    new RequestDelegate(delegate).run(resp, null);
                } else {
                    Logger.w("AiVoiceSttHooks: failed to construct TL_messages_transcribedAudio");
                    new RequestDelegate(delegate).run(null,
                            TLRPC.buildTlError(500, "TELEVIP_STT_TL_BUILD_FAILED"));
                }
            } catch (Throwable t) {
                Logger.e(t);
                new RequestDelegate(delegate).run(null,
                        TLRPC.buildTlError(500, NativeTelegramAiHooks.formatNativeAiError(t)));
            }
        });
    }

    private static Object createTranscribedAudioResponse(String text) {
        Class<?> cls = ClassLoad.getClass(ClassNames.TL_MESSAGES_TRANSCRIBED_AUDIO, Utils.classLoader, false);
        if (cls == null) return null;
        Object inst = ReflectHelper.allocateInstance(cls);
        if (inst == null) return null;
        MappedReflect.setInt(inst, "TL_messages_transcribedAudio", "flags", 0);
        MappedReflect.setBoolean(inst, "TL_messages_transcribedAudio", "pending", false);
        MappedReflect.setLong(inst, "TL_messages_transcribedAudio", "transcription_id", System.currentTimeMillis());
        MappedReflect.setObject(inst, "TL_messages_transcribedAudio", "text", text != null ? text : "");
        return inst;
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

                File mediaFile = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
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

                String lang = AiModelUtil.resolveLanguageDisplayName(
                        TranslatorConfig.getState().targetLangOverride);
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
                String err = t.getMessage() != null ? t.getMessage() : Translator.get(Keys.AiGenericError);
                AndroidHelpers.showToast(actRef.get(), Translator.get(Keys.AiErrorPrefix, err), true);
            }
        });
    }
}
