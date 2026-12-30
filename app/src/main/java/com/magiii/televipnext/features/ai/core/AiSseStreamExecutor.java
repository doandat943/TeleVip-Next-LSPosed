package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.Locale;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * Single SSE line-streaming executor shared by plain streaming completions and multi-round
 * tool-calling rounds.
 */
final class AiSseStreamExecutor {

    static final class RoundOutcome {
        final JsonObject responseJson;
        final String streamedText;
        final String streamedThinking;
        final int promptTokens;
        final int completionTokens;

        RoundOutcome(
                JsonObject responseJson,
                String streamedText,
                String streamedThinking,
                int promptTokens,
                int completionTokens) {
            this.responseJson = responseJson;
            this.streamedText = streamedText;
            this.streamedThinking = streamedThinking;
            this.promptTokens = promptTokens;
            this.completionTokens = completionTokens;
        }
    }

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
        Request httpReq = AiHttpClient.buildJsonPostRequest(
                url, payload, proto, apiKey, resolved.getExtraHeadersJson(), true);
        OkHttpClient client = req.quickTimeout ? AiHttpClient.QUICK_HTTP : AiHttpClient.STREAM_HTTP;
        Call call = client.newCall(httpReq);
        if (handle != null) handle.attachCall(call);

        try (Response resp = call.execute()) {
            ResponseBody body = resp.body();
            if (!resp.isSuccessful() || body == null) {
                String errBody = AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES);
                throw new AiHttpClient.HttpStatusException(
                        resp.code(), AiProtocolCodec.formatHttpError(resp.code(), errBody),
                        errBody, resolved.getProviderId());
            }

            if (isJsonContentType(resp)) {
                return parseAndEmitNonSseJson(
                        AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES),
                        proto, resolved, startNs, handle, listener);
            }

            AiSseParser.SseStreamAccumulator acc = drainSseStream(body, proto, false, handle, listener);
            String nonSse = !AiHttpClient.isCancelled(handle) ? acc.getNonSseJsonIfPresent() : null;
            if (nonSse != null) {
                return parseAndEmitNonSseJson(nonSse, proto, resolved, startNs, handle, listener);
            }

            acc.applyCompletionFallbacks(handle, listener);
            String finalText = acc.contentAcc.toString().trim();
            if (!AiHttpClient.isCancelled(handle) && finalText.isEmpty()) {
                throw new IOException(AiSseParser.formatEmptyResponseError(
                        resolved.getProviderName(), acc.lastStopReason, acc.thinkingAcc.length() > 0));
            }
            long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            return new AiResponse(
                    finalText, acc.thinkingAcc.toString().trim(), resolved.getModelId(),
                    elapsed, acc.usage[0], acc.usage[1], false);
        }
    }

    static RoundOutcome executeStreamingRound(
            String url,
            JsonObject payload,
            AiProtocol proto,
            String apiKey,
            AiResolvedModel resolved,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        Request httpReq = AiHttpClient.buildJsonPostRequest(
                url, payload, proto, apiKey, resolved.getExtraHeadersJson(), true);
        Call call = AiHttpClient.STREAM_HTTP.newCall(httpReq);
        if (handle != null) handle.attachCall(call);

        try (Response resp = call.execute()) {
            ResponseBody body = resp.body();
            if (!resp.isSuccessful() || body == null) {
                String raw = AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES);
                throw new AiHttpClient.HttpStatusException(
                        resp.code(), AiProtocolCodec.formatHttpError(resp.code(), raw),
                        raw, resolved.getProviderId());
            }

            if (isJsonContentType(resp)) {
                String raw = AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES);
                return new RoundOutcome(parseJsonObjectOrThrow(raw, resolved), "", "", 0, 0);
            }

            AiSseParser.SseStreamAccumulator acc = drainSseStream(body, proto, true, handle, listener);
            String nonSse = acc.getNonSseJsonIfPresent();
            if (nonSse != null) {
                return new RoundOutcome(parseJsonObjectOrThrow(nonSse, resolved), "", "", 0, 0);
            }

            JsonObject unwrapped = acc.buildFinalJsonObject();
            return new RoundOutcome(
                    unwrapped,
                    acc.contentAcc.toString(),
                    acc.thinkingAcc.toString(),
                    acc.usage[0],
                    acc.usage[1]);
        }
    }

    private static AiSseParser.SseStreamAccumulator drainSseStream(
            ResponseBody body,
            AiProtocol proto,
            boolean collectEvents,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        AiSseParser.SseStreamAccumulator acc = new AiSseParser.SseStreamAccumulator(proto, collectEvents);
        BufferedSource source = body.source();
        String line;
        while (!AiHttpClient.isCancelled(handle)
                && (line = AiHttpClient.readBoundedUtf8Line(source, AiHttpClient.MAX_SSE_LINE_BYTES)) != null) {
            acc.feedLine(line, handle, listener);
        }
        acc.finishBuffer(handle, listener);
        return acc;
    }

    private static boolean isJsonContentType(Response resp) {
        return resp.header("Content-Type", "").toLowerCase(Locale.US).contains("application/json");
    }

    private static JsonObject parseJsonObjectOrThrow(String raw, AiResolvedModel resolved) throws IOException {
        String trimmed = AiSseParser.stripBomAndTrim(raw);
        if (trimmed.isEmpty()) {
            throw new IOException(AiSseParser.formatEmptyResponseError(
                    resolved.getProviderName(), null, false));
        }
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) {
                throw new IOException("Invalid AI response from " + resolved.getProviderName());
            }
            return el.getAsJsonObject();
        } catch (JsonParseException jpe) {
            throw new IOException("Invalid AI response from " + resolved.getProviderName() + ": " + jpe.getMessage(), jpe);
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
        if (listener != null && !AiHttpClient.isCancelled(handle)) {
            if (!parsed.thinking.isEmpty()) listener.onThinking(parsed.thinking);
            if (!parsed.text.isEmpty()) listener.onDelta(parsed.text);
        }
        return parsed;
    }
}
