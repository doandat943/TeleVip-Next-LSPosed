package com.magiii.televipnext.features.ai.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Test;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiHttpPipelineTest {

    private interface MockHandler {
        void handle(HttpRequest req, OutputStream rawOut) throws Exception;
    }

    private static final class HttpRequest {
        final Map<String, String> headers;
        final String body;

        HttpRequest(Map<String, String> headers, String body) {
            this.headers = headers;
            this.body = body;
        }
    }

    private static final class LocalHttpServer {
        final ServerSocket serverSocket;
        final int port;
        final List<Socket> openSockets = Collections.synchronizedList(new ArrayList<>());
        volatile boolean closed = false;

        LocalHttpServer(MockHandler handler) throws IOException {
            this.serverSocket = new ServerSocket(0, 16, InetAddress.getLoopbackAddress());
            this.port = serverSocket.getLocalPort();
            Thread acceptThread = new Thread(() -> {
                while (!closed) {
                    try {
                        Socket s = serverSocket.accept();
                        openSockets.add(s);
                        Thread worker = new Thread(() -> {
                            try (Socket sock = s;
                                 InputStream in = new BufferedInputStream(sock.getInputStream());
                                 OutputStream out = sock.getOutputStream()) {
                                HttpRequest req = readRequest(in);
                                if (req != null) {
                                    handler.handle(req, out);
                                }
                            } catch (Throwable ignored) {
                            } finally {
                                openSockets.remove(s);
                            }
                        }, "ai-http-test-worker");
                        worker.setDaemon(true);
                        worker.start();
                    } catch (IOException ignored) {
                        if (closed) break;
                    }
                }
            }, "ai-http-test-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
        }

        void stop() {
            closed = true;
            try {
                serverSocket.close();
            } catch (IOException ignored) {}
            synchronized (openSockets) {
                for (Socket s : new ArrayList<>(openSockets)) {
                    try {
                        s.close();
                    } catch (IOException ignored) {}
                }
                openSockets.clear();
            }
        }
    }

    private final List<LocalHttpServer> startedServers = new ArrayList<>();

    @After
    public void cleanup() {
        for (LocalHttpServer s : startedServers) {
            s.stop();
        }
        startedServers.clear();
        AiHttpClient.OPTIONAL_PARAM_REJECTED.clear();
        AiHttpClient.STREAM_OPTIONS_REJECTED.clear();
        AiConfig.resetForTests(null);
    }

    private LocalHttpServer startServer(MockHandler handler) throws IOException {
        LocalHttpServer server = new LocalHttpServer(handler);
        startedServers.add(server);
        return server;
    }

    private static HttpRequest readRequest(InputStream in) throws IOException {
        ByteArrayOutputStream headerBuf = new ByteArrayOutputStream();
        int prev3 = 0, prev2 = 0, prev1 = 0, b;
        while ((b = in.read()) != -1) {
            headerBuf.write(b);
            if (prev3 == '\r' && prev2 == '\n' && prev1 == '\r' && b == '\n') {
                break;
            }
            prev3 = prev2;
            prev2 = prev1;
            prev1 = b;
        }
        if (headerBuf.size() == 0) return null;
        String headerText = headerBuf.toString(StandardCharsets.ISO_8859_1.name());
        String[] lines = headerText.split("\r\n");
        Map<String, String> headers = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) {
                headers.put(
                        lines[i].substring(0, colon).trim().toLowerCase(Locale.US),
                        lines[i].substring(colon + 1).trim());
            }
        }
        int contentLength = 0;
        String cl = headers.get("content-length");
        if (cl != null && !cl.isEmpty()) {
            contentLength = Integer.parseInt(cl);
        }
        byte[] bodyBytes = new byte[Math.max(0, contentLength)];
        int offset = 0;
        while (offset < bodyBytes.length) {
            int read = in.read(bodyBytes, offset, bodyBytes.length - offset);
            if (read == -1) break;
            offset += read;
        }
        return new HttpRequest(headers, new String(bodyBytes, 0, offset, StandardCharsets.UTF_8));
    }

    private static void writeResponse(OutputStream out, int status, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String header = "HTTP/1.1 " + status + " OK\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.ISO_8859_1));
        out.write(bytes);
        out.flush();
    }

    private static AiResolvedModel buildResolvedModel(
            LocalHttpServer server, String apiKeys, Float temperature) {
        AiProvider p = AiProvider.createBlank("local-test", AiProtocol.OPENAI_CHAT_COMPLETIONS);
        p.name = "LocalMock";
        p.baseUrl = "http://127.0.0.1:" + server.port + "/v1";
        p.apiKeys = apiKeys;
        AiModelEntry m = AiModelEntry.create("gpt-test");
        m.temperature = temperature;
        p.upsertModel(m);
        p.normalize();
        return new AiResolvedModel(p, m);
    }

    @Test
    public void sseStreamingEmitsThinkingDeltasAndCompletes() throws Exception {
        LocalHttpServer server = startServer((req, out) -> {
            String sse = ""
                    + "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"plan \"}}]}\n\n"
                    + "data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n"
                    + "data: {\"choices\":[{\"delta\":{\"content\":\"world\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":4}}\n\n"
                    + "data: [DONE]\n";
            writeResponse(out, 200, "text/event-stream; charset=utf-8", sse);
        });

        AiResolvedModel model = buildResolvedModel(server, "sk-test", null);
        AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("hi").build();

        StringBuilder thinking = new StringBuilder();
        StringBuilder deltas = new StringBuilder();
        AtomicReference<AiResponse> completed = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        AiHttpClient.stream(req, new AiStreamListener() {
            @Override
            public void onThinking(String thoughtDelta) {
                thinking.append(thoughtDelta);
            }

            @Override
            public void onDelta(String textDelta) {
                deltas.append(textDelta);
            }

            @Override
            public void onComplete(AiResponse response) {
                completed.set(response);
                latch.countDown();
            }

            @Override
            public void onError(Throwable t) {
                error.set(t);
                latch.countDown();
            }
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS));
        assertNull(error.get());
        assertNotNull(completed.get());
        assertEquals("plan", thinking.toString().trim());
        assertEquals("Hello world", deltas.toString());
        assertEquals("Hello world", completed.get().text);
        assertEquals(10, completed.get().promptTokens);
        assertEquals(4, completed.get().completionTokens);
    }

    @Test
    public void nonSseJsonResponseWithinStreamFallsBackAndEmitsDelta() throws Exception {
        LocalHttpServer server = startServer((req, out) -> {
            String json = "{\"choices\":[{\"message\":{\"reasoning_content\":\"hmm\",\"content\":\"NonSSE answer\"}}],"
                    + "\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":2}}";
            writeResponse(out, 200, "application/json", json);
        });

        AiResolvedModel model = buildResolvedModel(server, "sk-test", null);
        AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("hi").build();

        List<String> events = new CopyOnWriteArrayList<>();
        AtomicReference<AiResponse> completed = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        AiHttpClient.stream(req, new AiStreamListener() {
            @Override
            public void onThinking(String thoughtDelta) {
                events.add("think:" + thoughtDelta);
            }

            @Override
            public void onDelta(String textDelta) {
                events.add("delta:" + textDelta);
            }

            @Override
            public void onComplete(AiResponse response) {
                completed.set(response);
                latch.countDown();
            }

            @Override
            public void onError(Throwable t) {
                latch.countDown();
            }
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS));
        assertNotNull(completed.get());
        assertEquals("NonSSE answer", completed.get().text);
        assertTrue(events.contains("think:hmm"));
        assertTrue(events.contains("delta:NonSSE answer"));
    }

    @Test
    public void adaptiveHttp400RetryDropsRejectedOptionalParamsAndCachesPair() throws Exception {
        List<JsonObject> bodies = new CopyOnWriteArrayList<>();
        LocalHttpServer server = startServer((req, out) -> {
            JsonObject reqBody = JsonParser.parseString(req.body).getAsJsonObject();
            bodies.add(reqBody);
            if (reqBody.has("temperature")) {
                writeResponse(out, 400, "application/json",
                        "{\"error\":{\"message\":\"Unsupported parameter: temperature\"}}");
                return;
            }
            writeResponse(out, 200, "application/json",
                    "{\"choices\":[{\"message\":{\"content\":\"OK without temp\"}}]}");
        });

        AiResolvedModel model = buildResolvedModel(server, "sk-test", 0.7f);
        AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("hi").build();

        AiResponse first = AiHttpClient.execute(req);
        assertEquals("OK without temp", first.text);
        assertEquals(2, bodies.size());
        assertTrue(bodies.get(0).has("temperature"));
        assertFalse(bodies.get(1).has("temperature"));

        AiResponse second = AiHttpClient.execute(req);
        assertEquals("OK without temp", second.text);
        assertEquals(3, bodies.size());
        assertFalse(bodies.get(2).has("temperature"));
    }

    @Test
    public void multiKeyFailoverRotatesAfterHttp401() throws Exception {
        List<String> authHeaders = new CopyOnWriteArrayList<>();
        AtomicInteger callNum = new AtomicInteger(0);
        LocalHttpServer server = startServer((req, out) -> {
            authHeaders.add(req.headers.get("authorization"));
            if (callNum.getAndIncrement() == 0) {
                writeResponse(out, 401, "application/json",
                        "{\"error\":{\"message\":\"Invalid key\"}}");
                return;
            }
            writeResponse(out, 200, "application/json",
                    "{\"choices\":[{\"message\":{\"content\":\"Failover ok\"}}]}");
        });

        AiResolvedModel model = buildResolvedModel(server, "sk-first,sk-second", null);
        AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("hi").build();

        AiResponse res = AiHttpClient.execute(req);
        assertEquals("Failover ok", res.text);
        assertEquals(2, authHeaders.size());
        assertNotEquals(authHeaders.get(0), authHeaders.get(1));
    }

    @Test
    public void toolCallingLoopExecutesToolsAndEnforcesMaxToolRounds() throws Exception {
        AtomicInteger turn = new AtomicInteger(0);
        LocalHttpServer serverA = startServer((req, out) -> {
            if (turn.getAndIncrement() == 0) {
                writeResponse(out, 200, "application/json",
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\","
                                + "\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\","
                                + "\"function\":{\"name\":\"lookup\",\"arguments\":\"{\\\"q\\\":\\\"hi\\\"}\"}}]}}]}");
                return;
            }
            writeResponse(out, 200, "application/json",
                    "{\"choices\":[{\"message\":{\"content\":\"Result: world\"}}]}");
        });

        AiResolvedModel modelA = buildResolvedModel(serverA, "sk-test", null);
        AiRequest reqA = AiRequest.builder().model(modelA).allowFallback(false).userText("run tool").build();
        List<AiToolDefinition> tools = Collections.singletonList(
                new AiToolDefinition("lookup", "Looks up", "{\"type\":\"object\",\"properties\":{\"q\":{\"type\":\"string\"}}}"));

        List<AiToolStepEvent.Status> statuses = new CopyOnWriteArrayList<>();
        AtomicReference<AiResponse> finalResA = new AtomicReference<>();
        CountDownLatch latchA = new CountDownLatch(1);
        AiHttpClient.streamWithTools(reqA, tools, (name, args, handle) -> {
            assertEquals("lookup", name);
            assertTrue(args.contains("hi"));
            return "world";
        }, new AiStreamListener() {
            @Override
            public void onToolStep(AiToolStepEvent step) {
                statuses.add(step.status);
            }

            @Override
            public void onDelta(String textDelta) {}

            @Override
            public void onComplete(AiResponse response) {
                finalResA.set(response);
                latchA.countDown();
            }

            @Override
            public void onError(Throwable error) {
                latchA.countDown();
            }
        });

        assertTrue(latchA.await(10, TimeUnit.SECONDS));
        assertNotNull(finalResA.get());
        assertEquals("Result: world", finalResA.get().text);
        assertEquals(2, statuses.size());
        assertEquals(AiToolStepEvent.Status.RUNNING, statuses.get(0));
        assertEquals(AiToolStepEvent.Status.DONE, statuses.get(1));

        AtomicInteger roundCount = new AtomicInteger(0);
        List<Boolean> hadToolsField = new CopyOnWriteArrayList<>();
        LocalHttpServer serverB = startServer((req, out) -> {
            JsonObject reqBody = JsonParser.parseString(req.body).getAsJsonObject();
            JsonElement tEl = reqBody.get("tools");
            hadToolsField.add(tEl != null && tEl.isJsonArray());
            if (roundCount.getAndIncrement() < AiHttpClient.MAX_TOOL_ROUNDS) {
                writeResponse(out, 200, "application/json",
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\","
                                + "\"tool_calls\":[{\"id\":\"c_loop\",\"type\":\"function\","
                                + "\"function\":{\"name\":\"lookup\",\"arguments\":\"{}\"}}]}}]}");
                return;
            }
            writeResponse(out, 200, "application/json",
                    "{\"choices\":[{\"message\":{\"content\":\"Forced final synthesis\"}}]}");
        });

        AiResolvedModel modelB = buildResolvedModel(serverB, "sk-test", null);
        AiRequest reqB = AiRequest.builder().model(modelB).allowFallback(false).userText("loop").build();
        AtomicReference<AiResponse> finalResB = new AtomicReference<>();
        CountDownLatch latchB = new CountDownLatch(1);
        AiHttpClient.streamWithTools(reqB, tools, (name, args, handle) -> "step", new AiStreamListener() {
            @Override
            public void onDelta(String textDelta) {}

            @Override
            public void onComplete(AiResponse response) {
                finalResB.set(response);
                latchB.countDown();
            }

            @Override
            public void onError(Throwable error) {
                latchB.countDown();
            }
        });

        assertTrue(latchB.await(10, TimeUnit.SECONDS));
        assertNotNull(finalResB.get());
        assertEquals("Forced final synthesis", finalResB.get().text);
        assertEquals(AiHttpClient.MAX_TOOL_ROUNDS + 1, hadToolsField.size());
        for (int i = 0; i < AiHttpClient.MAX_TOOL_ROUNDS; i++) {
            assertTrue(hadToolsField.get(i));
        }
        assertFalse(hadToolsField.get(AiHttpClient.MAX_TOOL_ROUNDS));
    }

    @Test
    public void midStreamCancellationAbortsAndSuppressesCompletionCallbacks() throws Exception {
        CountDownLatch firstDeltaReceived = new CountDownLatch(1);
        CountDownLatch cancelledLatch = new CountDownLatch(1);
        CountDownLatch finishedOnServer = new CountDownLatch(1);

        LocalHttpServer server = startServer((req, out) -> {
            String header = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: text/event-stream; charset=utf-8\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.ISO_8859_1));
            out.write("data: {\"choices\":[{\"delta\":{\"content\":\"first \"}}]}\n\n"
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
            try {
                cancelledLatch.await(5, TimeUnit.SECONDS);
                out.write("data: {\"choices\":[{\"delta\":{\"content\":\"second\"}}]}\n\n"
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (Throwable ignored) {
            } finally {
                finishedOnServer.countDown();
            }
        });

        AiResolvedModel model = buildResolvedModel(server, "sk-test", null);
        AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("cancel me").build();

        AtomicInteger callbackAfterCancel = new AtomicInteger(0);
        AtomicReference<AiCallHandle> handleRef = new AtomicReference<>();
        AiCallHandle handle = AiHttpClient.stream(req, new AiStreamListener() {
            @Override
            public void onDelta(String textDelta) {
                if (handleRef.get() != null && handleRef.get().isCancelled()) {
                    callbackAfterCancel.incrementAndGet();
                } else {
                    firstDeltaReceived.countDown();
                }
            }

            @Override
            public void onComplete(AiResponse response) {
                callbackAfterCancel.incrementAndGet();
            }

            @Override
            public void onError(Throwable error) {
                callbackAfterCancel.incrementAndGet();
            }
        });
        handleRef.set(handle);

        assertTrue(firstDeltaReceived.await(10, TimeUnit.SECONDS));
        handle.cancel();
        assertTrue(handle.isCancelled());
        cancelledLatch.countDown();
        assertTrue(finishedOnServer.await(10, TimeUnit.SECONDS));
        Thread.sleep(100L);
        assertEquals(0, callbackAfterCancel.get());
    }

    @Test
    public void http403StreamRequiredFallsBackToSseWithoutKeyFailoverPoisoning() throws Exception {
        String[] errorBodies = {
                "{\"error\":{\"message\":\"Stream must be set to true\"}}",
                "{\"error\":{\"message\":\"仅支持流式请求，请使用流式 (\\\"stream\\\": true)\"}}",
                "{\"detail\":\"Unsupported non-stream endpoint; must stream (streaming only)\"}"
        };

        for (int i = 0; i < errorBodies.length; i++) {
            final int caseIdx = i;
            final String errBody = errorBodies[i];
            List<String> authHeaders = new CopyOnWriteArrayList<>();
            List<Boolean> streamFlags = new CopyOnWriteArrayList<>();
            LocalHttpServer server = startServer((req, out) -> {
                authHeaders.add(req.headers.get("authorization"));
                JsonObject reqBody = JsonParser.parseString(req.body).getAsJsonObject();
                boolean isStream = reqBody.has("stream") && reqBody.get("stream").getAsBoolean();
                streamFlags.add(isStream);
                if (!isStream) {
                    writeResponse(out, 403, "application/json", errBody);
                    return;
                }
                String sse = ""
                        + "data: {\"choices\":[{\"delta\":{\"content\":\"Stream 403 ok \"}}]}\n\n"
                        + "data: {\"choices\":[{\"delta\":{\"content\":\"#" + caseIdx + "\"}}]}\n\n"
                        + "data: [DONE]\n";
                writeResponse(out, 200, "text/event-stream; charset=utf-8", sse);
            });

            AiResolvedModel model = buildResolvedModel(server, "sk-first,sk-second", 0.5f);
            AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("hi").build();

            AiResponse res = AiHttpClient.execute(req);
            assertEquals("Stream 403 ok #" + i, res.text);
            assertEquals(2, authHeaders.size());
            assertEquals(authHeaders.get(0), authHeaders.get(1));
            assertFalse(streamFlags.get(0));
            assertTrue(streamFlags.get(1));
            assertTrue(AiHttpClient.OPTIONAL_PARAM_REJECTED.isEmpty());

            AiHttpClient.HttpStatusException unrecovered = new AiHttpClient.HttpStatusException(
                    403, "HTTP 403", errBody, model.getProviderId());
            assertFalse(unrecovered.isAuthError());
            assertFalse(AiHttpClient.shouldRetryWithNextKey(unrecovered));
            assertFalse(AiHttpClient.shouldFailoverToFallbackModel(unrecovered));
        }
    }

    @Test
    public void toolLoopStreamsLiveDeltasAndSeparatesStreamOptionsError() throws Exception {
        List<Boolean> sawStreamFlag = new CopyOnWriteArrayList<>();
        List<String> stepOutputs = new CopyOnWriteArrayList<>();
        List<String> streamedChunks = new CopyOnWriteArrayList<>();
        AtomicInteger round = new AtomicInteger(0);
        LocalHttpServer server = startServer((req, out) -> {
            JsonObject reqBody = JsonParser.parseString(req.body).getAsJsonObject();
            boolean isStream = reqBody.has("stream") && reqBody.get("stream").getAsBoolean();
            sawStreamFlag.add(isStream);
            if (!isStream) {
                writeResponse(out, 403, "application/json", "{\"error\":{\"message\":\"Stream must be set to true\"}}");
                return;
            }
            if (reqBody.has("stream_options")) {
                writeResponse(out, 400, "application/json", "{\"error\":{\"message\":\"Unknown field: stream_options\"}}");
                return;
            }
            if (round.getAndIncrement() == 0) {
                String toolSse = ""
                        + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_live\","
                        + "\"type\":\"function\",\"function\":{\"name\":\"lookup\",\"arguments\":\"{\\\"q\\\":\\\"ok\\\"}\"}}]}}]}\n\n"
                        + "data: [DONE]\n";
                writeResponse(out, 200, "text/event-stream; charset=utf-8", toolSse);
                return;
            }
            // Verify temperature was NOT poisoned by stream_options rejection!
            assertTrue("temperature must survive stream_options rejection", reqBody.has("temperature"));
            String finalSse = ""
                    + "data: {\"choices\":[{\"delta\":{\"content\":\"Streamed \"}}]}\n\n"
                    + "data: {\"choices\":[{\"delta\":{\"content\":\"live tool answer\"}}]}\n\n"
                    + "data: [DONE]\n";
            writeResponse(out, 200, "text/event-stream; charset=utf-8", finalSse);
        });

        AiResolvedModel model = buildResolvedModel(server, "sk-tool-a", 0.6f);
        AiRequest req = AiRequest.builder().model(model).allowFallback(false).userText("run").build();
        List<AiToolDefinition> tools = Collections.singletonList(
                new AiToolDefinition("lookup", "Looks up", "{\"type\":\"object\",\"properties\":{\"q\":{\"type\":\"string\"}}}"));

        List<AiToolStepEvent.Status> statuses = new CopyOnWriteArrayList<>();
        AtomicReference<AiResponse> completed = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        AiToolLoopExecutor.streamWithTools(req, tools, (name, args, handle) -> "clean tool output", new AiStreamListener() {
            @Override
            public void onToolStep(AiToolStepEvent step) {
                statuses.add(step.status);
                if (step.status == AiToolStepEvent.Status.DONE) {
                    stepOutputs.add(step.outputText);
                }
            }

            @Override
            public void onDelta(String textDelta) {
                streamedChunks.add(textDelta);
            }

            @Override
            public void onComplete(AiResponse response) {
                completed.set(response);
                latch.countDown();
            }

            @Override
            public void onError(Throwable err) {
                error.set(err);
                latch.countDown();
            }
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS));
        assertNull(error.get());
        assertNotNull(completed.get());
        assertEquals("Streamed live tool answer", completed.get().text);
        assertEquals(2, statuses.size());
        assertEquals(AiToolStepEvent.Status.RUNNING, statuses.get(0));
        assertEquals(AiToolStepEvent.Status.DONE, statuses.get(1));
        assertEquals(Collections.singletonList("clean tool output"), stepOutputs);
        assertFalse(stepOutputs.get(0).contains("<msg_data_"));
        assertTrue("Expected incremental SSE chunks", streamedChunks.size() >= 2);
        for (Boolean f : sawStreamFlag) {
            assertTrue("Tool loop must always request stream=true", f);
        }
        assertTrue(AiHttpClient.OPTIONAL_PARAM_REJECTED.isEmpty());
        assertFalse(AiHttpClient.STREAM_OPTIONS_REJECTED.isEmpty());
    }

    @Test
    public void aiConfigResolvesDeepTranslateSlotWithDefaultFallbackAndExplicitRoute() {
        AiProvider p = AiProvider.createBlank("prov_tr", AiProtocol.OPENAI_RESPONSES);
        p.name = "TranslatorProv";
        p.apiKeys = "sk-tr";
        p.upsertModel(AiModelEntry.create("gpt-default", "GPT Default"));
        p.upsertModel(AiModelEntry.create("claude-deep", "Claude Deep"));

        AiConfig.State state = new AiConfig.State();
        state.providers.add(p);
        state.taskRoutes.put(AiTaskSlot.DEFAULT_CHAT.id, new AiModelRef("prov_tr", "gpt-default"));
        state.normalize();

        AiResolvedModel inherited = state.resolveModel(AiTaskSlot.DEEP_TRANSLATE);
        assertNotNull(inherited);
        assertEquals("gpt-default", inherited.getModelId());

        AiConfig.resetForTests(state);
        AiResolvedModel viaConfigInherited = AiConfig.resolveModel(AiTaskSlot.DEEP_TRANSLATE);
        assertNotNull(viaConfigInherited);
        assertEquals("gpt-default", viaConfigInherited.getModelId());

        state.taskRoutes.put(AiTaskSlot.DEEP_TRANSLATE.id, new AiModelRef("prov_tr", "claude-deep"));
        state.normalize();

        AiResolvedModel explicit = state.resolveModel(AiTaskSlot.DEEP_TRANSLATE);
        assertNotNull(explicit);
        assertEquals("claude-deep", explicit.getModelId());
        assertEquals("gpt-default", state.resolveModel(AiTaskSlot.FAST_TRANSLATE).getModelId());
    }
}
