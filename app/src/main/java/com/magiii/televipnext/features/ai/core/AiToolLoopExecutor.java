package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Package-internal multi-round tool-calling loop and raw JSON POST execution engine
 * for {@link AiHttpClient}.
 */
final class AiToolLoopExecutor {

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
                        if (fallback != null) {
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

        JsonObject workingBody = AiProtocolCodec.buildRequestBody(resolved, proto, request, false, includeOptional);
        AiProtocolCodec.attachToolsToRequestBody(workingBody, proto, tools);

        String endpointUrl = AiProtocolCodec.buildCompletionEndpointUrl(
                resolved.getBaseUrl(), proto, resolved.getModelId(), false);

        int stepSeq = 0;
        for (int round = 0; round < AiHttpClient.MAX_TOOL_ROUNDS; round++) {
            if (handle.isCancelled()) return;
            String rawResp;
            try {
                rawResp = executeRawJsonPostWithKeyRotation(
                        endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                        resolved.getExtraHeadersJson(), handle, resolved);
            } catch (AiHttpClient.HttpStatusException hse) {
                if (hse.statusCode == 400 && round == 0 && AiProtocolCodec.isToolsUnsupportedError(hse.responseBody)) {
                    emittedAny.set(true);
                    runSinglePrefetchFallback(request, tools.get(0), executor, handle, listener, startNs);
                    return;
                }
                if (hse.statusCode == 400 && includeOptional
                        && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    AiHttpClient.OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional = false;
                    if (round == 0) {
                        workingBody = AiProtocolCodec.buildRequestBody(resolved, proto, request, false, false);
                        AiProtocolCodec.attachToolsToRequestBody(workingBody, proto, tools);
                    } else {
                        stripOptionalParamsFromBody(workingBody, proto);
                    }
                    rawResp = executeRawJsonPostWithKeyRotation(
                            endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                            resolved.getExtraHeadersJson(), handle, resolved);
                } else {
                    throw hse;
                }
            }

            List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(rawResp, proto);
            if (calls.isEmpty()) {
                deliverFinalResponse(rawResp, proto, resolved, handle, listener, emittedAny, startNs, usedFallback);
                return;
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
                String outText;
                try {
                    outText = executor.execute(tc.name, tc.argumentsJson, handle);
                    if (outText == null) outText = "";
                    if (listener != null && !handle.isCancelled()) {
                        listener.onToolStep(new AiToolStepEvent(
                                stepId, tc.name, argSummary, AiToolStepEvent.Status.DONE, outText));
                    }
                } catch (Throwable toolErr) {
                    if (handle.isCancelled()) return;
                    String errMsg = toolErr.getMessage() != null ? toolErr.getMessage() : "Tool execution failed";
                    outText = "Tool error: " + errMsg;
                    if (listener != null && !handle.isCancelled()) {
                        listener.onToolStep(new AiToolStepEvent(
                                stepId, tc.name, argSummary, AiToolStepEvent.Status.ERROR, errMsg));
                    }
                }
                toolOutputs.add(outText);
            }

            AiProtocolCodec.appendToolExchangeToBody(workingBody, rawResp, proto, calls, toolOutputs);
        }

        // Max tool rounds reached -> final synthesis without tools
        if (handle.isCancelled()) return;
        workingBody.remove("tools");
        String finalRaw = executeRawJsonPostWithKeyRotation(
                endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                resolved.getExtraHeadersJson(), handle, resolved);
        deliverFinalResponse(finalRaw, proto, resolved, handle, listener, emittedAny, startNs, usedFallback);
    }

    private static void deliverFinalResponse(
            String rawResp,
            AiProtocol proto,
            AiResolvedModel resolved,
            AiCallHandle handle,
            AiStreamListener listener,
            AtomicBoolean emittedAny,
            long startNs,
            boolean usedFallback) throws IOException {
        long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        AiResponse finalResp = AiSseParser.parseNonStreamingResponse(rawResp, proto, resolved, elapsed);
        if (usedFallback) finalResp = finalResp.withUsedFallback(true);
        if (!handle.isCancelled() && listener != null) {
            emittedAny.set(true);
            if (!finalResp.thinking.isEmpty()) listener.onThinking(finalResp.thinking);
            if (!finalResp.text.isEmpty()) listener.onDelta(finalResp.text);
            listener.onComplete(finalResp);
        }
    }

    private static String executeRawJsonPostWithKeyRotation(
            String url,
            JsonObject payload,
            AiProtocol proto,
            List<String> keyPool,
            int startIdx,
            String extraHeadersJson,
            AiCallHandle handle,
            AiResolvedModel resolved) throws IOException {
        IOException lastErr = null;
        for (int attempt = 0; attempt < keyPool.size(); attempt++) {
            if (handle != null && handle.isCancelled()) {
                throw new IOException("Cancelled");
            }
            String apiKey = keyPool.get((startIdx + attempt) % keyPool.size());
            try {
                return executeRawJsonPostInternal(url, payload, proto, apiKey, extraHeadersJson, handle, resolved, true);
            } catch (AiHttpClient.HttpStatusException hse) {
                lastErr = hse;
                if (AiHttpClient.isKeyFailoverStatus(hse.statusCode) && attempt + 1 < keyPool.size()) {
                    continue;
                }
                if (hse.statusCode == 429 && attempt == keyPool.size() - 1) {
                    if (!AiHttpClient.sleepCancellable(1200L, handle)) {
                        throw new IOException("Cancelled");
                    }
                    return executeRawJsonPostInternal(
                            url, payload, proto, apiKey, extraHeadersJson, handle, resolved, true);
                }
                throw hse;
            }
        }
        throw (lastErr != null ? lastErr : new IOException("AI tool request failed"));
    }

    private static void stripOptionalParamsFromBody(JsonObject body, AiProtocol proto) {
        if (body == null) return;
        body.remove("temperature");
        body.remove("reasoning");
        body.remove("thinking");
        body.remove("max_output_tokens");
        body.remove("stream_options");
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

    private static void runSinglePrefetchFallback(
            AiRequest originalReq,
            AiToolDefinition firstTool,
            AiHttpClient.ToolExecutor executor,
            AiCallHandle handle,
            AiStreamListener listener,
            long startNs) throws IOException {
        List<AiMessage> msgs = new ArrayList<>(originalReq.messages);
        if (!msgs.isEmpty()) {
            AiMessage last = msgs.get(msgs.size() - 1);
            if (AiMessage.ROLE_USER.equals(last.role) && !last.text.isEmpty()) {
                String q = last.text.length() > 240 ? last.text.substring(0, 240) : last.text;
                JsonObject args = new JsonObject();
                args.addProperty("query", q);
                String stepId = "step_prefetch";
                String summary = AiProtocolCodec.summarizeToolArgs(AiHttpClient.GSON.toJson(args));
                if (listener != null) {
                    listener.onToolStep(new AiToolStepEvent(
                            stepId, firstTool.name, summary, AiToolStepEvent.Status.RUNNING, ""));
                }
                try {
                    String out = executor.execute(firstTool.name, AiHttpClient.GSON.toJson(args), handle);
                    if (handle.isCancelled()) return;
                    if (listener != null && !handle.isCancelled()) {
                        listener.onToolStep(new AiToolStepEvent(
                                stepId, firstTool.name, summary, AiToolStepEvent.Status.DONE, out));
                    }
                    if (out != null && !out.isEmpty()) {
                        String aug = "External tool results (" + firstTool.name + "):\n" + out
                                + "\n\nUser request:\n" + last.text;
                        msgs.set(msgs.size() - 1, last.hasImage()
                                ? AiMessage.userWithImage(aug, last.imageBase64, last.imageMimeType)
                                : AiMessage.user(aug));
                    }
                } catch (Throwable t) {
                    if (listener != null && !handle.isCancelled()) {
                        listener.onToolStep(new AiToolStepEvent(
                                stepId, firstTool.name, summary, AiToolStepEvent.Status.ERROR,
                                t.getMessage() != null ? t.getMessage() : "Error"));
                    }
                }
            }
        }
        AiRequest fallbackReq = AiRequest.builder()
                .model(originalReq.model)
                .taskSlot(originalReq.taskSlot)
                .systemPrompt(originalReq.systemPrompt)
                .messages(msgs)
                .temperature(originalReq.temperatureOverride)
                .reasoning(originalReq.reasoningOverride)
                .maxTokens(originalReq.maxTokensOverride)
                .allowFallback(originalReq.allowFallback)
                .build();
        AiResolvedModel resolved = AiHttpClient.resolveEffectiveModel(fallbackReq);
        AiResponse res = AiHttpClient.streamWithModel(resolved, fallbackReq, handle, listener, startNs);
        if (!handle.isCancelled() && listener != null) {
            listener.onComplete(res);
        }
    }

    private static String executeRawJsonPostInternal(
            String url,
            JsonObject payload,
            AiProtocol proto,
            String apiKey,
            String extraHeadersJson,
            AiCallHandle handle,
            AiResolvedModel resolved,
            boolean allowStreamRetry) throws IOException {
        boolean isStreamPayload = payload.has("stream")
                && payload.get("stream").isJsonPrimitive()
                && payload.get("stream").getAsBoolean();
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", AiHttpClient.USER_AGENT)
                .post(RequestBody.create(AiHttpClient.GSON.toJson(payload), AiHttpClient.JSON_MEDIA));
        if (isStreamPayload || url.contains("alt=sse")) {
            rb.header("Accept", "text/event-stream");
        }
        AiHttpClient.applyAuthHeaders(rb, proto, apiKey);
        AiHttpClient.applyExtraHeaders(rb, extraHeadersJson);

        Call call = AiHttpClient.STREAM_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            String raw = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                if (allowStreamRetry && resp.code() == 400 && AiSseParser.isStreamRequiredError(raw)) {
                    JsonObject streamPayload = payload.deepCopy();
                    String streamUrl = url;
                    if (proto == AiProtocol.GEMINI_NATIVE) {
                        streamUrl = AiProtocolCodec.buildCompletionEndpointUrl(
                                resolved.getBaseUrl(), proto, resolved.getModelId(), true);
                    } else {
                        streamPayload.addProperty("stream", true);
                    }
                    return executeRawJsonPostInternal(
                            streamUrl, streamPayload, proto, apiKey, extraHeadersJson, handle, resolved, false);
                }
                throw new AiHttpClient.HttpStatusException(
                        resp.code(), AiProtocolCodec.formatHttpError(resp.code(), raw), raw,
                        resolved.getProviderId(), resolved.getModelId());
            }
            if (AiSseParser.isSseResponseBody(raw)) {
                return AiSseParser.unwrapSseToResponseJson(raw, proto);
            }
            return raw;
        }
    }
}
