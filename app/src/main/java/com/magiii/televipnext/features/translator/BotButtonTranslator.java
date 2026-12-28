package com.magiii.televipnext.features.translator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure domain model for translating bot inline keyboard button labels ({@code TL_replyInlineMarkup}):
 * <ul>
 *     <li>Deduplicates translatable button labels while skipping blank, numeric, and symbol/emoji-only labels.</li>
 *     <li>Aligns batch translation results 1:1 back to button slots with safe fallback to original labels.</li>
 *     <li>Tracks immutable original labels, active translated labels, and in-flight requests in a bounded LRU cache.</li>
 * </ul>
 */
public final class BotButtonTranslator {

    private BotButtonTranslator() {}

    static final class BatchPlan {
        final List<String> uniqueTexts;
        final int[] buttonToUniqueIdx;

        BatchPlan(List<String> uniqueTexts, int[] buttonToUniqueIdx) {
            this.uniqueTexts = Collections.unmodifiableList(uniqueTexts);
            this.buttonToUniqueIdx = buttonToUniqueIdx;
        }

        boolean hasTranslatable() {
            return !uniqueTexts.isEmpty();
        }
    }

    static boolean isTranslatableLabel(String label) {
        if (label == null) return false;
        int len = label.length();
        for (int i = 0; i < len; ) {
            int cp = label.codePointAt(i);
            if (Character.isLetter(cp)) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    static BatchPlan prepareBatch(List<String> originalLabels) {
        if (originalLabels == null || originalLabels.isEmpty()) {
            return new BatchPlan(Collections.emptyList(), new int[0]);
        }
        int n = originalLabels.size();
        int[] mapping = new int[n];
        LinkedHashMap<String, Integer> uniqueIndex = new LinkedHashMap<>();
        List<String> unique = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String label = originalLabels.get(i);
            if (!isTranslatableLabel(label)) {
                mapping[i] = -1;
                continue;
            }
            Integer existing = uniqueIndex.get(label);
            if (existing != null) {
                mapping[i] = existing;
            } else {
                int idx = unique.size();
                unique.add(label);
                uniqueIndex.put(label, idx);
                mapping[i] = idx;
            }
        }
        return new BatchPlan(unique, mapping);
    }

    static List<String> applyBatchResults(
            List<String> originalLabels,
            BatchPlan plan,
            List<String> translatedUnique) {
        if (originalLabels == null || originalLabels.isEmpty()) {
            return Collections.emptyList();
        }
        int n = originalLabels.size();
        List<String> out = new ArrayList<>(n);
        int[] mapping = plan != null ? plan.buttonToUniqueIdx : null;
        for (int i = 0; i < n; i++) {
            String orig = originalLabels.get(i);
            int uIdx = (mapping != null && i < mapping.length) ? mapping[i] : -1;
            if (uIdx >= 0 && translatedUnique != null && uIdx < translatedUnique.size()) {
                String tr = translatedUnique.get(uIdx);
                if (tr != null && !tr.trim().isEmpty()) {
                    out.add(tr);
                    continue;
                }
            }
            out.add(orig);
        }
        return out;
    }

    static final class StateCache {

        static final int DEFAULT_MAX_ENTRIES = 256;

        private static final class CacheEntry {
            final List<String> originalLabels;
            String targetLang;
            int configVersion;
            List<String> translatedLabels;
            boolean applied;
            String inflightToken;

            CacheEntry(List<String> originalLabels) {
                this.originalLabels = Collections.unmodifiableList(new ArrayList<>(originalLabels));
            }
        }

        private final int maxEntries;
        private final LinkedHashMap<String, CacheEntry> entries;

        StateCache() {
            this(DEFAULT_MAX_ENTRIES);
        }

        StateCache(int maxEntries) {
            this.maxEntries = Math.max(1, maxEntries);
            this.entries = new LinkedHashMap<String, CacheEntry>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
                    return size() > StateCache.this.maxEntries;
                }
            };
        }

        synchronized List<String> snapshotOriginalsIfAbsent(String key, List<String> currentLabels) {
            if (key == null || currentLabels == null) {
                return Collections.emptyList();
            }
            CacheEntry existing = entries.get(key);
            if (existing != null) {
                return existing.originalLabels;
            }
            CacheEntry created = new CacheEntry(currentLabels);
            entries.put(key, created);
            return created.originalLabels;
        }

        /**
         * Evicts a cached entry if Telegram replaced the message's inline keyboard via an in-place
         * bot edit (live labels match neither the original snapshot nor the last applied translation).
         */
        synchronized boolean resetIfServerEdited(String key, List<String> currentLabels) {
            if (key == null || currentLabels == null) return false;
            CacheEntry e = entries.get(key);
            if (e == null) return false;
            if (currentLabels.equals(e.originalLabels)) return false;
            if (e.translatedLabels != null && currentLabels.equals(e.translatedLabels)) return false;
            entries.remove(key);
            return true;
        }

        synchronized List<String> getMatchingTranslation(
                String key, String targetLang, int configVersion, int expectedCount) {
            if (key == null || targetLang == null) return null;
            CacheEntry e = entries.get(key);
            if (e == null || e.translatedLabels == null) return null;
            if (e.translatedLabels.size() != expectedCount) return null;
            if (e.configVersion != configVersion) return null;
            if (!targetLang.equalsIgnoreCase(e.targetLang)) return null;
            return e.translatedLabels;
        }

        synchronized void markApplied(String key, boolean applied) {
            if (key == null) return;
            CacheEntry e = entries.get(key);
            if (e != null) {
                e.applied = applied;
            }
        }

        synchronized List<String> getOriginalsIfApplied(String key) {
            if (key == null) return null;
            CacheEntry e = entries.get(key);
            return (e != null && e.applied) ? e.originalLabels : null;
        }

        synchronized boolean tryStartInflight(String key, String targetLang, int configVersion) {
            if (key == null || targetLang == null) return false;
            CacheEntry e = entries.get(key);
            if (e == null) return false;
            String token = buildToken(targetLang, configVersion);
            if (token.equals(e.inflightToken)) {
                return false;
            }
            e.inflightToken = token;
            return true;
        }

        synchronized void finishInflightSuccess(
                String key, String targetLang, int configVersion, List<String> translatedLabels) {
            if (key == null || targetLang == null) return;
            CacheEntry e = entries.get(key);
            if (e == null) return;
            String token = buildToken(targetLang, configVersion);
            if (token.equals(e.inflightToken)) {
                e.inflightToken = null;
            }
            if (translatedLabels != null && translatedLabels.size() == e.originalLabels.size()) {
                e.targetLang = targetLang;
                e.configVersion = configVersion;
                e.translatedLabels = Collections.unmodifiableList(new ArrayList<>(translatedLabels));
            }
        }

        synchronized void finishInflightFailure(String key, String targetLang, int configVersion) {
            if (key == null || targetLang == null) return;
            CacheEntry e = entries.get(key);
            if (e == null) return;
            String token = buildToken(targetLang, configVersion);
            if (token.equals(e.inflightToken)) {
                e.inflightToken = null;
            }
        }

        synchronized boolean isInflight(String key) {
            if (key == null) return false;
            CacheEntry e = entries.get(key);
            return e != null && e.inflightToken != null;
        }

        synchronized boolean hasAnyApplied() {
            for (CacheEntry e : entries.values()) {
                if (e.applied) return true;
            }
            return false;
        }

        synchronized int size() {
            return entries.size();
        }

        synchronized void clear() {
            entries.clear();
        }

        private static String buildToken(String targetLang, int configVersion) {
            return targetLang.toLowerCase(java.util.Locale.US) + "#" + configVersion;
        }
    }
}
