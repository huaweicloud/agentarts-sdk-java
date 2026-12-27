package com.huaweicloud.agentarts.sdk.service.runtime;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;
import com.huaweicloud.agentarts.sdk.service.http.RequestResult;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RuntimeProtocol {
    private RuntimeProtocol() {}

    public record Options(
            String bearerToken, String userId, String endpoint, Double timeoutSeconds) {
        public static final Options DEFAULT = new Options(null, null, null, null);

        @Override
        public String toString() {
            return "Protocol options [redacted]";
        }
    }

    static ObjectNode object(Object input) {
        JsonNode n = JsonUtils.MAPPER.valueToTree(input);
        if (!(n instanceof ObjectNode o)) throw new IllegalArgumentException("Expected an object");
        return o;
    }

    private static void check(RequestResult r, List<String> secrets) {
        if (r.isSuccess()) return;
        JsonNode body = r.getDataAsJson();
        if (body == null) body = JsonUtils.MAPPER.createObjectNode();
        JsonNode error = body.path("error");
        String code =
                body.path("error_code")
                        .asText(
                                error.path("code")
                                        .asText(
                                                body.path("code")
                                                        .asText(
                                                                String.valueOf(
                                                                        r.getStatusCode()))));
        String message = body.path("error_msg").asText(error.path("message").asText(r.getError()));
        throw new APIException(
                r.getStatusCode(),
                ProtocolWire.redact(code, secrets),
                ProtocolWire.redact(message, secrets));
    }

    static JsonNode interrupt(RequestResult r) {
        try (r) {
            check(r, List.of());
            JsonNode data = r.getDataAsJson();
            if (r.isStreaming()
                    || data == null
                    || !data.path("ok").isBoolean()
                    || !data.path("request_id").isTextual())
                throw new IllegalStateException("Invalid interrupt response");
            return data;
        }
    }

    static Flux<JsonNode> events(RequestResult response, JsonNode run, List<String> secrets) {
        return Flux.using(
                () -> response,
                r -> {
                    check(r, secrets);
                    boolean sse =
                            r.getHeaders().entrySet().stream()
                                    .anyMatch(
                                            e ->
                                                    e.getKey().equalsIgnoreCase("Content-Type")
                                                            && e.getValue()
                                                                    .split(";", 2)[0]
                                                                    .trim()
                                                                    .equalsIgnoreCase(
                                                                            "text/event-stream"));
                    if (!r.isStreaming() || !sse)
                        throw new IllegalStateException("Expected text/event-stream");
                    SseDecoder decoder = new SseDecoder();
                    Flux<JsonNode> events =
                            r.iterBytes()
                                    .concatMapIterable(decoder::feed)
                                    .concatWith(
                                            Flux.defer(() -> Flux.fromIterable(decoder.finish())))
                                    .map(frame -> decode(frame, run, secrets));
                    if (run == null) return events;
                    AtomicBoolean ended = new AtomicBoolean();
                    return events.takeUntil(
                                    event -> {
                                        String kind = event.path("type").asText();
                                        if (kind.equals("RUN_FINISHED")
                                                || kind.equals("RUN_ERROR")) {
                                            ended.set(true);
                                            r.close();
                                        }
                                        return ended.get();
                                    })
                            .concatWith(
                                    Mono.defer(
                                            () ->
                                                    ended.get()
                                                            ? Mono.empty()
                                                            : Mono.error(
                                                                    new IllegalStateException(
                                                                            "AG-UI stream ended"
                                                                                + " before a"
                                                                                + " terminal"
                                                                                + " event"))));
                },
                RequestResult::close);
    }

    private static JsonNode decode(SseDecoder.Frame frame, JsonNode run, List<String> secrets) {
        JsonNode data;
        try {
            data =
                    JsonUtils.MAPPER
                            .reader()
                            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                            .readTree(frame.data());
            if (data == null || data.isMissingNode()) throw new IllegalArgumentException();
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid JSON in SSE data");
        }
        if (run == null) {
            ObjectNode event = JsonUtils.MAPPER.createObjectNode().put("event", frame.event());
            if (frame.id() != null) event.put("id", frame.id());
            event.set(
                    "data",
                    frame.event().equals("chat.error")
                            ? ProtocolWire.redact(data, secrets, true)
                            : data);
            return event;
        }
        ProtocolWire.event(data);
        String type = data.path("type").asText("");
        if (!data.path("type").isTextual()
                || type.isEmpty()
                || (type.equals("RUN_ERROR") && !data.path("message").isTextual()))
            throw new IllegalStateException("Invalid AG-UI event");
        if ((type.equals("RUN_STARTED") || type.equals("RUN_FINISHED"))
                && (!run.path("threadId").equals(data.path("threadId"))
                        || !run.path("runId").equals(data.path("runId"))))
            throw new IllegalStateException("Mismatched AG-UI thread or run");
        return data;
    }
}
