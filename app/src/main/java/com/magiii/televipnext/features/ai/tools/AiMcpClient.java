package com.magiii.televipnext.features.ai.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.net.SsrfGuard;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiProtocolCodec;
import com.magiii.televipnext.features.ai.core.AiRequest;
import com.magiii.televipnext.features.ai.core.AiStreamListener;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.core.AiToolDefinition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;
import okio.BufferedSource;

/**
 * Modular Remote MCP (Streamable HTTP JSON-RPC 2.0) &amp; HTTPS REST Search client.
 * <p>
 * Capabilities:
 * <ul>
 *     <li>Strict SSRF enforcement via {@link SsrfGuard}
 *         (HTTPS-only, zero redirects, private/metadata IP block, 256 KB response cap).</li>
 *     <li>Live MCP {@code initialize} + {@code tools/list} discovery and {@code tools/call} execution
 *         supporting both {@code application/json} and {@code text/event-stream} Streamable HTTP responses.</li>
 *     <li>Aggregates all enabled {@link AiToolConnector} entries into a clean {@link AiToolDefinition}
 *         catalog and runs native multi-protocol tool-calling loops via {@link AiHttpClient}.</li>
 * </ul>
 */
public final class AiMcpClient {

    private static final int MAX_TOOLS_CATALOG = 16;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final int MAX_TOOL_OUTPUT_CHARS = 6_000;
    private static final int MAX_TOOL_NAME_CHARS = 64;
    private static final int MAX_TOOL_DESC_CHARS = 512;
    private static final int MAX_TOOL_SCHEMA_CHARS = 4096;
    private static final int MAX_REST_SEARCH_RESULTS = 5;
    private static final int MAX_REST_SEARCH_CONTEXT_CHARS = 4_000;
    private static final String EMPTY_OBJECT_SCHEMA = "{\"type\":\"object\",\"properties\":{}}";
    private static final String DEFAULT_SEARCH_SCHEMA =
            "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\",\"description\":\"Search query\"}},\"required\":[\"query\"]}";

    private static final OkHttpClient MCP_HTTP = AiHttpClient.newBaseClientBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .dns(SsrfGuard.SAFE_DNS)
            .build();

    private static final int MAX_MCP_SESSIONS = 64;

    /** Bounded cached MCP Streamable HTTP session IDs keyed by connector id + endpoint URL. */
    private static final Map<String, String> MCP_SESSIONS = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(MAX_MCP_SESSIONS, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_MCP_SESSIONS;
                }
            });
    private static volatile boolean sessionListenerRegistered = false;

    static final class BoundTool {
        final AiToolConnector connector;
        final String remoteToolName;
        final AiToolDefinition definition;

        BoundTool(AiToolConnector connector, String remoteToolName, AiToolDefinition definition) {
            this.connector = connector;
            this.remoteToolName = remoteToolName;
            this.definition = definition;
        }
    }

    static final class SearchSnippet {
        final String title;
        final String url;
        final String content;

        SearchSnippet(String title, String url, String content) {
            this.title = title != null ? title.trim() : "";
            this.url = url != null ? url.trim() : "";
            this.content = content != null ? content.trim() : "";
        }
    }

    private AiMcpClient() {}

    public static void init() {
        if (!sessionListenerRegistered) {
            sessionListenerRegistered = true;
            AiConfig.addListener(MCP_SESSIONS::clear);
        }
    }

    public static boolean hasEnabledConnectors() {
        for (AiToolConnector tc : AiConfig.getState().getEnabledToolConnectors()) {
            if (tc != null && tc.isReady() && SsrfGuard.validateHttpsEndpointUrlSyntax(tc.endpointUrl) == null) {
                return true;
            }
        }
        return false;
    }

    private static List<BoundTool> resolveActiveCatalog() {
        List<BoundTool> out = new ArrayList<>();
        Map<String, Integer> usedNames = new LinkedHashMap<>();
        for (AiToolConnector tc : AiConfig.getState().getEnabledToolConnectors()) {
            if (tc == null || !tc.isReady()) continue;
            if (SsrfGuard.validateHttpsEndpointUrlSyntax(tc.endpointUrl) != null) continue;

            if (tc.isMcp() && tc.discoveredTools != null && !tc.discoveredTools.isEmpty()) {
                for (AiToolConnector.ToolSpec ts : tc.discoveredTools) {
                    if (ts == null || ts.name.isEmpty()) continue;
                    String safeName = sanitizeToolText(ts.name, MAX_TOOL_NAME_CHARS);
                    if (safeName.isEmpty()) continue;
                    String wire = uniqueSafeToolName(safeName, usedNames);
                    String cleanDesc = sanitizeToolText(ts.description, MAX_TOOL_DESC_CHARS);
                    String desc = !cleanDesc.isEmpty() ? cleanDesc : ("Call " + safeName + " on " + tc.name);
                    String schema = sanitizeToolSchema(ts.inputSchemaJson);
                    out.add(new BoundTool(tc, ts.name, new AiToolDefinition(wire, desc, schema)));
                    if (out.size() >= MAX_TOOLS_CATALOG) return out;
                }
            } else {
                String remote = !tc.defaultToolName.isEmpty() ? tc.defaultToolName : "web_search";
                String wire = uniqueSafeToolName(remote, usedNames);
                String desc = "Query " + tc.name + " for up-to-date web or external information.";
                out.add(new BoundTool(tc, remote, new AiToolDefinition(wire, desc, DEFAULT_SEARCH_SCHEMA)));
                if (out.size() >= MAX_TOOLS_CATALOG) return out;
            }
        }
        return out;
    }

    public static AiCallHandle streamWithConfiguredTools(AiRequest request, AiStreamListener listener) {
        if (request != null && request.localOnly) {
            return AiHttpClient.stream(request, listener);
        }
        List<BoundTool> catalog = resolveActiveCatalog();
        if (catalog.isEmpty()) {
            return AiHttpClient.stream(request, listener);
        }
        List<AiToolDefinition> defs = new ArrayList<>(catalog.size());
        Map<String, BoundTool> byWire = new LinkedHashMap<>();
        for (BoundTool bt : catalog) {
            defs.add(bt.definition);
            byWire.put(bt.definition.name, bt);
        }
        return AiHttpClient.streamWithTools(request, defs, (toolName, argsJson, handle) -> {
            BoundTool bt = byWire.get(toolName);
            if (bt == null) {
                throw new IOException("Unknown tool: " + toolName);
            }
            JsonObject argsObj = parseJsonObjectSafe(argsJson);
            String rawOutput = executeBoundTool(bt, argsObj, handle);
            if (rawOutput.length() > MAX_TOOL_OUTPUT_CHARS) {
                rawOutput = rawOutput.substring(0, MAX_TOOL_OUTPUT_CHARS) + "\n...[truncated]";
            }
            return rawOutput;
        }, listener);
    }

    /**
     * Discovers available tools from an MCP {@link AiToolConnector} via Streamable HTTP JSON-RPC 2.0
     * ({@code tools/list}, with automatic {@code initialize} handshake if required by the server).
     */
    public static List<AiToolConnector.ToolSpec> discoverTools(AiToolConnector connector) throws IOException {
        if (connector == null || connector.endpointUrl == null || connector.endpointUrl.trim().isEmpty()) {
            throw new IOException("Connector endpoint URL is empty");
        }
        String syntaxErr = SsrfGuard.validateHttpsEndpointUrlSyntax(connector.endpointUrl);
        if (syntaxErr != null) throw new IOException(syntaxErr);

        McpHttpResult listRes = postMcpWithSession(connector, buildToolsListRequestJson(2), null);
        return parseToolsListResponse(listRes.jsonPayload);
    }

    /**
     * Probes an HTTPS Search REST {@link AiToolConnector} with a lightweight query and returns
     * connection status, latency, and snippet preview (or error) for settings verification.
     */
    public static AiHttpClient.TestResult testRestSearchConnector(AiToolConnector connector) {
        if (connector == null || connector.endpointUrl == null || connector.endpointUrl.trim().isEmpty()) {
            return new AiHttpClient.TestResult(false, 0L, "", "Connector endpoint URL is empty");
        }
        String syntaxErr = SsrfGuard.validateHttpsEndpointUrlSyntax(connector.endpointUrl);
        if (syntaxErr != null) {
            return new AiHttpClient.TestResult(false, 0L, "", syntaxErr);
        }
        long startNs = System.nanoTime();
        try {
            JsonObject body = new JsonObject();
            body.addProperty("query", "TeleVip");
            body.addProperty("max_results", 1);

            Request.Builder rb = new Request.Builder()
                    .url(connector.endpointUrl.trim())
                    .header("Accept", "application/json")
                    .post(RequestBody.create(AiProtocolCodec.GSON.toJson(body), AiHttpClient.JSON_MEDIA));
            applyConnectorAuthAndHeaders(rb, connector);

            try (Response resp = MCP_HTTP.newCall(rb.build()).execute()) {
                long ms = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                if (resp.isRedirect()) {
                    return new AiHttpClient.TestResult(false, ms, "", "Tool redirects are blocked for security");
                }
                if (!resp.isSuccessful()) {
                    return new AiHttpClient.TestResult(false, ms, "", "HTTP " + resp.code());
                }
                String raw = AiHttpClient.readBoundedBody(resp.body(), MAX_RESPONSE_BYTES);
                List<SearchSnippet> snippets = parseRestSearchResponse(raw);
                String preview = !snippets.isEmpty() && !snippets.get(0).title.isEmpty()
                        ? snippets.get(0).title
                        : "HTTP " + resp.code();
                if (preview.length() > 48) {
                    preview = preview.substring(0, 48) + "\u2026";
                }
                return new AiHttpClient.TestResult(true, ms, preview, "");
            }
        } catch (Throwable t) {
            long ms = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return new AiHttpClient.TestResult(false, ms, "", msg);
        }
    }

    private static String executeBoundTool(
            BoundTool bound, JsonObject arguments, AiCallHandle handle) throws IOException {
        AiToolConnector conn = bound.connector;
        String syntaxErr = SsrfGuard.validateHttpsEndpointUrlSyntax(conn.endpointUrl);
        if (syntaxErr != null) throw new IOException(syntaxErr);

        if (conn.isMcp()) {
            String payload = buildToolsCallRequestJson(3, bound.remoteToolName, arguments);
            McpHttpResult res = postMcpWithSession(conn, payload, handle);
            return parseToolsCallResponse(res.jsonPayload);
        }

        // Standard REST Search endpoint
        String query = "";
        if (arguments != null && arguments.has("query") && arguments.get("query").isJsonPrimitive()) {
            query = arguments.get("query").getAsString().trim();
        }
        if (query.isEmpty() && arguments != null) {
            query = AiProtocolCodec.GSON.toJson(arguments);
        }
        if (query.length() > 300) query = query.substring(0, 300);

        JsonObject body = new JsonObject();
        body.addProperty("query", query);
        body.addProperty("max_results", MAX_REST_SEARCH_RESULTS);

        Request.Builder rb = new Request.Builder()
                .url(conn.endpointUrl.trim())
                .header("Accept", "application/json")
                .post(RequestBody.create(AiProtocolCodec.GSON.toJson(body), AiHttpClient.JSON_MEDIA));
        applyConnectorAuthAndHeaders(rb, conn);

        Call call = MCP_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            if (resp.isRedirect()) throw new IOException("Tool redirects are blocked for security");
            if (!resp.isSuccessful()) throw new IOException("Tool HTTP " + resp.code());
            String raw = AiHttpClient.readBoundedBody(resp.body(), MAX_RESPONSE_BYTES);
            String formatted = formatSnippetsForPrompt(parseRestSearchResponse(raw));
            return formatted.isEmpty() ? raw : formatted;
        }
    }

    /**
     * Posts a JSON-RPC 2.0 request to an MCP Streamable HTTP endpoint, reusing any cached
     * {@code Mcp-Session-Id} and falling back cleanly to {@code initialize} + {@code notifications/initialized}
     * (or direct stateless execution if the server does not implement {@code initialize}).
     */
    private static McpHttpResult postMcpWithSession(
            AiToolConnector conn, String payload, AiCallHandle handle) throws IOException {
        String sessionKey = buildSessionKey(conn);
        String cachedSession = MCP_SESSIONS.get(sessionKey);
        if (cachedSession != null && !cachedSession.isEmpty()) {
            try {
                McpHttpResult res = postJsonRpc(conn, payload, cachedSession, handle, true);
                if (res.sessionId != null && !res.sessionId.isEmpty()) {
                    MCP_SESSIONS.put(sessionKey, res.sessionId);
                }
                return res;
            } catch (IOException cachedErr) {
                if (handle != null && handle.isCancelled()) throw cachedErr;
                MCP_SESSIONS.remove(sessionKey);
            }
        }

        String activeSession = null;
        try {
            McpHttpResult initRes = postJsonRpc(conn, buildInitializeRequestJson(1), null, handle, true);
            if (initRes.sessionId != null && !initRes.sessionId.isEmpty()) {
                activeSession = initRes.sessionId;
                MCP_SESSIONS.put(sessionKey, activeSession);
            }
            sendInitializedNotificationBestEffort(conn, activeSession, handle);
        } catch (IOException initErr) {
            if (handle != null && handle.isCancelled()) throw initErr;
            // Stateless MCP proxies may not implement initialize; fall through directly.
        }

        McpHttpResult res = postJsonRpc(conn, payload, activeSession, handle, true);
        if (res.sessionId != null && !res.sessionId.isEmpty()) {
            MCP_SESSIONS.put(sessionKey, res.sessionId);
        }
        return res;
    }

    // =========================================================================
    // Pure-Java JSON-RPC 2.0 MCP & REST search helpers (JVM unit-testable)
    // =========================================================================

    private static String buildInitializeRequestJson(int id) {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("id", id);
        root.addProperty("method", "initialize");
        JsonObject params = new JsonObject();
        params.addProperty("protocolVersion", "2025-03-26");
        params.add("capabilities", new JsonObject());
        JsonObject clientInfo = new JsonObject();
        clientInfo.addProperty("name", "TeleVipNext");
        clientInfo.addProperty("version", "2.0");
        params.add("clientInfo", clientInfo);
        root.add("params", params);
        return AiProtocolCodec.GSON.toJson(root);
    }

    private static String buildToolsListRequestJson(int id) {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("id", id);
        root.addProperty("method", "tools/list");
        root.add("params", new JsonObject());
        return AiProtocolCodec.GSON.toJson(root);
    }

    private static String buildInitializedNotificationJson() {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("method", "notifications/initialized");
        return AiProtocolCodec.GSON.toJson(root);
    }

    private static void sendInitializedNotificationBestEffort(
            AiToolConnector conn, String sessionId, AiCallHandle handle) {
        try {
            postJsonRpc(conn, buildInitializedNotificationJson(), sessionId, handle, false);
        } catch (IOException ignored) {
            // Optional on stateless servers
        }
    }

    private static String buildToolsCallRequestJson(int id, String toolName, JsonObject arguments) {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("id", id);
        root.addProperty("method", "tools/call");
        JsonObject params = new JsonObject();
        params.addProperty("name", toolName != null ? toolName.trim() : "");
        params.add("arguments", arguments != null ? arguments : new JsonObject());
        root.add("params", params);
        return AiProtocolCodec.GSON.toJson(root);
    }

    /**
     * Extracts the JSON-RPC object payload from either plain JSON or an MCP Streamable HTTP SSE stream.
     */
    static String extractJsonPayloadFromHttpBody(String rawBody, String contentType) {
        if (rawBody == null) return "";
        String trimmed = rawBody.trim();
        boolean isSse = (contentType != null && contentType.toLowerCase(Locale.US).contains("text/event-stream"))
                || trimmed.startsWith("event:")
                || trimmed.startsWith("data:");
        if (!isSse) return trimmed;
        try {
            return readSsePayloadFromSource(new Buffer().writeUtf8(trimmed), Integer.MAX_VALUE);
        } catch (IOException ignored) {
            return "";
        }
    }

    static String readSsePayloadFromSource(BufferedSource source, int maxBytes) throws IOException {
        if (source == null) return "";
        String bestJson = "";
        int bestPriority = 0;
        StringBuilder eventBuf = new StringBuilder();
        int totalBytes = 0;
        while (totalBytes < maxBytes) {
            String line = AiHttpClient.readBoundedUtf8Line(source, maxBytes - totalBytes);
            if (line == null) break;
            totalBytes += line.getBytes(StandardCharsets.UTF_8).length + 1;
            String t = line.trim();
            if (t.isEmpty()) {
                if (eventBuf.length() > 0) {
                    String candidate = eventBuf.toString().trim();
                    eventBuf.setLength(0);
                    int prio = classifyJsonRpcEventPriority(candidate);
                    if (prio > 0 && prio >= bestPriority) {
                        bestJson = candidate;
                        bestPriority = prio;
                        if (bestPriority >= 2) return bestJson;
                    }
                }
                continue;
            }
            if (t.startsWith("data:")) {
                String data = t.substring(5).trim();
                if (data.isEmpty() || "[DONE]".equals(data)) continue;
                if (eventBuf.length() > 0) eventBuf.append('\n');
                eventBuf.append(data);
                if (data.startsWith("{") && data.endsWith("}")) {
                    String candidate = eventBuf.toString().trim();
                    int prio = classifyJsonRpcEventPriority(candidate);
                    if (prio > 0) {
                        if (prio >= bestPriority) {
                            bestJson = candidate;
                            bestPriority = prio;
                        }
                        eventBuf.setLength(0);
                        if (bestPriority >= 2) return bestJson;
                    }
                }
            }
        }
        if (eventBuf.length() > 0) {
            String candidate = eventBuf.toString().trim();
            int prio = classifyJsonRpcEventPriority(candidate);
            if (prio > 0 && prio >= bestPriority) {
                bestJson = candidate;
            }
        }
        return bestJson;
    }

    private static int classifyJsonRpcEventPriority(String candidate) {
        if (candidate == null || !candidate.startsWith("{") || !candidate.endsWith("}")) return 0;
        try {
            JsonElement el = JsonParser.parseString(candidate);
            if (el == null || !el.isJsonObject()) return 0;
            JsonObject obj = el.getAsJsonObject();
            boolean hasOutcome = obj.has("result") || obj.has("error");
            if (hasOutcome && obj.has("id") && !obj.get("id").isJsonNull()) {
                return 3;
            }
            return hasOutcome ? 2 : 1;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static JsonElement parseJsonElementStrict(String json) throws IOException {
        try {
            return JsonParser.parseString(json.trim());
        } catch (JsonParseException e) {
            throw new IOException("Invalid JSON from MCP server: " + e.getMessage(), e);
        }
    }

    private static String sanitizeToolText(String raw, int maxChars) {
        if (raw == null || raw.isEmpty() || maxChars <= 0) return "";
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxChars));
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\r' || c == '\n' || c == '\t') {
                c = ' ';
            } else if (c < 0x20 || c == 0x7F) {
                continue;
            }
            sb.append(c);
            if (sb.length() >= maxChars) break;
        }
        return sb.toString().trim();
    }

    private static String sanitizeToolSchema(String rawSchema) {
        if (rawSchema == null) return EMPTY_OBJECT_SCHEMA;
        String trimmed = rawSchema.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TOOL_SCHEMA_CHARS) {
            return EMPTY_OBJECT_SCHEMA;
        }
        return trimmed;
    }

    static List<AiToolConnector.ToolSpec> parseToolsListResponse(String json) throws IOException {
        List<AiToolConnector.ToolSpec> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        JsonElement el = parseJsonElementStrict(json);
        if (!el.isJsonObject()) return out;
        JsonObject root = el.getAsJsonObject();
        checkJsonRpcError(root);
        JsonObject result = root.has("result") && root.get("result").isJsonObject()
                ? root.getAsJsonObject("result") : root;
        if (!result.has("tools") || !result.get("tools").isJsonArray()) return out;
        for (JsonElement item : result.getAsJsonArray("tools")) {
            if (!item.isJsonObject()) continue;
            JsonObject obj = item.getAsJsonObject();
            String name = sanitizeToolText(getStr(obj, "name"), MAX_TOOL_NAME_CHARS);
            if (name.isEmpty()) continue;
            String desc = sanitizeToolText(getStr(obj, "description"), MAX_TOOL_DESC_CHARS);
            String schema = EMPTY_OBJECT_SCHEMA;
            if (obj.has("inputSchema") && obj.get("inputSchema").isJsonObject()) {
                schema = sanitizeToolSchema(AiProtocolCodec.GSON.toJson(obj.getAsJsonObject("inputSchema")));
            }
            out.add(new AiToolConnector.ToolSpec(name, desc, schema));
        }
        return out;
    }

    static String parseToolsCallResponse(String json) throws IOException {
        if (json == null || json.trim().isEmpty()) return "";
        JsonElement el = parseJsonElementStrict(json);
        if (!el.isJsonObject()) return json.trim();
        JsonObject root = el.getAsJsonObject();
        checkJsonRpcError(root);
        JsonObject result = root.has("result") && root.get("result").isJsonObject()
                ? root.getAsJsonObject("result") : root;

        StringBuilder sb = new StringBuilder();
        if (result.has("content") && result.get("content").isJsonArray()) {
            for (JsonElement item : result.getAsJsonArray("content")) {
                if (!item.isJsonObject()) continue;
                String t = getStr(item.getAsJsonObject(), "text");
                if (!t.isEmpty()) {
                    if (sb.length() > 0) sb.append("\n\n");
                    sb.append(t);
                }
            }
        }
        if (sb.length() == 0 && result.has("structuredContent")) {
            sb.append(AiProtocolCodec.GSON.toJson(result.get("structuredContent")));
        }
        if (sb.length() == 0) {
            sb.append(AiProtocolCodec.GSON.toJson(result));
        }
        return sb.toString().trim();
    }

    static List<SearchSnippet> parseRestSearchResponse(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return Collections.emptyList();
        List<SearchSnippet> out = new ArrayList<>();
        try {
            JsonElement el = JsonParser.parseString(rawJson.trim());
            if (!el.isJsonObject()) return out;
            JsonObject obj = el.getAsJsonObject();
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
                    if (out.size() >= MAX_REST_SEARCH_RESULTS) break;
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String formatSnippetsForPrompt(List<SearchSnippet> snippets) {
        if (snippets == null || snippets.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(snippets.size(), MAX_REST_SEARCH_RESULTS); i++) {
            SearchSnippet s = snippets.get(i);
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("[").append(i + 1).append("] ");
            if (!s.title.isEmpty()) sb.append(s.title);
            if (!s.url.isEmpty()) sb.append(" (").append(s.url).append(")");
            if (!s.content.isEmpty()) sb.append("\n").append(s.content);
            if (sb.length() >= MAX_REST_SEARCH_CONTEXT_CHARS) {
                sb.setLength(MAX_REST_SEARCH_CONTEXT_CHARS);
                break;
            }
        }
        return sb.toString();
    }

    static String uniqueSafeToolName(String rawName, Map<String, Integer> used) {
        String clean = (rawName != null ? rawName.trim() : "tool").replaceAll("[^a-zA-Z0-9_-]", "_");
        if (clean.isEmpty() || !Character.isLetter(clean.charAt(0))) {
            clean = "t_" + clean;
        }
        if (clean.length() > 56) clean = clean.substring(0, 56);
        Integer count = used.get(clean);
        if (count == null) {
            used.put(clean, 1);
            return clean;
        }
        used.put(clean, count + 1);
        return clean + "_" + (count + 1);
    }

    // =========================================================================
    // HTTP transport helpers
    // =========================================================================

    private static final class McpHttpResult {
        final String jsonPayload;
        final String sessionId;

        McpHttpResult(String jsonPayload, String sessionId) {
            this.jsonPayload = jsonPayload;
            this.sessionId = sessionId;
        }
    }

    private static String buildSessionKey(AiToolConnector conn) {
        String id = conn.id != null ? conn.id : "";
        String url = conn.endpointUrl != null ? conn.endpointUrl.trim() : "";
        return id + "|" + url;
    }

    private static McpHttpResult postJsonRpc(
            AiToolConnector conn,
            String jsonBody,
            String sessionId,
            AiCallHandle handle,
            boolean expectResponse) throws IOException {
        Request.Builder rb = new Request.Builder()
                .url(conn.endpointUrl.trim())
                .header("Accept", "application/json, text/event-stream")
                .post(RequestBody.create(jsonBody, AiHttpClient.JSON_MEDIA));
        if (sessionId != null && !sessionId.isEmpty()) {
            rb.header("Mcp-Session-Id", sessionId);
        }
        applyConnectorAuthAndHeaders(rb, conn);

        Call call = MCP_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            if (resp.isRedirect()) throw new IOException("MCP redirects are blocked for security");
            String sid = resp.header("Mcp-Session-Id");
            if (resp.code() == 202 || resp.code() == 204 || resp.body() == null) {
                if (!resp.isSuccessful()) {
                    throw new IOException("MCP HTTP " + resp.code());
                }
                return new McpHttpResult("", sid);
            }
            String contentType = resp.header("Content-Type", "");
            boolean isSse = contentType != null && contentType.toLowerCase(Locale.US).contains("text/event-stream");
            if (!resp.isSuccessful()) {
                String errRaw = isSse
                        ? readSsePayloadFromSource(resp.body().source(), MAX_RESPONSE_BYTES)
                        : AiHttpClient.readBoundedBody(resp.body(), MAX_RESPONSE_BYTES);
                throw new IOException("MCP HTTP " + resp.code()
                        + (errRaw.isEmpty() ? "" : (": " + (errRaw.length() > 120 ? errRaw.substring(0, 120) : errRaw))));
            }
            if (!expectResponse) {
                return new McpHttpResult("", sid);
            }
            String payload = isSse
                    ? readSsePayloadFromSource(resp.body().source(), MAX_RESPONSE_BYTES)
                    : extractJsonPayloadFromHttpBody(
                            AiHttpClient.readBoundedBody(resp.body(), MAX_RESPONSE_BYTES), contentType);
            return new McpHttpResult(payload, sid);
        }
    }

    private static void applyConnectorAuthAndHeaders(Request.Builder rb, AiToolConnector conn) {
        if (conn.hasApiKey()) {
            rb.header("Authorization", "Bearer " + conn.apiKey.trim());
        }
        AiHttpClient.applyExtraHeaders(rb, conn.extraHeadersJson);
    }

    private static void checkJsonRpcError(JsonObject root) throws IOException {
        if (root.has("error") && root.get("error").isJsonObject()) {
            JsonObject err = root.getAsJsonObject("error");
            String msg = getStr(err, "message");
            throw new IOException("MCP error: " + (!msg.isEmpty() ? msg : AiProtocolCodec.GSON.toJson(err)));
        }
    }

    private static JsonObject parseJsonObjectSafe(String raw) {
        if (raw == null || raw.trim().isEmpty()) return new JsonObject();
        try {
            JsonElement el = JsonParser.parseString(raw.trim());
            if (el.isJsonObject()) return el.getAsJsonObject();
        } catch (Throwable ignored) {}
        return new JsonObject();
    }

    private static String firstString(JsonObject obj, String... keys) {
        for (String k : keys) {
            String v = getStr(obj, k);
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private static String getStr(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) return "";
        JsonElement el = obj.get(key);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString().trim() : "";
    }
}
