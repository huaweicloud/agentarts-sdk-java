package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.Context;
import com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.OpenAiAdapter;
import com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.OpenAiFailure;
import com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.Principal;
import com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.Reply;

import io.vertx.ext.web.Route;
import io.vertx.ext.web.RoutingContext;

import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Lifecycle and request accounting for the OpenAI compatibility endpoint. */
public final class OpenAiChatRegistration implements AutoCloseable {
    static final String PATH = "/openai/v1/chat/completions";

    private static final int MAX_PENDING_REQUESTS = 64;

    private final Set<Request> active = new HashSet<>();
    private final CompletableFuture<Void> drained = new CompletableFuture<>();
    private boolean closed;
    private Route route;

    private final String boundModel;
    private final Set<String> efforts;

    private OpenAiChatRegistration(String boundModel, Set<String> efforts) {
        if (boundModel != null && boundModel.isBlank())
            throw new IllegalArgumentException("Invalid bound model");
        this.boundModel = boundModel;
        this.efforts = efforts == null ? null : Set.copyOf(efforts);
        if (efforts != null
                && !com.huaweicloud.agentarts.sdk.core.util.OpenAiWire.EFFORTS.containsAll(
                        this.efforts))
            throw new IllegalArgumentException("Invalid reasoning efforts");
    }

    static OpenAiChatRegistration mount(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            OpenAiAdapter adapter,
            boolean trustedGateway,
            String boundModel,
            Set<String> efforts) {
        Objects.requireNonNull(authenticate);
        Objects.requireNonNull(adapter);
        var registration = new OpenAiChatRegistration(boundModel, efforts);
        app.registerProtocol(
                router -> {
                    synchronized (registration) {
                        if (registration.closed) return;
                        registration.route =
                                router.post(PATH)
                                        .handler(
                                                rc ->
                                                        registration.dispatch(
                                                                app,
                                                                rc,
                                                                authenticate,
                                                                adapter,
                                                                trustedGateway))
                                        .failureHandler(
                                                rc ->
                                                        OpenAiChat.sendFailure(
                                                                rc.response(),
                                                                new OpenAiFailure(
                                                                        rc.statusCode() >= 400
                                                                                ? rc.statusCode()
                                                                                : 500)));
                    }
                });
        return app.registerManagedResource(registration);
    }

    private final class Request {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final Sinks.One<Void> stop = Sinks.one();
        final AtomicBoolean finished = new AtomicBoolean();
        CompletionStage<?> cleanup;
        Semaphore permit;

        void cancel() {
            if (!finished.get()) signalCancellation();
        }

        void signalCancellation() {
            cancelled.set(true);
            stop.tryEmitEmpty();
        }

        void finish() {
            if (!finished.compareAndSet(false, true)) return;
            if (cleanup == null) release();
            else cleanup.whenComplete((value, error) -> release());
        }

        void release() {
            synchronized (OpenAiChatRegistration.this) {
                if (!active.remove(this)) return;
                if (permit != null) permit.release();
                if (closed && active.isEmpty()) drained.complete(null);
            }
        }
    }

    private void dispatch(
            AgentArtsRuntimeApp app,
            RoutingContext rc,
            Function<RoutingContext, Principal> authenticate,
            OpenAiAdapter adapter,
            boolean trusted) {
        rc.response().putHeader("Cache-Control", "no-store");
        var request = new Request();
        synchronized (this) {
            if (closed) {
                OpenAiChat.sendFailure(rc.response(), new OpenAiFailure(503));
                return;
            }
            if (active.size() >= MAX_PENDING_REQUESTS) {
                OpenAiChat.sendFailure(rc.response(), new OpenAiFailure(429));
                return;
            }
            active.add(request);
        }
        rc.response().closeHandler(ignored -> request.cancel());
        rc.vertx()
                .executeBlocking(
                        () -> {
                            var ctx = identity(rc, authenticate, trusted, request.cancelled);
                            if (request.cancelled.get()) throw new OpenAiFailure(503);
                            var input = parse(rc);
                            OpenAiChat.validate(input, boundModel, efforts);
                            boolean streaming = input.path("stream").asBoolean(false);
                            boolean includeUsage =
                                    input.at("/stream_options/include_usage").asBoolean(false);
                            if (!app.protocolSlots().tryAcquire()) throw new OpenAiFailure(503);
                            request.permit = app.protocolSlots();
                            if (request.cancelled.get()) throw new OpenAiFailure(503);
                            var execution = Objects.requireNonNull(adapter.complete(input, ctx));
                            request.cleanup = execution.executionDone();
                            if (streaming != (execution.chunks() != null)) {
                                request.cancel();
                                throw new OpenAiFailure(500);
                            }
                            if (!streaming) {
                                return new Reply(
                                        OpenAiChat.checkResponse(execution.response()), null);
                            }
                            var frames =
                                    OpenAiChat.frames(execution.chunks(), includeUsage)
                                            .subscribeOn(Schedulers.boundedElastic())
                                            .takeUntilOther(request.stop.asMono())
                                            .doOnCancel(request::cancel)
                                            .doFinally(signal -> request.finish());
                            return Reply.events(frames);
                        },
                        false)
                .onComplete(
                        result -> {
                            if (result.failed()) {
                                request.finish();
                                OpenAiChat.sendFailure(
                                        rc.response(), OpenAiChat.failure(result.cause()));
                                return;
                            }
                            var reply = result.result();
                            if (rc.response().closed() || request.cancelled.get()) {
                                request.cancel();
                                request.finish();
                                OpenAiChat.sendFailure(rc.response(), new OpenAiFailure(503));
                            } else if (reply.stream() != null) {
                                app.sendProtocol(rc, reply.stream());
                            } else {
                                request.finish();
                                rc.response()
                                        .putHeader(
                                                "Content-Type", "application/json; charset=utf-8")
                                        .end(reply.json().toString());
                            }
                        });
    }

    public CompletionStage<Void> dispose() {
        List<Request> pending;
        synchronized (this) {
            if (closed) return drained;
            closed = true;
            if (route != null) route.remove();
            pending = List.copyOf(active);
            if (pending.isEmpty()) drained.complete(null);
        }
        // A sent response may still own its slot while adapter cleanup awaits cancellation.
        pending.forEach(Request::signalCancellation);
        return drained;
    }

    @Override
    public void close() {
        dispose().toCompletableFuture().join();
    }

    private static ObjectNode parse(RoutingContext rc) {
        try {
            var value =
                    MAPPER.reader()
                            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                            .readTree(rc.body().asString());
            if (value instanceof ObjectNode object) return object;
        } catch (Exception ignored) {
            // Return a consistent error without reflecting request contents.
        }
        throw new OpenAiFailure(400, "invalid_json", "Expected a JSON object", null);
    }

    private static Context identity(
            RoutingContext rc,
            Function<RoutingContext, Principal> authenticate,
            boolean trusted,
            AtomicBoolean cancelled) {
        var headers = rc.request().headers();
        String bearer = headers.get("Authorization");
        if (headers.getAll("Authorization").size() > 1
                || (!trusted
                        && (bearer == null
                                || bearer.length() > 4096
                                || !bearer.matches("(?i)Bearer [^\\s]+")))) {
            throw new OpenAiFailure(401);
        }
        Principal user;
        try {
            user = authenticate.apply(rc);
        } catch (Exception e) {
            throw new OpenAiFailure(401);
        }
        if (user == null
                || user.tenantId() == null
                || user.tenantId().isBlank()
                || user.subject() == null
                || user.subject().isBlank()) {
            throw new OpenAiFailure(401);
        }
        String sid = headers.get(Constants.SESSION_HEADER);
        String uid = headers.get(Constants.USER_ID_HEADER);
        if (headers.getAll(Constants.SESSION_HEADER).size() != 1
                || headers.getAll(Constants.USER_ID_HEADER).size() > 1
                || (sid != null && !sid.matches("[A-Za-z0-9_-]{1,64}"))
                || (uid != null && !uid.matches("[A-Za-z0-9_-]{1,128}"))) {
            throw new OpenAiFailure(400);
        }
        return new Context(user, sid, uid, "chatcmpl-" + UUID.randomUUID(), cancelled);
    }
}
