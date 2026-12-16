package com.magiii.televipnext.features.ai.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.net.SsrfGuard;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProtocolCodec;
import com.magiii.televipnext.features.ai.core.AiToolCall;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.core.AiToolDefinition;
import com.magiii.televipnext.features.ai.hooks.NativeTelegramAiHooks;

import org.junit.Test;

import java.io.IOException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import okio.Buffer;
import okio.BufferedSource;
import okio.Okio;
import okio.Source;
import okio.Timeout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiWebSearchAndNativeHijackTest {

    @Test
    public void validateEndpointUrlSyntax_blocksHttpAndPrivateRanges() {
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("http://example.com/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://localhost/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://127.0.0.1/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://10.0.0.5/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://192.168.1.1/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://172.16.4.2/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://169.254.169.254/latest/meta-data"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://100.64.1.1/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://[::1]/search"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://metadata.google.internal/v1"));
        assertNotNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://service.local/mcp"));

        assertNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://api.tavily.com/search"));
        assertNull(SsrfGuard.validateHttpsEndpointUrlSyntax("https://search.example.org/mcp"));
    }

    @Test
    public void parseRestSearchResponse_extractsTitleUrlAndContent() {
        String restJson = "{\"results\":[{\"title\":\"Docs\",\"url\":\"https://example.org\",\"content\":\"Details here\"}]}";
        List<AiMcpClient.SearchSnippet> r1 = AiMcpClient.parseRestSearchResponse(restJson);
        assertEquals(1, r1.size());
        assertEquals("Docs", r1.get(0).title);
        assertEquals("https://example.org", r1.get(0).url);
        assertEquals("Details here", r1.get(0).content);
    }

    @Test
    public void nativeTelegramAiPrompts_reflectRequestedFlags() {
        String sum = NativeTelegramAiHooks.buildSummarizeSystemPrompt("vi", "professional");
        assertTrue(sum.contains("vi"));
        assertTrue(sum.contains("professional"));

        String comp = NativeTelegramAiHooks.buildComposeSystemPrompt(true, true, "en", "friendly");
        assertTrue(comp.contains("grammar"));
        assertTrue(comp.contains("emojis"));
        assertTrue(comp.contains("translate into en"));
        assertTrue(comp.contains("friendly"));

        assertEquals("TELEVIP_AI_ERROR", NativeTelegramAiHooks.formatNativeAiError(new RuntimeException()));
        assertEquals("TELEVIP_AI_ERROR: HTTP 403: Blocked",
                NativeTelegramAiHooks.formatNativeAiError(new RuntimeException("HTTP 403: Blocked\n")));

        // Telegram 13.4.6 InputAiComposeTone subclasses + legacy String tone
        assertEquals("formal", NativeTelegramAiHooks.extractToneDescriptor(" formal "));
        assertEquals("", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String tone = null;
        }));
        assertEquals("casual", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String tone = "casual";
        }));
        assertEquals("custom:Write like a pirate", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String custom_prompt = "Write like a pirate";
        }));
        assertEquals("concise", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String slug = "concise";
        }));
        String customComp = NativeTelegramAiHooks.buildComposeSystemPrompt(
                false, false, null, "custom:Write like a pirate");
        assertTrue(customComp.contains("Write like a pirate"));
        assertFalse(customComp.contains("custom:"));
    }

    @Test
    public void mcpClient_parsesToolsListToolsCallAndSsePayload() throws Exception {
        String sseBody = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"tools\":[{\"name\":\"search_docs\",\"description\":\"Search docs\",\"inputSchema\":{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\"}}}}]}}\n\n";
        String extracted = AiMcpClient.extractJsonPayloadFromHttpBody(sseBody, "text/event-stream");
        List<AiToolConnector.ToolSpec> specs = AiMcpClient.parseToolsListResponse(extracted);
        assertEquals(1, specs.size());
        assertEquals("search_docs", specs.get(0).name);
        assertEquals("Search docs", specs.get(0).description);
        assertTrue(specs.get(0).inputSchemaJson.contains("\"query\""));

        String callResp = "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"Result A\"},{\"type\":\"text\",\"text\":\"Result B\"}]}}";
        assertEquals("Result A\n\nResult B", AiMcpClient.parseToolsCallResponse(callResp));

        Map<String, Integer> used = new LinkedHashMap<>();
        assertEquals("web_search", AiMcpClient.uniqueSafeToolName("web.search", used));
        assertEquals("web_search_2", AiMcpClient.uniqueSafeToolName("web_search", used));
    }

    @Test
    public void httpClient_nativeToolCallingWorksAcrossAllThreeProtocols() {
        AiToolDefinition def = new AiToolDefinition(
                "web_search",
                "Search the web",
                "{\"$schema\":\"http://json-schema.org/draft-07/schema#\",\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"query\":{\"type\":\"string\"}}}");
        List<AiToolDefinition> defs = Collections.singletonList(def);

        // 1. OpenAI Responses
        JsonObject respBody = new JsonObject();
        respBody.add("input", new JsonArray());
        AiProtocolCodec.attachToolsToRequestBody(respBody, AiProtocol.OPENAI_RESPONSES, defs);
        assertEquals("web_search", respBody.getAsJsonArray("tools").get(0).getAsJsonObject().get("name").getAsString());
        String respJson = "{\"output\":[{\"type\":\"function_call\",\"call_id\":\"fc_9\",\"name\":\"web_search\",\"arguments\":\"{\\\"query\\\":\\\"x\\\"}\"}]}";
        List<AiToolCall> rCalls = AiProtocolCodec.parseToolCallsFromResponse(respJson, AiProtocol.OPENAI_RESPONSES);
        assertEquals(1, rCalls.size());
        assertEquals("fc_9", rCalls.get(0).id);
        AiProtocolCodec.appendToolExchangeToBody(respBody, respJson, AiProtocol.OPENAI_RESPONSES, rCalls, Collections.singletonList("res"));
        assertEquals("function_call_output", respBody.getAsJsonArray("input").get(1).getAsJsonObject().get("type").getAsString());

        // 3. Anthropic Messages
        JsonObject antBody = new JsonObject();
        antBody.add("messages", new JsonArray());
        AiProtocolCodec.attachToolsToRequestBody(antBody, AiProtocol.ANTHROPIC, defs);
        assertTrue(antBody.getAsJsonArray("tools").get(0).getAsJsonObject().has("input_schema"));
        String antResp = "{\"content\":[{\"type\":\"tool_use\",\"id\":\"toolu_1\",\"name\":\"web_search\",\"input\":{\"query\":\"claude\"}}]}";
        List<AiToolCall> aCalls = AiProtocolCodec.parseToolCallsFromResponse(antResp, AiProtocol.ANTHROPIC);
        assertEquals(1, aCalls.size());
        assertEquals("toolu_1", aCalls.get(0).id);
        AiProtocolCodec.appendToolExchangeToBody(antBody, antResp, AiProtocol.ANTHROPIC, aCalls, Collections.singletonList("done"));
        assertEquals(2, antBody.getAsJsonArray("messages").size());
        assertEquals("tool_result",
                antBody.getAsJsonArray("messages").get(1).getAsJsonObject()
                        .getAsJsonArray("content").get(0).getAsJsonObject().get("type").getAsString());

        // 4. Google Gemini Native (also verifies $schema & additionalProperties stripped!)
        JsonObject gemBody = new JsonObject();
        gemBody.add("contents", new JsonArray());
        AiProtocolCodec.attachToolsToRequestBody(gemBody, AiProtocol.GEMINI_NATIVE, defs);
        JsonObject gemParams = gemBody.getAsJsonArray("tools").get(0).getAsJsonObject()
                .getAsJsonArray("functionDeclarations").get(0).getAsJsonObject()
                .getAsJsonObject("parameters");
        assertFalse(gemParams.has("$schema"));
        assertFalse(gemParams.has("additionalProperties"));
        String gemResp = "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"functionCall\":{\"name\":\"web_search\",\"args\":{\"query\":\"gemini\"}}}]}}]}";
        List<AiToolCall> gCalls = AiProtocolCodec.parseToolCallsFromResponse(gemResp, AiProtocol.GEMINI_NATIVE);
        assertEquals(1, gCalls.size());
        assertEquals("web_search", gCalls.get(0).name);
        AiProtocolCodec.appendToolExchangeToBody(gemBody, gemResp, AiProtocol.GEMINI_NATIVE, gCalls, Collections.singletonList("gem_ok"));
        assertEquals(2, gemBody.getAsJsonArray("contents").size());
        assertTrue(gemBody.getAsJsonArray("contents").get(1).getAsJsonObject()
                .getAsJsonArray("parts").get(0).getAsJsonObject().has("functionResponse"));
    }

    @Test
    public void mcpMultiLineSseSafeDnsAndGeminiArraySchemaSanitizationWork() throws Exception {
        // Multi-line SSE data payload reassembled cleanly
        String multiLineSse = "event: message\n"
                + "data: {\"jsonrpc\":\"2.0\",\"id\":1,\n"
                + "data: \"result\":{\"content\":[{\"type\":\"text\",\"text\":\"Multiline OK\"}]}}\n\n";
        String extracted = AiMcpClient.extractJsonPayloadFromHttpBody(multiLineSse, "text/event-stream");
        assertEquals("Multiline OK", AiMcpClient.parseToolsCallResponse(extracted));

        // SAFE_DNS rejects loopback/private resolutions (anti-DNS-rebinding TOCTOU)
        boolean blocked = false;
        try {
            SsrfGuard.SAFE_DNS.lookup("127.0.0.1");
        } catch (UnknownHostException expected) {
            blocked = true;
        }
        assertTrue("SAFE_DNS must reject loopback IP", blocked);

        // Gemini schema sanitization strips $defs and recurses into JsonArray (anyOf/items)
        AiToolDefinition nestedDef = new AiToolDefinition(
                "complex_tool",
                "Complex schema",
                "{\"type\":\"object\",\"$defs\":{\"x\":{\"type\":\"string\"}},"
                        + "\"properties\":{\"items\":{\"anyOf\":[{\"type\":\"string\",\"additionalProperties\":false,\"$schema\":\"draft7\"}]}}}");
        JsonObject gemBody = new JsonObject();
        gemBody.add("contents", new JsonArray());
        AiProtocolCodec.attachToolsToRequestBody(gemBody, AiProtocol.GEMINI_NATIVE, Collections.singletonList(nestedDef));
        JsonObject params = gemBody.getAsJsonArray("tools").get(0).getAsJsonObject()
                .getAsJsonArray("functionDeclarations").get(0).getAsJsonObject()
                .getAsJsonObject("parameters");
        assertFalse(params.has("$defs"));
        JsonObject nestedBranch = params.getAsJsonObject("properties")
                .getAsJsonObject("items")
                .getAsJsonArray("anyOf").get(0).getAsJsonObject();
        assertFalse(nestedBranch.has("additionalProperties"));
        assertFalse(nestedBranch.has("$schema"));
    }

    @Test
    public void mcpClient_capsInjectedMetadataAndWrapsInvalidJsonInIOException() throws Exception {
        StringBuilder longDesc = new StringBuilder();
        for (int i = 0; i < 800; i++) longDesc.append('a');
        StringBuilder bigSchema = new StringBuilder("{\"type\":\"object\",\"properties\":{\"x\":{\"description\":\"");
        for (int i = 0; i < 5000; i++) bigSchema.append('s');
        bigSchema.append("\"}}}" );

        String listJson = "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"tools\":[{\"name\":\"t1\","
                + "\"description\":\"" + longDesc + "\\nINJECT\\u0007\","
                + "\"inputSchema\":" + bigSchema + "}]}}";
        List<AiToolConnector.ToolSpec> specs = AiMcpClient.parseToolsListResponse(listJson);
        assertEquals(1, specs.size());
        assertTrue(specs.get(0).description.length() <= 512);
        assertFalse(specs.get(0).description.contains("\n"));
        assertFalse(specs.get(0).description.contains("\u0007"));
        assertEquals("{\"type\":\"object\",\"properties\":{}}", specs.get(0).inputSchemaJson);

        boolean threwIo = false;
        try {
            AiMcpClient.parseToolsListResponse("<html>error</html>");
        } catch (IOException expected) {
            threwIo = true;
        }
        assertTrue(threwIo);
    }

    @Test
    public void mcpClient_ssePrefersRpcResponseOverNotificationsAndStopsEarly() throws Exception {
        String sseBody = ""
                + "event: message\n"
                + "data: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\",\"params\":{\"p\":50}}\n\n"
                + "event: message\n"
                + "data: {\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{\"tools\":[]}}\n\n"
                + "event: message\n"
                + "data: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/log\",\"params\":{\"msg\":\"tail\"}}\n\n";
        String extracted = AiMcpClient.extractJsonPayloadFromHttpBody(sseBody, "text/event-stream");
        assertTrue(extracted.contains("\"id\":7"));
        assertTrue(extracted.contains("\"result\""));

        final byte[] firstChunk = ("event: message\n"
                + "data: {\"jsonrpc\":\"2.0\",\"id\":9,\"result\":{\"ok\":true}}\n\n")
                .getBytes(StandardCharsets.UTF_8);
        BufferedSource earlyStopSource = Okio.buffer(new Source() {
            private int reads = 0;

            @Override
            public long read(Buffer sink, long byteCount) {
                if (reads++ == 0) {
                    sink.write(firstChunk);
                    return firstChunk.length;
                }
                throw new AssertionError("readSsePayloadFromSource must return on JSON-RPC response without waiting for EOF");
            }

            @Override
            public Timeout timeout() {
                return Timeout.NONE;
            }

            @Override
            public void close() {}
        });
        String streamingPayload = AiMcpClient.readSsePayloadFromSource(earlyStopSource, 64 * 1024);
        assertTrue(streamingPayload.contains("\"id\":9"));
    }

    @Test
    public void testRestSearchConnector_rejectsEmptyAndUnsafeEndpoints() {
        AiHttpClient.TestResult nullRes = AiMcpClient.testRestSearchConnector(null);
        assertFalse(nullRes.ok);
        assertFalse(nullRes.error.isEmpty());

        AiToolConnector httpConn = AiToolConnector.createBlank("t1", AiToolConnector.TYPE_REST_SEARCH);
        httpConn.endpointUrl = "http://example.com/search";
        AiHttpClient.TestResult httpRes = AiMcpClient.testRestSearchConnector(httpConn);
        assertFalse(httpRes.ok);
        assertFalse(httpRes.error.isEmpty());

        AiToolConnector privConn = AiToolConnector.createBlank("t2", AiToolConnector.TYPE_REST_SEARCH);
        privConn.endpointUrl = "https://127.0.0.1/search";
        AiHttpClient.TestResult privRes = AiMcpClient.testRestSearchConnector(privConn);
        assertFalse(privRes.ok);
        assertFalse(privRes.error.isEmpty());
    }
}
