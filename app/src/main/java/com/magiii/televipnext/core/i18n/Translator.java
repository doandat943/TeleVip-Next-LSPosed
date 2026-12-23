package com.magiii.televipnext.core.i18n;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.JsonAssetReader;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IllegalFormatException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class Translator {

    public static final String LANG_AUTO = "auto";
    public static final String[] SUPPORTED_LANGS = {
            LANG_AUTO, "en",
            "ar", "az", "bg", "bn", "cs", "de", "el", "es",
            "fa", "fi", "fil", "fr", "he", "hi", "hu", "id",
            "it", "ja", "kk", "ko", "ml", "ms", "my", "nl",
            "pl", "pt", "ro", "ru", "sk", "sr", "sv", "sw",
            "ta", "te", "th", "tr", "uk", "ur", "uz", "vi",
            "zh"
    };

    private static final Set<String> SUPPORTED_LANG_SET =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(SUPPORTED_LANGS)));
    private static final long AUTO_LOCALE_TTL_NS = 2_000_000_000L;

    private static final Map<String, JSONObject> langMap = new ConcurrentHashMap<>();

    private static LocaleController localeController;
    private static volatile String cachedOverrideLang = null;
    private static volatile boolean overrideLoaded = false;
    private static volatile Locale cachedAutoLocale = null;
    private static volatile String cachedAutoLangCode = null;
    private static volatile Locale lastDefaultLocale = null;
    private static volatile long autoLocaleCheckedNs = 0L;

    public static void init() {
        try {
            localeController = new LocaleController();
            getOrLoadLanguage("en");
            String active = getCurrentLangCode();
            if (!"en".equals(active)) {
                getOrLoadLanguage(active);
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private static JSONObject getOrLoadLanguage(String langCode) {
        if (langCode == null || langCode.isEmpty() || LANG_AUTO.equals(langCode)) {
            return null;
        }
        JSONObject existing = langMap.get(langCode);
        if (existing != null) return existing;

        JSONObject loaded = JsonAssetReader.readObject("assets/lang/" + langCode + ".json");
        if (loaded != null) {
            JSONObject prev = langMap.putIfAbsent(langCode, loaded);
            return prev != null ? prev : loaded;
        }
        return null;
    }

    static String normalizeLangCode(String langCode) {
        if (langCode != null) {
            String lower = langCode.toLowerCase(Locale.ROOT);
            if ("in".equals(lower)) {
                lower = "id";
            } else if ("iw".equals(lower)) {
                lower = "he";
            } else if ("tl".equals(lower)) {
                lower = "fil";
            }
            if (SUPPORTED_LANG_SET.contains(lower)) {
                return lower;
            }
        }
        return LANG_AUTO;
    }

    public static String getSelectedLanguage() {
        if (!overrideLoaded && ConfigPreferences.isInitialized()) {
            cachedOverrideLang = normalizeLangCode(ConfigPreferences.getString(Keys.Language));
            overrideLoaded = true;
        }
        return cachedOverrideLang != null ? cachedOverrideLang : LANG_AUTO;
    }

    private static void invalidateAutoLocaleCache() {
        cachedAutoLocale = null;
        cachedAutoLangCode = null;
        lastDefaultLocale = null;
        autoLocaleCheckedNs = 0L;
    }

    public static void setSelectedLanguage(String langCode) {
        String normalized = normalizeLangCode(langCode);
        cachedOverrideLang = normalized;
        overrideLoaded = true;
        invalidateAutoLocaleCache();
        ConfigPreferences.putString(Keys.Language, normalized);
    }

    public static void reloadFromPrefs() {
        overrideLoaded = false;
        cachedOverrideLang = null;
        invalidateAutoLocaleCache();
        getSelectedLanguage();
    }

    public static String getLanguageDisplayName(String langCode) {
        String normalized = normalizeLangCode(langCode);
        switch (normalized) {
            case "en":
                return "English";
            case "ar":
                return "\u0627\u0644\u0639\u0631\u0628\u064a\u0629";
            case "az":
                return "Az\u0259rbaycan";
            case "bg":
                return "\u0411\u044a\u043b\u0433\u0430\u0440\u0441\u043a\u0438";
            case "bn":
                return "\u09ac\u09be\u0982\u09b2\u09be";
            case "cs":
                return "\u010ce\u0161tina";
            case "de":
                return "Deutsch";
            case "el":
                return "\u0395\u03bb\u03bb\u03b7\u03bd\u03b9\u03ba\u03ac";
            case "es":
                return "Espa\u00f1ol";
            case "fa":
                return "\u0641\u0627\u0631\u0633\u06cc";
            case "fi":
                return "Suomi";
            case "fil":
                return "Filipino";
            case "fr":
                return "Fran\u00e7ais";
            case "he":
                return "\u05e2\u05d1\u05e8\u05d9\u05ea";
            case "hi":
                return "\u0939\u093f\u0928\u094d\u0926\u0940";
            case "hu":
                return "Magyar";
            case "id":
                return "Bahasa Indonesia";
            case "it":
                return "Italiano";
            case "ja":
                return "\u65e5\u672c\u8a9e";
            case "kk":
                return "\u049a\u0430\u0437\u0430\u049b\u0448\u0430";
            case "ko":
                return "\ud55c\uad6d\uc5b4";
            case "ml":
                return "\u0d2e\u0d32\u0d2f\u0d3e\u0d33\u0d02";
            case "ms":
                return "Bahasa Melayu";
            case "my":
                return "\u1019\u103c\u1014\u103a\u1019\u102c";
            case "nl":
                return "Nederlands";
            case "pl":
                return "Polski";
            case "pt":
                return "Portugu\u00eas";
            case "ro":
                return "Rom\u00e2n\u0103";
            case "ru":
                return "\u0420\u0443\u0441\u0441\u043a\u0438\u0439";
            case "sk":
                return "Sloven\u010dina";
            case "sr":
                return "\u0421\u0440\u043f\u0441\u043a\u0438";
            case "sv":
                return "Svenska";
            case "sw":
                return "Kiswahili";
            case "ta":
                return "\u0ba4\u0bae\u0bbf\u0bb4\u0bcd";
            case "te":
                return "\u0c24\u0c46\u0c32\u0c41\u0c17\u0c41";
            case "th":
                return "\u0e44\u0e17\u0e22";
            case "tr":
                return "T\u00fcrk\u00e7e";
            case "uk":
                return "\u0423\u043a\u0440\u0430\u0457\u043d\u0441\u044c\u043a\u0430";
            case "ur":
                return "\u0627\u0631\u062f\u0648";
            case "uz":
                return "O\u02bbzbekcha";
            case "vi":
                return "Ti\u1ebfng Vi\u1ec7t";
            case "zh":
                return "\u4e2d\u6587";
            default:
                return get(Keys.LanguageAuto);
        }
    }

    public static String getLanguagePickerLabel(String langCode) {
        String normalized = normalizeLangCode(langCode);
        if ("fa".equals(normalized)) {
            return isRtl()
                    ? "\u200F\u0641\u0627\u0631\u0633\u06cc \u2066(Persian)\u2069"
                    : "\u200E\u2067\u0641\u0627\u0631\u0633\u06cc\u2069 (Persian)";
        }
        return getLanguageDisplayName(normalized);
    }

    public static boolean isRtlLang(String lang) {
        if (lang == null) return false;
        String lower = lang.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int dash = lower.indexOf('-');
        String base = dash > 0 ? lower.substring(0, dash) : lower;
        return "fa".equals(base) || "ar".equals(base) || "he".equals(base) || "iw".equals(base) || "ur".equals(base);
    }

    public static boolean isRtl() {
        return isRtlLang(getCurrentLangCode());
    }

    public enum PluralCategory {
        ZERO, ONE, TWO, FEW, MANY, OTHER
    }

    private static Locale resolveAutoLocaleCached() {
        Locale def = Locale.getDefault();
        long now = System.nanoTime();
        Locale cached = cachedAutoLocale;
        if (cached != null
                && Objects.equals(def, lastDefaultLocale)
                && (now - autoLocaleCheckedNs) < AUTO_LOCALE_TTL_NS) {
            return cached;
        }
        Locale resolved = null;
        try {
            resolved = localeController != null ? localeController.getCurrentLocale() : null;
        } catch (Throwable ignored) {}
        if (resolved == null) {
            resolved = def;
        }
        String normalized = resolved != null ? normalizeLangCode(resolved.getLanguage()) : LANG_AUTO;
        String code = LANG_AUTO.equals(normalized) ? "en" : normalized;
        cachedAutoLocale = resolved;
        cachedAutoLangCode = code;
        lastDefaultLocale = def;
        autoLocaleCheckedNs = now;
        return resolved;
    }

    public static Locale getCurrentLocale() {
        String selected = getSelectedLanguage();
        if (!LANG_AUTO.equals(selected)) {
            return localeForCode(selected);
        }
        Locale locale = resolveAutoLocaleCached();
        return locale != null ? locale : Locale.getDefault();
    }

    static Locale localeForCode(String code) {
        if (code == null || code.isEmpty() || LANG_AUTO.equals(code)) {
            return Locale.getDefault();
        }
        if ("zh".equals(code)) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        return Locale.forLanguageTag(code);
    }

    public static String getCurrentLangCode() {
        String selected = getSelectedLanguage();
        if (!LANG_AUTO.equals(selected)) {
            return selected;
        }
        resolveAutoLocaleCached();
        String code = cachedAutoLangCode;
        return code != null ? code : "en";
    }

    public static String getOrDefault(String key, String defaultValue) {
        if (key == null) return defaultValue;
        try {
            String lang = getCurrentLangCode();
            JSONObject langJson = getOrLoadLanguage(lang);
            if (langJson != null && langJson.has(key)) {
                String val = langJson.optString(key, null);
                if (val != null) return val;
            }
            if (!"en".equals(lang)) {
                JSONObject enJson = getOrLoadLanguage("en");
                if (enJson != null && enJson.has(key)) {
                    String val = enJson.optString(key, null);
                    if (val != null) return val;
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
        return defaultValue;
    }

    public static String get(String key) {
        return getOrDefault(key, key);
    }

    public static String get(String key, Object... args) {
        String text = getOrDefault(key, key);
        if (args != null && args.length > 0 && text != null) {
            String selected = getSelectedLanguage();
            String activeLang;
            Locale activeLocale;
            if (!LANG_AUTO.equals(selected)) {
                activeLang = selected;
                activeLocale = localeForCode(selected);
            } else {
                activeLocale = resolveAutoLocaleCached();
                String code = cachedAutoLangCode;
                activeLang = code != null ? code : "en";
            }
            return formatWithLocale(activeLang, activeLocale, text, args);
        }
        return text;
    }

    static String formatWithLocale(String activeLang, Locale fmtLocale, String text, Object... args) {
        if (text == null || args == null || args.length == 0) {
            return text;
        }
        Locale safeLocale = fmtLocale != null ? fmtLocale : Locale.getDefault();
        Object[] safeArgs = isRtlLang(activeLang) ? isolateRtlArgs(args) : args;
        try {
            return String.format(safeLocale, text, safeArgs);
        } catch (IllegalFormatException e) {
            Logger.e(e);
            return text;
        }
    }

    public static PluralCategory resolvePluralCategory(String langCode, int count) {
        String lang = normalizeLangCode(langCode);
        int n = Math.abs(count);
        int mod10 = n % 10;
        int mod100 = n % 100;

        if ("ar".equals(lang)) {
            if (n == 0) return PluralCategory.ZERO;
            if (n == 1) return PluralCategory.ONE;
            if (n == 2) return PluralCategory.TWO;
            if (mod100 >= 3 && mod100 <= 10) return PluralCategory.FEW;
            if (mod100 >= 11 && mod100 <= 99) return PluralCategory.MANY;
            return PluralCategory.OTHER;
        }
        if ("ru".equals(lang) || "uk".equals(lang) || "sr".equals(lang)) {
            if (mod10 == 1 && mod100 != 11) return PluralCategory.ONE;
            if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return PluralCategory.FEW;
            if (mod10 == 0 || (mod10 >= 5 && mod10 <= 9) || (mod100 >= 11 && mod100 <= 14)) return PluralCategory.MANY;
            return PluralCategory.OTHER;
        }
        if ("pl".equals(lang)) {
            if (n == 1) return PluralCategory.ONE;
            if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return PluralCategory.FEW;
            if (mod10 <= 1 || mod10 >= 5 || (mod100 >= 12 && mod100 <= 14)) return PluralCategory.MANY;
            return PluralCategory.OTHER;
        }
        if ("cs".equals(lang) || "sk".equals(lang)) {
            if (n == 1) return PluralCategory.ONE;
            if (n >= 2 && n <= 4) return PluralCategory.FEW;
            return PluralCategory.OTHER;
        }
        if ("ro".equals(lang)) {
            if (n == 1) return PluralCategory.ONE;
            if (n == 0 || (mod100 >= 1 && mod100 <= 19)) return PluralCategory.FEW;
            return PluralCategory.OTHER;
        }
        if ("he".equals(lang)) {
            if (n == 1) return PluralCategory.ONE;
            if (n == 2) return PluralCategory.TWO;
            if (n > 10 && n % 10 == 0) return PluralCategory.MANY;
            return PluralCategory.OTHER;
        }
        if ("vi".equals(lang) || "zh".equals(lang) || "ja".equals(lang) || "ko".equals(lang)
                || "th".equals(lang) || "id".equals(lang) || "ms".equals(lang)
                || "fil".equals(lang) || "my".equals(lang)) {
            return PluralCategory.OTHER;
        }
        return n == 1 ? PluralCategory.ONE : PluralCategory.MANY;
    }

    public static String getPlural(String baseKey, int count, Object... args) {
        if (baseKey == null) return "";
        String activeLang = getCurrentLangCode();
        PluralCategory cat = resolvePluralCategory(activeLang, count);
        String[] suffixes;
        switch (cat) {
            case ZERO:
                suffixes = new String[]{"Zero", "Many", "Other", "One"};
                break;
            case ONE:
                suffixes = new String[]{"One", "Other", "Many"};
                break;
            case TWO:
                suffixes = new String[]{"Two", "Few", "Many", "Other", "One"};
                break;
            case FEW:
                suffixes = new String[]{"Few", "Many", "Other", "One"};
                break;
            case MANY:
                suffixes = new String[]{"Many", "Other", "One"};
                break;
            default:
                suffixes = new String[]{"Other", "Many", "One"};
                break;
        }

        String resolvedKey = null;
        JSONObject langJson = getOrLoadLanguage(activeLang);
        JSONObject enJson = "en".equals(activeLang) ? langJson : getOrLoadLanguage("en");
        for (String suf : suffixes) {
            String candidate = baseKey + suf;
            if ((langJson != null && langJson.has(candidate)) || (enJson != null && enJson.has(candidate))) {
                resolvedKey = candidate;
                break;
            }
        }
        if (resolvedKey == null) {
            resolvedKey = baseKey + "Many";
        }
        return get(resolvedKey, args);
    }

    private static Object[] isolateRtlArgs(Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            if (a instanceof CharSequence) {
                String s = a.toString();
                if (!s.isEmpty()
                        && s.indexOf('\n') < 0
                        && s.indexOf('\u2068') < 0
                        && s.indexOf('\u200F') < 0
                        && containsAsciiOrPathChar(s)) {
                    out[i] = "\u2068" + s + "\u2069";
                    continue;
                }
            }
            out[i] = a;
        }
        return out;
    }

    private static boolean containsAsciiOrPathChar(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '@' || c == '/' || c == ':') {
                return true;
            }
        }
        return false;
    }

}
