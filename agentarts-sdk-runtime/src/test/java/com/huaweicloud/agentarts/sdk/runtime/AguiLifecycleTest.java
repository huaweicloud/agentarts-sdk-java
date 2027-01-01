package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.*;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

class AguiLifecycleTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private AgentArtsRuntimeApp app = new AgentArtsRuntimeApp(1);
    private final AtomicInteger calls = new AtomicInteger();
    private static final String PATH = "/ag-ui/agent";
    private static final String STOP = PATH + "/stop";
    private static final String IDS = "{\"threadId\":\"t\",\"runId\":\"1\"}";

    private void start(AguiAgent agent) {
        agent.mount(app, rc -> new Principal("tenant", "user"), Context::sessionId);
        app.run(0, "127.0.0.1");
    }

    @AfterEach
    void close() {
        app.stop();
    }

    private HttpRequest.Builder builder(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.getPort() + path))
                .timeout(Duration.ofSeconds(5));
    }

    private HttpRequest request(String path, String body, String session) {
        var req = builder(path).header("X-Hw-Agentarts-Session-Id", session);
        if (body != null)
            req.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        return req.build();
    }

    private HttpResponse<String> send(String path, String body, String session) throws Exception {
        return client.send(request(path, body, session), HttpResponse.BodyHandlers.ofString());
    }

    private String ok(String path, String body) throws Exception {
        var response = send(path, body, "t");
        assertEquals(200, response.statusCode(), response.body());
        return response.body();
    }

    private static String input(int id) {
        var body = MAPPER.createObjectNode().put("threadId", "t").put("runId", "" + id);
        body.putObject("state");
        body.putArray("context");
        body.putObject("forwardedProps");
        body.putArray("messages")
                .addObject()
                .put("role", "user")
                .put("id", "q" + id)
                .put("content", "hi");
        return body.toString();
    }

    private String attach(String after) {
        return IDS.substring(0, IDS.length() - 1)
                + ",\"state\":{},\"context\":[],\"messages\":[],\"forwardedProps\":{\"agentarts\":{\"attach\":{\"afterSequence\":"
                + after
                + "}}}}";
    }

    private void error(String path, String body, int status, String code) throws Exception {
        var response = send(path, body, "t");
        assertEquals(status, response.statusCode(), response.body());
        var problem = MAPPER.readTree(response.body()).path("error");
        assertEquals(code, problem.path("code").textValue());
        assertTrue(problem.path("message").isTextual());
    }

    private void stop() throws Exception {
        var reply = send(STOP, IDS, "t");
        assertEquals(204, reply.statusCode(), reply.body());
        assertEquals("", reply.body());
    }

    @Test
    void numberedStreamAndTerminalStop(@TempDir Path tmp) throws Exception {
        var dir = tmp.resolve("data");
        start(
                new AguiAgent(
                        "agent",
                        new AguiFileStorage(dir, null),
                        (input, run) -> {
                            calls.incrementAndGet();
                            run.emitText("hi");
                            run.usage(
                                    MAPPER.createArrayNode()
                                            .add(MAPPER.createObjectNode().put("totalTokens", 3)));
                            return null;
                        }));
        var response = send(PATH, input(1), "t");
        assertEquals("t", response.headers().firstValue("X-Hw-Agentarts-Session-Id").orElseThrow());
        assertEquals("no-cache", response.headers().firstValue("Cache-Control").orElseThrow());
        var frames = response.body().split("\n\n");
        assertEquals(5, frames.length, response.body());
        for (int i = 0; i < frames.length; i++)
            assertTrue(frames[i].startsWith("id: " + i + "\ndata: "));
        assertTrue(frames[0].contains("RUN_STARTED"));
        assertTrue(frames[4].contains("\"totalTokens\":3"));
        assertTrue(frames[4].contains("RUN_FINISHED"));
        error(PATH, input(1), 409, "RUN_ALREADY_EXISTS");
        error(PATH, attach("0"), 409, "RUN_ALREADY_TERMINAL");
        stop();
        stop();
        assertEquals(404, send(STOP, IDS.replace("\"t\"", "\"other\""), "other").statusCode());
        assertEquals(404, send(PATH + "/history", null, "t").statusCode());
        assertEquals(404, send("/ag-ui", input(2), "t").statusCode());
        assertEquals(1, calls.get());
        app.stop();
        app = new AgentArtsRuntimeApp(1);
        start(new AguiAgent("agent", new AguiFileStorage(dir, null), (body, run) -> null));
        stop();
    }

    @Test
    void acceptsNativeAgentArtsSessionHeaderWithoutAlias() throws Exception {
        start(new AguiAgent("agent", new AguiAgent.MemoryStorage(), (input, run) -> null));
        var request =
                builder(PATH)
                        .header("X-Hw-Agentarts-Session-Id", "t")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(input(1)))
                        .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        assertEquals("t", response.headers().firstValue("X-Hw-Agentarts-Session-Id").orElseThrow());
        var headerlessStop =
                builder(STOP)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(IDS))
                        .build();
        var stopped = client.send(headerlessStop, HttpResponse.BodyHandlers.ofString());
        assertEquals(400, stopped.statusCode(), stopped.body());
    }

    @Test
    void validatesSessionAndCursor() throws Exception {
        start(new AguiAgent("agent", new AguiAgent.MemoryStorage(), (input, run) -> null));
        var noHeader =
                builder(PATH)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(input(1)));
        assertEquals(
                400,
                client.send(noHeader.build(), HttpResponse.BodyHandlers.ofString()).statusCode());
        error(PATH, input(1).replace("\"t\"", "\"x\""), 400, "SESSION_ID_MISMATCH");
        error(PATH, "{", 400, "INVALID_JSON");
        error(PATH, IDS, 400, "INVALID_AG_UI_REQUEST");
        error(STOP, "{}", 400, "INVALID_STOP");
        error(STOP, IDS, 404, "RUN_NOT_FOUND");
        error(PATH, attach("1"), 404, "RUN_NOT_FOUND");
        for (String value :
                new String[] {"-1", "9223372036854775808", "\"0\"", "null", "true", "1.5"})
            error(PATH, attach(value), 400, "INVALID_ATTACH");
    }

    @Test
    void singleViewerResumesAfterCursorAndStops() throws Exception {
        var executing = new CountDownLatch(1);
        start(
                new AguiAgent(
                        "agent",
                        new AguiAgent.MemoryStorage(),
                        (input, run) -> {
                            calls.incrementAndGet();
                            run.emitText("hi");
                            executing.countDown();
                            while (!run.context.cancelled().get()) Thread.sleep(5);
                            return null;
                        }));
        try (var owner =
                client.send(request(PATH, input(1), "t"), HttpResponse.BodyHandlers.ofInputStream())
                        .body()) {
            assertTrue(new String(owner.readNBytes(40)).contains("RUN_STARTED"));
            assertTrue(executing.await(2, TimeUnit.SECONDS));
            error(PATH, attach("0"), 409, "RUN_ALREADY_ATTACHED");
        }
        HttpResponse<java.io.InputStream> view = null;
        for (int i = 0; i < 40; i++) {
            Thread.sleep(25);
            view =
                    client.send(
                            request(PATH, attach("1"), "t"),
                            HttpResponse.BodyHandlers.ofInputStream());
            if (view.statusCode() == 200) break;
            view.body().close();
        }
        assertNotNull(view);
        try (var body = view.body()) {
            assertEquals(200, view.statusCode());
            assertTrue(new String(body.readNBytes(25)).startsWith("id: 2\n"));
            assertEquals(404, send(STOP, IDS.replace("\"t\"", "\"other\""), "other").statusCode());
            stop();
            assertTrue(new String(body.readAllBytes()).contains("\"type\":\"cancelled\""));
            stop();
        }
        assertEquals(1, calls.get());
    }

    @Test
    void textAdapterUsesSameStopAndRunContract() throws Exception {
        start(AguiAgent.textAdapter(new AguiAgent.Options(), (body, ctx, emit) -> "answer"));
        String response = ok(PATH, input(1));
        assertTrue(response.contains("TEXT_MESSAGE_CONTENT"));
        assertTrue(response.contains("\"result\":\"answer\""));
        stop();
    }

    @Test
    void callbackErrorAndTimeout() throws Exception {
        start(
                new AguiAgent(
                        "agent",
                        new AguiAgent.MemoryStorage(),
                        new AguiAgent.Options().executionTimeoutMs(100),
                        (body, run) -> {
                            if ("1".equals(body.path("runId").asText()))
                                throw new IllegalArgumentException("sensitive");
                            while (!run.context.cancelled().get()) Thread.sleep(5);
                            return null;
                        }));
        var failure = ok(PATH, input(1));
        assertTrue(failure.contains("RUN_ERROR"));
        assertFalse(failure.contains("sensitive"));
        assertTrue(ok(PATH, input(2)).contains("\"type\":\"cancelled\""));
    }

    @Test
    void interruptAndResume() throws Exception {
        start(
                new AguiAgent(
                        "agent",
                        new AguiAgent.MemoryStorage(),
                        (body, run) -> {
                            if (run.resume.isEmpty()) {
                                var interrupts = MAPPER.createArrayNode();
                                interrupts
                                        .addObject()
                                        .put("id", "question")
                                        .put("reason", "approval");
                                run.interrupt(interrupts, MAPPER.createObjectNode().put("step", 1));
                                return null;
                            }
                            return run.checkpoint();
                        }));
        assertTrue(ok(PATH, input(1)).contains("approval"));
        var second = (com.fasterxml.jackson.databind.node.ObjectNode) MAPPER.readTree(input(2));
        second.putArray("resume")
                .addObject()
                .put("interruptId", "question")
                .put("status", "resolved");
        var foreign = second.deepCopy().put("threadId", "other");
        var denial = send(PATH, foreign.toString(), "other");
        assertEquals(400, denial.statusCode(), denial.body());
        assertEquals("INVALID_RESUME", MAPPER.readTree(denial.body()).at("/error/code").asText());
        assertTrue(ok(PATH, second.toString()).contains("\"step\":1"));
        second.put("runId", "3");
        error(PATH, second.toString(), 400, "INVALID_RESUME");
    }

    @Test
    void serverToolsAndExtensions() throws Exception {
        start(
                new AguiAgent(
                        "agent",
                        new AguiAgent.MemoryStorage(),
                        (body, run) -> {
                            assertEquals("opaque", body.path("tools").asText());
                            assertEquals("future", body.path("protocolVersion").asText());
                            assertEquals("p", body.at("/forwardedProps/projectId").asText());
                            String id = run.callTool("order", MAPPER.createObjectNode());
                            run.toolResult(
                                    id,
                                    MAPPER.createArrayNode()
                                            .add(
                                                    MAPPER.createObjectNode()
                                                            .put("type", "text")
                                                            .put("text", "ok")));
                            run.emitText("a".repeat(3000));
                            return null;
                        }));
        var body = (com.fasterxml.jackson.databind.node.ObjectNode) MAPPER.readTree(input(1));
        body.put("tools", "opaque").put("protocolVersion", "future");
        body.putObject("forwardedProps").put("projectId", "p");
        error(
                PATH,
                body.toString().replace("\"user\"", "\"developer\""),
                400,
                "INVALID_AG_UI_REQUEST");
        error(PATH, body.toString().replace("\"user\"", "\"tool\""), 400, "INVALID_AG_UI_REQUEST");
        String response = ok(PATH, body.toString());
        assertTrue(response.contains("\"content\":[{"), response);
        assertTrue(response.contains("a".repeat(3000)));
        assertTrue(response.contains("RUN_FINISHED"));
        assertFalse(response.contains("pendingToolCallIds"));
        error(STOP, IDS.replace("\"1\"", "\"" + "r".repeat(129) + "\""), 400, "INVALID_STOP");
    }

    @Test
    void channelAndCooperativeCancellation() throws Exception {
        start(
                new AguiAgent(
                        "agent",
                        new AguiAgent.MemoryStorage(),
                        (body, run) -> {
                            run.emitText(run.context.channelId());
                            run.usage(
                                    MAPPER.createArrayNode()
                                            .add(MAPPER.createObjectNode().put("totalTokens", 0)));
                            run.cancel();
                            return MAPPER.createObjectNode().put("private", "discard");
                        }));
        assertTrue(ok(PATH, input(1)).contains("\"delta\":\"web\""));
        var request =
                builder(PATH)
                        .header("X-Hw-Agentarts-Session-Id", "t")
                        .header("X-Channel-Id", "console")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(input(2)));
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        var wire = response.body();
        assertTrue(wire.contains("\"delta\":\"console\""), wire);
        assertTrue(wire.contains("TEXT_MESSAGE_END"));
        assertTrue(wire.contains("\"type\":\"cancelled\""));
        assertTrue(wire.contains("\"totalTokens\":0"));
        assertFalse(wire.contains("discard"));
        request.setHeader("X-Channel-Id", "a".repeat(65));
        assertEquals(
                400,
                client.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void honorsConfiguredApplicationLimit() throws Exception {
        var defaults = new AguiAgent.Options();
        assertEquals(96L << 20, app.protocolBodyLimit(defaults.maxBodyBytes));
        app.setMaxRequestBodyBytes(32);
        start(new AguiAgent("agent", new AguiAgent.MemoryStorage(), (input, run) -> null));
        error(PATH, input(1), 413, "PAYLOAD_TOO_LARGE");
    }
}
