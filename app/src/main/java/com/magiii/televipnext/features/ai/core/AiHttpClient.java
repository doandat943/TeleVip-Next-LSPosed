package com.magiii.televipnext.features.ai.core;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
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

    static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    static final String USER_AGENT = "TeleVip-Next/" + BuildConfig.VERSION_NAME;
    public static final int MAX_JSON_BODY_BYTES = 4 * 1024 * 1024;
    public static final int MAX_MODELS_BODY_BYTES = 16 * 1024 * 1024;
    public static final int MAX_SSE_LINE_BYTES = 512 * 1024;

    static final Gson GSON = AiProtocolCodec.GSON;

    private static final OkHttpClient BASE_HTTP = new OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build();

    public static OkHttpClient.Builder newBaseClientBuilder() {
        return BASE_HTTP.newBuilder();
    }

    static final OkHttpClient QUICK_HTTP = BASE_HTTP.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build();

    static final OkHttpClient STREAM_HTTP = BASE_HTTP.newBuilder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .build();

    private static final OkHttpClient AUDIO_HTTP = BASE_HTTP.newBuilder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build();

    public static String readBoundedBody(ResponseBody body, int maxBytes) throws IOException {
        if (body == null) return "";
        int limit = Math.max(1, maxBytes);
        BufferedSource src = body.source();
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(limit, 8192));
        byte[] buf = new byte[8192];
        int total = 0;
        while (total < limit) {
            int read = src.read(buf, 0, Math.min(buf.length, limit - total));
            if (read == -1) break;
            out.write(buf, 0, read);
            total += read;
        }
        if (!src.exhausted()) {
            throw new IOException("Response body exceeded " + limit + " byte limit");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    public static String readBoundedUtf8Line(BufferedSource source, int maxBytes) throws IOException {
        if (source == null) return null;
        long limit = Math.max(1L, maxBytes);
        long nlIdx = source.indexOf((byte) '\n', 0L, limit + 1L);
        if (nlIdx >= 0L) {
            String line = source.readUtf8(nlIdx);
            source.skip(1L);
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            return line;
        }
        if (source.request(limit + 1L)) {
            throw new IOException("SSE line exceeded " + limit + " byte limit");
        }
        long rem = source.getBuffer().size();
        if (rem == 0L) return null;
        String tail = source.readUtf8(rem);
        if (tail.endsWith("\r")) {
            tail = tail.substring(0, tail.length() - 1);
        }
        return tail;
    }

    static final ExecutorService STREAM_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-stream");
        t.setDaemon(true);
        return t;
    });

    /** Per-provider round-robin counters for multi-key pools. */
    private static final ConcurrentHashMap<String, AtomicInteger> KEY_COUNTERS = new ConcurrentHashMap<>();

    /** Pairs of {@code baseUrl|model} known to reject optional params (temperature / reasoning / max_tokens). */
    static final Set<String> OPTIONAL_PARAM_REJECTED = ConcurrentHashMap.newKeySet();

    /** Pairs of {@code baseUrl|model} known to reject OpenAI Chat {@code stream_options} without poisoning other params. */
    static final Set<String> STREAM_OPTIONS_REJECTED = ConcurrentHashMap.newKeySet();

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
            return statusCode == 401
                    || (statusCode == 403 && !AiSseParser.isStreamRequiredError(responseBody));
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

    static void enforceLocalOnly(AiResolvedModel resolved, AiRequest request) throws IOException {
        if (request != null && request.localOnly && (resolved == null || !resolved.isLocalEndpoint())) {
            throw new IOException("Blocked by AI privacy guard: local endpoint required");
        }
    }

    static boolean canFailoverTo(AiResolvedModel primary, AiResolvedModel fallback, AiRequest request) {
        if (fallback == null) return false;
        boolean mustStayLocal = (request != null && request.localOnly)
                || (primary != null && primary.isLocalEndpoint());
        return !mustStayLocal || fallback.isLocalEndpoint();
    }

    public static AiResponse execute(AiRequest request, AiCallHandle handle) throws IOException {
        long startNs = System.nanoTime();
        AiResolvedModel primary = resolveEffectiveModel(request);
        enforceLocalOnly(primary, request);
        try {
            return executeWithModel(primary, request, handle, startNs);
        } catch (IOException primaryErr) {
            if (request.allowFallback
                    && (handle == null || !handle.isCancelled())
                    && shouldFailoverToFallbackModel(primaryErr)) {
                AiResolvedModel fallback = AiConfig.resolveFallbackModel(primary);
                if (canFailoverTo(primary, fallback, request)) {
                    try {
                        AiResponse fbRes = executeWithModel(fallback, request, handle, startNs);
                        return fbRes.withUsedFallback(true);
                    } catch (IOException fbErr) {
                        if (handle == null || !handle.isCancelled()) {
                            recordFailureBreadcrumb(fallback, fbErr);
                        }
                        throw fbErr;
                    }
                }
            }
            if (handle == null || !handle.isCancelled()) {
                recordFailureBreadcrumb(primary, primaryErr);
            }
            throw primaryErr;
        }
    }

    private static void recordFailureBreadcrumb(AiResolvedModel resolved, Throwable err) {
        try {
            String proto = resolved != null && resolved.resolveProtocol() != null
                    ? resolved.resolveProtocol().name() : "AI";
            String detail;
            if (err instanceof HttpStatusException) {
                detail = proto + " HTTP " + ((HttpStatusException) err).statusCode;
            } else {
                detail = proto + " " + (err != null ? err.getClass().getSimpleName() : "Error");
            }
            DiagnosticLogBuffer.recordBreadcrumbDefault("AiHttpFail", detail);
        } catch (Throwable ignored) {}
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
                        && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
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
                if (shouldRetryWithNextKey(hse) && attempt + 1 < keyPool.size()) {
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
            AiResolvedModel activeModel = null;
            try {
                AiResolvedModel primary = resolveEffectiveModel(request);
                activeModel = primary;
                enforceLocalOnly(primary, request);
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
                        if (canFailoverTo(primary, fallback, request)) {
                            activeModel = fallback;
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
                if (!handle.isCancelled()) {
                    recordFailureBreadcrumb(activeModel, err);
                    if (listener != null) {
                        listener.onError(err);
                    }
                }
            }
        });
        return handle;
    }

    static AiResponse streamWithModel(
            AiResolvedModel resolved,
            AiRequest request,
            AiCallHandle handle,
            AiStreamListener listener,
            long startNs) throws IOException {
        List<String> keyPool = resolveKeyAttempts(resolved.provider);
        AiProtocol proto = resolved.resolveProtocol();
        String pairKey = optionalParamPairKey(resolved);
        boolean includeOptional = !OPTIONAL_PARAM_REJECTED.contains(pairKey);
        boolean includeStreamOptions = includeOptional && !STREAM_OPTIONS_REJECTED.contains(pairKey);
        int startIdx = nextKeyStartIndex(resolved.provider, keyPool.size());

        IOException lastErr = null;
        for (int attempt = 0; attempt < keyPool.size(); attempt++) {
            if (handle.isCancelled()) {
                throw new IOException("Cancelled");
            }
            String apiKey = keyPool.get((startIdx + attempt) % keyPool.size());
            try {
                return AiSseStreamExecutor.executeSingleStreaming(
                        resolved, proto, apiKey, request, includeOptional, includeStreamOptions, handle, listener, startNs);
            } catch (HttpStatusException hse) {
                if (hse.statusCode == 400 && includeStreamOptions
                        && AiProtocolCodec.isStreamOptionsError(hse.responseBody)) {
                    STREAM_OPTIONS_REJECTED.add(pairKey);
                    includeStreamOptions = false;
                    try {
                        return AiSseStreamExecutor.executeSingleStreaming(
                                resolved, proto, apiKey, request, includeOptional, false, handle, listener, startNs);
                    } catch (IOException retryErr) {
                        lastErr = retryErr;
                        if (!(retryErr instanceof HttpStatusException)) throw retryErr;
                        hse = (HttpStatusException) retryErr;
                    }
                }
                if (hse.statusCode == 400 && includeOptional
                        && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional = false;
                    includeStreamOptions = false;
                    try {
                        return AiSseStreamExecutor.executeSingleStreaming(
                                resolved, proto, apiKey, request, false, false, handle, listener, startNs);
                    } catch (IOException retryErr) {
                        lastErr = retryErr;
                        if (!(retryErr instanceof HttpStatusException)) throw retryErr;
                        hse = (HttpStatusException) retryErr;
                    }
                }
                lastErr = hse;
                if (shouldRetryWithNextKey(hse) && attempt + 1 < keyPool.size()) {
                    continue;
                }
                if (hse.statusCode == 429 && attempt == keyPool.size() - 1) {
                    if (!sleepCancellable(1200L, handle)) {
                        throw new IOException("Cancelled");
                    }
                    return AiSseStreamExecutor.executeSingleStreaming(
                            resolved, proto, apiKey, request, includeOptional, includeStreamOptions, handle, listener, startNs);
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
        return AiToolLoopExecutor.streamWithTools(request, tools, executor, listener);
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
        String url = AiProtocolCodec.buildModelsEndpointUrl(provider.baseUrl, proto);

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
                String body = readBoundedBody(resp.body(), MAX_MODELS_BODY_BYTES);
                if (!resp.isSuccessful()) {
                    HttpStatusException hse = new HttpStatusException(
                            resp.code(), AiProtocolCodec.formatHttpError(resp.code(), body), body, provider.id, "");
                    lastErr = hse;
                    if (shouldRetryWithNextKey(hse) && attempt + 1 < keys.size()) {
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
        String url = AiProtocolCodec.buildCompletionEndpointUrl(resolved.getBaseUrl(), proto, resolved.getModelId(), false);
        JsonObject payload = AiProtocolCodec.buildRequestBody(resolved, proto, req, false, includeOptional);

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
            String rawBody = readBoundedBody(resp.body(), MAX_JSON_BODY_BYTES);
            if (!resp.isSuccessful()) {
                if (AiSseParser.isStreamRequiredHttpStatus(resp.code(), rawBody)) {
                    String pairKey = optionalParamPairKey(resolved);
                    boolean includeStreamOpts = includeOptional && !STREAM_OPTIONS_REJECTED.contains(pairKey);
                    return AiSseStreamExecutor.executeSingleStreaming(
                            resolved, proto, apiKey, req, includeOptional, includeStreamOpts, handle, null, startNs);
                }
                throw new HttpStatusException(
                        resp.code(),
                        AiProtocolCodec.formatHttpError(resp.code(), rawBody),
                        rawBody,
                        resolved.getProviderId(),
                        resolved.getModelId());
            }
            long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            return AiSseParser.parseNonStreamingResponse(rawBody, proto, resolved, elapsed);
        }
    }

    static boolean isCancelled(AiCallHandle handle) {
        return handle != null && handle.isCancelled();
    }

    // -------------------------------------------------------------------------
    // Auth, Headers, Key Pool & Error helpers
    // -------------------------------------------------------------------------

    static AiResolvedModel resolveEffectiveModel(AiRequest req) throws IOException {
        AiResolvedModel m = req.model != null ? req.model.copy() : AiConfig.resolveModel(req.taskSlot);
        if (m == null) {
            throw new IOException("No AI model configured. Open AI Settings to add a provider and model.");
        }
        if (!m.isReady()) {
            throw new IOException("API key required for " + m.getProviderName());
        }
        return m;
    }

    static List<String> resolveKeyAttempts(AiProvider provider) throws IOException {
        List<String> pool = provider.getApiKeyPool();
        if (!pool.isEmpty()) return pool;
        if (provider.isLocalEndpoint()) {
            return Collections.singletonList("");
        }
        throw new IOException("API key required for " + provider.name);
    }

    public static int nextKeyStartIndex(AiProvider provider, int poolSize) {
        if (poolSize <= 1) return 0;
        String keyId = provider.id != null && !provider.id.isEmpty() ? provider.id : provider.baseUrl;
        AtomicInteger counter = KEY_COUNTERS.computeIfAbsent(keyId, k -> new AtomicInteger(0));
        return Math.floorMod(counter.getAndIncrement(), poolSize);
    }

    static boolean isKeyFailoverStatus(int code) {
        return code == 401 || code == 403 || code == 429;
    }

    static boolean shouldRetryWithNextKey(HttpStatusException hse) {
        return hse != null
                && isKeyFailoverStatus(hse.statusCode)
                && !AiSseParser.isStreamRequiredHttpStatus(hse.statusCode, hse.responseBody);
    }

    static boolean shouldFailoverToFallbackModel(IOException err) {
        if (err == null) return false;
        if (err instanceof HttpStatusException) {
            HttpStatusException hse = (HttpStatusException) err;
            return hse.isAuthError() || hse.isRateLimitOrServer();
        }
        String msg = err.getMessage();
        if (msg != null
                && ("Cancelled".equalsIgnoreCase(msg)
                        || "Canceled".equalsIgnoreCase(msg)
                        || "AI request interrupted".equals(msg))) {
            return false;
        }
        return true;
    }

    static String optionalParamPairKey(AiResolvedModel resolved) {
        return resolved.getBaseUrl() + "|" + resolved.getModelId();
    }

    static void applyAuthHeaders(Request.Builder rb, AiProtocol proto, String apiKey) {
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
        if (extraHeadersJson == null || extraHeadersJson.trim().isEmpty()
                || AiKeyStore.isProtected(extraHeadersJson.trim())) {
            return;
        }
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

    static boolean sleepCancellable(long totalMs, AiCallHandle handle) {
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
