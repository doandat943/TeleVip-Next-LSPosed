package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonObject;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * Package-internal multi-round streaming tool-calling loop for {@link AiHttpClient}.
 * Streams SSE tokens live on every round while simultaneously collecting tool-call deltas so
 * enabling tools never stalls UI streaming.
 */
final class AiToolLoopExecutor {

    private static final class RoundResult {
        final String rawJson;
        final boolean streamedLive;
        final String streamedText;
        final String streamedThinking;
        final int promptTokens;
        final int completionTokens;

        RoundResult(
                String rawJson,
                boolean streamedLive,
                String streamedText,
                String streamedThinking,
                int promptTokens,
                int completionTokens) {
            this.rawJson = rawJson;
            this.streamedLive = streamedLive;
            this.streamedText = streamedText;
            this.streamedThinking = streamedThinking;
            this.promptTokens = promptTokens;
            this.completionTokens = completionTokens;
        }
    }

    private AiToolLoopExecutor() {}

    static AiCallHandle streamWithTools(
            AiRequest request,
            List<AiToolDefinition> tools,
            AiHttpClient.ToolExecutor executor,
            AiStreamListener listener) {
        if (tools == null || tools.isEmpty() || executor == null) {
            return AiHttpClient.stream(request, listener);
        }
        AiCallHandle handle = new AiCallHandle();
        AiHttpClient.STREAM_EXECUTOR.execute(() -> {
            long startNs = System.nanoTime();
            try {
                AiResolvedModel primary = AiHttpClient.resolveEffectiveModel(request);
                AiHttpClient.enforceLocalOnly(primary, request);
                AtomicBoolean emittedAny = new AtomicBoolean(false);
                try {
                    runToolLoopWithModel(primary, request, tools, executor, handle, listener, emittedAny, startNs, false);
                    return;
                } catch (IOException primaryErr) {
                    if (request.allowFallback
                            && !handle.isCancelled()
                            && !emittedAny.get()
                            && AiHttpClient.shouldFailoverToFallbackModel(primaryErr)) {
                        AiResolvedModel fallback = AiConfig.resolveFallbackModel(primary);
                        if (AiHttpClient.canFailoverTo(primary, fallback, request)) {
                            runToolLoopWithModel(fallback, request, tools, executor, handle, listener, emittedAny, startNs, true);
                            return;
                        }
                    }
                    throw primaryErr;
                }
            } catch (Throwable err) {
                if (!handle.isCancelled() && listener != null) {
                    listener.onError(err);
                }
            }
        });
        return handle;
    }

    private static void runToolLoopWithModel(
            AiResolvedModel resolved,
            AiRequest request,
            List<AiToolDefinition> tools,
            AiHttpClient.ToolExecutor executor,
            AiCallHandle handle,
            AiStreamListener listener,
            AtomicBoolean emittedAny,
            long startNs,
            boolean usedFallback) throws IOException {
        AiProtocol proto = resolved.resolveProtocol();
        List<String> keyPool = AiHttpClient.resolveKeyAttempts(resolved.provider);
        int keyStartIdx = AiHttpClient.nextKeyStartIndex(resolved.provider, keyPool.size());
        String pairKey = AiHttpClient.optionalParamPairKey(resolved);
        boolean includeOptional = !AiHttpClient.OPTIONAL_PARAM_REJECTED.contains(pairKey);
        boolean includeStreamOptions = includeOptional && !AiHttpClient.STREAM_OPTIONS_REJECTED.contains(pairKey);

        JsonObject workingBody = AiProtocolCodec.buildRequestBody(
                resolved, proto, request, true, includeOptional, includeStreamOptions);
        AiProtocolCodec.attachToolsToRequestBody(workingBody, proto, tools);

        String endpointUrl = AiProtocolCodec.buildCompletionEndpointUrl(
                resolved.getBaseUrl(), proto, resolved.getModelId(), true);

        final StringBuilder totalTextAcc = new StringBuilder();
        final StringBuilder totalThinkingAcc = new StringBuilder();
        final int[] totalUsage = {0, 0};
        final boolean[] needParagraphBreak = {false};

        AiStreamListener trackingListener = new AiStreamListener() {
            @Override
            public void onThinking(String thoughtDelta) {
                if (thoughtDelta != null && !thoughtDelta.isEmpty()) {
                    emittedAny.set(true);
                    if (listener != null) listener.onThinking(thoughtDelta);
                }
            }

            @Override
            public void onDelta(String textDelta) {
                if (textDelta != null && !textDelta.isEmpty()) {
                    emittedAny.set(true);
                    if (needParagraphBreak[0]) {
                        needParagraphBreak[0] = false;
                        totalTextAcc.append("\n\n");
                        if (listener != null) listener.onDelta("\n\n");
                    }
                    totalTextAcc.append(textDelta);
                    if (listener != null) listener.onDelta(textDelta);
                }
            }

            @Override
            public void onToolStep(AiToolStepEvent step) {
                if (listener != null) listener.onToolStep(step);
            }

            @Override
            public void onComplete(AiResponse response) {
                if (listener != null) listener.onComplete(response);
            }

            @Override
            public void onError(Throwable error) {
                if (listener != null) listener.onError(error);
            }
        };

        int stepSeq = 0;
        for (int round = 0; round < AiHttpClient.MAX_TOOL_ROUNDS; round++) {
            if (handle.isCancelled()) return;
            RoundResult roundRes;
            try {
                roundRes = executeStreamingRoundWithKeyRotation(
                        endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                        resolved.getExtraHeadersJson(), handle, resolved, trackingListener);
            } catch (AiHttpClient.HttpStatusException hse) {
                if (hse.statusCode == 400 && includeStreamOptions
                        && AiProtocolCodec.isStreamOptionsError(hse.responseBody)) {
                    AiHttpClient.STREAM_OPTIONS_REJECTED.add(pairKey);
                    includeStreamOptions = false;
                    workingBody.remove("stream_options");
                    roundRes = executeStreamingRoundWithKeyRotation(
                            endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                            resolved.getExtraHeadersJson(), handle, resolved, trackingListener);
                } else if (hse.statusCode == 400 && round == 0
                        && AiProtocolCodec.isToolsUnsupportedError(hse.responseBody)) {
                    AiResponse plain = AiHttpClient.streamWithModel(
                            resolved, request, handle, trackingListener, startNs);
                    if (!handle.isCancelled() && listener != null) {
                        listener.onComplete(usedFallback ? plain.withUsedFallback(true) : plain);
                    }
                    return;
                } else if (hse.statusCode == 400 && includeOptional
                        && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    AiHttpClient.OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional = false;
                    includeStreamOptions = false;
                    if (round == 0) {
                        workingBody = AiProtocolCodec.buildRequestBody(resolved, proto, request, true, false, false);
                        AiProtocolCodec.attachToolsToRequestBody(workingBody, proto, tools);
                    } else {
                        stripOptionalParamsFromBody(workingBody, proto);
                    }
                    roundRes = executeStreamingRoundWithKeyRotation(
                            endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                            resolved.getExtraHeadersJson(), handle, resolved, trackingListener);
                } else {
                    throw hse;
                }
            }

            accumulateUsageAndThinking(roundRes, totalThinkingAcc, totalUsage);

            List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(roundRes.rawJson, proto);
            if (calls.isEmpty()) {
                deliverFinalResponse(
                        roundRes, proto, resolved, handle, trackingListener, listener,
                        totalTextAcc, totalThinkingAcc, totalUsage, startNs, usedFallback);
                return;
            }

            if (totalTextAcc.length() > 0) {
                needParagraphBreak[0] = true;
            }

            List<String> toolOutputs = new ArrayList<>(calls.size());
            for (AiToolCall tc : calls) {
                if (handle.isCancelled()) return;
                emittedAny.set(true);
                String stepId = "step_" + (++stepSeq);
                String argSummary = AiProtocolCodec.summarizeToolArgs(tc.argumentsJson);
                if (listener != null) {
                    listener.onToolStep(new AiToolStepEvent(
                            stepId, tc.name, argSummary, AiToolStepEvent.Status.RUNNING, ""));
                }
                String rawOut;
                try {
                    rawOut = executor.execute(tc.name, tc.argumentsJson, handle);
                    if (rawOut == null) rawOut = "";
                    if (listener != null && !handle.isCancelled()) {
                        listener.onToolStep(new AiToolStepEvent(
                                stepId, tc.name, argSummary, AiToolStepEvent.Status.DONE, rawOut));
                    }
                } catch (Throwable toolErr) {
                    if (handle.isCancelled()) return;
                    String errMsg = toolErr.getMessage() != null ? toolErr.getMessage() : "Tool execution failed";
                    rawOut = "Tool error: " + errMsg;
                    if (listener != null && !handle.isCancelled()) {
                        listener.onToolStep(new AiToolStepEvent(
                                stepId, tc.name, argSummary, AiToolStepEvent.Status.ERROR, errMsg));
                    }
                }
                toolOutputs.add(AiActionRegistry.wrapUntrustedData(rawOut));
            }

            AiProtocolCodec.appendToolExchangeToBody(workingBody, roundRes.rawJson, proto, calls, toolOutputs);
        }

        // Max tool rounds reached -> final streaming synthesis without tools
        if (handle.isCancelled()) return;
        workingBody.remove("tools");
        RoundResult finalRound = executeStreamingRoundWithKeyRotation(
                endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                resolved.getExtraHeadersJson(), handle, resolved, trackingListener);
        accumulateUsageAndThinking(finalRound, totalThinkingAcc, totalUsage);
        deliverFinalResponse(
                finalRound, proto, resolved, handle, trackingListener, listener,
                totalTextAcc, totalThinkingAcc, totalUsage, startNs, usedFallback);
    }

    private static void accumulateUsageAndThinking(
            RoundResult roundRes, StringBuilder totalThinkingAcc, int[] totalUsage) {
        if (!roundRes.streamedThinking.isEmpty()) {
            if (totalThinkingAcc.length() > 0) totalThinkingAcc.append('\n');
            totalThinkingAcc.append(roundRes.streamedThinking);
        }
        totalUsage[0] = Math.max(totalUsage[0], roundRes.promptTokens);
        totalUsage[1] += roundRes.completionTokens;
    }

    private static void deliverFinalResponse(
            RoundResult roundRes,
            AiProtocol proto,
            AiResolvedModel resolved,
            AiCallHandle handle,
            AiStreamListener trackingListener,
            AiStreamListener rawListener,
            StringBuilder totalTextAcc,
            StringBuilder totalThinkingAcc,
            int[] totalUsage,
            long startNs,
            boolean usedFallback) throws IOException {
        long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        AiResponse parsed = AiSseParser.parseNonStreamingResponse(roundRes.rawJson, proto, resolved, elapsed);
        if (!roundRes.streamedLive) {
            if (!parsed.thinking.isEmpty()) {
                if (totalThinkingAcc.length() > 0) totalThinkingAcc.append('\n');
                totalThinkingAcc.append(parsed.thinking);
                trackingListener.onThinking(parsed.thinking);
            }
            if (!parsed.text.isEmpty()) {
                trackingListener.onDelta(parsed.text);
            }
        } else {
            if (roundRes.streamedThinking.isEmpty() && !parsed.thinking.isEmpty()) {
                if (totalThinkingAcc.length() > 0) totalThinkingAcc.append('\n');
                totalThinkingAcc.append(parsed.thinking);
                trackingListener.onThinking(parsed.thinking);
            }
            if (roundRes.streamedText.isEmpty() && !parsed.text.isEmpty()) {
                trackingListener.onDelta(parsed.text);
            }
        }

        String finalText = totalTextAcc.length() > 0 ? totalTextAcc.toString().trim() : parsed.text;
        String finalThinking = totalThinkingAcc.length() > 0 ? totalThinkingAcc.toString().trim() : parsed.thinking;
        int inTok = Math.max(totalUsage[0], parsed.promptTokens);
        int outTok = Math.max(totalUsage[1], parsed.completionTokens);
        AiResponse finalResp = new AiResponse(
                finalText,
                finalThinking,
                resolved.getModelId(),
                resolved.getProviderName(),
                elapsed,
                inTok,
                outTok,
                usedFallback);
        if (!handle.isCancelled() && rawListener != null) {
            rawListener.onComplete(finalResp);
        }
    }

    private static RoundResult executeStreamingRoundWithKeyRotation(
            String url,
            JsonObject payload,
            AiProtocol proto,
            List<String> keyPool,
            int startIdx,
            String extraHeadersJson,
            AiCallHandle handle,
            AiResolvedModel resolved,
            AiStreamListener listener) throws IOException {
        IOException lastErr = null;
        for (int attempt = 0; attempt < keyPool.size(); attempt++) {
            if (handle != null && handle.isCancelled()) {
                throw new IOException("Cancelled");
            }
            String apiKey = keyPool.get((startIdx + attempt) % keyPool.size());
            try {
                return executeStreamingRoundInternal(
                        url, payload, proto, apiKey, extraHeadersJson, handle, resolved, listener);
            } catch (AiHttpClient.HttpStatusException hse) {
                lastErr = hse;
                if (AiHttpClient.shouldRetryWithNextKey(hse) && attempt + 1 < keyPool.size()) {
                    continue;
                }
                if (hse.statusCode == 429 && attempt == keyPool.size() - 1) {
                    if (!AiHttpClient.sleepCancellable(1200L, handle)) {
                        throw new IOException("Cancelled");
                    }
                    return executeStreamingRoundInternal(
                            url, payload, proto, apiKey, extraHeadersJson, handle, resolved, listener);
                }
                throw hse;
            }
        }
        throw (lastErr != null ? lastErr : new IOException("AI tool request failed"));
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
        if (proto == AiProtocol.GEMINI_NATIVE && body.has("generationConfig")
                && body.get("generationConfig").isJsonObject()) {
            JsonObject gc = body.getAsJsonObject("generationConfig");
            gc.remove("temperature");
            gc.remove("thinkingConfig");
            gc.remove("maxOutputTokens");
            if (gc.size() == 0) {
                body.remove("generationConfig");
            }
        }
    }

    private static RoundResult executeStreamingRoundInternal(
            String url,
            JsonObject payload,
            AiProtocol proto,
            String apiKey,
            String extraHeadersJson,
            AiCallHandle handle,
            AiResolvedModel resolved,
            AiStreamListener listener) throws IOException {
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", AiHttpClient.USER_AGENT)
                .header("Accept", "text/event-stream")
                .post(RequestBody.create(AiHttpClient.GSON.toJson(payload), AiHttpClient.JSON_MEDIA));
        AiHttpClient.applyAuthHeaders(rb, proto, apiKey);
        AiHttpClient.applyExtraHeaders(rb, extraHeadersJson);

        Call call = AiHttpClient.STREAM_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            ResponseBody body = resp.body();
            if (!resp.isSuccessful() || body == null) {
                String raw = AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES);
                throw new AiHttpClient.HttpStatusException(
                        resp.code(), AiProtocolCodec.formatHttpError(resp.code(), raw), raw,
                        resolved.getProviderId(), resolved.getModelId());
            }

            String contentType = resp.header("Content-Type", "");
            if (contentType != null && contentType.toLowerCase(Locale.US).contains("application/json")) {
                String raw = AiHttpClient.readBoundedBody(body, AiHttpClient.MAX_JSON_BODY_BYTES);
                return new RoundResult(raw, false, "", "", 0, 0);
            }

            final List<JsonObject> sseEvents = new ArrayList<>();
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
                    completedResponseObj = flushEvent(
                            dataBuf, sseEvents, proto, contentAcc, thinkingAcc, doneTextFallback,
                            doneThinkingFallback, usage, completedResponseObj, handle, listener, true);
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
                    if (data.isEmpty() || "[DONE]".equals(data)) continue;
                    JsonObject singleObj = dataBuf.length() == 0 ? AiSseParser.parseSseJsonObject(data) : null;
                    if (singleObj != null) {
                        sseEvents.add(singleObj);
                        completedResponseObj = AiSseParser.handleStreamEvent(
                                singleObj, proto, contentAcc, thinkingAcc, doneTextFallback,
                                doneThinkingFallback, usage, completedResponseObj, handle, listener);
                    } else {
                        if (dataBuf.length() > 512 * 1024) dataBuf.setLength(0);
                        if (dataBuf.length() > 0) dataBuf.append('\n');
                        dataBuf.append(data);
                        completedResponseObj = flushEvent(
                                dataBuf, sseEvents, proto, contentAcc, thinkingAcc, doneTextFallback,
                                doneThinkingFallback, usage, completedResponseObj, handle, listener, false);
                    }
                    continue;
                }
                if (!sawSseLine && rawNonSseBuf.length() < 512 * 1024) {
                    if (rawNonSseBuf.length() > 0) rawNonSseBuf.append('\n');
                    rawNonSseBuf.append(line);
                }
            }
            if (!AiHttpClient.isCancelled(handle) && dataBuf.length() > 0) {
                flushEvent(dataBuf, sseEvents, proto, contentAcc, thinkingAcc, doneTextFallback,
                        doneThinkingFallback, usage, completedResponseObj, handle, listener, true);
            }

            if (!sawSseLine && rawNonSseBuf.length() > 0) {
                String nonSse = AiSseParser.stripBomAndTrim(rawNonSseBuf.toString());
                if (nonSse.startsWith("{")) {
                    return new RoundResult(nonSse, false, "", "", 0, 0);
                }
            }

            String unwrapped = AiSseParser.unwrapSseEventsToResponseJson(sseEvents, proto);
            return new RoundResult(
                    unwrapped,
                    true,
                    contentAcc.toString(),
                    thinkingAcc.toString(),
                    usage[0],
                    usage[1]);
        }
    }

    private static JsonObject flushEvent(
            StringBuilder dataBuf,
            List<JsonObject> sseEvents,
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
        sseEvents.add(ev);
        return AiSseParser.handleStreamEvent(
                ev, proto, contentAcc, thinkingAcc, doneTextFallback,
                doneThinkingFallback, usage, completedResponseObj, handle, listener);
    }
}
