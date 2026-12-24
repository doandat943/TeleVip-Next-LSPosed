package com.magiii.televipnext.features.messages.tts;

import android.app.Activity;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.TextUtils;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.translator.BubbleLangDetector;
import com.magiii.televipnext.features.translator.OnDeviceLangDetector;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * On-device Text-to-Speech (TTS) reader for Telegram messages triggered from the message context menu.
 *
 * <p>Uses Android's built-in {@link TextToSpeech} service with zero external network calls:
 * <ul>
 *     <li>Extracts plain text / media captions (preferring active translated text when visible)</li>
 *     <li>Splits long messages cleanly at sentence/clause boundaries under Android's speech ceiling</li>
 *     <li>Detects message language on-device via Unicode script + {@link OnDeviceLangDetector}</li>
 *     <li>Manages transient audio focus and auto-releases the TTS service after idle timeout</li>
 * </ul>
 */
public final class MessageTtsController {

    public static final int DEFAULT_MAX_CHUNK_CHARS = 3200;
    private static final long LANG_DETECT_TIMEOUT_MS = 300L;
    private static final long IDLE_SHUTDOWN_DELAY_MS = 90_000L;

    private static final Pattern URL_RE = Pattern.compile("(?i)(?:https?://|tg://|www\\.)\\S+");
    private static final Pattern PARAGRAPH_BREAK_RE = Pattern.compile("\\s*\\n\\s*\\n+\\s*");
    private static final Pattern LINE_BREAK_RE = Pattern.compile("\\s*\\n\\s*");
    private static final Pattern MULTI_SPACE_RE = Pattern.compile("[ \\t\\f\\r]+");
    private static final Pattern INVISIBLE_CTRL_RE =
            Pattern.compile("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]");

    public enum PlaybackState {
        IDLE,
        INITIALIZING,
        SPEAKING
    }

    public static final class SpeechPayload {
        public final String text;
        public final String explicitLang;

        public SpeechPayload(String text, String explicitLang) {
            this.text = text != null ? text : "";
            this.explicitLang = explicitLang != null ? explicitLang : "";
        }
    }

    private static final class PendingSpeak {
        final int sessionId;
        final String messageKey;
        final List<String> chunks;
        final List<Locale> localeCandidates;
        final WeakReference<Activity> activityRef;

        PendingSpeak(
                int sessionId,
                String messageKey,
                List<String> chunks,
                List<Locale> localeCandidates,
                Activity activity) {
            this.sessionId = sessionId;
            this.messageKey = messageKey;
            this.chunks = chunks;
            this.localeCandidates = localeCandidates;
            this.activityRef = new WeakReference<>(activity);
        }
    }

    private static final Object LOCK = new Object();
    private static final AtomicInteger SESSION_GEN = new AtomicInteger(0);
    private static volatile PlaybackState state = PlaybackState.IDLE;
    private static volatile String activeMessageKey = null;
    private static volatile int activeSessionId = 0;

    private static TextToSpeech ttsEngine;
    private static boolean ttsReady;
    private static PendingSpeak pendingSpeak;
    private static AudioFocusRequest activeAudioFocusRequest;
    private static Runnable scheduledIdleShutdown;

    private MessageTtsController() {}

    public static String makeMessageKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    public static boolean isSpeakingMessage(int account, long dialogId, int msgId) {
        PlaybackState cur = state;
        if (cur == PlaybackState.IDLE) return false;
        String active = activeMessageKey;
        return active != null && active.equals(makeMessageKey(account, dialogId, msgId));
    }

    public static boolean isAnySpeaking() {
        return state != PlaybackState.IDLE;
    }

    public static boolean hasSpeakableText(String rawText) {
        return !sanitizeForSpeech(rawText).isEmpty();
    }

    /**
     * Pure-Java text sanitizer for speech synthesis. Strips invisible control characters,
     * removes URLs when other prose text is present, and turns paragraph breaks into natural pauses.
     */
    public static String sanitizeForSpeech(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        String cleaned = INVISIBLE_CTRL_RE.matcher(rawText).replaceAll("");
        String withoutUrls = URL_RE.matcher(cleaned).replaceAll(" ");
        String candidate = withoutUrls.trim().isEmpty() ? cleaned : withoutUrls;
        candidate = PARAGRAPH_BREAK_RE.matcher(candidate).replaceAll(". ");
        candidate = LINE_BREAK_RE.matcher(candidate).replaceAll(" ");
        candidate = MULTI_SPACE_RE.matcher(candidate).replaceAll(" ").trim();
        return candidate;
    }

    /**
     * Splits sanitized speech text into chunks strictly within {@code maxChunkChars}, preferring
     * sentence endings, then clause/word boundaries, and never splitting UTF-16 surrogate pairs.
     */
    public static List<String> prepareSpeechChunks(String rawText, int maxChunkChars) {
        String clean = sanitizeForSpeech(rawText);
        if (clean.isEmpty()) return Collections.emptyList();
        int limit = Math.max(64, maxChunkChars);
        if (clean.length() <= limit) {
            return Collections.singletonList(clean);
        }

        List<String> chunks = new ArrayList<>();
        int start = 0;
        int len = clean.length();
        while (start < len) {
            while (start < len && Character.isWhitespace(clean.charAt(start))) {
                start++;
            }
            if (start >= len) break;
            int remaining = len - start;
            if (remaining <= limit) {
                String tail = clean.substring(start).trim();
                if (!tail.isEmpty()) chunks.add(tail);
                break;
            }
            int end = findBestSplitIndex(clean, start, start + limit);
            if (end <= start) {
                end = start + limit;
                if (end < len
                        && Character.isLowSurrogate(clean.charAt(end))
                        && Character.isHighSurrogate(clean.charAt(end - 1))) {
                    end--;
                }
            }
            String piece = clean.substring(start, end).trim();
            if (!piece.isEmpty()) chunks.add(piece);
            start = end;
        }
        return chunks;
    }

    private static int findBestSplitIndex(String text, int start, int hardEnd) {
        int minSentencePos = start + Math.max(1, (hardEnd - start) / 4);
        // 1. Prefer sentence boundary
        for (int i = hardEnd - 1; i >= minSentencePos; i--) {
            char c = text.charAt(i);
            if (isSentenceTerminator(c) && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1)) || isCjkPunctuation(c))) {
                return i + 1;
            }
        }
        // 2. Clause boundary
        for (int i = hardEnd - 1; i >= minSentencePos; i--) {
            char c = text.charAt(i);
            if (c == ',' || c == ';' || c == ':' || c == '\uFF0C' || c == '\u3001' || c == '\u060C') {
                return i + 1;
            }
        }
        // 3. Whitespace boundary
        for (int i = hardEnd - 1; i > start; i--) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        // 4. Hard split (surrogate-safe)
        int end = hardEnd;
        if (end < text.length()
                && Character.isLowSurrogate(text.charAt(end))
                && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    private static boolean isSentenceTerminator(char c) {
        return c == '.' || c == '!' || c == '?' || c == '\u3002' || c == '\uFF01' || c == '\uFF1F' || c == '\u061F';
    }

    private static boolean isCjkPunctuation(char c) {
        return c == '\u3002' || c == '\uFF01' || c == '\uFF1F';
    }

    /**
     * Builds an ordered, deduplicated list of {@link Locale} candidates for TTS voice selection.
     */
    public static List<Locale> resolveLocaleCandidates(
            String explicitLang,
            String scriptLang,
            String detectedLang,
            Locale appLocale,
            Locale systemLocale) {
        List<Locale> out = new ArrayList<>(6);
        Set<String> seenTags = new LinkedHashSet<>();
        addLangCandidate(out, seenTags, explicitLang);
        addLangCandidate(out, seenTags, scriptLang);
        addLangCandidate(out, seenTags, detectedLang);
        addLocaleCandidate(out, seenTags, appLocale);
        addLocaleCandidate(out, seenTags, systemLocale);
        addLocaleCandidate(out, seenTags, Locale.US);
        return out;
    }

    private static void addLangCandidate(List<Locale> out, Set<String> seenTags, String rawLang) {
        if (rawLang == null || rawLang.trim().isEmpty()) return;
        String base = BubbleLangDetector.toBaseLangCode(rawLang);
        if (base.isEmpty() || "und".equals(base)) return;
        String clean = rawLang.trim().replace('_', '-');
        if ("zh".equals(base)) {
            addLocaleCandidate(out, seenTags, Locale.SIMPLIFIED_CHINESE);
        }
        Locale exact = Locale.forLanguageTag(clean);
        if (exact != null && !exact.getLanguage().isEmpty() && !"und".equalsIgnoreCase(exact.getLanguage())) {
            addLocaleCandidate(out, seenTags, exact);
        }
        Locale baseLoc = Locale.forLanguageTag(base);
        if (baseLoc != null && !baseLoc.getLanguage().isEmpty()) {
            addLocaleCandidate(out, seenTags, baseLoc);
        }
    }

    private static void addLocaleCandidate(List<Locale> out, Set<String> seenTags, Locale loc) {
        if (loc == null) return;
        String tag = loc.toLanguageTag();
        if (tag == null || tag.isEmpty() || "und".equalsIgnoreCase(tag)) return;
        if (seenTags.add(tag.toLowerCase(Locale.US))) {
            out.add(loc);
        }
    }

    /**
     * Extracts the best speakable text and optional explicit language tag from a Telegram {@code MessageObject}.
     */
    public static SpeechPayload extractPayload(int account, long dialogId, int msgId, Object rawMsgObj, String fallbackText) {
        String text = null;
        String explicitLang = null;
        if (rawMsgObj != null) {
            String[] outLang = new String[1];
            String translated = com.magiii.televipnext.features.translator.TranslatorHooks
                    .resolveDisplayedTranslation(account, dialogId, msgId, rawMsgObj, outLang);
            if (!TextUtils.isEmpty(translated)) {
                return new SpeechPayload(translated, outLang[0]);
            }
            Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
            if (owner != null) {
                String origLang = MappedReflect.getString(owner, "TLRPC$Message", "originalLanguage");
                if (origLang != null && !origLang.trim().isEmpty()) {
                    explicitLang = origLang.trim();
                }
            }
            text = MessageObject.extractText(rawMsgObj);
        }
        if (TextUtils.isEmpty(text)) {
            text = fallbackText;
        }
        return new SpeechPayload(text, explicitLang);
    }

    /**
     * Toggles TTS playback for the selected message: stops if this exact message is already speaking,
     * otherwise cancels any prior utterance and starts speaking this message on-device.
     */
    public static void toggleSpeakMessage(
            Activity activity, int account, long dialogId, int msgId, Object rawMsgObj, String fallbackText) {
        String key = makeMessageKey(account, dialogId, msgId);
        if (isSpeakingMessage(account, dialogId, msgId)) {
            stop();
            AndroidHelpers.showToast(activity, Translator.get(Keys.MsgMenuSpeakStoppedToast));
            return;
        }

        SpeechPayload payload = extractPayload(account, dialogId, msgId, rawMsgObj, fallbackText);
        int maxLen = DEFAULT_MAX_CHUNK_CHARS;
        try {
            int platformMax = TextToSpeech.getMaxSpeechInputLength();
            if (platformMax > 256) {
                maxLen = Math.min(DEFAULT_MAX_CHUNK_CHARS, platformMax - 128);
            }
        } catch (Throwable ignored) {}

        List<String> chunks = prepareSpeechChunks(payload.text, maxLen);
        if (chunks.isEmpty()) {
            AndroidHelpers.showToast(activity, Translator.get(Keys.MsgMenuSpeakNoTextToast));
            return;
        }

        Context appCtx = resolveAppContext(activity);
        if (appCtx == null) {
            AndroidHelpers.showToast(activity, Translator.get(Keys.MsgMenuSpeakUnavailableToast));
            return;
        }

        final int sessionId = SESSION_GEN.incrementAndGet();
        synchronized (LOCK) {
            cancelIdleShutdownLocked();
            activeSessionId = sessionId;
            activeMessageKey = key;
            state = PlaybackState.INITIALIZING;
        }

        final String scriptLang = BubbleLangDetector.detectUnambiguousScript(chunks.get(0));
        final String explicitLang = payload.explicitLang;
        final String detectKey = BubbleLangDetector.normalizeForDetectionKey(chunks.get(0));
        String cachedLang = OnDeviceLangDetector.peekCached(detectKey);

        boolean needsAsyncDetect = TextUtils.isEmpty(explicitLang)
                && TextUtils.isEmpty(scriptLang)
                && cachedLang == null
                && !detectKey.isEmpty();

        if (!needsAsyncDetect) {
            startSpeakingWithLanguage(appCtx, activity, sessionId, key, chunks, explicitLang, scriptLang, cachedLang);
            return;
        }

        final boolean[] dispatched = {false};
        Runnable launch = () -> {
            if (dispatched[0]) return;
            dispatched[0] = true;
            if (activeSessionId != sessionId) return;
            String resolved = OnDeviceLangDetector.peekCached(detectKey);
            startSpeakingWithLanguage(appCtx, activity, sessionId, key, chunks, explicitLang, scriptLang, resolved);
        };
        OnDeviceLangDetector.requestDetect(appCtx, detectKey, launch);
        MainThread.postDelayed(launch, LANG_DETECT_TIMEOUT_MS);
    }

    private static void startSpeakingWithLanguage(
            Context appCtx,
            Activity activity,
            int sessionId,
            String key,
            List<String> chunks,
            String explicitLang,
            String scriptLang,
            String detectedLang) {
        if (activeSessionId != sessionId) return;
        Locale appLocale = null;
        try {
            appLocale = Translator.getCurrentLocale();
        } catch (Throwable ignored) {}
        List<Locale> candidates = resolveLocaleCandidates(
                explicitLang, scriptLang, detectedLang, appLocale, Locale.getDefault());
        PendingSpeak req = new PendingSpeak(sessionId, key, chunks, candidates, activity);

        synchronized (LOCK) {
            if (activeSessionId != sessionId) return;
            pendingSpeak = req;
            if (ttsEngine != null && ttsReady) {
                speakLocked(appCtx, req);
                return;
            }
            if (ttsEngine == null) {
                initEngineLocked(appCtx);
            }
        }
    }

    private static void initEngineLocked(Context appCtx) {
        try {
            ttsReady = false;
            ttsEngine = new TextToSpeech(appCtx, status -> onEngineInitialized(appCtx, status));
        } catch (Throwable t) {
            Logger.e(t);
            ttsEngine = null;
            ttsReady = false;
            PendingSpeak failed = pendingSpeak;
            pendingSpeak = null;
            resetPlaybackStateLocked();
            notifyUnavailable(failed != null ? failed.activityRef.get() : null);
        }
    }

    private static void onEngineInitialized(Context appCtx, int status) {
        PendingSpeak toSpeak = null;
        Activity failAct = null;
        synchronized (LOCK) {
            if (status != TextToSpeech.SUCCESS || ttsEngine == null) {
                shutdownEngineLocked(appCtx);
                PendingSpeak failed = pendingSpeak;
                pendingSpeak = null;
                resetPlaybackStateLocked();
                failAct = failed != null ? failed.activityRef.get() : null;
            } else {
                ttsReady = true;
                configureEngineLocked(appCtx);
                if (pendingSpeak != null && pendingSpeak.sessionId == activeSessionId) {
                    toSpeak = pendingSpeak;
                    pendingSpeak = null;
                    speakLocked(appCtx, toSpeak);
                } else {
                    pendingSpeak = null;
                    scheduleIdleShutdownLocked(appCtx);
                }
            }
        }
        if (failAct != null || status != TextToSpeech.SUCCESS) {
            notifyUnavailable(failAct);
        }
    }

    private static void configureEngineLocked(Context appCtx) {
        if (ttsEngine == null) return;
        try {
            ttsEngine.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
        } catch (Throwable ignored) {}
        ttsEngine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                synchronized (LOCK) {
                    if (isActiveUtteranceLocked(utteranceId)) {
                        state = PlaybackState.SPEAKING;
                    }
                }
            }

            @Override
            public void onDone(String utteranceId) {
                handleUtteranceFinished(appCtx, utteranceId, false);
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onError(String utteranceId) {
                handleUtteranceFinished(appCtx, utteranceId, true);
            }

            @Override
            public void onError(String utteranceId, int errorCode) {
                handleUtteranceFinished(appCtx, utteranceId, true);
            }

            @Override
            public void onStop(String utteranceId, boolean interrupted) {
                handleUtteranceFinished(appCtx, utteranceId, true);
            }
        });
    }

    private static void handleUtteranceFinished(Context appCtx, String utteranceId, boolean forceEnd) {
        synchronized (LOCK) {
            if (!isActiveUtteranceLocked(utteranceId)) return;
            if (forceEnd || isFinalChunkUtterance(utteranceId)) {
                resetPlaybackStateLocked();
                abandonAudioFocusLocked(appCtx);
                scheduleIdleShutdownLocked(appCtx);
            }
        }
    }

    private static boolean isActiveUtteranceLocked(String utteranceId) {
        if (utteranceId == null) return false;
        String prefix = "tv_tts_" + activeSessionId + "_";
        return utteranceId.startsWith(prefix);
    }

    private static boolean isFinalChunkUtterance(String utteranceId) {
        return utteranceId != null && utteranceId.endsWith("_end");
    }

    private static void speakLocked(Context appCtx, PendingSpeak req) {
        if (ttsEngine == null || !ttsReady || req == null || req.chunks.isEmpty()) {
            resetPlaybackStateLocked();
            return;
        }
        cancelIdleShutdownLocked();
        applyBestLocaleLocked(req.localeCandidates);
        requestAudioFocusLocked(appCtx);
        state = PlaybackState.SPEAKING;

        Bundle params = new Bundle();
        params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);

        int n = req.chunks.size();
        boolean anyQueued = false;
        for (int i = 0; i < n; i++) {
            int mode = (i == 0) ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
            String uid = "tv_tts_" + req.sessionId + "_" + i + (i == n - 1 ? "_end" : "");
            int res = ttsEngine.speak(req.chunks.get(i), mode, params, uid);
            if (res == TextToSpeech.SUCCESS) {
                anyQueued = true;
            } else if (i == 0) {
                break;
            }
        }
        if (!anyQueued) {
            resetPlaybackStateLocked();
            abandonAudioFocusLocked(appCtx);
            scheduleIdleShutdownLocked(appCtx);
            notifyUnavailable(req.activityRef.get());
        }
    }

    private static void applyBestLocaleLocked(List<Locale> candidates) {
        if (ttsEngine == null || candidates == null) return;
        for (Locale loc : candidates) {
            try {
                int avail = ttsEngine.isLanguageAvailable(loc);
                if (avail == TextToSpeech.LANG_AVAILABLE
                        || avail == TextToSpeech.LANG_COUNTRY_AVAILABLE
                        || avail == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) {
                    int setRes = ttsEngine.setLanguage(loc);
                    if (setRes != TextToSpeech.LANG_MISSING_DATA && setRes != TextToSpeech.LANG_NOT_SUPPORTED) {
                        return;
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    public static void stop() {
        Context appCtx = resolveAppContext(null);
        synchronized (LOCK) {
            SESSION_GEN.incrementAndGet();
            pendingSpeak = null;
            resetPlaybackStateLocked();
            if (ttsEngine != null) {
                try {
                    ttsEngine.stop();
                } catch (Throwable ignored) {}
            }
            abandonAudioFocusLocked(appCtx);
            scheduleIdleShutdownLocked(appCtx);
        }
    }

    private static void resetPlaybackStateLocked() {
        state = PlaybackState.IDLE;
        activeMessageKey = null;
        activeSessionId = 0;
    }

    private static void requestAudioFocusLocked(Context appCtx) {
        if (appCtx == null) return;
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            abandonAudioFocusLocked(appCtx);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build();
                AudioFocusRequest afr = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .setWillPauseWhenDucked(false)
                        .build();
                activeAudioFocusRequest = afr;
                am.requestAudioFocus(afr);
            }
        } catch (Throwable ignored) {}
    }

    private static void abandonAudioFocusLocked(Context appCtx) {
        if (appCtx == null || activeAudioFocusRequest == null) return;
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                am.abandonAudioFocusRequest(activeAudioFocusRequest);
            }
        } catch (Throwable ignored) {
        } finally {
            activeAudioFocusRequest = null;
        }
    }

    private static void cancelIdleShutdownLocked() {
        if (scheduledIdleShutdown != null) {
            MainThread.removeCallbacks(scheduledIdleShutdown);
            scheduledIdleShutdown = null;
        }
    }

    private static void scheduleIdleShutdownLocked(Context appCtx) {
        cancelIdleShutdownLocked();
        if (ttsEngine == null) return;
        final int expectedGen = SESSION_GEN.get();
        Runnable task = () -> {
            synchronized (LOCK) {
                if (SESSION_GEN.get() != expectedGen || state != PlaybackState.IDLE) return;
                shutdownEngineLocked(appCtx);
            }
        };
        scheduledIdleShutdown = task;
        MainThread.postDelayed(task, IDLE_SHUTDOWN_DELAY_MS);
    }

    private static void shutdownEngineLocked(Context appCtx) {
        cancelIdleShutdownLocked();
        if (ttsEngine != null) {
            try {
                ttsEngine.stop();
                ttsEngine.shutdown();
            } catch (Throwable ignored) {}
            ttsEngine = null;
        }
        ttsReady = false;
        abandonAudioFocusLocked(appCtx);
    }

    private static Context resolveAppContext(Activity activity) {
        if (activity != null) {
            Context app = activity.getApplicationContext();
            if (app != null) return app;
        }
        try {
            Context host = HostApplicationContext.getApplicationContext();
            if (host != null) return host;
        } catch (Throwable ignored) {}
        Activity cur = Utils.getCurrentActivity();
        return cur != null ? cur.getApplicationContext() : null;
    }

    private static void notifyUnavailable(Activity activity) {
        Activity target = activity != null ? activity : Utils.getCurrentActivity();
        MainThread.post(() -> AndroidHelpers.showToast(
                target, Translator.get(Keys.MsgMenuSpeakUnavailableToast)));
    }
}
