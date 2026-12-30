package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import okio.Buffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiCoreTest {

    @After
    public void tearDown() {
        AiConfig.resetForTests(null);
    }

    private static AiResolvedModel makeResolved(String provId, String provName, AiProtocol proto, String modelId) {
        AiProvider p = AiProvider.createBlank(provId, proto);
        p.name = provName;
        p.apiKeys = "sk-test-key";
        AiModelEntry m = AiModelEntry.create(modelId);
        p.upsertModel(m);
        p.normalize();
        return new AiResolvedModel(p, m);
    }

    @Test
    public void modelUtil_filtersNonTextModelsAndNormalizesStandardUrls() {
        assertTrue(AiModelUtil.isLocalUrl("http://127.0.0.1:11434/v1"));
        assertTrue(AiModelUtil.isLocalUrl("http://localhost:1234/v1"));
        assertTrue(AiModelUtil.isLocalUrl("http://192.168.1.50:11434/v1"));
        assertTrue(AiModelUtil.isLocalUrl("http://10.0.0.8:8080/v1"));
        assertTrue(AiModelUtil.isLocalUrl("http://172.16.4.2:11434/v1"));
        assertTrue(AiModelUtil.isLocalUrl("http://macbook.local:11434/v1"));
        assertFalse(AiModelUtil.isLocalUrl("https://api.openai.com/v1"));
        // Public hostnames must not pass the local-only guard by prefix.
        assertFalse(AiModelUtil.isLocalUrl("https://127.attacker.com/v1"));
        assertFalse(AiModelUtil.isLocalUrl("https://10.attacker.com/v1"));
        assertFalse(AiModelUtil.isLocalUrl("https://192.168.attacker.com/v1"));
        assertFalse(AiModelUtil.isLocalUrl("https://172.16.attacker.com/v1"));
        assertFalse(AiModelUtil.isLocalUrl("http://172.32.0.1:11434/v1"));
        assertFalse(AiModelUtil.isLocalUrl("http://8.8.8.8:11434/v1"));
        // Reject leading-zero octal-ambiguous octets and non-ASCII digits.
        assertTrue(AiModelUtil.isLocalUrl("http://0.0.0.0:11434/v1"));
        assertFalse(AiModelUtil.isLocalUrl("http://010.0.0.1:11434/v1"));
        assertFalse(AiModelUtil.isLocalUrl("http://012.0.0.1:11434/v1"));
        assertFalse(AiModelUtil.isLocalUrl("http://127.0.0.01:11434/v1"));
        assertFalse(AiModelUtil.isLocalUrl("http://\u0661\u0662\u0667.0.0.1:11434/v1"));

        assertTrue(AiModelUtil.isTextGenerationModel("gpt-4.1-mini"));
        assertTrue(AiModelUtil.isTextGenerationModel("gemini-2.5-flash"));
        assertTrue(AiModelUtil.isTextGenerationModel("claude-sonnet-4-5"));
        assertFalse(AiModelUtil.isTextGenerationModel("whisper-large-v3-turbo"));
        assertFalse(AiModelUtil.isTextGenerationModel("text-embedding-3-large"));
        assertFalse(AiModelUtil.isTextGenerationModel("flux-1.1-pro"));
        assertFalse(AiModelUtil.isTextGenerationModel("omni-moderation-latest"));

        assertEquals("https://api.openai.com/v1",
                AiModelUtil.normalizeBaseUrl("https://api.openai.com/v1/responses/", AiProtocol.OPENAI_RESPONSES));
        assertEquals("https://api.anthropic.com/v1",
                AiModelUtil.normalizeBaseUrl("https://api.anthropic.com/v1/messages/", AiProtocol.ANTHROPIC));
        assertEquals("https://generativelanguage.googleapis.com/v1beta",
                AiModelUtil.normalizeBaseUrl("https://generativelanguage.googleapis.com/v1beta/openai", AiProtocol.GEMINI_NATIVE));
    }

    @Test
    public void httpClient_strictSdkSpecDefaultsOmitOptionalFields() {
        AiRequest minimal = AiRequest.builder()
                .systemPrompt("Be concise")
                .userText("Hello")
                .build();

        AiResolvedModel resp = makeResolved("p1", "OpenAI", AiProtocol.OPENAI_RESPONSES, "any-future-model");
        JsonObject rBody = AiProtocolCodec.buildRequestBody(resp, AiProtocol.OPENAI_RESPONSES, minimal, false, true);
        assertFalse(rBody.has("temperature"));
        assertFalse(rBody.has("max_output_tokens"));
        assertFalse(rBody.has("reasoning"));

        AiResolvedModel claude = makeResolved("p2", "Anthropic", AiProtocol.ANTHROPIC, "any-claude-model");
        JsonObject aBody = AiProtocolCodec.buildRequestBody(claude, AiProtocol.ANTHROPIC, minimal, false, true);
        assertEquals(4096, aBody.get("max_tokens").getAsInt());
        assertFalse(aBody.has("thinking"));
        assertFalse(aBody.has("temperature"));

        AiResolvedModel gemini = makeResolved("p3", "Gemini", AiProtocol.GEMINI_NATIVE, "any-gemini-model");
        JsonObject gBody = AiProtocolCodec.buildRequestBody(gemini, AiProtocol.GEMINI_NATIVE, minimal, false, true);
        assertFalse(gBody.has("generationConfig"));
    }

    @Test
    public void httpClient_explicitParamsStreamingUsageAndApiCapabilitiesAcrossThreeProtocols() throws Exception {
        AiRequest explicit = AiRequest.builder()
                .systemPrompt("Be concise")
                .addMessage(AiMessage.userWithImage("What is this?", "AAAA", "image/jpeg"))
                .temperature(0.4f)
                .reasoning(AiModelEntry.REASONING_MEDIUM)
                .maxTokens(512)
                .build();

        // 1. OpenAI Responses (/responses)
        AiResolvedModel respModel = makeResolved("p1", "Responses", AiProtocol.OPENAI_RESPONSES, "gpt-5-mini");
        JsonObject rBody = AiProtocolCodec.buildRequestBody(respModel, AiProtocol.OPENAI_RESPONSES, explicit, false, true);
        assertEquals("Be concise", rBody.get("instructions").getAsString());
        assertEquals(512, rBody.get("max_output_tokens").getAsInt());
        assertEquals("medium", rBody.getAsJsonObject("reasoning").get("effort").getAsString());
        assertEquals(0.4f, rBody.get("temperature").getAsFloat(), 0.001f);
        assertEquals("https://api.openai.com/v1/responses",
                AiProtocolCodec.buildCompletionEndpointUrl(respModel.getBaseUrl(), AiProtocol.OPENAI_RESPONSES, respModel.getModelId(), true));

        AiResponse rRes = AiSseParser.parseNonStreamingResponse(
                "{\"output\":[{\"type\":\"reasoning\",\"summary\":[{\"type\":\"summary_text\",\"text\":\"plan step\"}]},{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"Resp OK\"}]}],\"usage\":{\"input_tokens\":8,\"output_tokens\":2}}",
                AiProtocol.OPENAI_RESPONSES, respModel, 90L);
        assertEquals("Resp OK", rRes.text);
        assertEquals("plan step", rRes.thinking);
        assertEquals(8, rRes.promptTokens);

        AiSseParser.SseDelta rReason = AiSseParser.parseSseData(
                "{\"type\":\"response.reasoning_summary_text.delta\",\"delta\":\"thinking...\"}",
                AiProtocol.OPENAI_RESPONSES);
        assertNotNull(rReason);
        assertEquals("thinking...", rReason.thinking);

        AiSseParser.SseDelta rUsage = AiSseParser.parseSseData(
                "{\"type\":\"response.completed\",\"response\":{\"usage\":{\"input_tokens\":22,\"output_tokens\":9}}}",
                AiProtocol.OPENAI_RESPONSES);
        assertNotNull(rUsage);
        assertEquals(22, rUsage.promptTokens);
        assertEquals(9, rUsage.completionTokens);

        // 2. Anthropic Claude (/messages)
        AiResolvedModel claude = makeResolved("p2", "Claude", AiProtocol.ANTHROPIC, "claude-sonnet-4-5");
        JsonObject aBody = AiProtocolCodec.buildRequestBody(claude, AiProtocol.ANTHROPIC, explicit, true, true);
        assertEquals("Be concise", aBody.get("system").getAsString());
        assertEquals("enabled", aBody.getAsJsonObject("thinking").get("type").getAsString());
        assertEquals(4096, aBody.getAsJsonObject("thinking").get("budget_tokens").getAsInt());
        assertTrue(aBody.get("max_tokens").getAsInt() > 4096);
        assertFalse(aBody.has("temperature"));
        assertEquals("https://api.anthropic.com/v1/messages",
                AiProtocolCodec.buildCompletionEndpointUrl(claude.getBaseUrl(), AiProtocol.ANTHROPIC, claude.getModelId(), true));

        AiResponse aRes = AiSseParser.parseNonStreamingResponse(
                "{\"content\":[{\"type\":\"thinking\",\"thinking\":\"step 1\"},{\"type\":\"text\",\"text\":\"Claude reply\"}],\"usage\":{\"input_tokens\":12,\"output_tokens\":4}}",
                AiProtocol.ANTHROPIC, claude, 150L);
        assertEquals("Claude reply", aRes.text);
        assertEquals("step 1", aRes.thinking);

        AiSseParser.SseDelta aUsageStart = AiSseParser.parseSseData(
                "{\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":31}}}",
                AiProtocol.ANTHROPIC);
        assertNotNull(aUsageStart);
        assertEquals(31, aUsageStart.promptTokens);

        AiSseParser.SseDelta aUsageEnd = AiSseParser.parseSseData(
                "{\"type\":\"message_delta\",\"usage\":{\"output_tokens\":19}}",
                AiProtocol.ANTHROPIC);
        assertNotNull(aUsageEnd);
        assertEquals(19, aUsageEnd.completionTokens);

        // 3. Google Gemini Native
        AiResolvedModel gemini = makeResolved("p3", "Gemini", AiProtocol.GEMINI_NATIVE, "gemini-2.5-flash");
        JsonObject gBody = AiProtocolCodec.buildRequestBody(gemini, AiProtocol.GEMINI_NATIVE, explicit, false, true);
        assertTrue(gBody.has("systemInstruction"));
        JsonObject genCfg = gBody.getAsJsonObject("generationConfig");
        assertEquals(512, genCfg.get("maxOutputTokens").getAsInt());
        assertEquals(4096, genCfg.getAsJsonObject("thinkingConfig").get("thinkingBudget").getAsInt());
        assertEquals(0.4f, genCfg.get("temperature").getAsFloat(), 0.001f);
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse",
                AiProtocolCodec.buildCompletionEndpointUrl(gemini.getBaseUrl(), AiProtocol.GEMINI_NATIVE, gemini.getModelId(), true));

        AiResponse gRes = AiSseParser.parseNonStreamingResponse(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"internal\"},{\"text\":\"Gemini reply\"}]}}],\"usageMetadata\":{\"promptTokenCount\":7,\"candidatesTokenCount\":3}}",
                AiProtocol.GEMINI_NATIVE, gemini, 80L);
        assertEquals("Gemini reply", gRes.text);
        assertEquals("internal", gRes.thinking);

        // 4. /models parser reads standard API metadata (zero model-name guessing)
        List<AiModelEntry> orEntries = AiProtocolCodec.parseModelEntriesResponse(
                "{\"data\":[{\"id\":\"custom/mystery-model\",\"name\":\"Mystery Model\",\"architecture\":{\"input_modalities\":[\"text\",\"image\",\"audio\"]},\"supported_parameters\":[\"tools\",\"reasoning\"]},{\"id\":\"openai/whisper-1\"}]}",
                AiProtocol.OPENAI_RESPONSES);
        assertEquals(2, orEntries.size());
        AiModelEntry mystery = orEntries.get(0);
        assertEquals("custom/mystery-model", mystery.id);
        assertEquals("Mystery Model", mystery.displayName);
        assertTrue(mystery.hasCapability(AiModelEntry.CAP_VISION));
        assertTrue(mystery.hasCapability(AiModelEntry.CAP_AUDIO));
        assertTrue(mystery.hasCapability(AiModelEntry.CAP_TOOLS));
        assertTrue(mystery.hasCapability(AiModelEntry.CAP_REASONING));

        List<AiModelEntry> geminiModels = AiProtocolCodec.parseModelEntriesResponse(
                "{\"models\":[{\"name\":\"models/gemini-2.5-flash\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/text-embedding-004\",\"supportedGenerationMethods\":[\"embedContent\"]},{\"name\":\"models/imagen-3.0\",\"supportedGenerationMethods\":[\"generateContent\"]}]}",
                AiProtocol.GEMINI_NATIVE);
        assertEquals(1, geminiModels.size());
        assertEquals("gemini-2.5-flash", geminiModels.get(0).id);

        // 6. Adaptive HTTP 400 error guard & error classification
        assertFalse(AiProtocolCodec.shouldRetryWithoutOptionalParams("{\"error\":{\"message\":\"User location is not supported\"}}"));
        assertFalse(AiProtocolCodec.shouldRetryWithoutOptionalParams("{\"error\":{\"message\":\"invalid_api_key\"}}"));
        assertTrue(AiProtocolCodec.shouldRetryWithoutOptionalParams("{\"error\":{\"message\":\"Unsupported parameter: temperature\"}}"));
        assertTrue(AiProtocolCodec.shouldRetryWithoutOptionalParams("{\"error\":{\"message\":\"Unknown field: stream_options\"}}"));

        AiHttpClient.HttpStatusException authErr = new AiHttpClient.HttpStatusException(401, "HTTP 401", "invalid_api_key", "p1");
        assertTrue(authErr.isAuthError());
        assertTrue(AiHttpClient.shouldFailoverToFallbackModel(authErr));

        AiHttpClient.HttpStatusException ctxErr = new AiHttpClient.HttpStatusException(400, "HTTP 400", "maximum context length exceeded", "p1");
        assertTrue(ctxErr.isContextLengthError());
        assertFalse(AiHttpClient.shouldFailoverToFallbackModel(ctxErr));

        AiProvider localProv = AiProvider.createBlank("local", AiProtocol.OPENAI_CHAT_COMPLETIONS);
        localProv.baseUrl = "http://127.0.0.1:11434/v1";
        localProv.upsertModel(AiModelEntry.create("llama3"));
        AiResolvedModel localModel = new AiResolvedModel(localProv, localProv.models.get(0));
        AiResolvedModel cloudModel = makeResolved("cloud", "OpenAI", AiProtocol.OPENAI_RESPONSES, "gpt-4.1");
        AiRequest plainReq = AiRequest.builder().userText("hi").build();
        AiRequest localOnlyReq = AiRequest.builder().userText("hi").localOnly(true).build();
        assertFalse(AiHttpClient.canFailoverTo(localModel, cloudModel, plainReq));
        assertFalse(AiHttpClient.canFailoverTo(cloudModel, cloudModel, localOnlyReq));
        assertTrue(AiHttpClient.canFailoverTo(localModel, localModel, localOnlyReq));
    }

    @Test
    public void aiConfig_providerToModelsRoutingFallbackRecentAndBackupRedaction() {
        // Native Telegram AI hijack is enabled by default
        AiConfig.State defaults = new AiConfig.State();
        assertTrue(defaults.replaceNativeTelegramAi);

        // Provider (1) -> Models (N) + Fallback + ToolConnector + Backup redaction/merge
        AiProvider multi = AiProvider.createBlank("prov_multi", AiProtocol.OPENAI_RESPONSES);
        multi.name = "OpenRouter";
        multi.apiKeys = "gsk_one, gsk_two\ngsk_one";
        assertEquals(Arrays.asList("gsk_one", "gsk_two"), multi.getApiKeyPool());
        AiModelEntry fast = AiModelEntry.create("gpt-4.1-mini", "GPT-4.1 Mini");
        fast.setCapability(AiModelEntry.CAP_VISION, true);
        AiModelEntry deep = AiModelEntry.create("claude-sonnet-4-5", "Claude Sonnet");
        deep.setCapability(AiModelEntry.CAP_REASONING, true);
        multi.upsertModel(fast);
        multi.upsertModel(deep);

        AiProvider backupProv = AiProvider.createBlank("prov_gem", AiProtocol.GEMINI_NATIVE);
        backupProv.name = "Gemini";
        backupProv.apiKeys = "AIza_secret_key";
        backupProv.upsertModel(AiModelEntry.create("gemini-2.5-flash"));

        AiToolConnector mcp = AiToolConnector.createBlank("tool_mcp");
        mcp.name = "Tavily MCP";
        mcp.endpointUrl = "https://mcp.example.org/mcp";
        mcp.apiKey = "tvly_secret_token";

        AiConfig.State aiState = new AiConfig.State();
        aiState.providers.add(multi);
        aiState.providers.add(backupProv);
        aiState.toolConnectors.add(mcp);
        aiState.taskRoutes.put(AiTaskSlot.DEFAULT_CHAT.id, new AiModelRef("prov_multi", "gpt-4.1-mini"));
        aiState.taskRoutes.put(AiTaskSlot.DEEP_SUMMARY.id, new AiModelRef("prov_multi", "claude-sonnet-4-5"));
        aiState.fallbackModel = new AiModelRef("prov_gem", "gemini-2.5-flash");
        aiState.normalize();

        AiResolvedModel primary = aiState.resolveModel(AiTaskSlot.DEFAULT_CHAT);
        assertNotNull(primary);
        assertEquals("gpt-4.1-mini", primary.getModelId());
        AiResolvedModel fb = aiState.resolveFallbackModel(primary);
        assertNotNull(fb);
        assertEquals("gemini-2.5-flash", fb.getModelId());
        assertNull(aiState.resolveFallbackModel(fb)); // never self-fallback

        // MRU recent models
        AiConfig.resetForTests(aiState);
        AiConfig.recordRecentModel(new AiModelRef("prov_multi", "claude-sonnet-4-5"));
        AiConfig.recordRecentModel(new AiModelRef("prov_gem", "gemini-2.5-flash"));
        List<AiResolvedModel> recents = AiConfig.getState().listRecentReadyModels();
        assertEquals(2, recents.size());
        assertEquals("gemini-2.5-flash", recents.get(0).getModelId());
        assertEquals("claude-sonnet-4-5", recents.get(1).getModelId());

        // Backup redaction strips BOTH provider keys and tool connector keys, then merge restores both
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put(Keys.AiSettings, true);
        snap.put(Keys.AiSettingsData, AiConfig.serializeForStorage(aiState));

        assertTrue(SettingsBackupCodec.hasStoredApiKeys(snap));
        SettingsBackupCodec.ExportOutcome redacted = SettingsBackupCodec.exportToJson(snap, "1.6.0", false);
        assertFalse(redacted.includesApiKeys);
        assertFalse(redacted.json.contains("gsk_one"));
        assertFalse(redacted.json.contains("AIza_secret_key"));
        assertFalse(redacted.json.contains("tvly_secret_token"));

        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(redacted.json);
        assertTrue(parsed.validFormat);
        assertNotNull(parsed.aiPlatform);
        assertFalse(parsed.aiPlatform.hasAnyApiKey());

        SettingsBackupCodec.ApplyPlan plan = SettingsBackupCodec.buildApplyPlan(parsed, snap, false);
        AiConfig.State merged = AiConfig.parseFromStorageJson((String) plan.valuesToWrite.get(Keys.AiSettingsData));
        assertNotNull(merged);
        assertEquals("gsk_one, gsk_two\ngsk_one", merged.findProviderById("prov_multi").apiKeys);
        assertEquals("AIza_secret_key", merged.findProviderById("prov_gem").apiKeys);
        assertEquals("tvly_secret_token", merged.findToolConnectorById("tool_mcp").apiKey);
    }

    @Test
    public void httpClient_parsesSseResponsesReturnedToNonStreamingCallsAndToolUnwrap() throws Exception {
        AiResolvedModel respModel = makeResolved("p1", "CodexRelay", AiProtocol.OPENAI_RESPONSES, "gpt-5.3-codex");

        // 1. OpenAI Responses SSE returned to a non-streaming call (exact bug report scenario!)
        String openAiSse = ""
                + "event: response.created\n"
                + "data: {\"type\":\"response.created\",\"response\":{\"id\":\"resp_1\",\"status\":\"in_progress\",\"error\":null}}\n\n"
                + "event: response.reasoning_summary_text.delta\n"
                + "data: {\"type\":\"response.reasoning_summary_text.delta\",\"delta\":\"Check grammar\"}\n\n"
                + "event: response.output_text.delta\n"
                + "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Hello \"}\n\n"
                + "event: response.output_text.delta\n"
                + "data: {\"type\":\"response.output_text.delta\",\"delta\":\"world!\"}\n\n"
                + "event: response.completed\n"
                + "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp_1\",\"status\":\"completed\",\"error\":null,\"usage\":{\"input_tokens\":14,\"output_tokens\":6}}}\n\n";

        assertTrue(AiSseParser.isSseResponseBody(openAiSse));
        assertFalse(AiSseParser.isSseResponseBody("{\"output_text\":\"hi\"}"));

        AiResponse parsed = AiSseParser.parseNonStreamingResponse(
                openAiSse, AiProtocol.OPENAI_RESPONSES, respModel, 120L);
        assertEquals("Hello world!", parsed.text);
        assertEquals("Check grammar", parsed.thinking);
        assertEquals(14, parsed.promptTokens);
        assertEquals(6, parsed.completionTokens);

        // 2. OpenRouter-style keepalive comment + response.completed without delta chunks
        String completedOnlySse = ""
                + ": OPENROUTER PROCESSING\n\n"
                + "event: response.completed\n"
                + "data: {\"type\":\"response.completed\",\"response\":{\"error\":null,\"output\":[{\"type\":\"reasoning\",\"summary\":[{\"type\":\"summary_text\",\"text\":\"step A\"}]},{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"Completed only\"}]}],\"usage\":{\"input_tokens\":9,\"output_tokens\":4}}}\n\n";
        AiResponse completedOnly = AiSseParser.parseNonStreamingResponse(
                completedOnlySse, AiProtocol.OPENAI_RESPONSES, respModel, 55L);
        assertEquals("Completed only", completedOnly.text);
        assertEquals("step A", completedOnly.thinking);
        assertEquals(9, completedOnly.promptTokens);
        assertEquals(4, completedOnly.completionTokens);

        // 3. response.output_text.done fallback when relay skips delta & response.completed
        String doneOnlySse = "event: response.output_text.done\ndata: {\"type\":\"response.output_text.done\",\"text\":\"Done text\"}\n\n";
        AiResponse doneOnly = AiSseParser.parseNonStreamingResponse(
                doneOnlySse, AiProtocol.OPENAI_RESPONSES, respModel, 40L);
        assertEquals("Done text", doneOnly.text);

        // 4. SSE response.failed error event throws clean IOException with upstream message
        String failedSse = "event: response.failed\ndata: {\"type\":\"response.failed\",\"response\":{\"error\":{\"message\":\"Upstream quota exceeded\"}}}\n\n";
        boolean threwFailed = false;
        try {
            AiSseParser.parseNonStreamingResponse(failedSse, AiProtocol.OPENAI_RESPONSES, respModel, 30L);
        } catch (IOException ioe) {
            threwFailed = ioe.getMessage() != null && ioe.getMessage().contains("Upstream quota exceeded");
        }
        assertTrue("Expected IOException with upstream error message", threwFailed);

        // 5. Anthropic & Gemini SSE returned to non-streaming call
        AiResolvedModel claude = makeResolved("p2", "Claude", AiProtocol.ANTHROPIC, "claude-sonnet-4-5");
        String anthropicSse = ""
                + "event: message_start\n"
                + "data: {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":11}}}\n\n"
                + "event: content_block_delta\n"
                + "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"ponder\"}}\n\n"
                + "event: content_block_delta\n"
                + "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Anthropic SSE OK\"}}\n\n"
                + "event: message_delta\n"
                + "data: {\"type\":\"message_delta\",\"usage\":{\"output_tokens\":5}}\n\n";
        AiResponse antRes = AiSseParser.parseNonStreamingResponse(
                anthropicSse, AiProtocol.ANTHROPIC, claude, 70L);
        assertEquals("Anthropic SSE OK", antRes.text);
        assertEquals("ponder", antRes.thinking);
        assertEquals(11, antRes.promptTokens);
        assertEquals(5, antRes.completionTokens);

        AiResolvedModel gemini = makeResolved("p3", "Gemini", AiProtocol.GEMINI_NATIVE, "gemini-2.5-flash");
        String geminiSse = ""
                + "data: {\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"idea\"}]}}]}\n\n"
                + "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Gemini SSE OK\"}]}}],\"usageMetadata\":{\"promptTokenCount\":7,\"candidatesTokenCount\":3}}\n\n";
        AiResponse gemRes = AiSseParser.parseNonStreamingResponse(
                geminiSse, AiProtocol.GEMINI_NATIVE, gemini, 60L);
        assertEquals("Gemini SSE OK", gemRes.text);
        assertEquals("idea", gemRes.thinking);
        assertEquals(7, gemRes.promptTokens);
        assertEquals(3, gemRes.completionTokens);

        // 6. unwrapSseToResponseJson preserves function_call tool calls for streamWithTools
        String toolSse = ""
                + "event: response.completed\n"
                + "data: {\"type\":\"response.completed\",\"response\":{\"error\":null,\"output\":[{\"type\":\"function_call\",\"call_id\":\"call_7\",\"name\":\"web_search\",\"arguments\":\"{\\\"query\\\":\\\"test\\\"}\"}]}}\n\n";
        String unwrapped = AiSseParser.unwrapSseToResponseJson(toolSse, AiProtocol.OPENAI_RESPONSES);
        List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(unwrapped, AiProtocol.OPENAI_RESPONSES);
        assertEquals(1, calls.size());
        assertEquals("call_7", calls.get(0).id);
        assertEquals("web_search", calls.get(0).name);

        // 7. Stream-required HTTP 400/403 classification must never poison optional-param retry cache
        String[] streamRequiredSamples = {
                "{\"detail\":\"Stream must be set to true\"}",
                "{\"error\":\"\\\"stream\\\": true is required\"}",
                "\"stream\": true is required",
                "{\"error\":\"You must stream this request\"}",
                "{\"error\":\"This model only support stream\"}",
                "{\"error\":\"Streaming only\"}",
                "{\"error\":\"Unsupported non-stream mode\"}",
                "{\"msg\":\"不支持非流请求\"}",
                "{\"msg\":\"请使用流式输出\"}",
                "{\"msg\":\"仅支持流式\"}",
                "{\"error\":\"Stream is required for this model\"}",
                "{\"error\":\"禁止无头批处理请求\"}"
        };
        for (String sample : streamRequiredSamples) {
            assertTrue("Expected stream-required match: " + sample, AiSseParser.isStreamRequiredError(sample));
            assertTrue(AiSseParser.isStreamRequiredHttpStatus(400, sample));
            assertTrue(AiSseParser.isStreamRequiredHttpStatus(403, sample));
            assertFalse(AiSseParser.isStreamRequiredHttpStatus(401, sample));
            assertFalse(AiSseParser.isStreamRequiredHttpStatus(500, sample));
            assertFalse(AiProtocolCodec.shouldRetryWithoutOptionalParams(sample));
        }
        assertFalse(AiSseParser.isStreamRequiredHttpStatus(403, "{\"error\":{\"message\":\"Invalid API key\"}}"));
    }

    @Test
    public void aiConfig_defaultContextMessagesDefaultsAndClamps() {
        AiConfig.State def = new AiConfig.State();
        assertEquals(20, def.defaultContextMessages);

        def.defaultContextMessages = 42;
        assertEquals(42, def.copy().defaultContextMessages);

        String json = AiConfig.serializeForStorage(def);
        AiConfig.State roundTrip = AiConfig.parseFromStorageJson(json);
        assertEquals(42, roundTrip.defaultContextMessages);

        AiConfig.State low = new AiConfig.State();
        low.defaultContextMessages = -5;
        low.normalize();
        assertEquals(0, low.defaultContextMessages);

        AiConfig.State mid = new AiConfig.State();
        mid.defaultContextMessages = 250;
        mid.normalize();
        assertEquals(250, mid.defaultContextMessages);

        AiConfig.State high = new AiConfig.State();
        high.defaultContextMessages = 999;
        high.normalize();
        assertEquals(500, high.defaultContextMessages);
    }

    @Test
    public void sseAndProtocol_handleGeminiNullContentAndReasoningContinuity() throws Exception {
        String geminiNullContentSse = ""
                + "data: {\"candidates\":[{\"content\":null,\"finishReason\":\"STOP\"}],\"usageMetadata\":{\"promptTokenCount\":9,\"candidatesTokenCount\":4}}\n\n";
        String unwrappedGem = AiSseParser.unwrapSseToResponseJson(geminiNullContentSse, AiProtocol.GEMINI_NATIVE);
        assertTrue(unwrappedGem.contains("\"promptTokenCount\":9"));

        AiSseParser.SseDelta gemDelta = AiSseParser.parseSseData(
                "{\"candidates\":[{\"content\":null}],\"usageMetadata\":{\"promptTokenCount\":12,\"candidatesTokenCount\":5}}",
                AiProtocol.GEMINI_NATIVE);
        assertNotNull(gemDelta);
        assertEquals(12, gemDelta.promptTokens);
        assertEquals(5, gemDelta.completionTokens);
        assertEquals("", gemDelta.content);

        JsonObject gemWork = new JsonObject();
        gemWork.add("contents", new JsonArray());
        AiProtocolCodec.appendToolExchangeToBody(
                gemWork,
                "{\"candidates\":[{\"content\":null}]}",
                AiProtocol.GEMINI_NATIVE,
                Collections.singletonList(new AiToolCall("call_g1", "lookup", "{\"k\":1}")),
                Collections.singletonList("{\"v\":2}"));
        assertEquals(1, gemWork.getAsJsonArray("contents").size());

        JsonObject respWork = new JsonObject();
        respWork.add("input", new JsonArray());
        String respOutJson = "{\"output\":["
                + "{\"type\":\"reasoning\",\"id\":\"rs_1\",\"encrypted_content\":\"enc_abc\"},"
                + "{\"type\":\"function_call\",\"call_id\":\"call_r1\",\"name\":\"search\",\"arguments\":\"{\\\"q\\\":\\\"hi\\\"}\"}"
                + "]}";
        AiProtocolCodec.appendToolExchangeToBody(
                respWork,
                respOutJson,
                AiProtocol.OPENAI_RESPONSES,
                Collections.singletonList(new AiToolCall("call_r1", "search", "{\"q\":\"hi\"}")),
                Collections.singletonList("ok"));
        JsonArray respInput = respWork.getAsJsonArray("input");
        assertEquals(3, respInput.size());
        assertEquals("reasoning", respInput.get(0).getAsJsonObject().get("type").getAsString());
        assertEquals("enc_abc", respInput.get(0).getAsJsonObject().get("encrypted_content").getAsString());
        assertEquals("function_call", respInput.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals("function_call_output", respInput.get(2).getAsJsonObject().get("type").getAsString());
    }

    @Test
    public void toolLoopAndHttpClient_optionalParamStrippingFailoverAndBoundedLine() throws Exception {
        JsonObject anthropicBody = new JsonObject();
        anthropicBody.addProperty("temperature", 0.5);
        anthropicBody.addProperty("reasoning_effort", "high");
        anthropicBody.addProperty("max_tokens", 1024);
        AiProtocolCodec.stripOptionalParamsFromBody(anthropicBody, AiProtocol.ANTHROPIC);
        assertFalse(anthropicBody.has("temperature"));
        assertFalse(anthropicBody.has("reasoning_effort"));
        assertEquals(1024, anthropicBody.get("max_tokens").getAsInt());

        JsonObject chatBody = new JsonObject();
        chatBody.addProperty("temperature", 0.5);
        chatBody.addProperty("reasoning_effort", "medium");
        chatBody.addProperty("max_tokens", 2048);
        AiProtocolCodec.stripOptionalParamsFromBody(chatBody, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        assertFalse(chatBody.has("reasoning_effort"));
        assertFalse(chatBody.has("max_tokens"));

        assertFalse(AiHttpClient.shouldFailoverToFallbackModel(new IOException("Cancelled")));
        assertFalse(AiHttpClient.shouldFailoverToFallbackModel(new IOException("Canceled")));
        assertFalse(AiHttpClient.shouldFailoverToFallbackModel(new IOException("AI request interrupted")));
        assertTrue(AiHttpClient.shouldFailoverToFallbackModel(new java.net.SocketTimeoutException("read timed out")));

        Buffer exactAndTail = new Buffer().write("abcde\nxy".getBytes(StandardCharsets.UTF_8));
        assertEquals("abcde", AiHttpClient.readBoundedUtf8Line(exactAndTail, 5));
        assertEquals("xy", AiHttpClient.readBoundedUtf8Line(exactAndTail, 5));
        assertNull(AiHttpClient.readBoundedUtf8Line(exactAndTail, 5));

        Buffer overLimit = new Buffer().write("abcdef\n".getBytes(StandardCharsets.UTF_8));
        boolean threwOver = false;
        try {
            AiHttpClient.readBoundedUtf8Line(overLimit, 5);
        } catch (IOException expected) {
            threwOver = true;
        }
        assertTrue(threwOver);
    }

    @Test
    public void sttSlotNeverInheritsNonSttChatModelAndAnthropicSignatureDeltaPreserved() throws Exception {
        // Chat-only OpenAI/DeepSeek model must NOT be picked for AUDIO_STT automatically
        AiProvider deepseek = AiProvider.createBlank("prov_ds", AiProtocol.OPENAI_CHAT_COMPLETIONS);
        deepseek.name = "DeepSeek";
        deepseek.apiKeys = "sk-ds";
        deepseek.upsertModel(AiModelEntry.create("deepseek-chat"));
        AiConfig.State st = new AiConfig.State();
        st.providers.add(deepseek);
        st.normalize();
        assertNull(st.resolveModel(AiTaskSlot.AUDIO_STT));

        // Adding Whisper or Gemini makes AUDIO_STT resolve automatically to the STT-capable model
        AiModelEntry whisper = AiModelEntry.create("whisper-1");
        deepseek.upsertModel(whisper);
        st.normalize();
        AiResolvedModel stt = st.resolveModel(AiTaskSlot.AUDIO_STT);
        assertNotNull(stt);
        assertEquals("whisper-1", stt.getModelId());

        // Anthropic SSE unwrap preserves signature_delta on thinking blocks
        String anthropicThinkingSse = ""
                + "event: content_block_start\n"
                + "data: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"thinking\",\"thinking\":\"\"}}\n\n"
                + "event: content_block_delta\n"
                + "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"step 1\"}}\n\n"
                + "event: content_block_delta\n"
                + "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"signature_delta\",\"signature\":\"sig_abc123\"}}\n\n"
                + "event: content_block_start\n"
                + "data: {\"type\":\"content_block_start\",\"index\":1,\"content_block\":{\"type\":\"tool_use\",\"id\":\"toolu_9\",\"name\":\"search\"}}\n\n"
                + "event: content_block_delta\n"
                + "data: {\"type\":\"content_block_delta\",\"index\":1,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"q\\\":\\\"hi\\\"}\"}}\n\n";
        String unwrapped = AiSseParser.unwrapSseToResponseJson(anthropicThinkingSse, AiProtocol.ANTHROPIC);
        JsonObject obj = com.google.gson.JsonParser.parseString(unwrapped).getAsJsonObject();
        JsonObject thinkBlk = obj.getAsJsonArray("content").get(0).getAsJsonObject();
        assertEquals("step 1", thinkBlk.get("thinking").getAsString());
        assertEquals("sig_abc123", thinkBlk.get("signature").getAsString());

        // Narrowed isToolsUnsupportedError must not swallow real schema errors
        assertTrue(AiProtocolCodec.isToolsUnsupportedError("{\"error\":{\"message\":\"This model does not support tools\"}}"));
        assertFalse(AiProtocolCodec.isToolsUnsupportedError("{\"error\":{\"message\":\"Invalid tool parameter schema at properties.query\"}}"));
        assertTrue(AiProtocolCodec.isStreamOptionsError("{\"error\":{\"message\":\"Unknown field: stream_options\"}}"));
    }

    @Test
    public void sttAutoRouting_excludesOpenAiMultimodalChatModelsAndAcceptsDedicatedSttModels() {
        // OpenRouter multimodal chat model with CAP_AUDIO must NOT auto-route to /audio/transcriptions (HTTP 404)
        AiProvider openRouter = AiProvider.createBlank("prov_or", AiProtocol.OPENAI_CHAT_COMPLETIONS);
        openRouter.name = "OpenRouter";
        openRouter.baseUrl = "https://openrouter.ai/api/v1";
        openRouter.apiKeys = "sk-or";
        AiModelEntry orGemini = AiModelEntry.create("google/gemini-2.5-flash");
        orGemini.setCapability(AiModelEntry.CAP_AUDIO, true);
        openRouter.upsertModel(orGemini);

        // OpenAI multimodal audio-preview chat model and substring-trap models must NOT auto-route to /audio/transcriptions
        AiModelEntry audioPreview = AiModelEntry.create("openai/gpt-4o-audio-preview");
        audioPreview.setCapability(AiModelEntry.CAP_AUDIO, true);
        openRouter.upsertModel(audioPreview);
        openRouter.upsertModel(AiModelEntry.create("fasttext-embeddings"));
        openRouter.upsertModel(AiModelEntry.create("kasra-chat"));

        AiConfig.State st = new AiConfig.State();
        st.providers.add(openRouter);
        st.normalize();
        assertNull("OpenAI-compatible CAP_AUDIO chat models must not auto-route into /audio/transcriptions",
                st.resolveModel(AiTaskSlot.AUDIO_STT));

        // Dedicated transcription models on OpenAI-compatible endpoints MUST auto-route
        for (String modelId : new String[]{
                "gpt-4o-transcribe", "gpt-4o-mini-transcribe",
                "whisper-large-v3-turbo", "parakeet-asr", "nova-stt"}) {
            AiProvider prov = AiProvider.createBlank("prov_stt", AiProtocol.OPENAI_CHAT_COMPLETIONS);
            prov.apiKeys = "sk-test";
            prov.upsertModel(AiModelEntry.create(modelId));
            AiConfig.State s = new AiConfig.State();
            s.providers.add(prov);
            s.normalize();
            AiResolvedModel resolved = s.resolveModel(AiTaskSlot.AUDIO_STT);
            assertNotNull("Expected STT auto-route for " + modelId, resolved);
            assertEquals(modelId, resolved.getModelId());
        }

        // Gemini Native models MUST auto-route via :generateContent inlineData
        AiProvider gemini = AiProvider.createBlank("prov_gem", AiProtocol.GEMINI_NATIVE);
        gemini.apiKeys = "AIza-test";
        gemini.upsertModel(AiModelEntry.create("gemini-2.5-flash"));
        AiConfig.State gState = new AiConfig.State();
        gState.providers.add(gemini);
        gState.normalize();
        AiResolvedModel gResolved = gState.resolveModel(AiTaskSlot.AUDIO_STT);
        assertNotNull(gResolved);
        assertEquals("gemini-2.5-flash", gResolved.getModelId());
    }

    @Test
    public void sttAutoRouting_enablesOfficialDeepSeekEndpointsAcrossOpenAiAndAnthropicProtocols() {
        for (String[] cfg : new String[][]{
                {AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://api.deepseek.com/v1"},
                {AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://api.deepseek.com"},
                {AiProtocol.ANTHROPIC.id, "https://api.deepseek.com/anthropic"}
        }) {
            AiProvider ds = AiProvider.createBlank("prov_ds_real", AiProtocol.fromId(cfg[0]));
            ds.name = "DeepSeek";
            ds.baseUrl = cfg[1];
            ds.apiKeys = "sk-ds";
            ds.upsertModel(AiModelEntry.create("deepseek-flash"));
            AiConfig.State s = new AiConfig.State();
            s.providers.add(ds);
            s.normalize();
            AiResolvedModel resolved = s.resolveModel(AiTaskSlot.AUDIO_STT);
            assertNotNull("Expected DeepSeek ASR auto-route for " + cfg[1], resolved);
            assertEquals("deepseek-flash", resolved.getModelId());
        }
    }

    @Test
    public void gemini_includesBlockNoneSafetySettingsAndReportsBlockAndTokenReasons() throws Exception {
        AiRequest minimal = AiRequest.builder().userText("Summarize chat").build();
        AiResolvedModel gemini = makeResolved("p_gem", "Gemini", AiProtocol.GEMINI_NATIVE, "gemini-3.5-flash-lite");

        JsonObject withOptional = AiProtocolCodec.buildRequestBody(gemini, AiProtocol.GEMINI_NATIVE, minimal, false, true);
        assertTrue(withOptional.has("safetySettings"));
        JsonArray rules = withOptional.getAsJsonArray("safetySettings");
        assertEquals(4, rules.size());
        for (int i = 0; i < rules.size(); i++) {
            assertEquals("BLOCK_NONE", rules.get(i).getAsJsonObject().get("threshold").getAsString());
        }

        JsonObject withoutOptional = AiProtocolCodec.buildRequestBody(gemini, AiProtocol.GEMINI_NATIVE, minimal, false, false);
        assertFalse(withoutOptional.has("safetySettings"));

        AiProtocolCodec.stripOptionalParamsFromBody(withOptional, AiProtocol.GEMINI_NATIVE);
        assertFalse(withOptional.has("safetySettings"));

        // Non-streaming promptFeedback.blockReason
        try {
            AiSseParser.parseNonStreamingResponse(
                    "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}",
                    AiProtocol.GEMINI_NATIVE, gemini, 10L);
            throw new AssertionError("Expected IOException for SAFETY block");
        } catch (IOException e) {
            assertEquals("Gemini blocked the response (reason: SAFETY)", e.getMessage());
        }

        // Non-streaming candidates[0].finishReason = PROHIBITED_CONTENT
        try {
            AiSseParser.parseNonStreamingResponse(
                    "{\"candidates\":[{\"finishReason\":\"PROHIBITED_CONTENT\"}]}",
                    AiProtocol.GEMINI_NATIVE, gemini, 10L);
            throw new AssertionError("Expected IOException for PROHIBITED_CONTENT");
        } catch (IOException e) {
            assertEquals("Gemini blocked the response (reason: PROHIBITED_CONTENT)", e.getMessage());
        }

        // SSE response with thinking text and MAX_TOKENS
        String sseMaxTokens =
                "data: {\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"analyzing\"}]}}]}\n\n"
                        + "data: {\"candidates\":[{\"finishReason\":\"MAX_TOKENS\"}]}\n\n";
        try {
            AiSseParser.parseNonStreamingResponse(sseMaxTokens, AiProtocol.GEMINI_NATIVE, gemini, 10L);
            throw new AssertionError("Expected IOException for MAX_TOKENS");
        } catch (IOException e) {
            assertEquals("Gemini reached token limit while thinking (reason: MAX_TOKENS). Raise Max Tokens or lower Reasoning.",
                    e.getMessage());
        }

        // Streaming accumulator preserves finishReason across events
        AiSseParser.SseStreamAccumulator acc = new AiSseParser.SseStreamAccumulator(AiProtocol.GEMINI_NATIVE, false);
        acc.feedLine("data: {\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"plan\"}]}}]}", null, null);
        acc.feedLine("data: {\"candidates\":[{\"finishReason\":\"SAFETY\"}]}", null, null);
        assertEquals("SAFETY", acc.lastStopReason);
        assertEquals("Gemini blocked the response (reason: SAFETY)",
                AiSseParser.formatEmptyResponseError("Gemini", acc.lastStopReason, acc.thinkingAcc.length() > 0));
    }
}
