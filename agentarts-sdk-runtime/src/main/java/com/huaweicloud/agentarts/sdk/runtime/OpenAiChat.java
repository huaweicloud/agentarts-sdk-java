package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.util.OpenAiWire;

import reactor.core.publisher.Flux;

import java.util.*;

/** Validate the shared wire envelope, preserving model-specific parameters and response fields. */
final class OpenAiChat {
    private OpenAiChat() {}

    static void validate(ObjectNode body, String boundModel, Set<String> efforts) {
        try {
            OpenAiWire.request(body);
        } catch (IllegalArgumentException ex) {
            String key = ex.getMessage();
            if (OpenAiWire.CLIENT_TOOLS.contains(key))
                throw new OpenAiFailure(
                        400, "unsupported_parameter", "Client-side tools are not supported", key);
            throw invalid(key);
        }
        String model = body.path("model").asText("agentarts");
        if (!model.equals("agentarts") && !model.equals(boundModel)) throw invalid("model");
        if (body.has("reasoning_effort")
                && efforts != null
                && !efforts.contains(body.path("reasoning_effort").textValue()))
            throw invalid("reasoning_effort");
    }

    private static OpenAiFailure invalid(String key) {
        return new OpenAiFailure(400, "invalid_request", "Invalid parameter: " + key, key);
    }

    static ObjectNode checkResponse(ObjectNode row) {
        try {
            return new OpenAiWire.Completion(false, false).fromAdapter(row);
        } catch (IllegalStateException invalid) {
            throw new OpenAiFailure(500);
        }
    }

    static OpenAiFailure failure(Throwable error) {
        return error instanceof OpenAiFailure publicFailure
                ? publicFailure
                : new OpenAiFailure(500);
    }

    static void sendFailure(io.vertx.core.http.HttpServerResponse response, OpenAiFailure error) {
        if (response.closed() || response.ended()) return;
        response.setStatusCode(error.status)
                .putHeader("Content-Type", "application/json; charset=utf-8")
                .end(error.body().toString());
    }

    static Flux<Frame> frames(Flux<ObjectNode> source, boolean includeUsage) {
        return Flux.defer(
                () -> {
                    var state = new OpenAiWire.Completion(true, includeUsage);
                    // Hold at most the stop and usage frames until the adapter completes cleanly.
                    var tail = new ArrayList<Frame>(2);
                    var sent = new java.util.concurrent.atomic.AtomicBoolean();
                    return source.<Frame>handle(
                                    (row, sink) -> {
                                        var result = state.fromAdapter(row);
                                        if (result == null) return;
                                        var frame = new Frame("data: " + result + "\n\n");
                                        if (state.finished()) tail.add(frame);
                                        else {
                                            sent.set(true);
                                            sink.next(frame);
                                        }
                                    })
                            .concatWith(
                                    Flux.defer(
                                            () -> {
                                                state.end();
                                                return Flux.fromIterable(tail)
                                                        .concatWithValues(
                                                                new Frame("data: [DONE]\n\n"));
                                            }))
                            .onErrorResume(
                                    error ->
                                            sent.get()
                                                    ? Flux.just(
                                                            new Frame(
                                                                    "data: "
                                                                            + failure(error).body()
                                                                            + "\n\n"))
                                                    : Flux.error(failure(error)));
                });
    }
}
