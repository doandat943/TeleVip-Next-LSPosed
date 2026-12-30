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
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Unified Server-Sent Events (SSE) accumulator and non-streaming response parser across
 * OpenAI Responses, OpenAI Chat Completions, Anthropic Messages, and Google Gemini Native.
 */
public final class AiSseParser {

    private static final int MAX_LINE_BUFFER_CHARS = 512 * 1024;

    private static final Pattern STREAM_REQUIRED_RE = Pattern.compile(
            "\"?stream\"?\\s*(?:must be|[:=]\\s*true)"
                    + "|must stream"
                    + "|stream(?:ing)? is required"
                    + "|requires streaming"
                    + "|only supports? stream"
                    + "|only streaming|streaming only"
                    + "|non-streaming|unsupported non-stream"
                    + "|不支持非流|请使用流式|仅支持流式|无头批处理");

    private AiSseParser() {}

    /**
     * Stateful single-pass SSE framing &amp; delta accumulator shared by streaming completions,
     * tool-calling rounds, and SSE-formatted responses to non-streaming calls.
     */
    static final class SseStreamAccumulator {
        final AiProtocol proto;
        final StringBuilder contentAcc = new StringBuilder();
        final StringBuilder thinkingAcc = new StringBuilder();
        final StringBuilder doneTextFallback = new StringBuilder();
        final StringBuilder doneThinkingFallback = new StringBuilder();
        final StringBuilder dataBuf = new StringBuilder();
        final StringBuilder rawNonSseBuf = new StringBuilder();
        final int[] usage = {0, 0};
        final List<JsonObject> rawEvents;
        boolean sawSseLine = false;
        JsonObject completedResponseObj = null;
        String lastStopReason = null;

        SseStreamAccumulator(AiProtocol proto, boolean collectEvents) {
            this.proto = proto;
            this.rawEvents = collectEvents ? new ArrayList<>() : null;
        }

        void feedLine(String line, AiCallHandle handle, AiStreamListener listener) throws IOException {
            String trimmed = stripBomAndTrim(line);
            if (trimmed.isEmpty()) {
                flushDataBuffer(handle, listener, true);
                return;
            }
            if (trimmed.startsWith(":") || trimmed.startsWith("event:")
                    || trimmed.startsWith("id:") || trimmed.startsWith("retry:")) {
                sawSseLine = true;
                return;
            }
            if (trimmed.startsWith("data:")) {
                sawSseLine = true;
                String data = trimmed.substring(5).trim();
                if (data.isEmpty() || "[DONE]".equals(data)) return;

                if (dataBuf.length() == 0) {
                    JsonObject single = parseSseJsonObject(data);
                    if (single != null) {
                        ingestEvent(single, handle, listener);
                    } else {
                        dataBuf.append(data);
                    }
                    return;
                }

                if (dataBuf.length() > MAX_LINE_BUFFER_CHARS) dataBuf.setLength(0);
                if (dataBuf.length() > 0) dataBuf.append('\n');
                dataBuf.append(data);
                if (!flushDataBuffer(handle, listener, false) && data.startsWith("{")) {
                    // Prior buffer was malformed garbage; recover on standalone JSON object
                    JsonObject standalone = parseSseJsonObject(data);
                    if (standalone != null) {
                        dataBuf.setLength(0);
                        ingestEvent(standalone, handle, listener);
                    }
                }
                return;
            }
            if (!sawSseLine && rawNonSseBuf.length() < MAX_LINE_BUFFER_CHARS) {
                if (rawNonSseBuf.length() > 0) rawNonSseBuf.append('\n');
                rawNonSseBuf.append(line);
            }
        }

        JsonObject buildFinalJsonObject() {
            return unwrapSseEventsToJsonObject(rawEvents, proto, contentAcc.toString(), thinkingAcc.toString());
        }

        private static boolean shouldRetainRawEvent(JsonObject obj, AiProtocol proto) {
            if (proto == AiProtocol.OPENAI_CHAT_COMPLETIONS) {
                if (AiProtocolCodec.getObj(obj, "usage") != null) return true;
                JsonObject delta = AiProtocolCodec.firstOpenAiChoiceChild(obj, "delta");
                return delta != null && AiProtocolCodec.getArr(delta, "tool_calls") != null;
            }
            if (proto == AiProtocol.OPENAI_RESPONSES) {
                String type = AiProtocolCodec.getStr(obj, "type");
                return !"response.output_text.delta".equals(type)
                        && !"response.reasoning_summary_text.delta".equals(type)
                        && !"response.reasoning_text.delta".equals(type);
            }
            return true;
        }

        void finishBuffer(AiCallHandle handle, AiStreamListener listener) throws IOException {
            if (!AiHttpClient.isCancelled(handle) && dataBuf.length() > 0) {
                flushDataBuffer(handle, listener, true);
            }
        }

        private boolean flushDataBuffer(
                AiCallHandle handle, AiStreamListener listener, boolean clearIfInvalid) throws IOException {
            if (dataBuf.length() == 0) return false;
            JsonObject ev = parseSseJsonObject(dataBuf.toString());
            if (ev == null) {
                if (clearIfInvalid) dataBuf.setLength(0);
                return false;
            }
            dataBuf.setLength(0);
            ingestEvent(ev, handle, listener);
            return true;
        }

        private void ingestEvent(JsonObject obj, AiCallHandle handle, AiStreamListener listener) throws IOException {
            String errMsg = AiProtocolCodec.extractJsonErrorMessage(obj);
            if (errMsg != null) throw new IOException(errMsg);

            if (rawEvents != null && shouldRetainRawEvent(obj, proto)) {
                rawEvents.add(obj);
            }
            String sr = extractEmptyStopReason(obj, proto);
            if (sr != null) {
                lastStopReason = sr;
            }

            SseDelta delta = parseSseData(obj, proto);
            if (delta != null) {
                if (delta.promptTokens > 0) usage[0] = delta.promptTokens;
                if (delta.completionTokens > 0) usage[1] = delta.completionTokens;
                boolean active = listener != null && !AiHttpClient.isCancelled(handle);
                if (!delta.thinking.isEmpty()) {
                    thinkingAcc.append(delta.thinking);
                    if (active) listener.onThinking(delta.thinking);
                }
                if (!delta.content.isEmpty()) {
                    contentAcc.append(delta.content);
                    if (active) listener.onDelta(delta.content);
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
                } else if ("response.completed".equals(type) || "response.done".equals(type)) {
                    JsonObject resp = AiProtocolCodec.getObj(obj, "response");
                    if (resp != null) completedResponseObj = resp;
                }
            }
        }

        void applyCompletionFallbacks(AiCallHandle handle, AiStreamListener listener) {
            if (AiHttpClient.isCancelled(handle)) return;
            boolean needText = contentAcc.length() == 0;
            boolean needThink = thinkingAcc.length() == 0;
            if (!needText && !needThink) return;

            if (completedResponseObj != null) {
                StringBuilder fbText = new StringBuilder();
                StringBuilder fbThinking = new StringBuilder();
                extractNonStreamingFields(completedResponseObj, proto, fbText, fbThinking, usage);
                if (needThink && fbThinking.length() > 0) {
                    thinkingAcc.append(fbThinking);
                    if (listener != null) listener.onThinking(fbThinking.toString());
                }
                if (needText && fbText.length() > 0) {
                    contentAcc.append(fbText);
                    if (listener != null) listener.onDelta(fbText.toString());
                }
                return;
            }
            if (needThink && doneThinkingFallback.length() > 0) {
                thinkingAcc.append(doneThinkingFallback);
                if (listener != null) listener.onThinking(doneThinkingFallback.toString());
            }
            if (needText && doneTextFallback.length() > 0) {
                contentAcc.append(doneTextFallback);
                if (listener != null) listener.onDelta(doneTextFallback.toString());
            }
        }

        String getNonSseJsonIfPresent() {
            if (sawSseLine || rawNonSseBuf.length() == 0) return null;
            String nonSse = stripBomAndTrim(rawNonSseBuf.toString());
            return nonSse.startsWith("{") ? nonSse : null;
        }
    }

    static String stripBomAndTrim(String raw) {
        if (raw == null) return "";
        String s = (!raw.isEmpty() && raw.charAt(0) == '\uFEFF') ? raw.substring(1) : raw;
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
        return STREAM_REQUIRED_RE.matcher(lower).find();
    }

    static boolean isStreamRequiredHttpStatus(int statusCode, String rawBody) {
        return (statusCode == 400 || statusCode == 403) && isStreamRequiredError(rawBody);
    }

    static JsonObject parseSseJsonObject(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty() || s.charAt(0) != '{') return null;
        try {
            JsonElement el = JsonParser.parseString(s);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (JsonParseException ignored) {
            return null;
        }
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
            SseStreamAccumulator acc = new SseStreamAccumulator(proto, false);
            for (String line : trimmed.split("\\r?\\n")) {
                acc.feedLine(line, null, null);
            }
            acc.finishBuffer(null, null);
            acc.applyCompletionFallbacks(null, null);
            String finalText = acc.contentAcc.toString().trim();
            if (finalText.isEmpty()) {
                throw new IOException(formatEmptyResponseError(
                        resolved.getProviderName(), acc.lastStopReason, acc.thinkingAcc.length() > 0));
            }
            return new AiResponse(
                    finalText, acc.thinkingAcc.toString().trim(), resolved.getModelId(),
                    latencyMs, acc.usage[0], acc.usage[1], false);
        }
        JsonElement el;
        try {
            el = JsonParser.parseString(trimmed);
        } catch (JsonParseException jpe) {
            throw new IOException("Invalid AI response from " + resolved.getProviderName() + ": " + jpe.getMessage(), jpe);
        }
        if (!el.isJsonObject()) {
            throw new IOException("Invalid AI response from " + resolved.getProviderName());
        }
        return parseNonStreamingJsonObject(el.getAsJsonObject(), proto, resolved, latencyMs);
    }

    static AiResponse parseNonStreamingJsonObject(
            JsonObject root,
            AiProtocol proto,
            AiResolvedModel resolved,
            long latencyMs) throws IOException {
        String errMsg = AiProtocolCodec.extractJsonErrorMessage(root);
        if (errMsg != null) throw new IOException(errMsg);

        StringBuilder text = new StringBuilder();
        StringBuilder thinking = new StringBuilder();
        int[] usage = {0, 0};
        extractNonStreamingFields(root, proto, text, thinking, usage);

        String finalText = text.toString().trim();
        if (finalText.isEmpty()) {
            throw new IOException(formatEmptyResponseError(
                    resolved.getProviderName(), extractEmptyStopReason(root, proto), thinking.length() > 0));
        }
        return new AiResponse(
                finalText, thinking.toString().trim(), resolved.getModelId(),
                latencyMs, usage[0], usage[1], false);
    }

    static String extractEmptyStopReason(JsonObject root, AiProtocol proto) {
        if (root == null) return null;
        switch (proto) {
            case GEMINI_NATIVE: {
                JsonObject feedback = AiProtocolCodec.getObj(root, "promptFeedback");
                String blockReason = AiProtocolCodec.getStr(feedback, "blockReason");
                if (!blockReason.isEmpty()) return blockReason;
                JsonArray cands = AiProtocolCodec.getArr(root, "candidates");
                if (cands != null && cands.size() > 0 && cands.get(0).isJsonObject()) {
                    String finish = AiProtocolCodec.getStr(cands.get(0).getAsJsonObject(), "finishReason");
                    if (!finish.isEmpty()
                            && !"STOP".equalsIgnoreCase(finish)
                            && !"FINISH_REASON_UNSPECIFIED".equalsIgnoreCase(finish)) {
                        return finish;
                    }
                }
                return null;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                JsonArray choices = AiProtocolCodec.getArr(root, "choices");
                if (choices != null && choices.size() > 0 && choices.get(0).isJsonObject()) {
                    String finish = AiProtocolCodec.getStr(choices.get(0).getAsJsonObject(), "finish_reason");
                    if (!finish.isEmpty()
                            && !"stop".equalsIgnoreCase(finish)
                            && !"tool_calls".equalsIgnoreCase(finish)) {
                        return finish;
                    }
                }
                return null;
            }
            case ANTHROPIC: {
                String stop = AiProtocolCodec.getStr(root, "stop_reason");
                if (stop.isEmpty()) {
                    JsonObject delta = AiProtocolCodec.getObj(root, "delta");
                    stop = AiProtocolCodec.getStr(delta, "stop_reason");
                }
                if (!stop.isEmpty()
                        && !"end_turn".equalsIgnoreCase(stop)
                        && !"tool_use".equalsIgnoreCase(stop)) {
                    return stop;
                }
                return null;
            }
            case OPENAI_RESPONSES:
            default: {
                String status = AiProtocolCodec.getStr(root, "status");
                if ("incomplete".equalsIgnoreCase(status)) {
                    JsonObject details = AiProtocolCodec.getObj(root, "incomplete_details");
                    String reason = AiProtocolCodec.getStr(details, "reason");
                    return !reason.isEmpty() ? reason : "incomplete";
                }
                if ("failed".equalsIgnoreCase(status)) {
                    return "failed";
                }
                return null;
            }
        }
    }

    static String formatEmptyResponseError(String providerName, String stopReason, boolean hasThinking) {
        if (stopReason != null && !stopReason.isEmpty()) {
            String r = stopReason.toUpperCase(Locale.US);
            if ("SAFETY".equals(r)
                    || "PROHIBITED_CONTENT".equals(r)
                    || "BLOCKLIST".equals(r)
                    || "SPII".equals(r)
                    || "RECITATION".equals(r)
                    || "IMAGE_SAFETY".equals(r)
                    || "CONTENT_FILTER".equals(r)
                    || "REFUSAL".equals(r)) {
                return providerName + " blocked the response (reason: " + stopReason + ")";
            }
            if ("MAX_TOKENS".equals(r) || "LENGTH".equals(r) || "MAX_OUTPUT_TOKENS".equals(r)) {
                return hasThinking
                        ? (providerName + " reached token limit while thinking (reason: " + stopReason
                                + "). Raise Max Tokens or lower Reasoning.")
                        : (providerName + " stopped without output (reason: " + stopReason + ")");
            }
            return "Empty AI response from " + providerName + " (reason: " + stopReason + ")";
        }
        if (hasThinking) {
            return providerName + " returned thinking only with no final answer";
        }
        return "Empty AI response from " + providerName;
    }

    public static void extractNonStreamingFields(
            JsonObject root,
            AiProtocol proto,
            StringBuilder text,
            StringBuilder thinking,
            int[] usage) {
        switch (proto) {
            case ANTHROPIC: {
                JsonArray content = AiProtocolCodec.getArr(root, "content");
                if (content != null) {
                    for (JsonElement el : content) {
                        if (!el.isJsonObject()) continue;
                        JsonObject block = el.getAsJsonObject();
                        String type = AiProtocolCodec.getStr(block, "type");
                        if ("thinking".equals(type)) thinking.append(AiProtocolCodec.getStr(block, "thinking"));
                        else if ("text".equals(type)) text.append(AiProtocolCodec.getStr(block, "text"));
                    }
                }
                extractUsage(AiProtocolCodec.getObj(root, "usage"), "input_tokens", "output_tokens", usage);
                break;
            }
            case GEMINI_NATIVE: {
                JsonArray parts = AiProtocolCodec.firstGeminiParts(root);
                if (parts != null) {
                    for (JsonElement pEl : parts) {
                        if (!pEl.isJsonObject()) continue;
                        JsonObject part = pEl.getAsJsonObject();
                        String t = AiProtocolCodec.getStr(part, "text");
                        if (AiProtocolCodec.getBool(part, "thought")) thinking.append(t);
                        else text.append(t);
                    }
                }
                extractUsage(AiProtocolCodec.getObj(root, "usageMetadata"),
                        "promptTokenCount", "candidatesTokenCount", usage);
                break;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                JsonObject msg = AiProtocolCodec.firstOpenAiChoiceChild(root, "message");
                if (msg != null) {
                    String reason = AiProtocolCodec.getStr(msg, "reasoning_content");
                    if (reason.isEmpty()) reason = AiProtocolCodec.getStr(msg, "reasoning");
                    if (!reason.isEmpty()) thinking.append(reason);
                    JsonElement cEl = msg.get("content");
                    if (cEl != null && !cEl.isJsonNull()) {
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
                extractUsage(AiProtocolCodec.getObj(root, "usage"), "prompt_tokens", "completion_tokens", usage);
                break;
            }
            case OPENAI_RESPONSES:
            default: {
                String outText = AiProtocolCodec.getStr(root, "output_text");
                if (!outText.isEmpty()) text.append(outText);
                JsonArray output = AiProtocolCodec.getArr(root, "output");
                if (output != null) {
                    boolean needText = text.length() == 0;
                    for (JsonElement outEl : output) {
                        if (!outEl.isJsonObject()) continue;
                        JsonObject outObj = outEl.getAsJsonObject();
                        if ("reasoning".equals(AiProtocolCodec.getStr(outObj, "type"))) {
                            JsonArray summary = AiProtocolCodec.getArr(outObj, "summary");
                            if (summary != null) {
                                for (JsonElement sEl : summary) {
                                    if (!sEl.isJsonObject()) continue;
                                    String sTxt = AiProtocolCodec.getStr(sEl.getAsJsonObject(), "text");
                                    if (!sTxt.isEmpty()) {
                                        if (thinking.length() > 0) thinking.append('\n');
                                        thinking.append(sTxt);
                                    }
                                }
                            }
                        }
                        if (needText) {
                            JsonArray content = AiProtocolCodec.getArr(outObj, "content");
                            if (content != null) {
                                for (JsonElement cEl : content) {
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
                }
                extractUsage(AiProtocolCodec.getObj(root, "usage"), "input_tokens", "output_tokens", usage);
                break;
            }
        }
    }

    private static void extractUsage(JsonObject u, String inKey, String outKey, int[] usage) {
        if (u == null || usage == null || usage.length < 2) return;
        int inTok = AiProtocolCodec.getInt(u, inKey);
        int outTok = AiProtocolCodec.getInt(u, outKey);
        if (inTok > 0) usage[0] = inTok;
        if (outTok > 0) usage[1] = outTok;
    }

    /**
     * Converts a raw SSE stream body into the standard non-streaming JSON response string.
     */
    static String unwrapSseToResponseJson(String raw, AiProtocol proto) throws IOException {
        if (!isSseResponseBody(raw)) return raw;
        SseStreamAccumulator acc = new SseStreamAccumulator(proto, true);
        for (String line : raw.split("\\r?\\n")) {
            acc.feedLine(line, null, null);
        }
        acc.finishBuffer(null, null);
        return AiProtocolCodec.GSON.toJson(acc.buildFinalJsonObject());
    }

    static JsonObject unwrapSseEventsToJsonObject(List<JsonObject> events, AiProtocol proto) {
        return unwrapSseEventsToJsonObject(events, proto, null, null);
    }

    static JsonObject unwrapSseEventsToJsonObject(
            List<JsonObject> events, AiProtocol proto, String preAccumulatedText, String preAccumulatedThinking) {
        if (events == null) return new JsonObject();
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
                    if ("message_start".equals(type)) {
                        JsonObject u = AiProtocolCodec.getObj(AiProtocolCodec.getObj(ev, "message"), "usage");
                        if (u != null) inTok = Math.max(inTok, AiProtocolCodec.getInt(u, "input_tokens"));
                    } else if ("message_delta".equals(type)) {
                        JsonObject u = AiProtocolCodec.getObj(ev, "usage");
                        if (u != null) outTok = Math.max(outTok, AiProtocolCodec.getInt(u, "output_tokens"));
                    } else if ("content_block_start".equals(type)) {
                        JsonObject rawBlk = AiProtocolCodec.getObj(ev, "content_block");
                        if (rawBlk == null) continue;
                        int idx = AiProtocolCodec.getInt(ev, "index");
                        JsonObject blk = rawBlk.deepCopy();
                        blocks.put(idx, blk);
                        String bType = AiProtocolCodec.getStr(blk, "type");
                        if ("text".equals(bType)) {
                            textBufs.put(idx, new StringBuilder(AiProtocolCodec.getStr(blk, "text")));
                        } else if ("thinking".equals(bType)) {
                            thinkBufs.put(idx, new StringBuilder(AiProtocolCodec.getStr(blk, "thinking")));
                            String initialSig = AiProtocolCodec.getStr(blk, "signature");
                            if (!initialSig.isEmpty()) sigBufs.put(idx, new StringBuilder(initialSig));
                        } else if ("tool_use".equals(bType)) {
                            jsonBufs.put(idx, new StringBuilder());
                        }
                    } else if ("content_block_delta".equals(type)) {
                        JsonObject d = AiProtocolCodec.getObj(ev, "delta");
                        if (d == null) continue;
                        int idx = AiProtocolCodec.getInt(ev, "index");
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
                        if (thinkBufs.containsKey(idx)) blk.addProperty("thinking", thinkBufs.get(idx).toString());
                        if (sigBufs.containsKey(idx) && sigBufs.get(idx).length() > 0) {
                            blk.addProperty("signature", sigBufs.get(idx).toString());
                        }
                    } else if ("tool_use".equals(bType) && jsonBufs.containsKey(idx)) {
                        String rawInput = jsonBufs.get(idx).toString().trim();
                        if (!rawInput.isEmpty()) {
                            try {
                                blk.add("input", JsonParser.parseString(rawInput));
                            } catch (JsonParseException ignored) {}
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
                return res;
            }
            case GEMINI_NATIVE: {
                JsonArray parts = new JsonArray();
                JsonObject usageMeta = null;
                for (JsonObject ev : events) {
                    JsonArray evParts = AiProtocolCodec.firstGeminiParts(ev);
                    if (evParts != null) {
                        for (JsonElement p : evParts) parts.add(p.deepCopy());
                    }
                    JsonObject um = AiProtocolCodec.getObj(ev, "usageMetadata");
                    if (um != null) usageMeta = um.deepCopy();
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
                return res;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                StringBuilder contentAcc = new StringBuilder();
                StringBuilder thinkAcc = new StringBuilder();
                JsonObject usageObj = null;
                Map<Integer, String> tcId = new LinkedHashMap<>();
                Map<Integer, String> tcName = new LinkedHashMap<>();
                Map<Integer, StringBuilder> tcArgs = new LinkedHashMap<>();
                for (JsonObject ev : events) {
                    JsonObject u = AiProtocolCodec.getObj(ev, "usage");
                    if (u != null) usageObj = u.deepCopy();
                    JsonObject delta = AiProtocolCodec.firstOpenAiChoiceChild(ev, "delta");
                    if (delta == null) continue;
                    String rc = AiProtocolCodec.getStr(delta, "reasoning_content");
                    if (rc.isEmpty()) rc = AiProtocolCodec.getStr(delta, "reasoning");
                    if (!rc.isEmpty()) thinkAcc.append(rc);
                    String c = AiProtocolCodec.getStr(delta, "content");
                    if (!c.isEmpty()) contentAcc.append(c);
                    JsonArray toolCalls = AiProtocolCodec.getArr(delta, "tool_calls");
                    if (toolCalls != null) {
                        for (JsonElement tcEl : toolCalls) {
                            if (!tcEl.isJsonObject()) continue;
                            JsonObject tc = tcEl.getAsJsonObject();
                            int idx = AiProtocolCodec.getInt(tc, "index");
                            String id = AiProtocolCodec.getStr(tc, "id");
                            if (!id.isEmpty()) tcId.put(idx, id);
                            JsonObject fn = AiProtocolCodec.getObj(tc, "function");
                            if (fn != null) {
                                String fnName = AiProtocolCodec.getStr(fn, "name");
                                if (!fnName.isEmpty()) tcName.put(idx, fnName);
                                String fnArgs = AiProtocolCodec.getStr(fn, "arguments");
                                if (!fnArgs.isEmpty()) {
                                    tcArgs.computeIfAbsent(idx, k -> new StringBuilder()).append(fnArgs);
                                }
                            }
                        }
                    }
                }
                JsonObject msg = new JsonObject();
                msg.addProperty("role", "assistant");
                String finalContent = (preAccumulatedText != null && !preAccumulatedText.isEmpty())
                        ? preAccumulatedText
                        : contentAcc.toString();
                String finalThink = (preAccumulatedThinking != null && !preAccumulatedThinking.isEmpty())
                        ? preAccumulatedThinking
                        : thinkAcc.toString();
                msg.addProperty("content", finalContent);
                if (!finalThink.isEmpty()) msg.addProperty("reasoning_content", finalThink);
                if (!tcName.isEmpty() || !tcArgs.isEmpty() || !tcId.isEmpty()) {
                    TreeSet<Integer> indices = new TreeSet<>();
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
                return res;
            }
            case OPENAI_RESPONSES:
            default: {
                JsonObject completed = null;
                JsonArray outputItems = new JsonArray();
                StringBuilder textAcc = new StringBuilder();
                StringBuilder thinkAcc = new StringBuilder();
                for (JsonObject ev : events) {
                    String type = AiProtocolCodec.getStr(ev, "type");
                    if ("response.completed".equals(type) || "response.done".equals(type)) {
                        JsonObject r = AiProtocolCodec.getObj(ev, "response");
                        if (r != null) completed = r;
                    } else if ("response.output_item.done".equals(type)) {
                        JsonObject item = AiProtocolCodec.getObj(ev, "item");
                        if (item != null) outputItems.add(item.deepCopy());
                    } else if ("response.output_text.delta".equals(type)) {
                        textAcc.append(AiProtocolCodec.getStr(ev, "delta"));
                    } else if ("response.reasoning_summary_text.delta".equals(type)
                            || "response.reasoning_text.delta".equals(type)) {
                        thinkAcc.append(AiProtocolCodec.getStr(ev, "delta"));
                    }
                }
                if (completed != null) return completed;
                JsonObject synthesized = new JsonObject();
                String finalThink = (preAccumulatedThinking != null && !preAccumulatedThinking.isEmpty())
                        ? preAccumulatedThinking
                        : thinkAcc.toString();
                String finalText = (preAccumulatedText != null && !preAccumulatedText.isEmpty())
                        ? preAccumulatedText
                        : textAcc.toString();
                if (!finalThink.isEmpty()) {
                    JsonObject rItem = new JsonObject();
                    rItem.addProperty("type", "reasoning");
                    JsonArray sumArr = new JsonArray();
                    JsonObject sObj = new JsonObject();
                    sObj.addProperty("type", "summary_text");
                    sObj.addProperty("text", finalThink);
                    sumArr.add(sObj);
                    rItem.add("summary", sumArr);
                    outputItems.add(rItem);
                }
                synthesized.add("output", outputItems);
                if (!finalText.isEmpty()) synthesized.addProperty("output_text", finalText);
                return synthesized;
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
        switch (proto) {
            case ANTHROPIC: {
                String type = AiProtocolCodec.getStr(obj, "type");
                if ("content_block_delta".equals(type)) {
                    JsonObject delta = AiProtocolCodec.getObj(obj, "delta");
                    if (delta == null) return null;
                    String dType = AiProtocolCodec.getStr(delta, "type");
                    if ("text_delta".equals(dType)) return new SseDelta(AiProtocolCodec.getStr(delta, "text"), "");
                    if ("thinking_delta".equals(dType)) return new SseDelta("", AiProtocolCodec.getStr(delta, "thinking"));
                } else if ("message_start".equals(type)) {
                    JsonObject u = AiProtocolCodec.getObj(AiProtocolCodec.getObj(obj, "message"), "usage");
                    if (u != null) return new SseDelta("", "", AiProtocolCodec.getInt(u, "input_tokens"), 0);
                } else if ("message_delta".equals(type)) {
                    JsonObject u = AiProtocolCodec.getObj(obj, "usage");
                    if (u != null) return new SseDelta("", "", 0, AiProtocolCodec.getInt(u, "output_tokens"));
                }
                return null;
            }
            case GEMINI_NATIVE: {
                StringBuilder c = new StringBuilder();
                StringBuilder t = new StringBuilder();
                JsonArray parts = AiProtocolCodec.firstGeminiParts(obj);
                if (parts != null) {
                    for (JsonElement pEl : parts) {
                        if (!pEl.isJsonObject()) continue;
                        JsonObject part = pEl.getAsJsonObject();
                        if (AiProtocolCodec.getBool(part, "thought")) t.append(AiProtocolCodec.getStr(part, "text"));
                        else c.append(AiProtocolCodec.getStr(part, "text"));
                    }
                }
                JsonObject u = AiProtocolCodec.getObj(obj, "usageMetadata");
                int pTok = u != null ? AiProtocolCodec.getInt(u, "promptTokenCount") : 0;
                int cTok = u != null ? AiProtocolCodec.getInt(u, "candidatesTokenCount") : 0;
                return (c.length() > 0 || t.length() > 0 || pTok > 0 || cTok > 0)
                        ? new SseDelta(c.toString(), t.toString(), pTok, cTok) : null;
            }
            case OPENAI_CHAT_COMPLETIONS: {
                String c = "";
                String t = "";
                JsonObject delta = AiProtocolCodec.firstOpenAiChoiceChild(obj, "delta");
                if (delta != null) {
                    c = AiProtocolCodec.getStr(delta, "content");
                    t = AiProtocolCodec.getStr(delta, "reasoning_content");
                    if (t.isEmpty()) t = AiProtocolCodec.getStr(delta, "reasoning");
                }
                JsonObject u = AiProtocolCodec.getObj(obj, "usage");
                int pTok = u != null ? AiProtocolCodec.getInt(u, "prompt_tokens") : 0;
                int cTok = u != null ? AiProtocolCodec.getInt(u, "completion_tokens") : 0;
                return (!c.isEmpty() || !t.isEmpty() || pTok > 0 || cTok > 0)
                        ? new SseDelta(c, t, pTok, cTok) : null;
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
                if ("response.completed".equals(type) || "response.done".equals(type)) {
                    JsonObject u = AiProtocolCodec.getObj(AiProtocolCodec.getObj(obj, "response"), "usage");
                    if (u != null) {
                        return new SseDelta("", "",
                                AiProtocolCodec.getInt(u, "input_tokens"),
                                AiProtocolCodec.getInt(u, "output_tokens"));
                    }
                }
                return null;
            }
        }
    }
}
