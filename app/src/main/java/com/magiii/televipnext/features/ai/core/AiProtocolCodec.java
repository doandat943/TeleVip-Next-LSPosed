package com.magiii.televipnext.features.ai.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure wire-protocol request/tool/models codec for OpenAI Responses, Anthropic Messages, and Google Gemini Native.
 */
public final class AiProtocolCodec {

    static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private AiProtocolCodec() {}

    // -------------------------------------------------------------------------
    // Pure, unit-testable URL & wire-protocol builders / parsers
    // -------------------------------------------------------------------------

    static String buildCompletionEndpointUrl(String baseUrl, AiProtocol proto, String model, boolean stream) {
        String base = AiModelUtil.normalizeBaseUrl(baseUrl, proto);
        switch (proto) {
            case ANTHROPIC:
                return base + "/messages";
            case OPENAI_CHAT_COMPLETIONS:
                return base + "/chat/completions";
            case GEMINI_NATIVE: {
                String cleanModel = model != null ? model.trim() : "";
                if (cleanModel.startsWith("models/")) {
                    cleanModel = cleanModel.substring("models/".length());
                }
                return base + "/models/" + cleanModel + (stream ? ":streamGenerateContent?alt=sse" : ":generateContent");
            }
            case OPENAI_RESPONSES:
            default:
                return base + "/responses";
        }
    }

    static String buildModelsEndpointUrl(String baseUrl, AiProtocol proto) {
        String base = AiModelUtil.normalizeBaseUrl(baseUrl, proto);
        return base + "/models";
    }

    private static final int ANTHROPIC_DEFAULT_MAX_TOKENS = 4096;

    static JsonObject buildRequestBody(
            AiResolvedModel resolved,
            AiProtocol proto,
            AiRequest req,
            boolean stream,
            boolean includeOptionalParams) {
        return buildRequestBody(resolved, proto, req, stream, includeOptionalParams, includeOptionalParams);
    }

    static JsonObject buildRequestBody(
            AiResolvedModel resolved,
            AiProtocol proto,
            AiRequest req,
            boolean stream,
            boolean includeOptionalParams,
            boolean includeStreamOptions) {
        String reasoningMode = AiModelEntry.normalizeReasoningMode(
                req.reasoningOverride != null ? req.reasoningOverride : resolved.getReasoningMode());
        Float temp = req.temperatureOverride != null ? req.temperatureOverride : resolved.getTemperature();
        Integer maxTokens = req.maxTokensOverride != null && req.maxTokensOverride > 0
                ? req.maxTokensOverride
                : resolved.getMaxTokens();

        switch (proto) {
            case ANTHROPIC:
                return buildAnthropicBody(resolved, req, stream, includeOptionalParams, temp, reasoningMode, maxTokens);
            case GEMINI_NATIVE:
                return buildGeminiNativeBody(req, includeOptionalParams, temp, reasoningMode, maxTokens);
            case OPENAI_CHAT_COMPLETIONS:
                return buildOpenAiChatCompletionsBody(
                        resolved, req, stream, includeOptionalParams, includeStreamOptions, temp, reasoningMode, maxTokens);
            case OPENAI_RESPONSES:
            default:
                return buildOpenAiResponsesBody(resolved, req, stream, includeOptionalParams, temp, reasoningMode, maxTokens);
        }
    }

    /**
     * Official OpenAI Responses API ({@code POST /v1/responses}):
     * {@code temperature}, {@code max_output_tokens}, and {@code reasoning.effort} are omitted
     * unless explicitly set.
     */
    private static JsonObject buildOpenAiResponsesBody(
            AiResolvedModel resolved,
            AiRequest req,
            boolean stream,
            boolean includeOptional,
            Float temp,
            String reasoningMode,
            Integer maxTokens) {
        JsonObject body = new JsonObject();
        body.addProperty("model", resolved.getModelId());
        if (stream) {
            body.addProperty("stream", true);
        }
        if (req.systemPrompt != null && !req.systemPrompt.isEmpty()) {
            body.addProperty("instructions", req.systemPrompt);
        }
        if (includeOptional) {
            if (temp != null) {
                body.addProperty("temperature", temp);
            }
            if (maxTokens != null && maxTokens > 0) {
                body.addProperty("max_output_tokens", maxTokens);
            }
            if (!AiModelEntry.REASONING_AUTO.equals(reasoningMode)) {
                JsonObject rObj = new JsonObject();
                String effort = AiModelEntry.REASONING_OFF.equals(reasoningMode) ? "minimal" : reasoningMode;
                rObj.addProperty("effort", effort);
                body.add("reasoning", rObj);
            }
        }

        JsonArray input = new JsonArray();
        for (AiMessage m : req.messages) {
            JsonObject item = new JsonObject();
            item.addProperty("role", m.role);
            if (m.hasImage()) {
                JsonArray content = new JsonArray();
                if (!m.text.isEmpty()) {
                    JsonObject tp = new JsonObject();
                    tp.addProperty("type", "input_text");
                    tp.addProperty("text", m.text);
                    content.add(tp);
                }
                JsonObject ip = new JsonObject();
                ip.addProperty("type", "input_image");
                ip.addProperty("image_url", "data:" + m.imageMimeType + ";base64," + m.imageBase64);
                content.add(ip);
                item.add("content", content);
            } else {
                item.addProperty("content", m.text);
            }
            input.add(item);
        }
        body.add("input", input);
        return body;
    }

    /**
     * Standard OpenAI Chat Completions API ({@code POST /v1/chat/completions}), widely adopted by
     * DeepSeek, OpenRouter, Groq, Together, Fireworks, Ollama, vLLM, and LiteLLM proxies.
     */
    private static JsonObject buildOpenAiChatCompletionsBody(
            AiResolvedModel resolved,
            AiRequest req,
            boolean stream,
            boolean includeOptional,
            boolean includeStreamOptions,
            Float temp,
            String reasoningMode,
            Integer maxTokens) {
        JsonObject body = new JsonObject();
        body.addProperty("model", resolved.getModelId());
        if (stream) {
            body.addProperty("stream", true);
            if (includeStreamOptions) {
                JsonObject streamOpts = new JsonObject();
                streamOpts.addProperty("include_usage", true);
                body.add("stream_options", streamOpts);
            }
        }
        if (includeOptional) {
            if (temp != null) {
                body.addProperty("temperature", temp);
            }
            if (maxTokens != null && maxTokens > 0) {
                body.addProperty("max_tokens", maxTokens);
            }
            if (!AiModelEntry.REASONING_AUTO.equals(reasoningMode)) {
                String effort = AiModelEntry.REASONING_OFF.equals(reasoningMode) ? "none" : reasoningMode;
                body.addProperty("reasoning_effort", effort);
            }
        }

        JsonArray messages = new JsonArray();
        if (req.systemPrompt != null && !req.systemPrompt.isEmpty()) {
            JsonObject sys = new JsonObject();
            sys.addProperty("role", "system");
            sys.addProperty("content", req.systemPrompt);
            messages.add(sys);
        }
        for (AiMessage m : req.messages) {
            JsonObject item = new JsonObject();
            item.addProperty("role", AiMessage.ROLE_ASSISTANT.equals(m.role) ? "assistant" : "user");
            if (m.hasImage()) {
                JsonArray content = new JsonArray();
                if (!m.text.isEmpty()) {
                    JsonObject tp = new JsonObject();
                    tp.addProperty("type", "text");
                    tp.addProperty("text", m.text);
                    content.add(tp);
                }
                JsonObject ip = new JsonObject();
                ip.addProperty("type", "image_url");
                JsonObject iu = new JsonObject();
                iu.addProperty("url", "data:" + m.imageMimeType + ";base64," + m.imageBase64);
                ip.add("image_url", iu);
                content.add(ip);
                item.add("content", content);
            } else {
                item.addProperty("content", m.text);
            }
            messages.add(item);
        }
        body.add("messages", messages);
        return body;
    }

    /**
     * Official Anthropic Messages API ({@code POST /v1/messages}):
     * {@code max_tokens} is required by spec (defaults to 4096 if unset); extended thinking uses
     * {@code thinking: {type: "enabled", budget_tokens: N}} (min 1024, strictly &lt; {@code max_tokens})
     * and omits {@code temperature} while thinking is enabled per spec.
     */
    private static JsonObject buildAnthropicBody(
            AiResolvedModel resolved,
            AiRequest req,
            boolean stream,
            boolean includeOptional,
            Float temp,
            String reasoningMode,
            Integer maxTokens) {
        JsonObject body = new JsonObject();
        body.addProperty("model", resolved.getModelId());
        int effectiveMax = (maxTokens != null && maxTokens > 0) ? maxTokens : ANTHROPIC_DEFAULT_MAX_TOKENS;

        int thinkingBudget = 0;
        if (includeOptional) {
            if (AiModelEntry.REASONING_LOW.equals(reasoningMode)) {
                thinkingBudget = 1024;
            } else if (AiModelEntry.REASONING_MEDIUM.equals(reasoningMode)) {
                thinkingBudget = 4096;
            } else if (AiModelEntry.REASONING_HIGH.equals(reasoningMode)) {
                thinkingBudget = 16384;
            }
        }
        if (thinkingBudget > 0) {
            if (effectiveMax <= thinkingBudget) {
                effectiveMax = thinkingBudget + 2048;
            }
            JsonObject thinking = new JsonObject();
            thinking.addProperty("type", "enabled");
            thinking.addProperty("budget_tokens", thinkingBudget);
            body.add("thinking", thinking);
        }
        body.addProperty("max_tokens", effectiveMax);

        if (stream) {
            body.addProperty("stream", true);
        }
        if (req.systemPrompt != null && !req.systemPrompt.isEmpty()) {
            body.addProperty("system", req.systemPrompt);
        }
        if (includeOptional && temp != null && thinkingBudget == 0) {
            body.addProperty("temperature", Math.min(1.0f, temp));
        }

        JsonArray msgs = new JsonArray();
        for (AiMessage m : req.messages) {
            JsonObject mo = new JsonObject();
            mo.addProperty("role", AiMessage.ROLE_ASSISTANT.equals(m.role) ? "assistant" : "user");
            if (m.hasImage()) {
                JsonArray parts = new JsonArray();
                JsonObject img = new JsonObject();
                img.addProperty("type", "image");
                JsonObject src = new JsonObject();
                src.addProperty("type", "base64");
                src.addProperty("media_type", m.imageMimeType);
                src.addProperty("data", m.imageBase64);
                img.add("source", src);
                parts.add(img);
                if (!m.text.isEmpty()) {
                    JsonObject tp = new JsonObject();
                    tp.addProperty("type", "text");
                    tp.addProperty("text", m.text);
                    parts.add(tp);
                }
                mo.add("content", parts);
            } else {
                mo.addProperty("content", m.text);
            }
            msgs.add(mo);
        }
        body.add("messages", msgs);
        return body;
    }

    /**
     * Official Google Gemini REST API ({@code :generateContent} / {@code :streamGenerateContent}):
     * {@code generationConfig} only contains explicitly configured standard fields
     * ({@code temperature}, {@code maxOutputTokens}, {@code thinkingConfig.thinkingBudget}).
     */
    private static JsonObject buildGeminiNativeBody(
            AiRequest req,
            boolean includeOptional,
            Float temp,
            String reasoningMode,
            Integer maxTokens) {
        JsonObject body = new JsonObject();
        if (req.systemPrompt != null && !req.systemPrompt.isEmpty()) {
            JsonObject sys = new JsonObject();
            JsonArray sysParts = new JsonArray();
            JsonObject sp = new JsonObject();
            sp.addProperty("text", req.systemPrompt);
            sysParts.add(sp);
            sys.add("parts", sysParts);
            body.add("systemInstruction", sys);
        }

        JsonArray contents = new JsonArray();
        for (AiMessage m : req.messages) {
            JsonObject turn = new JsonObject();
            turn.addProperty("role", AiMessage.ROLE_ASSISTANT.equals(m.role) ? "model" : "user");
            JsonArray parts = new JsonArray();
            if (m.hasImage()) {
                JsonObject imgWrap = new JsonObject();
                JsonObject inline = new JsonObject();
                inline.addProperty("mimeType", m.imageMimeType);
                inline.addProperty("data", m.imageBase64);
                imgWrap.add("inlineData", inline);
                parts.add(imgWrap);
            }
            if (!m.text.isEmpty() || parts.size() == 0) {
                JsonObject tp = new JsonObject();
                tp.addProperty("text", m.text);
                parts.add(tp);
            }
            turn.add("parts", parts);
            contents.add(turn);
        }
        body.add("contents", contents);

        if (includeOptional) {
            JsonObject genCfg = new JsonObject();
            if (maxTokens != null && maxTokens > 0) {
                genCfg.addProperty("maxOutputTokens", maxTokens);
            }
            if (temp != null) {
                genCfg.addProperty("temperature", temp);
            }
            if (!AiModelEntry.REASONING_AUTO.equals(reasoningMode)) {
                JsonObject tc = new JsonObject();
                if (AiModelEntry.REASONING_OFF.equals(reasoningMode)) {
                    tc.addProperty("thinkingBudget", 0);
                } else if (AiModelEntry.REASONING_LOW.equals(reasoningMode)) {
                    tc.addProperty("thinkingBudget", 1024);
                } else if (AiModelEntry.REASONING_MEDIUM.equals(reasoningMode)) {
                    tc.addProperty("thinkingBudget", 4096);
                } else if (AiModelEntry.REASONING_HIGH.equals(reasoningMode)) {
                    tc.addProperty("thinkingBudget", 16384);
                }
                genCfg.add("thinkingConfig", tc);
            }
            if (genCfg.size() > 0) {
                body.add("generationConfig", genCfg);
            }
        }
        return body;
    }

    // -------------------------------------------------------------------------
    // Pure, unit-testable Native Tool-Calling Builders & Parsers (3 Protocols)
    // -------------------------------------------------------------------------

    public static void attachToolsToRequestBody(
            JsonObject body, AiProtocol proto, List<AiToolDefinition> tools) {
        if (body == null || tools == null || tools.isEmpty()) return;
        switch (proto) {
            case ANTHROPIC: {
                JsonArray arr = new JsonArray();
                for (AiToolDefinition d : tools) {
                    JsonObject fn = new JsonObject();
                    fn.addProperty("name", d.name);
                    if (!d.description.isEmpty()) fn.addProperty("description", d.description);
                    fn.add("input_schema", parseSchemaObject(d.inputSchemaJson));
                    arr.add(fn);
                }
                body.add("tools", arr);
                break;
            }
            case GEMINI_NATIVE: {
                JsonArray decls = new JsonArray();
                for (AiToolDefinition d : tools) {
                    JsonObject fn = new JsonObject();
                    fn.addProperty("name", d.name);
                    if (!d.description.isEmpty()) fn.addProperty("description", d.description);
                    fn.add("parameters", sanitizeGeminiSchema(parseSchemaObject(d.inputSchemaJson)));
                    decls.add(fn);
                }
                JsonObject wrap = new JsonObject();
                wrap.add("functionDeclarations", decls);
                JsonArray toolsArr = new JsonArray();
                toolsArr.add(wrap);
                body.add("tools", toolsArr);
                break;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                JsonArray arr = new JsonArray();
                for (AiToolDefinition d : tools) {
                    JsonObject fnDef = new JsonObject();
                    fnDef.addProperty("name", d.name);
                    if (!d.description.isEmpty()) fnDef.addProperty("description", d.description);
                    fnDef.add("parameters", parseSchemaObject(d.inputSchemaJson));
                    JsonObject wrap = new JsonObject();
                    wrap.addProperty("type", "function");
                    wrap.add("function", fnDef);
                    arr.add(wrap);
                }
                body.add("tools", arr);
                break;
            }
            case OPENAI_RESPONSES:
            default: {
                JsonArray arr = new JsonArray();
                for (AiToolDefinition d : tools) {
                    JsonObject fn = new JsonObject();
                    fn.addProperty("type", "function");
                    fn.addProperty("name", d.name);
                    if (!d.description.isEmpty()) fn.addProperty("description", d.description);
                    fn.add("parameters", parseSchemaObject(d.inputSchemaJson));
                    arr.add(fn);
                }
                body.add("tools", arr);
                break;
            }
        }
    }

    public static List<AiToolCall> parseToolCallsFromResponse(String json, AiProtocol proto) {
        List<AiToolCall> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        try {
            JsonElement el = JsonParser.parseString(json);
            if (!el.isJsonObject()) return out;
            JsonObject root = el.getAsJsonObject();

            switch (proto) {
                case ANTHROPIC: {
                    if (root.has("content") && root.get("content").isJsonArray()) {
                        for (JsonElement item : root.getAsJsonArray("content")) {
                            if (!item.isJsonObject()) continue;
                            JsonObject block = item.getAsJsonObject();
                            if ("tool_use".equals(getStr(block, "type"))) {
                                String id = getStr(block, "id");
                                String name = getStr(block, "name");
                                String args = block.has("input") ? GSON.toJson(block.get("input")) : "{}";
                                if (!name.isEmpty()) {
                                    out.add(new AiToolCall(id, name, args));
                                }
                            }
                        }
                    }
                    break;
                }
                case GEMINI_NATIVE: {
                    if (root.has("candidates") && root.get("candidates").isJsonArray()) {
                        JsonArray cands = root.getAsJsonArray("candidates");
                        if (cands.size() > 0 && cands.get(0).isJsonObject()) {
                            JsonObject candObj = cands.get(0).getAsJsonObject();
                            JsonObject content = (candObj.has("content") && candObj.get("content").isJsonObject())
                                    ? candObj.getAsJsonObject("content") : null;
                            if (content != null && content.has("parts") && content.get("parts").isJsonArray()) {
                                int idx = 0;
                                for (JsonElement pEl : content.getAsJsonArray("parts")) {
                                    if (!pEl.isJsonObject()) continue;
                                    JsonObject part = pEl.getAsJsonObject();
                                    if (part.has("functionCall") && part.get("functionCall").isJsonObject()) {
                                        JsonObject fc = part.getAsJsonObject("functionCall");
                                        String name = getStr(fc, "name");
                                        String args = fc.has("args") ? GSON.toJson(fc.get("args")) : "{}";
                                        if (!name.isEmpty()) {
                                            out.add(new AiToolCall("gemini_" + (++idx), name, args));
                                        }
                                    }
                                }
                            }
                        }
                    }
                    break;
                }
                case OPENAI_CHAT_COMPLETIONS: {
                    if (root.has("choices") && root.get("choices").isJsonArray()) {
                        JsonArray choices = root.getAsJsonArray("choices");
                        if (choices.size() > 0 && choices.get(0).isJsonObject()) {
                            JsonObject choice = choices.get(0).getAsJsonObject();
                            JsonObject msg = choice.has("message") && choice.get("message").isJsonObject()
                                    ? choice.getAsJsonObject("message") : null;
                            if (msg != null && msg.has("tool_calls") && msg.get("tool_calls").isJsonArray()) {
                                int fallbackIdx = 0;
                                for (JsonElement tcEl : msg.getAsJsonArray("tool_calls")) {
                                    if (!tcEl.isJsonObject()) continue;
                                    JsonObject tc = tcEl.getAsJsonObject();
                                    String id = getStr(tc, "id");
                                    if (id.isEmpty()) id = "call_" + (++fallbackIdx);
                                    JsonObject fn = tc.has("function") && tc.get("function").isJsonObject()
                                            ? tc.getAsJsonObject("function") : null;
                                    if (fn != null) {
                                        String name = getStr(fn, "name");
                                        String args = "{}";
                                        if (fn.has("arguments") && !fn.get("arguments").isJsonNull()) {
                                            JsonElement aEl = fn.get("arguments");
                                            args = aEl.isJsonPrimitive() ? aEl.getAsString() : GSON.toJson(aEl);
                                        }
                                        if (!name.isEmpty()) {
                                            out.add(new AiToolCall(id, name, args));
                                        }
                                    }
                                }
                            }
                        }
                    }
                    break;
                }
                case OPENAI_RESPONSES:
                default: {
                    if (root.has("output") && root.get("output").isJsonArray()) {
                        for (JsonElement item : root.getAsJsonArray("output")) {
                            if (!item.isJsonObject()) continue;
                            JsonObject obj = item.getAsJsonObject();
                            if ("function_call".equals(getStr(obj, "type"))) {
                                String callId = getStr(obj, "call_id");
                                if (callId.isEmpty()) callId = getStr(obj, "id");
                                String name = getStr(obj, "name");
                                String args = getStr(obj, "arguments");
                                if (!name.isEmpty()) {
                                    out.add(new AiToolCall(callId, name, args));
                                }
                            }
                        }
                    }
                    break;
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static void appendToolExchangeToBody(
            JsonObject workingBody,
            String rawAssistantResponseJson,
            AiProtocol proto,
            List<AiToolCall> calls,
            List<String> outputs) {
        JsonObject respRoot = JsonParser.parseString(rawAssistantResponseJson).getAsJsonObject();
        switch (proto) {
            case ANTHROPIC: {
                JsonArray msgs = workingBody.getAsJsonArray("messages");
                if (respRoot.has("content") && respRoot.get("content").isJsonArray()) {
                    JsonObject asst = new JsonObject();
                    asst.addProperty("role", "assistant");
                    asst.add("content", respRoot.getAsJsonArray("content"));
                    msgs.add(asst);
                }
                JsonArray resultsArr = new JsonArray();
                for (int i = 0; i < calls.size(); i++) {
                    JsonObject tr = new JsonObject();
                    tr.addProperty("type", "tool_result");
                    tr.addProperty("tool_use_id", calls.get(i).id);
                    tr.addProperty("content", i < outputs.size() ? outputs.get(i) : "");
                    resultsArr.add(tr);
                }
                JsonObject userTurn = new JsonObject();
                userTurn.addProperty("role", "user");
                userTurn.add("content", resultsArr);
                msgs.add(userTurn);
                break;
            }
            case GEMINI_NATIVE: {
                JsonArray contents = workingBody.getAsJsonArray("contents");
                if (respRoot.has("candidates") && respRoot.get("candidates").isJsonArray()) {
                    JsonArray cands = respRoot.getAsJsonArray("candidates");
                    if (cands.size() > 0 && cands.get(0).isJsonObject()) {
                        JsonObject candObj = cands.get(0).getAsJsonObject();
                        JsonObject modelContent = (candObj.has("content") && candObj.get("content").isJsonObject())
                                ? candObj.getAsJsonObject("content") : null;
                        if (modelContent != null) {
                            JsonObject copy = modelContent.deepCopy();
                            copy.addProperty("role", "model");
                            contents.add(copy);
                        }
                    }
                }
                JsonArray respParts = new JsonArray();
                for (int i = 0; i < calls.size(); i++) {
                    JsonObject frBody = new JsonObject();
                    frBody.addProperty("content", i < outputs.size() ? outputs.get(i) : "");
                    JsonObject fr = new JsonObject();
                    fr.addProperty("name", calls.get(i).name);
                    fr.add("response", frBody);
                    JsonObject part = new JsonObject();
                    part.add("functionResponse", fr);
                    respParts.add(part);
                }
                JsonObject userTurn = new JsonObject();
                userTurn.addProperty("role", "user");
                userTurn.add("parts", respParts);
                contents.add(userTurn);
                break;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                JsonArray msgs = workingBody.getAsJsonArray("messages");
                if (respRoot.has("choices") && respRoot.get("choices").isJsonArray()) {
                    JsonArray choices = respRoot.getAsJsonArray("choices");
                    if (choices.size() > 0 && choices.get(0).isJsonObject()) {
                        JsonObject choice = choices.get(0).getAsJsonObject();
                        if (choice.has("message") && choice.get("message").isJsonObject()) {
                            JsonObject asst = choice.getAsJsonObject("message").deepCopy();
                            if (!asst.has("role")) {
                                asst.addProperty("role", "assistant");
                            }
                            msgs.add(asst);
                        }
                    }
                }
                for (int i = 0; i < calls.size(); i++) {
                    JsonObject toolMsg = new JsonObject();
                    toolMsg.addProperty("role", "tool");
                    toolMsg.addProperty("tool_call_id", calls.get(i).id);
                    toolMsg.addProperty("content", i < outputs.size() ? outputs.get(i) : "");
                    msgs.add(toolMsg);
                }
                break;
            }
            case OPENAI_RESPONSES:
            default: {
                JsonArray input = workingBody.getAsJsonArray("input");
                if (respRoot.has("output") && respRoot.get("output").isJsonArray()) {
                    for (JsonElement item : respRoot.getAsJsonArray("output")) {
                        if (!item.isJsonObject()) continue;
                        JsonObject src = item.getAsJsonObject();
                        String itemType = getStr(src, "type");
                        if ("reasoning".equals(itemType)) {
                            if (!getStr(src, "id").isEmpty() || !getStr(src, "encrypted_content").isEmpty()) {
                                input.add(src.deepCopy());
                            }
                        } else if ("function_call".equals(itemType)) {
                            JsonObject copy = new JsonObject();
                            copy.addProperty("type", "function_call");
                            copy.addProperty("call_id", getStr(src, "call_id").isEmpty() ? getStr(src, "id") : getStr(src, "call_id"));
                            copy.addProperty("name", getStr(src, "name"));
                            copy.addProperty("arguments", getStr(src, "arguments"));
                            input.add(copy);
                        }
                    }
                }
                for (int i = 0; i < calls.size(); i++) {
                    JsonObject resItem = new JsonObject();
                    resItem.addProperty("type", "function_call_output");
                    resItem.addProperty("call_id", calls.get(i).id);
                    resItem.addProperty("output", i < outputs.size() ? outputs.get(i) : "");
                    input.add(resItem);
                }
                break;
            }
        }
    }

    private static JsonObject parseSchemaObject(String raw) {
        try {
            if (raw != null && !raw.trim().isEmpty()) {
                JsonElement el = JsonParser.parseString(raw.trim());
                if (el.isJsonObject()) return el.getAsJsonObject();
            }
        } catch (Throwable ignored) {}
        JsonObject def = new JsonObject();
        def.addProperty("type", "object");
        def.add("properties", new JsonObject());
        return def;
    }

    private static JsonObject sanitizeGeminiSchema(JsonObject src) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : src.entrySet()) {
            String k = e.getKey();
            if ("$schema".equals(k)
                    || "$defs".equals(k)
                    || "definitions".equals(k)
                    || "additionalProperties".equals(k)
                    || "title".equals(k)) {
                continue;
            }
            JsonElement v = e.getValue();
            if (v != null && v.isJsonObject()) {
                out.add(k, sanitizeGeminiSchema(v.getAsJsonObject()));
            } else if (v != null && v.isJsonArray()) {
                out.add(k, sanitizeGeminiSchemaArray(v.getAsJsonArray()));
            } else {
                out.add(k, v);
            }
        }
        return out;
    }

    private static JsonArray sanitizeGeminiSchemaArray(JsonArray src) {
        JsonArray out = new JsonArray();
        for (JsonElement item : src) {
            if (item != null && item.isJsonObject()) {
                out.add(sanitizeGeminiSchema(item.getAsJsonObject()));
            } else if (item != null && item.isJsonArray()) {
                out.add(sanitizeGeminiSchemaArray(item.getAsJsonArray()));
            } else {
                out.add(item);
            }
        }
        return out;
    }

    static boolean isStreamOptionsError(String errorBody) {
        if (errorBody == null || errorBody.isEmpty()) return false;
        String lower = errorBody.toLowerCase(Locale.US);
        return lower.contains("stream_options") || lower.contains("include_usage");
    }

    static boolean isToolsUnsupportedError(String errorBody) {
        if (errorBody == null || errorBody.isEmpty()) return false;
        String lower = errorBody.toLowerCase(Locale.US);
        return lower.contains("does not support tools")
                || lower.contains("doesn't support tools")
                || lower.contains("tools are not supported")
                || lower.contains("tools is not supported")
                || lower.contains("tool use is not supported")
                || lower.contains("tool_use is not supported")
                || lower.contains("function calling is not supported")
                || lower.contains("functions are not supported")
                || lower.contains("not supported with tools")
                || lower.contains("unsupported parameter: 'tools'")
                || lower.contains("unsupported parameter: \"tools\"")
                || lower.contains("unknown parameter: 'tools'")
                || lower.contains("unknown field: tools")
                || lower.contains("unrecognized request argument supplied: tools");
    }

    static String summarizeToolArgs(String argsJson) {
        if (argsJson == null || argsJson.trim().isEmpty()) return "";
        try {
            JsonElement el = JsonParser.parseString(argsJson.trim());
            if (el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                if (obj.has("query") && obj.get("query").isJsonPrimitive()) {
                    return truncateShort(obj.get("query").getAsString(), 48);
                }
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    if (e.getValue() != null && e.getValue().isJsonPrimitive()) {
                        return truncateShort(e.getValue().getAsString(), 48);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return truncateShort(argsJson.trim(), 48);
    }

    private static String truncateShort(String s, int max) {
        if (s == null) return "";
        String clean = s.replace('\n', ' ').trim();
        return clean.length() > max ? clean.substring(0, max) + "\u2026" : clean;
    }

    static List<String> parseModelsResponse(String json, AiProtocol proto) throws IOException {
        List<AiModelEntry> entries = parseModelEntriesResponse(json, proto, false);
        List<String> ids = new ArrayList<>(entries.size());
        for (AiModelEntry e : entries) {
            ids.add(e.id);
        }
        return ids;
    }

    /**
     * Parses a {@code /models} JSON catalog into {@link AiModelEntry} items, populating
     * {@code displayName} and capability badges strictly from standard API metadata fields
     * ({@code architecture.input_modalities}, {@code supported_parameters}, {@code capabilities})
     * without guessing from model name strings.
     */
    public static List<AiModelEntry> parseModelEntriesResponse(
            String json, AiProtocol proto, boolean includeAudioModels) throws IOException {
        JsonElement el = JsonParser.parseString(json);
        if (!el.isJsonObject()) throw new IOException("Invalid /models response");
        JsonObject root = el.getAsJsonObject();
        JsonArray arr = null;
        if (root.has("data") && root.get("data").isJsonArray()) {
            arr = root.getAsJsonArray("data");
        } else if (root.has("models") && root.get("models").isJsonArray()) {
            arr = root.getAsJsonArray("models");
        }
        if (arr == null) throw new IOException("No models array found");

        List<AiModelEntry> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (JsonElement item : arr) {
            if (!item.isJsonObject()) continue;
            JsonObject obj = item.getAsJsonObject();
            String id = getStr(obj, "id");
            if (id.isEmpty()) id = getStr(obj, "name");
            if (id.startsWith("models/")) {
                id = id.substring("models/".length());
            }
            if (id.isEmpty() || seen.contains(id)) continue;

            if (proto == AiProtocol.GEMINI_NATIVE && obj.has("supportedGenerationMethods")
                    && obj.get("supportedGenerationMethods").isJsonArray()) {
                boolean supportsGen = false;
                for (JsonElement m : obj.getAsJsonArray("supportedGenerationMethods")) {
                    if (m.isJsonPrimitive() && "generateContent".equals(m.getAsString())) {
                        supportsGen = true;
                        break;
                    }
                }
                if (!supportsGen) continue;
            }

            boolean isText = AiModelUtil.isTextGenerationModel(id);
            boolean isSttCandidate = includeAudioModels && isAudioTranscriptionCandidate(id);
            if (!isText && !isSttCandidate) continue;

            String displayName = getStr(obj, "displayName");
            if (displayName.isEmpty()) {
                String n = getStr(obj, "name");
                if (!n.isEmpty() && !n.startsWith("models/") && !n.equals(id)) {
                    displayName = n;
                }
            }
            AiModelEntry entry = AiModelEntry.create(id, displayName);
            extractStandardApiCapabilities(obj, entry);
            entry.normalize();
            seen.add(entry.id);
            out.add(entry);
        }
        out.sort(Comparator.comparing(e -> e.id, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static boolean isAudioTranscriptionCandidate(String id) {
        String lower = id.toLowerCase(Locale.US);
        return lower.contains("whisper") || lower.contains("transcribe");
    }

    /**
     * Reads strictly standard API-declared metadata fields when present on a {@code /models} item
     * (e.g. OpenRouter {@code architecture.input_modalities} &amp; {@code supported_parameters},
     * or explicit boolean {@code capabilities} map). Zero string heuristics on {@code id}.
     */
    private static void extractStandardApiCapabilities(JsonObject obj, AiModelEntry entry) {
        if (obj == null || entry == null) return;
        if (obj.has("architecture") && obj.get("architecture").isJsonObject()) {
            JsonObject arch = obj.getAsJsonObject("architecture");
            if (arch.has("input_modalities") && arch.get("input_modalities").isJsonArray()) {
                for (JsonElement mod : arch.getAsJsonArray("input_modalities")) {
                    if (!mod.isJsonPrimitive()) continue;
                    String m = mod.getAsString().trim().toLowerCase(Locale.US);
                    if ("image".equals(m)) entry.setCapability(AiModelEntry.CAP_VISION, true);
                    else if ("audio".equals(m)) entry.setCapability(AiModelEntry.CAP_AUDIO, true);
                }
            }
        }
        if (obj.has("supported_parameters") && obj.get("supported_parameters").isJsonArray()) {
            for (JsonElement sp : obj.getAsJsonArray("supported_parameters")) {
                if (!sp.isJsonPrimitive()) continue;
                String p = sp.getAsString().trim().toLowerCase(Locale.US);
                if ("tools".equals(p)) entry.setCapability(AiModelEntry.CAP_TOOLS, true);
                else if ("reasoning".equals(p) || "include_reasoning".equals(p)) {
                    entry.setCapability(AiModelEntry.CAP_REASONING, true);
                }
            }
        }
        if (obj.has("capabilities") && obj.get("capabilities").isJsonObject()) {
            JsonObject caps = obj.getAsJsonObject("capabilities");
            if (getBool(caps, "vision")) entry.setCapability(AiModelEntry.CAP_VISION, true);
            if (getBool(caps, "reasoning") || getBool(caps, "thinking")) {
                entry.setCapability(AiModelEntry.CAP_REASONING, true);
            }
            if (getBool(caps, "audio")) entry.setCapability(AiModelEntry.CAP_AUDIO, true);
            if (getBool(caps, "tools") || getBool(caps, "function_calling")) {
                entry.setCapability(AiModelEntry.CAP_TOOLS, true);
            }
        }
    }

    /**
     * Inspects an HTTP 400 error body so non-parameter failures (geo-blocks, invalid key,
     * quota errors, missing model) never mistakenly poison the optional-parameter cache.
     */
    static boolean shouldRetryWithoutOptionalParams(String errorBody) {
        if (errorBody == null || errorBody.trim().isEmpty()) return true;
        if (AiSseParser.isStreamRequiredError(errorBody)) return false;
        String lower = errorBody.toLowerCase(Locale.US);
        if (lower.contains("location is not supported")
                || lower.contains("api key")
                || lower.contains("api_key")
                || lower.contains("invalid_api_key")
                || lower.contains("quota")
                || lower.contains("billing")
                || lower.contains("credit")
                || lower.contains("model_not_found")
                || lower.contains("does not exist")) {
            return false;
        }
        return lower.contains("temperature")
                || lower.contains("reasoning")
                || lower.contains("thinking")
                || lower.contains("stream_options")
                || lower.contains("max_tokens")
                || lower.contains("max_completion_tokens")
                || lower.contains("unsupported")
                || lower.contains("unrecognized")
                || lower.contains("unknown field")
                || lower.contains("invalid argument");
    }

    static String formatHttpError(int code, String body) {
        String detail = "";
        try {
            if (body != null && !body.trim().isEmpty()) {
                JsonElement el = JsonParser.parseString(body);
                if (el.isJsonObject()) {
                    JsonObject obj = el.getAsJsonObject();
                    if (obj.has("error")) {
                        JsonElement err = obj.get("error");
                        if (err.isJsonObject()) {
                            detail = getStr(err.getAsJsonObject(), "message");
                        } else if (err.isJsonPrimitive()) {
                            detail = err.getAsString();
                        }
                    } else if (obj.has("message") && obj.get("message").isJsonPrimitive()) {
                        detail = obj.get("message").getAsString();
                    } else if (obj.has("detail") && obj.get("detail").isJsonPrimitive()) {
                        detail = obj.get("detail").getAsString();
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (!detail.isEmpty()) {
            if (detail.length() > 140) detail = detail.substring(0, 140) + "...";
            return "HTTP " + code + ": " + detail;
        }
        return "HTTP " + code;
    }

    static String getStr(JsonObject obj, String field) {
        if (obj == null || !obj.has(field)) return "";
        JsonElement el = obj.get(field);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString() : "";
    }

    static int getInt(JsonObject obj, String field) {
        if (obj == null || !obj.has(field)) return 0;
        JsonElement el = obj.get(field);
        try {
            return (el != null && el.isJsonPrimitive()) ? el.getAsInt() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    static boolean getBool(JsonObject obj, String field) {
        if (obj == null || !obj.has(field)) return false;
        JsonElement el = obj.get(field);
        try {
            return el != null && el.isJsonPrimitive() && el.getAsBoolean();
        } catch (Throwable ignored) {
            return false;
        }
    }

}
