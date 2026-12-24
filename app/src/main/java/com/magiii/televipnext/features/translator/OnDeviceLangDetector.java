package com.magiii.televipnext.features.translator;

import android.content.Context;
import android.icu.util.ULocale;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextClassifier;
import android.view.textclassifier.TextLanguage;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import com.magiii.televipnext.core.utils.ModuleStorage;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Asynchronous on-device neural language identification with bounded LRU caching and request
 * deduplication:
 * <ol>
 *     <li>Primary: Telegram's bundled offline MLKit {@code LanguageDetector#detectLanguage}
 *         (present on official Telegram and MLKit-enabled forks; works on all ROMs including
 *         de-Googled / AOSP builds).</li>
 *     <li>Fallback: Android API 29+ {@link TextClassifier#detectLanguage(TextLanguage.Request)}
 *         (built into Android OS; covers FOSS clients without MLKit such as Forkgram, Mercurygram,
 *         and MomoGram, plus MLKit errors or undetermined results).</li>
 * </ol>
 */
public final class OnDeviceLangDetector {

    private static final int MAX_CACHE_ENTRIES = 1024;
    private static final float MIN_TEXT_CLASSIFIER_CONFIDENCE = 0.5f;

    interface Callback {
        void onDetected(String langCode);
    }

    interface Backend {
        void detect(Context appCtx, String textKey, Callback callback);
    }

    private static final Map<String, String> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    private static final Object INFLIGHT_LOCK = new Object();
    private static final long WAITER_TTL_NS = 15_000_000_000L;
    private static final Map<String, WaiterBucket> INFLIGHT_WAITERS = new HashMap<>();

    private static final class WaiterBucket {
        final long createdAtNs;
        final List<Runnable> callbacks = new ArrayList<>(2);

        WaiterBucket(long createdAtNs) {
            this.createdAtNs = createdAtNs;
        }
    }

    private static void pruneStaleWaitersLocked(long nowNs) {
        if (INFLIGHT_WAITERS.size() < 8) return;
        INFLIGHT_WAITERS.values().removeIf(b -> (nowNs - b.createdAtNs) >= WAITER_TTL_NS);
    }

    private static volatile ExecutorService executor;
    private static volatile Backend backendOverride;
    private static volatile boolean dispatchDirectForTests = false;

    // Epoch-safe reflection cache for Telegram's LanguageDetector#detectLanguage
    private static final Object TG_METHOD_LOCK = new Object();
    private static volatile Object cachedMappingRef;
    private static volatile boolean tgMethodScanned = false;
    private static volatile Method cachedTgDetectMethod;

    private OnDeviceLangDetector() {}

    /**
     * Returns the cached ISO-639 base language code (or {@code "und"} when already checked with
     * no confident match), or {@code null} if {@code textKey} has not been detected yet.
     */
    public static String peekCached(String textKey) {
        if (textKey == null || textKey.isEmpty()) return null;
        return CACHE.get(textKey);
    }

    /**
     * Schedules background on-device language identification for {@code textKey} if not already
     * cached, deduplicating concurrent callers and invoking {@code onResolved} once cached.
     */
    public static void requestDetect(Context context, String textKey, Runnable onResolved) {
        if (textKey == null || textKey.isEmpty()) return;
        if (CACHE.containsKey(textKey)) {
            if (onResolved != null) {
                dispatchResolved(onResolved);
            }
            return;
        }

        final boolean shouldLaunch;
        synchronized (INFLIGHT_LOCK) {
            if (CACHE.containsKey(textKey)) {
                if (onResolved != null) {
                    dispatchResolved(onResolved);
                }
                return;
            }
            long nowNs = System.nanoTime();
            pruneStaleWaitersLocked(nowNs);
            WaiterBucket bucket = INFLIGHT_WAITERS.get(textKey);
            if (bucket != null && (nowNs - bucket.createdAtNs) < WAITER_TTL_NS) {
                if (onResolved != null && bucket.callbacks.size() < 16) {
                    bucket.callbacks.add(onResolved);
                }
                shouldLaunch = false;
            } else {
                bucket = new WaiterBucket(nowNs);
                if (onResolved != null) {
                    bucket.callbacks.add(onResolved);
                }
                INFLIGHT_WAITERS.put(textKey, bucket);
                shouldLaunch = true;
            }
        }
        if (!shouldLaunch) return;

        Context appCtx = context != null ? context.getApplicationContext() : null;
        if (appCtx == null) appCtx = context;
        final Context finalCtx = appCtx;

        Backend custom = backendOverride;
        if (custom != null) {
            try {
                custom.detect(finalCtx, textKey, lang -> complete(textKey, lang));
            } catch (Throwable ignored) {
                complete(textKey, "und");
            }
            return;
        }

        getExecutor().execute(() -> detectOnWorker(finalCtx, textKey));
    }

    static void complete(String textKey, String rawLang) {
        String base = BubbleLangDetector.toBaseLangCode(rawLang);
        String finalLang = (!base.isEmpty() && !"und".equals(base)) ? base : "und";
        WaiterBucket bucket;
        synchronized (INFLIGHT_LOCK) {
            CACHE.put(textKey, finalLang);
            bucket = INFLIGHT_WAITERS.remove(textKey);
        }
        if (bucket == null || bucket.callbacks.isEmpty()) return;
        List<Runnable> waiters = bucket.callbacks;
        if (dispatchDirectForTests) {
            for (int i = 0; i < waiters.size(); i++) {
                try {
                    waiters.get(i).run();
                } catch (Throwable ignored) {}
            }
            return;
        }
        MainThread.post(() -> {
            for (int i = 0; i < waiters.size(); i++) {
                try {
                    waiters.get(i).run();
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void dispatchResolved(Runnable onResolved) {
        if (dispatchDirectForTests) {
            try {
                onResolved.run();
            } catch (Throwable ignored) {}
        } else {
            MainThread.post(onResolved);
        }
    }

    private static void detectOnWorker(Context appCtx, String textKey) {
        if (tryTelegramMlKit(appCtx, textKey)) {
            return;
        }
        complete(textKey, detectWithAndroidTextClassifier(appCtx, textKey));
    }

    private static boolean tryTelegramMlKit(Context appCtx, String textKey) {
        Method detectMethod = resolveTelegramDetectMethod();
        if (detectMethod == null) return false;
        Class<?>[] pts = detectMethod.getParameterTypes();
        if ((pts.length != 3 && pts.length != 4)
                || pts[0] != String.class
                || !pts[1].isInterface()
                || !pts[2].isInterface()) {
            return false;
        }
        try {
            ClassLoader cl = detectMethod.getDeclaringClass().getClassLoader();
            AtomicBoolean handled = new AtomicBoolean(false);
            Object onSuccessProxy = Proxy.newProxyInstance(cl, new Class<?>[]{pts[1]}, (proxy, m, args) -> {
                if (m.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, m, args);
                }
                if (!handled.compareAndSet(false, true)) return null;
                String lang = (args != null && args.length > 0 && args[0] instanceof String)
                        ? (String) args[0] : null;
                String base = BubbleLangDetector.toBaseLangCode(lang);
                if (!base.isEmpty() && !"und".equals(base)) {
                    complete(textKey, base);
                } else {
                    getExecutor().execute(() ->
                            complete(textKey, detectWithAndroidTextClassifier(appCtx, textKey)));
                }
                return null;
            });
            Object onErrorProxy = Proxy.newProxyInstance(cl, new Class<?>[]{pts[2]}, (proxy, m, args) -> {
                if (m.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, m, args);
                }
                if (!handled.compareAndSet(false, true)) return null;
                getExecutor().execute(() ->
                        complete(textKey, detectWithAndroidTextClassifier(appCtx, textKey)));
                return null;
            });
            if (pts.length == 3) {
                detectMethod.invoke(null, textKey, onSuccessProxy, onErrorProxy);
            } else {
                detectMethod.invoke(null, textKey, onSuccessProxy, onErrorProxy, Boolean.FALSE);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object handleObjectMethod(Object proxy, Method m, Object[] args) {
        String name = m.getName();
        if ("toString".equals(name)) return "TvLangIdProxy";
        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
        if ("equals".equals(name)) return args != null && args.length == 1 && proxy == args[0];
        return null;
    }

    private static Method resolveTelegramDetectMethod() {
        Object curRef = ObfuscationManager.peekCurrent();
        if (curRef != cachedMappingRef || !tgMethodScanned) {
            synchronized (TG_METHOD_LOCK) {
                if (curRef != cachedMappingRef || !tgMethodScanned) {
                    cachedTgDetectMethod = findTelegramDetectMethod();
                    cachedMappingRef = curRef;
                    tgMethodScanned = true;
                }
            }
        }
        return cachedTgDetectMethod;
    }

    private static Method findTelegramDetectMethod() {
        Class<?> ldCls = ClassLoad.getClass(ClassNames.LANGUAGE_DETECTOR, Utils.classLoader, false);
        if (ldCls == null) return null;
        String mappedName = Obfuscate.getMethodName("LanguageDetector", "detectLanguage");
        Method best = null;
        for (Method m : ldCls.getDeclaredMethods()) {
            int mod = m.getModifiers();
            if (!Modifier.isStatic(mod) || m.getReturnType() != void.class) continue;
            Class<?>[] pts = m.getParameterTypes();
            if ((pts.length != 3 && pts.length != 4) || pts[0] != String.class) continue;
            if (pts.length == 4 && pts[3] != boolean.class) continue;
            if (!isSingleMethodInterface(pts[1], String.class)
                    || !isSingleMethodInterface(pts[2], Exception.class)) {
                continue;
            }
            String name = m.getName();
            boolean nameMatch = name.equals(mappedName) || "detectLanguage".equals(name);
            m.setAccessible(true);
            if (nameMatch && pts.length == 3) {
                return m;
            }
            if (best == null || (nameMatch && !best.getName().equals(mappedName))
                    || (nameMatch == best.getName().equals(mappedName)
                            && pts.length < best.getParameterCount())) {
                best = m;
            }
        }
        return best;
    }

    private static boolean isSingleMethodInterface(Class<?> cls, Class<?> expectedParam) {
        if (cls == null || !cls.isInterface()) return false;
        Method found = null;
        for (Method m : cls.getMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.isDefault()) continue;
            if (m.getDeclaringClass() == Object.class) continue;
            if (found != null) return false;
            found = m;
        }
        if (found == null) return false;
        Class<?>[] pts = found.getParameterTypes();
        return found.getReturnType() == void.class && pts.length == 1 && pts[0] == expectedParam;
    }

    private static String detectWithAndroidTextClassifier(Context appCtx, String textKey) {
        if (appCtx == null || textKey == null || textKey.isEmpty()) {
            return "und";
        }
        try {
            TextClassificationManager tcm = appCtx.getSystemService(TextClassificationManager.class);
            if (tcm == null) return "und";
            TextClassifier tc = tcm.getTextClassifier();
            if (tc == null) return "und";
            TextLanguage result = tc.detectLanguage(new TextLanguage.Request.Builder(textKey).build());
            if (result == null || result.getLocaleHypothesisCount() <= 0) {
                return "und";
            }
            ULocale top = result.getLocale(0);
            if (top == null) return "und";
            float score = result.getConfidenceScore(top);
            if (score < MIN_TEXT_CLASSIFIER_CONFIDENCE) {
                return "und";
            }
            String base = BubbleLangDetector.toBaseLangCode(top.getLanguage());
            return base.isEmpty() ? "und" : base;
        } catch (Throwable ignored) {
            return "und";
        }
    }

    private static ExecutorService getExecutor() {
        ExecutorService ex = executor;
        if (ex != null) return ex;
        synchronized (OnDeviceLangDetector.class) {
            if (executor == null) {
                executor = ModuleStorage.newTimeoutDaemonPool(1, 45L, "tv-langid-");
            }
            return executor;
        }
    }

    static void setTestBackend(Backend backend, boolean directDispatch) {
        backendOverride = backend;
        dispatchDirectForTests = directDispatch;
    }

    static void clearCacheForTests() {
        synchronized (INFLIGHT_LOCK) {
            CACHE.clear();
            INFLIGHT_WAITERS.clear();
        }
    }
}
