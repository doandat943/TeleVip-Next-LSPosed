package com.magiii.televipnext.features.connections.proxy;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure URL parser, recursive TL message walker, proxy selector, and error/dead-proxy classifier for {@link ProxyScraper}.
 */
final class ProxyScraperParser {

    private static final int MAX_WALK_DEPTH = 7;
    private static final int MAX_WALK_ELEMENTS = 64;

    private static final Pattern PROXY_LINK_PATTERN = Pattern.compile(
            "(?:tg://proxy|https?://(?:t|telegram)\\.me/proxy)\\?[^\"'<>\\s]+",
            Pattern.CASE_INSENSITIVE);

    private ProxyScraperParser() {}

    static boolean isProxyDead(boolean isCurrent, boolean checking, boolean available, long availableCheckTime) {
        return !isCurrent && !checking && !available && availableCheckTime > 0L;
    }

    // -------------------------------------------------------------------------
    // Public MTProto channel verifier (used by ProxyScraperSheet)
    // -------------------------------------------------------------------------

    static boolean isPermanentChannelError(String errorText) {
        if (errorText == null || errorText.isEmpty()) return false;
        String upper = errorText.toUpperCase(Locale.US);
        return upper.contains("USERNAME_NOT_OCCUPIED")
                || upper.contains("USERNAME_INVALID")
                || upper.contains("CHANNEL_INVALID")
                || upper.contains("CHANNEL_PRIVATE")
                || upper.contains("PEER_ID_INVALID")
                || upper.contains("CHAT_INVALID")
                || upper.contains("CHAT_ID_INVALID");
    }

    static List<ProxyScraper.ScrapedProxy> selectProxies(
            List<List<ProxyScraper.ScrapedProxy>> perChannelLists,
            Set<String> existingProxyKeys,
            int maxCount,
            int fetchMode) {
        if (perChannelLists == null || perChannelLists.isEmpty() || maxCount <= 0) {
            return Collections.emptyList();
        }
        Set<String> existing = existingProxyKeys != null ? existingProxyKeys : Collections.emptySet();
        Set<String> seen = new HashSet<>();
        List<ProxyScraper.ScrapedProxy> out = new ArrayList<>(Math.min(maxCount, 64));

        if (ProxyScraperConfig.sanitizeFetchMode(fetchMode) == ProxyScraperConfig.MODE_SEQUENTIAL) {
            for (List<ProxyScraper.ScrapedProxy> list : perChannelLists) {
                if (list == null) continue;
                for (ProxyScraper.ScrapedProxy sp : list) {
                    if (sp == null) continue;
                    String key = sp.dedupKey();
                    if (existing.contains(key) || !seen.add(key)) continue;
                    out.add(sp);
                    if (out.size() >= maxCount) return out;
                }
            }
            return out;
        }

        // MODE_ROUND_ROBIN: take one fresh proxy from each channel per round so every source contributes
        int n = perChannelLists.size();
        int[] cursors = new int[n];
        while (out.size() < maxCount) {
            boolean progressed = false;
            for (int c = 0; c < n && out.size() < maxCount; c++) {
                List<ProxyScraper.ScrapedProxy> list = perChannelLists.get(c);
                if (list == null) continue;
                while (cursors[c] < list.size()) {
                    ProxyScraper.ScrapedProxy sp = list.get(cursors[c]++);
                    if (sp == null) continue;
                    String key = sp.dedupKey();
                    if (existing.contains(key) || !seen.add(key)) continue;
                    out.add(sp);
                    progressed = true;
                    break;
                }
            }
            if (!progressed) break;
        }
        return out;
    }

    /**
     * Extracts proxy URLs from MTProto {@code messages.getHistory} message objects (already
     * ordered newest-first). Walks nested {@code reply_markup} inline keyboard buttons,
     * {@code entities}, and message text without depending on obfuscated field names.
     */
    static List<ProxyScraper.ScrapedProxy> extractProxiesFromMessages(List<?> messages, int maxCount) {
        if (messages == null || messages.isEmpty() || maxCount <= 0) {
            return Collections.emptyList();
        }
        LinkedHashMap<String, ProxyScraper.ScrapedProxy> unique = new LinkedHashMap<>();
        IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();
        List<String> rawUrls = new ArrayList<>();

        for (Object msg : messages) {
            if (msg == null) continue;
            rawUrls.clear();
            collectProxyUrlsFromObject(msg, 0, visited, rawUrls);
            for (String url : rawUrls) {
                try {
                    ProxyScraper.ScrapedProxy parsed = parseProxyUrl(url);
                    if (parsed == null) continue;
                    String key = parsed.dedupKey();
                    if (!unique.containsKey(key)) {
                        unique.put(key, parsed);
                        if (unique.size() >= maxCount) {
                            return new ArrayList<>(unique.values());
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        return new ArrayList<>(unique.values());
    }

    private static void collectProxyUrlsFromObject(
            Object obj, int depth, IdentityHashMap<Object, Boolean> visited, List<String> out) {
        if (obj == null || depth > MAX_WALK_DEPTH) return;

        if (obj instanceof CharSequence) {
            String s = obj.toString();
            if (s.indexOf('?') >= 0) {
                Matcher m = PROXY_LINK_PATTERN.matcher(s);
                while (m.find()) {
                    out.add(m.group());
                }
            }
            return;
        }

        Class<?> cls = obj.getClass();
        if (cls.isPrimitive() || obj instanceof Number || obj instanceof Boolean || obj instanceof Character) {
            return;
        }
        if (visited.put(obj, Boolean.TRUE) != null) return;

        if (obj instanceof Collection) {
            int count = 0;
            for (Object elem : (Collection<?>) obj) {
                if (count++ >= MAX_WALK_ELEMENTS) break;
                collectProxyUrlsFromObject(elem, depth, visited, out);
            }
            return;
        }
        if (cls.isArray()) {
            if (cls.getComponentType() != null && cls.getComponentType().isPrimitive()) return;
            int len = Math.min(Array.getLength(obj), MAX_WALK_ELEMENTS);
            for (int i = 0; i < len; i++) {
                collectProxyUrlsFromObject(Array.get(obj, i), depth, visited, out);
            }
            return;
        }

        String pkg = cls.getName();
        if (pkg.startsWith("java.") || pkg.startsWith("javax.") || pkg.startsWith("android.")) {
            return;
        }

        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            String cn = c.getName();
            if (cn.startsWith("java.") || cn.startsWith("javax.") || cn.startsWith("android.")) break;
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft.isPrimitive() || ft == byte[].class || ft == int[].class || ft == long[].class) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val != null) {
                        collectProxyUrlsFromObject(val, depth + 1, visited, out);
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    static ProxyScraper.ScrapedProxy parseProxyUrl(String url) {
        if (url == null || url.isEmpty()) return null;
        int q = url.indexOf('?');
        if (q < 0 || q + 1 >= url.length()) return null;
        String query = url.substring(q + 1);
        int hash = query.indexOf('#');
        if (hash >= 0) query = query.substring(0, hash);

        String server = null;
        String portStr = null;
        String secret = null;

        String[] pairs = query.split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = percentDecode(pair.substring(0, eq)).trim().toLowerCase(Locale.US);
            String v = percentDecode(pair.substring(eq + 1)).trim();
            if ("server".equals(k) || ("host".equals(k) && server == null)) {
                server = v;
            } else if ("port".equals(k)) {
                portStr = v;
            } else if ("secret".equals(k)) {
                secret = v;
            }
        }

        if (server == null || portStr == null || secret == null) return null;

        // Strip trailing DNS root dot (e.g. "example.co.uk.") for clean host resolution & dedup
        while (server.endsWith(".")) {
            server = server.substring(0, server.length() - 1);
        }
        if (server.isEmpty() || server.length() > 253 || containsWhitespaceOrControl(server)) {
            return null;
        }

        int port;
        try {
            port = Integer.parseInt(portStr);
        } catch (NumberFormatException ignored) {
            return null;
        }
        if (port < 1 || port > 65535) return null;

        if (secret.length() < 8 || containsWhitespaceOrControl(secret)) {
            return null;
        }
        return new ProxyScraper.ScrapedProxy(server, port, secret);
    }

    /**
     * Decodes {@code %XX} UTF-8 sequences without converting {@code '+'} into spaces
     * (preserving standard base64 MTProto secrets).
     */
    static String percentDecode(String s) {
        if (s == null || s.indexOf('%') < 0) return s != null ? s : "";
        ByteArrayOutputStream out = new ByteArrayOutputStream(s.length());
        int n = s.length();
        for (int i = 0; i < n; ) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < n) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    out.write((hi << 4) | lo);
                    i += 3;
                    continue;
                }
            }
            int cp = Character.codePointAt(s, i);
            int charCount = Character.charCount(cp);
            if (cp < 0x80) {
                out.write(cp);
            } else {
                byte[] utf8 = new String(s.substring(i, i + charCount)).getBytes(StandardCharsets.UTF_8);
                out.write(utf8, 0, utf8.length);
            }
            i += charCount;
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    static String percentEncode(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~') {
                sb.append((char) c);
            } else {
                sb.append(String.format(Locale.US, "%%%02X", c));
            }
        }
        return sb.toString();
    }

    private static boolean containsWhitespaceOrControl(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7F) return true;
        }
        return false;
    }

}
