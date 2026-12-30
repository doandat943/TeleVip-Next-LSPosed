package com.magiii.televipnext.features.privacy.links;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java detector for phishing/mismatched hyperlinks, BiDi override/embedding characters,
 * and punycode/mixed-script homograph spoofing.
 */
public final class LinkMismatchDetector {

    public enum Reason {
        DOMAIN_MISMATCH,
        BIDI_OVERRIDE,
        HOMOGRAPH_OR_PUNYCODE
    }

    public static final class CheckResult {
        public final boolean suspicious;
        public final Reason reason;
        public final String displayedText;
        public final String displayedTarget;
        public final String targetUrl;
        public final String targetHost;

        public CheckResult(
                boolean suspicious,
                Reason reason,
                String displayedText,
                String displayedTarget,
                String targetUrl,
                String targetHost) {
            this.suspicious = suspicious;
            this.reason = reason;
            this.displayedText = displayedText;
            this.displayedTarget = displayedTarget;
            this.targetUrl = targetUrl;
            this.targetHost = targetHost;
        }

        public static CheckResult clean(String displayedText, String targetUrl, String targetHost) {
            return new CheckResult(false, null, displayedText, null, targetUrl, targetHost);
        }
    }

    private static final Pattern EXPLICIT_URL_TOKEN = Pattern.compile(
            "(?:https?|tg)://[^\\s<>\"'\\)\\]]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern TELEGRAM_LINK_TOKEN = Pattern.compile(
            "(?:^|[\\s(\\[<])((?:t\\.me|telegram\\.me|telegram\\.dog|tx\\.me)/[^\\s<>\"'\\)\\]]+)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern BARE_DOMAIN_PATTERN = Pattern.compile(
            "^([\\p{L}0-9](?:[\\p{L}0-9\\-]{0,61}[\\p{L}0-9])?(?:\\.[\\p{L}0-9](?:[\\p{L}0-9\\-]{0,61}[\\p{L}0-9])?)+)(?::\\d{1,5})?(?:[/?#].*)?$",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> TELEGRAM_HOSTS = new HashSet<>(Arrays.asList(
            "t.me", "telegram.me", "telegram.dog", "tx.me"
    ));

    private static final Set<String> KNOWN_TLDS = new HashSet<>(Arrays.asList(
            "com", "org", "net", "io", "me", "co", "app", "dev", "gov", "edu",
            "info", "biz", "xyz", "site", "online", "shop", "store", "top", "vip",
            "club", "pro", "tv", "cc", "gg", "ai", "ly", "to", "ru", "cn", "vn",
            "uk", "de", "fr", "jp", "kr", "br", "in", "us", "eu", "ua", "pl",
            "nl", "ch", "se", "it", "es", "ph", "id", "th", "my", "sg", "au",
            "ca", "tr", "ir", "kz", "by", "su", "рф", "link", "click", "live",
            "tech", "cloud", "finance", "bank", "wallet", "crypto", "exchange",
            "swap", "claim", "gift", "bonus", "support", "security", "verify",
            "login", "tg", "gl", "gd", "is", "at", "gy", "im", "fm", "ws", "pw",
            "tk", "ml", "ga", "cf", "gq", "icu", "buzz", "quest", "bond", "cfd",
            "sbs", "lol", "wiki", "blog", "news", "media", "space", "world",
            "zone", "page", "bio", "one", "fun", "life", "work", "team", "group",
            "chat", "social", "network", "system", "systems", "digital", "global",
            "solutions", "services", "company", "center", "today", "email", "mail",
            "pay", "money", "cash", "usd", "bet", "casino", "game", "games", "win",
            "onion", "so", "cx", "vc", "la", "ag", "bz", "mn", "nu", "cz",
            "sk", "ro", "bg", "hu", "gr", "pt", "fi", "no", "dk", "be", "ie",
            "za", "mx", "ar", "cl", "pe", "hk", "tw", "nz", "il", "ae", "sa",
            "pk", "bd", "lk", "uz", "ge", "am", "az", "ee", "lv", "lt",
            "hr", "si", "ba", "mk", "al", "xn--p1ai"
    ));

    private static final Set<String> SECOND_LEVEL_PUBLIC_SUFFIXES = new HashSet<>(Arrays.asList(
            "co.uk", "org.uk", "gov.uk", "ac.uk", "net.uk",
            "com.vn", "net.vn", "org.vn", "edu.vn", "gov.vn",
            "com.au", "net.au", "org.au", "edu.au", "gov.au",
            "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
            "co.kr", "or.kr", "go.kr", "ne.kr",
            "co.in", "net.in", "org.in", "gov.in",
            "com.br", "net.br", "org.br",
            "com.sg", "com.tw", "com.hk", "co.id", "co.th",
            "com.my", "com.ph", "co.nz", "com.mx", "com.ar",
            "co.za", "co.il", "com.tr", "com.cn", "net.cn", "org.cn"
    ));

    private static final class DisplayTarget {
        final String raw;
        final String host;
        final String telegramUsername; // lowercase, without '@', when display is a Telegram link
        final boolean isEmail;

        DisplayTarget(String raw, String host, String telegramUsername, boolean isEmail) {
            this.raw = raw;
            this.host = host;
            this.telegramUsername = telegramUsername;
            this.isEmail = isEmail;
        }
    }

    private LinkMismatchDetector() {}

    /**
     * Checks a tapped hyperlink's displayed text against its actual destination URL.
     * Normal prose links ("Click here", "Source", "Download") return {@code suspicious = false}.
     */
    public static CheckResult check(String displayedText, String targetUrl) {
        String safeDisplay = displayedText != null ? displayedText : "";
        String safeUrl = targetUrl != null ? targetUrl.trim() : "";
        if (safeUrl.isEmpty()) {
            return CheckResult.clean(safeDisplay, safeUrl, null);
        }

        String targetHost = extractUrlHost(safeUrl);
        String targetTgKey = extractTelegramLinkKey(safeUrl, targetHost);

        // 1. BiDi override / embedding / isolate / directional mark characters
        if (containsBidiControl(safeDisplay) || containsBidiControl(safeUrl)) {
            return new CheckResult(true, Reason.BIDI_OVERRIDE, safeDisplay, null, safeUrl, targetHost);
        }

        // 2. Punycode or mixed-script / confusable homograph spoofing on destination host
        if (targetHost != null && !targetHost.isEmpty() && isHomographOrPunycodeHost(targetHost)) {
            return new CheckResult(true, Reason.HOMOGRAPH_OR_PUNYCODE, safeDisplay, targetHost, safeUrl, targetHost);
        }

        // 3. Extract URL / domain / Telegram link claimed by the displayed text
        String normalizedDisplay = stripInvisibleChars(safeDisplay).trim();
        if (normalizedDisplay.isEmpty()) {
            return CheckResult.clean(safeDisplay, safeUrl, targetHost);
        }

        DisplayTarget claimed = extractDisplayTarget(normalizedDisplay);
        if (claimed == null) {
            return CheckResult.clean(safeDisplay, safeUrl, targetHost);
        }

        // Check homograph/punycode on the displayed host as well
        if (claimed.host != null && !claimed.host.isEmpty() && isHomographOrPunycodeHost(claimed.host)) {
            return new CheckResult(true, Reason.HOMOGRAPH_OR_PUNYCODE, safeDisplay, claimed.raw, safeUrl, targetHost);
        }

        // Allow mailto: link matching its displayed email address
        if (claimed.isEmail && safeUrl.toLowerCase(Locale.ROOT).startsWith("mailto:")) {
            String mailTarget = safeUrl.substring(7);
            int q = mailTarget.indexOf('?');
            if (q >= 0) mailTarget = mailTarget.substring(0, q);
            if (mailTarget.trim().equalsIgnoreCase(claimed.raw)) {
                return CheckResult.clean(safeDisplay, safeUrl, targetHost);
            }
            return new CheckResult(true, Reason.DOMAIN_MISMATCH, safeDisplay, claimed.raw, safeUrl, mailTarget);
        }

        // Telegram link comparison (host alias + path/username/invite key match)
        if (claimed.telegramUsername != null) {
            if (targetTgKey != null && claimed.telegramUsername.equals(targetTgKey)) {
                return CheckResult.clean(safeDisplay, safeUrl, targetHost);
            }
            return new CheckResult(true, Reason.DOMAIN_MISMATCH, safeDisplay, claimed.raw, safeUrl, targetHost);
        }

        // Non-HTTP(S) target when display text claims a web domain/URL
        if (targetHost == null || targetHost.isEmpty()) {
            return new CheckResult(true, Reason.DOMAIN_MISMATCH, safeDisplay, claimed.raw, safeUrl, null);
        }

        // Compare registrable domains (eTLD+1)
        String claimedReg = registrableDomain(claimed.host);
        String targetReg = registrableDomain(targetHost);
        if (!claimedReg.equalsIgnoreCase(targetReg)) {
            return new CheckResult(true, Reason.DOMAIN_MISMATCH, safeDisplay, claimed.raw, safeUrl, targetHost);
        }

        return CheckResult.clean(safeDisplay, safeUrl, targetHost);
    }

    public static boolean containsBidiControl(CharSequence s) {
        if (s == null) return false;
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if ((c >= '\u202A' && c <= '\u202E')
                    || (c >= '\u2066' && c <= '\u2069')
                    || c == '\u200E'
                    || c == '\u200F') {
                return true;
            }
        }
        return false;
    }

    public static boolean isHomographOrPunycodeHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String lower = normalizeDots(host.trim().toLowerCase(Locale.ROOT));
        if (ShortLinkResolver.isPunycodeHost(lower)) {
            return true;
        }
        // Check for mixed Latin + Cyrillic/Greek or Cyrillic/Greek base label with ASCII TLD
        String[] labels = lower.split("\\.");
        if (labels.length == 0) return false;
        String tld = labels[labels.length - 1];
        boolean asciiTld = isPureAsciiLetters(tld);
        boolean anyCyrOrGreek = false;
        for (int i = 0; i < labels.length; i++) {
            String label = labels[i];
            boolean hasLatin = false;
            boolean hasCyrillic = false;
            boolean hasGreek = false;
            for (int j = 0; j < label.length(); j++) {
                int cp = label.codePointAt(j);
                if (Character.isSupplementaryCodePoint(cp)) j++;
                if ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z')) {
                    hasLatin = true;
                } else if (Character.isLetter(cp)) {
                    Character.UnicodeScript sc = Character.UnicodeScript.of(cp);
                    if (sc == Character.UnicodeScript.CYRILLIC) hasCyrillic = true;
                    else if (sc == Character.UnicodeScript.GREEK) hasGreek = true;
                }
            }
            if ((hasLatin && (hasCyrillic || hasGreek)) || (hasCyrillic && hasGreek)) {
                return true;
            }
            if (hasCyrillic || hasGreek) {
                anyCyrOrGreek = true;
            }
        }
        return anyCyrOrGreek && asciiTld;
    }

    static String registrableDomain(String host) {
        if (host == null || host.isEmpty()) return "";
        String h = normalizeDots(host.trim().toLowerCase(Locale.ROOT));
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        if (h.startsWith("www.")) {
            h = h.substring(4);
        }
        // Leave IP literals intact
        if (h.startsWith("[") || isIpv4Literal(h)) {
            return h;
        }
        String[] parts = h.split("\\.");
        if (parts.length <= 2) return h;
        String lastTwo = parts[parts.length - 2] + "." + parts[parts.length - 1];
        if (SECOND_LEVEL_PUBLIC_SUFFIXES.contains(lastTwo) && parts.length >= 3) {
            return parts[parts.length - 3] + "." + lastTwo;
        }
        return lastTwo;
    }

    private static DisplayTarget extractDisplayTarget(String text) {
        String normalized = normalizeDots(text);

        // 1. Explicit http://, https://, tg:// URL inside displayed text
        Matcher urlM = EXPLICIT_URL_TOKEN.matcher(normalized);
        if (urlM.find()) {
            String raw = trimTrailingPunct(urlM.group());
            String host = extractUrlHost(raw);
            String tgKey = extractTelegramLinkKey(raw, host);
            if (tgKey != null) {
                return new DisplayTarget(raw, host, tgKey, false);
            }
            if (host != null && !host.isEmpty()) {
                return new DisplayTarget(raw, host, null, false);
            }
        }

        // 2. Telegram link token like t.me/official, t.me/s/durov, t.me/c/123456/789, t.me/+hash inside displayed text
        Matcher tgM = TELEGRAM_LINK_TOKEN.matcher(normalized);
        if (tgM.find()) {
            String raw = trimTrailingPunct(tgM.group(1));
            int slash = raw.indexOf('/');
            if (slash > 0 && slash + 1 < raw.length()) {
                String host = raw.substring(0, slash).toLowerCase(Locale.ROOT);
                String tgKey = extractTelegramPathKey(raw);
                return new DisplayTarget(raw, host, tgKey, false);
            }
        }

        // 3. Whole trimmed text is a standalone email address (user@domain.tld)
        String trimmed = trimTrailingPunct(normalized);
        if (!containsWhitespace(trimmed)) {
            int at = trimmed.indexOf('@');
            if (at > 0 && at == trimmed.lastIndexOf('@') && at + 1 < trimmed.length()) {
                String host = trimmed.substring(at + 1).toLowerCase(Locale.ROOT);
                if (hasKnownTld(host)) {
                    return new DisplayTarget(trimmed, host, null, true);
                }
            }

            // 4. Whole trimmed text is a bare domain (optionally with :port or /path)
            Matcher domM = BARE_DOMAIN_PATTERN.matcher(trimmed);
            if (domM.matches()) {
                String host = domM.group(1).toLowerCase(Locale.ROOT);
                if (hasKnownTld(host)) {
                    String tgKey = TELEGRAM_HOSTS.contains(host)
                            ? extractTelegramPathKey(trimmed) : null;
                    return new DisplayTarget(trimmed, host, tgKey, false);
                }
            }
        }

        return null;
    }

    private static String extractUrlHost(String url) {
        if (url == null || url.isEmpty()) return null;
        String clean = stripInvisibleChars(url);
        String lower = clean.toLowerCase(Locale.ROOT);
        int schemeEnd;
        if (lower.startsWith("https://")) schemeEnd = 8;
        else if (lower.startsWith("http://")) schemeEnd = 7;
        else if (lower.startsWith("tg://")) schemeEnd = 5;
        else return null;
        String host = UrlCleaner.extractHost(clean, schemeEnd);
        if (host == null || host.isEmpty()) return null;
        return normalizeDots(host);
    }

    private static String extractTelegramLinkKey(String url, String host) {
        if (url == null || host == null) return null;
        String lowerUrl = url.toLowerCase(Locale.ROOT);
        if (lowerUrl.startsWith("tg://resolve")) {
            String dom = extractQueryParam(url, "domain");
            return dom != null ? ("u:" + dom.toLowerCase(Locale.ROOT)) : null;
        }
        if (lowerUrl.startsWith("tg://join")) {
            String inv = extractQueryParam(url, "invite");
            return inv != null ? ("i:" + inv) : null;
        }
        if (TELEGRAM_HOSTS.contains(host)) {
            return extractTelegramPathKey(url);
        }
        return null;
    }

    private static String extractQueryParam(String url, String paramName) {
        int q = url.indexOf('?');
        if (q < 0) return null;
        String query = url.substring(q + 1);
        int h = query.indexOf('#');
        if (h >= 0) query = query.substring(0, h);
        String prefix = paramName + "=";
        for (String part : query.split("&")) {
            if (part.regionMatches(true, 0, prefix, 0, prefix.length())) {
                String val = part.substring(prefix.length()).trim();
                if (!val.isEmpty()) return val;
            }
        }
        return null;
    }

    private static String extractTelegramPathKey(String url) {
        int schemeEnd = url.indexOf("://");
        int start = schemeEnd >= 0 ? schemeEnd + 3 : 0;
        int slash = url.indexOf('/', start);
        if (slash < 0 || slash + 1 >= url.length()) return null;
        String rest = url.substring(slash + 1);
        int q = rest.indexOf('?');
        if (q >= 0) rest = rest.substring(0, q);
        int h = rest.indexOf('#');
        if (h >= 0) rest = rest.substring(0, h);
        while (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        if (rest.isEmpty()) return null;
        String[] segs = rest.split("/");
        String first = segs[0];
        if (first.isEmpty()) return null;
        if (first.startsWith("+") && first.length() > 1) {
            return "i:" + first.substring(1);
        }
        String firstLower = first.toLowerCase(Locale.ROOT);
        if ("joinchat".equals(firstLower)) {
            return (segs.length >= 2 && !segs[1].isEmpty()) ? ("i:" + segs[1]) : "p:joinchat";
        }
        if ("s".equals(firstLower)) {
            return (segs.length >= 2 && !segs[1].isEmpty())
                    ? ("u:" + segs[1].toLowerCase(Locale.ROOT)) : "p:s";
        }
        if ("c".equals(firstLower)) {
            if (segs.length >= 3 && !segs[1].isEmpty() && !segs[2].isEmpty()) {
                return "p:c/" + segs[1] + "/" + segs[2];
            }
            if (segs.length >= 2 && !segs[1].isEmpty()) {
                return "p:c/" + segs[1];
            }
            return "p:c";
        }
        if ("addstickers".equals(firstLower) || "addemoji".equals(firstLower)
                || "addlist".equals(firstLower) || "addtheme".equals(firstLower)
                || "share".equals(firstLower) || "proxy".equals(firstLower)
                || "socks".equals(firstLower) || "iv".equals(firstLower)
                || "boost".equals(firstLower) || "nft".equals(firstLower)
                || "giftcode".equals(firstLower) || "setlanguage".equals(firstLower)
                || "bg".equals(firstLower)) {
            return (segs.length >= 2 && !segs[1].isEmpty())
                    ? ("p:" + firstLower + "/" + segs[1])
                    : ("p:" + firstLower);
        }
        return "u:" + firstLower;
    }

    private static boolean hasKnownTld(String host) {
        int dot = host.lastIndexOf('.');
        if (dot <= 0 || dot + 1 >= host.length()) return false;
        String tld = host.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (tld.startsWith("xn--")) return true;
        return KNOWN_TLDS.contains(tld);
    }

    private static String stripInvisibleChars(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = null;
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\uFEFF' || c == '\u00AD') {
                if (sb == null) {
                    sb = new StringBuilder(n);
                    sb.append(s, 0, i);
                }
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb != null ? sb.toString() : s;
    }

    private static String normalizeDots(String s) {
        if (s == null) return "";
        return s.replace('\u3002', '.')
                .replace('\uFF0E', '.')
                .replace('\uFF61', '.')
                .replace('\u2024', '.');
    }

    private static String trimTrailingPunct(String s) {
        int end = s.length();
        while (end > 0) {
            char c = s.charAt(end - 1);
            if (c == '.' || c == ',' || c == ';' || c == ':' || c == '!' || c == '?'
                    || c == ')' || c == ']' || c == '>' || c == '"' || c == '\'') {
                end--;
            } else {
                break;
            }
        }
        return s.substring(0, end);
    }

    private static boolean containsWhitespace(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            if (Character.isWhitespace(s.charAt(i))) return true;
        }
        return false;
    }

    private static boolean isPureAsciiLetters(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))) return false;
        }
        return true;
    }

    private static boolean isIpv4Literal(String s) {
        String[] parts = s.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3) return false;
            int v = 0;
            for (int i = 0; i < p.length(); i++) {
                char c = p.charAt(i);
                if (c < '0' || c > '9') return false;
                v = v * 10 + (c - '0');
            }
            if (v > 255) return false;
        }
        return true;
    }
}
