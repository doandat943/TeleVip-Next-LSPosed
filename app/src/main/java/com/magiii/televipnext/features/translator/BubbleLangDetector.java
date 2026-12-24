package com.magiii.televipnext.features.translator;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-JVM bubble translation eligibility rules, ISO-639 code normalization, technical-identifier
 * filtering, and Unicode script checks. Actual multi-language identification is delegated to
 * on-device neural models via {@link OnDeviceLangDetector} (Telegram MLKit + Android TextClassifier)
 * rather than hardcoded stopword tables.
 */
public final class BubbleLangDetector {

    public enum OfferDecision {
        OFFER,
        HIDE,
        PENDING
    }

    private static final int MAX_DETECT_SAMPLE_CHARS = 512;
    private static final Pattern URL_STRIP_RE = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHITESPACE_RE = Pattern.compile("\\s+");
    private static final Pattern DOTTED_IDENT_RE = Pattern.compile("^[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)+$");
    private static final Pattern TECH_TOKEN_RE = Pattern.compile("^[A-Za-z0-9._:/@#+-]+$");

    private BubbleLangDetector() {}

    /**
     * Normalizes raw message text into a bounded cache/detection key (URLs removed, whitespace
     * collapsed, truncated to {@value #MAX_DETECT_SAMPLE_CHARS} chars).
     */
    static String stripUrls(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        if (rawText.indexOf("http") < 0 && rawText.indexOf("HTTP") < 0) {
            return rawText;
        }
        return URL_STRIP_RE.matcher(rawText).replaceAll(" ");
    }

    public static String normalizeForDetectionKey(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        String stripped = stripUrls(rawText).trim();
        if (stripped.isEmpty()) return "";
        String collapsed = WHITESPACE_RE.matcher(stripped).replaceAll(" ");
        if (collapsed.length() > MAX_DETECT_SAMPLE_CHARS) {
            return collapsed.substring(0, MAX_DETECT_SAMPLE_CHARS);
        }
        return collapsed;
    }

    /**
     * Evaluates whether the quick {@code 文A} bubble button should be shown, hidden, or deferred
     * pending on-device neural language detection ({@link OfferDecision#PENDING}).
     *
     * @param cachedDetectedLang {@code null} when on-device detection has not yet completed for
     *                           this text, {@code "und"} / {@code ""} when detection completed with
     *                           no confident result, or an ISO-639 code.
     */
    public static OfferDecision evaluateOffer(
            TranslatorConfig.State state,
            String rawText,
            String telegramOrigLang,
            String cachedDetectedLang,
            String resolvedTargetLang) {
        if (state == null || !state.bubbleTranslateEnabled) {
            return OfferDecision.HIDE;
        }
        if (TranslatorEngine.shouldSkipTranslation(rawText)) {
            return OfferDecision.HIDE;
        }
        String stripped = stripUrls(rawText);
        if (isNonTranslatableIdentifierStripped(stripped)) {
            return OfferDecision.HIDE;
        }
        if (state.alwaysShowTranslate) {
            return OfferDecision.OFFER;
        }

        String target = (resolvedTargetLang != null && !resolvedTargetLang.trim().isEmpty())
                ? resolvedTargetLang
                : state.targetLangOverride;
        if (target == null || target.trim().isEmpty()) {
            target = Locale.getDefault().getLanguage();
        }
        String normTarget = TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_GOOGLE, target);
        String targetBase = toBaseLangCode(normTarget);
        if (targetBase.isEmpty() || "und".equals(targetBase)) {
            return OfferDecision.OFFER;
        }

        // Multilingual posts (e.g. English + Chinese + Arabic) carry a single Telegram originalLanguage;
        // if substantial text in a foreign Unicode script is present, always offer translation immediately.
        if (containsSubstantialForeignScriptStripped(stripped, targetBase)) {
            return OfferDecision.OFFER;
        }

        // 1. Trust Telegram's own MLKit-populated originalLanguage when present
        String origBase = toBaseLangCode(telegramOrigLang);
        if (!origBase.isEmpty() && !"und".equals(origBase)) {
            return origBase.equals(targetBase) ? OfferDecision.HIDE : OfferDecision.OFFER;
        }

        // 2. Synchronous fast path for unambiguous single-language Unicode scripts (ja/ko/zh/th/he/el)
        String scriptLang = detectUnambiguousScriptStripped(stripped);
        if (!scriptLang.isEmpty()) {
            return scriptLang.equals(targetBase) ? OfferDecision.HIDE : OfferDecision.OFFER;
        }

        // 3. Cached result from OnDeviceLangDetector (Telegram MLKit / Android TextClassifier)
        if (cachedDetectedLang == null) {
            return OfferDecision.PENDING;
        }
        String cachedBase = toBaseLangCode(cachedDetectedLang);
        if (cachedBase.isEmpty() || "und".equals(cachedBase)) {
            return OfferDecision.OFFER;
        }
        return cachedBase.equals(targetBase) ? OfferDecision.HIDE : OfferDecision.OFFER;
    }

    /**
     * Synchronous convenience helper (treats missing cached language as resolved undetermined).
     */
    public static boolean shouldOfferBubbleButton(
            TranslatorConfig.State state,
            String rawText,
            String telegramOrigLang,
            String resolvedTargetLang) {
        return evaluateOffer(state, rawText, telegramOrigLang, "", resolvedTargetLang) == OfferDecision.OFFER;
    }

    /**
     * Identifies languages whose Unicode script maps unambiguously without word tables
     * ({@code ja}, {@code ko}, {@code zh}, {@code th}, {@code he}, {@code el}). Multi-language
     * scripts (Latin, Cyrillic, Arabic, Devanagari) return {@code ""} for neural identification.
     */
    public static String detectUnambiguousScript(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return "";
        }
        return detectUnambiguousScriptStripped(stripUrls(rawText));
    }

    private static String detectUnambiguousScriptStripped(String urlStripped) {
        String stripped = urlStripped != null ? urlStripped.trim() : "";
        if (stripped.isEmpty()) {
            return "";
        }
        int latin = 0;
        int han = 0;
        int kana = 0;
        int hangul = 0;
        int thai = 0;
        int hebrew = 0;
        int greek = 0;

        for (int i = 0; i < stripped.length(); ) {
            int cp = stripped.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            switch (Character.UnicodeScript.of(cp)) {
                case LATIN:
                    latin++;
                    break;
                case HIRAGANA:
                case KATAKANA:
                    kana++;
                    break;
                case HAN:
                    han++;
                    break;
                case HANGUL:
                    hangul++;
                    break;
                case THAI:
                    thai++;
                    break;
                case HEBREW:
                    hebrew++;
                    break;
                case GREEK:
                    greek++;
                    break;
                default:
                    break;
            }
        }

        if (kana > 0 && (kana + han >= latin || kana >= 2)) return "ja";
        if (hangul > 0 && (hangul >= latin || hangul >= 2)) return "ko";
        if (han > 0 && (han >= latin || han >= 2)) return "zh";
        if (thai >= 2 && (thai >= latin || thai >= 4)) return "th";
        if (hebrew >= 2 && (hebrew >= latin || hebrew >= 4)) return "he";
        if (greek >= 2 && (greek >= latin || greek >= 4)) return "el";
        return "";
    }

    /**
     * Returns {@code true} when the message consists solely of technical tokens such as filenames
     * ({@code ChangeDPI_GZ.zip}), {@code @mentions}, {@code #hashtags}, {@code /commands}, or
     * dotted package/version identifiers with no translatable prose.
     */
    static boolean isNonTranslatableIdentifier(String rawText) {
        if (rawText == null) return true;
        return isNonTranslatableIdentifierStripped(stripUrls(rawText));
    }

    private static boolean isNonTranslatableIdentifierStripped(String urlStripped) {
        String stripped = urlStripped != null ? urlStripped.trim() : "";
        if (stripped.isEmpty()) return true;
        int len = stripped.length();
        int i = 0;
        int tokenCount = 0;
        while (i < len) {
            while (i < len && Character.isWhitespace(stripped.charAt(i))) i++;
            if (i >= len) break;
            int start = i;
            while (i < len && !Character.isWhitespace(stripped.charAt(i))) i++;
            String tok = stripped.substring(start, i);
            tokenCount++;
            if (!isTechnicalIdentifierToken(tok)) {
                return false;
            }
        }
        return tokenCount > 0;
    }

    private static boolean isTechnicalIdentifierToken(String tok) {
        if (tok.isEmpty() || !TECH_TOKEN_RE.matcher(tok).matches()) {
            return false;
        }
        char first = tok.charAt(0);
        if (first == '@' || first == '#' || first == '/') {
            return tok.length() > 1;
        }
        if (tok.indexOf('_') >= 0) {
            return true;
        }
        return DOTTED_IDENT_RE.matcher(tok).matches();
    }

    /**
     * Returns {@code true} when {@code rawText} (excluding URLs) contains substantial text written
     * in a Unicode script that does not match {@code targetBase}'s primary writing system.
     */
    static boolean containsSubstantialForeignScript(String rawText, String targetBase) {
        if (rawText == null || targetBase == null || targetBase.isEmpty()) return false;
        return containsSubstantialForeignScriptStripped(stripUrls(rawText), targetBase);
    }

    private static boolean containsSubstantialForeignScriptStripped(String urlStripped, String targetBase) {
        String stripped = urlStripped != null ? urlStripped : "";
        if (stripped.isEmpty() || targetBase == null || targetBase.isEmpty()) return false;
        int latin = 0, han = 0, kana = 0, hangul = 0, cyrillic = 0;
        int arabic = 0, thai = 0, devanagari = 0, hebrew = 0, greek = 0;
        for (int i = 0; i < stripped.length(); ) {
            int cp = stripped.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            switch (Character.UnicodeScript.of(cp)) {
                case LATIN: latin++; break;
                case HAN: han++; break;
                case HIRAGANA:
                case KATAKANA: kana++; break;
                case HANGUL: hangul++; break;
                case CYRILLIC: cyrillic++; break;
                case ARABIC: arabic++; break;
                case THAI: thai++; break;
                case DEVANAGARI: devanagari++; break;
                case HEBREW: hebrew++; break;
                case GREEK: greek++; break;
                default: break;
            }
        }
        switch (targetBase) {
            case "zh":
                return kana >= 3 || hangul >= 3 || cyrillic >= 4 || arabic >= 4 || thai >= 4
                        || devanagari >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "ja":
                return hangul >= 3 || cyrillic >= 4 || arabic >= 4 || thai >= 4
                        || devanagari >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "ko":
                return han >= 4 || kana >= 3 || cyrillic >= 4 || arabic >= 4 || thai >= 4
                        || devanagari >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "ru":
            case "uk":
            case "bg":
            case "sr":
            case "be":
            case "mk":
            case "kk":
            case "ky":
            case "mn":
            case "tg":
            case "tt":
                return (han + kana) >= 4 || hangul >= 3 || arabic >= 4 || thai >= 4
                        || devanagari >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "ar":
            case "fa":
            case "ur":
            case "ps":
            case "ku":
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || thai >= 4
                        || devanagari >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "th":
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || arabic >= 4
                        || devanagari >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "hi":
            case "mr":
            case "ne":
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || arabic >= 4
                        || thai >= 4 || hebrew >= 4 || greek >= 4 || latin >= 8;
            case "he":
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || arabic >= 4
                        || thai >= 4 || devanagari >= 4 || greek >= 4 || latin >= 8;
            case "el":
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || arabic >= 4
                        || thai >= 4 || devanagari >= 4 || hebrew >= 4 || latin >= 8;
            default:
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || arabic >= 4
                        || thai >= 4 || devanagari >= 4 || hebrew >= 4 || greek >= 4;
        }
    }

    public static String toBaseLangCode(String rawLang) {
        if (rawLang == null) return "";
        String clean = rawLang.trim().replace('_', '-').toLowerCase(Locale.US);
        if (clean.isEmpty()) return "";
        if ("iw".equals(clean)) return "he";
        if ("in".equals(clean)) return "id";
        if ("ji".equals(clean)) return "yi";
        if ("nb".equals(clean) || "nn".equals(clean)) return "no";
        if ("tl".equals(clean) || "fil".equals(clean)) return "fil";
        int dash = clean.indexOf('-');
        String base = dash > 0 ? clean.substring(0, dash) : clean;
        if ("iw".equals(base)) return "he";
        if ("in".equals(base)) return "id";
        if ("ji".equals(base)) return "yi";
        if ("nb".equals(base) || "nn".equals(base)) return "no";
        if ("tl".equals(base) || "fil".equals(base)) return "fil";
        return base;
    }
}
