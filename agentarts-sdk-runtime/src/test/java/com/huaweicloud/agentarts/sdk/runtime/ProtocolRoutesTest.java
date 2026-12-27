package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import reactor.core.publisher.Flux;

import java.net.URI;
import java.net.http.*;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

class ProtocolRoutesTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private String base;

    private HttpResponse<String> request(String path, String body) throws Exception {
        var b =
                HttpRequest.newBuilder(URI.create(base + path))
                        .timeout(Duration.ofSeconds(5))
                        .header("Authorization", "Bearer fixture")
                        .header("x-hw-agentarts-session-id", "one")
                        .header("Content-Type", "application/json");
        if (body != null) b.POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void protocolRoutes() throws Exception {
        AgentArtsRuntimeApp app = new AgentArtsRuntimeApp(2);
        var calls = new AtomicInteger();
        Principal user = new Principal("tenant", "test");
        new AguiAgent(
                        "example",
                        new AguiAgent.MemoryStorage(),
                        (body, run) -> {
                            calls.incrementAndGet();
                            run.emitText("你好");
                            return null;
                        })
                .mount(app, rc -> user);
        mountManagedChatHttp(
                app,
                rc -> user,
                new ManagedChat() {
                    public Execution startChat(ObjectNode body, Context ctx) {
                        var data =
                                MAPPER.createObjectNode()
                                        .put("request_id", ctx.requestId())
                                        .put("session_id", ctx.sessionId())
                                        .put("content", "done");
                        return new Execution(
                                Flux.just(new Event("chat.final", ctx.requestId(), data)));
                    }

                    public Execution answerQuestion(ObjectNode body, Context ctx) {
                        throw new UnsupportedOperationException();
                    }

                    public ObjectNode interrupt(String intent, Context ctx) {
                        return MAPPER.createObjectNode()
                                .put("request_id", "T")
                                .put("ok", intent.equals("cancel"));
                    }

                    public History readHistory(int page, int size, Context ctx) {
                        return new History(List.of(), 1);
                    }
                },
                false);
        try {
            app.run(0, "127.0.0.1");
            base = "http://127.0.0.1:" + app.getPort();
            String input =
                    "{\"threadId\":\"t\",\"runId\":\"r\",\"tools\":[],\"messages\":[],\"context\":[]}";
            assertTrue(request("/ag-ui", input).body().contains("RUN_FINISHED"));
            assertTrue(request("/ag-ui", input).body().contains("MESSAGES_SNAPSHOT"));
            assertEquals(1, calls.get());
            assertTrue(
                    request("/v1/chat/completions", "{\"query\":\"q\"}")
                            .body()
                            .contains("event: chat.final"));
            assertTrue(request("/v1/chat/interrupt", "").body().contains("\"ok\":true"));
            assertTrue(request("/v1/chat/history", null).body().contains("\"status\":\"done\""));
            assertEquals(404, request("/v1/chat/playground", "{}").statusCode());
        } finally {
            app.stop();
        }
    }

    @Test
    void encryptedStorageReopens(@TempDir Path directory) throws Exception {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        var handle = new AguiAgent.Key("test", new Principal("t", "u"), "s", "thread");
        Path path = directory.resolve("runs");
        new AguiFileStorage(path, key)
                .save(handle, MAPPER.createObjectNode().put("checkpoint", "saved"));
        assertEquals(
                "saved", new AguiFileStorage(path, key).read(handle).get("checkpoint").asText());
        assertThrows(
                RuntimeException.class, () -> new AguiFileStorage(path, new byte[32]).read(handle));
    }

    private static final String CHAT = "/v1/chat/completions";
    private static final String DEBUG = "/v1/chat/playground";

    private static final class RegressionAdapter implements Playground {
        final AtomicInteger starts = new AtomicInteger();
        volatile Context seen;

        public Execution startChat(ObjectNode body, Context ctx) {
            seen = ctx;
            var data =
                    MAPPER.createObjectNode()
                            .put("session_id", ctx.sessionId())
                            .put("request_id", ctx.requestId())
                            .put("content", "ok");
            var last = new Event("chat.final", ctx.requestId(), data);
            var failure = new IllegalArgumentException("private-fixture");
            return switch (body.path("query").asText()) {
                case "slow" ->
                        new Execution(Flux.just(last).delayElements(Duration.ofMillis(10800)));
                case "disconnect" ->
                        new Execution(
                                Flux.just(new Event("chat.delta", ctx.requestId(), data))
                                        .concatWith(Flux.never()));
                case "before" -> new Execution(Flux.error(failure));
                case "throw" -> throw failure;
                case "empty" -> new Execution(Flux.empty());
                case "wrong" ->
                        new Execution(
                                Flux.just(
                                        new Event(
                                                "chat.final",
                                                ctx.requestId(),
                                                data.put("session_id", "wrong-session"))));
                case "after" ->
                        new Execution(
                                Flux.just(new Event("chat.delta", ctx.requestId(), data))
                                        .concatWith(Flux.error(failure)));
                case "ask" -> {
                    data.put("request_id", "Q").put("source", "permission_interrupt");
                    data.putArray("questions").addObject().put("question", "Continue?");
                    yield new Execution(
                            Flux.just(new Event("chat.ask_user_question", ctx.requestId(), data)));
                }
                default -> new Execution(Flux.just(last), "vendor-start-metadata", null);
            };
        }

        public Execution startPlayground(
                ObjectNode body, Context ctx, io.vertx.core.MultiMap headers) {
            starts.incrementAndGet();
            return startChat(body, ctx);
        }

        public Execution answerQuestion(ObjectNode body, Context ctx) {
            seen = ctx;
            return new Execution(
                    Flux.just(
                            new Event(
                                    "chat.final",
                                    "other-turn",
                                    MAPPER.createObjectNode().put("request_id", "other-turn"))),
                    "other-turn",
                    null);
        }

        public ObjectNode interrupt(String intent, Context ctx) {
            throw new UnsupportedOperationException();
        }

        public History readHistory(int index, int size, Context ctx) {
            throw new UnsupportedOperationException();
        }
    }

    private void assertServerError(HttpResponse<String> response) throws Exception {
        assertEquals(500, response.statusCode(), response.body());
        assertTrue(
                response.headers()
                        .firstValue("content-type")
                        .orElse("")
                        .startsWith("application/json"));
        assertEquals(
                MAPPER.createObjectNode().put("code", 500).put("message", "Internal Server Error"),
                MAPPER.readTree(response.body()));
    }

    @Test
    void managedChatRegression() throws Exception {
        var app = new AgentArtsRuntimeApp(1);
        var cb = new RegressionAdapter();
        mountManagedChatHttp(app, rc -> new Principal("t", "u"), cb, false);
        try {
            app.run(0, "127.0.0.1");
            base = "http://127.0.0.1:" + app.getPort();
            for (String query : List.of("before", "empty", "wrong", "throw")) {
                assertServerError(
                        request(CHAT, MAPPER.createObjectNode().put("query", query).toString()));
                if (!query.equals("throw")) assertTrue(cb.seen.cancelled().get());
            }
            var after = request(CHAT, "{\"query\":\"after\"}");
            assertEquals(200, after.statusCode(), after.body());
            assertTrue(after.body().contains("event: chat.delta"));
            assertTrue(after.body().contains("event: chat.error"));
            assertFalse(after.body().contains("private-fixture"));
            assertTrue(cb.seen.cancelled().get());

            var result = request(CHAT, "{\"query\":\"ok\"}");
            assertEquals(200, result.statusCode(), result.body());
            assertTrue(result.body().contains("event: chat.final"));
            assertTrue(result.body().contains("id: " + cb.seen.requestId()));
            assertFalse(cb.seen.cancelled().get());
            assertTrue(
                    request(CHAT, "{\"query\":\"ask\"}").body().contains("chat.ask_user_question"));
            assertFalse(cb.seen.cancelled().get());
            String answer =
                    "{\"request_id\":\"Q\",\"source\":\"permission_interrupt\",\"status\":\"skipped\"}";
            assertServerError(request(CHAT, answer));
            assertTrue(cb.seen.cancelled().get());
            assertEquals(404, request(CHAT, answer).statusCode());

            var valid =
                    MAPPER.createObjectNode()
                            .put("query", "ok")
                            .put("system_prompt", "😀".repeat(16384));
            var allowed = valid.putArray("allowed_tools");
            for (int i = 0; i < 100; ++i) allowed.add("tool");
            var invalid = new ArrayList<ObjectNode>();
            invalid.add(valid.deepCopy().put("system_prompt", "a".repeat(32769)));
            invalid.add(valid.deepCopy().put("system_prompt", "😀".repeat(16384) + "a"));
            var tooMany = valid.deepCopy();
            tooMany.withArray("allowed_tools").add("tool");
            invalid.add(tooMany);
            for (String json :
                    List.of(
                            "{\"model_config\":{}}",
                            "{\"skills\":[{\"obs\":{\"obs_url\":\"https://x/a\"}}]}",
                            "{\"tools\":{\"mcp_config\":[{}]}}",
                            "{\"tools\":{\"browser\":null}}",
                            "{\"model_config\":{\"name\":\"m\",\"base_url\":\"https://x\",\"credential_provider_type\":\"api_key\"}}"))
                invalid.add(((ObjectNode) MAPPER.readTree(json)).put("query", "ok"));
            for (var input : invalid)
                assertEquals(400, request(DEBUG, input.toString()).statusCode());
            assertEquals(0, cb.starts.get());
            valid.putObject("model_config").put("name", "m").put("base_url", "https://x");
            valid.putArray("skills")
                    .addObject()
                    .putObject("obs")
                    .put("name", "s")
                    .put("obs_url", "https://x/a");
            assertTrue(request(DEBUG, valid.toString()).body().contains("event: chat.final"));
            assertEquals(1, cb.starts.get());
            assertFalse(cb.seen.cancelled().get());
        } finally {
            app.stop();
        }
    }

    @Test
    void heartbeatAndDisconnect() throws Exception {
        var app = new AgentArtsRuntimeApp(1);
        var cb = new RegressionAdapter();
        mountManagedChatHttp(app, rc -> new Principal("t", "u"), cb, false);
        try {
            app.run(0, "127.0.0.1");
            base = "http://127.0.0.1:" + app.getPort();
            var builder =
                    HttpRequest.newBuilder(URI.create(base + CHAT))
                            .timeout(Duration.ofSeconds(20))
                            .header("Authorization", "Bearer fixture")
                            .header("x-hw-agentarts-session-id", "one")
                            .header("Content-Type", "application/json");
            var slow =
                    client.send(
                            builder.POST(
                                            HttpRequest.BodyPublishers.ofString(
                                                    "{\"query\":\"slow\"}"))
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertTrue(slow.body().contains("event: keepalive"));
            assertTrue(
                    slow.body().indexOf("event: chat.final")
                            > slow.body().indexOf("event: keepalive"));
            assertFalse(cb.seen.cancelled().get());

            var partial =
                    client.send(
                            builder.POST(
                                            HttpRequest.BodyPublishers.ofString(
                                                    "{\"query\":\"disconnect\"}"))
                                    .build(),
                            HttpResponse.BodyHandlers.ofInputStream());
            var disconnected = cb.seen;
            try (var stream = partial.body()) {
                assertEquals(200, partial.statusCode());
                assertTrue(stream.read() >= 0);
            }
            for (int i = 0; i < 200 && !disconnected.cancelled().get(); i++) Thread.sleep(10);
            assertTrue(disconnected.cancelled().get());
            assertEquals(200, request(CHAT, "{\"query\":\"ok\"}").statusCode());
        } finally {
            app.stop();
        }
    }

    @Test
    void aguiReplaysPatchedStateAndRejectsChangedInput() throws Exception {
        var app = new AgentArtsRuntimeApp(1);
        var calls = new AtomicInteger();
        new AguiAgent(
                        "test",
                        new AguiAgent.MemoryStorage(),
                        (body, run) -> {
                            calls.incrementAndGet();
                            var delta = MAPPER.createObjectNode().put("type", "STATE_DELTA");
                            delta.putArray("delta")
                                    .addObject()
                                    .put("op", "replace")
                                    .put("path", "/step")
                                    .put("value", 2);
                            run.emit(delta);
                            return run.state();
                        })
                .mount(app, rc -> new Principal("tenant", "alice"), Context::sessionId);
        try {
            app.run(0, "127.0.0.1");
            base = "http://127.0.0.1:" + app.getPort();
            var body = MAPPER.createObjectNode().put("threadId", "order").put("runId", "first");
            body.putArray("messages");
            body.putArray("tools");
            body.putArray("context");
            body.putObject("state").put("step", 1);
            var first = request("/ag-ui", body.toString());
            assertTrue(first.body().contains("STATE_DELTA"));
            assertTrue(first.body().contains("\"result\":{\"step\":2}"));
            var replay = request("/ag-ui", body.toString());
            assertTrue(replay.body().contains("STATE_SNAPSHOT"));
            assertTrue(replay.body().contains("\"snapshot\":{\"step\":2}"));
            body.withObject("/state").put("step", 3);
            assertEquals(409, request("/ag-ui", body.toString()).statusCode());
            assertEquals(1, calls.get());
        } finally {
            app.stop();
        }
    }
}
