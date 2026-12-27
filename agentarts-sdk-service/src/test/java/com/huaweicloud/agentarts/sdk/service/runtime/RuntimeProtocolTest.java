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
    private static final String BASE = "/runtimes/demo/invocations";
    private final Map<String, Object> input =
            Map.of(
                    "threadId",
                    "T",
                    "runId",
                    "R",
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
    void aguiTerminalAndTruncation() {
        serve("data: {\"type\":\"RUN_ERROR\",\"message\":\"stopped\"}\n\ndata: malformed\n\n");
        assertEquals(
                "RUN_ERROR",
                client.invokeAgui("demo", "one", input).single().block().path("type").asText());
        assertTrue(closed.get());
        serve("data: {\"type\":\"RUN_STARTED\",\"threadId\":\"T\",\"runId\":\"R\"}\n\n");
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeAgui("demo", "one", input).collectList().block());
        serve("data: {\"type\":\"RUN_FINISHED\",\"threadId\":\"other\",\"runId\":\"R\"}\n\n");
        assertThrows(
                IllegalStateException.class,
                () -> client.invokeAgui("demo", "one", input).collectList().block());
    }
}
