package com.magiii.televipnext.features.privacy.links;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java social link preview fixer: rewrites outgoing social URLs according to user-editable
 * host/path wildcard rules (e.g., {@code x.com/<user>/status/<id> -> fixupx.com})
 * so Telegram generates full rich media previews while keeping code blocks and secret chats untouched.
 */
public final class LinkPreviewFixer {

    public static final String DEFAULT_RULES =
            "x.com/*/status/* -> fixupx.com\n"
                    + "twitter.com/*/status/* -> fxtwitter.com\n"
                    + "instagram.com/p/* -> kkinstagram.com\n"
                    + "instagram.com/reel/* -> kkinstagram.com\n"
                    + "tiktok.com/* -> vxtiktok.com\n"
                    + "reddit.com/r/*/comments/* -> rxddit.com\n"
                    + "pixiv.net/* -> phixiv.net";

    private static final Pattern HTTP_URL_PATTERN =
            Pattern.compile("https?://[^\\s<>\"'\\u200B]+", Pattern.CASE_INSENSITIVE);

    public static final class Rule {
        public final String sourceHost;
        public final String[] pathPattern; // null if any path matches
        public final String targetHost;

        public Rule(String sourceHost, String[] pathPattern, String targetHost) {
            this.sourceHost = sourceHost;
            this.pathPattern = pathPattern;
            this.targetHost = targetHost;
        }
    }

    private LinkPreviewFixer() {}

    public static List<Rule> parseRules(String raw) {
        List<Rule> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int arrow = trimmed.indexOf("->");
            if (arrow <= 0) continue;
            String lhs = trimmed.substring(0, arrow).trim().toLowerCase(Locale.ROOT);
            String rhs = trimmed.substring(arrow + 2).trim().toLowerCase(Locale.ROOT);
            lhs = stripScheme(lhs);
            rhs = stripScheme(rhs);
            if (lhs.isEmpty() || rhs.isEmpty() || rhs.contains("/") || rhs.contains(" ")) continue;

            int slash = lhs.indexOf('/');
            String host = slash >= 0 ? lhs.substring(0, slash) : lhs;
            if (host.startsWith("www.")) host = host.substring(4);
            if (host.isEmpty()) continue;

            String[] pathSegs = null;
            if (slash >= 0) {
                String pathPart = lhs.substring(slash + 1);
                while (pathPart.endsWith("/")) pathPart = pathPart.substring(0, pathPart.length() - 1);
                if (!pathPart.isEmpty() && !"*".equals(pathPart)) {
                    pathSegs = pathPart.split("/");
                }
            }
            out.add(new Rule(host, pathSegs, rhs));
        }
        return out;
    }

    /**
     * Rewrites a single URL if it matches any rule; returns the original URL otherwise.
     */
    public static String rewriteUrl(String url, List<Rule> rules) {
        if (url == null || url.isEmpty() || rules == null || rules.isEmpty()) return url;
        int schemeEnd;
        if (url.regionMatches(true, 0, "https://", 0, 8)) schemeEnd = 8;
        else if (url.regionMatches(true, 0, "http://", 0, 7)) schemeEnd = 7;
        else return url;

        int authEnd = url.length();
        for (int i = schemeEnd; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                authEnd = i;
                break;
            }
        }
        String host = url.substring(schemeEnd, authEnd).toLowerCase(Locale.ROOT);
        if (host.contains("@") || host.contains(":")) return url;
        String bareHost = host.startsWith("www.") ? host.substring(4) : host;

        int qIdx = url.indexOf('?', authEnd);
        int hIdx = url.indexOf('#', authEnd);
        int pathEnd = url.length();
        if (qIdx >= 0 && qIdx < pathEnd) pathEnd = qIdx;
        if (hIdx >= 0 && hIdx < pathEnd) pathEnd = hIdx;
        String path = authEnd < pathEnd ? url.substring(authEnd, pathEnd) : "";
        String[] actualSegs = splitPath(path);

        for (Rule r : rules) {
            if (!bareHost.equals(r.sourceHost) && !bareHost.endsWith("." + r.sourceHost)) {
                continue;
            }
            if (r.pathPattern != null && !matchesPath(r.pathPattern, actualSegs)) {
                continue;
            }
            return url.substring(0, schemeEnd) + r.targetHost + url.substring(authEnd);
        }
        return url;
    }

    /**
     * Rewrites matching URLs inside message text while skipping code blocks and remapping entity offsets.
     */
    public static UrlCleaner.TextCleanResult rewriteTextAndRemapEntities(
            String text, List<UrlCleaner.EntityRange> entities, List<Rule> rules) {
        if (text == null || text.isEmpty() || rules == null || rules.isEmpty()) {
            return new UrlCleaner.TextCleanResult(text, false, 0);
        }
        List<UrlCleaner.EntityRange> safeEntities = entities != null ? entities : new ArrayList<>();
        List<int[]> reps = new ArrayList<>();
        List<String> repStrs = new ArrayList<>();
        Matcher m = HTTP_URL_PATTERN.matcher(text);
        while (m.find()) {
            int start = m.start();
            int end = m.end();
            while (end > start) {
                char c = text.charAt(end - 1);
                if (c == '.' || c == ',' || c == ';' || c == '!' || c == '?') end--;
                else break;
            }
            if (end <= start) continue;
            if (overlapsCode(start, end, safeEntities)) continue;
            String rawUrl = text.substring(start, end);
            String rewritten = rewriteUrl(rawUrl, rules);
            if (!rewritten.equals(rawUrl)) {
                reps.add(new int[]{start, end});
                repStrs.add(rewritten);
            }
        }
        if (reps.isEmpty()) return new UrlCleaner.TextCleanResult(text, false, 0);

        StringBuilder sb = new StringBuilder(text.length() + 16);
        int cur = 0;
        for (int i = 0; i < reps.size(); i++) {
            sb.append(text, cur, reps.get(i)[0]);
            sb.append(repStrs.get(i));
            cur = reps.get(i)[1];
        }
        sb.append(text, cur, text.length());
        String newText = sb.toString();

        for (UrlCleaner.EntityRange e : safeEntities) {
            int origStart = e.offset;
            int origEnd = e.offset + e.length;
            int newStart = mapIndex(origStart, reps, repStrs);
            int newEnd = mapIndex(origEnd, reps, repStrs);
            e.offset = Math.max(0, Math.min(newStart, newText.length()));
            e.length = Math.max(0, Math.min(newEnd, newText.length()) - e.offset);
        }
        return new UrlCleaner.TextCleanResult(newText, true, reps.size());
    }

    private static int mapIndex(int origIdx, List<int[]> reps, List<String> repStrs) {
        int delta = 0;
        for (int i = 0; i < reps.size(); i++) {
            int rStart = reps.get(i)[0];
            int rEnd = reps.get(i)[1];
            int newLen = repStrs.get(i).length();
            int oldLen = rEnd - rStart;
            if (origIdx <= rStart) break;
            if (origIdx >= rEnd) {
                delta += (newLen - oldLen);
            } else {
                return rStart + delta + Math.min(origIdx - rStart, newLen);
            }
        }
        return origIdx + delta;
    }

    private static boolean overlapsCode(int start, int end, List<UrlCleaner.EntityRange> entities) {
        for (UrlCleaner.EntityRange e : entities) {
            if (!e.isCodeOrPre) continue;
            if (e.offset < end && start < e.offset + e.length) return true;
        }
        return false;
    }

    private static String stripScheme(String s) {
        if (s.startsWith("https://")) return s.substring(8);
        if (s.startsWith("http://")) return s.substring(7);
        return s;
    }

    private static String[] splitPath(String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) return new String[0];
        String p = path.startsWith("/") ? path.substring(1) : path;
        if (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p.isEmpty() ? new String[0] : p.split("/");
    }

    private static boolean matchesPath(String[] pattern, String[] actual) {
        if (actual.length < pattern.length) return false;
        for (int i = 0; i < pattern.length; i++) {
            String pat = pattern[i];
            if ("*".equals(pat)) {
                if (actual[i].isEmpty()) return false;
            } else if (!pat.equalsIgnoreCase(actual[i])) {
                return false;
            }
        }
        return true;
    }
}
