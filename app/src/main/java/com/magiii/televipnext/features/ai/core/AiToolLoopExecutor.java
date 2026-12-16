package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Package-internal multi-round streaming tool-calling loop for {@link AiHttpClient}.
 * Delegates SSE streaming, key rotation, and failover directly to {@link AiSseStreamExecutor}
 * and {@link AiHttpClient}.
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
        return AiHttpClient.runAsyncWithFailover(request, listener,
                (model, handle, emittedAny, startNs, usedFallback) -> runToolLoopWithModel(
                        model, request, tools, executor, handle, listener, emittedAny, startNs, usedFallback));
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
        String pairKey = AiHttpClient.optionalParamPairKey(resolved);
        boolean[] includeOptional = {!AiHttpClient.OPTIONAL_PARAM_REJECTED.contains(pairKey)};
        boolean[] includeStreamOptions = {includeOptional[0] && !AiHttpClient.STREAM_OPTIONS_REJECTED.contains(pairKey)};

        JsonObject[] bodyRef = {AiProtocolCodec.buildRequestBody(
                resolved, proto, request, true, includeOptional[0], includeStreamOptions[0])};
        AiProtocolCodec.attachToolsToRequestBody(bodyRef[0], proto, tools);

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
            AiSseStreamExecutor.RoundOutcome roundRes = executeAdaptiveRound(
                    endpointUrl, bodyRef, proto, pairKey, includeOptional, includeStreamOptions,
                    round, resolved, request, tools, handle, trackingListener);
            if (roundRes == null) {
                // Model rejected tools on round 0 -> degrade cleanly to plain streaming
                AiResponse plain = AiHttpClient.streamWithModel(
                        resolved, request, handle, trackingListener, startNs);
                if (!handle.isCancelled() && listener != null) {
                    listener.onComplete(usedFallback ? plain.withUsedFallback(true) : plain);
                }
                return;
            }

            accumulateUsageAndThinking(roundRes, totalThinkingAcc, totalUsage);

            List<AiToolCall> calls = AiProtocolCodec.parseToolCallsFromResponse(roundRes.responseJson, proto);
            if (calls.isEmpty()) {
                deliverFinalResponse(
                        roundRes, proto, resolved, handle, trackingListener, listener,
                        totalTextAcc, totalThinkingAcc, totalUsage, startNs, usedFallback);
                return;
            }

            if (totalTextAcc.length() > 0) needParagraphBreak[0] = true;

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
                toolOutputs.add(AiModelUtil.wrapUntrustedData(rawOut));
            }

            AiProtocolCodec.appendToolExchangeToBody(bodyRef[0], roundRes.responseJson, proto, calls, toolOutputs);
        }

        // Max tool rounds reached -> final streaming synthesis without tools
        if (handle.isCancelled()) return;
        bodyRef[0].remove("tools");
        AiSseStreamExecutor.RoundOutcome finalRound = executeAdaptiveRound(
                endpointUrl, bodyRef, proto, pairKey, includeOptional, includeStreamOptions,
                AiHttpClient.MAX_TOOL_ROUNDS, resolved, request, null, handle, trackingListener);
        accumulateUsageAndThinking(finalRound, totalThinkingAcc, totalUsage);
        deliverFinalResponse(
                finalRound, proto, resolved, handle, trackingListener, listener,
                totalTextAcc, totalThinkingAcc, totalUsage, startNs, usedFallback);
    }

    /**
     * Executes one streaming tool round with key rotation and sequential HTTP 400 adaptive
     * recovery ({@code stream_options} -> unsupported tools on round 0 -> optional params).
     * Returns {@code null} only when round 0 discovers the model does not support tools.
     */
    private static AiSseStreamExecutor.RoundOutcome executeAdaptiveRound(
            String endpointUrl,
            JsonObject[] bodyRef,
            AiProtocol proto,
            String pairKey,
            boolean[] includeOptional,
            boolean[] includeStreamOptions,
            int round,
            AiResolvedModel resolved,
            AiRequest request,
            List<AiToolDefinition> tools,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        try {
            return runRoundWithKeys(endpointUrl, bodyRef[0], proto, resolved, handle, listener);
        } catch (AiHttpClient.HttpStatusException hse) {
            if (hse.statusCode == 400 && includeStreamOptions[0]
                    && AiProtocolCodec.isStreamOptionsError(hse.responseBody)) {
                AiHttpClient.STREAM_OPTIONS_REJECTED.add(pairKey);
                includeStreamOptions[0] = false;
                bodyRef[0].remove("stream_options");
                try {
                    return runRoundWithKeys(endpointUrl, bodyRef[0], proto, resolved, handle, listener);
                } catch (AiHttpClient.HttpStatusException retryHse) {
                    hse = retryHse;
                }
            }
            if (hse.statusCode == 400 && round == 0 && tools != null
                    && AiProtocolCodec.isToolsUnsupportedError(hse.responseBody)) {
                return null;
            }
            if (hse.statusCode == 400 && includeOptional[0]
                    && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
                AiHttpClient.OPTIONAL_PARAM_REJECTED.add(pairKey);
                includeOptional[0] = false;
                includeStreamOptions[0] = false;
                if (round == 0 && tools != null) {
                    bodyRef[0] = AiProtocolCodec.buildRequestBody(resolved, proto, request, true, false, false);
                    AiProtocolCodec.attachToolsToRequestBody(bodyRef[0], proto, tools);
                } else {
                    AiProtocolCodec.stripOptionalParamsFromBody(bodyRef[0], proto);
                }
                return runRoundWithKeys(endpointUrl, bodyRef[0], proto, resolved, handle, listener);
            }
            throw hse;
        }
    }

    private static AiSseStreamExecutor.RoundOutcome runRoundWithKeys(
            String endpointUrl,
            JsonObject payload,
            AiProtocol proto,
            AiResolvedModel resolved,
            AiCallHandle handle,
            AiStreamListener listener) throws IOException {
        return AiHttpClient.executeWithKeyRotation(resolved.provider, handle, true, apiKey ->
                AiSseStreamExecutor.executeStreamingRound(
                        endpointUrl, payload, proto, apiKey, resolved, handle, listener));
    }

    private static void accumulateUsageAndThinking(
            AiSseStreamExecutor.RoundOutcome roundRes, StringBuilder totalThinkingAcc, int[] totalUsage) {
        if (!roundRes.streamedThinking.isEmpty()) {
            if (totalThinkingAcc.length() > 0) totalThinkingAcc.append('\n');
            totalThinkingAcc.append(roundRes.streamedThinking);
        }
        totalUsage[0] = Math.max(totalUsage[0], roundRes.promptTokens);
        totalUsage[1] += roundRes.completionTokens;
    }

    private static void deliverFinalResponse(
            AiSseStreamExecutor.RoundOutcome roundRes,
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
        AiResponse parsed = AiSseParser.parseNonStreamingJsonObject(roundRes.responseJson, proto, resolved, elapsed);
        if (roundRes.streamedThinking.isEmpty() && !parsed.thinking.isEmpty()) {
            if (totalThinkingAcc.length() > 0) totalThinkingAcc.append('\n');
            totalThinkingAcc.append(parsed.thinking);
            trackingListener.onThinking(parsed.thinking);
        }
        if (roundRes.streamedText.isEmpty() && !parsed.text.isEmpty()) {
            trackingListener.onDelta(parsed.text);
        }

        String finalText = totalTextAcc.length() > 0 ? totalTextAcc.toString().trim() : parsed.text;
        String finalThinking = totalThinkingAcc.length() > 0 ? totalThinkingAcc.toString().trim() : parsed.thinking;
        int inTok = Math.max(totalUsage[0], parsed.promptTokens);
        int outTok = Math.max(totalUsage[1], parsed.completionTokens);
        AiResponse finalResp = new AiResponse(
                finalText, finalThinking, resolved.getModelId(), elapsed, inTok, outTok, usedFallback);
        if (!handle.isCancelled() && rawListener != null) {
            rawListener.onComplete(finalResp);
        }
    }
}
