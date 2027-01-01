package com.huaweicloud.agentarts.examples;

import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import static org.junit.jupiter.api.Assertions.*;

import com.huaweicloud.agentarts.sdk.runtime.AgentArtsRuntimeApp;
import com.huaweicloud.agentarts.sdk.service.runtime.RuntimeClient;
import com.huaweicloud.agentarts.sdk.service.runtime.RuntimeProtocol;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** Exercise the Java client, gateway prefix, runtime and example together without a model. */
class ManagedAgentEchoTest {
    private static final String PREFIX = "/agents/demo/invocations";
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Test
    void sevenRoutes() throws Exception {
        var app = new AgentArtsRuntimeApp(4);
        var token = UUID.randomUUID().toString();
        var registration =
                mountManagedAgent(
                        app,
                        rc ->
                                ("Bearer " + token).equals(rc.request().getHeader("Authorization"))
                                        ? new Principal("t", "user")
                                        : null,
                        new ManagedAgentEcho(),
                        false,
                        "echo",
                        Set.of("none"));
        var gateway = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var client = new RuntimeClient("local")) {
            app.run(0, "127.0.0.1");
            forward(gateway, app.getPort());
            gateway.start();
            client.setAuthToken(token);
            client.setDataPlaneEndpoint("http://127.0.0.1:" + gateway.getAddress().getPort());
            var chat =
                    client.invokeChat("demo", "s", Map.of("query", "你好")).collectList().block(WAIT);
            assertEquals("你好", chat.get(0).at("/data/content").asText());
            assertEquals("chat.final", chat.get(1).path("event").asText());
            var debug =
                    client.invokeChatPlayground(
                                    "demo", "s", Map.of("query", "hi", "system_prompt", "test-"))
                            .collectList()
                            .block(WAIT);
            assertEquals("test-hi", debug.get(0).at("/data/content").asText());
            assertFalse(
                    client.invokeChatInterrupt("demo", "s").block(WAIT).path("ok").asBoolean(true));
            assertEquals(
                    3, client.showChatHistory("demo", "s", 1).collectList().block(WAIT).size());
            var messages = List.of(Map.of("role", "user", "content", "你好", "id", "msg"));
            var body = new HashMap<String, Object>();
            body.put("messages", messages);
            body.put("reasoning_effort", null);
            var json = client.invokeOpenAiChat("demo", "s", body).single().block(WAIT);
            assertEquals("你好", json.at("/choices/0/message/content").asText());
            assertTrue(body.containsKey("reasoning_effort"));
            body.put("stream", true);
            body.put("model", "echo");
            body.put("stream_options", Map.of("include_usage", true));
            var chunks = client.invokeOpenAiChat("demo", "s", body).collectList().block(WAIT);
            assertEquals(4, chunks.size());
            assertTrue(chunks.get(0).path("usage").isNull());
            assertEquals("stop", chunks.get(2).at("/choices/0/finish_reason").asText());
            assertEquals(2, chunks.get(3).at("/usage/total_tokens").asInt());
            var ids = Map.of("threadId", "s", "runId", "r");
            var run = new HashMap<String, Object>(ids);
            run.put("messages", messages);
            run.put("state", Map.of());
            run.put("context", List.of());
            run.put("forwardedProps", Map.of());
            var options = new RuntimeProtocol.Options(null, null, null, null, "console");
            var events = client.invokeAgui("demo", "s", run, options).collectList().block(WAIT);
            assertEquals(0, events.get(0).path("id").asInt(-1));
            assertEquals(
                    "success", events.get(events.size() - 1).at("/data/outcome/type").asText());
            client.stopAgui("demo", "s", ids, options).block(WAIT);
            client.stopAgui("demo", "s", ids, options).block(WAIT);
        } finally {
            gateway.stop(0);
            registration.close();
            app.stop();
        }
    }

    // The real gateway removes the prefix before dispatch. Buffer only the bounded Echo fixture.
    private static void forward(HttpServer gateway, int port) {
        var http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        gateway.createContext(
                PREFIX + "/",
                exchange -> {
                    try (exchange) {
                        String path =
                                exchange.getRequestURI().toString().substring(PREFIX.length());
                        var request =
                                HttpRequest.newBuilder(
                                                URI.create("http://127.0.0.1:" + port + path))
                                        .timeout(WAIT)
                                        .method(
                                                exchange.getRequestMethod(),
                                                HttpRequest.BodyPublishers.ofByteArray(
                                                        exchange.getRequestBody().readAllBytes()));
                        for (String header :
                                List.of(
                                        "Content-Type",
                                        "Accept",
                                        "Authorization",
                                        "X-Hw-Agentarts-Session-Id",
                                        "X-Channel-Id")) {
                            var value = exchange.getRequestHeaders().getFirst(header);
                            if (value != null) request.header(header, value);
                        }
                        var response =
                                http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
                        response.headers()
                                .firstValue("content-type")
                                .ifPresent(
                                        value ->
                                                exchange.getResponseHeaders()
                                                        .set("Content-Type", value));
                        var bytes = response.body();
                        exchange.sendResponseHeaders(
                                response.statusCode(), bytes.length == 0 ? -1 : bytes.length);
                        if (bytes.length > 0) exchange.getResponseBody().write(bytes);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
    }
}
