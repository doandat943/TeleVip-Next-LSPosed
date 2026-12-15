package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.i18n.Keys;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java domain model for TeleVip Next settings deep links.
 *
 * <p>Canonical shareable URL format:
 * {@code https://t.me/televipnext?setting=<targetKey>}.
 * Using {@code https://t.me/televipnext?...} guarantees Telegram auto-linkifies the link in every
 * chat, group, channel, bio, and external app, while gracefully opening {@code @televipnext} for
 * users without TeleVip Next installed. The parser also accepts {@code tg://televip/...} and
 * {@code tg://settings/televip/...} shorthand forms.
 */
public final class SettingsDeepLink {

    public static final String CANONICAL_PREFIX = "https://t.me/televipnext?setting=";
    public static final String QUERY_PARAM_SETTING = "setting";

    private static final int MAX_KEY_LENGTH = 80;

    private static final Map<String, String> ALIASES;

    static {
        Map<String, String> m = new HashMap<>();
        m.put("liquidglass", Keys.LiquidGlassSettings);
        m.put("liquidglasssettings", Keys.LiquidGlassSettings);
        m.put("glass", Keys.LiquidGlassSettings);
        m.put("credits", Keys.CreditsTitle);
        m.put("about", Keys.CreditsTitle);
        m.put("bugreport", Keys.BugReportTitle);
        m.put("vault", Keys.VaultTitle);
        m.put("ai", Keys.AiPlatform);
        m.put("aisettings", Keys.AiPlatform);
        m.put("backup", Keys.SettingsBackupTitle);
        m.put("export", Keys.FullExportTitle);
        m.put("design", Keys.DesignStudioTitle);
        m.put("github", Keys.CreditsSourceCode);
        m.put("source", Keys.CreditsSourceCode);
        m.put("channel", Keys.DeveloperChannel);
        m.put("updates", Keys.CheckForUpdates);
        m.put("whatsnew", Keys.UpdateWhatsNew);
        m.put("contributors", Keys.CreditsContributors);
        m.put("clients", Keys.SupportedClientsTitle);
        m.put("language", Keys.Language);
        ALIASES = Collections.unmodifiableMap(m);
    }

    private SettingsDeepLink() {}

    /**
     * Normalizes a raw setting key or shorthand alias. Returns {@code null} if blank or invalid.
     */
    public static String normalizeTargetKey(String rawKey) {
        if (rawKey == null) return null;
        String s = rawKey.trim();
        while (s.startsWith("/")) s = s.substring(1);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty() || s.length() > MAX_KEY_LENGTH) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.';
            if (!ok) return null;
        }
        String alias = ALIASES.get(s.toLowerCase(Locale.ROOT));
        return alias != null ? alias : s;
    }

    /**
     * Builds the canonical Telegram-clickable deep link for a TeleVip Next setting key.
     */
    public static String buildUrl(String settingKey) {
        String normalized = normalizeTargetKey(settingKey);
        if (normalized == null) return null;
        return CANONICAL_PREFIX + normalized;
    }

    /**
     * Parses a TeleVip Next settings deep link from any supported URL form:
     * <ul>
     *     <li>{@code https://t.me/televipnext?setting=<key>} (also {@code http://}, {@code telegram.me}, {@code telegram.dog})</li>
     *     <li>{@code tg://televip?setting=<key>} / {@code tg://televipnext?setting=<key>}</li>
     *     <li>{@code tg://televip/<key>} / {@code tg://televipnext/<key>}</li>
     *     <li>{@code tg://settings/televip/<key>} / {@code tg://settings/televip?setting=<key>}</li>
     * </ul>
     *
     * <p>Plain {@code https://t.me/televipnext} (without {@code setting} query parameter) returns
     * {@code null} so tapping the developer channel link continues opening {@code @televipnext}.
     */
    public static String parseTargetKey(String rawUrl) {
        if (rawUrl == null) return null;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return null;

        int schemeIdx = trimmed.indexOf("://");
        if (schemeIdx <= 0) return null;
        String scheme = trimmed.substring(0, schemeIdx).toLowerCase(Locale.ROOT);
        String rest = trimmed.substring(schemeIdx + 3);

        // Strip fragment (#...)
        int hashIdx = rest.indexOf('#');
        if (hashIdx >= 0) {
            rest = rest.substring(0, hashIdx);
        }

        // Split authority+path from query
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
            String val = extractQueryParam(query, QUERY_PARAM_SETTING);
            return normalizeTargetKey(val);
        }

        if ("tg".equals(scheme)) {
            if ("televip".equals(host) || "televipnext".equals(host)) {
                String fromQuery = extractQueryParam(query, QUERY_PARAM_SETTING);
                if (fromQuery != null) {
                    return normalizeTargetKey(fromQuery);
                }
                if (!path.isEmpty() && path.indexOf('/') < 0) {
                    return normalizeTargetKey(decodePercent(path));
                }
                return null;
            }
            if ("settings".equals(host)) {
                String lowerPath = path.toLowerCase(Locale.ROOT);
                if ("televip".equals(lowerPath) || "televipnext".equals(lowerPath)) {
                    String fromQuery = extractQueryParam(query, QUERY_PARAM_SETTING);
                    return normalizeTargetKey(fromQuery);
                }
                if (lowerPath.startsWith("televip/")) {
                    String sub = path.substring("televip/".length());
                    if (sub.indexOf('/') < 0) {
                        return normalizeTargetKey(decodePercent(sub));
                    }
                } else if (lowerPath.startsWith("televipnext/")) {
                    String sub = path.substring("televipnext/".length());
                    if (sub.indexOf('/') < 0) {
                        return normalizeTargetKey(decodePercent(sub));
                    }
                }
            }
        }
        return null;
    }

    /**
     * Returns {@code true} when Hidden Chats stealth mode is active and the target key points to
     * {@link Keys#HiddenChatsVault}, preventing deep links from leaking stealth-hidden vault status.
     */
    public static boolean isStealthBlocked(String rawKey, boolean stealthHiddenInSettings) {
        if (!stealthHiddenInSettings) return false;
        String normalized = normalizeTargetKey(rawKey);
        return normalized != null && Keys.HiddenChatsVault.equalsIgnoreCase(normalized);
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
        if (s == null || s.indexOf('%') < 0 && s.indexOf('+') < 0) return s;
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }
}
