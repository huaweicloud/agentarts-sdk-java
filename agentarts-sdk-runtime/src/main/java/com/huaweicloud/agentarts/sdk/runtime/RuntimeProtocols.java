package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;

import io.vertx.ext.web.RoutingContext;

import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Optional Vert.x routes. Callbacks establish identity and own the business-side turn state. */
public final class RuntimeProtocols {
    private RuntimeProtocols() {}

    public record Principal(String tenantId, String subject) {}

    public record Context(
            Principal principal,
            String sessionId,
            String userId,
            String requestId,
            AtomicBoolean cancelled) {
        Context withId(String id) {
            return new Context(principal, sessionId, userId, id, cancelled);
        }
    }

    public record Event(String event, String id, ObjectNode data) {}

    public record Execution(Flux<Event> events, String turnId, CompletionStage<?> executionDone) {
        public Execution(Flux<Event> events) {
            this(events, null, null);
        }
    }

    public record History(List<JsonNode> messages, int totalPages) {}

    public interface ManagedChat {
        Execution startChat(ObjectNode input, Context context);

        Execution answerQuestion(ObjectNode input, Context context);

        ObjectNode interrupt(String intent, Context context);

        History readHistory(int page, int pageSize, Context context);
    }

    public interface Playground extends ManagedChat {
        Execution startPlayground(
                ObjectNode input, Context context, io.vertx.core.MultiMap headers);
    }

    record Frame(String wire) {}

    record Reply(JsonNode json, Flux<Frame> stream) {
        static Reply events(Flux<Frame> stream) {
            return new Reply(null, stream);
        }
    }

    static final class Failure extends RuntimeException {
        final int status;

        Failure(int status) {
            this.status = status;
        }
    }

    static void sendFailure(io.vertx.core.http.HttpServerResponse response, int status) {
        String message = status == 500 ? "Internal Server Error" : "Protocol request failed";
        response.setStatusCode(status)
                .putHeader("Content-Type", "application/json")
                .end(
                        MAPPER.createObjectNode()
                                .put("code", status)
                                .put("message", message)
                                .toString());
    }

    interface Route {
        Reply handle(RoutingContext rc, Context ctx, ObjectNode body) throws Exception;
    }

    static void route(
            AgentArtsRuntimeApp app,
            RoutingContext rc,
            Function<RoutingContext, Principal> auth,
            boolean trusted,
            boolean agui,
            Route handler) {
        rc.vertx()
                .executeBlocking(
                        () -> {
                            var req = rc.request();
                            String authHeader = req.getHeader("Authorization");
                            if (!agui && !trusted) {
                                if (authHeader == null || authHeader.isBlank())
                                    throw new Failure(401);
                                require(authHeader.length() <= 4096);
                                if (authHeader.matches(
                                        "(?i)(V11-HMAC-SHA256|SDK-ECDSA-P256-SHA256)\\s.*")) {
                                    require(
                                            "UNSIGNED-PAYLOAD"
                                                    .equals(req.getHeader("x-sdk-content-sha256")));
                                    if (req.path().endsWith("/completions"))
                                        require(
                                                Objects.toString(req.getHeader("x-sdk-date"), "")
                                                        .matches("[0-9]{8}T[0-9]{6}Z"));
                                }
                            }
                            Principal principal;
                            try {
                                principal = auth.apply(rc);
                            } catch (Exception e) {
                                throw new Failure(401);
                            }
                            if (principal == null
                                    || principal.tenantId() == null
                                    || principal.subject() == null
                                    || principal.tenantId().isBlank()
                                    || principal.subject().isBlank()) throw new Failure(401);
                            String sid = req.getHeader(Constants.SESSION_HEADER),
                                    uid = req.getHeader(Constants.USER_ID_HEADER);
                            require(
                                    req.headers().getAll(Constants.SESSION_HEADER).size() <= 1
                                            && req.headers().getAll(Constants.USER_ID_HEADER).size()
                                                    <= 1);
                            require(
                                    (agui && sid == null)
                                            || (sid != null && sid.matches("[A-Za-z0-9_-]{1,64}")));
                            require(uid == null || uid.matches("[A-Za-z0-9_-]{1,128}"));
                            Context ctx =
                                    new Context(
                                            principal,
                                            sid,
                                            uid,
                                            UUID.randomUUID().toString(),
                                            new AtomicBoolean());
                            String raw = rc.body().asString();
                            ObjectNode body = MAPPER.createObjectNode();
                            if (raw != null && !raw.isEmpty()) {
                                try {
                                    body =
                                            (ObjectNode)
                                                    MAPPER.reader()
                                                            .with(
                                                                    com.fasterxml.jackson.databind
                                                                            .DeserializationFeature
                                                                            .FAIL_ON_TRAILING_TOKENS)
                                                            .readTree(raw);
                                    require(body != null);
                                } catch (Exception bad) {
                                    throw new Failure(400);
                                }
                            } else if (!req.path().endsWith("/interrupt")
                                    && !req.path().endsWith("/history")) throw new Failure(400);
                            return handler.handle(rc, ctx, body);
                        },
                        false)
                .onComplete(
                        result -> {
                            if (result.failed()) {
                                Throwable t = result.cause();
                                int code =
                                        t instanceof Failure f
                                                ? f.status
                                                : t instanceof IllegalArgumentException ? 400 : 500;
                                sendFailure(rc.response(), code);
                            } else {
                                Reply reply = result.result();
                                if (reply.stream != null) {
                                    if (rc.response().closed())
                                        reply.stream
                                                .subscribe(ignored -> {}, ignored -> {})
                                                .dispose();
                                    else app.sendProtocol(rc, reply.stream);
                                } else
                                    rc.response()
                                            .putHeader("Content-Type", "application/json")
                                            .end(reply.json.toString());
                            }
                        });
    }

    private static final Set<String> REQUIRED =
            Set.of(
                    "chat.error",
                    "chat.tool_call",
                    "chat.tool_update",
                    "chat.processing_status",
                    "chat.usage_metadata",
                    "chat.usage_summary",
                    "context.usage",
                    "chat.interrupt_result",
                    "chat.invocation_paused");
    private static final Set<String> OPTIONAL =
            Set.of(
                    "chat.delta",
                    "chat.reasoning",
                    "chat.final",
                    "chat.tool_result",
                    "chat.ask_user_question",
                    "keepalive");

    private record Key(Principal principal, String session, String question) {}

    private record Pending(String internal, String source, String turn, List<String> secrets) {}

    public static void mountManagedChatHttp(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            ManagedChat adapter,
            boolean trustedGateway) {
        Objects.requireNonNull(authenticate);
        Objects.requireNonNull(adapter);
        var registry = new ConcurrentHashMap<Key, Pending>();
        app.registerProtocol(
                router -> {
                    var routes = new ArrayList<>(List.of("completions", "history", "interrupt"));
                    if (adapter instanceof Playground) routes.add("playground");
                    for (String action : routes) {
                        String path = "/v1/chat/" + action;
                        (action.equals("history") ? router.get(path) : router.post(path))
                                .handler(
                                        rc ->
                                                route(
                                                        app,
                                                        rc,
                                                        authenticate,
                                                        trustedGateway,
                                                        false,
                                                        (request, ctx, body) ->
                                                                handle(
                                                                        app, request, action,
                                                                        adapter, ctx, body,
                                                                        registry)));
                    }
                });
    }

    private static Frame frame(Event event) {
        String id = event.id;
        require(id == null || id.matches("[^\\r\\n\\x00]{0,128}"));
        return new Frame(
                (id == null ? "" : "id: " + id + "\n")
                        + "event: "
                        + event.event
                        + "\ndata: "
                        + event.data
                        + "\n\n");
    }

    private static ObjectNode ids(Context ctx) {
        return MAPPER.createObjectNode()
                .put("session_id", ctx.sessionId)
                .put("request_id", ctx.requestId);
    }

    private static Reply handle(
            AgentArtsRuntimeApp app,
            RoutingContext rc,
            String action,
            ManagedChat cb,
            Context ctx,
            ObjectNode body,
            ConcurrentMap<Key, Pending> registry) {
        if (action.equals("history")) {
            List<String> pages = rc.queryParam("page_idx");
            require(pages.size() <= 1 && (pages.isEmpty() || pages.get(0).matches("[0-9]{1,9}")));
            int idx = pages.isEmpty() ? 1 : Integer.parseInt(pages.get(0));
            require(idx >= 1 && idx <= 10000);
            History page = cb.readHistory(idx, 50, ctx);
            if (page.totalPages < 1 || page.totalPages > 10000 || page.messages.size() > 50)
                throw new Failure(500);
            var base =
                    ids(ctx).put("event_type", "history.message")
                            .put("page_idx", idx)
                            .put("total_pages", page.totalPages);
            List<Frame> frames = new ArrayList<>();
            for (JsonNode msg : page.messages) {
                if (!ctx.sessionId.equals(msg.path("session_id").asText(ctx.sessionId))
                        || !Set.of("user", "assistant").contains(msg.path("role").asText()))
                    throw new Failure(500);
                frames.add(
                        frame(
                                new Event(
                                        "history.message",
                                        ctx.requestId,
                                        base.deepCopy().set("message", msg))));
            }
            frames.add(
                    frame(new Event("history.message", ctx.requestId, base.put("status", "done"))));
            return Reply.events(Flux.fromIterable(frames));
        }
        if (action.equals("interrupt")) {
            String intent = body.has("intent") ? body.path("intent").asText() : "cancel";
            require(Set.of("cancel", "pause", "supplement", "resume").contains(intent));
            var result = cb.interrupt(intent, ctx);
            if (!result.path("request_id").isTextual()
                    || !result.path("ok").isBoolean()
                    || (result.has("data")
                            && !intent.equals(result.at("/data/result/intent").asText())))
                throw new Failure(500);
            if (result.path("ok").asBoolean() && Set.of("cancel", "supplement").contains(intent))
                registry.entrySet()
                        .removeIf(
                                e ->
                                        e.getKey().principal.equals(ctx.principal)
                                                && e.getKey().session.equals(ctx.sessionId)
                                                && e.getValue()
                                                        .turn
                                                        .equals(
                                                                result.path("request_id")
                                                                        .asText()));
            return new Reply(result, null);
        }
        boolean debug = action.equals("playground");
        boolean start = debug || body.has("query");
        if (debug) PlaygroundValidation.validate(body);
        List<String> secrets = debug ? ProtocolWire.playground(body) : List.of();
        Execution execution;
        String turn = ctx.requestId;
        if (start) {
            require(
                    body.path("query").isTextual()
                            && body.path("query").asText().length() <= 1048576);
            for (String key : List.of("request_id", "source", "answers", "status"))
                require(!body.has(key));
            if (!debug && body.has("project_dir")) {
                String dir = body.path("project_dir").asText();
                require(
                        dir.startsWith("/")
                                && dir.length() <= 1000
                                && !dir.matches("(?s).*[\\x00\\r\\n;|&$\\\\!{}\\x60].*")
                                && !java.nio.file.Path.of(dir).normalize().toString().equals("/"));
            }
            if (!app.protocolSlots().tryAcquire()) throw new Failure(503);
            try {
                execution =
                        Objects.requireNonNull(
                                debug
                                        ? ((Playground) cb)
                                                .startPlayground(body, ctx, rc.request().headers())
                                        : cb.startChat(body, ctx));
                Objects.requireNonNull(execution.events);
            } catch (RuntimeException t) {
                app.protocolSlots().release();
                throw new Failure(500);
            } catch (Error t) {
                app.protocolSlots().release();
                throw t;
            }
        } else {
            String question = body.path("request_id").asText("");
            String source = body.path("source").asText();
            require(
                    question.matches("[^\\r\\n\\x00]{1,128}")
                            && body.path("request_id").isTextual());
            require(
                    Set.of("permission_interrupt", "confirm_interrupt", "ask_user_interrupt")
                            .contains(source));
            JsonNode answers = body.path("answers");
            require(
                    (!body.has("answers") || answers.isArray())
                            && switch (body.path("status").asText()) {
                                case "answered" -> answers.size() >= 1 && answers.size() <= 4;
                                case "skipped" -> answers.isEmpty();
                                default -> false;
                            });
            for (JsonNode answer : answers) {
                JsonNode selected = answer.path("selected_options");
                require(selected.isArray() && selected.size() <= 50);
                Set<String> seen = new HashSet<>();
                for (JsonNode opt : selected)
                    require(
                            opt.isTextual()
                                    && !opt.asText().isEmpty()
                                    && opt.asText().length() <= 512
                                    && seen.add(opt.asText()));
            }
            Key key = new Key(ctx.principal, ctx.sessionId, question);
            Pending p = registry.get(key);
            if (cb instanceof Playground) {
                if (p == null || !source.equals(p.source) || !registry.remove(key, p))
                    throw new Failure(404);
                question = p.internal;
                secrets = p.secrets;
                body.put("request_id", question);
            }
            try {
                execution = cb.answerQuestion(body, ctx.withId(question));
            } catch (RuntimeException t) {
                if (p != null) registry.putIfAbsent(key, p);
                throw new Failure(500);
            }
            turn = p == null ? question : p.turn;
            if (execution == null || execution.events == null) {
                ctx.cancelled.set(true);
                throw new Failure(500);
            }
            if (execution.turnId != null) {
                String resolved = execution.turnId;
                if (resolved.length() > 128
                        || !resolved.matches("[^\\r\\n\\x00]+")
                        || (p != null && !p.turn.equals(resolved))) {
                    ctx.cancelled.set(true);
                    throw new Failure(500);
                }
                turn = resolved;
            }
        }
        Context output = ctx.withId(turn);
        List<String> mask = secrets;
        if (start && execution.executionDone != null)
            execution.executionDone.whenComplete((v, e) -> app.protocolSlots().release());
        AtomicBoolean end = new AtomicBoolean(), started = new AtomicBoolean();
        Event incomplete = new Event("incomplete", null, null);
        // Queue failure behind any pending data. A fail-fast merge would discard the first delta.
        Flux<Event> source =
                execution.events.concatWithValues(incomplete).onErrorReturn(incomplete);
        Flux<Event> heartbeat =
                Flux.interval(Duration.ofSeconds(10))
                        .onBackpressureDrop()
                        .map(i -> new Event("keepalive", output.requestId, ids(output)));
        Flux<Frame> frames =
                Flux.merge(1, source, heartbeat)
                        .map(
                                event -> {
                                    if (event == incomplete) throw new Failure(500);
                                    String name = event.event;
                                    ObjectNode data = event.data.deepCopy();
                                    require(REQUIRED.contains(name) || OPTIONAL.contains(name));
                                    require(
                                            event.id == null
                                                    || event.id.isEmpty()
                                                    || event.id.equals(output.requestId));
                                    require(
                                            !data.has("session_id")
                                                    || output.sessionId.equals(
                                                            data.get("session_id").textValue()));
                                    boolean ask = name.equals("chat.ask_user_question");
                                    if (!ask && !name.equals("chat.invocation_paused"))
                                        require(
                                                !data.has("request_id")
                                                        || output.requestId.equals(
                                                                data.get("request_id")
                                                                        .textValue()));
                                    if (name.equals("chat.delta") || name.equals("chat.reasoning"))
                                        require(
                                                data.path("content").isTextual()
                                                        && data.get("content").textValue().length()
                                                                <= 2048);
                                    if (name.equals("chat.final") && data.has("final_mode"))
                                        require(
                                                Set.of("append", "replace_turn", "patch_segment")
                                                        .contains(
                                                                data.path("final_mode").asText()));
                                    String type =
                                            name.equals("context.usage") ? "chat.usage" : name;
                                    require(type.equals(data.path("event_type").asText(type)));
                                    if (REQUIRED.contains(name)) data.put("event_type", type);
                                    if (name.equals("context.usage"))
                                        data.put("request_id", output.requestId);
                                    if (name.equals("chat.error"))
                                        data = (ObjectNode) ProtocolWire.redact(data, mask, true);
                                    if (ask && cb instanceof Playground) {
                                        String internal = data.path("request_id").asText("");
                                        require(
                                                internal.matches("[^\\r\\n\\x00]{1,128}")
                                                        && registry.size() < 1024);
                                        String id =
                                                mask.isEmpty()
                                                        ? internal
                                                        : "playground-question-"
                                                                + UUID.randomUUID();
                                        Key key = new Key(output.principal, output.sessionId, id);
                                        Pending item =
                                                new Pending(
                                                        internal,
                                                        data.path("source").asText(),
                                                        output.requestId,
                                                        mask);
                                        require(registry.putIfAbsent(key, item) == null);
                                        if (execution.executionDone == null)
                                            rc.vertx()
                                                    .setTimer(
                                                            300000,
                                                            timer -> {
                                                                if (registry.remove(key, item))
                                                                    output.cancelled.set(true);
                                                            });
                                        else
                                            execution.executionDone.whenComplete(
                                                    (v, e) -> registry.remove(key, item));
                                        data.put("request_id", id);
                                    }
                                    end.set(
                                            ask
                                                    || name.equals("chat.final")
                                                    || name.equals("chat.error")
                                                    || (name.equals("chat.interrupt_result")
                                                            && data.path("success").asBoolean()
                                                            && Set.of("cancel", "supplement")
                                                                    .contains(
                                                                            data.path("intent")
                                                                                    .asText())));
                                    return frame(new Event(name, event.id, data));
                                })
                        .takeUntil(ignored -> end.get())
                        .doOnNext(ignored -> started.set(true))
                        .onErrorResume(
                                t -> {
                                    output.cancelled.set(true);
                                    if (!started.get()) return Flux.error(new Failure(500));
                                    return Flux.just(
                                            frame(
                                                    new Event(
                                                            "chat.error",
                                                            output.requestId,
                                                            ids(output)
                                                                    .put("event_type", "chat.error")
                                                                    .put(
                                                                            "error",
                                                                            "Internal Server"
                                                                                + " Error"))));
                                })
                        .doOnCancel(() -> output.cancelled.set(true))
                        .doFinally(
                                signal -> {
                                    if (start && execution.executionDone == null)
                                        app.protocolSlots().release();
                                });
        return Reply.events(frames);
    }
}
