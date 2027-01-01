package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.node.ObjectNode;

import io.vertx.core.MultiMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import reactor.core.publisher.Flux;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

class ManagedChatParityTest implements Playground {
    private static final String INPUT =
            """
{"query":"q","skills":[{"obs":{"name":"skill","obs_url":"https://x/a?Signature=PRIVATE"}}]}
""";
    private final HttpClient client = HttpClient.newHttpClient();
    private final AgentArtsRuntimeApp app = new AgentArtsRuntimeApp(1);
    private final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    private volatile Context turn;
    private volatile boolean reject, mismatch, block;
    private volatile CompletableFuture<Void> done;

    @AfterEach
    void stop() {
        release.countDown();
        if (done != null) done.complete(null);
        app.stop();
    }

    private HttpRequest request(String route, String body, String session) {
        var request =
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://127.0.0.1:" + app.getPort() + "/v1/chat/" + route))
                        .timeout(Duration.ofSeconds(4))
                        .header("x-hw-agentarts-session-id", session)
                        .header("x-test", "fixture")
                        .header("Content-Type", "application/json");
        if (body != null) request.POST(HttpRequest.BodyPublishers.ofString(body));
        return request.build();
    }

    private HttpResponse<String> call(String route, String body) throws Exception {
        return client.send(request(route, body, "s"), HttpResponse.BodyHandlers.ofString());
    }

    private String answer(String id) {
        return "{\"status\":\"skipped\",\"source\":\"permission_interrupt\",\"request_id\":\""
                + id
                + "\"}";
    }

    private String alias(String wire) throws Exception {
        var ids = new ArrayList<String>();
        for (String line : wire.lines().toList())
            if (line.startsWith("data: ") && !line.contains("\"session_id\""))
                ids.add(MAPPER.readTree(line.substring(6)).path("request_id").asText());
        assertEquals(2, ids.size(), wire);
        assertEquals(ids.get(0), ids.get(1));
        assertTrue(ids.get(0).startsWith("playground-question-"));
        return ids.get(0);
    }

    private Flux<Event> ask(String id) {
        var pause =
                MAPPER.createObjectNode().put("request_id", id).put("awaiting_user_input", true);
        var ask =
                MAPPER.createObjectNode()
                        .put("request_id", id)
                        .put("source", "permission_interrupt");
        ask.putArray("questions").addObject().put("question", "Continue?");
        return Flux.just(
                new Event("chat.invocation_paused", null, pause),
                new Event("chat.ask_user_question", null, ask));
    }

    public Execution startPlayground(ObjectNode input, Context ctx, MultiMap headers) {
        assertEquals("fixture", headers.get("x-test"));
        turn = ctx;
        if (input.has("preflight")) return new Execution(Flux.error(new Failure(502, "expected")));
        if (input.has("allowed_tools")) throw new Failure(502, input.path("query").asText());
        return new Execution(ask("PRIVATE"), null, done);
    }

    private volatile CompletableFuture<Void> resumedDone;
    private volatile Context resumed;

    public Execution answerQuestion(ObjectNode body, Context ctx) {
        if (resumedDone != null) {
            resumed = ctx;
            return new Execution(Flux.empty(), "different-turn", resumedDone);
        }
        assertEquals(ctx.requestId(), body.path("request_id").asText());
        if (reject) throw new IllegalArgumentException("PRIVATE");
        if (block) waitForRelease();
        if (ctx.requestId().equals("PRIVATE"))
            return new Execution(ask("next"), turn.requestId(), null);
        return new Execution(
                Flux.just(
                        new Event(
                                "chat.error",
                                ctx.requestId(),
                                MAPPER.createObjectNode()
                                        .put("request_id", ctx.requestId())
                                        .put("error", "PRIVATE"))));
    }

    public Execution startChat(ObjectNode input, Context ctx) {
        if (input.path("query").asText().equals("bad")) {
            var invalid = MAPPER.createObjectNode();
            invalid.putObject("tool_call").put("name", "PRIVATE tool").put("tool_call_id", "id");
            return new Execution(Flux.just(new Event("chat.tool_call", null, invalid)));
        }
        if (input.path("query").asText().equals("control")) {
            turn = ctx;
            return new Execution(
                    Flux.just("pause", "resume", "supplement", "cancel")
                            .map(
                                    intent ->
                                            new Event(
                                                    "chat.interrupt_result",
                                                    ctx.requestId(),
                                                    MAPPER.createObjectNode()
                                                            .put("intent", intent)
                                                            .put("success", true)
                                                            .put("message", "ok"))));
        }
        return new Execution(
                Flux.just("mcp.lookup", "plugin.search")
                        .delayElements(Duration.ofMillis(45))
                        .concatMap(
                                name -> {
                                    var call = MAPPER.createObjectNode();
                                    call.putObject("tool_call")
                                            .put("name", name)
                                            .put("tool_call_id", name);
                                    var result =
                                            MAPPER.createObjectNode()
                                                    .put("result", "ok")
                                                    .put("tool_name", name)
                                                    .put("tool_call_id", name);
                                    return Flux.just(
                                            new Event("chat.tool_call", null, call),
                                            new Event(
                                                    "chat.tool_update",
                                                    null,
                                                    MAPPER.createObjectNode()
                                                            .put("tool_name", name)
                                                            .put("tool_call_id", name)
                                                            .put("status", "in_progress")),
                                            new Event("chat.tool_result", null, result));
                                })
                        .concatWith(Flux.error(new RuntimeException("PRIVATE"))));
    }

    public ObjectNode interrupt(String intent, Context ctx) {
        var response =
                MAPPER.createObjectNode().put("request_id", turn.requestId()).put("ok", true);
        response.putObject("data")
                .putObject("result")
                .put("event_type", "chat.interrupt_result")
                .put("intent", mismatch ? "wrong" : intent)
                .put("success", !intent.equals("cancel"))
                .put("message", "ok");
        return response;
    }

    private void waitForRelease() {
        entered.countDown();
        try {
            assertTrue(release.await(3, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
    }

    public History readHistory(int page, int size, Context ctx) {
        waitForRelease();
        return new History(List.of(), 1);
    }

    private ManagedChatRegistration mount(PlaygroundLimits limits, int timeout) {
        var options = new ManagedChatOptions(limits, Map.of("expected", "Safe"), 1, 10, timeout);
        var registration =
                mountManagedChatHttp(app, rc -> new Principal("t", "a"), this, true, options);
        app.run(0, "127.0.0.1");
        return registration;
    }

    @Test
    void limitsAndPublicErrorDetails() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new PlaygroundLimits(-1, 0, 0, 0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ManagedChatOptions(new PlaygroundLimits(), Map.of(), 0, 1, 1));
        mount(new PlaygroundLimits(0, 0, 0, 101), 300000);
        assertEquals(400, call("playground", INPUT).statusCode());
        var body = MAPPER.createObjectNode();
        var tools = body.putArray("allowed_tools");
        for (int i = 0; i < 101; i++) tools.add("x");
        for (String code : List.of("expected", "PRIVATE")) {
            var response = call("playground", body.put("query", code).toString());
            assertEquals(502, response.statusCode());
            var expected = MAPPER.createObjectNode().put("code", 502).put("message", "Bad Gateway");
            if (code.equals("expected")) expected.put("error_code", code).put("error_msg", "Safe");
            assertEquals(expected, MAPPER.readTree(response.body()));
        }
    }

    @Test
    void aliasAtomicityRetryAndRepeatedApproval() throws Exception {
        mount(new PlaygroundLimits(), 300000);
        String first = alias(call("playground", INPUT).body());
        assertEquals(
                404,
                client.send(
                                request("completions", answer("PRIVATE"), "other"),
                                HttpResponse.BodyHandlers.ofString())
                        .statusCode());
        reject = true;
        assertEquals(500, call("completions", answer(first)).statusCode());
        reject = false;
        block = true;
        var active =
                client.sendAsync(
                        request("completions", answer("PRIVATE"), "s"),
                        HttpResponse.BodyHandlers.ofString());
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        try {
            assertEquals(404, call("completions", answer(first)).statusCode());
        } finally {
            release.countDown();
        }
        var second = alias(active.get().body());
        for (String q : List.of("PRIVATE", first))
            assertEquals(404, call("completions", answer(q)).statusCode());
        var result = call("completions", answer(second)).body();
        assertTrue(result.contains("[REDACTED]"), result);
        assertTrue(result.contains("id: " + turn.requestId()), result);
    }

    @Test
    void timeoutAndDetachedCleanup() throws Exception {
        var registration = mount(new PlaygroundLimits(), 75);
        String alias = alias(call("playground", INPUT).body());
        for (int i = 0; i < 100 && !turn.cancelled().get(); i++) Thread.sleep(10);
        assertTrue(turn.cancelled().get());
        for (String q : List.of("PRIVATE", alias))
            assertEquals(404, call("completions", answer(q)).statusCode());
        done = new CompletableFuture<>();
        alias(call("playground", INPUT).body());
        Thread.sleep(100);
        assertFalse(turn.cancelled().get());
        assertEquals(503, call("completions", "{\"query\":\"busy\"}").statusCode());
        var drain = registration.dispose().toCompletableFuture();
        assertTrue(turn.cancelled().get());
        assertFalse(drain.isDone());
        done.complete(null);
        drain.get(2, TimeUnit.SECONDS);
        assertEquals(1, app.protocolSlots().availablePermits());
        assertEquals(404, call("playground", INPUT).statusCode());
    }

    @Test
    void independentPoolsAndStreamFailure() throws Exception {
        mount(new PlaygroundLimits(), 300000);
        var waiting =
                client.sendAsync(
                        request("history", null, "s"), HttpResponse.BodyHandlers.ofString());
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        try {
            assertEquals(503, call("history", null).statusCode());
            String result = call("completions", "{\"query\":\"q\"}").body();
            for (String text :
                    List.of(
                            "keepalive",
                            "mcp.lookup",
                            "plugin.search",
                            "chat.tool_update",
                            "chat.tool_result",
                            "chat.error")) assertTrue(result.contains(text), result);
            assertFalse(result.contains("PRIVATE"));
        } finally {
            release.countDown();
        }
        assertEquals(200, waiting.get().statusCode());
        assertEquals(200, call("history", null).statusCode());
    }

    @Test
    void controlReceipts() throws Exception {
        mount(new PlaygroundLimits(), 300000);
        for (String intent : List.of("pause", "resume", "cancel", "supplement")) {
            String q = alias(call("playground", INPUT).body());
            String body = "{\"intent\":\"" + intent + "\"}";
            mismatch = true;
            assertEquals(500, call("interrupt", body).statusCode());
            mismatch = false;
            assertEquals(200, call("interrupt", body).statusCode());
            assertEquals(
                    intent.equals("supplement") ? 404 : 200,
                    call("completions", answer(q)).statusCode());
            if (!intent.equals("supplement"))
                assertEquals(200, call("completions", answer("next")).statusCode());
        }
    }

    @Test
    void directAndGatewayPreflight() throws Exception {
        mountManagedChatHttp(
                app,
                rc -> new Principal("t", "a"),
                this,
                false,
                new ManagedChatOptions(
                        new PlaygroundLimits(), Map.of("expected", "safe"), 1, 10000, 300000));
        app.run(0, "127.0.0.1");
        var missing = call("playground", INPUT);
        assertEquals(401, missing.statusCode());
        assertEquals(
                "AgentArts.03005001", MAPPER.readTree(missing.body()).path("error_code").asText());
        var request = request("playground", "{\"query\":\"q\",\"preflight\":true}", "s");
        var response =
                client.send(
                        HttpRequest.newBuilder(request, (k, v) -> true)
                                .header("authorization", "Bearer ok")
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertEquals(502, response.statusCode(), response.body());
        assertEquals("safe", MAPPER.readTree(response.body()).path("error_msg").asText());
    }

    @Test
    void malformedToolAndControlStream() throws Exception {
        mountManagedChatHttp(app, rc -> new Principal("t", "a"), this, true);
        app.run(0, "127.0.0.1");
        var bad = call("completions", "{\"query\":\"bad\"}");
        assertEquals(500, bad.statusCode(), bad.body());
        assertFalse(bad.body().contains("PRIVATE"));
        String events = call("completions", "{\"query\":\"control\"}").body();
        assertTrue(
                events.contains("pause")
                        && events.contains("resume")
                        && events.contains("supplement"));
        assertFalse(events.contains("cancel"));
        assertEquals(
                3, events.lines().filter(line -> line.equals("id: " + turn.requestId())).count());
    }

    @Test
    void invalidResumedTurnStillDrainsExecution() throws Exception {
        var registration = mount(new PlaygroundLimits(), 300000);
        String question = alias(call("playground", INPUT).body());
        resumedDone = new CompletableFuture<>();
        try {
            assertEquals(500, call("completions", answer(question)).statusCode());
            assertTrue(resumed.cancelled().get());
            var drain = registration.dispose().toCompletableFuture();
            assertThrows(TimeoutException.class, () -> drain.get(50, TimeUnit.MILLISECONDS));
            resumedDone.complete(null);
            drain.get(2, TimeUnit.SECONDS);
        } finally {
            resumedDone.complete(null);
        }
    }
}
