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
            AtomicBoolean cancelled,
            String channelId) {
        public Context(
                Principal principal,
                String sessionId,
                String userId,
                String requestId,
                AtomicBoolean cancelled) {
            this(principal, sessionId, userId, requestId, cancelled, "web");
        }

        Context withId(String id) {
            return new Context(principal, sessionId, userId, id, cancelled, channelId);
        }
    }

    /** Backend for the isolated OpenAI Chat Completions route. */
    @FunctionalInterface
    public interface OpenAiAdapter {
        OpenAiExecution complete(ObjectNode input, Context context);
    }

    /** Mount the OpenAI-compatible completion route at /openai/v1/chat/completions. */
    public static OpenAiChatRegistration mountOpenAiChatHttp(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            OpenAiAdapter adapter,
            boolean trustedGateway) {
        return mountOpenAiChatHttp(app, authenticate, adapter, trustedGateway, null, null);
    }

    /**
     * Omitted model and agentarts select the deployment. A null effort set defers capability checks
     * to the Harness.
     */
    public static OpenAiChatRegistration mountOpenAiChatHttp(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            OpenAiAdapter adapter,
            boolean trustedGateway,
            String boundModel,
            Set<String> reasoningEfforts) {
        return OpenAiChatRegistration.mount(
                app, authenticate, adapter, trustedGateway, boundModel, reasoningEfforts);
    }

    /**
     * Return one complete chat.completion or a publisher of chat.completion.chunk objects. The
     * runtime adds SSE framing and [DONE]. An optional cleanup stage keeps the invocation permit
     * until the adapter has released its external resources.
     */
    public record OpenAiExecution(
            ObjectNode response, Flux<ObjectNode> chunks, CompletionStage<?> executionDone) {
        public OpenAiExecution {
            if ((response == null) == (chunks == null))
                throw new IllegalArgumentException("Choose JSON or streaming");
        }

        public static OpenAiExecution json(ObjectNode response) {
            return new OpenAiExecution(response, null, null);
        }

        public static OpenAiExecution stream(Flux<ObjectNode> chunks) {
            return new OpenAiExecution(null, chunks, null);
        }
    }

    /**
     * Explicitly public API error. Never put secrets or raw adapter exceptions in publicMessage.
     */
    public static final class OpenAiFailure extends RuntimeException {
        final int status;
        final String code;
        final String publicMessage;
        final String param;

        public OpenAiFailure(int status) {
            this(status, null);
        }

        public OpenAiFailure(int status, String code) {
            this(status, code, null, null);
        }

        public OpenAiFailure(int status, String code, String publicMessage, String param) {
            this.status = status >= 400 && status <= 599 ? status : 500;
            this.code =
                    code != null
                            ? code
                            : switch (this.status) {
                                case 401 -> "invalid_api_key";
                                case 403 -> "permission_denied";
                                case 408 -> "request_timeout";
                                case 413 -> "payload_too_large";
                                case 503 -> "service_unavailable";
                                case 404 -> "not_found";
                                case 429 -> "rate_limit_exceeded";
                                default ->
                                        this.status >= 500 ? "internal_error" : "invalid_request";
                            };
            this.publicMessage = publicMessage;
            this.param = param;
        }

        ObjectNode body() {
            var root = MAPPER.createObjectNode();
            var type =
                    switch (status) {
                        case 401 -> "authentication_error";
                        case 403 -> "permission_error";
                        case 408 -> "timeout_error";
                        case 429 -> "rate_limit_error";
                        default -> status >= 500 ? "server_error" : "invalid_request_error";
                    };
            String message =
                    publicMessage == null
                            ? io.netty.handler.codec.http.HttpResponseStatus.valueOf(status)
                                    .reasonPhrase()
                            : publicMessage;
            root.putObject("error")
                    .put("message", message)
                    .put("type", type)
                    .put("param", param)
                    .put("code", code);
            return root;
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

    /** A single user-supplied Harness, with independent callbacks for each protocol. */
    public interface ManagedAgentHarness extends Playground, OpenAiAdapter, AguiAgent.Execute {}

    /** The application also owns these registrations and closes them on shutdown. */
    public record ManagedAgentRegistration(
            ManagedChatRegistration chat, OpenAiChatRegistration openai, AguiAgent agui)
            implements AutoCloseable {
        @Override
        public void close() {
            var chatDone = chat.dispose();
            var openaiDone = openai.dispose();
            agui.close();
            CompletableFuture.allOf(
                            chatDone.toCompletableFuture(), openaiDone.toCompletableFuture())
                    .join();
        }
    }

    /** Mount all seven Managed Agent routes before app.run. Uses process-local AG-UI state. */
    public static ManagedAgentRegistration mountManagedAgent(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            ManagedAgentHarness harness,
            boolean trustedGateway) {
        return mountManagedAgent(app, authenticate, harness, trustedGateway, null, null);
    }

    public static ManagedAgentRegistration mountManagedAgent(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            ManagedAgentHarness harness,
            boolean trustedGateway,
            String boundModel,
            Set<String> reasoningEfforts) {
        var agui =
                new AguiAgent(
                        "managed-agent",
                        new AguiAgent.MemoryStorage(),
                        Objects.requireNonNull(harness));
        var openai =
                mountOpenAiChatHttp(
                        app, authenticate, harness, trustedGateway, boundModel, reasoningEfforts);
        var chat =
                mountManagedChatHttp(
                        app, authenticate, harness, trustedGateway, new ManagedChatOptions());
        agui.mount(
                app,
                rc -> {
                    var headers = rc.request().headers().getAll("Authorization");
                    if (headers.size() > 1
                            || (!trustedGateway && (headers.isEmpty() || headers.get(0).isBlank())))
                        return null;
                    return authenticate.apply(rc);
                });
        return new ManagedAgentRegistration(chat, openai, agui);
    }

    record Frame(String wire) {}

    record Reply(JsonNode json, Flux<Frame> stream) {
        static Reply events(Flux<Frame> stream) {
            return new Reply(null, stream);
        }
    }

    /** Adapter error. The code is public only if explicitly mapped for Playground. */
    public static final class Failure extends RuntimeException {
        final int status;
        final String code;
        private final String publicMessage;

        public Failure(int status) {
            this(status, null);
        }

        public Failure(int status, String code) {
            this(status, code, null);
        }

        private Failure(int status, String code, String publicMessage) {
            this.status = status >= 400 && status <= 599 ? status : 500;
            this.code = code;
            this.publicMessage = publicMessage;
        }
    }

    private static String reason(int status) {
        String message =
                io.netty.handler.codec.http.HttpResponseStatus.valueOf(status).reasonPhrase();
        return message.endsWith("(" + status + ")") ? "Request failed" : message;
    }

    static void sendFailure(io.vertx.core.http.HttpServerResponse response, int status) {
        sendFailure(response, new Failure(status));
    }

    static void sendFailure(io.vertx.core.http.HttpServerResponse response, Failure failure) {
        var body =
                MAPPER.createObjectNode()
                        .put("code", failure.status)
                        .put("message", reason(failure.status));
        if (failure.code != null && failure.publicMessage != null)
            body.put("error_code", failure.code).put("error_msg", failure.publicMessage);
        response.setStatusCode(failure.status)
                .putHeader("Content-Type", "application/json; charset=utf-8")
                .end(body.toString());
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
        route(app, rc, auth, trusted, agui, handler, null, null);
    }

    private static void route(
            AgentArtsRuntimeApp app,
            RoutingContext rc,
            Function<RoutingContext, Principal> auth,
            boolean trusted,
            boolean agui,
            Route handler,
            ManagedChatRegistration registration,
            String action) {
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
                                            registration == null
                                                    ? new AtomicBoolean()
                                                    : registration.signal(rc));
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
                            try {
                                if (result.failed()) {
                                    Throwable t = result.cause();
                                    Failure failure =
                                            t instanceof Failure f
                                                    ? f
                                                    : new Failure(
                                                            t instanceof IllegalArgumentException
                                                                    ? 400
                                                                    : 500);
                                    if (!rc.response().closed())
                                        sendFailure(
                                                rc.response(),
                                                registration == null
                                                        ? failure
                                                        : registration.failure(action, failure));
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
                            } finally {
                                if (registration != null) registration.release();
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

    public record PlaygroundLimits(
            int maxSkills, int maxPlugins, int maxMcpServers, int maxAllowedTools) {
        public PlaygroundLimits() {
            this(50, 10, 50, 100);
        }

        public PlaygroundLimits {
            if (maxSkills < 0 || maxPlugins < 0 || maxMcpServers < 0 || maxAllowedTools < 0)
                throw new IllegalArgumentException("Playground limits must be nonnegative");
        }
    }

    public record ManagedChatOptions(
            PlaygroundLimits playgroundLimits,
            Map<String, String> playgroundErrorMessages,
            int maxRequests,
            int heartbeatMs,
            int playgroundQuestionTimeoutMs) {
        public ManagedChatOptions() {
            this(new PlaygroundLimits(), Map.of(), 64, 10000, 300000);
        }

        public ManagedChatOptions {
            Objects.requireNonNull(playgroundLimits);
            playgroundErrorMessages = Map.copyOf(playgroundErrorMessages);
            if (maxRequests <= 0 || heartbeatMs <= 0 || playgroundQuestionTimeoutMs <= 0)
                throw new IllegalArgumentException("Managed Chat settings must be positive");
        }
    }

    private record Key(Principal principal, String session, String question) {
        Key(Context ctx, String id) {
            this(ctx.principal, ctx.sessionId, id);
        }
    }

    private static final class Turn {
        final Context owner;
        final List<String> secrets;
        boolean finished;
        boolean detached;
        Pending pending;

        Turn(Context owner, List<String> secrets) {
            this.owner = owner;
            this.secrets = secrets;
        }
    }

    private static final class Pending {
        final Turn turn;
        final Key internal;
        final Key alias;
        final Context context;
        final io.vertx.core.Vertx vertx;
        String source;
        boolean claimed;
        long timer = -1;
        long deadline;

        Pending(Turn turn, Context context, String id, io.vertx.core.Vertx vertx) {
            this.turn = turn;
            this.context = context;
            this.vertx = vertx;
            internal = new Key(context, id);
            alias =
                    turn.secrets.isEmpty()
                            ? internal
                            : new Key(context, "playground-question-" + UUID.randomUUID());
        }
    }

    /** One monitor protects both question indexes, the execution lifetime and route removal. */
    public static final class ManagedChatRegistration implements AutoCloseable {
        private final ManagedChatOptions options;
        private final long limit;
        private final Map<Key, Pending> index = new HashMap<>();
        private final Set<Pending> questions = new HashSet<>();
        private final Map<RoutingContext, AtomicBoolean> active = new HashMap<>();
        private final Map<CompletionStage<?>, AtomicBoolean> cancellations =
                new IdentityHashMap<>();
        private final List<io.vertx.ext.web.Route> routes = new ArrayList<>();
        private final CompletableFuture<Void> drained = new CompletableFuture<>();
        private int work;
        private boolean closed;

        private ManagedChatRegistration(ManagedChatOptions options, int capacity) {
            this.options = options;
            this.limit = (long) capacity + options.maxRequests;
        }

        private void forget(Pending p) {
            if (!questions.remove(p)) return;
            if (p.timer != -1) p.vertx.cancelTimer(p.timer);
            index.remove(p.internal, p);
            index.remove(p.alias, p);
            p.turn.pending = null;
        }

        private synchronized void finish(Turn turn) {
            turn.finished = true;
            if (turn.pending != null) forget(turn.pending);
        }

        private synchronized void expire(Pending p) {
            if (!questions.contains(p)) return;
            finish(p.turn);
            p.context.cancelled.set(true);
        }

        private void sweep() {
            for (Pending p : List.copyOf(questions))
                if (p.timer != -1 && System.nanoTime() - p.deadline >= 0) expire(p);
        }

        private synchronized String publish(
                Turn turn, Context ctx, String id, String source, io.vertx.core.Vertx vertx) {
            sweep();
            if (closed || turn.finished) throw new Failure(500);
            if (turn.pending != null) {
                if (id.equals(turn.pending.internal.question)) {
                    if (source != null) turn.pending.source = source;
                    return turn.pending.alias.question;
                }
                forget(turn.pending);
            }
            Pending p = new Pending(turn, ctx, id, vertx);
            if (questions.size() >= limit
                    || index.containsKey(p.internal)
                    || index.containsKey(p.alias)) throw new Failure(500);
            p.source = source;
            if (!turn.detached) {
                int delay = options.playgroundQuestionTimeoutMs;
                p.deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delay);
                p.timer = vertx.setTimer(delay, ignored -> expire(p));
            }
            index.put(p.internal, p);
            index.put(p.alias, p);
            questions.add(p);
            turn.pending = p;
            return p.alias.question;
        }

        private synchronized Pending claim(Key key, String source) {
            sweep();
            Pending p = index.get(key);
            if (p == null || p.claimed || !source.equals(p.source)) throw new Failure(404);
            p.claimed = true;
            return p;
        }

        private synchronized void answered(Pending p, boolean accepted) {
            if (accepted) forget(p);
            else p.claimed = false;
        }

        private synchronized void interrupt(Context ctx, String id) {
            for (Pending p : questions) {
                if (p.internal.principal.equals(ctx.principal)
                        && p.internal.session.equals(ctx.sessionId)
                        && p.turn.owner.requestId.equals(id)) {
                    finish(p.turn);
                    return;
                }
            }
        }

        private synchronized AtomicBoolean signal(RoutingContext rc) {
            if (closed || !active.containsKey(rc)) throw new Failure(503);
            return active.get(rc);
        }

        private synchronized void keep(Context ctx, CompletionStage<?> done) {
            work++;
            cancellations.put(done, ctx.cancelled);
            if (closed) ctx.cancelled.set(true);
            done.whenComplete(
                    (v, e) -> {
                        synchronized (this) {
                            cancellations.remove(done);
                            release();
                        }
                    });
        }

        private synchronized void release() {
            work--;
            if (closed && work == 0) drained.complete(null);
        }

        private synchronized void install(
                io.vertx.ext.web.Router router,
                String action,
                AgentArtsRuntimeApp app,
                Function<RoutingContext, Principal> auth,
                ManagedChat adapter,
                boolean trusted) {
            if (closed) return;
            String path = "/v1/chat/" + action;
            var route = action.equals("history") ? router.get(path) : router.post(path);
            routes.add(route);
            long capacity = action.equals("completions") ? limit : options.maxRequests;
            var count = new java.util.concurrent.atomic.AtomicLong();
            route.handler(
                    rc -> {
                        synchronized (this) {
                            if (closed || count.get() >= capacity) {
                                sendFailure(
                                        rc.response(),
                                        failure(action, new Failure(closed ? 404 : 503)));
                                return;
                            }
                            count.incrementAndGet();
                            active.put(rc, new AtomicBoolean());
                            work += 2; // response and opener have independent lifetimes
                            rc.addEndHandler(
                                    ignored -> {
                                        synchronized (this) {
                                            var cancellation = active.remove(rc);
                                            if (cancellation != null) {
                                                if (!rc.response().ended()) cancellation.set(true);
                                                count.decrementAndGet();
                                                release();
                                            }
                                        }
                                    });
                        }
                        route(
                                app,
                                rc,
                                auth,
                                trusted,
                                false,
                                (request, ctx, body) ->
                                        handle(app, request, action, adapter, ctx, body, this),
                                this,
                                action);
                    });
        }

        private Failure failure(String action, Failure failure) {
            if (!"playground".equals(action)) return failure;
            if (failure.code != null && options.playgroundErrorMessages.containsKey(failure.code))
                return new Failure(
                        failure.status,
                        failure.code,
                        options.playgroundErrorMessages.get(failure.code));
            String code =
                    switch (failure.status) {
                        case 401 -> "AgentArts.03005001";
                        case 404 -> "AgentArts.03005002";
                        case 500 -> "AgentArts.03005003";
                        default -> null;
                    };
            return new Failure(failure.status, code, reason(failure.status));
        }

        /** Stop accepting requests, cancel active work and drain adapter completion stages. */
        public synchronized CompletionStage<Void> dispose() {
            if (!closed) {
                closed = true;
                routes.forEach(io.vertx.ext.web.Route::remove);
                for (Pending p : List.copyOf(questions)) expire(p);
                cancellations.values().forEach(flag -> flag.set(true));
                active.values().forEach(flag -> flag.set(true));
                for (RoutingContext rc : List.copyOf(active.keySet())) rc.response().close();
                if (work == 0) drained.complete(null);
            }
            return drained;
        }

        @Override
        public void close() {
            dispose().toCompletableFuture().join();
        }
    }

    public static void mountManagedChatHttp(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            ManagedChat adapter,
            boolean trustedGateway) {
        mountManagedChatHttp(app, authenticate, adapter, trustedGateway, new ManagedChatOptions());
    }

    public static ManagedChatRegistration mountManagedChatHttp(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> authenticate,
            ManagedChat adapter,
            boolean trustedGateway,
            ManagedChatOptions options) {
        Objects.requireNonNull(authenticate);
        Objects.requireNonNull(adapter);
        var registration =
                new ManagedChatRegistration(options, app.protocolSlots().availablePermits());
        app.registerProtocol(
                router -> {
                    var routes = new ArrayList<>(List.of("completions", "history", "interrupt"));
                    if (adapter instanceof Playground) routes.add("playground");
                    for (String action : routes)
                        registration.install(
                                router, action, app, authenticate, adapter, trustedGateway);
                });
        return app.registerManagedResource(registration);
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

    private static void validateToolEvent(String event, JsonNode data) {
        boolean call = event.equals("chat.tool_call");
        boolean result = event.equals("chat.tool_result");
        JsonNode tool = call ? data.path("tool_call") : data;
        JsonNode name = tool.path(call ? "name" : "tool_name");
        if (!result || !name.isMissingNode()) {
            require(
                    name.isTextual()
                            && name.asText().length() <= 256
                            && name.asText().matches("(?U)[^\\s\\p{Cc}\\uFEFF]+"));
        }
        JsonNode id = tool.path("tool_call_id");
        if (!result || !id.isMissingNode())
            require(id.isTextual() && !id.asText().isEmpty() && id.asText().length() <= 128);
        if (result) {
            JsonNode output = tool.path("result");
            require(
                    output.isTextual()
                            && !output.asText().isEmpty()
                            && output.asText().length() <= 4096);
        } else {
            require(!tool.has("arguments") || tool.get("arguments").isObject());
            if (call) {
                if (tool.has("display_name"))
                    require(
                            tool.get("display_name").isTextual()
                                    && tool.get("display_name").asText().length() <= 256);
            } else require(Set.of("in_progress", "error").contains(tool.path("status").asText()));
        }
    }

    private static Reply handle(
            AgentArtsRuntimeApp app,
            RoutingContext rc,
            String action,
            ManagedChat cb,
            Context ctx,
            ObjectNode body,
            ManagedChatRegistration registry) {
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
            var receipt = result.at("/data/result");
            if (!result.path("request_id").isTextual()
                    || result.path("request_id").asText().isEmpty()
                    || result.path("request_id").asText().length() > 128
                    || !result.path("ok").isBoolean()
                    || (result.has("data")
                            && (!intent.equals(receipt.path("intent").textValue())
                                    || !"chat.interrupt_result"
                                            .equals(receipt.path("event_type").textValue())
                                    || !receipt.path("success").isBoolean()
                                    || !receipt.path("message").isTextual()
                                    || receipt.path("message").asText().length() > 512)))
                throw new Failure(500);
            if (result.path("ok").asBoolean()
                    && receipt.path("success").asBoolean(true)
                    && Set.of("cancel", "supplement").contains(intent))
                registry.interrupt(ctx, result.path("request_id").asText());
            return new Reply(result, null);
        }
        boolean debug = action.equals("playground");
        boolean start = debug || body.has("query");
        if (debug) PlaygroundValidation.validate(body, registry.options.playgroundLimits);
        List<String> secrets = debug ? ProtocolWire.playground(body) : List.of();
        Execution execution;
        String turn = ctx.requestId;
        Turn tracked;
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
            tracked = new Turn(ctx, secrets);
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
                throw t instanceof Failure f ? f : new Failure(500);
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
            Pending p =
                    cb instanceof Playground
                            ? registry.claim(new Key(ctx, question), source)
                            : null;
            if (p != null) {
                question = p.internal.question;
                secrets = p.turn.secrets;
                body.put("request_id", question);
            }
            tracked = p == null ? new Turn(ctx, secrets) : p.turn;
            try {
                execution = cb.answerQuestion(body, ctx.withId(question));
            } catch (RuntimeException | Error t) {
                if (p != null) registry.answered(p, false);
                throw t instanceof Failure f ? f : new Failure(500);
            }
            if (p != null) registry.answered(p, true);
            turn = question;
            if (execution == null || execution.events == null) {
                ctx.cancelled.set(true);
                throw new Failure(500);
            }
        }
        if (execution.executionDone != null) {
            if (start) tracked.detached = true;
            registry.keep(
                    ctx,
                    execution.executionDone.whenComplete(
                            (v, e) -> {
                                if (start) {
                                    registry.finish(tracked);
                                    app.protocolSlots().release();
                                }
                            }));
        }
        if (!start && execution.turnId != null) {
            String resolved = execution.turnId;
            if (resolved.length() > 128
                    || !resolved.matches("[^\\r\\n\\x00]+")
                    || (cb instanceof Playground && !tracked.owner.requestId.equals(resolved))) {
                ctx.cancelled.set(true);
                throw new Failure(500);
            }
            turn = resolved;
        }
        Context adapterContext = ctx.withId(turn);
        Context output =
                !start && !secrets.isEmpty() ? ctx.withId(tracked.owner.requestId) : adapterContext;
        List<String> mask = secrets;
        AtomicBoolean awaiting = new AtomicBoolean();
        AtomicBoolean end = new AtomicBoolean(), started = new AtomicBoolean();
        Event incomplete = new Event("incomplete", null, null);
        // Queue failure behind any pending data. A fail-fast merge would discard the first delta.
        var cause = new java.util.concurrent.atomic.AtomicReference<>(new Failure(500));
        Flux<Event> source =
                execution
                        .events
                        .concatWithValues(incomplete)
                        .onErrorResume(
                                error -> {
                                    if (error instanceof Failure failure) cause.set(failure);
                                    return Flux.just(incomplete);
                                });
        var lastData = new java.util.concurrent.atomic.AtomicLong(System.nanoTime());
        Flux<Event> heartbeat =
                Flux.interval(Duration.ofMillis(registry.options.heartbeatMs))
                        .onBackpressureDrop()
                        .filter(
                                i ->
                                        System.nanoTime() - lastData.get()
                                                >= TimeUnit.MILLISECONDS.toNanos(
                                                        registry.options.heartbeatMs))
                        .map(
                                i ->
                                        new Event(
                                                "keepalive",
                                                adapterContext.requestId,
                                                ids(adapterContext)));
        var cleaned = new CompletableFuture<Void>();
        registry.keep(ctx, cleaned);
        Flux<Frame> frames =
                Flux.merge(1, source, heartbeat)
                        .map(
                                event -> {
                                    if (event == incomplete) throw cause.get();
                                    String name = event.event;
                                    if (!"keepalive".equals(name)) lastData.set(System.nanoTime());
                                    ObjectNode data = event.data.deepCopy();
                                    require(REQUIRED.contains(name) || OPTIONAL.contains(name));
                                    require(
                                            event.id == null
                                                    || event.id.isEmpty()
                                                    || event.id.equals(adapterContext.requestId));
                                    require(
                                            !data.has("session_id")
                                                    || output.sessionId.equals(
                                                            data.get("session_id").textValue()));
                                    boolean ask = name.equals("chat.ask_user_question");
                                    if (!ask && !name.equals("chat.invocation_paused"))
                                        require(
                                                !data.has("request_id")
                                                        || adapterContext.requestId.equals(
                                                                data.get("request_id")
                                                                        .textValue()));
                                    if (name.startsWith("chat.tool_"))
                                        validateToolEvent(name, data);
                                    if (name.equals("chat.interrupt_result"))
                                        require(
                                                Set.of("pause", "resume", "cancel", "supplement")
                                                                .contains(
                                                                        data.path("intent")
                                                                                .asText())
                                                        && data.path("success").isBoolean()
                                                        && data.path("message").isTextual()
                                                        && data.path("message").asText().length()
                                                                <= 4096);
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
                                    if (ask || name.equals("chat.invocation_paused")) {
                                        String internal = data.path("request_id").textValue();
                                        require(
                                                internal != null
                                                        && internal.length() <= 128
                                                        && internal.matches("[^\\r\\n\\x00]+"));
                                        if (ask) {
                                            require(
                                                    Set.of(
                                                                    "permission_interrupt",
                                                                    "confirm_interrupt",
                                                                    "ask_user_interrupt")
                                                            .contains(
                                                                    data.path("source").asText()));
                                            require(
                                                    data.path("questions").isArray()
                                                            && data.path("questions").size() >= 1
                                                            && data.path("questions").size() <= 4);
                                        } else
                                            require(
                                                    data.path("awaiting_user_input").isBoolean()
                                                            && data.path("awaiting_user_input")
                                                                    .asBoolean());
                                        if (cb instanceof Playground)
                                            data.put(
                                                    "request_id",
                                                    registry.publish(
                                                            tracked,
                                                            output,
                                                            internal,
                                                            ask
                                                                    ? data.path("source").asText()
                                                                    : null,
                                                            rc.vertx()));
                                    } else if (data.has("request_id"))
                                        data.put("request_id", output.requestId);
                                    awaiting.set(ask);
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
                                    return frame(
                                            new Event(
                                                    name,
                                                    adapterContext.requestId.equals(event.id)
                                                            ? output.requestId
                                                            : event.id,
                                                    data));
                                })
                        .takeUntil(ignored -> end.get())
                        .doOnNext(ignored -> started.set(true))
                        .onErrorResume(
                                t -> {
                                    output.cancelled.set(true);
                                    if (!started.get())
                                        return Flux.error(
                                                registry.failure(
                                                        action,
                                                        t instanceof Failure failure
                                                                ? failure
                                                                : new Failure(500)));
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
                                    if (!awaiting.get() || output.cancelled.get())
                                        registry.finish(tracked);
                                    if (start && execution.executionDone == null)
                                        app.protocolSlots().release();
                                    cleaned.complete(null);
                                });
        return Reply.events(frames);
    }
}
