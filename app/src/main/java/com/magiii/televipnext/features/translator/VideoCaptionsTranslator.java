package com.magiii.televipnext.features.translator;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Translates Telegram's on-device TinyASR video caption segments ({@code VideoPlayerCaptions} /
 * {@code StoryCaptions$Segment}) in place right before each frame update, preserving original text
 * and karaoke word timings so disabling the feature or skipping same-language audio restores them cleanly.
 */
public final class VideoCaptionsTranslator {

    private static final int MAX_CACHE_ENTRIES = 600;
    private static final int MAX_BATCH_SIZE = 16;
    private static final int MAX_DETECT_SAMPLE_CHARS = 300;
    static final long FAILURE_COOLDOWN_MS = 15_000L;
    private static final int BILINGUAL_MAX_LINES = 4;

    private static final AtomicInteger CACHE_EPOCH = new AtomicInteger(1);
    private static final Map<String, String> TRANSLATION_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });
    private static final Set<String> INFLIGHT_KEYS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> FAILURE_COOLDOWN_UNTIL = new ConcurrentHashMap<>();

    // Main-thread only: ground-truth original segment text/words & TextView maxLines.
    private static final Map<Object, OriginalSegment> ORIGINAL_SEGMENTS = new WeakHashMap<>();
    private static final Map<Object, Integer> ORIGINAL_MAX_LINES = new WeakHashMap<>();

    private static volatile boolean initialized = false;
    private static volatile ExecutorService executor;

    private static volatile Class<?> vpcCls;
    private static volatile Field vpcSegmentsField;
    private static volatile Field vpcTextViewField;
    private static volatile Field vpcTickField;
    private static volatile Field tickRecvField;
    private static volatile Method vpcUpdateMethod;
    private static volatile Field segTextField;
    private static volatile Field segWordsField;

    static final class OriginalSegment {
        final CharSequence text;
        final int[] words;
        CharSequence appliedText;

        OriginalSegment(CharSequence text, int[] words) {
            this.text = text;
            this.words = words;
            this.appliedText = text;
        }
    }

    private VideoCaptionsTranslator() {}

    public static void init() {
        if (initialized) return;
        synchronized (VideoCaptionsTranslator.class) {
            if (initialized) return;
            initialized = true;
            try {
                ActiveChatTracker.ensureInitialized();
                if (!resolveReflectionTargets()) {
                    return;
                }
                Method hookTarget;
                boolean isTickRunnable = (tickRecvField != null && vpcUpdateMethod == null);
                if (isTickRunnable) {
                    Class<?> tickCls = ClassLoad.getClass(ClassNames.VIDEO_PLAYER_CAPTIONS_TICK, Utils.classLoader, false);
                    if (tickCls == null) return;
                    String runName = Obfuscate.getMethodName("VideoPlayerCaptions$1", "run");
                    hookTarget = ReflectHelper.findMethodExactIfExists(tickCls,
                            (runName != null && !runName.isEmpty()) ? runName : "run");
                } else {
                    hookTarget = vpcUpdateMethod;
                }
                if (hookTarget == null) return;
                HMethod.hookMethod(hookTarget, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!TranslatorConfig.getState().translateVideoCaptions
                                && ORIGINAL_SEGMENTS.isEmpty()
                                && ORIGINAL_MAX_LINES.isEmpty()) {
                            return;
                        }
                        if (param.thisObject == null) return;
                        Object vpc;
                        Object runnableObj = null;
                        if (isTickRunnable) {
                            Object recv = readFieldSafe(tickRecvField, param.thisObject);
                            if (recv == null || vpcCls == null || !vpcCls.isInstance(recv)) return;
                            if (vpcTickField != null && readFieldSafe(vpcTickField, recv) != param.thisObject) {
                                return;
                            }
                            vpc = recv;
                            runnableObj = param.thisObject;
                        } else {
                            if (vpcCls == null || !vpcCls.isInstance(param.thisObject)) return;
                            vpc = param.thisObject;
                        }
                        onBeforeUpdate(vpc, runnableObj);
                    }
                });
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void clearCache() {
        CACHE_EPOCH.incrementAndGet();
        TRANSLATION_CACHE.clear();
        FAILURE_COOLDOWN_UNTIL.clear();
        INFLIGHT_KEYS.clear();
    }

    private static boolean resolveReflectionTargets() {
        Class<?> resolvedVpc = ClassLoad.getClass(ClassNames.VIDEO_PLAYER_CAPTIONS, Utils.classLoader, false);
        Class<?> resolvedSeg = ClassLoad.getClass(ClassNames.STORY_CAPTIONS_SEGMENT, Utils.classLoader, false);
        if (resolvedVpc == null || resolvedSeg == null) return false;

        String segsName = Obfuscate.getFieldName("VideoPlayerCaptions", "segments");
        String tvName = Obfuscate.getFieldName("VideoPlayerCaptions", "textView");
        String segTextName = Obfuscate.getFieldName("StoryCaptions$Segment", "text");
        String segWordsName = Obfuscate.getFieldName("StoryCaptions$Segment", "words");

        Field fSegs = findField(resolvedVpc, segsName, "segments");
        Field fTv = findField(resolvedVpc, tvName, "textView");
        Field fSegText = findField(resolvedSeg, segTextName, "text");
        Field fSegWords = findField(resolvedSeg, segWordsName, "words");
        if (fSegs == null || fSegText == null || fSegWords == null) return false;

        String updName = Obfuscate.getMethodName("VideoPlayerCaptions", "update");
        Method mUpdate = (updName != null && !updName.isEmpty() && !"update".equals(updName))
                ? ReflectHelper.findMethodExactIfExists(resolvedVpc, updName)
                : ReflectHelper.findMethodExactIfExists(resolvedVpc, "update");

        Field fTick = null;
        Field fRecv = null;
        if (mUpdate == null) {
            Class<?> tickCls = ClassLoad.getClass(ClassNames.VIDEO_PLAYER_CAPTIONS_TICK, Utils.classLoader, false);
            if (tickCls == null) return false;
            fRecv = findField(tickCls, Obfuscate.getFieldName("VideoPlayerCaptions$1", "this$0"), "this$0");
            if (fRecv == null) return false;
            fTick = findField(resolvedVpc, Obfuscate.getFieldName("VideoPlayerCaptions", "tick"), "tick");
        }

        vpcCls = resolvedVpc;
        vpcSegmentsField = fSegs;
        vpcTextViewField = fTv;
        vpcTickField = fTick;
        tickRecvField = fRecv;
        vpcUpdateMethod = mUpdate;
        segTextField = fSegText;
        segWordsField = fSegWords;
        return true;
    }

    private static void onBeforeUpdate(Object vpc, Object runnableObj) {
        try {
            Object rawSegs = readFieldSafe(vpcSegmentsField, vpc);
            Object tvObj = vpcTextViewField != null ? readFieldSafe(vpcTextViewField, vpc) : null;
            if (!(rawSegs instanceof List)) {
                restoreTextViewMaxLines(tvObj);
                return;
            }
            @SuppressWarnings("unchecked")
            List<Object> segments = (List<Object>) rawSegs;
            State baseState = TranslatorConfig.getState();
            if (baseState == null || !baseState.translateVideoCaptions) {
                restoreSegments(segments);
                restoreTextViewMaxLines(tvObj);
                return;
            }

            int account = UserConfig.getSelectedAccount();
            if (account < 0) account = 0;
            long dialogId = ActiveChatTracker.getActiveAccount() == account
                    ? ActiveChatTracker.getActiveDialogId() : 0L;
            boolean protectedUi = HiddenChatsSession.hasActiveProtectedUi();
            State withChat = dialogId != 0L
                    ? ChatTranslatePrefs.applyToState(account, dialogId, baseState) : baseState;
            State effectiveState = TranslatorHooks.prepareDirectTextPrivacySafeState(
                    account, dialogId, dialogId != 0L, protectedUi, withChat);
            if (effectiveState == null) {
                restoreSegments(segments);
                restoreTextViewMaxLines(tvObj);
                return;
            }

            String targetLang = TranslatorEngine.resolveTargetLang(effectiveState, "");
            boolean localOnly = PrivacyContext.isLocalOnlyRequired(
                    account, dialogId, dialogId != 0L || protectedUi);
            int epoch = CACHE_EPOCH.get();
            long nowMs = System.currentTimeMillis();

            processSegments(segments, tvObj, effectiveState, targetLang, epoch, nowMs,
                    vpc, runnableObj, localOnly);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Pure-JVM testable core pass: captures ground-truth originals, applies cached translations
     * (clearing karaoke word offsets when replaced), adjusts TextView {@code maxLines} for
     * bilingual display, and optionally dispatches an async batch for missing segments.
     */
    static List<String> applyCachedAndCollectMissing(
            List<Object> segments,
            Object tvObj,
            State effectiveState,
            String targetLang,
            int epoch,
            long nowMs,
            Field fText,
            Field fWords,
            boolean markInflight) {
        if (segments == null || segments.isEmpty() || effectiveState == null) {
            return Collections.emptyList();
        }
        List<String> missing = new ArrayList<>();
        Set<String> seenMissing = new LinkedHashSet<>();
        boolean anyBilingual = false;

        for (Object seg : segments) {
            if (seg == null) continue;
            CharSequence curText = (CharSequence) readFieldSafe(fText, seg);
            int[] curWords = (int[]) readFieldSafe(fWords, seg);
            OriginalSegment orig = ORIGINAL_SEGMENTS.get(seg);
            if (orig == null || (curText != null
                    && !charSeqEquals(curText, orig.appliedText)
                    && !charSeqEquals(curText, orig.text))) {
                orig = new OriginalSegment(curText, curWords);
                ORIGINAL_SEGMENTS.put(seg, orig);
            }
            if (orig.text == null) continue;
            String origStr = orig.text.toString();
            if (TranslatorEngine.shouldSkipTranslation(origStr)) continue;

            String key = buildCacheKey(targetLang, epoch, origStr);
            String cached = TRANSLATION_CACHE.get(key);
            if (cached != null) {
                if (cached.equals(origStr)) {
                    applySegmentValues(seg, orig, orig.text, orig.words, curText, curWords, fText, fWords);
                } else {
                    String display = formatCaptionDisplay(origStr, cached, effectiveState.bilingualMode);
                    if (effectiveState.bilingualMode && !display.equals(origStr) && display.indexOf('\n') >= 0) {
                        anyBilingual = true;
                    }
                    applySegmentValues(seg, orig, display, null, curText, curWords, fText, fWords);
                }
                continue;
            }

            if (markInflight
                    && seenMissing.size() < MAX_BATCH_SIZE
                    && !isCoolingDown(key, nowMs)
                    && !INFLIGHT_KEYS.contains(key)
                    && seenMissing.add(origStr)) {
                missing.add(origStr);
            }
        }

        if (anyBilingual) {
            bumpTextViewMaxLines(tvObj, BILINGUAL_MAX_LINES);
        } else {
            restoreTextViewMaxLines(tvObj);
        }
        return missing;
    }

    private static void processSegments(
            List<Object> segments,
            Object tvObj,
            State effectiveState,
            String targetLang,
            int epoch,
            long nowMs,
            Object vpc,
            Object runnableObj,
            boolean localOnly) {
        List<String> missing = applyCachedAndCollectMissing(
                segments, tvObj, effectiveState, targetLang, epoch, nowMs,
                segTextField, segWordsField, true);
        if (missing.isEmpty()) return;

        String sample = buildDetectionSample(missing);
        String scriptLang = BubbleLangDetector.detectUnambiguousScript(sample);
        String detectKey = BubbleLangDetector.normalizeForDetectionKey(sample);
        String cachedLang = !detectKey.isEmpty() ? OnDeviceLangDetector.peekCached(detectKey) : null;
        String effectiveDetected = (cachedLang != null && !cachedLang.isEmpty() && !"und".equals(cachedLang))
                ? cachedLang : scriptLang;

        if (shouldSkipBatchByLanguage(effectiveDetected, targetLang, effectiveState)) {
            for (String origStr : missing) {
                TRANSLATION_CACHE.put(buildCacheKey(targetLang, epoch, origStr), origStr);
            }
            return;
        }

        final WeakReference<Object> vpcRef = new WeakReference<>(vpc);
        final WeakReference<Object> runnableRef = runnableObj != null ? new WeakReference<>(runnableObj) : null;
        final WeakReference<Object> tvRef = tvObj != null ? new WeakReference<>(tvObj) : null;

        if (effectiveDetected.isEmpty() && cachedLang == null && !detectKey.isEmpty()) {
            Context appCtx = HostApplicationContext.getApplicationContext();
            if (appCtx != null) {
                OnDeviceLangDetector.requestDetect(appCtx, detectKey,
                        () -> retriggerUpdate(vpcRef, runnableRef, tvRef));
                return;
            }
        }

        final List<String> batchKeys = new ArrayList<>(missing.size());
        for (String origStr : missing) {
            String key = buildCacheKey(targetLang, epoch, origStr);
            batchKeys.add(key);
            INFLIGHT_KEYS.add(key);
        }

        final State snap = effectiveState.copy();
        getExecutor().execute(() -> {
            try {
                TranslationResponse res = TranslatorEngine.translateBatch(
                        snap, missing, targetLang, true, null, localOnly);
                if (epoch == CACHE_EPOCH.get()) {
                    for (int i = 0; i < missing.size(); i++) {
                        String origStr = missing.get(i);
                        String tr = (i < res.texts.size() && res.texts.get(i) != null)
                                ? res.texts.get(i).trim() : "";
                        TRANSLATION_CACHE.put(batchKeys.get(i), tr.isEmpty() ? origStr : tr);
                    }
                    MainThread.post(() -> retriggerUpdate(vpcRef, runnableRef, tvRef));
                }
            } catch (Throwable err) {
                long until = System.currentTimeMillis() + FAILURE_COOLDOWN_MS;
                for (String key : batchKeys) {
                    FAILURE_COOLDOWN_UNTIL.put(key, until);
                }
                Logger.w("VideoCaptionsTranslator: batch failed: " + err.getMessage());
            } finally {
                for (String key : batchKeys) {
                    INFLIGHT_KEYS.remove(key);
                }
            }
        });
    }

    private static void retriggerUpdate(
            WeakReference<Object> vpcRef,
            WeakReference<Object> runnableRef,
            WeakReference<Object> tvRef) {
        try {
            Object tv = tvRef != null ? tvRef.get() : null;
            if (tv instanceof View && !((View) tv).isAttachedToWindow()) {
                return;
            }
            if (runnableRef != null) {
                Object r = runnableRef.get();
                if (r instanceof Runnable) {
                    ((Runnable) r).run();
                    return;
                }
            }
            Object vpc = vpcRef != null ? vpcRef.get() : null;
            Method upd = vpcUpdateMethod;
            if (vpc != null && upd != null) {
                upd.invoke(vpc);
            }
        } catch (Throwable ignored) {}
    }

    static void restoreSegments(List<Object> segments, Field fText, Field fWords) {
        if (segments == null || fText == null || fWords == null) return;
        for (Object seg : segments) {
            if (seg == null) continue;
            OriginalSegment orig = ORIGINAL_SEGMENTS.remove(seg);
            if (orig == null) continue;
            try {
                fText.set(seg, orig.text);
                fWords.set(seg, orig.words);
            } catch (Throwable ignored) {}
        }
    }

    private static void restoreSegments(List<Object> segments) {
        restoreSegments(segments, segTextField, segWordsField);
    }

    private static void applySegmentValues(
            Object seg,
            OriginalSegment orig,
            CharSequence nextText,
            int[] nextWords,
            CharSequence curText,
            int[] curWords,
            Field fText,
            Field fWords) {
        try {
            if (!charSeqEquals(curText, nextText)) {
                fText.set(seg, nextText);
            }
            if (curWords != nextWords) {
                fWords.set(seg, nextWords);
            }
            orig.appliedText = nextText;
        } catch (Throwable ignored) {}
    }

    private static void bumpTextViewMaxLines(Object tvObj, int targetLines) {
        if (!(tvObj instanceof TextView)) return;
        try {
            TextView tv = (TextView) tvObj;
            if (!ORIGINAL_MAX_LINES.containsKey(tv)) {
                ORIGINAL_MAX_LINES.put(tv, tv.getMaxLines());
            }
            if (tv.getMaxLines() < targetLines) {
                tv.setMaxLines(targetLines);
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreTextViewMaxLines(Object tvObj) {
        if (!(tvObj instanceof TextView)) return;
        try {
            Integer orig = ORIGINAL_MAX_LINES.remove(tvObj);
            if (orig != null) {
                ((TextView) tvObj).setMaxLines(orig);
            }
        } catch (Throwable ignored) {}
    }

    static String formatCaptionDisplay(String origText, String translatedText, boolean bilingual) {
        String orig = origText != null ? origText.trim() : "";
        String tr = translatedText != null ? translatedText.trim() : "";
        if (tr.isEmpty() || orig.equalsIgnoreCase(tr)) return orig;
        if (!bilingual || orig.isEmpty()) {
            return tr;
        }
        return orig + "\n" + tr;
    }

    static boolean shouldSkipBatchByLanguage(String detectedLang, String targetLang, State state) {
        String detectedBase = BubbleLangDetector.toBaseLangCode(detectedLang);
        if (detectedBase.isEmpty() || "und".equals(detectedBase) || "auto".equals(detectedBase)) {
            return false;
        }
        String targetBase = BubbleLangDetector.toBaseLangCode(targetLang);
        if (!targetBase.isEmpty() && detectedBase.equals(targetBase)) {
            return true;
        }
        return TranslatorConfig.isLanguageIgnored(state, detectedBase);
    }

    static String buildDetectionSample(List<String> texts) {
        if (texts == null || texts.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String t : texts) {
            if (t == null) continue;
            String trimmed = t.trim();
            if (trimmed.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(trimmed);
            if (sb.length() >= MAX_DETECT_SAMPLE_CHARS) {
                return sb.substring(0, MAX_DETECT_SAMPLE_CHARS);
            }
        }
        return sb.toString();
    }

    static String buildCacheKey(String targetLang, int epoch, String origText) {
        return BubbleLangDetector.toBaseLangCode(targetLang) + "|" + epoch + "|" + origText;
    }

    static boolean isCoolingDown(String key, long nowMs) {
        Long until = FAILURE_COOLDOWN_UNTIL.get(key);
        if (until == null) return false;
        if (nowMs >= until) {
            FAILURE_COOLDOWN_UNTIL.remove(key, until);
            return false;
        }
        return true;
    }

    static void recordFailureCooldownForTests(String key, long untilMs) {
        FAILURE_COOLDOWN_UNTIL.put(key, untilMs);
    }

    static void putCachedTranslationForTests(String targetLang, int epoch, String origText, String translated) {
        TRANSLATION_CACHE.put(buildCacheKey(targetLang, epoch, origText), translated);
    }

    static void resetForTests() {
        CACHE_EPOCH.set(1);
        TRANSLATION_CACHE.clear();
        INFLIGHT_KEYS.clear();
        FAILURE_COOLDOWN_UNTIL.clear();
        ORIGINAL_SEGMENTS.clear();
        ORIGINAL_MAX_LINES.clear();
    }

    static boolean charSeqEquals(CharSequence a, CharSequence b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        int len = a.length();
        if (len != b.length()) return false;
        for (int i = 0; i < len; i++) {
            if (a.charAt(i) != b.charAt(i)) return false;
        }
        return true;
    }

    private static Field findField(Class<?> cls, String mappedName, String rawFallback) {
        if (cls == null) return null;
        if (mappedName != null && !mappedName.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(cls, mappedName);
            if (f != null) {
                f.setAccessible(true);
                return f;
            }
        }
        if (rawFallback != null && !rawFallback.equals(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, rawFallback);
            if (f != null) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static Object readFieldSafe(Field f, Object target) {
        if (f == null || target == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ExecutorService getExecutor() {
        ExecutorService ex = executor;
        if (ex != null) return ex;
        synchronized (VideoCaptionsTranslator.class) {
            if (executor == null) {
                executor = ModuleStorage.newTimeoutDaemonPool(1, 45L, "tv-cap-tr-");
            }
            return executor;
        }
    }
}
