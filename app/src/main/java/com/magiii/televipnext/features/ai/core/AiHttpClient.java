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
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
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
    private static final String USER_AGENT = "TeleVipNext-AI/2.0";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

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

    private static volatile int activeSemaphoreLimit = 4;
    private static volatile Semaphore batchSemaphore = new Semaphore(4);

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
    public interface ToolExecutor {
        String execute(String toolName, String argumentsJson) throws Exception;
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
        int limit = AiConfig.getState().maxConcurrency;
        if (limit < 1) limit = 1;
        if (limit != activeSemaphoreLimit) {
            synchronized (AiHttpClient.class) {
                if (limit != activeSemaphoreLimit) {
                    activeSemaphoreLimit = limit;
                    batchSemaphore = new Semaphore(limit);
                }
            }
        }
        Semaphore sem = batchSemaphore;
        boolean acquired = false;
        try {
            sem.acquire();
            acquired = true;
            return execute(request, null);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("AI request interrupted", ie);
        } finally {
            if (acquired) sem.release();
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
                    sleepQuietly(1200L);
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
                AiResolvedModel resolved = resolveEffectiveModel(request);
                AiProtocol proto = resolved.resolveProtocol();
                List<String> keyPool = resolveKeyAttempts(resolved.provider);
                String apiKey = keyPool.get(nextKeyStartIndex(resolved.provider, keyPool.size()));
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
                        rawResp = executeRawJsonPost(endpointUrl, workingBody, proto, apiKey,
                                resolved.getExtraHeadersJson(), handle, resolved);
                    } catch (HttpStatusException hse) {
                        if (hse.statusCode == 400 && round == 0 && isToolsUnsupportedError(hse.responseBody)) {
                            // Graceful fallback for models that don't accept native tools[] schema
                            runSinglePrefetchFallback(request, tools.get(0), executor, handle, listener, startNs);
                            return;
                        }
                        if (hse.statusCode == 400 && includeOptional
                                && shouldRetryWithoutOptionalParams(hse.responseBody)) {
                            OPTIONAL_PARAM_REJECTED.add(pairKey);
                            includeOptional = false;
                            workingBody = buildRequestBody(resolved, proto, request, false, false);
                            attachToolsToRequestBody(workingBody, proto, tools);
                            rawResp = executeRawJsonPost(endpointUrl, workingBody, proto, apiKey,
                                    resolved.getExtraHeadersJson(), handle, resolved);
                        } else {
                            throw hse;
                        }
                    }

                    List<AiToolCall> calls = parseToolCallsFromResponse(rawResp, proto);
                    if (calls.isEmpty()) {
                        long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                        AiResponse finalResp = parseNonStreamingResponse(
                                rawResp, proto, resolved, elapsed);
                        if (!handle.isCancelled() && listener != null) {
                            if (!finalResp.thinking.isEmpty()) listener.onThinking(finalResp.thinking);
                            if (!finalResp.text.isEmpty()) listener.onDelta(finalResp.text);
                            listener.onComplete(finalResp);
                        }
                        return;
                    }

                    List<String> toolOutputs = new ArrayList<>(calls.size());
                    for (AiToolCall tc : calls) {
                        if (handle.isCancelled()) return;
                        String stepId = "step_" + (++stepSeq);
                        String argSummary = summarizeToolArgs(tc.argumentsJson);
                        if (listener != null) {
                            listener.onToolStep(new AiToolStepEvent(
                                    stepId, tc.name, argSummary, AiToolStepEvent.Status.RUNNING, ""));
                        }
                        String outText;
                        try {
                            outText = executor.execute(tc.name, tc.argumentsJson);
                            if (outText == null) outText = "";
                            if (listener != null && !handle.isCancelled()) {
                                listener.onToolStep(new AiToolStepEvent(
                                        stepId, tc.name, argSummary, AiToolStepEvent.Status.DONE, outText));
                            }
                        } catch (Throwable toolErr) {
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
                String finalRaw = executeRawJsonPost(endpointUrl, workingBody, proto, apiKey,
                        resolved.getExtraHeadersJson(), handle, resolved);
                long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                AiResponse finalResp = parseNonStreamingResponse(
                        finalRaw, proto, resolved, elapsed);
                if (!handle.isCancelled() && listener != null) {
                    if (!finalResp.thinking.isEmpty()) listener.onThinking(finalResp.thinking);
                    if (!finalResp.text.isEmpty()) listener.onDelta(finalResp.text);
                    listener.onComplete(finalResp);
                }
            } catch (Throwable err) {
                if (!handle.isCancelled() && listener != null) {
                    listener.onError(err);
                }
            }
        });
        return handle;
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
                    String out = executor.execute(firstTool.name, GSON.toJson(args));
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
                        resp.code(), formatHttpError(resp.code(), raw), raw,
                        resolved.getProviderId(), resolved.getModelId());
            }
            if (isSseResponseBody(raw)) {
                return unwrapSseToResponseJson(raw, proto);
            }
            return raw;
        }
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
                            JsonObject content = cands.get(0).getAsJsonObject().getAsJsonObject("content");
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
                        JsonObject modelContent = cands.get(0).getAsJsonObject().getAsJsonObject("content");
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
            case OPENAI_RESPONSES:
            default: {
                JsonArray input = workingBody.getAsJsonArray("input");
                if (respRoot.has("output") && respRoot.get("output").isJsonArray()) {
                    for (JsonElement item : respRoot.getAsJsonArray("output")) {
                        if (item.isJsonObject() && "function_call".equals(getStr(item.getAsJsonObject(), "type"))) {
                            JsonObject src = item.getAsJsonObject();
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
            if ("$schema".equals(k) || "additionalProperties".equals(k) || "title".equals(k)) continue;
            JsonElement v = e.getValue();
            if (v != null && v.isJsonObject()) {
                out.add(k, sanitizeGeminiSchema(v.getAsJsonObject()));
            } else {
                out.add(k, v);
            }
        }
        return out;
    }

    private static boolean isToolsUnsupportedError(String errorBody) {
        if (errorBody == null) return false;
        String lower = errorBody.toLowerCase(Locale.US);
        return lower.contains("tool") || lower.contains("function");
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
        String apiKey = keys.get(0);
        String url = buildModelsEndpointUrl(provider.baseUrl, proto);

        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get();
        applyAuthHeaders(rb, proto, apiKey);
        applyExtraHeaders(rb, provider.extraHeadersJson);

        try (Response resp = QUICK_HTTP.newCall(rb.build()).execute()) {
            String body = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                throw new HttpStatusException(
                        resp.code(), formatHttpError(resp.code(), body), body, provider.id, "");
            }
            return parseModelEntriesResponse(body, proto, includeAudioModels);
        }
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
                        formatHttpError(resp.code(), rawBody),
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
                        formatHttpError(resp.code(), errBody),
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
                        JsonObject ev = parseSseJsonObject(dataBuf.toString());
                        dataBuf.setLength(0);
                        if (ev != null) {
                            completedResponseObj = handleStreamEvent(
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
                    JsonObject singleObj = dataBuf.length() == 0 ? parseSseJsonObject(data) : null;
                    if (singleObj != null) {
                        completedResponseObj = handleStreamEvent(
                                singleObj, proto, contentAcc, thinkingAcc, doneTextFallback,
                                doneThinkingFallback, usage, completedResponseObj, handle, listener);
                    } else {
                        if (dataBuf.length() > 0) dataBuf.append('\n');
                        dataBuf.append(data);
                        JsonObject joinedObj = parseSseJsonObject(dataBuf.toString());
                        if (joinedObj != null) {
                            dataBuf.setLength(0);
                            completedResponseObj = handleStreamEvent(
                                    joinedObj, proto, contentAcc, thinkingAcc, doneTextFallback,
                                    doneThinkingFallback, usage, completedResponseObj, handle, listener);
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
                JsonObject ev = parseSseJsonObject(dataBuf.toString());
                dataBuf.setLength(0);
                if (ev != null) {
                    completedResponseObj = handleStreamEvent(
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
                    extractNonStreamingFields(completedResponseObj, proto, fbText, fbThinking, fbUsage);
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
                    extractNonStreamingFields(completedResponseObj, proto, unusedText, fbThinking, fbUsage);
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

    private static JsonObject handleStreamEvent(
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
                if (listener != null && !isCancelled(handle)) {
                    listener.onThinking(delta.thinking);
                }
            }
            if (!delta.content.isEmpty()) {
                contentAcc.append(delta.content);
                if (listener != null && !isCancelled(handle)) {
                    listener.onDelta(delta.content);
                }
            }
        }
        if (proto == AiProtocol.OPENAI_RESPONSES) {
            String type = getStr(obj, "type");
            if ("response.output_text.done".equals(type)) {
                String t = getStr(obj, "text");
                if (!t.isEmpty()) doneTextFallback.append(t);
            } else if ("response.reasoning_summary_text.done".equals(type)
                    || "response.reasoning_text.done".equals(type)) {
                String t = getStr(obj, "text");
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

    // -------------------------------------------------------------------------
    // Pure, unit-testable URL & wire-protocol builders / parsers
    // -------------------------------------------------------------------------

    static String buildCompletionEndpointUrl(String baseUrl, AiProtocol proto, String model, boolean stream) {
        String base = AiModelUtil.normalizeBaseUrl(baseUrl, proto);
        switch (proto) {
            case ANTHROPIC:
                return base + "/messages";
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
        String lower = errorBody.toLowerCase(Locale.US);
        return lower.contains("stream must be")
                || lower.contains("\"stream\" must be")
                || lower.contains("stream=true")
                || lower.contains("stream: true")
                || lower.contains("streaming is required")
                || lower.contains("requires streaming")
                || lower.contains("non-streaming")
                || lower.contains("only streaming");
    }

    static String extractSseErrorMessage(JsonObject obj) {
        if (obj == null) return null;
        String type = getStr(obj, "type");
        if (obj.has("error") && !obj.get("error").isJsonNull()) {
            JsonElement errEl = obj.get("error");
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
        if ("error".equals(type)) {
            String msg = getStr(obj, "message");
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

    private static JsonObject parseSseJsonObject(String raw) {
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

    private static void extractNonStreamingFields(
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
                        String type = getStr(block, "type");
                        if ("thinking".equals(type)) {
                            thinking.append(getStr(block, "thinking"));
                        } else if ("text".equals(type)) {
                            text.append(getStr(block, "text"));
                        }
                    }
                }
                if (root.has("usage") && root.get("usage").isJsonObject()) {
                    JsonObject u = root.getAsJsonObject("usage");
                    int inTok = getInt(u, "input_tokens");
                    int outTok = getInt(u, "output_tokens");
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
                                String t = getStr(part, "text");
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
                    int inTok = getInt(u, "promptTokenCount");
                    int outTok = getInt(u, "candidatesTokenCount");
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
                        String outType = getStr(outObj, "type");
                        if ("reasoning".equals(outType) && outObj.has("summary") && outObj.get("summary").isJsonArray()) {
                            for (JsonElement sEl : outObj.getAsJsonArray("summary")) {
                                if (!sEl.isJsonObject()) continue;
                                String sTxt = getStr(sEl.getAsJsonObject(), "text");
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
                                String type = getStr(cObj, "type");
                                if ("output_text".equals(type) || "text".equals(type)) {
                                    text.append(getStr(cObj, "text"));
                                }
                            }
                        }
                    }
                }
                if (root.has("usage") && root.get("usage").isJsonObject()) {
                    JsonObject u = root.getAsJsonObject("usage");
                    int inTok = getInt(u, "input_tokens");
                    int outTok = getInt(u, "output_tokens");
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
        List<JsonObject> events = collectSseEventObjects(raw);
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
                Map<Integer, StringBuilder> jsonBufs = new LinkedHashMap<>();
                int inTok = 0;
                int outTok = 0;
                for (JsonObject ev : events) {
                    String type = getStr(ev, "type");
                    if ("message_start".equals(type) && ev.has("message") && ev.get("message").isJsonObject()) {
                        JsonObject msg = ev.getAsJsonObject("message");
                        if (msg.has("usage") && msg.get("usage").isJsonObject()) {
                            inTok = Math.max(inTok, getInt(msg.getAsJsonObject("usage"), "input_tokens"));
                        }
                    } else if ("message_delta".equals(type) && ev.has("usage") && ev.get("usage").isJsonObject()) {
                        outTok = Math.max(outTok, getInt(ev.getAsJsonObject("usage"), "output_tokens"));
                    } else if ("content_block_start".equals(type)
                            && ev.has("content_block") && ev.get("content_block").isJsonObject()) {
                        int idx = getInt(ev, "index");
                        JsonObject blk = ev.getAsJsonObject("content_block").deepCopy();
                        blocks.put(idx, blk);
                        String bType = getStr(blk, "type");
                        if ("text".equals(bType)) {
                            textBufs.put(idx, new StringBuilder(getStr(blk, "text")));
                        } else if ("thinking".equals(bType)) {
                            thinkBufs.put(idx, new StringBuilder(getStr(blk, "thinking")));
                        } else if ("tool_use".equals(bType)) {
                            jsonBufs.put(idx, new StringBuilder());
                        }
                    } else if ("content_block_delta".equals(type)
                            && ev.has("delta") && ev.get("delta").isJsonObject()) {
                        int idx = getInt(ev, "index");
                        JsonObject d = ev.getAsJsonObject("delta");
                        String dType = getStr(d, "type");
                        if ("text_delta".equals(dType)) {
                            textBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(getStr(d, "text"));
                            blocks.computeIfAbsent(idx, k -> {
                                JsonObject o = new JsonObject();
                                o.addProperty("type", "text");
                                return o;
                            });
                        } else if ("thinking_delta".equals(dType)) {
                            thinkBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(getStr(d, "thinking"));
                            blocks.computeIfAbsent(idx, k -> {
                                JsonObject o = new JsonObject();
                                o.addProperty("type", "thinking");
                                return o;
                            });
                        } else if ("input_json_delta".equals(dType)) {
                            jsonBufs.computeIfAbsent(idx, k -> new StringBuilder()).append(getStr(d, "partial_json"));
                        }
                    }
                }
                JsonArray content = new JsonArray();
                for (Map.Entry<Integer, JsonObject> e : blocks.entrySet()) {
                    int idx = e.getKey();
                    JsonObject blk = e.getValue();
                    String bType = getStr(blk, "type");
                    if ("text".equals(bType) && textBufs.containsKey(idx)) {
                        blk.addProperty("text", textBufs.get(idx).toString());
                    } else if ("thinking".equals(bType) && thinkBufs.containsKey(idx)) {
                        blk.addProperty("thinking", thinkBufs.get(idx).toString());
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
                return GSON.toJson(res);
            }
            case GEMINI_NATIVE: {
                JsonArray parts = new JsonArray();
                JsonObject usageMeta = null;
                for (JsonObject ev : events) {
                    if (ev.has("candidates") && ev.get("candidates").isJsonArray()) {
                        JsonArray cands = ev.getAsJsonArray("candidates");
                        if (cands.size() > 0 && cands.get(0).isJsonObject()) {
                            JsonObject content = cands.get(0).getAsJsonObject().getAsJsonObject("content");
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
                return GSON.toJson(res);
            }
            case OPENAI_RESPONSES:
            default: {
                JsonObject completed = null;
                JsonArray outputItems = new JsonArray();
                StringBuilder textAcc = new StringBuilder();
                StringBuilder thinkAcc = new StringBuilder();
                for (JsonObject ev : events) {
                    String type = getStr(ev, "type");
                    if (("response.completed".equals(type) || "response.done".equals(type))
                            && ev.has("response") && ev.get("response").isJsonObject()) {
                        completed = ev.getAsJsonObject("response");
                    } else if ("response.output_item.done".equals(type)
                            && ev.has("item") && ev.get("item").isJsonObject()) {
                        outputItems.add(ev.getAsJsonObject("item").deepCopy());
                    } else if ("response.output_text.delta".equals(type)) {
                        textAcc.append(getStr(ev, "delta"));
                    } else if ("response.reasoning_summary_text.delta".equals(type)
                            || "response.reasoning_text.delta".equals(type)) {
                        thinkAcc.append(getStr(ev, "delta"));
                    }
                }
                if (completed != null) {
                    return GSON.toJson(completed);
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
                return GSON.toJson(synthesized);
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
                    String type = getStr(obj, "type");
                    if ("content_block_delta".equals(type) && obj.has("delta") && obj.get("delta").isJsonObject()) {
                        JsonObject delta = obj.getAsJsonObject("delta");
                        String dType = getStr(delta, "type");
                        if ("text_delta".equals(dType)) {
                            return new SseDelta(getStr(delta, "text"), "");
                        }
                        if ("thinking_delta".equals(dType)) {
                            return new SseDelta("", getStr(delta, "thinking"));
                        }
                    }
                    if ("message_start".equals(type)
                            && obj.has("message") && obj.get("message").isJsonObject()) {
                        JsonObject msg = obj.getAsJsonObject("message");
                        if (msg.has("usage") && msg.get("usage").isJsonObject()) {
                            return new SseDelta("", "", getInt(msg.getAsJsonObject("usage"), "input_tokens"), 0);
                        }
                    }
                    if ("message_delta".equals(type)
                            && obj.has("usage") && obj.get("usage").isJsonObject()) {
                        return new SseDelta("", "", 0, getInt(obj.getAsJsonObject("usage"), "output_tokens"));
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
                            JsonObject content = cands.get(0).getAsJsonObject().getAsJsonObject("content");
                            if (content != null && content.has("parts") && content.get("parts").isJsonArray()) {
                                for (JsonElement pEl : content.getAsJsonArray("parts")) {
                                    if (!pEl.isJsonObject()) continue;
                                    JsonObject part = pEl.getAsJsonObject();
                                    boolean isThought = part.has("thought") && part.get("thought").isJsonPrimitive()
                                            && part.get("thought").getAsBoolean();
                                    if (isThought) t.append(getStr(part, "text"));
                                    else c.append(getStr(part, "text"));
                                }
                            }
                        }
                    }
                    if (obj.has("usageMetadata") && obj.get("usageMetadata").isJsonObject()) {
                        JsonObject u = obj.getAsJsonObject("usageMetadata");
                        pTok = getInt(u, "promptTokenCount");
                        cTok = getInt(u, "candidatesTokenCount");
                    }
                    if (c.length() > 0 || t.length() > 0 || pTok > 0 || cTok > 0) {
                        return new SseDelta(c.toString(), t.toString(), pTok, cTok);
                    }
                    return null;
                }
                case OPENAI_RESPONSES:
                default: {
                    String type = getStr(obj, "type");
                    if ("response.output_text.delta".equals(type)) {
                        return new SseDelta(getStr(obj, "delta"), "");
                    }
                    if ("response.reasoning_summary_text.delta".equals(type)
                            || "response.reasoning_text.delta".equals(type)) {
                        return new SseDelta("", getStr(obj, "delta"));
                    }
                    if (("response.completed".equals(type) || "response.done".equals(type))
                            && obj.has("response") && obj.get("response").isJsonObject()) {
                        JsonObject r = obj.getAsJsonObject("response");
                        if (r.has("usage") && r.get("usage").isJsonObject()) {
                            JsonObject u = r.getAsJsonObject("usage");
                            return new SseDelta("", "", getInt(u, "input_tokens"), getInt(u, "output_tokens"));
                        }
                    }
                    return null;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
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
        if (isStreamRequiredError(errorBody)) return false;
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

    private static String formatHttpError(int code, String body) {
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

    private static String getStr(JsonObject obj, String field) {
        if (obj == null || !obj.has(field)) return "";
        JsonElement el = obj.get(field);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString() : "";
    }

    private static int getInt(JsonObject obj, String field) {
        if (obj == null || !obj.has(field)) return 0;
        JsonElement el = obj.get(field);
        try {
            return (el != null && el.isJsonPrimitive()) ? el.getAsInt() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean getBool(JsonObject obj, String field) {
        if (obj == null || !obj.has(field)) return false;
        JsonElement el = obj.get(field);
        try {
            return el != null && el.isJsonPrimitive() && el.getAsBoolean();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
