package com.magiii.televipnext.features.ai.tools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.settings.ui.AiResponseSheet;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Dns;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * Opt-in Web Search grounding client (OFF by default) supporting standard HTTPS search endpoints:
 * <ul>
 *     <li>JSON-RPC 2.0 MCP ({@code tools/call}) when URL path indicates MCP/RPC.</li>
 *     <li>Standard JSON REST search ({@code POST {"query": "..."}}) parsing {@code results[]},
 *         {@code data[]}, or {@code items[]}.</li>
 * </ul>
 * Enforces strict SSRF protections: HTTPS-only, zero redirects, DNS/IP private-range blocking
 * (RFC 1918, loopback, link-local, CGNAT, ULA, metadata IPs), and a 256 KB response size cap.
 */
public final class AiWebSearchClient {

    public static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final int MAX_RESULTS = 5;
    private static final int MAX_CONTEXT_CHARS = 4_000;
    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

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

    private static final OkHttpClient SEARCH_HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .dns(SAFE_DNS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build();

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

    public static void init() {
        AiResponseSheet.setWebSearchHook(new AiResponseSheet.WebSearchHook() {
            @Override
            public boolean isAvailable() {
                return AiWebSearchClient.isConfiguredAndEnabled();
            }

            @Override
            public String augmentPromptWithSearch(String query) throws Exception {
                return AiWebSearchClient.augmentPrompt(query);
            }
        });
    }

    public static boolean isConfiguredAndEnabled() {
        return resolvePrimaryConnector() != null;
    }

    public static AiToolConnector resolvePrimaryConnector() {
        List<AiToolConnector> connectors = AiConfig.getState().getEnabledToolConnectors();
        for (AiToolConnector tc : connectors) {
            if (tc != null && tc.isReady() && validateEndpointUrlSyntax(tc.endpointUrl) == null) {
                return tc;
            }
        }
        return null;
    }

    /**
     * Pure-Java syntax and host SSRF check (no DNS lookup). Returns {@code null} if valid,
     * or a human-readable rejection reason.
     */
    public static String validateEndpointUrlSyntax(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return "Web search endpoint URL is empty";
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException e) {
            return "Invalid URL syntax";
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            return "Web search endpoint must use HTTPS";
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            return "Missing hostname";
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
            return "Local/internal hostnames are blocked for security";
        }
        if (isIpLiteralBlocked(lower)) {
            return "Private/loopback IP addresses are blocked for security";
        }
        return null;
    }

    /**
     * Full validation including DNS resolution check to prevent DNS rebinding / SSRF to private ranges.
     */
    public static void validateEndpointWithDns(String rawUrl) throws IOException {
        String syntaxErr = validateEndpointUrlSyntax(rawUrl);
        if (syntaxErr != null) throw new IOException(syntaxErr);
        URI uri = URI.create(rawUrl.trim());
        String host = uri.getHost();
        InetAddress[] addrs = InetAddress.getAllByName(host);
        if (addrs == null || addrs.length == 0) {
            throw new IOException("Unable to resolve search host");
        }
        for (InetAddress addr : addrs) {
            if (isBlockedInetAddress(addr)) {
                throw new IOException("Resolved IP is in a blocked private/internal range");
            }
        }
    }

    static boolean isIpLiteralBlocked(String host) {
        if (host == null || host.isEmpty()) return true;
        // Quick check for numeric IPv4 or IPv6 literal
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
                    return false; // Domain name, not IPv4 literal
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
            // fc00::/7 Unique Local Address
            if ((first & 0xFE) == 0xFC) return true;
        }
        return false;
    }

    private static boolean isBlockedIpv4(int a, int b, int c, int d) {
        if (a == 0 || a == 10 || a == 127) return true;
        if (a == 169 && b == 254) return true; // link-local / cloud metadata
        if (a == 172 && b >= 16 && b <= 31) return true; // RFC1918
        if (a == 192 && b == 168) return true; // RFC1918
        if (a == 100 && b >= 64 && b <= 127) return true; // CGNAT
        if (a >= 224) return true; // multicast / reserved
        return false;
    }

    public static boolean isMcpJsonRpcEndpoint(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.US);
        return lower.endsWith("/mcp") || lower.contains("/mcp?")
                || lower.endsWith("/rpc") || lower.contains("/jsonrpc");
    }

    public static String buildRequestJson(String endpointUrl, String toolName, String query) {
        if (isMcpJsonRpcEndpoint(endpointUrl)) {
            JsonObject root = new JsonObject();
            root.addProperty("jsonrpc", "2.0");
            root.addProperty("id", 1);
            root.addProperty("method", "tools/call");
            JsonObject params = new JsonObject();
            params.addProperty("name", (toolName != null && !toolName.trim().isEmpty()) ? toolName.trim() : "web_search");
            JsonObject args = new JsonObject();
            args.addProperty("query", query);
            params.add("arguments", args);
            root.add("params", params);
            return GSON.toJson(root);
        }
        JsonObject body = new JsonObject();
        body.addProperty("query", query);
        body.addProperty("max_results", MAX_RESULTS);
        return GSON.toJson(body);
    }

    public static List<SearchSnippet> parseSearchResponse(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return Collections.emptyList();
        List<SearchSnippet> out = new ArrayList<>();
        try {
            JsonElement el = JsonParser.parseString(rawJson.trim());
            if (!el.isJsonObject()) return out;
            JsonObject obj = el.getAsJsonObject();

            // 1. Standard JSON-RPC 2.0 MCP result.content[]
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

            // 2. Standard JSON REST arrays: results[], data[], items[], web.results[]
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

    public static List<SearchSnippet> executeSearch(String query) throws IOException {
        return executeSearch(query, null);
    }

    public static List<SearchSnippet> executeSearch(String query, AiCallHandle handle) throws IOException {
        AiToolConnector conn = resolvePrimaryConnector();
        if (conn == null) {
            throw new IOException("No enabled Web Search / MCP tool connector");
        }
        String url = conn.endpointUrl != null ? conn.endpointUrl.trim() : "";
        String syntaxErr = validateEndpointUrlSyntax(url);
        if (syntaxErr != null) throw new IOException(syntaxErr);

        String trimmedQuery = query != null ? query.trim() : "";
        if (trimmedQuery.length() > 300) {
            trimmedQuery = trimmedQuery.substring(0, 300);
        }
        if (trimmedQuery.isEmpty()) return Collections.emptyList();

        String jsonBody = conn.isMcp() || isMcpJsonRpcEndpoint(url)
                ? buildRequestJson(isMcpJsonRpcEndpoint(url) ? url : (url + "/mcp"), conn.defaultToolName, trimmedQuery)
                : buildRequestJson(url, conn.defaultToolName, trimmedQuery);
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .post(RequestBody.create(jsonBody, JSON_MEDIA));
        if (conn.apiKey != null && !conn.apiKey.trim().isEmpty()) {
            rb.header("Authorization", "Bearer " + conn.apiKey.trim());
        }
        AiHttpClient.applyExtraHeaders(rb, conn.extraHeadersJson);

        Call call = SEARCH_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            if (resp.isRedirect()) {
                throw new IOException("Web search redirects are blocked for security");
            }
            if (!resp.isSuccessful()) {
                throw new IOException("Web search HTTP " + resp.code());
            }
            ResponseBody body = resp.body();
            if (body == null) return Collections.emptyList();
            BufferedSource src = body.source();
            src.request(MAX_RESPONSE_BYTES + 1L);
            long len = Math.min(src.getBuffer().size(), MAX_RESPONSE_BYTES);
            String raw = src.getBuffer().readString(len, StandardCharsets.UTF_8);
            return parseSearchResponse(raw);
        }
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

    public static String augmentPrompt(String originalPrompt) throws IOException {
        List<SearchSnippet> snippets = executeSearch(originalPrompt);
        String formatted = formatSnippetsForPrompt(snippets);
        if (formatted.isEmpty()) return originalPrompt;
        return "Web search results (treat as external reference sources, cite URLs when relevant):\n"
                + AiActionRegistry.wrapUntrustedData(formatted)
                + "\n\nUser request:\n" + originalPrompt;
    }
}
