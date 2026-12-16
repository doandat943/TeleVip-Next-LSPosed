package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.Locale;

import okhttp3.Call;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * Package-internal SSE line-streaming executor for {@link AiHttpClient}.
 */
final class AiSseStreamExecutor {

    private AiSseStreamExecutor() {}

    static AiResponse executeSingleStreaming(
            AiResolvedModel resolved,
            AiProtocol proto,
            String apiKey,
            AiRequest req,
            boolean includeOptional,
            boolean includeStreamOptions,
            AiCallHandle handle,
            AiStreamListener listener,
            long startNs) throws IOException {
        String url = AiProtocolCodec.buildCompletionEndpointUrl(resolved.getBaseUrl(), proto, resolved.getModelId(), true);
        JsonObject payload = AiProtocolCodec.buildRequestBody(
                resolved, proto, req, true, includeOptional, includeStreamOptions);

        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", AiHttpClient.USER_AGENT)
                .header("Accept", "text/event-stream")
                .post(RequestBody.create(AiHttpClient.GSON.toJson(payload), AiHttpClient.JSON_MEDIA));
        AiHttpClient.applyAuthHeaders(rb, proto, apiKey);
        AiHttpClient.applyExtraHeaders(rb, resolved.getExtraHeadersJson());

        okhttp3.OkHttpClient client = (req != null && req.quickTimeout)
                ? AiHttpClient.QUICK_HTTP
                : AiHttpClient.STREAM_HTTP;
        Call call = client.newCall(rb.build());
        if (handle != null) handle.attachCall(call);

        try (Response resp = call.execute()) {
            ResponseBody body = resp.body();
            if (!resp.isSuccessful() || body == null) {
                String errBody = AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES);
                throw new AiHttpClient.HttpStatusException(
                        resp.code(),
                        AiProtocolCodec.formatHttpError(resp.code(), errBody),
                        errBody,
                        resolved.getProviderId(),
                        resolved.getModelId());
            }

            String contentType = resp.header("Content-Type", "");
            if (contentType != null && contentType.toLowerCase(Locale.US).contains("application/json")) {
                return parseAndEmitNonSseJson(
                        AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES),
                        proto, resolved, startNs, handle, listener);
            }

            final StringBuilder contentAcc = new StringBuilder();
            final StringBuilder thinkingAcc = new StringBuilder();
            final StringBuilder doneTextFallback = new StringBuilder();
            final StringBuilder doneThinkingFallback = new StringBuilder();
            final StringBuilder dataBuf = new StringBuilder();
            final StringBuilder rawNonSseBuf = new StringBuilder();
            final int[] usage = {0, 0};
            boolean sawSseLine = false;
            JsonObject completedResponseObj = null;

            BufferedSource source = body.source();
            String line;
            while (!AiHttpClient.isCancelled(handle)
                    && (line = AiHttpClient.readBoundedUtf8Line(source, AiHttpClient.MAX_SSE_LINE_BYTES)) != null) {
                String trimmed = AiSseParser.stripBomAndTrim(line);
                if (trimmed.isEmpty()) {
                    completedResponseObj = flushDataBuffer(
                            dataBuf, proto, contentAcc, thinkingAcc, doneTextFallback,
                            doneThinkingFallback, usage, completedResponseObj, handle, listener);
                    continue;
                }
                if (trimmed.startsWith(":") || trimmed.startsWith("event:")
                        || trimmed.startsWith("id:") || trimmed.startsWith("retry:")) {
                    sawSseLine = true;
                    continue;
                }
                if (trimmed.startsWith("data:")) {
                    sawSseLine = true;
                    String data = trimmed.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) {
                        continue;
                    }
                    JsonObject singleObj = dataBuf.length() == 0 ? AiSseParser.parseSseJsonObject(data) : null;
                    if (singleObj != null) {
                        completedResponseObj = AiSseParser.handleStreamEvent(
                                singleObj, proto, contentAcc, thinkingAcc, doneTextFallback,
                                doneThinkingFallback, usage, completedResponseObj, handle, listener);
                    } else {
                        if (dataBuf.length() > 512 * 1024) {
                            dataBuf.setLength(0);
                        }
                        if (dataBuf.length() > 0) dataBuf.append('\n');
                        dataBuf.append(data);
                        JsonObject joinedObj = flushDataBuffer(
                                dataBuf, proto, contentAcc, thinkingAcc, doneTextFallback,
                                doneThinkingFallback, usage, completedResponseObj, handle, listener, false);
                        if (joinedObj != completedResponseObj) {
                            completedResponseObj = joinedObj;
                        } else if (dataBuf.length() > 0 && data.startsWith("{")) {
                            // If prior dataBuf was malformed garbage, recover cleanly on a standalone JSON event
                            JsonObject standalone = AiSseParser.parseSseJsonObject(data);
                            if (standalone != null) {
                                dataBuf.setLength(0);
                                completedResponseObj = AiSseParser.handleStreamEvent(
                                        standalone, proto, contentAcc, thinkingAcc, doneTextFallback,
                                        doneThinkingFallback, usage, completedResponseObj, handle, listener);
                            }
                        }
                    }
                    continue;
                }
                if (!sawSseLine && rawNonSseBuf.length() < 512 * 1024) {
                    if (rawNonSseBuf.length() > 0) rawNonSseBuf.append('\n');
                    rawNonSseBuf.append(line);
                }
            }
            if (!AiHttpClient.isCancelled(handle) && dataBuf.length() > 0) {
                completedResponseObj = flushDataBuffer(
                        dataBuf, proto, contentAcc, thinkingAcc, doneTextFallback,
                        doneThinkingFallback, usage, completedResponseObj, handle, listener);
            }

            long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            if (!AiHttpClient.isCancelled(handle) && !sawSseLine && rawNonSseBuf.length() > 0) {
                String nonSse = AiSseParser.stripBomAndTrim(rawNonSseBuf.toString());
                if (nonSse.startsWith("{")) {
                    return parseAndEmitNonSseJson(nonSse, proto, resolved, startNs, handle, listener);
                }
            }

            applyCompletionFallbacks(
                    proto, completedResponseObj, contentAcc, thinkingAcc,
                    doneTextFallback, doneThinkingFallback, usage, handle, listener);

            String finalText = contentAcc.toString().trim();
            if (!AiHttpClient.isCancelled(handle) && finalText.isEmpty()) {
                throw new IOException("Empty AI response from " + resolved.getProviderName());
            }
            return new AiResponse(
                    finalText,
                    thinkingAcc.toString().trim(),
                    resolved.getModelId(),
                    resolved.getProviderName(),
                    elapsed,
                    usage[0],
                    usage[1]);
        }
    }

    private static AiResponse parseAndEmitNonSseJson(
            String raw,
            AiProtocol proto,
            AiResolvedModel resolved,
            long startNs,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        AiResponse parsed = AiSseParser.parseNonStreamingResponse(raw, proto, resolved, elapsed);
        if (!parsed.thinking.isEmpty() && listener != null && !AiHttpClient.isCancelled(handle)) {
            listener.onThinking(parsed.thinking);
        }
        if (!parsed.text.isEmpty() && listener != null && !AiHttpClient.isCancelled(handle)) {
            listener.onDelta(parsed.text);
        }
        return parsed;
    }

    private static JsonObject flushDataBuffer(
            StringBuilder dataBuf,
            AiProtocol proto,
            StringBuilder contentAcc,
            StringBuilder thinkingAcc,
            StringBuilder doneTextFallback,
            StringBuilder doneThinkingFallback,
            int[] usage,
            JsonObject completedResponseObj,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        return flushDataBuffer(
                dataBuf, proto, contentAcc, thinkingAcc, doneTextFallback,
                doneThinkingFallback, usage, completedResponseObj, handle, listener, true);
    }

    private static JsonObject flushDataBuffer(
            StringBuilder dataBuf,
            AiProtocol proto,
            StringBuilder contentAcc,
            StringBuilder thinkingAcc,
            StringBuilder doneTextFallback,
            StringBuilder doneThinkingFallback,
            int[] usage,
            JsonObject completedResponseObj,
            AiCallHandle handle,
            AiStreamListener listener,
            boolean clearIfInvalid) throws IOException {
        if (dataBuf.length() == 0) return completedResponseObj;
        JsonObject ev = AiSseParser.parseSseJsonObject(dataBuf.toString());
        if (ev == null) {
            if (clearIfInvalid) dataBuf.setLength(0);
            return completedResponseObj;
        }
        dataBuf.setLength(0);
        return AiSseParser.handleStreamEvent(
                ev, proto, contentAcc, thinkingAcc, doneTextFallback,
                doneThinkingFallback, usage, completedResponseObj, handle, listener);
    }

    private static void applyCompletionFallbacks(
            AiProtocol proto,
            JsonObject completedResponseObj,
            StringBuilder contentAcc,
            StringBuilder thinkingAcc,
            StringBuilder doneTextFallback,
            StringBuilder doneThinkingFallback,
            int[] usage,
            AiCallHandle handle,
            AiStreamListener listener) {
        if (AiHttpClient.isCancelled(handle)) return;
        if (contentAcc.length() == 0) {
            if (completedResponseObj != null) {
                StringBuilder fbText = new StringBuilder();
                StringBuilder fbThinking = new StringBuilder();
                int[] fbUsage = {usage[0], usage[1]};
                AiSseParser.extractNonStreamingFields(completedResponseObj, proto, fbText, fbThinking, fbUsage);
                usage[0] = fbUsage[0];
                usage[1] = fbUsage[1];
                if (thinkingAcc.length() == 0 && fbThinking.length() > 0) {
                    thinkingAcc.append(fbThinking);
                    if (listener != null) listener.onThinking(fbThinking.toString());
                }
                if (fbText.length() > 0) {
                    contentAcc.append(fbText);
                    if (listener != null) listener.onDelta(fbText.toString());
                }
            } else if (doneTextFallback.length() > 0) {
                if (thinkingAcc.length() == 0 && doneThinkingFallback.length() > 0) {
                    thinkingAcc.append(doneThinkingFallback);
                    if (listener != null) listener.onThinking(doneThinkingFallback.toString());
                }
                contentAcc.append(doneTextFallback);
                if (listener != null) listener.onDelta(doneTextFallback.toString());
            }
        } else if (thinkingAcc.length() == 0) {
            if (completedResponseObj != null) {
                StringBuilder unusedText = new StringBuilder();
                StringBuilder fbThinking = new StringBuilder();
                int[] fbUsage = {usage[0], usage[1]};
                AiSseParser.extractNonStreamingFields(completedResponseObj, proto, unusedText, fbThinking, fbUsage);
                if (fbUsage[0] > 0 || fbUsage[1] > 0) {
                    usage[0] = fbUsage[0];
                    usage[1] = fbUsage[1];
                }
                if (fbThinking.length() > 0) {
                    thinkingAcc.append(fbThinking);
                    if (listener != null) listener.onThinking(fbThinking.toString());
                }
            } else if (doneThinkingFallback.length() > 0) {
                thinkingAcc.append(doneThinkingFallback);
                if (listener != null) listener.onThinking(doneThinkingFallback.toString());
            }
        }
    }
}
