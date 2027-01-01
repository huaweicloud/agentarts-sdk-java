package com.huaweicloud.agentarts.sdk.service.runtime;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import com.huaweicloud.agentarts.sdk.core.util.OpenAiWire;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;
import com.huaweicloud.agentarts.sdk.service.http.RequestResult;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RuntimeProtocol {
    private RuntimeProtocol() {}

    public record Options(
            String bearerToken,
            String userId,
            String endpoint,
            Double timeoutSeconds,
            String channelId) {
        public Options(String bearerToken, String userId, String endpoint, Double timeoutSeconds) {
            this(bearerToken, userId, endpoint, timeoutSeconds, null);
        }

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

    static JsonNode json(RequestResult r, String expected) {
        try (r) {
            check(r, List.of());
            JsonNode data = r.getDataAsJson();
            if (r.isStreaming()
                    || data == null
                    || !expected.equals(data.path("object").textValue()))
                throw new IllegalStateException("Unexpected response object");
            if (expected.equals("chat.completion"))
                return new OpenAiWire.Completion(false, false).fromWire(data);
            return data;
        }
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

    static Flux<JsonNode> legacyEvents(RequestResult response, List<String> secrets) {
        return Flux.using(
                () -> response,
                r -> {
                    check(r, secrets);
                    requireSse(r);
                    var decoder = new SseDecoder();
                    return r.iterBytes()
                            .concatMapIterable(decoder::feed)
                            .concatWith(Flux.defer(() -> Flux.fromIterable(decoder.finish())))
                            .map(
                                    frame -> {
                                        JsonNode data = decode(frame, null);
                                        var result =
                                                JsonUtils.MAPPER
                                                        .createObjectNode()
                                                        .put("event", frame.event());
                                        if (frame.id() != null) result.put("id", frame.id());
                                        result.set(
                                                "data",
                                                frame.event().equals("chat.error")
                                                        ? ProtocolWire.redact(data, secrets, true)
                                                        : data);
                                        return result;
                                    });
                },
                RequestResult::close);
    }

    static void stopped(RequestResult response) {
        try (response) {
            check(response, List.of());
            if (response.getStatusCode() != 204)
                throw new IllegalStateException("Expected HTTP 204");
        }
    }

    static Flux<JsonNode> events(RequestResult response, JsonNode run, boolean includeUsage) {
        return Flux.using(
                () -> response,
                r -> {
                    check(r, List.of());
                    requireSse(r);
                    var decoder = new SseDecoder();
                    var frames =
                            r.iterBytes()
                                    .concatMapIterable(decoder::feed)
                                    .concatWith(
                                            Flux.defer(() -> Flux.fromIterable(decoder.finish())));
                    if (run == null) return completions(frames, includeUsage);
                    var state = new AguiStream(run);
                    return frames.map(state::accept)
                            .takeUntil(item -> state.failed)
                            .concatWith(
                                    Mono.defer(
                                            () ->
                                                    state.finished || state.failed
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

    private static Flux<JsonNode> completions(Flux<SseDecoder.Frame> frames, boolean includeUsage) {
        var completion = new OpenAiWire.Completion(true, includeUsage);
        var done = new AtomicBoolean();
        return frames.<JsonNode>handle(
                        (frame, sink) -> {
                            if ("[DONE]".equals(frame.data())) {
                                completion.end();
                                done.set(true);
                                sink.complete();
                            } else {
                                var data = decode(frame, null);
                                if (data.has("error"))
                                    throw new IllegalStateException("Chat completion failed");
                                sink.next(completion.fromWire(data));
                            }
                        })
                .concatWith(
                        Mono.defer(
                                () ->
                                        done.get()
                                                ? Mono.empty()
                                                : Mono.error(
                                                        new IllegalStateException(
                                                                "Chat stream ended before"
                                                                        + " [DONE]"))));
    }

    private static final class AguiStream {
        final JsonNode run;
        long sequence;
        boolean finished, failed;

        AguiStream(JsonNode run) {
            this.run = run;
            sequence = ProtocolWire.attachSequence(run);
        }

        JsonNode accept(SseDecoder.Frame frame) {
            var data = decode(frame, run);
            String kind = data.path("type").asText();
            failed = "RUN_ERROR".equals(kind);
            if (finished && !failed)
                throw new IllegalStateException("Unexpected event after RUN_FINISHED");
            String raw = frame.id();
            if (raw == null && failed) raw = Long.toString(sequence + 1);
            if (raw == null || !raw.matches("[0-9]{1,19}"))
                throw new IllegalStateException("Missing AG-UI event sequence");
            long id;
            try {
                id = Long.parseLong(raw);
            } catch (NumberFormatException ex) {
                throw new IllegalStateException("Invalid AG-UI event sequence");
            }
            if (id <= sequence
                    || (sequence == -1
                            && (!"0".equals(raw) || !(failed || "RUN_STARTED".equals(kind)))))
                throw new IllegalStateException("Invalid AG-UI event sequence");
            sequence = id;
            finished = "RUN_FINISHED".equals(kind);
            return JsonUtils.MAPPER.createObjectNode().put("id", id).set("data", data);
        }
    }

    private static void requireSse(RequestResult r) {
        boolean sse =
                r.getHeaders().entrySet().stream()
                        .anyMatch(
                                e ->
                                        e.getKey().equalsIgnoreCase("Content-Type")
                                                && e.getValue()
                                                        .split(";", 2)[0]
                                                        .trim()
                                                        .equalsIgnoreCase("text/event-stream"));
        if (!r.isStreaming() || !sse) throw new IllegalStateException("Expected text/event-stream");
    }

    private static JsonNode decode(SseDecoder.Frame frame, JsonNode run) {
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
        if (run == null) return data;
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
