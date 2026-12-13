package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiOpenAiChatAndKeyStoreTest {

    private static AiResolvedModel makeChatResolved(String reasoningMode, Float temp, Integer maxTokens) {
        AiProvider p = AiProvider.createBlank("or", AiProtocol.OPENAI_CHAT_COMPLETIONS);
        p.name = "OpenRouter";
        p.baseUrl = "https://openrouter.ai/api/v1/";
        p.apiKeys = "sk-or-test";
        AiModelEntry m = AiModelEntry.create("deepseek/deepseek-chat");
        m.reasoningMode = reasoningMode;
        m.temperature = temp;
        m.maxTokens = maxTokens;
        p.upsertModel(m);
        p.normalize();
        return new AiResolvedModel(p, m);
    }

    @Test
    public void chatCompletionsBuildsEndpointsRequestsVisionAndToolPayloads() {
        assertEquals("https://openrouter.ai/api/v1/chat/completions",
                AiProtocolCodec.buildCompletionEndpointUrl(
                        "https://openrouter.ai/api/v1/", AiProtocol.OPENAI_CHAT_COMPLETIONS, "m", true));
        assertEquals("https://openrouter.ai/api/v1/models",
                AiProtocolCodec.buildModelsEndpointUrl(
                        "https://openrouter.ai/api/v1/", AiProtocol.OPENAI_CHAT_COMPLETIONS));

        AiResolvedModel resolved = makeChatResolved(AiModelEntry.REASONING_HIGH, 0.4f, 512);
        AiRequest req = AiRequest.builder()
                .systemPrompt("System rule")
                .addMessage(AiMessage.userWithImage("Describe", "QUFB", "image/jpeg"))
                .addMessage(AiMessage.assistant("Looks clear"))
                .build();

        JsonObject body = AiProtocolCodec.buildRequestBody(
                resolved, AiProtocol.OPENAI_CHAT_COMPLETIONS, req, true, true);
        assertEquals("deepseek/deepseek-chat", body.get("model").getAsString());
        assertTrue(body.get("stream").getAsBoolean());
        assertTrue(body.getAsJsonObject("stream_options").get("include_usage").getAsBoolean());
        assertEquals(0.4f, body.get("temperature").getAsFloat(), 0.001f);
        assertEquals(512, body.get("max_tokens").getAsInt());
        assertEquals("high", body.get("reasoning_effort").getAsString());

        JsonArray msgs = body.getAsJsonArray("messages");
        assertEquals(3, msgs.size());
        assertEquals("system", msgs.get(0).getAsJsonObject().get("role").getAsString());
        assertEquals("user", msgs.get(1).getAsJsonObject().get("role").getAsString());
        assertEquals("assistant", msgs.get(2).getAsJsonObject().get("role").getAsString());
        JsonArray userContent = msgs.get(1).getAsJsonObject().getAsJsonArray("content");
        assertEquals("image_url", userContent.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals("data:image/jpeg;base64,QUFB",
                userContent.get(1).getAsJsonObject().getAsJsonObject("image_url").get("url").getAsString());

        // Reasoning OFF maps to "none" when optional params included; omitted when disabled
        AiResolvedModel offResolved = makeChatResolved(AiModelEntry.REASONING_OFF, 0.2f, 100);
        JsonObject offBody = AiProtocolCodec.buildRequestBody(
                offResolved, AiProtocol.OPENAI_CHAT_COMPLETIONS, AiRequest.builder().userText("hi").build(), false, true);
        assertEquals("none", offBody.get("reasoning_effort").getAsString());
        assertFalse(offBody.has("stream_options"));

        JsonObject minimalBody = AiProtocolCodec.buildRequestBody(
                offResolved, AiProtocol.OPENAI_CHAT_COMPLETIONS, AiRequest.builder().userText("hi").build(), false, false);
        assertFalse(minimalBody.has("temperature"));
        assertFalse(minimalBody.has("max_tokens"));
        assertFalse(minimalBody.has("reasoning_effort"));

        // Native function calling attach -> parse -> append
        AiProtocolCodec.attachToolsToRequestBody(body, AiProtocol.OPENAI_CHAT_COMPLETIONS,
                Collections.singletonList(new AiToolDefinition(
                        "search_chat", "Find messages", "{\"type\":\"object\",\"properties\":{\"q\":{\"type\":\"string\"}}}")));
        JsonArray tools = body.getAsJsonArray("tools");
        assertEquals(1, tools.size());
        assertEquals("function", tools.get(0).getAsJsonObject().get("type").getAsString());
        assertEquals("search_chat", tools.get(0).getAsJsonObject().getAsJsonObject("function").get("name").getAsString());

        String respJson = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"tool_calls\":[{\"id\":\"call_99\",\"type\":\"function\",\"function\":{\"name\":\"search_chat\",\"arguments\":\"{\\\"q\\\":\\\"hi\\\"}\"}}]}}]}";
        List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(respJson, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        assertEquals(1, calls.size());
        assertEquals("call_99", calls.get(0).id);
        assertEquals("search_chat", calls.get(0).name);
        assertEquals("{\"q\":\"hi\"}", calls.get(0).argumentsJson);

        AiProtocolCodec.appendToolExchangeToBody(
                body, respJson, AiProtocol.OPENAI_CHAT_COMPLETIONS, calls, Collections.singletonList("found 2"));
        assertEquals(5, msgs.size());
        assertEquals("tool", msgs.get(4).getAsJsonObject().get("role").getAsString());
        assertEquals("call_99", msgs.get(4).getAsJsonObject().get("tool_call_id").getAsString());
        assertEquals("found 2", msgs.get(4).getAsJsonObject().get("content").getAsString());
    }

    @Test
    public void chatCompletionsParsesStreamingDeltasReasoningAndSplitToolCalls() throws Exception {
        AiSseParser.SseDelta d1 = AiSseParser.parseSseData(
                "{\"choices\":[{\"delta\":{\"reasoning_content\":\"think \",\"content\":\"hel\"}}]}",
                AiProtocol.OPENAI_CHAT_COMPLETIONS);
        assertNotNull(d1);
        assertEquals("hel", d1.content);
        assertEquals("think ", d1.thinking);

        AiSseParser.SseDelta u1 = AiSseParser.parseSseData(
                "{\"choices\":[],\"usage\":{\"prompt_tokens\":15,\"completion_tokens\":9}}",
                AiProtocol.OPENAI_CHAT_COMPLETIONS);
        assertNotNull(u1);
        assertEquals(15, u1.promptTokens);
        assertEquals(9, u1.completionTokens);

        String sseStream = ""
                + "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"step1\",\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"function\":{\"name\":\"lookup\",\"arguments\":\"{\\\"q\\\":\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"Checking\",\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"ok\\\"}\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\" done\"}}],\"usage\":{\"prompt_tokens\":21,\"completion_tokens\":8}}\n\n"
                + "data: [DONE]\n";

        String synthesized = AiSseParser.unwrapSseToResponseJson(sseStream, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(
                synthesized, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        assertEquals(1, calls.size());
        assertEquals("call_1", calls.get(0).id);
        assertEquals("lookup", calls.get(0).name);
        assertEquals("{\"q\":\"ok\"}", calls.get(0).argumentsJson);

        AiResponse parsed = AiSseParser.parseNonStreamingResponse(
                synthesized, AiProtocol.OPENAI_CHAT_COMPLETIONS, makeChatResolved(AiModelEntry.REASONING_AUTO, null, null), 33L);
        assertEquals("Checking done", parsed.text);
        assertEquals("step1", parsed.thinking);
        assertEquals(21, parsed.promptTokens);
        assertEquals(8, parsed.completionTokens);
    }

    @Test
    public void aiKeyStoreHandlesPlaintextStrictFailClosedAndPreservationOnJvm() {
        assertFalse(AiKeyStore.isProtected(null));
        assertFalse(AiKeyStore.isProtected("sk-plain"));
        assertFalse(AiKeyStore.isProtected("enc:v1:abc:def\nsk-new"));
        assertFalse(AiKeyStore.isProtected("enc:v1:abc:def:extra"));
        assertTrue(AiKeyStore.isProtected("enc:v1:abc:def"));

        assertEquals("", AiKeyStore.protect(null));
        assertEquals("", AiKeyStore.protect(""));
        assertEquals("enc:v1:abc:def", AiKeyStore.protect("enc:v1:abc:def"));
        // On JVM without AndroidKeyStore, protect falls back cleanly without losing plaintext
        assertEquals("sk-test-1234", AiKeyStore.protect("sk-test-1234"));
        assertEquals("enc:v1:abc:def\nsk-new", AiKeyStore.protect("enc:v1:abc:def\nsk-new"));

        assertEquals("", AiKeyStore.unprotectStrict(null));
        assertEquals("", AiKeyStore.unprotectStrict(""));
        assertEquals("sk-plain", AiKeyStore.unprotectStrict("sk-plain"));
        assertEquals("", AiKeyStore.unprotectStrict("enc:v1:malformed"));
        // Valid-shaped enc:v1 ciphertext returns null on unprotectStrict so passive saves never erase secrets
        assertNull(AiKeyStore.unprotectStrict("enc:v1:AAAA:BBBB"));
        assertEquals("enc:v1:AAAA:BBBB", AiKeyStore.unprotectOrKeep("enc:v1:AAAA:BBBB"));
        assertEquals("", AiKeyStore.unprotect("enc:v1:AAAA:BBBB"));
    }

    @Test
    public void sseChatCompletions_preservesZeroArgToolCallDefaults() throws Exception {
        String zeroArgSse = ""
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_zero\",\"function\":{\"name\":\"ping\"}}]}}]}\n\n"
                + "data: [DONE]\n";
        String unwrapped = AiSseParser.unwrapSseToResponseJson(zeroArgSse, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(
                unwrapped, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        assertEquals(1, calls.size());
        assertEquals("call_zero", calls.get(0).id);
        assertEquals("ping", calls.get(0).name);
        assertEquals("{}", calls.get(0).argumentsJson);
    }
}
