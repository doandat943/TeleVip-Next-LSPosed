package com.magiii.televipnext.features.ai.tools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiRequest;
import com.magiii.televipnext.features.ai.core.AiStreamListener;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.core.AiToolDefinition;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;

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
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * Modular Remote MCP (Streamable HTTP JSON-RPC 2.0) &amp; HTTPS REST Search client.
 * <p>
 * Capabilities:
 * <ul>
 *     <li>Strict SSRF enforcement via {@link AiWebSearchClient#validateEndpointWithDns(String)}
 *         (HTTPS-only, zero redirects, private/metadata IP block, 256 KB response cap).</li>
 *     <li>Live MCP {@code initialize} + {@code tools/list} discovery and {@code tools/call} execution
 *         supporting both {@code application/json} and {@code text/event-stream} Streamable HTTP responses.</li>
 *     <li>Aggregates all enabled {@link AiToolConnector} entries into a clean {@link AiToolDefinition}
 *         catalog and runs native multi-protocol tool-calling loops via {@link AiHttpClient}.</li>
 * </ul>
 */
public final class AiMcpClient {

    public static final int MAX_TOOLS_CATALOG = 16;
    private static final int MAX_TOOL_OUTPUT_CHARS = 6_000;
    private static final int MAX_TOOL_NAME_CHARS = 64;
    private static final int MAX_TOOL_DESC_CHARS = 512;
    private static final int MAX_TOOL_SCHEMA_CHARS = 4096;
    private static final String EMPTY_OBJECT_SCHEMA = "{\"type\":\"object\",\"properties\":{}}";
    private static final String DEFAULT_SEARCH_SCHEMA =
            "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\",\"description\":\"Search query\"}},\"required\":[\"query\"]}";

    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final OkHttpClient MCP_HTTP = AiHttpClient.newBaseClientBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .dns(AiWebSearchClient.SAFE_DNS)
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

    public static final class BoundTool {
        public final AiToolConnector connector;
        public final String remoteToolName;
        public final AiToolDefinition definition;

        public BoundTool(AiToolConnector connector, String remoteToolName, AiToolDefinition definition) {
            this.connector = connector;
            this.remoteToolName = remoteToolName;
            this.definition = definition;
        }
    }

    private AiMcpClient() {}

    public static void init() {
        if (!sessionListenerRegistered) {
            sessionListenerRegistered = true;
            AiConfig.addListener(AiMcpClient::clearSessions);
        }
        AiSettingsSheet.setToolDiscoveryHook(AiMcpClient::discoverTools);
        AiResponseSheet.setToolRuntimeHook(new AiResponseSheet.ToolRuntimeHook() {
            @Override
            public boolean isAvailable() {
                return AiMcpClient.hasEnabledConnectors();
            }

            @Override
            public AiCallHandle streamWithTools(AiRequest request, AiStreamListener listener) {
                return AiMcpClient.streamWithConfiguredTools(request, listener);
            }
        });
    }

    public static void clearSessions() {
        MCP_SESSIONS.clear();
    }

    public static boolean hasEnabledConnectors() {
        for (AiToolConnector tc : AiConfig.getState().getEnabledToolConnectors()) {
            if (tc != null && tc.isReady() && AiWebSearchClient.validateEndpointUrlSyntax(tc.endpointUrl) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds the active bound-tool catalog across all enabled {@link AiToolConnector} entries,
     * sanitizing wire names to match OpenAI / Anthropic / Gemini function naming rules.
     */
    public static List<BoundTool> resolveActiveCatalog() {
        List<BoundTool> out = new ArrayList<>();
        Map<String, Integer> usedNames = new LinkedHashMap<>();
        for (AiToolConnector tc : AiConfig.getState().getEnabledToolConnectors()) {
            if (tc == null || !tc.isReady()) continue;
            if (AiWebSearchClient.validateEndpointUrlSyntax(tc.endpointUrl) != null) continue;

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
        return AiHttpClient.streamWithTools(request, defs, new AiHttpClient.ToolExecutor() {
            @Override
            public String execute(String toolName, String argsJson) throws Exception {
                return execute(toolName, argsJson, null);
            }

            @Override
            public String execute(String toolName, String argsJson, AiCallHandle handle) throws Exception {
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
            }
        }, listener);
    }

    /**
     * Discovers available tools from an {@link AiToolConnector} via Streamable HTTP JSON-RPC 2.0
     * ({@code tools/list}, with automatic {@code initialize} handshake if required by the server).
     */
    public static List<AiToolConnector.ToolSpec> discoverTools(AiToolConnector connector) throws IOException {
        if (connector == null || connector.endpointUrl == null || connector.endpointUrl.trim().isEmpty()) {
            throw new IOException("Connector endpoint URL is empty");
        }
        String syntaxErr = AiWebSearchClient.validateEndpointUrlSyntax(connector.endpointUrl);
        if (syntaxErr != null) throw new IOException(syntaxErr);

        if (!connector.isMcp()) {
            String name = !connector.defaultToolName.isEmpty() ? connector.defaultToolName : "web_search";
            List<AiToolConnector.ToolSpec> single = new ArrayList<>();
            single.add(new AiToolConnector.ToolSpec(
                    name,
                    "Search the web via " + connector.name,
                    DEFAULT_SEARCH_SCHEMA));
            return single;
        }

        String sessionKey = buildSessionKey(connector);
        String sessionId = MCP_SESSIONS.get(sessionKey);
        if (sessionId != null && !sessionId.isEmpty()) {
            try {
                McpHttpResult listRes = postJsonRpc(connector, buildToolsListRequestJson(1), sessionId, null);
                if (listRes.sessionId != null && !listRes.sessionId.isEmpty()) {
                    MCP_SESSIONS.put(sessionKey, listRes.sessionId);
                }
                List<AiToolConnector.ToolSpec> parsed = parseToolsListResponse(listRes.jsonPayload);
                if (!parsed.isEmpty()) return parsed;
            } catch (IOException ignored) {
                MCP_SESSIONS.remove(sessionKey);
                sessionId = null;
            }
        }

        McpHttpResult initRes = postJsonRpc(connector, buildInitializeRequestJson(1), sessionId, null);
        String activeSession = initRes.sessionId != null && !initRes.sessionId.isEmpty() ? initRes.sessionId : sessionId;
        if (activeSession != null && !activeSession.isEmpty()) {
            MCP_SESSIONS.put(sessionKey, activeSession);
        }
        sendInitializedNotificationBestEffort(connector, activeSession, null);
        McpHttpResult listRes = postJsonRpc(connector, buildToolsListRequestJson(2), activeSession, null);
        return parseToolsListResponse(listRes.jsonPayload);
    }

    /**
     * Executes a single bound tool invocation against either a Remote MCP HTTP server or a REST Search endpoint.
     */
    public static String executeBoundTool(BoundTool bound, JsonObject arguments) throws IOException {
        return executeBoundTool(bound, arguments, null);
    }

    public static String executeBoundTool(
            BoundTool bound, JsonObject arguments, AiCallHandle handle) throws IOException {
        AiToolConnector conn = bound.connector;
        String syntaxErr = AiWebSearchClient.validateEndpointUrlSyntax(conn.endpointUrl);
        if (syntaxErr != null) throw new IOException(syntaxErr);

        if (conn.isMcp()) {
            String payload = buildToolsCallRequestJson(3, bound.remoteToolName, arguments);
            String sessionKey = buildSessionKey(conn);
            String cachedSession = MCP_SESSIONS.get(sessionKey);
            if (cachedSession != null && !cachedSession.isEmpty()) {
                try {
                    McpHttpResult res = postJsonRpc(conn, payload, cachedSession, handle);
                    if (res.sessionId != null && !res.sessionId.isEmpty()) {
                        MCP_SESSIONS.put(sessionKey, res.sessionId);
                    }
                    return parseToolsCallResponse(res.jsonPayload);
                } catch (IOException cachedErr) {
                    if (handle != null && handle.isCancelled()) throw cachedErr;
                    MCP_SESSIONS.remove(sessionKey);
                }
            }

            // Perform MCP 2025-03-26 Streamable HTTP initialize handshake to obtain Mcp-Session-Id
            String activeSession = null;
            try {
                McpHttpResult initRes = postJsonRpc(conn, buildInitializeRequestJson(1), null, handle);
                if (initRes.sessionId != null && !initRes.sessionId.isEmpty()) {
                    activeSession = initRes.sessionId;
                    MCP_SESSIONS.put(sessionKey, activeSession);
                }
                sendInitializedNotificationBestEffort(conn, activeSession, handle);
            } catch (IOException initErr) {
                if (handle != null && handle.isCancelled()) throw initErr;
                // Stateless MCP proxies may not implement initialize; fall through to direct tools/call
            }
            McpHttpResult res = postJsonRpc(conn, payload, activeSession, handle);
            if (res.sessionId != null && !res.sessionId.isEmpty()) {
                MCP_SESSIONS.put(sessionKey, res.sessionId);
            }
            return parseToolsCallResponse(res.jsonPayload);
        }

        // Standard REST Search endpoint
        String query = "";
        if (arguments != null && arguments.has("query") && arguments.get("query").isJsonPrimitive()) {
            query = arguments.get("query").getAsString().trim();
        }
        if (query.isEmpty() && arguments != null) {
            query = GSON.toJson(arguments);
        }
        if (query.length() > 300) query = query.substring(0, 300);

        JsonObject body = new JsonObject();
        body.addProperty("query", query);
        body.addProperty("max_results", 5);

        Request.Builder rb = new Request.Builder()
                .url(conn.endpointUrl.trim())
                .header("Accept", "application/json")
                .post(RequestBody.create(GSON.toJson(body), JSON_MEDIA));
        applyConnectorAuthAndHeaders(rb, conn);

        Call call = MCP_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            if (resp.isRedirect()) throw new IOException("Tool redirects are blocked for security");
            if (!resp.isSuccessful()) throw new IOException("Tool HTTP " + resp.code());
            String raw = readBoundedBody(resp.body());
            List<AiWebSearchClient.SearchSnippet> snippets = AiWebSearchClient.parseSearchResponse(raw);
            String formatted = AiWebSearchClient.formatSnippetsForPrompt(snippets);
            return formatted.isEmpty() ? raw : formatted;
        }
    }

    // =========================================================================
    // Pure-Java JSON-RPC 2.0 MCP builders & parsers (JVM unit-testable)
    // =========================================================================

    public static String buildInitializeRequestJson(int id) {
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
        return GSON.toJson(root);
    }

    public static String buildToolsListRequestJson(int id) {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("id", id);
        root.addProperty("method", "tools/list");
        root.add("params", new JsonObject());
        return GSON.toJson(root);
    }

    public static String buildInitializedNotificationJson() {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("method", "notifications/initialized");
        return GSON.toJson(root);
    }

    private static void sendInitializedNotificationBestEffort(
            AiToolConnector conn, String sessionId, AiCallHandle handle) {
        try {
            postJsonRpc(conn, buildInitializedNotificationJson(), sessionId, handle);
        } catch (IOException ignored) {
            // Optional on stateless servers
        }
    }

    public static String buildToolsCallRequestJson(int id, String toolName, JsonObject arguments) {
        JsonObject root = new JsonObject();
        root.addProperty("jsonrpc", "2.0");
        root.addProperty("id", id);
        root.addProperty("method", "tools/call");
        JsonObject params = new JsonObject();
        params.addProperty("name", toolName != null ? toolName.trim() : "");
        params.add("arguments", arguments != null ? arguments : new JsonObject());
        root.add("params", params);
        return GSON.toJson(root);
    }

    /**
     * Extracts the JSON-RPC object payload from either plain JSON or an MCP Streamable HTTP SSE stream.
     */
    public static String extractJsonPayloadFromHttpBody(String rawBody, String contentType) {
        if (rawBody == null) return "";
        String trimmed = rawBody.trim();
        boolean isSse = (contentType != null && contentType.toLowerCase(Locale.US).contains("text/event-stream"))
                || trimmed.startsWith("event:")
                || trimmed.startsWith("data:");
        if (!isSse) return trimmed;

        String bestJson = "";
        int bestPriority = 0;
        StringBuilder eventBuf = new StringBuilder();
        String[] lines = trimmed.replace("\r\n", "\n").split("\n", -1);
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) {
                if (eventBuf.length() > 0) {
                    String candidate = eventBuf.toString().trim();
                    eventBuf.setLength(0);
                    int prio = classifyJsonRpcEventPriority(candidate);
                    if (prio > 0 && prio >= bestPriority) {
                        bestJson = candidate;
                        bestPriority = prio;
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

    public static List<AiToolConnector.ToolSpec> parseToolsListResponse(String json) throws IOException {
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
                schema = sanitizeToolSchema(GSON.toJson(obj.getAsJsonObject("inputSchema")));
            }
            out.add(new AiToolConnector.ToolSpec(name, desc, schema));
        }
        return out;
    }

    public static String parseToolsCallResponse(String json) throws IOException {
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
                JsonObject c = item.getAsJsonObject();
                String t = getStr(c, "text");
                if (!t.isEmpty()) {
                    if (sb.length() > 0) sb.append("\n\n");
                    sb.append(t);
                }
            }
        }
        if (sb.length() == 0 && result.has("structuredContent")) {
            sb.append(GSON.toJson(result.get("structuredContent")));
        }
        if (sb.length() == 0) {
            sb.append(GSON.toJson(result));
        }
        return sb.toString().trim();
    }

    public static String uniqueSafeToolName(String rawName, Map<String, Integer> used) {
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
            AiToolConnector conn, String jsonBody, String sessionId, AiCallHandle handle) throws IOException {
        Request.Builder rb = new Request.Builder()
                .url(conn.endpointUrl.trim())
                .header("Accept", "application/json, text/event-stream")
                .post(RequestBody.create(jsonBody, JSON_MEDIA));
        if (sessionId != null && !sessionId.isEmpty()) {
            rb.header("Mcp-Session-Id", sessionId);
        }
        applyConnectorAuthAndHeaders(rb, conn);

        boolean expectRpcResponse = parseJsonObjectSafe(jsonBody).has("id");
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
                        ? readSsePayloadFromSource(resp.body().source(), AiWebSearchClient.MAX_RESPONSE_BYTES)
                        : readBoundedBody(resp.body());
                throw new IOException("MCP HTTP " + resp.code()
                        + (errRaw.isEmpty() ? "" : (": " + (errRaw.length() > 120 ? errRaw.substring(0, 120) : errRaw))));
            }
            if (!expectRpcResponse && isSse) {
                return new McpHttpResult("", sid);
            }
            String payload = isSse
                    ? readSsePayloadFromSource(resp.body().source(), AiWebSearchClient.MAX_RESPONSE_BYTES)
                    : extractJsonPayloadFromHttpBody(readBoundedBody(resp.body()), contentType);
            return new McpHttpResult(payload, sid);
        }
    }

    private static void applyConnectorAuthAndHeaders(Request.Builder rb, AiToolConnector conn) {
        if (conn.apiKey != null && !conn.apiKey.trim().isEmpty()
                && !com.magiii.televipnext.features.ai.core.AiKeyStore.isProtected(conn.apiKey)) {
            rb.header("Authorization", "Bearer " + conn.apiKey.trim());
        }
        AiHttpClient.applyExtraHeaders(rb, conn.extraHeadersJson);
    }

    private static String readBoundedBody(ResponseBody body) throws IOException {
        if (body == null) return "";
        return AiHttpClient.readBoundedBody(body, AiWebSearchClient.MAX_RESPONSE_BYTES);
    }

    private static void checkJsonRpcError(JsonObject root) throws IOException {
        if (root.has("error") && root.get("error").isJsonObject()) {
            JsonObject err = root.getAsJsonObject("error");
            String msg = getStr(err, "message");
            throw new IOException("MCP error: " + (!msg.isEmpty() ? msg : GSON.toJson(err)));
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

    private static String getStr(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) return "";
        JsonElement el = obj.get(key);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString().trim() : "";
    }
}
