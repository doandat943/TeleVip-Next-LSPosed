package com.magiii.televipnext.features.privacy.links;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java ClearURLs ({@code data.min.json}) rule loader with ReDoS safety validation
 * and built-in zero-network redirect tracker unwrapping (Google, YouTube, Facebook, Instagram,
 * Reddit, VK, Steam, Outlook SafeLinks, Tumblr, SoundCloud, Disqus).
 */
public final class ClearUrlsRuleEngine {

    private static final int MAX_REDIRECT_HOPS = 5;
    private static final int MAX_REGEX_LENGTH = 256;
    private static final int MAX_PROVIDERS = 600;
    private static final Pattern NESTED_QUANTIFIER_PATTERN =
            Pattern.compile("\\([^()]*[+*][^()]*\\)[+*?]|\\([^()]*\\{[0-9,]+\\}[^()]*\\)[+*?]");

    private static volatile RuleSet activeCustomRuleSet = null;

    public static final class ProviderRule {
        public final String name;
        public final Pattern urlPattern;
        public final List<Pattern> exceptions;
        public final List<Pattern> rules;
        public final List<Pattern> rawRules;
        public final List<Pattern> redirections;

        ProviderRule(
                String name,
                Pattern urlPattern,
                List<Pattern> exceptions,
                List<Pattern> rules,
                List<Pattern> rawRules,
                List<Pattern> redirections) {
            this.name = name;
            this.urlPattern = urlPattern;
            this.exceptions = exceptions;
            this.rules = rules;
            this.rawRules = rawRules;
            this.redirections = redirections;
        }
    }

    public static final class RuleSet {
        public final List<ProviderRule> providers;
        public final int loadedPatternCount;
        public final int skippedUnsafeCount;

        public RuleSet(List<ProviderRule> providers, int loadedPatternCount, int skippedUnsafeCount) {
            this.providers = Collections.unmodifiableList(providers);
            this.loadedPatternCount = loadedPatternCount;
            this.skippedUnsafeCount = skippedUnsafeCount;
        }

        public boolean isEmpty() {
            return providers.isEmpty();
        }
    }

    private ClearUrlsRuleEngine() {}

    public static void setCustomRuleSet(RuleSet ruleSet) {
        activeCustomRuleSet = (ruleSet != null && !ruleSet.isEmpty()) ? ruleSet : null;
    }

    public static RuleSet getCustomRuleSet() {
        return activeCustomRuleSet;
    }

    /**
     * Validates a ClearURLs regex pattern against catastrophic backtracking (ReDoS).
     */
    public static boolean isSafeRegex(String regex) {
        if (regex == null || regex.isEmpty() || regex.length() > MAX_REGEX_LENGTH) {
            return false;
        }
        // Reject backreferences (\1..\9) and nested quantifiers
        if (regex.matches(".*\\\\[1-9].*")) {
            return false;
        }
        if (NESTED_QUANTIFIER_PATTERN.matcher(regex).find()) {
            return false;
        }
        try {
            Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Parses a ClearURLs {@code data.min.json} payload locally (zero network access).
     * Unsafe or overly complex regex patterns are skipped and counted.
     */
    public static RuleSet parseClearUrlsJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new RuleSet(Collections.emptyList(), 0, 0);
        }
        try {
            JsonElement rootEl = JsonParser.parseString(json);
            if (!rootEl.isJsonObject()) {
                return new RuleSet(Collections.emptyList(), 0, 0);
            }
            JsonObject root = rootEl.getAsJsonObject();
            JsonObject providersObj = root.has("providers") && root.get("providers").isJsonObject()
                    ? root.getAsJsonObject("providers") : root;

            List<ProviderRule> providers = new ArrayList<>();
            int loaded = 0;
            int skipped = 0;

            for (Map.Entry<String, JsonElement> entry : providersObj.entrySet()) {
                if (providers.size() >= MAX_PROVIDERS) break;
                if (!entry.getValue().isJsonObject()) continue;
                JsonObject pObj = entry.getValue().getAsJsonObject();
                if (!pObj.has("urlPattern") || !pObj.get("urlPattern").isJsonPrimitive()) continue;
                String urlPatStr = pObj.get("urlPattern").getAsString();
                if (!isSafeRegex(urlPatStr)) {
                    skipped++;
                    continue;
                }
                Pattern urlPattern = Pattern.compile(urlPatStr, Pattern.CASE_INSENSITIVE);
                int[] counts = new int[2]; // [loaded, skipped]
                List<Pattern> exceptions = compileList(pObj, "exceptions", false, counts);
                List<Pattern> rules = compileList(pObj, "rules", true, counts);
                List<Pattern> rawRules = compileList(pObj, "rawRules", false, counts);
                List<Pattern> redirections = compileList(pObj, "redirections", false, counts);
                loaded += counts[0];
                skipped += counts[1];
                if (!rules.isEmpty() || !rawRules.isEmpty() || !redirections.isEmpty()) {
                    providers.add(new ProviderRule(
                            entry.getKey(), urlPattern, exceptions, rules, rawRules, redirections));
                }
            }
            return new RuleSet(providers, loaded, skipped);
        } catch (Throwable ignored) {
            return new RuleSet(Collections.emptyList(), 0, 0);
        }
    }

    private static List<Pattern> compileList(JsonObject obj, String field, boolean anchorParam, int[] counts) {
        if (!obj.has(field) || !obj.get(field).isJsonArray()) return Collections.emptyList();
        JsonArray arr = obj.getAsJsonArray(field);
        List<Pattern> out = new ArrayList<>();
        for (JsonElement el : arr) {
            if (!el.isJsonPrimitive()) continue;
            String raw = el.getAsString();
            String pat = anchorParam ? ("^(?:" + raw + ")$") : raw;
            if (!isSafeRegex(pat)) {
                counts[1]++;
                continue;
            }
            try {
                out.add(Pattern.compile(pat, Pattern.CASE_INSENSITIVE));
                counts[0]++;
            } catch (Throwable ignored) {
                counts[1]++;
            }
        }
        return out;
    }

    /**
     * Unwraps common tracker bounce/redirect URLs locally without any network call.
     * Supports recursive unwrapping up to {@link #MAX_REDIRECT_HOPS} hops and strictly enforces
     * {@code http://} or {@code https://} destinations.
     */
    public static String unwrapRedirectUrl(String url) {
        if (url == null || url.isEmpty()) return url;
        String current = url;
        for (int hop = 0; hop < MAX_REDIRECT_HOPS; hop++) {
            String next = unwrapSingleHop(current);
            if (next == null || next.equals(current)) {
                break;
            }
            current = next;
        }
        return current;
    }

    private static String unwrapSingleHop(String url) {
        int schemeEnd = schemePrefixLength(url);
        if (schemeEnd <= 0) return null;

        // Custom ClearURLs redirections first if loaded
        RuleSet rs = activeCustomRuleSet;
        if (rs != null && !rs.isEmpty()) {
            for (ProviderRule pr : rs.providers) {
                if (pr.redirections.isEmpty()) continue;
                if (!pr.urlPattern.matcher(url).find()) continue;
                if (matchesAny(pr.exceptions, url)) continue;
                for (Pattern redir : pr.redirections) {
                    Matcher m = redir.matcher(url);
                    if (m.find() && m.groupCount() >= 1) {
                        String extracted = decodeSafeHttpUrl(m.group(1));
                        if (extracted != null) return extracted;
                    }
                }
            }
        }

        String host = UrlCleaner.extractHost(url, schemeEnd);
        if (host == null || host.isEmpty()) return null;

        int pathStart = url.indexOf('/', schemeEnd);
        int qIdx = url.indexOf('?', schemeEnd);
        int hashIdx = url.indexOf('#', schemeEnd);
        if (qIdx < 0 || (hashIdx >= 0 && hashIdx < qIdx)) return null;

        String path = (pathStart >= 0 && pathStart < qIdx)
                ? url.substring(pathStart, qIdx).toLowerCase(Locale.ROOT) : "";
        String query = hashIdx >= 0 ? url.substring(qIdx + 1, hashIdx) : url.substring(qIdx + 1);

        // href.li/?https://example.com
        if ("href.li".equals(host) && (query.startsWith("http://") || query.startsWith("https://"))) {
            return validateRawHttpUrl(query);
        }

        String paramKey = null;
        if ((host.equals("google.com") || host.startsWith("google.") || host.contains(".google."))
                && ("/url".equals(path) || "/imgres".equals(path))) {
            paramKey = findFirstParam(query, "q", "url", "imgurl");
        } else if (UrlCleaner.matchesDomain(host, "youtube.com") && "/redirect".equals(path)) {
            paramKey = findFirstParam(query, "q");
        } else if ((host.equals("l.facebook.com") || host.equals("lm.facebook.com")
                || host.equals("l.messenger.com") || host.equals("l.instagram.com"))
                && ("/l.php".equals(path) || "/".equals(path) || path.isEmpty())) {
            paramKey = findFirstParam(query, "u");
        } else if (host.equals("out.reddit.com")) {
            paramKey = findFirstParam(query, "url");
        } else if ((host.equals("vk.com") || host.equals("m.vk.com") || host.equals("away.vk.com"))
                && ("/away.php".equals(path) || "/away".equals(path))) {
            paramKey = findFirstParam(query, "to");
        } else if (host.equals("steamcommunity.com") && path.startsWith("/linkfilter")) {
            paramKey = findFirstParam(query, "u", "url");
        } else if (host.endsWith(".safelinks.protection.outlook.com")) {
            paramKey = findFirstParam(query, "url");
        } else if (host.equals("t.umblr.com") && "/redirect".equals(path)) {
            paramKey = findFirstParam(query, "z");
        } else if (host.equals("exit.sc") || host.equals("disq.us")) {
            paramKey = findFirstParam(query, "url");
        }

        return paramKey != null ? decodeSafeHttpUrl(paramKey) : null;
    }

    public static List<ProviderRule> matchRuleProviders(String url) {
        RuleSet rs = activeCustomRuleSet;
        if (rs == null || rs.isEmpty() || url == null) return Collections.emptyList();
        List<ProviderRule> matched = null;
        for (ProviderRule pr : rs.providers) {
            if (pr.rules.isEmpty()) continue;
            if (!pr.urlPattern.matcher(url).find()) continue;
            if (matchesAny(pr.exceptions, url)) continue;
            if (matched == null) matched = new ArrayList<>(4);
            matched.add(pr);
        }
        return matched != null ? matched : Collections.emptyList();
    }

    public static boolean shouldStripByMatchedProviders(List<ProviderRule> matched, String paramKeyLower) {
        if (matched == null || matched.isEmpty() || paramKeyLower == null) return false;
        for (int i = 0, n = matched.size(); i < n; i++) {
            List<Pattern> rules = matched.get(i).rules;
            for (int j = 0, m = rules.size(); j < m; j++) {
                if (rules.get(j).matcher(paramKeyLower).matches()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks whether a query parameter key should be stripped by any active custom ClearURLs provider.
     */
    public static boolean shouldStripByCustomRules(String url, String paramKeyLower) {
        return shouldStripByMatchedProviders(matchRuleProviders(url), paramKeyLower);
    }

    /**
     * Applies any custom ClearURLs {@code rawRules} (path/fragment stripping) safely.
     */
    public static String applyCustomRawRules(String url) {
        RuleSet rs = activeCustomRuleSet;
        if (rs == null || rs.isEmpty() || url == null) return url;
        String current = url;
        for (ProviderRule pr : rs.providers) {
            if (pr.rawRules.isEmpty()) continue;
            if (!pr.urlPattern.matcher(current).find()) continue;
            if (matchesAny(pr.exceptions, current)) continue;
            for (Pattern raw : pr.rawRules) {
                String replaced = raw.matcher(current).replaceAll("");
                if (schemePrefixLength(replaced) > 0) {
                    current = replaced;
                }
            }
        }
        return current;
    }

    private static boolean matchesAny(List<Pattern> patterns, String value) {
        for (Pattern p : patterns) {
            if (p.matcher(value).find()) return true;
        }
        return false;
    }

    private static String findFirstParam(String query, String... keys) {
        if (query == null || query.isEmpty()) return null;
        String[] parts = query.split("&");
        for (String key : keys) {
            for (String part : parts) {
                int eq = part.indexOf('=');
                if (eq <= 0) continue;
                String k = part.substring(0, eq).toLowerCase(Locale.ROOT);
                if (key.equals(k)) {
                    return part.substring(eq + 1);
                }
            }
        }
        return null;
    }

    private static String validateRawHttpUrl(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String trimmed = raw.trim();
        return schemePrefixLength(trimmed) > 0 ? trimmed : null;
    }

    private static boolean containsPercentEncodedQuestionMark(String s) {
        for (int i = 0, n = s.length() - 2; i < n; i++) {
            if (s.charAt(i) == '%' && s.charAt(i + 1) == '3') {
                char c = s.charAt(i + 2);
                if (c == 'f' || c == 'F') return true;
            }
        }
        return false;
    }

    private static String decodeSafeHttpUrl(String encoded) {
        if (encoded == null || encoded.isEmpty()) return null;
        String trimmed = encoded.trim();
        // Raw http(s) URLs with literal '?' or no outer-encoded '%3F' must not be
        // decoded: '+', '%20', and nested query values are literal destination data.
        if (schemePrefixLength(trimmed) > 0
                && (trimmed.indexOf('?') >= 0 || !containsPercentEncodedQuestionMark(trimmed))) {
            return trimmed;
        }
        try {
            // Preserve literal '+' while percent-decoding UTF-8 escape sequences.
            String decoded = URLDecoder.decode(trimmed.replace("+", "%2B"), StandardCharsets.UTF_8.name()).trim();
            if (schemePrefixLength(decoded) > 0) {
                return decoded;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int schemePrefixLength(String url) {
        if (url == null) return 0;
        if (url.regionMatches(true, 0, "https://", 0, 8)) return 8;
        if (url.regionMatches(true, 0, "http://", 0, 7)) return 7;
        return 0;
    }
}
