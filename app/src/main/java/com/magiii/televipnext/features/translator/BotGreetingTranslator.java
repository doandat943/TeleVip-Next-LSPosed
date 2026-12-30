package com.magiii.televipnext.features.translator;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java cache and eligibility helpers for Bot {@code /start} greeting translation
 * ({@code BotHelpCell#setText}). Keyed strictly by {@code (botUserId, textHash, targetLang)}.
 */
final class BotGreetingTranslator {

    private static final int MAX_CACHE_ENTRIES = 128;

    private final Map<String, String> cache = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });
    private final Set<String> inflight = ConcurrentHashMap.newKeySet();

    static String buildCacheKey(long botUserId, String text, String targetLang) {
        String safeText = text != null ? text : "";
        String lang = BubbleLangDetector.toBaseLangCode(targetLang);
        if (lang.isEmpty()) lang = targetLang != null ? targetLang.trim().toLowerCase() : "";
        return botUserId + ":" + safeText.length() + ":" + safeText.hashCode() + ":" + lang;
    }

    static boolean shouldSkipGreeting(
            TranslatorConfig.State state, String text, String cachedDetectedLang) {
        if (state == null || !state.translateBotGreeting) return true;
        if (TranslatorEngine.shouldSkipTranslation(text)) return true;
        if (cachedDetectedLang != null && !cachedDetectedLang.isEmpty()
                && !"und".equals(cachedDetectedLang)
                && BubbleLangDetector.isIgnoredLanguage(state, cachedDetectedLang)) {
            return true;
        }
        String scriptLang = BubbleLangDetector.detectUnambiguousScript(text);
        return !scriptLang.isEmpty() && BubbleLangDetector.isIgnoredLanguage(state, scriptLang);
    }

    String getCached(String key) {
        return key != null ? cache.get(key) : null;
    }

    boolean tryStartInflight(String key) {
        return key != null && inflight.add(key);
    }

    void finishSuccess(String key, String translated) {
        if (key == null) return;
        inflight.remove(key);
        if (translated != null && !translated.trim().isEmpty()) {
            cache.put(key, translated);
        }
    }

    void finishFailure(String key) {
        if (key != null) {
            inflight.remove(key);
        }
    }

    void clear() {
        cache.clear();
        inflight.clear();
    }
}
