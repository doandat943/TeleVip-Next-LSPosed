package com.magiii.televipnext.features.translator;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Zero-Android pure-Java language detector and smart bubble-button eligibility filter.
 */
public final class BubbleLangDetector {

    private static final int MAX_LATIN_CACHE = 256;
    private static final Pattern URL_STRIP_RE = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOTTED_IDENT_RE = Pattern.compile("^[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)+$");
    private static final Pattern TECH_TOKEN_RE = Pattern.compile("^[A-Za-z0-9._:/@#+-]+$");

    private static final int IDX_VI = 0;
    private static final int IDX_FR = 1;
    private static final int IDX_ES = 2;
    private static final int IDX_PT = 3;
    private static final int IDX_DE = 4;
    private static final int IDX_IT = 5;
    private static final int IDX_TR = 6;
    private static final int IDX_EN = 7;
    private static final int IDX_ID = 8;
    private static final int IDX_NL = 9;
    private static final int IDX_PL = 10;
    private static final int IDX_FIL = 11;

    private static final String[] LATIN_CODES = {"vi", "fr", "es", "pt", "de", "it", "tr", "en", "id", "nl", "pl", "fil"};

    @SuppressWarnings("unchecked")
    private static final Set<String>[] LATIN_STOPWORDS = new Set[]{
            wordSet("của", "không", "những", "được", "trong", "này", "với", "cho", "một",
                    "tôi", "bạn", "mình", "chào", "người", "cảm", "ơn", "nhiều", "rất", "nhé", "và", "là", "đây"),
            wordSet("vous", "nous", "avec", "dans", "pour", "est", "sont", "pas", "tout",
                    "mais", "très", "bonjour", "merci", "beaucoup", "aujourd", "hui", "c'est", "les", "des", "une"),
            wordSet("qué", "cómo", "está", "estás", "hola", "gracias", "pero", "también",
                    "porque", "todos", "buenos", "amigo", "los", "las", "del", "para", "una", "con"),
            wordSet("não", "você", "olá", "obrigado", "obrigada", "muito", "tudo", "bem",
                    "isso", "são", "uma", "pela", "pelo", "mais", "como", "está", "para", "entendi"),
            wordSet("ich", "und", "ist", "nicht", "das", "der", "die", "ein", "eine",
                    "mit", "auf", "für", "wie", "geht", "heute", "wir", "sind", "hallo", "danke", "dir"),
            wordSet("ciao", "grazie", "sono", "questo", "questa", "anche", "tutto", "bene",
                    "come", "stai", "oggi", "perché", "della", "che", "non", "una", "con"),
            wordSet("ve", "bir", "bu", "için", "değil", "çok", "var", "ama", "merhaba",
                    "nasılsın", "bugün", "teşekkürler", "güzel", "gün", "ben", "sen"),
            wordSet("the", "and", "is", "are", "you", "that", "this", "with", "have", "for",
                    "what", "from", "your", "they", "would", "could", "should", "hello", "thanks",
                    "please", "morning", "good", "just", "here", "doing", "today", "how", "not",
                    "to", "of", "it", "me", "my", "we", "us", "he", "she", "him", "her", "our",
                    "his", "its", "was", "were", "been", "being", "will", "can", "did", "does",
                    "had", "has", "but", "about", "into", "over", "after", "before", "between",
                    "under", "again", "then", "there", "when", "where", "why", "who", "which",
                    "while", "all", "any", "both", "each", "more", "most", "other", "some", "such",
                    "only", "very", "also", "now", "still", "already", "really", "actually", "maybe",
                    "because", "though", "even", "ever", "never", "always", "something", "anything",
                    "nothing", "everything", "someone", "everyone", "people", "know", "think", "want",
                    "need", "make", "take", "give", "send", "wait", "waiting", "look", "looking",
                    "work", "working", "like", "used", "using", "trying", "saying", "going", "getting",
                    "putting", "coming", "yes", "yeah", "okay", "sure", "sorry", "thank", "file",
                    "message", "update", "check", "issue", "problem", "help", "directly", "i'm",
                    "you're", "we're", "they're", "it's", "that's", "don't", "doesn't", "didn't",
                    "can't", "won't", "isn't", "aren't", "haven't", "hasn't", "i've", "you've", "i'll"),
            wordSet("yang", "dan", "tidak", "ini", "itu", "untuk", "dengan", "saya", "kamu",
                    "terima", "kasih", "selamat", "pagi", "sudah", "bisa", "akan", "dari", "ada"),
            wordSet("het", "een", "van", "dat", "niet", "voor", "met", "zijn", "maar",
                    "dank", "goed", "hallo", "vandaag", "hoe", "gaat", "ik", "wij", "ook"),
            wordSet("jest", "nie", "tak", "się", "że", "dla", "jak", "cześć", "dziękuję",
                    "bardzo", "dobrze", "dzisiaj", "czy", "proszę", "gdzie", "kiedy", "tutaj", "teraz", "tylko"),
            wordSet("ang", "mga", "hindi", "ako", "ikaw", "salamat", "kumusta", "magandang",
                    "umaga", "naman", "lang", "para", "dito", "iyan", "yung", "po", "kasi")
    };

    // Exclude ã/Ã/õ/Õ (shared with Portuguese) so Portuguese nasal vowels are never misclassified as Vietnamese
    private static final String VI_UNIQUE_CHARS =
            "ăĂđĐơƠưƯảẢạẠằẰắẮẳẲẵẴặẶầẦấẤẩẨẫẪậẬẻẺẽẼẹẸềỀếẾểỂễỄệỆỉỈĩĨịỊ"
                    + "ỏỎọỌồỒốỐổỔỗỖộỘờỜớỚởỞỡỠợỢủỦũŨụỤừỪứỨửỬữỮựỰỳỲỷỶỹỸỵỴ";
    private static final String PL_UNIQUE_CHARS = "ąćęłńśźżĄĆĘŁŃŚŹŻ";
    private static final String TR_UNIQUE_CHARS = "ğĞıİşŞ";
    private static final String FA_UNIQUE_CHARS = "\u067E\u0686\u0698\u06AF\u06A9\u06CC";
    private static final String UK_UNIQUE_CHARS = "їєґіЇЄҐІ";
    private static final String SR_UNIQUE_CHARS = "јљњћђџѓќѕЈЉЊЋЂЏЃЌЅ";
    private static final String RU_UNIQUE_CHARS = "ыэёЫЭЁ";
    private static final Set<String> BG_STOPWORDS = wordSet(
            "съм", "си", "сме", "сте", "са", "ще", "какво", "защо", "който", "която", "които",
            "това", "тук", "има", "няма", "може", "трябва", "здравей", "благодаря", "добър",
            "нещо", "всичко", "много", "още", "само", "вече", "ако", "или", "че", "към",
            "във", "със", "български", "българия", "някой", "нищо", "повече", "преди", "след");
    private static final Set<String> RU_STOPWORDS = wordSet(
            "что", "это", "как", "привет", "спасибо", "очень", "просто", "можно", "нужно",
            "здесь", "сейчас", "тоже", "только", "если", "нет", "для", "меня", "тебя",
            "будет", "было", "есть", "который", "которая", "когда", "почему", "хорошо", "сегодня");

    private static final Map<String, String> LATIN_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_LATIN_CACHE;
                }
            });

    private BubbleLangDetector() {}

    private static Set<String> wordSet(String... words) {
        return new HashSet<>(Arrays.asList(words));
    }

    /**
     * Fast synchronous language detector returning an ISO-639-1 code (or {@code "und"} when short/ambiguous).
     */
    public static String detectLanguage(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "und";
        }
        String stripped = URL_STRIP_RE.matcher(text).replaceAll(" ").trim();
        if (stripped.isEmpty()) {
            return "und";
        }

        int hangul = 0;
        int kana = 0;
        int han = 0;
        int cyrillic = 0;
        int arabic = 0;
        int thai = 0;
        int devanagari = 0;
        int hebrew = 0;
        int greek = 0;
        int latin = 0;
        boolean ukHint = false;
        boolean srHint = false;
        boolean ruHint = false;
        boolean faHint = false;

        for (int i = 0; i < stripped.length(); ) {
            int cp = stripped.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;

            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            switch (script) {
                case HANGUL:
                    hangul++;
                    break;
                case HIRAGANA:
                case KATAKANA:
                    kana++;
                    break;
                case HAN:
                    han++;
                    break;
                case CYRILLIC:
                    cyrillic++;
                    if (UK_UNIQUE_CHARS.indexOf(cp) >= 0) ukHint = true;
                    if (SR_UNIQUE_CHARS.indexOf(cp) >= 0) srHint = true;
                    if (RU_UNIQUE_CHARS.indexOf(cp) >= 0) ruHint = true;
                    break;
                case ARABIC:
                    arabic++;
                    if (FA_UNIQUE_CHARS.indexOf(cp) >= 0) faHint = true;
                    break;
                case THAI:
                    thai++;
                    break;
                case DEVANAGARI:
                    devanagari++;
                    break;
                case HEBREW:
                    hebrew++;
                    break;
                case GREEK:
                    greek++;
                    break;
                case LATIN:
                    latin++;
                    break;
                default:
                    break;
            }
        }

        // Check Kana before Han because Japanese mixes Kanji with Hiragana/Katakana
        if (kana > 0 && (kana + han >= latin || kana >= 2)) {
            return "ja";
        }
        if (hangul > 0 && (hangul >= latin || hangul >= 2)) {
            return "ko";
        }
        if (han > 0 && (han >= latin || han >= 2)) {
            return "zh";
        }
        if (cyrillic >= 2 && (cyrillic >= latin || cyrillic >= 4)) {
            return detectCyrillicLanguage(stripped, ukHint, srHint, ruHint);
        }
        if (arabic >= 2 && (arabic >= latin || arabic >= 4)) {
            return faHint ? "fa" : "ar";
        }
        if (thai >= 2 && (thai >= latin || thai >= 4)) {
            return "th";
        }
        if (devanagari >= 2 && (devanagari >= latin || devanagari >= 4)) {
            return "hi";
        }
        if (hebrew >= 2 && (hebrew >= latin || hebrew >= 4)) {
            return "he";
        }
        if (greek >= 2 && (greek >= latin || greek >= 4)) {
            return "el";
        }

        if (latin < 6) {
            return "und";
        }

        String cached = LATIN_CACHE.get(stripped);
        if (cached != null) {
            return cached;
        }
        String detected = detectLatinLanguage(stripped);
        LATIN_CACHE.put(stripped, detected);
        return detected;
    }

    private static String detectCyrillicLanguage(
            String text, boolean ukHint, boolean srHint, boolean ruHint) {
        if (ukHint) return "uk";
        if (srHint) return "sr";
        if (ruHint) return "ru";

        int bgScore = 0;
        int ruScore = 0;
        String lower = text.toLowerCase(Locale.ROOT);
        int len = lower.length();
        // In Bulgarian, 'ъ' is a common vowel (съм, към, път, български); in Russian it is a rare
        // hard sign appearing only before iotated vowels (е, ё, ю, я).
        for (int i = 0; i < len; i++) {
            if (lower.charAt(i) == 'ъ') {
                char next = (i + 1 < len) ? lower.charAt(i + 1) : 0;
                if (next != 'е' && next != 'ё' && next != 'ю' && next != 'я') {
                    bgScore += 4;
                }
            }
        }

        StringBuilder word = new StringBuilder();
        for (int i = 0; i <= len; i++) {
            char ch = i < len ? lower.charAt(i) : ' ';
            if (Character.isLetter(ch)) {
                word.append(ch);
            } else if (word.length() > 0) {
                String w = word.toString();
                if (BG_STOPWORDS.contains(w)) bgScore += 3;
                if (RU_STOPWORDS.contains(w)) ruScore += 3;
                word.setLength(0);
            }
        }
        if (bgScore > ruScore && bgScore >= 3) {
            return "bg";
        }
        return "ru";
    }

    private static String detectLatinLanguage(String text) {
        int[] scores = new int[LATIN_CODES.length];

        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (VI_UNIQUE_CHARS.indexOf(ch) >= 0) {
                scores[IDX_VI] += 6;
            } else if (TR_UNIQUE_CHARS.indexOf(ch) >= 0) {
                scores[IDX_TR] += 5;
            } else if (PL_UNIQUE_CHARS.indexOf(ch) >= 0) {
                scores[IDX_PL] += 5;
            } else if (ch == 'ß') {
                scores[IDX_DE] += 6;
            } else if (ch == 'ñ' || ch == 'Ñ' || ch == '¿' || ch == '¡') {
                scores[IDX_ES] += 6;
            } else if (ch == 'ã' || ch == 'Ã' || ch == 'õ' || ch == 'Õ') {
                scores[IDX_PT] += 4;
                scores[IDX_VI] += 1;
            } else if (ch == 'œ' || ch == 'Œ' || ch == 'æ' || ch == 'Æ') {
                scores[IDX_FR] += 6;
            } else if (ch == 'ä' || ch == 'Ä') {
                scores[IDX_DE] += 2;
            } else if (ch == 'ö' || ch == 'Ö' || ch == 'ü' || ch == 'Ü') {
                scores[IDX_DE] += 2;
                scores[IDX_TR] += 1;
            } else if (ch == 'ç' || ch == 'Ç') {
                scores[IDX_FR] += 1;
                scores[IDX_PT] += 1;
                scores[IDX_TR] += 1;
            } else if (ch == 'ê' || ch == 'Ê' || ch == 'ô' || ch == 'Ô' || ch == 'â' || ch == 'Â') {
                scores[IDX_VI] += 1;
                scores[IDX_FR] += 1;
                scores[IDX_PT] += 1;
            } else if (ch == 'è' || ch == 'È' || ch == 'ù' || ch == 'Ù' || ch == 'à' || ch == 'À') {
                scores[IDX_FR] += 1;
                scores[IDX_IT] += 1;
            } else if (ch == 'ì' || ch == 'Ì' || ch == 'ò' || ch == 'Ò') {
                scores[IDX_IT] += 1;
            } else if (ch == 'é' || ch == 'É' || ch == 'á' || ch == 'Á' || ch == 'í' || ch == 'Í' || ch == 'ó' || ch == 'Ó' || ch == 'ú' || ch == 'Ú') {
                scores[IDX_ES] += 1;
                scores[IDX_PT] += 1;
                scores[IDX_FR] += 1;
                scores[IDX_IT] += 1;
            }
        }

        String lower = text.replace("\u0130", "i").toLowerCase(Locale.ROOT);
        int start = -1;
        for (int i = 0; i <= lower.length(); i++) {
            boolean inWord = i < lower.length() && (Character.isLetter(lower.charAt(i)) || lower.charAt(i) == '\'');
            if (inWord && start < 0) {
                start = i;
            } else if (!inWord && start >= 0) {
                String token = lower.substring(start, i);
                scoreToken(token, scores);
                int apos = token.indexOf('\'');
                if (apos > 0 && apos + 1 < token.length()) {
                    scoreToken(token.substring(apos + 1), scores);
                }
                start = -1;
            }
        }

        int bestIdx = -1;
        int bestScore = 0;
        int secondScore = 0;
        for (int i = 0; i < scores.length; i++) {
            int s = scores[i];
            if (s > bestScore) {
                secondScore = bestScore;
                bestScore = s;
                bestIdx = i;
            } else if (s > secondScore) {
                secondScore = s;
            }
        }
        if (bestIdx >= 0 && bestScore >= 3 && bestScore > secondScore) {
            return LATIN_CODES[bestIdx];
        }
        return "und";
    }

    private static void scoreToken(String token, int[] scores) {
        if (token == null || token.length() < 2) return;
        for (int i = 0; i < LATIN_STOPWORDS.length; i++) {
            if (LATIN_STOPWORDS[i].contains(token)) {
                scores[i] += 3;
            }
        }
    }

    /**
     * Decides whether the quick {@code 文A} bubble button should be displayed for a message.
     */
    public static boolean shouldOfferBubbleButton(
            TranslatorConfig.State state,
            String rawText,
            String telegramOrigLang,
            String resolvedTargetLang) {
        if (state == null || !state.bubbleTranslateEnabled) {
            return false;
        }
        if (TranslatorEngine.shouldSkipTranslation(rawText)) {
            return false;
        }
        if (isNonTranslatableIdentifier(rawText)) {
            return false;
        }
        if (!state.bubbleTranslateSmartLangFilter) {
            return true;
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
            return true;
        }

        // Multilingual posts (e.g. English + Chinese + Arabic) carry a single Telegram originalLanguage;
        // if substantial text in a foreign script is present, always offer the translate button.
        if (containsSubstantialForeignScript(rawText, targetBase)) {
            return true;
        }

        String orig = telegramOrigLang != null ? telegramOrigLang.trim() : "";
        String detected = (!orig.isEmpty() && !"und".equalsIgnoreCase(orig))
                ? orig
                : detectLanguage(rawText);
        String detectedBase = toBaseLangCode(detected);
        if (detectedBase.isEmpty() || "und".equals(detectedBase)) {
            return true;
        }
        return !detectedBase.equals(targetBase);
    }

    /**
     * Returns {@code true} when the message consists solely of technical tokens such as filenames
     * ({@code ChangeDPI_GZ.zip}), {@code @mentions}, {@code #hashtags}, {@code /commands}, or
     * dotted package/version identifiers with no translatable prose.
     */
    static boolean isNonTranslatableIdentifier(String rawText) {
        if (rawText == null) return true;
        String stripped = URL_STRIP_RE.matcher(rawText).replaceAll(" ").trim();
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
        String stripped = URL_STRIP_RE.matcher(rawText).replaceAll(" ");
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
                // Latin-script target language (en, vi, fr, es, pt, de, it, tr, id, nl, pl, fil, ...)
                return (han + kana) >= 4 || hangul >= 3 || cyrillic >= 4 || arabic >= 4
                        || thai >= 4 || devanagari >= 4 || hebrew >= 4 || greek >= 4;
        }
    }

    static String toBaseLangCode(String rawLang) {
        if (rawLang == null) return "";
        String clean = rawLang.trim().replace('_', '-').toLowerCase(Locale.US);
        if (clean.isEmpty()) return "";
        if ("iw".equals(clean)) return "he";
        if ("in".equals(clean)) return "id";
        if ("nb".equals(clean) || "nn".equals(clean)) return "no";
        if ("tl".equals(clean) || "fil".equals(clean)) return "fil";
        int dash = clean.indexOf('-');
        String base = dash > 0 ? clean.substring(0, dash) : clean;
        if ("iw".equals(base)) return "he";
        if ("in".equals(base)) return "id";
        if ("nb".equals(base) || "nn".equals(base)) return "no";
        if ("tl".equals(base)) return "fil";
        return base;
    }
}
