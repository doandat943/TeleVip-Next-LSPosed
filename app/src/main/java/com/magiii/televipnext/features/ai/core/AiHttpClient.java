package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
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
 * Unified AI transport engine built on bundled OkHttp + Gson with multi-key rotation,
 * adaptive HTTP 400 recovery, cross-provider fallback failover, and live SSE streaming.
 */
public final class AiHttpClient {

    public static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    public static final String USER_AGENT = "TeleVip-Next/" + BuildConfig.VERSION_NAME;
    public static final int MAX_JSON_BODY_BYTES = 4 * 1024 * 1024;
    public static final int MAX_MODELS_BODY_BYTES = 16 * 1024 * 1024;
    public static final int MAX_SSE_LINE_BYTES = 512 * 1024;
    public static final int MAX_TOOL_ROUNDS = 4;

    private static final OkHttpClient BASE_HTTP = new OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build();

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

    static final ExecutorService STREAM_EXECUTOR = AiExecutors.stream();

    private static final ConcurrentHashMap<String, AtomicInteger> KEY_COUNTERS = new ConcurrentHashMap<>();
    static final Set<String> OPTIONAL_PARAM_REJECTED = ConcurrentHashMap.newKeySet();
    static final Set<String> STREAM_OPTIONS_REJECTED = ConcurrentHashMap.newKeySet();

    private static final Object BATCH_LOCK = new Object();
    private static int activeBatchInFlight = 0;

    public static final class HttpStatusException extends IOException {
        public final int statusCode;
        public final String responseBody;
        public final String providerId;

        public HttpStatusException(int statusCode, String message, String responseBody, String providerId) {
            super(message);
            this.statusCode = statusCode;
            this.responseBody = responseBody != null ? responseBody : "";
            this.providerId = providerId != null ? providerId : "";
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

    @FunctionalInterface
    public interface ToolExecutor {
        String execute(String toolName, String argumentsJson, AiCallHandle handle) throws Exception;
    }

    @FunctionalInterface
    public interface KeyAttemptAction<T> {
        T run(String apiKey) throws IOException;
    }

    @FunctionalInterface
    interface AsyncModelRunner {
        void run(AiResolvedModel model, AiCallHandle handle, AtomicBoolean emittedAny,
                 long startNs, boolean usedFallback) throws IOException;
    }

    private AiHttpClient() {}

    public static OkHttpClient.Builder newBaseClientBuilder() {
        return BASE_HTTP.newBuilder();
    }

    public static OkHttpClient getAudioHttpClient() {
        return AUDIO_HTTP;
    }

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
            return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
        }
        if (source.request(limit + 1L)) {
            throw new IOException("SSE line exceeded " + limit + " byte limit");
        }
        long rem = source.getBuffer().size();
        if (rem == 0L) return null;
        String tail = source.readUtf8(rem);
        return tail.endsWith("\r") ? tail.substring(0, tail.length() - 1) : tail;
    }

    /**
     * Acquires a bounded concurrency permit respecting {@link AiConfig.State#maxConcurrency},
     * ideal for parallel whole-chat translation bursts.
     */
    public static AiResponse executeConcurrentlyLimited(AiRequest request) throws IOException {
        synchronized (BATCH_LOCK) {
            while (true) {
                int limit = Math.max(1, AiConfig.getState().maxConcurrency);
                if (activeBatchInFlight < limit) {
                    activeBatchInFlight++;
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
            synchronized (BATCH_LOCK) {
                activeBatchInFlight = Math.max(0, activeBatchInFlight - 1);
                BATCH_LOCK.notifyAll();
            }
        }
    }

    public static AiResponse execute(AiRequest request) throws IOException {
        return execute(request, null);
    }

    public static AiResponse execute(AiRequest request, AiCallHandle handle) throws IOException {
        long startNs = System.nanoTime();
        AiResolvedModel primary = resolveEffectiveModel(request);
        try {
            return executeWithModel(primary, request, handle, startNs);
        } catch (IOException primaryErr) {
            if (request.allowFallback && !isCancelled(handle) && shouldFailoverToFallbackModel(primaryErr)) {
                AiResolvedModel fallback = AiConfig.resolveFallbackModel(primary);
                if (canFailoverTo(primary, fallback, request)) {
                    try {
                        return executeWithModel(fallback, request, handle, startNs).withUsedFallback(true);
                    } catch (IOException fbErr) {
                        if (!isCancelled(handle)) recordFailureBreadcrumb(fallback, fbErr);
                        throw fbErr;
                    }
                }
            }
            if (!isCancelled(handle)) recordFailureBreadcrumb(primary, primaryErr);
            throw primaryErr;
        }
    }

    public static AiCallHandle stream(AiRequest request, AiStreamListener listener) {
        return runAsyncWithFailover(request, listener, (model, handle, emittedAny, startNs, usedFallback) -> {
            AiStreamListener tracking = createTrackingListener(listener, emittedAny);
            AiResponse res = streamWithModel(model, request, handle, tracking, startNs);
            if (!handle.isCancelled() && listener != null) {
                listener.onComplete(usedFallback ? res.withUsedFallback(true) : res);
            }
        });
    }

    public static AiCallHandle streamWithTools(
            AiRequest request,
            List<AiToolDefinition> tools,
            ToolExecutor executor,
            AiStreamListener listener) {
        return AiToolLoopExecutor.streamWithTools(request, tools, executor, listener);
    }

    static AiCallHandle runAsyncWithFailover(
            AiRequest request, AiStreamListener listener, AsyncModelRunner runner) {
        AiCallHandle handle = new AiCallHandle();
        STREAM_EXECUTOR.execute(() -> {
            long startNs = System.nanoTime();
            AiResolvedModel activeModel = null;
            try {
                AiResolvedModel primary = resolveEffectiveModel(request);
                activeModel = primary;
                AtomicBoolean emittedAny = new AtomicBoolean(false);
                try {
                    runner.run(primary, handle, emittedAny, startNs, false);
                } catch (IOException primaryErr) {
                    if (request.allowFallback
                            && !handle.isCancelled()
                            && !emittedAny.get()
                            && shouldFailoverToFallbackModel(primaryErr)) {
                        AiResolvedModel fallback = AiConfig.resolveFallbackModel(primary);
                        if (canFailoverTo(primary, fallback, request)) {
                            activeModel = fallback;
                            runner.run(fallback, handle, emittedAny, startNs, true);
                            return;
                        }
                    }
                    throw primaryErr;
                }
            } catch (Throwable err) {
                if (!handle.isCancelled()) {
                    recordFailureBreadcrumb(activeModel, err);
                    if (listener != null) listener.onError(err);
                }
            }
        });
        return handle;
    }

    private static AiStreamListener createTrackingListener(
            AiStreamListener listener, AtomicBoolean emittedAny) {
        return new AiStreamListener() {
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
    }

    private static AiResponse executeWithModel(
            AiResolvedModel resolved,
            AiRequest request,
            AiCallHandle handle,
            long startNs) throws IOException {
        AiProtocol proto = resolved.resolveProtocol();
        String pairKey = optionalParamPairKey(resolved);
        boolean[] includeOptional = {!OPTIONAL_PARAM_REJECTED.contains(pairKey)};

        return executeWithKeyRotation(resolved.provider, handle, true, apiKey -> {
            try {
                return executeSingleNonStreaming(
                        resolved, proto, apiKey, request, includeOptional[0], handle, startNs);
            } catch (HttpStatusException hse) {
                if (hse.statusCode == 400 && includeOptional[0]
                        && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional[0] = false;
                    return executeSingleNonStreaming(
                            resolved, proto, apiKey, request, false, handle, startNs);
                }
                throw hse;
            }
        });
    }

    static AiResponse streamWithModel(
            AiResolvedModel resolved,
            AiRequest request,
            AiCallHandle handle,
            AiStreamListener listener,
            long startNs) throws IOException {
        AiProtocol proto = resolved.resolveProtocol();
        String pairKey = optionalParamPairKey(resolved);
        boolean[] includeOptional = {!OPTIONAL_PARAM_REJECTED.contains(pairKey)};
        boolean[] includeStreamOpts = {includeOptional[0] && !STREAM_OPTIONS_REJECTED.contains(pairKey)};

        return executeWithKeyRotation(resolved.provider, handle, true, apiKey -> {
            try {
                return AiSseStreamExecutor.executeSingleStreaming(
                        resolved, proto, apiKey, request, includeOptional[0], includeStreamOpts[0],
                        handle, listener, startNs);
            } catch (HttpStatusException hse) {
                if (hse.statusCode == 400 && includeStreamOpts[0]
                        && AiProtocolCodec.isStreamOptionsError(hse.responseBody)) {
                    STREAM_OPTIONS_REJECTED.add(pairKey);
                    includeStreamOpts[0] = false;
                    try {
                        return AiSseStreamExecutor.executeSingleStreaming(
                                resolved, proto, apiKey, request, includeOptional[0], false,
                                handle, listener, startNs);
                    } catch (HttpStatusException retryHse) {
                        hse = retryHse;
                    }
                }
                if (hse.statusCode == 400 && includeOptional[0]
                        && AiProtocolCodec.shouldRetryWithoutOptionalParams(hse.responseBody)) {
                    OPTIONAL_PARAM_REJECTED.add(pairKey);
                    includeOptional[0] = false;
                    includeStreamOpts[0] = false;
                    return AiSseStreamExecutor.executeSingleStreaming(
                            resolved, proto, apiKey, request, false, false,
                            handle, listener, startNs);
                }
                throw hse;
            }
        });
    }

    public static <T> T executeWithKeyRotation(
            AiProvider provider,
            AiCallHandle handle,
            boolean retryOn429,
            KeyAttemptAction<T> action) throws IOException {
        List<String> keyPool = resolveKeyAttempts(provider);
        int startIdx = nextKeyStartIndex(provider, keyPool.size());
        IOException lastErr = null;
        for (int attempt = 0; attempt < keyPool.size(); attempt++) {
            if (isCancelled(handle)) throw new IOException("Cancelled");
            String apiKey = keyPool.get((startIdx + attempt) % keyPool.size());
            try {
                return action.run(apiKey);
            } catch (HttpStatusException hse) {
                lastErr = hse;
                if (shouldRetryWithNextKey(hse) && attempt + 1 < keyPool.size()) continue;
                if (retryOn429 && hse.statusCode == 429 && attempt == keyPool.size() - 1) {
                    if (!sleepCancellable(1200L, handle)) throw new IOException("Cancelled");
                    return action.run(apiKey);
                }
                throw hse;
            }
        }
        throw (lastErr != null ? lastErr : new IOException("AI request failed"));
    }

    public static List<AiModelEntry> fetchModels(AiProvider rawProvider) throws IOException {
        if (rawProvider == null) throw new IOException("No AI provider provided");
        AiProvider provider = rawProvider.copy();
        provider.normalize();
        AiProtocol proto = provider.resolveProtocol();
        String url = AiProtocolCodec.buildModelsEndpointUrl(provider.baseUrl, proto);

        return executeWithKeyRotation(provider, null, false, apiKey -> {
            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .get();
            applyAuthHeaders(rb, proto, apiKey);
            applyExtraHeaders(rb, provider.extraHeadersJson);

            try (Response resp = QUICK_HTTP.newCall(rb.build()).execute()) {
                String body = readBoundedBody(resp.body(), MAX_MODELS_BODY_BYTES);
                if (!resp.isSuccessful()) {
                    throw new HttpStatusException(
                            resp.code(), AiProtocolCodec.formatHttpError(resp.code(), body), body, provider.id);
                }
                return AiProtocolCodec.parseModelEntriesResponse(body, proto);
            }
        });
    }

    public static TestResult testConnection(AiProvider rawProvider) {
        long startNs = System.nanoTime();
        try {
            if (rawProvider == null) {
                return new TestResult(false, 1L, "", "No AI provider configured");
            }
            AiProvider provider = rawProvider.copy();
            provider.normalize();
            List<AiModelEntry> enabled = provider.getEnabledModels();
            if (enabled.isEmpty()) {
                List<AiModelEntry> discovered = fetchModels(provider);
                long elapsed = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                return new TestResult(true, elapsed, discovered.size() + " models", "");
            }

            AiResolvedModel resolved = new AiResolvedModel(provider, enabled.get(0));
            AiResponse resp = execute(AiRequest.builder()
                    .model(resolved)
                    .systemPrompt("Reply with only: OK")
                    .userText("Ping")
                    .quickTimeout(true)
                    .allowFallback(false)
                    .build());
            long elapsed = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
            return new TestResult(true, elapsed, resp.text.trim(), "");
        } catch (Throwable t) {
            long elapsed = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
            return new TestResult(false, elapsed, "", t.getMessage() != null ? t.getMessage() : "Connection failed");
        }
    }

    // -------------------------------------------------------------------------
    // Request building, auth & error classification helpers
    // -------------------------------------------------------------------------

    static Request buildJsonPostRequest(
            String url,
            JsonObject payload,
            AiProtocol proto,
            String apiKey,
            String extraHeadersJson,
            boolean acceptSse) {
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .post(RequestBody.create(AiProtocolCodec.GSON.toJson(payload), JSON_MEDIA));
        if (acceptSse) rb.header("Accept", "text/event-stream");
        applyAuthHeaders(rb, proto, apiKey);
        applyExtraHeaders(rb, extraHeadersJson);
        return rb.build();
    }

    private static AiResponse executeSingleNonStreaming(
            AiResolvedModel resolved,
            AiProtocol proto,
            String apiKey,
            AiRequest req,
            boolean includeOptional,
            AiCallHandle handle,
            long startNs) throws IOException {
        String url = AiProtocolCodec.buildCompletionEndpointUrl(
                resolved.getBaseUrl(), proto, resolved.getModelId(), false);
        JsonObject payload = AiProtocolCodec.buildRequestBody(resolved, proto, req, false, includeOptional);
        Request httpReq = buildJsonPostRequest(
                url, payload, proto, apiKey, resolved.getExtraHeadersJson(), false);

        OkHttpClient client = req.quickTimeout ? QUICK_HTTP : STREAM_HTTP;
        Call call = client.newCall(httpReq);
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
                        resp.code(), AiProtocolCodec.formatHttpError(resp.code(), rawBody),
                        rawBody, resolved.getProviderId());
            }
            long elapsed = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            return AiSseParser.parseNonStreamingResponse(rawBody, proto, resolved, elapsed);
        }
    }

    static boolean isCancelled(AiCallHandle handle) {
        return handle != null && handle.isCancelled();
    }

    static AiResolvedModel resolveEffectiveModel(AiRequest req) throws IOException {
        AiResolvedModel m = req.model != null ? req.model : AiConfig.resolveModel(req.taskSlot);
        if (m == null) {
            throw new IOException("No AI model configured. Open AI Settings to add a provider and model.");
        }
        if (!m.isReady()) {
            throw new IOException("API key required for " + m.getProviderName());
        }
        if (req.localOnly && !m.isLocalEndpoint()) {
            throw new IOException("Blocked by AI privacy guard: local endpoint required");
        }
        return m;
    }

    static boolean canFailoverTo(AiResolvedModel primary, AiResolvedModel fallback, AiRequest request) {
        if (fallback == null) return false;
        boolean mustStayLocal = (request != null && request.localOnly)
                || (primary != null && primary.isLocalEndpoint());
        return !mustStayLocal || fallback.isLocalEndpoint();
    }

    private static List<String> resolveKeyAttempts(AiProvider provider) throws IOException {
        List<String> pool = provider.getApiKeyPool();
        if (!pool.isEmpty()) return pool;
        if (provider.isLocalEndpoint()) return Collections.singletonList("");
        throw new IOException("API key required for " + provider.name);
    }

    public static int nextKeyStartIndex(AiProvider provider, int poolSize) {
        if (poolSize <= 1) return 0;
        String keyId = !AiModelUtil.safeTrim(provider.id).isEmpty() ? provider.id : provider.baseUrl;
        AtomicInteger counter = KEY_COUNTERS.computeIfAbsent(keyId, k -> new AtomicInteger(0));
        return Math.floorMod(counter.getAndIncrement(), poolSize);
    }

    static boolean shouldRetryWithNextKey(HttpStatusException hse) {
        return hse != null
                && (hse.statusCode == 401 || hse.statusCode == 403 || hse.statusCode == 429)
                && !AiSseParser.isStreamRequiredHttpStatus(hse.statusCode, hse.responseBody);
    }

    static boolean shouldFailoverToFallbackModel(IOException err) {
        if (err == null) return false;
        if (err instanceof HttpStatusException) {
            HttpStatusException hse = (HttpStatusException) err;
            return hse.isAuthError() || hse.isRateLimitOrServer();
        }
        String msg = err.getMessage();
        return msg == null
                || (!"Cancelled".equalsIgnoreCase(msg)
                && !"Canceled".equalsIgnoreCase(msg)
                && !"AI request interrupted".equals(msg));
    }

    static String optionalParamPairKey(AiResolvedModel resolved) {
        return resolved.getBaseUrl() + "|" + resolved.getModelId();
    }

    public static void applyAuthHeaders(Request.Builder rb, AiProtocol proto, String apiKey) {
        if (proto == AiProtocol.ANTHROPIC) {
            rb.header("anthropic-version", ANTHROPIC_VERSION);
        }
        if (apiKey == null || apiKey.isEmpty()) return;
        switch (proto) {
            case ANTHROPIC:
                rb.header("x-api-key", apiKey);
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
        String trimmed = AiModelUtil.safeTrim(extraHeadersJson);
        if (trimmed.isEmpty() || AiKeyStore.isProtected(trimmed)) return;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) return;
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                if (e.getKey() != null && !e.getKey().trim().isEmpty()
                        && e.getValue() != null && e.getValue().isJsonPrimitive()) {
                    rb.header(e.getKey().trim(), e.getValue().getAsString());
                }
            }
        } catch (JsonParseException | IllegalArgumentException ignored) {}
    }

    private static void recordFailureBreadcrumb(AiResolvedModel resolved, Throwable err) {
        try {
            String proto = resolved != null ? resolved.resolveProtocol().name() : "AI";
            String detail = err instanceof HttpStatusException
                    ? (proto + " HTTP " + ((HttpStatusException) err).statusCode)
                    : (proto + " " + (err != null ? err.getClass().getSimpleName() : "Error"));
            DiagnosticLogBuffer.recordBreadcrumbDefault("AiHttpFail", detail);
        } catch (Throwable ignored) {}
    }

    private static boolean sleepCancellable(long totalMs, AiCallHandle handle) {
        long deadline = System.nanoTime() + totalMs * 1_000_000L;
        while (true) {
            if (isCancelled(handle)) return false;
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
