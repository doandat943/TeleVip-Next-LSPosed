package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Server-Sent Events (SSE) and non-streaming response parser across OpenAI Responses, Anthropic, and Gemini Native.
 */
final class AiSseParser {

    private AiSseParser() {}

    static JsonObject handleStreamEvent(
            JsonObject obj,
            AiProtocol proto,
            StringBuilder contentAcc,
            StringBuilder thinkingAcc,
            StringBuilder doneTextFallback,
            StringBuilder doneThinkingFallback,
            int[] usage,
            JsonObject completedResponseObj,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        String errMsg = extractSseErrorMessage(obj);
        if (errMsg != null) {
            throw new IOException(errMsg);
        }
        SseDelta delta = parseSseData(obj, proto);
        if (delta != null) {
            if (delta.promptTokens > 0) usage[0] = delta.promptTokens;
            if (delta.completionTokens > 0) usage[1] = delta.completionTokens;
            if (!delta.thinking.isEmpty()) {
                thinkingAcc.append(delta.thinking);
                if (listener != null && !(handle != null && handle.isCancelled())) {
                    listener.onThinking(delta.thinking);
                }
            }
            if (!delta.content.isEmpty()) {
                contentAcc.append(delta.content);
                if (listener != null && !(handle != null && handle.isCancelled())) {
                    listener.onDelta(delta.content);
                }
            }
        }
        if (proto == AiProtocol.OPENAI_RESPONSES) {
            String type = AiProtocolCodec.getStr(obj, "type");
            if ("response.output_text.done".equals(type)) {
                String t = AiProtocolCodec.getStr(obj, "text");
                if (!t.isEmpty()) doneTextFallback.append(t);
            } else if ("response.reasoning_summary_text.done".equals(type)
                    || "response.reasoning_text.done".equals(type)) {
                String t = AiProtocolCodec.getStr(obj, "text");
                if (!t.isEmpty()) {
                    if (doneThinkingFallback.length() > 0) doneThinkingFallback.append('\n');
                    doneThinkingFallback.append(t);
                }
            } else if (("response.completed".equals(type) || "response.done".equals(type))
                    && obj.has("response") && obj.get("response").isJsonObject()) {
                return obj.getAsJsonObject("response");
            }
        }
        return completedResponseObj;
    }

    static String stripBomAndTrim(String raw) {
        if (raw == null) return "";
        String s = raw;
        if (!s.isEmpty() && s.charAt(0) == '\uFEFF') {
            s = s.substring(1);
        }
        return s.trim();
    }

    static boolean isSseResponseBody(String raw) {
        String s = stripBomAndTrim(raw);
        if (s.isEmpty()) return false;
        char first = s.charAt(0);
        if (first == '{' || first == '[') return false;
        return s.startsWith("event:")
                || s.startsWith("data:")
                || s.startsWith(":")
                || s.startsWith("id:")
                || s.startsWith("retry:");
    }

    static boolean isStreamRequiredError(String errorBody) {
        if (errorBody == null || errorBody.trim().isEmpty()) return false;
        String lower = errorBody.replace("\\\"", "\"").toLowerCase(Locale.US);
        return lower.contains("stream must be")
                || lower.contains("\"stream\" must be")
                || lower.contains("stream=true")
                || lower.contains("stream: true")
                || lower.contains("stream:true")
                || lower.contains("\"stream\": true")
                || lower.contains("\"stream\":true")
                || lower.contains("must stream")
                || lower.contains("streaming is required")
                || lower.contains("requires streaming")
                || lower.contains("only support stream")
                || lower.contains("only supports stream")
                || lower.contains("only streaming")
                || lower.contains("streaming only")
                || lower.contains("non-streaming")
                || lower.contains("unsupported non-stream")
                || lower.contains("不支持非流")
                || lower.contains("请使用流式")
                || lower.contains("仅支持流式");
    }

    static boolean isStreamRequiredHttpStatus(int statusCode, String rawBody) {
        return (statusCode == 400 || statusCode == 403) && isStreamRequiredError(rawBody);
    }

    static String extractSseErrorMessage(JsonObject obj) {
        if (obj == null) return null;
        String type = AiProtocolCodec.getStr(obj, "type");
        if (obj.has("error") && !obj.get("error").isJsonNull()) {
            JsonElement errEl = obj.get("error");
            if (errEl.isJsonObject()) {
                JsonObject errObj = errEl.getAsJsonObject();
                String msg = AiProtocolCodec.getStr(errObj, "message");
                if (!msg.isEmpty()) return msg;
                String errType = AiProtocolCodec.getStr(errObj, "type");
                if (!errType.isEmpty()) return errType;
            } else if (errEl.isJsonPrimitive()) {
                String msg = errEl.getAsString().trim();
                if (!msg.isEmpty()) return msg;
            }
            return "AI provider returned an error";
        }
        if ("error".equals(type)) {
            String msg = AiProtocolCodec.getStr(obj, "message");
            if (!msg.isEmpty()) return msg;
            return "AI stream error";
        }
        if ("response.failed".equals(type)) {
            if (obj.has("response") && obj.get("response").isJsonObject()) {
                JsonObject resp = obj.getAsJsonObject("response");
                String nested = extractSseErrorMessage(resp);
                if (nested != null) return nested;
            }
            return "AI response failed";
        }
        return null;
    }

    static JsonObject parseSseJsonObject(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty() || s.charAt(0) != '{') return null;
        try {
            JsonElement el = JsonParser.parseString(s);
            return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static List<JsonObject> collectSseEventObjects(String sseBody) {
        List<JsonObject> events = new ArrayList<>();
        String[] lines = sseBody.split("\\r?\\n");
        StringBuilder dataBuf = new StringBuilder();
        for (String line : lines) {
            String trimmed = stripBomAndTrim(line);
            if (trimmed.isEmpty()) {
                if (dataBuf.length() > 0) {
                    JsonObject ev = parseSseJsonObject(dataBuf.toString());
                    dataBuf.setLength(0);
                    if (ev != null) events.add(ev);
                }
                continue;
            }
            if (trimmed.startsWith(":") || trimmed.startsWith("event:")
                    || trimmed.startsWith("id:") || trimmed.startsWith("retry:")) {
                continue;
            }
            if (trimmed.startsWith("data:")) {
                String data = trimmed.substring(5).trim();
                if (data.isEmpty() || "[DONE]".equals(data)) {
                    continue;
                }
                JsonObject singleObj = dataBuf.length() == 0 ? parseSseJsonObject(data) : null;
                if (singleObj != null) {
                    events.add(singleObj);
                } else {
                    if (dataBuf.length() > 0) dataBuf.append('\n');
                    dataBuf.append(data);
                    JsonObject joinedObj = parseSseJsonObject(dataBuf.toString());
                    if (joinedObj != null) {
                        dataBuf.setLength(0);
                        events.add(joinedObj);
                    }
                }
            }
        }
        if (dataBuf.length() > 0) {
            JsonObject ev = parseSseJsonObject(dataBuf.toString());
            if (ev != null) events.add(ev);
        }
        return events;
    }

    static AiResponse parseNonStreamingResponse(
            String json,
            AiProtocol proto,
            AiResolvedModel resolved,
            long latencyMs) throws IOException {
        String trimmed = stripBomAndTrim(json);
        if (trimmed.isEmpty()) {
            throw new IOException("Empty AI response from " + resolved.getProviderName());
        }
        if (isSseResponseBody(trimmed)) {
            return parseSseAsNonStreamingResponse(trimmed, proto, resolved, latencyMs);
        }
        JsonElement el;
        try {
            el = JsonParser.parseString(trimmed);
        } catch (JsonParseException jpe) {
            throw new IOException("Invalid AI response from " + resolved.getProviderName() + ": " + jpe.getMessage(), jpe);
        }
        if (el == null || !el.isJsonObject()) {
            throw new IOException("Invalid AI response from " + resolved.getProviderName());
        }
        return parseNonStreamingJsonObject(el.getAsJsonObject(), proto, resolved, latencyMs);
    }

    private static AiResponse parseSseAsNonStreamingResponse(
            String sseBody,
            AiProtocol proto,
            AiResolvedModel resolved,
            long latencyMs) throws IOException {
        StringBuilder text = new StringBuilder();
        StringBuilder thinking = new StringBuilder();
        StringBuilder doneTextFallback = new StringBuilder();
        StringBuilder doneThinkingFallback = new StringBuilder();
        int[] usage = {0, 0};
        JsonObject completedResponseObj = null;

        for (JsonObject ev : collectSseEventObjects(sseBody)) {
            completedResponseObj = handleStreamEvent(
                    ev, proto, text, thinking, doneTextFallback,
                    doneThinkingFallback, usage, completedResponseObj, null, null);
        }

        if (text.length() == 0) {
            if (completedResponseObj != null) {
                StringBuilder fbText = new StringBuilder();
                StringBuilder fbThinking = new StringBuilder();
                extractNonStreamingFields(completedResponseObj, proto, fbText, fbThinking, usage);
                text.append(fbText);
                if (thinking.length() == 0 && fbThinking.length() > 0) {
                    thinking.append(fbThinking);
                }
            } else if (doneTextFallback.length() > 0) {
                text.append(doneTextFallback);
            }
        }
        if (thinking.length() == 0) {
            if (completedResponseObj != null) {
                StringBuilder unusedText = new StringBuilder();
                StringBuilder fbThinking = new StringBuilder();
                extractNonStreamingFields(completedResponseObj, proto, unusedText, fbThinking, usage);
                if (fbThinking.length() > 0) {
                    thinking.append(fbThinking);
                }
            } else if (doneThinkingFallback.length() > 0) {
                thinking.append(doneThinkingFallback);
            }
        }

        String finalText = text.toString().trim();
        if (finalText.isEmpty()) {
            throw new IOException("Empty AI response from " + resolved.getProviderName());
        }
        return new AiResponse(
                finalText,
                thinking.toString().trim(),
                resolved.getModelId(),
                resolved.getProviderName(),
                latencyMs,
                usage[0],
                usage[1]);
    }

    private static AiResponse parseNonStreamingJsonObject(
            JsonObject root,
            AiProtocol proto,
            AiResolvedModel resolved,
            long latencyMs) throws IOException {
        String errMsg = extractSseErrorMessage(root);
        if (errMsg != null) {
            throw new IOException(errMsg);
        }
        StringBuilder text = new StringBuilder();
        StringBuilder thinking = new StringBuilder();
        int[] usage = {0, 0};
        extractNonStreamingFields(root, proto, text, thinking, usage);

        String finalText = text.toString().trim();
        if (finalText.isEmpty()) {
            throw new IOException("Empty AI response from " + resolved.getProviderName());
        }
        return new AiResponse(
                finalText,
                thinking.toString().trim(),
                resolved.getModelId(),
                resolved.getProviderName(),
                latencyMs,
                usage[0],
                usage[1]);
    }

    static void extractNonStreamingFields(
            JsonObject root,
            AiProtocol proto,
            StringBuilder text,
            StringBuilder thinking,
            int[] usage) {
        switch (proto) {
            case ANTHROPIC: {
                if (root.has("content") && root.get("content").isJsonArray()) {
                    for (JsonElement el : root.getAsJsonArray("content")) {
                        if (!el.isJsonObject()) continue;
                        JsonObject block = el.getAsJsonObject();
                        String type = AiProtocolCodec.getStr(block, "type");
                        if ("thinking".equals(type)) {
                            thinking.append(AiProtocolCodec.getStr(block, "thinking"));
                        } else if ("text".equals(type)) {
                            text.append(AiProtocolCodec.getStr(block, "text"));
                        }
                    }
                }
                if (root.has("usage") && root.get("usage").isJsonObject()) {
                    JsonObject u = root.getAsJsonObject("usage");
                    int inTok = AiProtocolCodec.getInt(u, "input_tokens");
                    int outTok = AiProtocolCodec.getInt(u, "output_tokens");
                    if (inTok > 0) usage[0] = inTok;
                    if (outTok > 0) usage[1] = outTok;
                }
                break;
            }
            case GEMINI_NATIVE: {
                if (root.has("candidates") && root.get("candidates").isJsonArray()) {
                    JsonArray cands = root.getAsJsonArray("candidates");
                    if (cands.size() > 0 && cands.get(0).isJsonObject()) {
                        JsonObject cand = cands.get(0).getAsJsonObject();
                        JsonObject content = cand.has("content") && cand.get("content").isJsonObject()
                                ? cand.getAsJsonObject("content") : null;
                        if (content != null && content.has("parts") && content.get("parts").isJsonArray()) {
                            for (JsonElement pEl : content.getAsJsonArray("parts")) {
                                if (!pEl.isJsonObject()) continue;
                                JsonObject part = pEl.getAsJsonObject();
                                boolean isThought = part.has("thought") && part.get("thought").isJsonPrimitive()
                                        && part.get("thought").getAsBoolean();
                                String t = AiProtocolCodec.getStr(part, "text");
                                if (isThought) {
                                    thinking.append(t);
                                } else {
                                    text.append(t);
                                }
                            }
                        }
                    }
                }
                if (root.has("usageMetadata") && root.get("usageMetadata").isJsonObject()) {
                    JsonObject u = root.getAsJsonObject("usageMetadata");
                    int inTok = AiProtocolCodec.getInt(u, "promptTokenCount");
                    int outTok = AiProtocolCodec.getInt(u, "candidatesTokenCount");
                    if (inTok > 0) usage[0] = inTok;
                    if (outTok > 0) usage[1] = outTok;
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
                        if (msg != null) {
                            String reason = AiProtocolCodec.getStr(msg, "reasoning_content");
                            if (reason.isEmpty()) {
                                reason = AiProtocolCodec.getStr(msg, "reasoning");
                            }
                            if (!reason.isEmpty()) {
                                thinking.append(reason);
                            }
                            if (msg.has("content") && !msg.get("content").isJsonNull()) {
                                JsonElement cEl = msg.get("content");
                                if (cEl.isJsonPrimitive()) {
                                    text.append(cEl.getAsString());
                                } else if (cEl.isJsonArray()) {
                                    for (JsonElement part : cEl.getAsJsonArray()) {
                                        if (part.isJsonObject()) {
                                            text.append(AiProtocolCodec.getStr(part.getAsJsonObject(), "text"));
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (root.has("usage") && root.get("usage").isJsonObject()) {
                    JsonObject u = root.getAsJsonObject("usage");
                    int inTok = AiProtocolCodec.getInt(u, "prompt_tokens");
                    int outTok = AiProtocolCodec.getInt(u, "completion_tokens");
                    if (inTok > 0) usage[0] = inTok;
                    if (outTok > 0) usage[1] = outTok;
                }
                break;
            }
            case OPENAI_RESPONSES:
            default: {
                if (root.has("output_text") && root.get("output_text").isJsonPrimitive()) {
                    text.append(root.get("output_text").getAsString());
                }
                if (root.has("output") && root.get("output").isJsonArray()) {
                    boolean needText = text.length() == 0;
                    for (JsonElement outEl : root.getAsJsonArray("output")) {
                        if (!outEl.isJsonObject()) continue;
                        JsonObject outObj = outEl.getAsJsonObject();
                        String outType = AiProtocolCodec.getStr(outObj, "type");
                        if ("reasoning".equals(outType) && outObj.has("summary") && outObj.get("summary").isJsonArray()) {
                            for (JsonElement sEl : outObj.getAsJsonArray("summary")) {
                                if (!sEl.isJsonObject()) continue;
                                String sTxt = AiProtocolCodec.getStr(sEl.getAsJsonObject(), "text");
                                if (!sTxt.isEmpty()) {
                                    if (thinking.length() > 0) thinking.append('\n');
                                    thinking.append(sTxt);
                                }
                            }
                        }
                        if (needText && outObj.has("content") && outObj.get("content").isJsonArray()) {
                            for (JsonElement cEl : outObj.getAsJsonArray("content")) {
                                if (!cEl.isJsonObject()) continue;
                                JsonObject cObj = cEl.getAsJsonObject();
                                String type = AiProtocolCodec.getStr(cObj, "type");
                                if ("output_text".equals(type) || "text".equals(type)) {
                                    text.append(AiProtocolCodec.getStr(cObj, "text"));
                                }
                            }
                        }
                    }
                }
                if (root.has("usage") && root.get("usage").isJsonObject()) {
                    JsonObject u = root.getAsJsonObject("usage");
                    int inTok = AiProtocolCodec.getInt(u, "input_tokens");
                    int outTok = AiProtocolCodec.getInt(u, "output_tokens");
                    if (inTok > 0) usage[0] = inTok;
                    if (outTok > 0) usage[1] = outTok;
                }
                break;
            }
        }
    }

    /**
     * Converts an SSE stream returned to a raw JSON call (such as native tool-calling rounds)
     * into the standard non-streaming JSON response object for {@code proto}.
     */
    static String unwrapSseToResponseJson(String raw, AiProtocol proto) throws IOException {
        if (!isSseResponseBody(raw)) return raw;
        return unwrapSseEventsToResponseJson(collectSseEventObjects(raw), proto);
    }

    static String unwrapSseEventsToResponseJson(List<JsonObject> events, AiProtocol proto) throws IOException {
        if (events == null) return "{}";
        for (JsonObject ev : events) {
            String errMsg = extractSseErrorMessage(ev);
            if (errMsg != null) {
                throw new IOException(errMsg);
            }
        }

        switch (proto) {
            case ANTHROPIC: {
                Map<Integer, JsonObject> blocks = new LinkedHashMap<>();
                Map<Integer, StringBuilder> textBufs = new LinkedHashMap<>();
                Map<Integer, StringBuilder> thinkBufs = new LinkedHashMap<>();
                Map<Integer, StringBuilder> sigBufs = new LinkedHashMap<>();
                Map<Integer, StringBuilder> jsonBufs = new LinkedHashMap<>();
                int inTok = 0;
                int outTok = 0;
                for (JsonObject ev : events) {
                    String type = AiProtocolCodec.getStr(ev, "type");
                    if ("message_start".equals(type) && ev.has("message") && ev.get("message").isJsonObject()) {
                        JsonObject msg = ev.getAsJsonObject("message");
                        if (msg.has("usage") && msg.get("usage").isJsonObject()) {
                            inTok = Math.max(inTok, AiProtocolCodec.getInt(msg.getAsJsonObject("usage"), "input_tokens"));
                        }
                    } else if ("message_delta".equals(type) && ev.has("usage") && ev.get("usage").isJsonObject()) {
                        outTok = Math.max(outTok, AiProtocolCodec.getInt(ev.getAsJsonObject("usage"), "output_tokens"));
                    } else if ("content_block_start".equals(type)
                            && ev.has("content_block") && ev.get("content_block").isJsonObject()) {
                        int idx = AiProtocolCodec.getInt(ev, "index");
                        JsonObject blk = ev.getAsJsonObject("content_block").deepCopy();
                        blocks.put(idx, blk);
                        String bType = AiProtocolCodec.getStr(blk, "type");
                        if ("text".equals(bType)) {
                            textBufs.put(idx, new StringBuilder(AiProtocolCodec.getStr(blk, "text")));
                        } else if ("thinking".equals(bType)) {
                            thinkBufs.put(idx, new StringBuilder(AiProtocolCodec.getStr(blk, "thinking")));
                            String initialSig = AiProtocolCodec.getStr(blk, "signature");
                            if (!initialSig.isEmpty()) {
                                sigBufs.put(idx, new StringBuilder(initialSig));
                            }
                        } else if ("tool_use".equals(bType)) {
                            jsonBufs.put(idx, new StringBuilder());
                        }
                    } else if ("content_block_delta".equals(type)
                            && ev.has("delta") && ev.get("delta").isJsonObject()) {
                        int idx = AiProtocolCodec.getInt(ev, "index");
                        JsonObject d = ev.getAsJsonObject("delta");
                        String dType = AiProtocolCodec.getStr(d, "type");
                        if ("text_delta".equals(dType)) {
                            textBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(AiProtocolCodec.getStr(d, "text"));
                            blocks.computeIfAbsent(idx, k -> {
                                JsonObject o = new JsonObject();
                                o.addProperty("type", "text");
                                return o;
                            });
                        } else if ("thinking_delta".equals(dType)) {
                            thinkBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(AiProtocolCodec.getStr(d, "thinking"));
                            blocks.computeIfAbsent(idx, k -> {
                                JsonObject o = new JsonObject();
                                o.addProperty("type", "thinking");
                                return o;
                            });
                        } else if ("signature_delta".equals(dType)) {
                            sigBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(AiProtocolCodec.getStr(d, "signature"));
                        } else if ("input_json_delta".equals(dType)) {
                            jsonBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(AiProtocolCodec.getStr(d, "partial_json"));
                        }
                    }
                }
                JsonArray content = new JsonArray();
                for (Map.Entry<Integer, JsonObject> e : blocks.entrySet()) {
                    int idx = e.getKey();
                    JsonObject blk = e.getValue();
                    String bType = AiProtocolCodec.getStr(blk, "type");
                    if ("text".equals(bType) && textBufs.containsKey(idx)) {
                        blk.addProperty("text", textBufs.get(idx).toString());
                    } else if ("thinking".equals(bType)) {
                        if (thinkBufs.containsKey(idx)) {
                            blk.addProperty("thinking", thinkBufs.get(idx).toString());
                        }
                        if (sigBufs.containsKey(idx) && sigBufs.get(idx).length() > 0) {
                            blk.addProperty("signature", sigBufs.get(idx).toString());
                        }
                    } else if ("tool_use".equals(bType) && jsonBufs.containsKey(idx)) {
                        String rawInput = jsonBufs.get(idx).toString().trim();
                        if (!rawInput.isEmpty()) {
                            try {
                                blk.add("input", JsonParser.parseString(rawInput));
                            } catch (Throwable ignored) {}
                        }
                    }
                    content.add(blk);
                }
                JsonObject res = new JsonObject();
                res.add("content", content);
                JsonObject usage = new JsonObject();
                usage.addProperty("input_tokens", inTok);
                usage.addProperty("output_tokens", outTok);
                res.add("usage", usage);
                return AiProtocolCodec.GSON.toJson(res);
            }
            case GEMINI_NATIVE: {
                JsonArray parts = new JsonArray();
                JsonObject usageMeta = null;
                for (JsonObject ev : events) {
                    if (ev.has("candidates") && ev.get("candidates").isJsonArray()) {
                        JsonArray cands = ev.getAsJsonArray("candidates");
                        if (cands.size() > 0 && cands.get(0).isJsonObject()) {
                            JsonObject candObj = cands.get(0).getAsJsonObject();
                            JsonObject content = (candObj.has("content") && candObj.get("content").isJsonObject())
                                    ? candObj.getAsJsonObject("content") : null;
                            if (content != null && content.has("parts") && content.get("parts").isJsonArray()) {
                                for (JsonElement p : content.getAsJsonArray("parts")) {
                                    parts.add(p.deepCopy());
                                }
                            }
                        }
                    }
                    if (ev.has("usageMetadata") && ev.get("usageMetadata").isJsonObject()) {
                        usageMeta = ev.getAsJsonObject("usageMetadata").deepCopy();
                    }
                }
                JsonObject content = new JsonObject();
                content.addProperty("role", "model");
                content.add("parts", parts);
                JsonObject cand = new JsonObject();
                cand.add("content", content);
                JsonArray cands = new JsonArray();
                cands.add(cand);
                JsonObject res = new JsonObject();
                res.add("candidates", cands);
                if (usageMeta != null) res.add("usageMetadata", usageMeta);
                return AiProtocolCodec.GSON.toJson(res);
            }
            case OPENAI_CHAT_COMPLETIONS: {
                StringBuilder contentAcc = new StringBuilder();
                StringBuilder thinkAcc = new StringBuilder();
                JsonObject usageObj = null;
                Map<Integer, String> tcId = new LinkedHashMap<>();
                Map<Integer, String> tcName = new LinkedHashMap<>();
                Map<Integer, StringBuilder> tcArgs = new LinkedHashMap<>();
                for (JsonObject ev : events) {
                    if (ev.has("usage") && ev.get("usage").isJsonObject()) {
                        usageObj = ev.getAsJsonObject("usage").deepCopy();
                    }
                    if (!ev.has("choices") || !ev.get("choices").isJsonArray()) continue;
                    JsonArray choices = ev.getAsJsonArray("choices");
                    if (choices.size() == 0 || !choices.get(0).isJsonObject()) continue;
                    JsonObject choice = choices.get(0).getAsJsonObject();
                    JsonObject delta = choice.has("delta") && choice.get("delta").isJsonObject()
                            ? choice.getAsJsonObject("delta") : null;
                    if (delta == null) continue;
                    String rc = AiProtocolCodec.getStr(delta, "reasoning_content");
                    if (rc.isEmpty()) rc = AiProtocolCodec.getStr(delta, "reasoning");
                    if (!rc.isEmpty()) thinkAcc.append(rc);
                    String c = AiProtocolCodec.getStr(delta, "content");
                    if (!c.isEmpty()) contentAcc.append(c);
                    if (delta.has("tool_calls") && delta.get("tool_calls").isJsonArray()) {
                        for (JsonElement tcEl : delta.getAsJsonArray("tool_calls")) {
                            if (!tcEl.isJsonObject()) continue;
                            JsonObject tc = tcEl.getAsJsonObject();
                            int idx = AiProtocolCodec.getInt(tc, "index");
                            String id = AiProtocolCodec.getStr(tc, "id");
                            if (!id.isEmpty()) tcId.put(idx, id);
                            if (tc.has("function") && tc.get("function").isJsonObject()) {
                                JsonObject fn = tc.getAsJsonObject("function");
                                String fnName = AiProtocolCodec.getStr(fn, "name");
                                if (!fnName.isEmpty()) tcName.put(idx, fnName);
                                StringBuilder argBuf = tcArgs.computeIfAbsent(idx, k -> new StringBuilder());
                                String fnArgs = AiProtocolCodec.getStr(fn, "arguments");
                                if (!fnArgs.isEmpty()) {
                                    argBuf.append(fnArgs);
                                }
                            } else {
                                tcArgs.computeIfAbsent(idx, k -> new StringBuilder());
                            }
                        }
                    }
                }
                JsonObject msg = new JsonObject();
                msg.addProperty("role", "assistant");
                msg.addProperty("content", contentAcc.toString());
                if (thinkAcc.length() > 0) {
                    msg.addProperty("reasoning_content", thinkAcc.toString());
                }
                if (!tcName.isEmpty() || !tcArgs.isEmpty() || !tcId.isEmpty()) {
                    java.util.TreeSet<Integer> indices = new java.util.TreeSet<>();
                    indices.addAll(tcName.keySet());
                    indices.addAll(tcArgs.keySet());
                    indices.addAll(tcId.keySet());
                    JsonArray tcs = new JsonArray();
                    for (Integer idx : indices) {
                        JsonObject fn = new JsonObject();
                        fn.addProperty("name", tcName.getOrDefault(idx, ""));
                        StringBuilder argBuf = tcArgs.get(idx);
                        String argsStr = argBuf != null ? argBuf.toString() : "";
                        fn.addProperty("arguments", argsStr.isEmpty() ? "{}" : argsStr);
                        JsonObject tc = new JsonObject();
                        tc.addProperty("id", tcId.getOrDefault(idx, "call_" + idx));
                        tc.addProperty("type", "function");
                        tc.add("function", fn);
                        tcs.add(tc);
                    }
                    msg.add("tool_calls", tcs);
                }
                JsonObject choice = new JsonObject();
                choice.add("message", msg);
                JsonArray choices = new JsonArray();
                choices.add(choice);
                JsonObject res = new JsonObject();
                res.add("choices", choices);
                if (usageObj != null) res.add("usage", usageObj);
                return AiProtocolCodec.GSON.toJson(res);
            }
            case OPENAI_RESPONSES:
            default: {
                JsonObject completed = null;
                JsonArray outputItems = new JsonArray();
                StringBuilder textAcc = new StringBuilder();
                StringBuilder thinkAcc = new StringBuilder();
                for (JsonObject ev : events) {
                    String type = AiProtocolCodec.getStr(ev, "type");
                    if (("response.completed".equals(type) || "response.done".equals(type))
                            && ev.has("response") && ev.get("response").isJsonObject()) {
                        completed = ev.getAsJsonObject("response");
                    } else if ("response.output_item.done".equals(type)
                            && ev.has("item") && ev.get("item").isJsonObject()) {
                        outputItems.add(ev.getAsJsonObject("item").deepCopy());
                    } else if ("response.output_text.delta".equals(type)) {
                        textAcc.append(AiProtocolCodec.getStr(ev, "delta"));
                    } else if ("response.reasoning_summary_text.delta".equals(type)
                            || "response.reasoning_text.delta".equals(type)) {
                        thinkAcc.append(AiProtocolCodec.getStr(ev, "delta"));
                    }
                }
                if (completed != null) {
                    return AiProtocolCodec.GSON.toJson(completed);
                }
                JsonObject synthesized = new JsonObject();
                if (thinkAcc.length() > 0) {
                    JsonObject rItem = new JsonObject();
                    rItem.addProperty("type", "reasoning");
                    JsonArray sumArr = new JsonArray();
                    JsonObject sObj = new JsonObject();
                    sObj.addProperty("type", "summary_text");
                    sObj.addProperty("text", thinkAcc.toString());
                    sumArr.add(sObj);
                    rItem.add("summary", sumArr);
                    outputItems.add(rItem);
                }
                synthesized.add("output", outputItems);
                if (textAcc.length() > 0) {
                    synthesized.addProperty("output_text", textAcc.toString());
                }
                return AiProtocolCodec.GSON.toJson(synthesized);
            }
        }
    }

    static final class SseDelta {
        final String content;
        final String thinking;
        final int promptTokens;
        final int completionTokens;

        SseDelta(String content, String thinking) {
            this(content, thinking, 0, 0);
        }

        SseDelta(String content, String thinking, int promptTokens, int completionTokens) {
            this.content = content != null ? content : "";
            this.thinking = thinking != null ? thinking : "";
            this.promptTokens = Math.max(0, promptTokens);
            this.completionTokens = Math.max(0, completionTokens);
        }
    }

    static SseDelta parseSseData(String dataJson, AiProtocol proto) {
        JsonObject obj = parseSseJsonObject(dataJson);
        return obj != null ? parseSseData(obj, proto) : null;
    }

    private static SseDelta parseSseData(JsonObject obj, AiProtocol proto) {
        try {
            if (obj == null) return null;

            switch (proto) {
                case ANTHROPIC: {
                    String type = AiProtocolCodec.getStr(obj, "type");
                    if ("content_block_delta".equals(type) && obj.has("delta") && obj.get("delta").isJsonObject()) {
                        JsonObject delta = obj.getAsJsonObject("delta");
                        String dType = AiProtocolCodec.getStr(delta, "type");
                        if ("text_delta".equals(dType)) {
                            return new SseDelta(AiProtocolCodec.getStr(delta, "text"), "");
                        }
                        if ("thinking_delta".equals(dType)) {
                            return new SseDelta("", AiProtocolCodec.getStr(delta, "thinking"));
                        }
                    }
                    if ("message_start".equals(type)
                            && obj.has("message") && obj.get("message").isJsonObject()) {
                        JsonObject msg = obj.getAsJsonObject("message");
                        if (msg.has("usage") && msg.get("usage").isJsonObject()) {
                            return new SseDelta("", "", AiProtocolCodec.getInt(msg.getAsJsonObject("usage"), "input_tokens"), 0);
                        }
                    }
                    if ("message_delta".equals(type)
                            && obj.has("usage") && obj.get("usage").isJsonObject()) {
                        return new SseDelta("", "", 0, AiProtocolCodec.getInt(obj.getAsJsonObject("usage"), "output_tokens"));
                    }
                    return null;
                }
                case GEMINI_NATIVE: {
                    StringBuilder c = new StringBuilder();
                    StringBuilder t = new StringBuilder();
                    int pTok = 0;
                    int cTok = 0;
                    if (obj.has("candidates") && obj.get("candidates").isJsonArray()) {
                        JsonArray cands = obj.getAsJsonArray("candidates");
                        if (cands.size() > 0 && cands.get(0).isJsonObject()) {
                            JsonObject candObj = cands.get(0).getAsJsonObject();
                            JsonObject content = (candObj.has("content") && candObj.get("content").isJsonObject())
                                    ? candObj.getAsJsonObject("content") : null;
                            if (content != null && content.has("parts") && content.get("parts").isJsonArray()) {
                                for (JsonElement pEl : content.getAsJsonArray("parts")) {
                                    if (!pEl.isJsonObject()) continue;
                                    JsonObject part = pEl.getAsJsonObject();
                                    boolean isThought = part.has("thought") && part.get("thought").isJsonPrimitive()
                                            && part.get("thought").getAsBoolean();
                                    if (isThought) t.append(AiProtocolCodec.getStr(part, "text"));
                                    else c.append(AiProtocolCodec.getStr(part, "text"));
                                }
                            }
                        }
                    }
                    if (obj.has("usageMetadata") && obj.get("usageMetadata").isJsonObject()) {
                        JsonObject u = obj.getAsJsonObject("usageMetadata");
                        pTok = AiProtocolCodec.getInt(u, "promptTokenCount");
                        cTok = AiProtocolCodec.getInt(u, "candidatesTokenCount");
                    }
                    if (c.length() > 0 || t.length() > 0 || pTok > 0 || cTok > 0) {
                        return new SseDelta(c.toString(), t.toString(), pTok, cTok);
                    }
                    return null;
                }
                case OPENAI_CHAT_COMPLETIONS: {
                    String c = "";
                    String t = "";
                    int pTok = 0;
                    int cTok = 0;
                    if (obj.has("choices") && obj.get("choices").isJsonArray()) {
                        JsonArray choices = obj.getAsJsonArray("choices");
                        if (choices.size() > 0 && choices.get(0).isJsonObject()) {
                            JsonObject choice = choices.get(0).getAsJsonObject();
                            JsonObject delta = choice.has("delta") && choice.get("delta").isJsonObject()
                                    ? choice.getAsJsonObject("delta") : null;
                            if (delta != null) {
                                c = AiProtocolCodec.getStr(delta, "content");
                                t = AiProtocolCodec.getStr(delta, "reasoning_content");
                                if (t.isEmpty()) {
                                    t = AiProtocolCodec.getStr(delta, "reasoning");
                                }
                            }
                        }
                    }
                    if (obj.has("usage") && obj.get("usage").isJsonObject()) {
                        JsonObject u = obj.getAsJsonObject("usage");
                        pTok = AiProtocolCodec.getInt(u, "prompt_tokens");
                        cTok = AiProtocolCodec.getInt(u, "completion_tokens");
                    }
                    if (!c.isEmpty() || !t.isEmpty() || pTok > 0 || cTok > 0) {
                        return new SseDelta(c, t, pTok, cTok);
                    }
                    return null;
                }
                case OPENAI_RESPONSES:
                default: {
                    String type = AiProtocolCodec.getStr(obj, "type");
                    if ("response.output_text.delta".equals(type)) {
                        return new SseDelta(AiProtocolCodec.getStr(obj, "delta"), "");
                    }
                    if ("response.reasoning_summary_text.delta".equals(type)
                            || "response.reasoning_text.delta".equals(type)) {
                        return new SseDelta("", AiProtocolCodec.getStr(obj, "delta"));
                    }
                    if (("response.completed".equals(type) || "response.done".equals(type))
                            && obj.has("response") && obj.get("response").isJsonObject()) {
                        JsonObject r = obj.getAsJsonObject("response");
                        if (r.has("usage") && r.get("usage").isJsonObject()) {
                            JsonObject u = r.getAsJsonObject("usage");
                            return new SseDelta("", "", AiProtocolCodec.getInt(u, "input_tokens"), AiProtocolCodec.getInt(u, "output_tokens"));
                        }
                    }
                    return null;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

}
