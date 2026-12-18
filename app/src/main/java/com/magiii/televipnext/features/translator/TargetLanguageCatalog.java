package com.magiii.televipnext.features.translator;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Dynamic ICU-backed language catalog for Translation and AI output target languages.
 * Derives available languages, endonyms, English prompt names, and UI-locale names directly
 * from {@link Locale#getISOLanguages()} and {@link Locale#forLanguageTag(String)} instead of
 * maintaining hardcoded target-language tables.
 */
public final class TargetLanguageCatalog {

    public static final int DEFAULT_MAX_QUICK_CHIPS = 6;
    public static final int MAX_RECENT_LANGS = 6;

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern VALID_BCP47_TAG = Pattern.compile("^[a-zA-Z]{2,3}(?:-[a-zA-Z0-9]{2,8}){0,2}$");

    public static final class Entry {
        public final String code;
        public final String nativeName;
        public final String englishName;
        public final String uiName;

        final String foldedCode;
        final String foldedNative;
        final String foldedEnglish;
        final String foldedUi;

        Entry(String code, String nativeName, String englishName, String uiName) {
            this.code = code;
            this.nativeName = nativeName;
            this.englishName = englishName;
            this.uiName = uiName;
            this.foldedCode = foldForSearch(code);
            this.foldedNative = foldForSearch(nativeName);
            this.foldedEnglish = foldForSearch(englishName);
            this.foldedUi = foldForSearch(uiName);
        }

        public String formatSubtitle() {
            String upperCode = code.toUpperCase(Locale.US);
            if (!uiName.isEmpty() && !uiName.equalsIgnoreCase(nativeName)) {
                return uiName + " \u00B7 " + upperCode;
            }
            if (!englishName.isEmpty() && !englishName.equalsIgnoreCase(nativeName)) {
                return englishName + " \u00B7 " + upperCode;
            }
            return upperCode;
        }
    }

    private static final class CachedCatalog {
        final String uiLocaleKey;
        final List<Entry> entries;
        final Map<String, Entry> byLowerCode;

        CachedCatalog(String uiLocaleKey, List<Entry> entries, Map<String, Entry> byLowerCode) {
            this.uiLocaleKey = uiLocaleKey;
            this.entries = entries;
            this.byLowerCode = byLowerCode;
        }
    }

    private static volatile CachedCatalog cachedCatalog;

    private TargetLanguageCatalog() {}

    public static List<Entry> listAll(Locale uiLocale) {
        return getOrBuildCatalog(uiLocale).entries;
    }

    public static Entry findByCode(String rawCode, Locale uiLocale) {
        String canonical = canonicalizeCode(rawCode);
        if (canonical.isEmpty()) return null;
        CachedCatalog cat = getOrBuildCatalog(uiLocale);
        Entry hit = cat.byLowerCode.get(canonical.toLowerCase(Locale.ROOT));
        if (hit != null) return hit;
        return tryBuildEntry(canonical, normalizeUiLocale(uiLocale));
    }

    /**
     * Searches all ISO languages by code, native endonym, English name, and UI-locale name
     * (diacritic-insensitive, ranked by exact code -> prefix -> word boundary -> substring).
     * Also synthesizes a valid entry when the user types an explicit non-base BCP-47 tag
     * such as {@code pt-BR}, {@code en-GB}, {@code yue}, or {@code ceb}.
     */
    public static List<Entry> search(String rawQuery, Locale uiLocale) {
        Locale safeUi = normalizeUiLocale(uiLocale);
        CachedCatalog cat = getOrBuildCatalog(safeUi);
        String trimmed = rawQuery != null ? rawQuery.trim() : "";
        if (trimmed.isEmpty()) {
            return cat.entries;
        }

        String q = foldForSearch(trimmed);
        if (q.isEmpty()) {
            return cat.entries;
        }

        List<Entry> exact = new ArrayList<>();
        List<Entry> prefix = new ArrayList<>();
        List<Entry> word = new ArrayList<>();
        List<Entry> contains = new ArrayList<>();
        Set<String> matchedLowerCodes = new LinkedHashSet<>();

        for (Entry e : cat.entries) {
            int tier = matchTier(e, q);
            if (tier < 0) continue;
            matchedLowerCodes.add(e.foldedCode);
            if (tier == 0) {
                exact.add(e);
            } else if (tier == 1) {
                prefix.add(e);
            } else if (tier == 2) {
                word.add(e);
            } else {
                contains.add(e);
            }
        }

        String normalizedTagQuery = trimmed.replace('_', '-');
        if (VALID_BCP47_TAG.matcher(normalizedTagQuery).matches()) {
            String customCanonical = canonicalizeCode(normalizedTagQuery);
            String customLower = customCanonical.toLowerCase(Locale.ROOT);
            if (!customLower.isEmpty() && !matchedLowerCodes.contains(customLower)) {
                Entry custom = tryBuildEntry(customCanonical, safeUi);
                if (custom != null) {
                    exact.add(0, custom);
                }
            }
        }

        List<Entry> out = new ArrayList<>(exact.size() + prefix.size() + word.size() + contains.size());
        out.addAll(exact);
        out.addAll(prefix);
        out.addAll(word);
        out.addAll(contains);
        return out;
    }

    /**
     * Resolves a concise native display label for UI chips, summaries, and picker rows
     * (e.g. {@code "bg"} -> {@code "Български"}, {@code "pl"} -> {@code "Polski"}).
     */
    public static String getDisplayLabel(String rawCode, String autoLabel) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            return autoLabel;
        }
        String clean = rawCode.trim();
        if ("auto".equalsIgnoreCase(clean)) {
            return autoLabel;
        }
        Entry entry = findByCode(clean, Locale.ENGLISH);
        if (entry != null && !entry.nativeName.isEmpty()) {
            return entry.nativeName;
        }
        return clean.toUpperCase(Locale.US);
    }

    /**
     * Resolves an English language name suitable for AI prompts (e.g. {@code "vi"} ->
     * {@code "Vietnamese"}, {@code "zh"} -> {@code "Simplified Chinese (zh-CN)"},
     * {@code "bg"} -> {@code "Bulgarian"}, {@code "pl"} -> {@code "Polish"}).
     */
    public static String resolvePromptName(String rawCode) {
        String canonical = canonicalizeCode(rawCode);
        if (canonical.isEmpty()) return "";
        if ("zh-CN".equalsIgnoreCase(canonical)) {
            return "Simplified Chinese (zh-CN)";
        }
        if ("zh-TW".equalsIgnoreCase(canonical)) {
            return "Traditional Chinese (zh-TW)";
        }
        Locale loc = displayLocaleForCode(canonical);
        String name = loc.getDisplayName(Locale.ENGLISH);
        if (isRecognizedDisplayName(name, canonical, loc.getLanguage())) {
            return name;
        }
        return rawCode != null ? rawCode.trim() : canonical;
    }

    /**
     * Canonicalizes an ISO/BCP-47 target language tag (handles legacy JVM codes {@code iw/in/ji/mo},
     * Android {@code -r} region markers, underscores, and Simplified/Traditional Chinese variants).
     */
    public static String canonicalizeCode(String raw) {
        if (raw == null) return "";
        String clean = raw.trim();
        if (clean.isEmpty() || "auto".equalsIgnoreCase(clean)) return "";

        String normalized = clean.replace('_', '-').replaceAll("-r([A-Za-z]{2})(?=-|$)", "-$1");
        String lower = normalized.toLowerCase(Locale.ROOT);

        if ("zh".equals(lower) || "zh-cn".equals(lower) || "zh-hans".equals(lower)
                || "zh-sg".equals(lower) || "zh-hans-cn".equals(lower) || "zh-hans-sg".equals(lower)) {
            return "zh-CN";
        }
        if ("zh-tw".equals(lower) || "zh-hant".equals(lower) || "zh-hk".equals(lower)
                || "zh-mo".equals(lower) || "zh-hant-tw".equals(lower) || "zh-hant-hk".equals(lower)) {
            return "zh-TW";
        }

        String[] parts = normalized.split("-");
        if (parts.length == 0 || parts[0].isEmpty()) return "";

        String lang = parts[0].toLowerCase(Locale.ROOT);
        if ("iw".equals(lang)) {
            lang = "he";
        } else if ("in".equals(lang)) {
            lang = "id";
        } else if ("ji".equals(lang)) {
            lang = "yi";
        } else if ("mo".equals(lang)) {
            lang = "ro";
        }

        if (parts.length == 1) {
            return lang;
        }

        StringBuilder sb = new StringBuilder(lang);
        for (int i = 1; i < parts.length; i++) {
            String sub = parts[i].trim();
            if (sub.isEmpty()) continue;
            sb.append('-');
            if (sub.length() == 4) {
                sb.append(Character.toUpperCase(sub.charAt(0)))
                        .append(sub.substring(1).toLowerCase(Locale.ROOT));
            } else if (sub.length() == 2) {
                sb.append(sub.toUpperCase(Locale.ROOT));
            } else {
                sb.append(sub.toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

    /**
     * Builds a personalized, non-hardcoded quick-language rail ordered by active chat selection,
     * recent MRU choices, global override, active UI language, device locale, and English fallback.
     */
    public static List<String> resolveQuickLangCodes(
            List<String> recentLangs,
            String uiLang,
            String deviceLang,
            String globalOverride,
            String activeChatLang,
            int maxCount) {
        int limit = Math.max(1, maxCount);
        LinkedHashSet<String> seen = new LinkedHashSet<>();

        addCanonicalIfValid(seen, activeChatLang, limit);
        if (recentLangs != null) {
            for (String code : recentLangs) {
                addCanonicalIfValid(seen, code, limit);
            }
        }
        addCanonicalIfValid(seen, globalOverride, limit);
        addCanonicalIfValid(seen, uiLang, limit);
        addCanonicalIfValid(seen, deviceLang, limit);
        addCanonicalIfValid(seen, "en", limit);

        return new ArrayList<>(seen);
    }

    public static List<String> updateRecentList(List<String> existing, String newlyPicked, int maxEntries) {
        int limit = Math.max(1, maxEntries);
        LinkedHashSet<String> next = new LinkedHashSet<>();
        addCanonicalIfValid(next, newlyPicked, limit);
        if (existing != null) {
            for (String code : existing) {
                addCanonicalIfValid(next, code, limit);
            }
        }
        return new ArrayList<>(next);
    }

    public static Locale resolveUiLocale(String uiLangCode) {
        String canonical = canonicalizeCode(uiLangCode);
        if (!canonical.isEmpty()) {
            return displayLocaleForCode(canonical);
        }
        return Locale.getDefault();
    }

    private static void addCanonicalIfValid(Set<String> out, String raw, int limit) {
        if (out.size() >= limit) return;
        String canonical = canonicalizeCode(raw);
        if (!canonical.isEmpty()) {
            out.add(canonical);
        }
    }

    private static CachedCatalog getOrBuildCatalog(Locale uiLocale) {
        Locale safeUi = normalizeUiLocale(uiLocale);
        String key = safeUi.toLanguageTag();
        CachedCatalog cur = cachedCatalog;
        if (cur != null && key.equals(cur.uiLocaleKey)) {
            return cur;
        }
        CachedCatalog built = buildCatalog(key, safeUi);
        cachedCatalog = built;
        return built;
    }

    private static CachedCatalog buildCatalog(String key, Locale uiLocale) {
        Set<String> codes = new LinkedHashSet<>();
        for (String iso : Locale.getISOLanguages()) {
            if ("zh".equalsIgnoreCase(iso)) {
                codes.add("zh-CN");
                codes.add("zh-TW");
                continue;
            }
            String canonical = canonicalizeCode(iso);
            if (!canonical.isEmpty()) {
                codes.add(canonical);
            }
        }
        // Filipino is a 3-letter BCP-47 tag supported by Telegram and all translation providers.
        codes.add("fil");

        List<Entry> list = new ArrayList<>(codes.size());
        Map<String, Entry> map = new HashMap<>(codes.size() * 2);
        for (String code : codes) {
            Entry e = tryBuildEntry(code, uiLocale);
            if (e != null) {
                list.add(e);
                map.put(e.code.toLowerCase(Locale.ROOT), e);
            }
        }
        list.sort(Comparator.comparing((Entry e) -> e.englishName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(e -> e.code));
        return new CachedCatalog(key, Collections.unmodifiableList(list), Collections.unmodifiableMap(map));
    }

    private static Entry tryBuildEntry(String canonicalCode, Locale uiLocale) {
        if (canonicalCode == null || canonicalCode.isEmpty()) return null;
        Locale displayLoc = displayLocaleForCode(canonicalCode);
        String baseLang = displayLoc.getLanguage();
        if (baseLang == null || baseLang.isEmpty()) return null;

        String englishRaw = displayLoc.getDisplayName(Locale.ENGLISH);
        if (!isRecognizedDisplayName(englishRaw, canonicalCode, baseLang)) {
            return null;
        }
        String nativeRaw = displayLoc.getDisplayName(displayLoc);
        if (!isRecognizedDisplayName(nativeRaw, canonicalCode, baseLang)) {
            nativeRaw = englishRaw;
        }
        String uiRaw = displayLoc.getDisplayName(uiLocale);
        if (!isRecognizedDisplayName(uiRaw, canonicalCode, baseLang)) {
            uiRaw = englishRaw;
        }

        return new Entry(
                canonicalCode,
                titleCaseFirst(nativeRaw.trim(), displayLoc),
                titleCaseFirst(englishRaw.trim(), Locale.ENGLISH),
                titleCaseFirst(uiRaw.trim(), uiLocale));
    }

    private static Locale displayLocaleForCode(String canonicalCode) {
        if ("zh-CN".equalsIgnoreCase(canonicalCode)) {
            return Locale.forLanguageTag("zh-Hans");
        }
        if ("zh-TW".equalsIgnoreCase(canonicalCode)) {
            return Locale.forLanguageTag("zh-Hant");
        }
        return Locale.forLanguageTag(canonicalCode);
    }

    private static boolean isRecognizedDisplayName(String displayName, String canonicalCode, String baseLang) {
        if (displayName == null) return false;
        String trimmed = displayName.trim();
        if (trimmed.isEmpty() || "und".equalsIgnoreCase(trimmed)) return false;
        if (trimmed.equalsIgnoreCase(canonicalCode) || trimmed.equalsIgnoreCase(baseLang)) return false;
        return !trimmed.toLowerCase(Locale.ROOT).startsWith(baseLang.toLowerCase(Locale.ROOT) + " (");
    }

    private static Locale normalizeUiLocale(Locale uiLocale) {
        return uiLocale != null ? uiLocale : Locale.ENGLISH;
    }

    private static String titleCaseFirst(String text, Locale loc) {
        if (text == null || text.isEmpty()) return "";
        int firstCp = text.codePointAt(0);
        int charCount = Character.charCount(firstCp);
        String first = text.substring(0, charCount);
        String upper = first.toUpperCase(loc != null ? loc : Locale.ROOT);
        return upper + text.substring(charCount);
    }

    private static int matchTier(Entry e, String q) {
        if (e.foldedCode.equals(q)) return 0;
        if (e.foldedCode.startsWith(q)
                || e.foldedNative.startsWith(q)
                || e.foldedEnglish.startsWith(q)
                || e.foldedUi.startsWith(q)) {
            return 1;
        }
        if (hasWordPrefix(e.foldedNative, q)
                || hasWordPrefix(e.foldedEnglish, q)
                || hasWordPrefix(e.foldedUi, q)) {
            return 2;
        }
        if (e.foldedCode.contains(q)
                || e.foldedNative.contains(q)
                || e.foldedEnglish.contains(q)
                || e.foldedUi.contains(q)) {
            return 3;
        }
        return -1;
    }

    private static boolean hasWordPrefix(String haystack, String needle) {
        return haystack.contains(" " + needle)
                || haystack.contains("(" + needle)
                || haystack.contains("-" + needle);
    }

    public static String foldForSearch(String s) {
        if (s == null || s.isEmpty()) return "";
        String lower = s.toLowerCase(Locale.ROOT)
                .replace('\u0111', 'd')
                .replace('\u0131', 'i')
                .replace("\u00df", "ss");
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("").trim();
    }
}
