package com.huaweicloud.agentarts.sdk.service.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.huaweicloud.agentarts.sdk.core.SignMode;
import com.huaweicloud.agentarts.sdk.service.http.BaseHttpClient;
import com.huaweicloud.agentarts.sdk.service.http.RequestResult;

import org.junit.jupiter.api.Test;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

class RuntimeProtocolTest {
    private final BaseHttpClient http = mock(BaseHttpClient.class);
    private final RuntimeClient client =
            new RuntimeClient("test", true, SignMode.SDK_HMAC_SHA256, null, http);
    private final AtomicBoolean closed = new AtomicBoolean();
    private static final String BASE = "/agents/demo/invocations";
    private final Map<String, Object> input =
            Map.of(
                    "threadId",
                    "T",
                    "runId",
                    "R",
                    "state",
                    Map.of(),
                    "forwardedProps",
                    Map.of(),
                    "tools",
                    List.of(),
                    "context",
                    List.of(),
                    "messages",
                    List.of());

    RuntimeProtocolTest() {
        client.setAuthToken("test");
    }

    private void serve(String wire) {
        byte[] bytes = wire.getBytes(StandardCharsets.UTF_8);
        var chunks = Flux.range(0, bytes.length).map(i -> new byte[] {bytes[i]});
        when(http.request(anyString(), anyString(), anyMap(), any(), any(), any()))
                .thenReturn(
                        Mono.just(
                                RequestResult.builder()
                                        .success(true)
                                        .statusCode(200)
                                        .streaming(true)
                                        .headers(
                                                Map.of(
                                                        "content-type",
                                                        "text/event-stream; charset=utf-8"))
                                        .byteStream(chunks)
                                        .closeAction(() -> closed.set(true))
                                        .build()));
    }

    private Map<String, Object> chat(boolean stream) {
        return Map.of(
                "model",
                "demo",
                "messages",
                List.of(Map.of("role", "user", "content", "hello")),
                "stream",
                stream);
    }

    private void json(String body, int status) throws Exception {
        when(http.request(anyString(), anyString(), anyMap(), any(), any(), any()))
                .thenReturn(
                        Mono.just(
                                RequestResult.builder()
                                        .success(true)
                                        .statusCode(status)
                                        .data(MAPPER.readTree(body))
                                        .closeAction(() -> closed.set(true))
                                        .build()));
    }

    @Test
    void nonStreamingAndLegacyInput() throws Exception {
        json(
                "{\"object\":\"chat.completion\",\"model\":\"m\",\"id\":\"a\",\"created\":1,\"choices\":[{\"index\":0,\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"hello\"}}]}",
                200);
        assertEquals(
                "hello",
                client.invokeOpenAiChat("demo", "one", chat(false))
                        .single()
                        .block()
                        .at("/choices/0/message/content")
                        .asText());
        assertTrue(closed.get());
        verify(http)
                .request(
                        eq("POST"),
                        eq(BASE + "/openai/v1/chat/completions"),
                        anyMap(),
                        any(),
                        any(),
                        any());
        assertThrows(
                IllegalArgumentException.class,
                () -> client.invokeOpenAiChat("demo", "one", Map.of("query", "old")));
    }

    @Test
    void streamAndDone() {
        serve(
                ": ping\r\n"
                    + "data: {\"object\":\"chat.completion.chunk\",\r\n"
                    + "data:"
                    + " \"id\":\"a\",\"model\":\"m\",\"created\":1,\"choices\":[{\"index\":0,\"finish_reason\":\"stop\",\"delta\":{\"role\":\"assistant\",\"content\":\"中文\"}}]}\r\n\r\n"
                    + "data: [DONE]\n\n");
        var value = client.invokeOpenAiChat("demo", "one", chat(true)).single().block();
        assertEquals("中文", value.at("/choices/0/delta/content").asText());
        assertTrue(closed.get());
    }

    @Test
    void rejectsUnsupportedInputAndTruncatedCompletion() {
        for (String key :
                List.of(
                        "tools",
                        "functions",
                        "tool_choice",
                        "function_call",
                        "parallel_tool_calls",
                        "agent_config")) {
            var body = new HashMap<>(chat(false));
            body.put(key, null);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> client.invokeOpenAiChat("demo", "one", body));
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> client.invokeOpenAiChat("demo", null, chat(false)));
        serve("data: [DONE]\n\n");
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeOpenAiChat("demo", "one", chat(true)).blockLast());
    }

    @Test
    void firstAndLateAguiErrors() {
        var body = new HashMap<>(input);
        body.put("messages", List.of(Map.of("id", "m", "role", "user", "content", "hi")));
        String error = "data: {\"type\":\"RUN_ERROR\",\"message\":\"oops\"}\n\n";
        serve(error);
        assertEquals(
                "RUN_ERROR",
                client.invokeAgui("demo", "T", body).blockLast().at("/data/type").asText());
        serve(
                "id: 0\n"
                        + "data: {\"type\":\"RUN_STARTED\",\"threadId\":\"T\",\"runId\":\"R\"}\n\n"
                        + "id: 1\n"
                        + "data: {\"type\":\"RUN_FINISHED\",\"threadId\":\"T\",\"runId\":\"R\"}\n\n"
                        + "id: 2\n"
                        + error);
        assertEquals(
                "RUN_ERROR",
                client.invokeAgui("demo", "T", body).blockLast().at("/data/type").asText());
    }

    @Test
    void truncatedStream() {
        serve("data: {\"object\":\"chat.completion.chunk\",\"choices\":[]}\n\n");
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeOpenAiChat("demo", "one", chat(true)).collectList().block());
        assertTrue(closed.get());
    }

    @Test
    void namedEventsAndHistory() {
        serve(
                ": ping\r\n"
                        + "id: T\r\n"
                        + "event: chat.delta\r\n"
                        + "data: {\"content\":\r\n"
                        + "data: \"中文\"}\r\n\r\n");
        var frame = client.invokeChat("demo", "one", Map.of("query", "hi")).single().block();
        assertEquals("T", frame.get("id").asText());
        assertEquals("中文", frame.at("/data/content").asText());
        assertTrue(closed.get());
        serve("event: history.message\ndata: {\"status\":\"done\"}");
        assertEquals(
                "done",
                client.showChatHistory("demo", "one", 2)
                        .single()
                        .block()
                        .at("/data/status")
                        .asText());
        verify(http)
                .request(
                        eq("GET"),
                        eq(BASE + "/v1/chat/history"),
                        anyMap(),
                        isNull(),
                        eq(Map.of("page_idx", List.of("2"))),
                        isNull());
        assertThrows(
                IllegalArgumentException.class, () -> client.showChatHistory("demo", "one", 0));
    }

    @Test
    void controlAndPlayground() {
        var data = MAPPER.createObjectNode().put("ok", false).put("request_id", "T");
        when(http.request(
                        eq("POST"),
                        eq(BASE + "/v1/chat/interrupt"),
                        anyMap(),
                        isNull(),
                        isNull(),
                        isNull()))
                .thenReturn(Mono.just(RequestResult.builder().success(true).data(data).build()));
        assertFalse(client.invokeChatInterrupt("demo", "one").block().get("ok").asBoolean());
        serve("event: chat.error\ndata: {\"error\":\"a+b a%2Bb\"}\n\n");
        var result =
                client.invokeChatPlayground(
                                "demo",
                                "one",
                                Map.of(
                                        "query",
                                        "hi",
                                        "skills",
                                        List.of(
                                                Map.of(
                                                        "obs",
                                                        Map.of(
                                                                "obs_url",
                                                                "https://host/archive?Signature=a%2Bb")))))
                        .single()
                        .block();
        assertEquals("[REDACTED] [REDACTED]", result.at("/data/error").asText());
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        client.invokeChatPlayground(
                                "demo",
                                "one",
                                Map.of(
                                        "query",
                                        "q",
                                        "plugins",
                                        List.of(
                                                Map.of(
                                                        "obs_url",
                                                        "https://host/a?Signature=bad")))));
    }

    @Test
    void aguiAndStop() throws Exception {
        var body = new HashMap<>(input);
        body.put("messages", List.of(Map.of("id", "m", "role", "user", "content", "hello")));
        serve(
                "id: 0\n"
                    + "data: {\"type\":\"RUN_STARTED\",\"threadId\":\"T\",\"runId\":\"R\"}\n\n"
                    + "id: 1\n"
                    + "data:"
                    + " {\"type\":\"RUN_ERROR\",\"message\":\"cancelled\",\"code\":\"RUN_CANCELLED\"}\n\n");
        var list = client.invokeAgui("demo", "T", body).collectList().block();
        assertEquals(1, list.get(1).get("id").asInt());
        assertEquals("RUN_CANCELLED", list.get(1).at("/data/code").asText());
        verify(http)
                .request(
                        eq("POST"),
                        eq(BASE + "/ag-ui/agent"),
                        argThat(h -> "T".equals(h.get("x-hw-agentarts-session-id"))),
                        any(),
                        any(),
                        any());
        json("", 204);
        client.stopAgui("demo", "T", Map.of("threadId", "T", "runId", "R")).block();
        verify(http)
                .request(eq("POST"), eq(BASE + "/ag-ui/agent/stop"), anyMap(), any(), any(), any());
    }

    @Test
    void aguiChannelAndCursorAreChecked() throws Exception {
        var options = new RuntimeProtocol.Options(null, null, null, null, "console");
        var ids = Map.of("threadId", "T", "runId", "R");
        json("", 204);
        client.stopAgui("demo", "T", ids, options).block();
        verify(http)
                .request(
                        eq("POST"),
                        eq(BASE + "/ag-ui/agent/stop"),
                        argThat(h -> "console".equals(h.get("X-Channel-Id"))),
                        any(),
                        any(),
                        any());
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        client.stopAgui(
                                "demo",
                                "T",
                                ids,
                                new RuntimeProtocol.Options(null, null, null, null, "bad\n")));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        client.stopAgui(
                                "demo", "T", Map.of("threadId", "T", "runId", "x".repeat(129))));
        var body = new HashMap<>(input);
        body.put(
                "forwardedProps",
                Map.of("agentcore", Map.of("attach", Map.of("afterSequence", 2))));
        assertThrows(IllegalArgumentException.class, () -> client.invokeAgui("demo", "T", body));
        body.put(
                "forwardedProps",
                Map.of("agentarts", Map.of("attach", Map.of("afterSequence", 2))));
        body.put("resume", List.of(Map.of("interruptId", "ask", "status", "cancelled")));
        assertThrows(IllegalArgumentException.class, () -> client.invokeAgui("demo", "T", body));
    }

    @Test
    void openAiWireIsStricterThanProviderOutput() throws Exception {
        String row =
                "{\"id\":\"c\",\"created\":1,\"object\":\"chat.completion\",\"model\":\"m\",\"choices\":[{\"index\":0,\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"hi\"}}]}";
        for (String extra :
                List.of(
                        ",\"usage\":null",
                        ",\"usage\":{\"prompt_tokens\":0,\"completion_tokens\":-1,\"total_tokens\":1}")) {
            json(row.substring(0, row.length() - 1) + extra + "}", 200);
            assertThrows(
                    IllegalStateException.class,
                    () -> client.invokeOpenAiChat("demo", "T", chat(false)).blockLast());
        }
        json(row.replace("\"content\"", "\"hidden\":true,\"content\""), 200);
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeOpenAiChat("demo", "T", chat(false)).blockLast());
        String chunk =
                row.replace("chat.completion", "chat.completion.chunk")
                        .replace("\"message\"", "\"delta\"");
        serve("data: " + chunk + "\n\n");
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeOpenAiChat("demo", "T", chat(true)).blockLast());
        String withUsage =
                "data: "
                        + chunk.replace("\"choices\"", "\"usage\":null,\"choices\"")
                        + "\n\ndata: [DONE]\n\n";
        serve(withUsage);
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeOpenAiChat("demo", "T", chat(true)).blockLast());
        var request = new HashMap<>(chat(true));
        request.remove("model");
        request.put("reasoning_effort", null);
        request.put("stream_options", Map.of("include_usage", true));
        serve(withUsage);
        assertTrue(
                client.invokeOpenAiChat("demo", "T", request)
                        .single()
                        .block()
                        .path("usage")
                        .isNull());
        assertTrue(request.containsKey("reasoning_effort"));
    }

    @Test
    void attachAndTerminalValidation() {
        var body = new HashMap<>(input);
        body.put(
                "forwardedProps",
                Map.of("agentarts", Map.of("attach", Map.of("afterSequence", 2))));
        serve(
                "id: 3\n"
                    + "data:"
                    + " {\"type\":\"RUN_FINISHED\",\"threadId\":\"T\",\"runId\":\"R\",\"outcome\":{\"type\":\"success\"}}\n\n");
        assertEquals(3, client.invokeAgui("demo", "T", body).single().block().get("id").asInt());
        serve(
                "id: 3\n"
                    + "data:"
                    + " {\"type\":\"RUN_FINISHED\",\"threadId\":\"T\",\"runId\":\"R\",\"outcome\":{\"type\":\"interrupt\",\"interrupts\":[{}]}}\n\n");
        assertThrows(
                RuntimeException.class,
                () -> client.invokeAgui("demo", "T", body).collectList().block());
        assertTrue(closed.get());
    }
}
