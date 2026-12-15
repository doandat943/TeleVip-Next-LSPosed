package com.magiii.televipnext.features.ai.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import okhttp3.Dns;

/**
 * SSRF-hardened DNS/URL validation and search snippet parsing helpers shared by {@link AiMcpClient}
 * and {@link com.magiii.televipnext.settings.ui.AiToolsTabPage}.
 */
public final class AiWebSearchClient {

    public static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final int MAX_RESULTS = 5;
    private static final int MAX_CONTEXT_CHARS = 4_000;

    /**
     * OkHttp {@link Dns} resolver that validates every resolved {@link InetAddress} directly at
     * connection time, eliminating DNS-rebinding TOCTOU SSRF windows.
     */
    public static final Dns SAFE_DNS = hostname -> {
        if (hostname == null || hostname.trim().isEmpty()) {
            throw new UnknownHostException("Empty hostname");
        }
        String lower = hostname.trim().toLowerCase(Locale.US);
        if (lower.startsWith("[") && lower.endsWith("]")) {
            lower = lower.substring(1, lower.length() - 1);
        }
        if ("localhost".equals(lower)
                || lower.endsWith(".localhost")
                || lower.endsWith(".local")
                || lower.endsWith(".internal")
                || "metadata.google.internal".equals(lower)) {
            throw new UnknownHostException("Local/internal hostnames are blocked for security");
        }
        List<InetAddress> addrs = Dns.SYSTEM.lookup(hostname);
        if (addrs == null || addrs.isEmpty()) {
            throw new UnknownHostException("Unable to resolve host: " + hostname);
        }
        for (InetAddress addr : addrs) {
            if (isBlockedInetAddress(addr)) {
                throw new UnknownHostException("Resolved IP is in a blocked private/internal range");
            }
        }
        return addrs;
    };

    public static final class SearchSnippet {
        public final String title;
        public final String url;
        public final String content;

        public SearchSnippet(String title, String url, String content) {
            this.title = title != null ? title.trim() : "";
            this.url = url != null ? url.trim() : "";
            this.content = content != null ? content.trim() : "";
        }
    }

    private AiWebSearchClient() {}

    /**
     * Pure-Java syntax and host SSRF check (no DNS lookup). Returns {@code null} if valid,
     * or a human-readable rejection reason.
     */
    public static String validateEndpointUrlSyntax(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return msgOrDefault(Keys.AiWebSearchErrEmpty, "Web search endpoint URL is empty");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException e) {
            return msgOrDefault(Keys.AiWebSearchErrInvalidUrl, "Invalid URL syntax");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            return msgOrDefault(Keys.AiWebSearchErrHttpsRequired, "Web search endpoint must use HTTPS");
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            return msgOrDefault(Keys.AiWebSearchErrMissingHost, "Missing hostname");
        }
        String lower = host.toLowerCase(Locale.US);
        if (lower.startsWith("[") && lower.endsWith("]")) {
            lower = lower.substring(1, lower.length() - 1);
        }
        if ("localhost".equals(lower)
                || lower.endsWith(".localhost")
                || lower.endsWith(".local")
                || lower.endsWith(".internal")
                || "metadata.google.internal".equals(lower)) {
            return msgOrDefault(Keys.AiWebSearchErrLocalHost, "Local/internal hostnames are blocked for security");
        }
        if (isIpLiteralBlocked(lower)) {
            return msgOrDefault(Keys.AiWebSearchErrPrivateIp, "Private/loopback IP addresses are blocked for security");
        }
        return null;
    }

    private static String msgOrDefault(String key, String fallback) {
        String val = Translator.getOrDefault(key, fallback);
        return (val != null && !val.trim().isEmpty() && !key.equals(val)) ? val : fallback;
    }

    static boolean isIpLiteralBlocked(String host) {
        if (host == null || host.isEmpty()) return true;
        if (host.contains(":")) {
            try {
                return isBlockedInetAddress(InetAddress.getByName(host));
            } catch (Throwable ignored) {
                return true;
            }
        }
        String[] parts = host.split("\\.");
        if (parts.length == 4) {
            int[] octets = new int[4];
            for (int i = 0; i < 4; i++) {
                try {
                    int v = Integer.parseInt(parts[i]);
                    if (v < 0 || v > 255) return false;
                    octets[i] = v;
                } catch (NumberFormatException e) {
                    return false;
                }
            }
            return isBlockedIpv4(octets[0], octets[1], octets[2], octets[3]);
        }
        return false;
    }

    public static boolean isBlockedInetAddress(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        if (addr instanceof Inet4Address) {
            byte[] b = addr.getAddress();
            return isBlockedIpv4(b[0] & 0xFF, b[1] & 0xFF, b[2] & 0xFF, b[3] & 0xFF);
        }
        if (addr instanceof Inet6Address) {
            byte[] b = addr.getAddress();
            int first = b[0] & 0xFF;
            if ((first & 0xFE) == 0xFC) return true;
        }
        return false;
    }

    private static boolean isBlockedIpv4(int a, int b, int c, int d) {
        if (a == 0 || a == 10 || a == 127) return true;
        if (a == 169 && b == 254) return true;
        if (a == 172 && b >= 16 && b <= 31) return true;
        if (a == 192 && b == 168) return true;
        if (a == 100 && b >= 64 && b <= 127) return true;
        if (a >= 224) return true;
        return false;
    }

    public static List<SearchSnippet> parseSearchResponse(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return Collections.emptyList();
        List<SearchSnippet> out = new ArrayList<>();
        try {
            JsonElement el = JsonParser.parseString(rawJson.trim());
            if (!el.isJsonObject()) return out;
            JsonObject obj = el.getAsJsonObject();

            if (obj.has("result") && obj.get("result").isJsonObject()) {
                JsonObject res = obj.getAsJsonObject("result");
                if (res.has("content") && res.get("content").isJsonArray()) {
                    for (JsonElement item : res.getAsJsonArray("content")) {
                        if (!item.isJsonObject()) continue;
                        JsonObject cObj = item.getAsJsonObject();
                        if (cObj.has("text") && cObj.get("text").isJsonPrimitive()) {
                            out.add(new SearchSnippet("Web Result", "", cObj.get("text").getAsString()));
                        }
                    }
                    if (!out.isEmpty()) return out;
                }
            }

            JsonArray arr = null;
            for (String key : new String[]{"results", "data", "items"}) {
                if (obj.has(key) && obj.get(key).isJsonArray()) {
                    arr = obj.getAsJsonArray(key);
                    break;
                }
            }
            if (arr == null && obj.has("web") && obj.get("web").isJsonObject()) {
                JsonObject web = obj.getAsJsonObject("web");
                if (web.has("results") && web.get("results").isJsonArray()) {
                    arr = web.getAsJsonArray("results");
                }
            }
            if (arr != null) {
                for (JsonElement item : arr) {
                    if (!item.isJsonObject()) continue;
                    JsonObject r = item.getAsJsonObject();
                    String title = firstString(r, "title", "name");
                    String url = firstString(r, "url", "link", "href");
                    String content = firstString(r, "content", "snippet", "description", "text");
                    if (!title.isEmpty() || !content.isEmpty()) {
                        out.add(new SearchSnippet(title, url, content));
                    }
                    if (out.size() >= MAX_RESULTS) break;
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String firstString(JsonObject obj, String... keys) {
        for (String k : keys) {
            if (obj.has(k) && obj.get(k).isJsonPrimitive()) {
                String v = obj.get(k).getAsString();
                if (v != null && !v.trim().isEmpty()) return v.trim();
            }
        }
        return "";
    }

    public static String formatSnippetsForPrompt(List<SearchSnippet> snippets) {
        if (snippets == null || snippets.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(snippets.size(), MAX_RESULTS); i++) {
            SearchSnippet s = snippets.get(i);
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("[").append(i + 1).append("] ");
            if (!s.title.isEmpty()) sb.append(s.title);
            if (!s.url.isEmpty()) sb.append(" (").append(s.url).append(")");
            if (!s.content.isEmpty()) sb.append("\n").append(s.content);
            if (sb.length() >= MAX_CONTEXT_CHARS) {
                sb.setLength(MAX_CONTEXT_CHARS);
                break;
            }
        }
        return sb.toString();
    }
}
