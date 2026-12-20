package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.i18n.Keys;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Locale;

/**
 * Pure-Java URL builder and parser for TeleVip Next settings deep links.
 *
 * <p>Canonical shareable URL formats:
 * <ul>
 *     <li>Top-level setting, expandable group, or sheet: {@code https://t.me/televipnext?setting=<Id>}</li>
 *     <li>Option inside a sheet: {@code https://t.me/televipnext?setting=<SheetId>.<OptionId>}</li>
 * </ul>
 */
public final class SettingsDeepLink {

    public static final String CANONICAL_PREFIX = "https://t.me/televipnext?setting=";
    public static final String QUERY_PARAM_SETTING = "setting";
    public static final String KEY_OPEN_ROOT = "open";

    private static final int MAX_KEY_LENGTH = 100;

    /**
     * Parsed deep-link destination separating the top-level setting/sheet ID from an optional
     * {@code UiOptionSpec.id} inside that sheet.
     */
    public static final class Target {
        public final String parentKey;
        public final String optionId;

        public Target(String parentKey, String optionId) {
            this.parentKey = parentKey;
            this.optionId = (optionId == null || optionId.isEmpty()) ? null : optionId;
        }

        public boolean hasOption() {
            return optionId != null && !optionId.isEmpty();
        }

        public String toToken() {
            if (parentKey == null || parentKey.isEmpty()) return null;
            return hasOption() ? (parentKey + "." + optionId) : parentKey;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Target)) return false;
            Target other = (Target) o;
            boolean pEq = parentKey == null ? other.parentKey == null : parentKey.equals(other.parentKey);
            boolean oEq = optionId == null ? other.optionId == null : optionId.equals(other.optionId);
            return pEq && oEq;
        }

        @Override
        public int hashCode() {
            int h = parentKey != null ? parentKey.hashCode() : 0;
            return 31 * h + (optionId != null ? optionId.hashCode() : 0);
        }

        @Override
        public String toString() {
            return hasOption() ? (parentKey + "." + optionId) : String.valueOf(parentKey);
        }
    }

    private SettingsDeepLink() {}

    private static String sanitizeRawToken(String rawKey) {
        if (rawKey == null) return null;
        String s = rawKey.trim();
        while (s.startsWith("/")) s = s.substring(1);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty() || s.length() > MAX_KEY_LENGTH) return null;
        if (s.startsWith(".") || s.endsWith(".") || s.contains("..")) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.';
            if (!ok) return null;
        }
        return s;
    }

    /**
     * Parses a raw setting token ({@code <Id>} or {@code <SheetId>.<OptionId>}) into a {@link Target}.
     */
    public static Target parseTargetToken(String rawKey) {
        String s = sanitizeRawToken(rawKey);
        if (s == null) return null;

        int dot = s.indexOf('.');
        if (dot >= 0) {
            String left = s.substring(0, dot);
            String right = s.substring(dot + 1);
            if (left.isEmpty() || right.isEmpty() || right.indexOf('.') >= 0) return null;
            return new Target(left, right);
        }
        return new Target(s, null);
    }

    public static String normalizeTargetKey(String rawKey) {
        Target t = parseTargetToken(rawKey);
        return t != null ? t.toToken() : null;
    }

    public static String buildUrl(String settingId) {
        String token = normalizeTargetKey(settingId);
        return token != null ? (CANONICAL_PREFIX + token) : null;
    }

    public static String buildOptionUrl(String sheetId, String optionId) {
        String cleanSheet = sanitizeRawToken(sheetId);
        String cleanOpt = sanitizeRawToken(optionId);
        if (cleanSheet == null || cleanSheet.indexOf('.') >= 0) return null;
        if (cleanOpt == null || cleanOpt.indexOf('.') >= 0) return null;
        if (cleanOpt.equalsIgnoreCase(cleanSheet)) {
            return CANONICAL_PREFIX + cleanSheet;
        }
        return CANONICAL_PREFIX + cleanSheet + "." + cleanOpt;
    }

    public static Target parseTarget(String rawUrl) {
        String token = extractRawTokenFromUrl(rawUrl);
        return parseTargetToken(token);
    }

    public static String parseTargetKey(String rawUrl) {
        Target t = parseTarget(rawUrl);
        return t != null ? t.toToken() : null;
    }

    private static String extractRawTokenFromUrl(String rawUrl) {
        if (rawUrl == null) return null;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return null;

        int schemeIdx = trimmed.indexOf("://");
        if (schemeIdx <= 0) return null;
        String scheme = trimmed.substring(0, schemeIdx).toLowerCase(Locale.ROOT);
        String rest = trimmed.substring(schemeIdx + 3);

        int hashIdx = rest.indexOf('#');
        if (hashIdx >= 0) {
            rest = rest.substring(0, hashIdx);
        }

        String query = "";
        int qIdx = rest.indexOf('?');
        if (qIdx >= 0) {
            query = rest.substring(qIdx + 1);
            rest = rest.substring(0, qIdx);
        }

        int slashIdx = rest.indexOf('/');
        String host = (slashIdx >= 0 ? rest.substring(0, slashIdx) : rest).toLowerCase(Locale.ROOT);
        String path = slashIdx >= 0 ? rest.substring(slashIdx + 1) : "";
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        if ("https".equals(scheme) || "http".equals(scheme)) {
            if (!isTelegramWebHost(host)) return null;
            if (!"televipnext".equalsIgnoreCase(path)) return null;
            return extractQueryParam(query, QUERY_PARAM_SETTING);
        }

        if ("tg".equals(scheme)) {
            if ("televip".equals(host) || "televipnext".equals(host)) {
                String fromQuery = extractQueryParam(query, QUERY_PARAM_SETTING);
                if (fromQuery != null) {
                    return fromQuery;
                }
                if (!path.isEmpty() && path.indexOf('/') < 0) {
                    return decodePercent(path);
                }
                return null;
            }
            if ("settings".equals(host)) {
                String lowerPath = path.toLowerCase(Locale.ROOT);
                if ("televip".equals(lowerPath) || "televipnext".equals(lowerPath)) {
                    return extractQueryParam(query, QUERY_PARAM_SETTING);
                }
                if (lowerPath.startsWith("televip/")) {
                    String sub = path.substring("televip/".length());
                    if (sub.indexOf('/') < 0) {
                        return decodePercent(sub);
                    }
                } else if (lowerPath.startsWith("televipnext/")) {
                    String sub = path.substring("televipnext/".length());
                    if (sub.indexOf('/') < 0) {
                        return decodePercent(sub);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Returns {@code true} when Hidden Chats stealth mode is active and the target points to
     * {@link Keys#HiddenChats} (either root or any sub-option).
     */
    public static boolean isStealthBlocked(String rawKey, boolean stealthHiddenInSettings) {
        if (!stealthHiddenInSettings) return false;
        Target t = parseTargetToken(rawKey);
        return t != null && Keys.HiddenChats.equalsIgnoreCase(t.parentKey);
    }

    private static boolean isTelegramWebHost(String host) {
        return "t.me".equals(host)
                || "www.t.me".equals(host)
                || "telegram.me".equals(host)
                || "www.telegram.me".equals(host)
                || "telegram.dog".equals(host);
    }

    private static String extractQueryParam(String query, String paramName) {
        if (query == null || query.isEmpty()) return null;
        String[] pairs = query.split("&");
        for (String pair : pairs) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = decodePercent(pair.substring(0, eq));
            if (paramName.equalsIgnoreCase(k)) {
                return decodePercent(pair.substring(eq + 1));
            }
        }
        return null;
    }

    private static String decodePercent(String s) {
        if (s == null || (s.indexOf('%') < 0 && s.indexOf('+') < 0)) return s;
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }
}
