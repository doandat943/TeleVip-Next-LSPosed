package com.magiii.televipnext.features.ai.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure wire-protocol request, tool, error, and {@code /models} codec for OpenAI Responses,
 * OpenAI Chat Completions, Anthropic Messages, and Google Gemini Native.
 */
public final class AiProtocolCodec {

    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final int ANTHROPIC_DEFAULT_MAX_TOKENS = 4096;
    private static final String[] GEMINI_SAFETY_CATEGORIES = {
            "HARM_CATEGORY_HARASSMENT",
            "HARM_CATEGORY_HATE_SPEECH",
            "HARM_CATEGORY_SEXUALLY_EXPLICIT",
            "HARM_CATEGORY_DANGEROUS_CONTENT"
    };

    private static final Pattern TOOLS_UNSUPPORTED_RE = Pattern.compile(
            "(?:does not|doesn't) support tools"
                    + "|tools? (?:are|is) not supported"
                    + "|(?:tool[_ ]use|function calling|functions) (?:is|are) not supported"
                    + "|not supported with tools"
                    + "|(?:unsupported|unknown) parameter: ['\"]?tools['\"]?"
                    + "|unknown field: tools"
                    + "|unrecognized request argument supplied: tools");

    private AiProtocolCodec() {}

    // -------------------------------------------------------------------------
    // Endpoint URL & request payload builders
    // -------------------------------------------------------------------------

    public static String buildCompletionEndpointUrl(String baseUrl, AiProtocol proto, String model, boolean stream) {
        String base = AiModelUtil.normalizeBaseUrl(baseUrl, proto);
        switch (proto) {
            case ANTHROPIC:
                return base + "/messages";
            case OPENAI_CHAT_COMPLETIONS:
                return base + "/chat/completions";
            case GEMINI_NATIVE: {
                String cleanModel = AiModelUtil.safeTrim(model);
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
        return AiModelUtil.normalizeBaseUrl(baseUrl, proto) + "/models";
    }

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
        String reasoningMode = req.reasoningOverride != null
                ? AiModelEntry.normalizeReasoningMode(req.reasoningOverride)
                : resolved.getReasoningMode();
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

    private static int thinkingBudgetForMode(String reasoningMode) {
        if (AiModelEntry.REASONING_OFF.equals(reasoningMode)) return 0;
        if (AiModelEntry.REASONING_LOW.equals(reasoningMode)) return 1024;
        if (AiModelEntry.REASONING_MEDIUM.equals(reasoningMode)) return 4096;
        if (AiModelEntry.REASONING_HIGH.equals(reasoningMode)) return 16384;
        return -1;
    }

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
        if (stream) body.addProperty("stream", true);
        if (!req.systemPrompt.isEmpty()) body.addProperty("instructions", req.systemPrompt);
        if (includeOptional) {
            if (temp != null) body.addProperty("temperature", temp);
            if (maxTokens != null && maxTokens > 0) body.addProperty("max_output_tokens", maxTokens);
            if (!AiModelEntry.REASONING_AUTO.equals(reasoningMode)) {
                JsonObject rObj = new JsonObject();
                rObj.addProperty("effort", AiModelEntry.REASONING_OFF.equals(reasoningMode) ? "minimal" : reasoningMode);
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
            if (temp != null) body.addProperty("temperature", temp);
            if (maxTokens != null && maxTokens > 0) body.addProperty("max_tokens", maxTokens);
            if (!AiModelEntry.REASONING_AUTO.equals(reasoningMode)) {
                body.addProperty("reasoning_effort",
                        AiModelEntry.REASONING_OFF.equals(reasoningMode) ? "none" : reasoningMode);
            }
        }

        JsonArray messages = new JsonArray();
        if (!req.systemPrompt.isEmpty()) {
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

        int thinkingBudget = includeOptional ? Math.max(0, thinkingBudgetForMode(reasoningMode)) : 0;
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
        if (stream) body.addProperty("stream", true);
        if (!req.systemPrompt.isEmpty()) body.addProperty("system", req.systemPrompt);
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

    private static JsonObject buildGeminiNativeBody(
            AiRequest req,
            boolean includeOptional,
            Float temp,
            String reasoningMode,
            Integer maxTokens) {
        JsonObject body = new JsonObject();
        if (!req.systemPrompt.isEmpty()) {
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
            if (maxTokens != null && maxTokens > 0) genCfg.addProperty("maxOutputTokens", maxTokens);
            if (temp != null) genCfg.addProperty("temperature", temp);
            int budget = thinkingBudgetForMode(reasoningMode);
            if (budget >= 0) {
                JsonObject tc = new JsonObject();
                tc.addProperty("thinkingBudget", budget);
                genCfg.add("thinkingConfig", tc);
            }
            if (genCfg.size() > 0) body.add("generationConfig", genCfg);
            JsonArray safety = new JsonArray();
            for (String category : GEMINI_SAFETY_CATEGORIES) {
                JsonObject rule = new JsonObject();
                rule.addProperty("category", category);
                rule.addProperty("threshold", "BLOCK_NONE");
                safety.add(rule);
            }
            body.add("safetySettings", safety);
        }
        return body;
    }

    static void stripOptionalParamsFromBody(JsonObject body, AiProtocol proto) {
        if (body == null) return;
        body.remove("temperature");
        body.remove("reasoning");
        body.remove("reasoning_effort");
        body.remove("thinking");
        body.remove("max_output_tokens");
        body.remove("stream_options");
        if (proto == AiProtocol.OPENAI_CHAT_COMPLETIONS) {
            body.remove("max_tokens");
        }
        if (proto == AiProtocol.GEMINI_NATIVE) {
            body.remove("safetySettings");
            JsonObject gc = getObj(body, "generationConfig");
            if (gc != null) {
                gc.remove("temperature");
                gc.remove("thinkingConfig");
                gc.remove("maxOutputTokens");
                if (gc.size() == 0) body.remove("generationConfig");
            }
        }
    }

    // -------------------------------------------------------------------------
    // Native Tool-Calling Builders & Parsers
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
                    fn.add("parameters", sanitizeGeminiElement(parseSchemaObject(d.inputSchemaJson)));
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
        if (json == null || json.trim().isEmpty()) return new ArrayList<>();
        try {
            JsonElement el = JsonParser.parseString(json);
            return el.isJsonObject() ? parseToolCallsFromResponse(el.getAsJsonObject(), proto) : new ArrayList<>();
        } catch (JsonParseException ignored) {
            return new ArrayList<>();
        }
    }

    static List<AiToolCall> parseToolCallsFromResponse(JsonObject root, AiProtocol proto) {
        List<AiToolCall> out = new ArrayList<>();
        if (root == null) return out;
        switch (proto) {
            case ANTHROPIC: {
                JsonArray content = getArr(root, "content");
                if (content == null) break;
                for (JsonElement item : content) {
                    if (!item.isJsonObject()) continue;
                    JsonObject block = item.getAsJsonObject();
                    if ("tool_use".equals(getStr(block, "type"))) {
                        String name = getStr(block, "name");
                        if (!name.isEmpty()) {
                            String args = block.has("input") ? GSON.toJson(block.get("input")) : "{}";
                            out.add(new AiToolCall(getStr(block, "id"), name, args));
                        }
                    }
                }
                break;
            }
            case GEMINI_NATIVE: {
                JsonArray parts = firstGeminiParts(root);
                if (parts == null) break;
                int idx = 0;
                for (JsonElement pEl : parts) {
                    if (!pEl.isJsonObject()) continue;
                    JsonObject fc = getObj(pEl.getAsJsonObject(), "functionCall");
                    if (fc != null) {
                        String name = getStr(fc, "name");
                        if (!name.isEmpty()) {
                            String args = fc.has("args") ? GSON.toJson(fc.get("args")) : "{}";
                            out.add(new AiToolCall("gemini_" + (++idx), name, args));
                        }
                    }
                }
                break;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                JsonObject msg = firstOpenAiChoiceChild(root, "message");
                JsonArray toolCalls = getArr(msg, "tool_calls");
                if (toolCalls == null) break;
                int fallbackIdx = 0;
                for (JsonElement tcEl : toolCalls) {
                    if (!tcEl.isJsonObject()) continue;
                    JsonObject tc = tcEl.getAsJsonObject();
                    String id = getStr(tc, "id");
                    if (id.isEmpty()) id = "call_" + (++fallbackIdx);
                    JsonObject fn = getObj(tc, "function");
                    if (fn != null) {
                        String name = getStr(fn, "name");
                        if (!name.isEmpty()) {
                            String args = "{}";
                            JsonElement aEl = fn.get("arguments");
                            if (aEl != null && !aEl.isJsonNull()) {
                                args = aEl.isJsonPrimitive() ? aEl.getAsString() : GSON.toJson(aEl);
                            }
                            out.add(new AiToolCall(id, name, args));
                        }
                    }
                }
                break;
            }
            case OPENAI_RESPONSES:
            default: {
                JsonArray output = getArr(root, "output");
                if (output == null) break;
                for (JsonElement item : output) {
                    if (!item.isJsonObject()) continue;
                    JsonObject obj = item.getAsJsonObject();
                    if ("function_call".equals(getStr(obj, "type"))) {
                        String callId = getStr(obj, "call_id");
                        if (callId.isEmpty()) callId = getStr(obj, "id");
                        String name = getStr(obj, "name");
                        if (!name.isEmpty()) {
                            out.add(new AiToolCall(callId, name, getStr(obj, "arguments")));
                        }
                    }
                }
                break;
            }
        }
        return out;
    }

    public static void appendToolExchangeToBody(
            JsonObject workingBody,
            String rawAssistantResponseJson,
            AiProtocol proto,
            List<AiToolCall> calls,
            List<String> outputs) {
        appendToolExchangeToBody(
                workingBody, JsonParser.parseString(rawAssistantResponseJson).getAsJsonObject(),
                proto, calls, outputs);
    }

    static void appendToolExchangeToBody(
            JsonObject workingBody,
            JsonObject respRoot,
            AiProtocol proto,
            List<AiToolCall> calls,
            List<String> outputs) {
        switch (proto) {
            case ANTHROPIC: {
                JsonArray msgs = workingBody.getAsJsonArray("messages");
                JsonArray content = getArr(respRoot, "content");
                if (content != null) {
                    JsonObject asst = new JsonObject();
                    asst.addProperty("role", "assistant");
                    asst.add("content", content);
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
                JsonObject modelContent = firstGeminiContent(respRoot);
                if (modelContent != null) {
                    JsonObject copy = modelContent.deepCopy();
                    copy.addProperty("role", "model");
                    contents.add(copy);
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
                JsonObject msgObj = firstOpenAiChoiceChild(respRoot, "message");
                if (msgObj != null) {
                    JsonObject asst = msgObj.deepCopy();
                    if (!asst.has("role")) asst.addProperty("role", "assistant");
                    msgs.add(asst);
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
                JsonArray output = getArr(respRoot, "output");
                if (output != null) {
                    for (JsonElement item : output) {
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
                            String cid = getStr(src, "call_id");
                            copy.addProperty("call_id", cid.isEmpty() ? getStr(src, "id") : cid);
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
        String trimmed = AiModelUtil.safeTrim(raw);
        if (!trimmed.isEmpty()) {
            try {
                JsonElement el = JsonParser.parseString(trimmed);
                if (el.isJsonObject()) return el.getAsJsonObject();
            } catch (JsonParseException ignored) {}
        }
        JsonObject def = new JsonObject();
        def.addProperty("type", "object");
        def.add("properties", new JsonObject());
        return def;
    }

    private static JsonElement sanitizeGeminiElement(JsonElement el) {
        if (el == null) return null;
        if (el.isJsonObject()) {
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                String k = e.getKey();
                if ("$schema".equals(k) || "$defs".equals(k) || "definitions".equals(k)
                        || "additionalProperties".equals(k) || "title".equals(k)) {
                    continue;
                }
                out.add(k, sanitizeGeminiElement(e.getValue()));
            }
            return out;
        }
        if (el.isJsonArray()) {
            JsonArray out = new JsonArray();
            for (JsonElement item : el.getAsJsonArray()) {
                out.add(sanitizeGeminiElement(item));
            }
            return out;
        }
        return el;
    }

    // -------------------------------------------------------------------------
    // Error classification & /models catalog parsing
    // -------------------------------------------------------------------------

    static boolean isStreamOptionsError(String errorBody) {
        if (errorBody == null || errorBody.isEmpty()) return false;
        String lower = errorBody.toLowerCase(Locale.US);
        return lower.contains("stream_options") || lower.contains("include_usage");
    }

    static boolean isToolsUnsupportedError(String errorBody) {
        if (errorBody == null || errorBody.isEmpty()) return false;
        return TOOLS_UNSUPPORTED_RE.matcher(errorBody.toLowerCase(Locale.US)).find();
    }

    static String summarizeToolArgs(String argsJson) {
        String trimmed = AiModelUtil.safeTrim(argsJson);
        if (trimmed.isEmpty()) return "";
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                String q = getStr(obj, "query");
                if (!q.isEmpty()) return truncateShort(q, 48);
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    if (e.getValue() != null && e.getValue().isJsonPrimitive()) {
                        return truncateShort(e.getValue().getAsString(), 48);
                    }
                }
            }
        } catch (JsonParseException ignored) {}
        return truncateShort(trimmed, 48);
    }

    private static String truncateShort(String s, int max) {
        String clean = s.replace('\n', ' ').trim();
        return clean.length() > max ? clean.substring(0, max) + "\u2026" : clean;
    }

    /**
     * Parses a {@code /models} JSON catalog into {@link AiModelEntry} items, reading standard
     * API-declared metadata fields ({@code architecture.input_modalities}, {@code supported_parameters},
     * {@code capabilities}) and including audio transcription candidates.
     */
    public static List<AiModelEntry> parseModelEntriesResponse(
            String json, AiProtocol proto) throws IOException {
        JsonElement el = JsonParser.parseString(json);
        if (!el.isJsonObject()) throw new IOException("Invalid /models response");
        JsonObject root = el.getAsJsonObject();
        JsonArray arr = getArr(root, "data");
        if (arr == null) arr = getArr(root, "models");
        if (arr == null) throw new IOException("No models array found");

        List<AiModelEntry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement item : arr) {
            if (!item.isJsonObject()) continue;
            JsonObject obj = item.getAsJsonObject();
            String id = getStr(obj, "id");
            if (id.isEmpty()) id = getStr(obj, "name");
            if (id.startsWith("models/")) id = id.substring("models/".length());
            if (id.isEmpty() || seen.contains(id)) continue;

            if (proto == AiProtocol.GEMINI_NATIVE) {
                JsonArray methods = getArr(obj, "supportedGenerationMethods");
                if (methods != null) {
                    boolean supportsGen = false;
                    for (JsonElement m : methods) {
                        if (m.isJsonPrimitive() && "generateContent".equals(m.getAsString())) {
                            supportsGen = true;
                            break;
                        }
                    }
                    if (!supportsGen) continue;
                }
            }

            if (!AiModelUtil.isTextGenerationModel(id) && !isAudioTranscriptionCandidate(id)) continue;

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
            if (seen.add(entry.id)) {
                out.add(entry);
            }
        }
        out.sort(Comparator.comparing(e -> e.id, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static boolean isAudioTranscriptionCandidate(String id) {
        String lower = id.toLowerCase(Locale.US);
        return lower.contains("whisper") || lower.contains("transcribe");
    }

    private static void extractStandardApiCapabilities(JsonObject obj, AiModelEntry entry) {
        JsonObject arch = getObj(obj, "architecture");
        JsonArray modalities = getArr(arch, "input_modalities");
        if (modalities != null) {
            for (JsonElement mod : modalities) {
                if (!mod.isJsonPrimitive()) continue;
                String m = mod.getAsString().trim().toLowerCase(Locale.US);
                if ("image".equals(m)) entry.setCapability(AiModelEntry.CAP_VISION, true);
                else if ("audio".equals(m)) entry.setCapability(AiModelEntry.CAP_AUDIO, true);
            }
        }
        JsonArray params = getArr(obj, "supported_parameters");
        if (params != null) {
            for (JsonElement sp : params) {
                if (!sp.isJsonPrimitive()) continue;
                String p = sp.getAsString().trim().toLowerCase(Locale.US);
                if ("tools".equals(p)) entry.setCapability(AiModelEntry.CAP_TOOLS, true);
                else if ("reasoning".equals(p) || "include_reasoning".equals(p)) {
                    entry.setCapability(AiModelEntry.CAP_REASONING, true);
                }
            }
        }
        JsonObject caps = getObj(obj, "capabilities");
        if (caps != null) {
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
                || lower.contains("max_output_tokens")
                || lower.contains("maxoutputtokens")
                || lower.contains("unsupported")
                || lower.contains("unrecognized")
                || lower.contains("unknown field")
                || lower.contains("invalid argument");
    }

    static String extractJsonErrorMessage(JsonObject obj) {
        if (obj == null) return null;
        JsonElement errEl = obj.get("error");
        if (errEl != null && !errEl.isJsonNull()) {
            if (errEl.isJsonObject()) {
                JsonObject errObj = errEl.getAsJsonObject();
                String msg = getStr(errObj, "message");
                if (!msg.isEmpty()) return msg;
                String errType = getStr(errObj, "type");
                if (!errType.isEmpty()) return errType;
            } else if (errEl.isJsonPrimitive()) {
                String msg = errEl.getAsString().trim();
                if (!msg.isEmpty()) return msg;
            }
            return "AI provider returned an error";
        }
        String type = getStr(obj, "type");
        if ("error".equals(type)) {
            String msg = getStr(obj, "message");
            return !msg.isEmpty() ? msg : "AI stream error";
        }
        if ("response.failed".equals(type)) {
            String nested = extractJsonErrorMessage(getObj(obj, "response"));
            return nested != null ? nested : "AI response failed";
        }
        return null;
    }

    static String formatHttpError(int code, String body) {
        String detail = "";
        String trimmed = AiModelUtil.safeTrim(body);
        if (!trimmed.isEmpty()) {
            try {
                JsonElement el = JsonParser.parseString(trimmed);
                if (el.isJsonObject()) {
                    JsonObject obj = el.getAsJsonObject();
                    String errMsg = extractJsonErrorMessage(obj);
                    if (errMsg != null) {
                        detail = errMsg;
                    } else {
                        detail = getStr(obj, "message");
                        if (detail.isEmpty()) detail = getStr(obj, "detail");
                    }
                }
            } catch (JsonParseException ignored) {}
        }
        if (!detail.isEmpty()) {
            if (detail.length() > 140) detail = detail.substring(0, 140) + "...";
            return "HTTP " + code + ": " + detail;
        }
        return "HTTP " + code;
    }

    // -------------------------------------------------------------------------
    // Shared null-safe JSON traversal helpers
    // -------------------------------------------------------------------------

    static JsonObject getObj(JsonObject obj, String field) {
        if (obj == null) return null;
        JsonElement el = obj.get(field);
        return (el != null && el.isJsonObject()) ? el.getAsJsonObject() : null;
    }

    static JsonArray getArr(JsonObject obj, String field) {
        if (obj == null) return null;
        JsonElement el = obj.get(field);
        return (el != null && el.isJsonArray()) ? el.getAsJsonArray() : null;
    }

    static JsonObject firstGeminiContent(JsonObject root) {
        JsonArray cands = getArr(root, "candidates");
        if (cands == null || cands.size() == 0 || !cands.get(0).isJsonObject()) return null;
        return getObj(cands.get(0).getAsJsonObject(), "content");
    }

    static JsonArray firstGeminiParts(JsonObject root) {
        return getArr(firstGeminiContent(root), "parts");
    }

    static JsonObject firstOpenAiChoiceChild(JsonObject root, String childField) {
        JsonArray choices = getArr(root, "choices");
        if (choices == null || choices.size() == 0 || !choices.get(0).isJsonObject()) return null;
        return getObj(choices.get(0).getAsJsonObject(), childField);
    }

    static String getStr(JsonObject obj, String field) {
        if (obj == null) return "";
        JsonElement el = obj.get(field);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString() : "";
    }

    static int getInt(JsonObject obj, String field) {
        if (obj == null) return 0;
        JsonElement el = obj.get(field);
        if (el == null || !el.isJsonPrimitive()) return 0;
        try {
            return el.getAsInt();
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    static boolean getBool(JsonObject obj, String field) {
        if (obj == null) return false;
        JsonElement el = obj.get(field);
        return el != null && el.isJsonPrimitive() && el.getAsBoolean();
    }
}
