package com.magiii.televipnext.features.ai.core;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.BuildConfig;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * Unified, zero-extra-dependency AI transport engine built on TeleVip's bundled OkHttp 4.12 + Gson.
 * <p>
 * Capabilities:
 * <ul>
 *     <li>3 modern standard wire protocols: OpenAI Responses ({@code /responses}),
 *         Anthropic Claude ({@code /messages}), and Google Gemini Native.</li>
 *     <li>Real SSE streaming with native structured reasoning fields, live usage capture across all
 *         3 protocols, and {@link AiCallHandle} cancellation.</li>
 *     <li>Multimodal image attachments across OpenAI Responses, Anthropic, and Gemini Native.</li>
 *     <li>Provider multi-key round-robin rotation with immediate failover on HTTP 401/403/429,
 *         plus optional cross-provider {@link AiConfig.State#fallbackModel} failover.</li>
 *     <li>Adaptive HTTP 400 retry for optional parameters (temperature / reasoning / max tokens).</li>
 *     <li>Live {@code /models} catalog discovery reading standard API metadata without name guessing.</li>
 * </ul>
 */
public final class AiHttpClient {

    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final String USER_AGENT = "TeleVip-Next/" + BuildConfig.VERSION_NAME;

    private static final Gson GSON = AiProtocolCodec.GSON;

    private static final OkHttpClient QUICK_HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final OkHttpClient STREAM_HTTP = new OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .build();

    private static final OkHttpClient AUDIO_HTTP = new OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final ExecutorService STREAM_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-stream");
        t.setDaemon(true);
        return t;
    });

    /** Per-provider round-robin counters for multi-key pools. */
    private static final ConcurrentHashMap<String, AtomicInteger> KEY_COUNTERS = new ConcurrentHashMap<>();

    /** Pairs of {@code baseUrl|model} known to reject optional params (temperature / reasoning / stream_options). */
    private static final Set<String> OPTIONAL_PARAM_REJECTED = ConcurrentHashMap.newKeySet();

    private static final Object BATCH_LOCK = new Object();
    private static int activeBatchInFlight = 0;

    public static final class HttpStatusException extends IOException {
        public final int statusCode;
        public final String responseBody;
        public final String providerId;
        public final String modelId;

        public HttpStatusException(int statusCode, String message, String responseBody) {
            this(statusCode, message, responseBody, "", "");
        }

        public HttpStatusException(
                int statusCode, String message, String responseBody, String providerId, String modelId) {
            super(message);
            this.statusCode = statusCode;
            this.responseBody = responseBody != null ? responseBody : "";
            this.providerId = providerId != null ? providerId : "";
            this.modelId = modelId != null ? modelId : "";
        }

        public boolean isAuthError() {
            return statusCode == 401 || statusCode == 403;
        }

        public boolean isRateLimitOrServer() {
            return statusCode == 408 || statusCode == 429 || statusCode >= 500;
        }

        public boolean isContextLengthError() {
            if (statusCode != 400 && statusCode != 413) return false;
            String lower = (responseBody + " " + getMessage()).toLowerCase(Locale.US);
            return lower.contains("context_length")
                    || lower.contains("context window")
                    || lower.contains("maximum context")
                    || lower.contains("too many tokens")
                    || lower.contains("token limit")
                    || lower.contains("prompt is too long")
                    || lower.contains("exceeds the maximum");
        }
    }

    public static final class TestResult {
        public final boolean ok;
        public final long latencyMs;
        public final String preview;
        public final String error;

        public TestResult(boolean ok, long latencyMs, String preview, String error) {
            this.ok = ok;
            this.latencyMs = latencyMs;
            this.preview = preview != null ? preview : "";
            this.error = error != null ? error : "";
        }
    }

    /** Callback invoked by {@link #streamWithTools} to execute a single tool call requested by the model. */
    @FunctionalInterface
    public interface ToolExecutor {
        String execute(String toolName, String argumentsJson) throws Exception;

        default String execute(String toolName, String argumentsJson, AiCallHandle handle) throws Exception {
            return execute(toolName, argumentsJson);
        }
    }

    public static final int MAX_TOOL_ROUNDS = 4;

    private AiHttpClient() {}

    public static OkHttpClient getAudioHttpClient() {
        return AUDIO_HTTP;
    }

    /**
     * Acquires a bounded concurrency permit respecting {@link AiConfig.State#maxConcurrency},
     * ideal for parallel whole-chat translation bursts.
     */
    public static AiResponse executeConcurrentlyLimited(AiRequest request) throws IOException {
        boolean acquired = false;
        synchronized (BATCH_LOCK) {
            while (true) {
                int limit = Math.max(1, AiConfig.getState().maxConcurrency);
                if (activeBatchInFlight < limit) {
                    activeBatchInFlight++;
                    acquired = true;
                    break;
                }
                try {
                    BATCH_LOCK.wait(250L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IOException("AI request interrupted", ie);
                }
            }
        }
        try {
            return execute(request, null);
        } finally {
            if (acquired) {
                synchronized (BATCH_LOCK) {
                    activeBatchInFlight = Math.max(0, activeBatchInFlight - 1);
                    BATCH_LOCK.notifyAll();
                }
            }
        }
    }

    /**
     * Synchronous non-streaming completion with multi-key failover, adaptive HTTP 400 retry,
     * and optional cross-provider fallback model failover.
     */
    public static AiResponse execute(AiRequest request) throws IOException {
        return execute(request, null);
    }

    public static AiResponse execute(AiRequest request, AiCallHandle handle) throws IOException {
        long startNs = System.nanoTime();
        AiResolvedModel primary = resolveEffectiveModel(request);
        try {
            return executeWithModel(primary, request, handle, startNs);
        } catch (IOException primaryErr) {
            if (request.allowFallback
                    && (handle == null || !handle.isCancelled())
                    && shouldFailoverToFallbackModel(primaryErr)) {
                AiResolvedModel fallback = AiConfig.resolveFallbackModel(primary);
                if (fallback != null) {
                    AiResponse fbRes = executeWithModel(fallback, request, handle, startNs);
                    return fbRes.withUsedFallback(true);
                }
            }
            throw primaryErr;
        }
    }

    private static AiResponse executeWithModel(
            AiResolvedModel resolved,
            AiRequest request,
            AiCallHandle handle,
            long startNs) throws IOException {
        List<String> keyPool = resolveKeyAttempts(resolved.provider);
        AiProtocol proto = resolved.resolveProtocol();
        String pairKey = optionalParamPairKey(resolved);
        boolean includeOptional = !OPTIONAL_PARAM_REJECTED.contains(pairKey);

        IOException lastErr = null;
        int startIdx = nextKeyStartIndex(resolved.provider, keyPool.size());

        for (int attempt = 0; attempt < keyPool.size(); attempt++) {
            if (handle != null && handle.isCancelled()) {
                throw new IOException("Cancelled");
            }
            String apiKey = keyPool.get((startIdx + attempt) % keyPool.size());
            try {
                return executeSingleNonStreaming(
                        resolved, proto, apiKey, request, includeOptional, handle, startNs);
            } catch (HttpStatusException hse) {
                if (hse.statusCode == 400 && includeOptional
                        && shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional = false;
                    try {
                        return executeSingleNonStreaming(
                                resolved, proto, apiKey, request, false, handle, startNs);
                    } catch (IOException retryErr) {
                        lastErr = retryErr;
                        if (!(retryErr instanceof HttpStatusException)) throw retryErr;
                        hse = (HttpStatusException) retryErr;
                    }
                }
                lastErr = hse;
                if (isKeyFailoverStatus(hse.statusCode) && attempt + 1 < keyPool.size()) {
                    continue;
                }
                if (hse.statusCode == 429 && attempt == keyPool.size() - 1) {
                    if (!sleepCancellable(1200L, handle)) {
                        throw new IOException("Cancelled");
                    }
                    return executeSingleNonStreaming(
                            resolved, proto, apiKey, request, includeOptional, handle, startNs);
                }
                throw hse;
            }
        }
        throw (lastErr != null ? lastErr : new IOException("AI request failed"));
    }

    /**
     * Asynchronous SSE streaming completion. Calls {@code listener} on a background thread;
     * callers updating Android UI should post/coalesce onto the main thread.
     */
    public static AiCallHandle stream(AiRequest request, AiStreamListener listener) {
        AiCallHandle handle = new AiCallHandle();
        STREAM_EXECUTOR.execute(() -> {
            long startNs = System.nanoTime();
            try {
                AiResolvedModel primary = resolveEffectiveModel(request);
                AtomicBoolean emittedAny = new AtomicBoolean(false);
                AiStreamListener trackingListener = new AiStreamListener() {
                    @Override
                    public void onThinking(String thoughtDelta) {
                        if (thoughtDelta != null && !thoughtDelta.isEmpty()) emittedAny.set(true);
                        if (listener != null) listener.onThinking(thoughtDelta);
                    }

                    @Override
                    public void onDelta(String textDelta) {
                        if (textDelta != null && !textDelta.isEmpty()) emittedAny.set(true);
                        if (listener != null) listener.onDelta(textDelta);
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

                try {
                    AiResponse res = streamWithModel(primary, request, handle, trackingListener, startNs);
                    if (!handle.isCancelled() && listener != null) {
                        listener.onComplete(res);
                    }
                    return;
                } catch (IOException primaryErr) {
                    if (request.allowFallback
                            && !handle.isCancelled()
                            && !emittedAny.get()
                            && shouldFailoverToFallbackModel(primaryErr)) {
                        AiResolvedModel fallback = AiConfig.resolveFallbackModel(primary);
                        if (fallback != null) {
                            AiResponse fbRes = streamWithModel(
                                    fallback, request, handle, trackingListener, startNs);
                            if (!handle.isCancelled() && listener != null) {
                                listener.onComplete(fbRes.withUsedFallback(true));
                            }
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

    private static AiResponse streamWithModel(
            AiResolvedModel resolved,
            AiRequest request,
            AiCallHandle handle,
            AiStreamListener listener,
            long startNs) throws IOException {
        List<String> keyPool = resolveKeyAttempts(resolved.provider);
        AiProtocol proto = resolved.resolveProtocol();
        String pairKey = optionalParamPairKey(resolved);
        boolean includeOptional = !OPTIONAL_PARAM_REJECTED.contains(pairKey);
        int startIdx = nextKeyStartIndex(resolved.provider, keyPool.size());

        IOException lastErr = null;
        for (int attempt = 0; attempt < keyPool.size(); attempt++) {
            if (handle.isCancelled()) {
                throw new IOException("Cancelled");
            }
            String apiKey = keyPool.get((startIdx + attempt) % keyPool.size());
            try {
                return executeSingleStreaming(
                        resolved, proto, apiKey, request, includeOptional, handle, listener, startNs);
            } catch (HttpStatusException hse) {
                if (hse.statusCode == 400 && includeOptional
                        && shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional = false;
                    return executeSingleStreaming(
                            resolved, proto, apiKey, request, false, handle, listener, startNs);
                }
                lastErr = hse;
                if (isKeyFailoverStatus(hse.statusCode) && attempt + 1 < keyPool.size()) {
                    continue;
                }
                throw hse;
            }
        }
        throw (lastErr != null ? lastErr : new IOException("Streaming AI request failed"));
    }

    /**
     * Native multi-protocol tool-calling execution loop (bounded to {@link #MAX_TOOL_ROUNDS} rounds)
     * across OpenAI Responses, Anthropic Messages, and Google Gemini Native.
     * Emits {@link AiToolStepEvent} progress events to {@code listener} and falls back gracefully
     * if the target model does not support native tool declarations.
     */
    public static AiCallHandle streamWithTools(
            AiRequest request,
            List<AiToolDefinition> tools,
            ToolExecutor executor,
            AiStreamListener listener) {
        if (tools == null || tools.isEmpty() || executor == null) {
            return stream(request, listener);
        }
        AiCallHandle handle = new AiCallHandle();
        STREAM_EXECUTOR.execute(() -> {
            long startNs = System.nanoTime();
            try {
                AiResolvedModel primary = resolveEffectiveModel(request);
                AtomicBoolean emittedAny = new AtomicBoolean(false);
                try {
                    runToolLoopWithModel(primary, request, tools, executor, handle, listener, emittedAny, startNs, false);
                    return;
                } catch (IOException primaryErr) {
                    if (request.allowFallback
                            && !handle.isCancelled()
                            && !emittedAny.get()
                            && shouldFailoverToFallbackModel(primaryErr)) {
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
            ToolExecutor executor,
            AiCallHandle handle,
            AiStreamListener listener,
            AtomicBoolean emittedAny,
            long startNs,
            boolean usedFallback) throws IOException {
        AiProtocol proto = resolved.resolveProtocol();
        List<String> keyPool = resolveKeyAttempts(resolved.provider);
        int keyStartIdx = nextKeyStartIndex(resolved.provider, keyPool.size());
        String pairKey = optionalParamPairKey(resolved);
        boolean includeOptional = !OPTIONAL_PARAM_REJECTED.contains(pairKey);

        JsonObject workingBody = buildRequestBody(resolved, proto, request, false, includeOptional);
        attachToolsToRequestBody(workingBody, proto, tools);

        String endpointUrl = buildCompletionEndpointUrl(
                resolved.getBaseUrl(), proto, resolved.getModelId(), false);

        int stepSeq = 0;
        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            if (handle.isCancelled()) return;
            String rawResp;
            try {
                rawResp = executeRawJsonPostWithKeyRotation(
                        endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                        resolved.getExtraHeadersJson(), handle, resolved);
            } catch (HttpStatusException hse) {
                if (hse.statusCode == 400 && round == 0 && AiProtocolCodec.isToolsUnsupportedError(hse.responseBody)) {
                    emittedAny.set(true);
                    runSinglePrefetchFallback(request, tools.get(0), executor, handle, listener, startNs);
                    return;
                }
                if (hse.statusCode == 400 && includeOptional
                        && shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional = false;
                    if (round == 0) {
                        workingBody = buildRequestBody(resolved, proto, request, false, false);
                        attachToolsToRequestBody(workingBody, proto, tools);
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

            List<AiToolCall> calls = parseToolCallsFromResponse(rawResp, proto);
            if (calls.isEmpty()) {
                long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                AiResponse finalResp = parseNonStreamingResponse(rawResp, proto, resolved, elapsed);
                if (usedFallback) finalResp = finalResp.withUsedFallback(true);
                if (!handle.isCancelled() && listener != null) {
                    emittedAny.set(true);
                    if (!finalResp.thinking.isEmpty()) listener.onThinking(finalResp.thinking);
                    if (!finalResp.text.isEmpty()) listener.onDelta(finalResp.text);
                    listener.onComplete(finalResp);
                }
                return;
            }

            List<String> toolOutputs = new ArrayList<>(calls.size());
            for (AiToolCall tc : calls) {
                if (handle.isCancelled()) return;
                emittedAny.set(true);
                String stepId = "step_" + (++stepSeq);
                String argSummary = summarizeToolArgs(tc.argumentsJson);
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

            appendToolExchangeToBody(workingBody, rawResp, proto, calls, toolOutputs);
        }

        // Max tool rounds reached -> final synthesis without tools
        if (handle.isCancelled()) return;
        workingBody.remove("tools");
        String finalRaw = executeRawJsonPostWithKeyRotation(
                endpointUrl, workingBody, proto, keyPool, keyStartIdx,
                resolved.getExtraHeadersJson(), handle, resolved);
        long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        AiResponse finalResp = parseNonStreamingResponse(finalRaw, proto, resolved, elapsed);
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
                return executeRawJsonPost(url, payload, proto, apiKey, extraHeadersJson, handle, resolved);
            } catch (HttpStatusException hse) {
                lastErr = hse;
                if (isKeyFailoverStatus(hse.statusCode) && attempt + 1 < keyPool.size()) {
                    continue;
                }
                if (hse.statusCode == 429 && attempt == keyPool.size() - 1) {
                    if (!sleepCancellable(1200L, handle)) {
                        throw new IOException("Cancelled");
                    }
                    return executeRawJsonPost(url, payload, proto, apiKey, extraHeadersJson, handle, resolved);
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
            ToolExecutor executor,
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
                String summary = summarizeToolArgs(GSON.toJson(args));
                if (listener != null) {
                    listener.onToolStep(new AiToolStepEvent(
                            stepId, firstTool.name, summary, AiToolStepEvent.Status.RUNNING, ""));
                }
                try {
                    String out = executor.execute(firstTool.name, GSON.toJson(args), handle);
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
        AiResolvedModel resolved = resolveEffectiveModel(fallbackReq);
        AiResponse res = streamWithModel(resolved, fallbackReq, handle, listener, startNs);
        if (!handle.isCancelled() && listener != null) {
            listener.onComplete(res);
        }
    }

    private static String executeRawJsonPost(
            String url,
            JsonObject payload,
            AiProtocol proto,
            String apiKey,
            String extraHeadersJson,
            AiCallHandle handle,
            AiResolvedModel resolved) throws IOException {
        return executeRawJsonPostInternal(url, payload, proto, apiKey, extraHeadersJson, handle, resolved, true);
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
                .header("User-Agent", USER_AGENT)
                .post(RequestBody.create(GSON.toJson(payload), JSON_MEDIA));
        if (isStreamPayload || url.contains("alt=sse")) {
            rb.header("Accept", "text/event-stream");
        }
        applyAuthHeaders(rb, proto, apiKey);
        applyExtraHeaders(rb, extraHeadersJson);

        Call call = STREAM_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);
        try (Response resp = call.execute()) {
            String raw = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                if (allowStreamRetry && resp.code() == 400 && isStreamRequiredError(raw)) {
                    JsonObject streamPayload = payload.deepCopy();
                    String streamUrl = url;
                    if (proto == AiProtocol.GEMINI_NATIVE) {
                        streamUrl = buildCompletionEndpointUrl(
                                resolved.getBaseUrl(), proto, resolved.getModelId(), true);
                    } else {
                        streamPayload.addProperty("stream", true);
                    }
                    return executeRawJsonPostInternal(
                            streamUrl, streamPayload, proto, apiKey, extraHeadersJson, handle, resolved, false);
                }
                throw new HttpStatusException(
                        resp.code(), AiProtocolCodec.formatHttpError(resp.code(), raw), raw,
                        resolved.getProviderId(), resolved.getModelId());
            }
            if (isSseResponseBody(raw)) {
                return unwrapSseToResponseJson(raw, proto);
            }
            return raw;
        }
    }


    /**
     * Fetches available models from {@code provider}'s {@code /models} endpoint, preserving
     * standard API-declared metadata (display name and explicit modality/parameter capabilities).
     */
    public static List<AiModelEntry> fetchModels(AiProvider rawProvider) throws IOException {
        return fetchModels(rawProvider, true);
    }

    public static List<AiModelEntry> fetchModels(AiProvider rawProvider, boolean includeAudioModels) throws IOException {
        if (rawProvider == null) throw new IOException("No AI provider provided");
        AiProvider provider = rawProvider.copy();
        provider.normalize();
        AiProtocol proto = provider.resolveProtocol();
        List<String> keys = resolveKeyAttempts(provider);
        int startIdx = nextKeyStartIndex(provider, keys.size());
        String url = buildModelsEndpointUrl(provider.baseUrl, proto);

        IOException lastErr = null;
        for (int attempt = 0; attempt < keys.size(); attempt++) {
            String apiKey = keys.get((startIdx + attempt) % keys.size());
            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .get();
            applyAuthHeaders(rb, proto, apiKey);
            applyExtraHeaders(rb, provider.extraHeadersJson);

            try (Response resp = QUICK_HTTP.newCall(rb.build()).execute()) {
                String body = resp.body() != null ? resp.body().string() : "";
                if (!resp.isSuccessful()) {
                    HttpStatusException hse = new HttpStatusException(
                            resp.code(), AiProtocolCodec.formatHttpError(resp.code(), body), body, provider.id, "");
                    lastErr = hse;
                    if (isKeyFailoverStatus(hse.statusCode) && attempt + 1 < keys.size()) {
                        continue;
                    }
                    throw hse;
                }
                return AiProtocolCodec.parseModelEntriesResponse(body, proto, includeAudioModels);
            }
        }
        throw (lastErr != null ? lastErr : new IOException("Failed to fetch models"));
    }

    /**
     * Validates provider connectivity. If {@code modelId} (or an enabled model on the provider)
     * is present, sends a minimal completion ping; otherwise validates via {@code /models}.
     */
    public static TestResult testConnection(AiProvider rawProvider, String modelId) {
        long startNs = System.nanoTime();
        try {
            if (rawProvider == null) {
                return new TestResult(false, 1L, "", "No AI provider configured");
            }
            AiProvider provider = rawProvider.copy();
            provider.normalize();

            String targetModelId = modelId != null ? modelId.trim() : "";
            AiModelEntry targetModel = !targetModelId.isEmpty() ? provider.findModel(targetModelId) : null;
            if (targetModel == null && !targetModelId.isEmpty()) {
                targetModel = AiModelEntry.create(targetModelId);
            }
            if (targetModel == null) {
                List<AiModelEntry> enabled = provider.getEnabledModels();
                if (!enabled.isEmpty()) {
                    targetModel = enabled.get(0);
                }
            }

            if (targetModel == null) {
                List<AiModelEntry> discovered = fetchModels(provider, true);
                long elapsed = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                return new TestResult(true, elapsed, discovered.size() + " models", "");
            }

            AiResolvedModel resolved = new AiResolvedModel(provider, targetModel);
            AiRequest req = AiRequest.builder()
                    .model(resolved)
                    .systemPrompt("Reply with only: OK")
                    .userText("Ping")
                    .quickTimeout(true)
                    .allowFallback(false)
                    .build();
            AiResponse resp = execute(req);
            long elapsed = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
            return new TestResult(true, elapsed, resp.text.trim(), "");
        } catch (Throwable t) {
            long elapsed = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
            return new TestResult(false, elapsed, "", t.getMessage() != null ? t.getMessage() : "Connection failed");
        }
    }

    // -------------------------------------------------------------------------
    // Execution helpers
    // -------------------------------------------------------------------------

    private static AiResponse executeSingleNonStreaming(
            AiResolvedModel resolved,
            AiProtocol proto,
            String apiKey,
            AiRequest req,
            boolean includeOptional,
            AiCallHandle handle,
            long startNs) throws IOException {
        String url = buildCompletionEndpointUrl(resolved.getBaseUrl(), proto, resolved.getModelId(), false);
        JsonObject payload = buildRequestBody(resolved, proto, req, false, includeOptional);

        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .post(RequestBody.create(GSON.toJson(payload), JSON_MEDIA));
        applyAuthHeaders(rb, proto, apiKey);
        applyExtraHeaders(rb, resolved.getExtraHeadersJson());

        OkHttpClient client = req.quickTimeout ? QUICK_HTTP : STREAM_HTTP;
        Call call = client.newCall(rb.build());
        if (handle != null) handle.attachCall(call);

        try (Response resp = call.execute()) {
            String rawBody = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                if (resp.code() == 400 && isStreamRequiredError(rawBody)) {
                    return executeSingleStreaming(
                            resolved, proto, apiKey, req, includeOptional, handle, null, startNs);
                }
                throw new HttpStatusException(
                        resp.code(),
                        AiProtocolCodec.formatHttpError(resp.code(), rawBody),
                        rawBody,
                        resolved.getProviderId(),
                        resolved.getModelId());
            }
            long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            return parseNonStreamingResponse(rawBody, proto, resolved, elapsed);
        }
    }

    private static boolean isCancelled(AiCallHandle handle) {
        return handle != null && handle.isCancelled();
    }

    private static AiResponse executeSingleStreaming(
            AiResolvedModel resolved,
            AiProtocol proto,
            String apiKey,
            AiRequest req,
            boolean includeOptional,
            AiCallHandle handle,
            AiStreamListener listener,
            long startNs) throws IOException {
        String url = buildCompletionEndpointUrl(resolved.getBaseUrl(), proto, resolved.getModelId(), true);
        JsonObject payload = buildRequestBody(resolved, proto, req, true, includeOptional);

        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/event-stream")
                .post(RequestBody.create(GSON.toJson(payload), JSON_MEDIA));
        applyAuthHeaders(rb, proto, apiKey);
        applyExtraHeaders(rb, resolved.getExtraHeadersJson());

        Call call = STREAM_HTTP.newCall(rb.build());
        if (handle != null) handle.attachCall(call);

        try (Response resp = call.execute()) {
            ResponseBody body = resp.body();
            if (!resp.isSuccessful() || body == null) {
                String errBody = body != null ? body.string() : "";
                throw new HttpStatusException(
                        resp.code(),
                        AiProtocolCodec.formatHttpError(resp.code(), errBody),
                        errBody,
                        resolved.getProviderId(),
                        resolved.getModelId());
            }

            String contentType = resp.header("Content-Type", "");
            if (contentType != null && contentType.toLowerCase(Locale.US).contains("application/json")) {
                String raw = body.string();
                long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                AiResponse parsed = parseNonStreamingResponse(raw, proto, resolved, elapsed);
                if (!parsed.thinking.isEmpty() && listener != null && !isCancelled(handle)) {
                    listener.onThinking(parsed.thinking);
                }
                if (!parsed.text.isEmpty() && listener != null && !isCancelled(handle)) {
                    listener.onDelta(parsed.text);
                }
                return parsed;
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
            while (!isCancelled(handle) && (line = source.readUtf8Line()) != null) {
                String trimmed = stripBomAndTrim(line);
                if (trimmed.isEmpty()) {
                    if (dataBuf.length() > 0) {
                        JsonObject ev = AiSseParser.parseSseJsonObject(dataBuf.toString());
                        dataBuf.setLength(0);
                        if (ev != null) {
                            completedResponseObj = AiSseParser.handleStreamEvent(
                                    ev, proto, contentAcc, thinkingAcc, doneTextFallback,
                                    doneThinkingFallback, usage, completedResponseObj, handle, listener);
                        }
                    }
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
                        JsonObject joinedObj = AiSseParser.parseSseJsonObject(dataBuf.toString());
                        if (joinedObj != null) {
                            dataBuf.setLength(0);
                            completedResponseObj = AiSseParser.handleStreamEvent(
                                    joinedObj, proto, contentAcc, thinkingAcc, doneTextFallback,
                                    doneThinkingFallback, usage, completedResponseObj, handle, listener);
                        } else if (data.startsWith("{")) {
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
            if (!isCancelled(handle) && dataBuf.length() > 0) {
                JsonObject ev = AiSseParser.parseSseJsonObject(dataBuf.toString());
                dataBuf.setLength(0);
                if (ev != null) {
                    completedResponseObj = AiSseParser.handleStreamEvent(
                            ev, proto, contentAcc, thinkingAcc, doneTextFallback,
                            doneThinkingFallback, usage, completedResponseObj, handle, listener);
                }
            }

            long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            if (!isCancelled(handle) && !sawSseLine && rawNonSseBuf.length() > 0) {
                String nonSse = stripBomAndTrim(rawNonSseBuf.toString());
                if (nonSse.startsWith("{")) {
                    AiResponse parsed = parseNonStreamingResponse(nonSse, proto, resolved, elapsed);
                    if (!parsed.thinking.isEmpty() && listener != null) {
                        listener.onThinking(parsed.thinking);
                    }
                    if (!parsed.text.isEmpty() && listener != null) {
                        listener.onDelta(parsed.text);
                    }
                    return parsed;
                }
            }

            if (!isCancelled(handle) && contentAcc.length() == 0) {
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
            } else if (!isCancelled(handle) && thinkingAcc.length() == 0) {
                if (completedResponseObj != null) {
                    StringBuilder unusedText = new StringBuilder();
                    StringBuilder fbThinking = new StringBuilder();
                    int[] fbUsage = {usage[0], usage[1]};
                    AiSseParser.extractNonStreamingFields(completedResponseObj, proto, unusedText, fbThinking, fbUsage);
                    if (fbThinking.length() > 0) {
                        thinkingAcc.append(fbThinking);
                        if (listener != null) listener.onThinking(fbThinking.toString());
                    }
                } else if (doneThinkingFallback.length() > 0) {
                    thinkingAcc.append(doneThinkingFallback);
                    if (listener != null) listener.onThinking(doneThinkingFallback.toString());
                }
            }

            String finalText = contentAcc.toString().trim();
            if (!isCancelled(handle) && finalText.isEmpty()) {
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



    // -------------------------------------------------------------------------
    // Delegators to AiProtocolCodec & AiSseParser (API & unit-test compatibility)
    // -------------------------------------------------------------------------

    public static void attachToolsToRequestBody(JsonObject body, AiProtocol proto, List<AiToolDefinition> defs) {
        AiProtocolCodec.attachToolsToRequestBody(body, proto, defs);
    }

    public static List<AiToolCall> parseToolCallsFromResponse(String json, AiProtocol proto) {
        return AiProtocolCodec.parseToolCallsFromResponse(json, proto);
    }

    public static void appendToolExchangeToBody(
            JsonObject body, String prevRespJson, AiProtocol proto,
            List<AiToolCall> calls, List<String> results) {
        AiProtocolCodec.appendToolExchangeToBody(body, prevRespJson, proto, calls, results);
    }

    static String summarizeToolArgs(String argsJson) {
        return AiProtocolCodec.summarizeToolArgs(argsJson);
    }

    static String buildCompletionEndpointUrl(String baseUrl, AiProtocol proto, String model, boolean stream) {
        return AiProtocolCodec.buildCompletionEndpointUrl(baseUrl, proto, model, stream);
    }

    static String buildModelsEndpointUrl(String baseUrl, AiProtocol proto) {
        return AiProtocolCodec.buildModelsEndpointUrl(baseUrl, proto);
    }

    static JsonObject buildRequestBody(
            AiResolvedModel resolved, AiProtocol proto, AiRequest req,
            boolean stream, boolean includeOptionalParams) {
        return AiProtocolCodec.buildRequestBody(resolved, proto, req, stream, includeOptionalParams);
    }

    static String stripBomAndTrim(String raw) {
        return AiSseParser.stripBomAndTrim(raw);
    }

    static boolean isSseResponseBody(String raw) {
        return AiSseParser.isSseResponseBody(raw);
    }

    static boolean isStreamRequiredError(String errorBody) {
        return AiSseParser.isStreamRequiredError(errorBody);
    }

    static AiResponse parseNonStreamingResponse(
            String json, AiProtocol proto, AiResolvedModel resolved, long latencyMs) throws IOException {
        return AiSseParser.parseNonStreamingResponse(json, proto, resolved, latencyMs);
    }

    static String unwrapSseToResponseJson(String raw, AiProtocol proto) throws IOException {
        return AiSseParser.unwrapSseToResponseJson(raw, proto);
    }

    static AiSseParser.SseDelta parseSseData(String dataJson, AiProtocol proto) {
        return AiSseParser.parseSseData(dataJson, proto);
    }

    static List<String> parseModelsResponse(String json, AiProtocol proto) throws IOException {
        return AiProtocolCodec.parseModelsResponse(json, proto);
    }

    static List<AiModelEntry> parseModelEntriesResponse(
            String json, AiProtocol proto, boolean includeAudioModels) throws IOException {
        return AiProtocolCodec.parseModelEntriesResponse(json, proto, includeAudioModels);
    }

    static boolean shouldRetryWithoutOptionalParams(String errorBody) {
        return AiProtocolCodec.shouldRetryWithoutOptionalParams(errorBody);
    }

    // -------------------------------------------------------------------------
    // Auth, Headers, Key Pool & Error helpers
    // -------------------------------------------------------------------------

    private static AiResolvedModel resolveEffectiveModel(AiRequest req) throws IOException {
        AiResolvedModel m = req.model != null ? req.model.copy() : AiConfig.resolveModel(req.taskSlot);
        if (m == null) {
            throw new IOException("No AI model configured. Open AI Settings to add a provider and model.");
        }
        if (!m.isReady()) {
            throw new IOException("API key required for " + m.getProviderName());
        }
        return m;
    }

    private static List<String> resolveKeyAttempts(AiProvider provider) throws IOException {
        List<String> pool = provider.getApiKeyPool();
        if (!pool.isEmpty()) return pool;
        if (provider.isLocalEndpoint()) {
            return Collections.singletonList("");
        }
        throw new IOException("API key required for " + provider.name);
    }

    private static int nextKeyStartIndex(AiProvider provider, int poolSize) {
        if (poolSize <= 1) return 0;
        String keyId = provider.id != null && !provider.id.isEmpty() ? provider.id : provider.baseUrl;
        AtomicInteger counter = KEY_COUNTERS.computeIfAbsent(keyId, k -> new AtomicInteger(0));
        return Math.floorMod(counter.getAndIncrement(), poolSize);
    }

    private static boolean isKeyFailoverStatus(int code) {
        return code == 401 || code == 403 || code == 429;
    }

    static boolean shouldFailoverToFallbackModel(IOException err) {
        if (err == null) return false;
        if (err instanceof HttpStatusException) {
            HttpStatusException hse = (HttpStatusException) err;
            return hse.isAuthError() || hse.isRateLimitOrServer();
        }
        return !"Cancelled".equals(err.getMessage());
    }

    private static String optionalParamPairKey(AiResolvedModel resolved) {
        return resolved.getBaseUrl() + "|" + resolved.getModelId();
    }

    private static void applyAuthHeaders(Request.Builder rb, AiProtocol proto, String apiKey) {
        if (apiKey == null || apiKey.isEmpty()) {
            if (proto == AiProtocol.ANTHROPIC) {
                rb.header("anthropic-version", ANTHROPIC_VERSION);
            }
            return;
        }
        switch (proto) {
            case ANTHROPIC:
                rb.header("x-api-key", apiKey);
                rb.header("anthropic-version", ANTHROPIC_VERSION);
                break;
            case GEMINI_NATIVE:
                rb.header("x-goog-api-key", apiKey);
                break;
            default:
                rb.header("Authorization", "Bearer " + apiKey);
                break;
        }
    }

    public static void applyExtraHeaders(Request.Builder rb, String extraHeadersJson) {
        if (extraHeadersJson == null || extraHeadersJson.trim().isEmpty()) return;
        try {
            JsonElement el = JsonParser.parseString(extraHeadersJson);
            if (!el.isJsonObject()) return;
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                if (e.getKey() != null && !e.getKey().trim().isEmpty()
                        && e.getValue() != null && e.getValue().isJsonPrimitive()) {
                    rb.header(e.getKey().trim(), e.getValue().getAsString());
                }
            }
        } catch (Throwable ignored) {}
    }


    private static boolean sleepCancellable(long totalMs, AiCallHandle handle) {
        long deadline = System.nanoTime() + totalMs * 1_000_000L;
        while (true) {
            if (handle != null && handle.isCancelled()) return false;
            long remainingMs = (deadline - System.nanoTime()) / 1_000_000L;
            if (remainingMs <= 0L) return true;
            try {
                Thread.sleep(Math.min(100L, remainingMs));
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }
}
