package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.*;

import reactor.core.publisher.Flux;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

class OpenAiChatTest {
    private static final String INPUT =
            "{\"mode\":\"demo\",\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}]}";
    private static final String STREAM =
            INPUT.substring(0, INPUT.length() - 1) + ",\"stream\":true}";
    private final AgentArtsRuntimeApp app = new AgentArtsRuntimeApp(1);
    private final HttpClient client = HttpClient.newHttpClient();
    private volatile Context context;
    private volatile ObjectNode input;
    private String base;
    private OpenAiChatRegistration registration;

    private ObjectNode response(boolean stream, boolean end) {
        var root =
                MAPPER.createObjectNode()
                        .put("id", "chatcmpl-1")
                        .put("model", "demo")
                        .put("created", 1)
                        .put("object", stream ? "chat.completion.chunk" : "chat.completion");
        var c = root.putArray("choices").addObject().put("index", 0);
        if (end) c.put("finish_reason", "stop");
        else c.putNull("finish_reason");
        var m = c.putObject(stream ? "delta" : "message");
        if (!stream || !end) m.put("role", "assistant").put("content", "ok");
        return root;
    }

    private final CompletableFuture<Void> cleanup = new CompletableFuture<>();

    private class Adapter implements OpenAiAdapter {
        public OpenAiExecution complete(ObjectNode body, Context ctx) {
            input = body;
            context = ctx;
            return switch (body.path("mode").asText()) {
                case "pending" ->
                        new OpenAiExecution(
                                null,
                                Flux.just(response(true, false)).concatWith(Flux.never()),
                                cleanup);
                case "pending-json" -> new OpenAiExecution(response(false, true), null, cleanup);
                case "broken" -> throw new IllegalStateException("secret");
                case "bad" ->
                        OpenAiExecution.json(MAPPER.createObjectNode().put("query", "legacy"));
                case "unsupported" ->
                        throw new OpenAiFailure(
                                400,
                                "unsupported_parameter",
                                "Unsupported parameter",
                                "temperature");
                case "first" -> OpenAiExecution.stream(Flux.error(new RuntimeException("secret")));
                case "late" ->
                        OpenAiExecution.stream(
                                Flux.just(response(true, false))
                                        .concatWith(Flux.error(new RuntimeException("secret"))));
                case "slow" ->
                        OpenAiExecution.stream(
                                Flux.just(response(true, false)).concatWith(Flux.never()));
                case "incomplete" -> OpenAiExecution.stream(Flux.just(response(true, false)));
                default -> {
                    if (!body.path("stream").asBoolean())
                        yield OpenAiExecution.json(response(false, true));
                    var first = response(true, false);
                    var last = response(true, true);
                    var chunks = Flux.just(first, last);
                    if (body.at("/stream_options/include_usage").asBoolean()) {
                        var usage = response(true, true);
                        usage.putArray("choices");
                        usage.putObject("usage")
                                .put("prompt_tokens", 1)
                                .put("completion_tokens", 1)
                                .put("total_tokens", 2);
                        chunks = chunks.concatWithValues(usage);
                    }
                    yield OpenAiExecution.stream(chunks);
                }
            };
        }
    }

    @BeforeEach
    void start() {
        registration =
                mountOpenAiChatHttp(
                        app, rc -> new Principal("tenant", "test"), new Adapter(), false);
        app.run(0, "127.0.0.1");
        base = "http://127.0.0.1:" + app.getPort() + "/openai/v1/chat/";
    }

    @AfterEach
    void close() {
        app.stop();
    }

    private HttpRequest.Builder req(String action, String body) {
        var builder =
                HttpRequest.newBuilder(URI.create(base + action))
                        .timeout(Duration.ofSeconds(5))
                        .header("Content-Type", "application/json")
                        .header(com.huaweicloud.agentarts.sdk.core.Constants.SESSION_HEADER, "one");
        if (body != null) builder.POST(HttpRequest.BodyPublishers.ofString(body));
        return builder;
    }

    private HttpResponse<String> send(String path, String body) throws Exception {
        return client.send(
                req(path, body).header("Authorization", "Bearer fixture").build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode check(HttpResponse<String> response, int expected) throws Exception {
        assertEquals(expected, response.statusCode(), response.body());
        var value = MAPPER.readTree(response.body());
        if (expected >= 400) {
            assertTrue(value.at("/error/type").isTextual(), response.body());
            assertTrue(value.at("/error/message").isTextual());
            assertTrue(value.path("error").has("code"));
            assertTrue(value.path("error").has("param"));
            assertFalse(response.body().contains("secret"));
        }
        return value;
    }

    @Test
    void jsonPassThroughAndAuthentication() throws Exception {
        check(
                client.send(
                        req("completions", INPUT).build(), HttpResponse.BodyHandlers.ofString()),
                401);
        var rich = (ObjectNode) MAPPER.readTree(INPUT);
        rich.put("temperature", 0.2).put("max_completion_tokens", 10).put("stream", false);
        rich.putObject("response_format").put("type", "json_object");
        rich.withArray("messages")
                .addObject()
                .put("role", "user")
                .putArray("content")
                .addObject()
                .put("type", "image_url")
                .putObject("image_url")
                .put("url", "https://example.org/image");
        var result = check(send("completions", rich.toString()), 200);
        assertEquals("ok", result.at("/choices/0/message/content").asText());
        assertEquals(rich, input);
        assertEquals("one", context.sessionId());
        assertFalse(context.cancelled().get());
        rich.putObject("agent_config").put("system_prompt", "x");
        check(send("completions", rich.toString()), 400);
        assertEquals(404, send("playground", rich.toString()).statusCode());
        assertEquals(404, send("../models", null).statusCode());
    }

    @Test
    void errorsAndLegacyRejection() throws Exception {
        for (String bad :
                List.of(
                        "{",
                        "[]",
                        "{}",
                        "{\"query\":\"legacy\"}",
                        INPUT.replace("\"hi\"", "42"),
                        INPUT.replace("user", "bad"),
                        INPUT.replace("mode", "model"),
                        STREAM.replace("true", "42"))) {
            check(send("completions", bad), 400);
        }
        check(send("completions", INPUT.replace("demo", "broken")), 500);
        check(send("completions", INPUT.replace("demo", "bad")), 500);
        assertEquals(
                "temperature",
                check(send("completions", INPUT.replace("demo", "unsupported")), 400)
                        .at("/error/param")
                        .asText());
    }

    @Test
    void chunksUsageAndSentinel() throws Exception {
        var request = (ObjectNode) MAPPER.readTree(STREAM);
        request.putObject("stream_options").put("include_usage", true);
        var r = send("completions", request.toString());
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(
                r.headers()
                        .firstValue("content-type")
                        .orElseThrow()
                        .startsWith("text/event-stream"));
        var lines = r.body().lines().filter(s -> !s.isBlank()).toList();
        assertEquals(4, lines.size());
        assertEquals("data: [DONE]", lines.get(3));
        var first = MAPPER.readTree(lines.get(0).substring(6));
        var last = MAPPER.readTree(lines.get(1).substring(6));
        assertTrue(first.path("usage").isNull() && last.path("usage").isNull());
        assertEquals("assistant", first.at("/choices/0/delta/role").asText());
        assertEquals("stop", last.at("/choices/0/finish_reason").asText());
        assertEquals(
                2, MAPPER.readTree(lines.get(2).substring(6)).at("/usage/total_tokens").asInt());
        assertEquals(request, input);
    }

    @Test
    void errorsBeforeAndAfterFirstFrame() throws Exception {
        check(send("completions", STREAM.replace("demo", "first")), 500);
        for (String mode : List.of("late", "incomplete")) {
            var r = send("completions", STREAM.replace("demo", mode));
            assertEquals(200, r.statusCode(), r.body());
            assertTrue(r.body().contains("data: {\"error\":"));
            assertFalse(r.body().contains("[DONE]"));
            assertFalse(r.body().contains("secret"));
        }
    }

    @Test
    void managedInputAndExtensions() throws Exception {
        var body = (ObjectNode) MAPPER.readTree(INPUT);
        for (String key :
                List.of(
                        "tools",
                        "functions",
                        "function_call",
                        "parallel_tool_calls",
                        "tool_choice")) {
            var error = check(send("completions", body.deepCopy().putNull(key).toString()), 400);
            assertEquals("unsupported_parameter", error.at("/error/code").asText());
            assertEquals(key, error.at("/error/param").asText());
        }
        for (String role : List.of("assistant", "tool", "system", "developer"))
            check(send("completions", INPUT.replace("user", role)), 400);
        body.putNull("reasoning_effort")
                .put("model", "agentarts")
                .put("temperature", "opaque")
                .put("n", 5);
        var parts = ((ObjectNode) body.at("/messages/0")).putArray("content");
        parts.addObject().put("type", "file").putObject("file");
        parts.addObject()
                .put("type", "image_url")
                .putObject("image_url")
                .put("url", "internal")
                .put("detail", "original");
        var audio =
                parts.addObject()
                        .put("type", "input_audio")
                        .putObject("input_audio")
                        .put("data", "opaque")
                        .put("format", "wav");
        check(send("completions", body.toString()), 200);
        assertFalse(input.has("reasoning_effort"));
        assertEquals("opaque", input.path("temperature").textValue());
        audio.put("data", " ");
        assertEquals(
                "messages[0].content[2].input_audio.data",
                check(send("completions", body.toString()), 400).at("/error/param").asText());
    }

    @Test
    void disposeSignalsCleanupAfterTheResponseEnds() throws Exception {
        try {
            check(send("completions", INPUT.replace("demo", "pending-json")), 200);
            assertFalse(context.cancelled().get());
            assertEquals(0, app.protocolSlots().availablePermits());
            var completed = registration.dispose().toCompletableFuture();
            assertTrue(context.cancelled().get());
            assertFalse(completed.isDone());
            cleanup.complete(null);
            completed.get(2, TimeUnit.SECONDS);
            assertEquals(1, app.protocolSlots().availablePermits());
        } finally {
            cleanup.complete(null);
        }
    }

    @Test
    void strictShapeAndControlValidation() throws Exception {
        for (String field :
                List.of(
                        "\"reasoning_effort\":\"bad\"",
                        "\"model\":null",
                        "\"tool_choice\":\"unknown\"",
                        "\"stream\":\"true\"",
                        "\"stream_options\":{}")) {
            check(
                    send("completions", INPUT.substring(0, INPUT.length() - 1) + "," + field + "}"),
                    400);
        }
        var invalid = response(false, true);
        ((ObjectNode) invalid.at("/choices/0")).put("finish_reason", "unknown");
        assertThrows(OpenAiFailure.class, () -> OpenAiChat.checkResponse(invalid));
        var first = response(true, false);
        var last = response(true, true).put("id", "another");
        var result =
                OpenAiChat.frames(Flux.just(first, last), false)
                        .collectList()
                        .block(Duration.ofSeconds(2));
        assertEquals(2, result.size());
        assertTrue(result.get(1).wire().contains("error"));
        var invalidDelta = response(true, true);
        ((ObjectNode) invalidDelta.at("/choices/0/delta")).put("content", 42);
        assertThrows(
                OpenAiFailure.class,
                () ->
                        OpenAiChat.frames(Flux.just(invalidDelta), false)
                                .blockLast(Duration.ofSeconds(2)));
    }

    @Test
    void sessionAndDeploymentCapabilities() throws Exception {
        var noSession =
                HttpRequest.newBuilder(URI.create(base + "completions"))
                        .header("Authorization", "Bearer fixture")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(INPUT))
                        .build();
        check(client.send(noSession, HttpResponse.BodyHandlers.ofString()), 400);
        var body = (ObjectNode) MAPPER.readTree(INPUT);
        body.put("model", "bound").put("reasoning_effort", "high");
        OpenAiChat.validate(body, "bound", Set.of("high"));
        assertThrows(OpenAiFailure.class, () -> OpenAiChat.validate(body, "other", null));
        body.put("reasoning_effort", "none");
        assertThrows(OpenAiFailure.class, () -> OpenAiChat.validate(body, "bound", Set.of("high")));
        body.putNull("reasoning_effort");
        OpenAiChat.validate(body, "bound", Set.of());
        assertFalse(body.has("reasoning_effort"));
    }

    @Test
    void optionalUsageAndFailureAfterStop() throws Exception {
        var first = response(true, false);
        var stop = response(true, true);
        var frames = OpenAiChat.frames(Flux.just(first, stop), true).collectList().block();
        assertEquals(3, frames.size());
        assertTrue(frames.get(1).wire().contains("\"usage\":null"));
        assertTrue(frames.get(2).wire().contains("[DONE]"));
        assertFalse(first.has("usage"));
        var stats = response(true, true);
        stats.putArray("choices");
        stats.putObject("usage")
                .put("prompt_tokens", 0)
                .put("completion_tokens", 0)
                .put("total_tokens", 0);
        var suppressed =
                OpenAiChat.frames(Flux.just(first, stop, stats), false).collectList().block();
        assertEquals(3, suppressed.size());
        assertTrue(suppressed.stream().noneMatch(f -> f.wire().contains("usage")));
        var invalid =
                OpenAiChat.frames(Flux.just(first, stop, stats, stats), true).collectList().block();
        assertEquals(2, invalid.size());
        assertTrue(invalid.get(1).wire().contains("error"));
        assertTrue(
                invalid.stream()
                        .noneMatch(f -> f.wire().contains("stop") || f.wire().contains("[DONE]")));
    }

    @Test
    void validatesOnlyOnePublicAnswer() {
        var row = response(false, true).putNull("usage");
        var message = (ObjectNode) row.at("/choices/0/message");
        message.put("reasoning_content", "private").putNull("tool_calls");
        var safe = OpenAiChat.checkResponse(row);
        assertFalse(safe.has("usage"));
        assertFalse(safe.toString().contains("private"));
        assertTrue(row.has("usage") && message.has("reasoning_content"));
        row.putObject("usage")
                .put("prompt_tokens", 0)
                .put("completion_tokens", 0)
                .put("total_tokens", 0);
        assertEquals(0, OpenAiChat.checkResponse(row).at("/usage/total_tokens").intValue());
        ((ObjectNode) row.path("usage")).put("prompt_tokens", -1);
        assertThrows(OpenAiFailure.class, () -> OpenAiChat.checkResponse(row));
        row.remove("usage");
        message.putArray("tool_calls");
        assertThrows(OpenAiFailure.class, () -> OpenAiChat.checkResponse(row));
        message.remove("tool_calls");
        var choice = (ObjectNode) row.at("/choices/0");
        choice.put("index", 1);
        assertThrows(OpenAiFailure.class, () -> OpenAiChat.checkResponse(row));
        choice.put("index", 0);
        for (String reason : List.of("tool_calls", "length", "content_filter")) {
            choice.put("finish_reason", reason);
            assertThrows(OpenAiFailure.class, () -> OpenAiChat.checkResponse(row));
        }
    }

    @Test
    void disposeWaitsForCleanup() throws Exception {
        try (var stream =
                client.send(
                                req("completions", STREAM.replace("demo", "pending"))
                                        .header("Authorization", "Bearer fixture")
                                        .build(),
                                HttpResponse.BodyHandlers.ofInputStream())
                        .body()) {
            assertTrue(stream.read() >= 0);
            var future = registration.dispose().toCompletableFuture();
            assertTrue(context.cancelled().get());
            assertFalse(future.isDone());
            assertEquals(0, app.protocolSlots().availablePermits());
            cleanup.complete(null);
            future.get(2, TimeUnit.SECONDS);
            assertEquals(1, app.protocolSlots().availablePermits());
        } finally {
            cleanup.complete(null);
        }
    }

    @Test
    void disconnectAndIndependentCapacity() throws Exception {
        try (var stream =
                client.send(
                                req("completions", STREAM.replace("demo", "slow"))
                                        .header("Authorization", "Bearer fixture")
                                        .build(),
                                HttpResponse.BodyHandlers.ofInputStream())
                        .body()) {
            assertTrue(stream.read() >= 0);
            var active = context;
            check(send("completions", INPUT), 503);
            assertEquals(404, send("history", null).statusCode());
            stream.close();
            for (int i = 0; i < 200 && !active.cancelled().get(); i++) Thread.sleep(10);
            assertTrue(active.cancelled().get());
        }
        check(send("completions", INPUT), 200);
        registration.dispose().toCompletableFuture().get(2, TimeUnit.SECONDS);
        assertEquals(404, send("completions", INPUT).statusCode());
    }
}
