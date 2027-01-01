package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;

import io.vertx.core.buffer.Buffer;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** HTTP policy is isolated from the managed chat routes and their error envelope. */
final class AguiHttp {
    static final class Problem extends RuntimeException {
        final int status;
        final String code;
        final ArrayNode details = MAPPER.createArrayNode();

        Problem(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        Problem detail(String reason, Object... fields) {
            var issue = details.addObject().put("code", reason).put("message", getMessage());
            var path = issue.putArray("path");
            for (var field : fields) {
                if (field instanceof Integer index) path.add(index);
                else {
                    var name = field.toString();
                    path.add(name.substring(0, Math.min(64, name.length())));
                }
            }
            return this;
        }
    }

    interface Handler {
        Reply handle(
                AgentArtsRuntimeApp app,
                RoutingContext rc,
                String action,
                Context ctx,
                ObjectNode body,
                String scope)
                throws Exception;
    }

    private final AgentArtsRuntimeApp app;
    private final AguiAgent.Options options;
    private final Function<RoutingContext, Principal> auth;
    private final Function<Context, String> session;
    private final Handler handler;
    private final Semaphore requests;

    AguiHttp(
            AgentArtsRuntimeApp app,
            AguiAgent.Options options,
            Function<RoutingContext, Principal> auth,
            Function<Context, String> session,
            Handler handler) {
        this.app = app;
        this.options = options;
        this.auth = auth;
        this.session = session;
        this.handler = handler;
        requests = new Semaphore(options.maxRequests);
    }

    List<io.vertx.ext.web.Route> register(Router router) {
        List<io.vertx.ext.web.Route> routes = new ArrayList<>();
        for (String action : List.of("", "stop")) {
            String path = options.path + (action.isEmpty() ? "" : "/" + action);
            var route = router.post(path);
            routes.add(route.handler(rc -> dispatch(rc, action, false)));
            routes.add(router.options(path).handler(rc -> dispatch(rc, action, true)));
        }
        return routes;
    }

    static String origin(String value) {
        var url = URI.create(value);
        require(
                url.getHost() != null
                        && url.getUserInfo() == null
                        && url.getQuery() == null
                        && url.getFragment() == null
                        && Set.of("", "/").contains(url.getPath())
                        && Set.of("http", "https").contains(url.getScheme())
                        && url.getPort() <= 65535);
        int port = url.getPort();
        String host = url.getHost().toLowerCase(Locale.ROOT);
        return url.getScheme()
                + "://"
                + host
                + (port == -1 || port == (url.getScheme().equals("https") ? 443 : 80)
                        ? ""
                        : ":" + port);
    }

    private void cors(RoutingContext rc, String method, boolean preflight) {
        var request = rc.request();
        String origin = request.getHeader("Origin");
        if (origin == null && !preflight) return;
        if (request.headers().getAll("Origin").size() != 1 || !options.origins.contains(origin))
            throw new Problem(403, "ORIGIN_NOT_ALLOWED", "Origin not allowed");
        if (preflight) {
            var headers = request.headers().getAll("Access-Control-Request-Headers");
            if (!request.headers().getAll("Access-Control-Request-Method").equals(List.of(method))
                    || headers.size() > 1
                    || headers.stream()
                            .flatMap(s -> Arrays.stream(s.split(",", -1)))
                            .anyMatch(
                                    s ->
                                            !options.headers.contains(
                                                    s.trim().toLowerCase(Locale.ROOT))))
                throw new Problem(403, "PREFLIGHT_NOT_ALLOWED", "Preflight not allowed");
            rc.response()
                    .putHeader("Access-Control-Allow-Methods", method)
                    .putHeader("Access-Control-Allow-Headers", String.join(", ", options.headers))
                    .putHeader("Access-Control-Max-Age", "600");
        }
        rc.response().putHeader("Access-Control-Allow-Origin", origin).putHeader("Vary", "Origin");
    }

    private static void fail(RoutingContext rc, Throwable error) {
        if (rc.response().closed() || rc.response().ended()) return;
        Problem problem;
        if (error instanceof Problem p) problem = p;
        else if (error instanceof ProtocolWire.AguiInputException e) {
            problem =
                    new Problem(
                            400,
                            "INVALID_ATTACH".equals(e.code()) ? e.code() : "INVALID_AG_UI_REQUEST",
                            e.getMessage());
            problem.details.addAll(e.detail());
        } else if (error instanceof Failure f && f.status == 503)
            problem = new Problem(429, "RUNTIME_CAPACITY_EXCEEDED", "Storage capacity reached");
        else problem = new Problem(500, "INTERNAL_ERROR", "Internal server error");
        var body = MAPPER.createObjectNode();
        var inner =
                body.putObject("error")
                        .put("code", problem.code)
                        .put("message", problem.getMessage());
        if (!problem.details.isEmpty()) inner.set("detail", problem.details);
        rc.response()
                .setStatusCode(problem.status)
                .putHeader("Content-Type", "application/json")
                .end(body.toString());
    }

    private void dispatch(RoutingContext rc, String action, boolean preflight) {
        try {
            cors(rc, "POST", preflight);
            if (preflight) {
                rc.response().setStatusCode(204).end();
                return;
            }
            if (!action.equals("stop")) {
                if (!requests.tryAcquire())
                    throw new Problem(429, "RUNTIME_CAPACITY_EXCEEDED", "Request capacity reached");
                rc.addEndHandler(done -> requests.release());
            }
            rc.response().putHeader("Cache-Control", "no-cache");
            var type = rc.request().getHeader("Content-Type");
            if (type == null || !type.split(";", 2)[0].trim().equalsIgnoreCase("application/json"))
                throw new Problem(415, "UNSUPPORTED_MEDIA_TYPE", "application/json required");
            long limit = app.protocolBodyLimit(options.maxBodyBytes);
            var data = Buffer.buffer();
            var timer =
                    rc.vertx()
                            .setTimer(
                                    options.bodyTimeoutMs,
                                    id ->
                                            fail(
                                                    rc,
                                                    new Problem(
                                                            408,
                                                            "BODY_TIMEOUT",
                                                            "Request body timed out")));
            rc.addEndHandler(done -> rc.vertx().cancelTimer(timer));
            rc.request()
                    .handler(
                            chunk -> {
                                if (rc.response().ended()) return;
                                if (data.length() + (long) chunk.length() > limit)
                                    fail(
                                            rc,
                                            new Problem(
                                                    413,
                                                    "PAYLOAD_TOO_LARGE",
                                                    "Request body too large"));
                                else data.appendBuffer(chunk);
                            })
                    .endHandler(
                            done -> {
                                rc.vertx().cancelTimer(timer);
                                if (!rc.response().ended() && !rc.response().closed())
                                    process(rc, action, data);
                            });
        } catch (Problem error) {
            fail(rc, error);
        }
    }

    static boolean validId(String value) {
        return value != null && value.length() <= 256 && value.matches("[^\\x00-\\x1f\\x7f]+");
    }

    static String identifier(String value, String name) {
        if (!validId(value)) throw new Problem(400, "INVALID_AG_UI_REQUEST", "Invalid " + name);
        return value;
    }

    private static int inspect(JsonNode value, int depth) {
        require(
                depth <= 64
                        && !value.has("__proto__")
                        && !value.has("constructor")
                        && !value.has("prototype"));
        int nodes = 1;
        for (var child : value) {
            nodes += inspect(child, depth + 1);
            require(nodes <= 20000);
        }
        return nodes;
    }

    // Isolate the AG-UI media limit from the generic JSON mapper and other protocols.
    private static final com.fasterxml.jackson.databind.ObjectMapper INPUT = largeInputMapper();

    private static com.fasterxml.jackson.databind.ObjectMapper largeInputMapper() {
        var copy = MAPPER.copy();
        copy.getFactory()
                .setStreamReadConstraints(
                        copy.getFactory()
                                .streamReadConstraints()
                                .rebuild()
                                .maxStringLength(96 << 20)
                                .build());
        return copy;
    }

    private static ObjectNode parse(Buffer data, boolean stop) {
        if (data == null) return MAPPER.createObjectNode();
        JsonNode value;
        try {
            String raw =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .decode(java.nio.ByteBuffer.wrap(data.getBytes()))
                            .toString();
            value =
                    INPUT.reader()
                            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                            .readTree(raw);
            require(value != null && !value.isMissingNode());
            inspect(value, 0);
        } catch (Exception invalid) {
            throw new Problem(400, "INVALID_JSON", "Invalid JSON");
        }
        if (!(value instanceof ObjectNode object))
            throw new Problem(
                    400, stop ? "INVALID_STOP" : "INVALID_AG_UI_REQUEST", "Invalid AG-UI input");
        return object;
    }

    private void process(RoutingContext rc, String action, Buffer data) {
        AtomicBoolean disconnected = new AtomicBoolean();
        rc.response().closeHandler(done -> disconnected.set(true));
        long timeout =
                rc.vertx()
                        .setTimer(
                                5000,
                                id -> {
                                    disconnected.set(true);
                                    fail(
                                            rc,
                                            new Problem(
                                                    401,
                                                    "UNAUTHENTICATED",
                                                    "Authentication failed"));
                                });
        rc.vertx()
                .executeBlocking(
                        () -> {
                            Principal principal;
                            try {
                                principal = auth.apply(rc);
                                require(
                                        validId(principal.tenantId())
                                                && validId(principal.subject())
                                                && !principal.tenantId().isBlank()
                                                && !principal.subject().isBlank());
                            } catch (Exception denied) {
                                throw new Problem(401, "UNAUTHENTICATED", "Authentication failed");
                            } finally {
                                rc.vertx().cancelTimer(timeout);
                            }
                            if (disconnected.get())
                                throw new Problem(408, "REQUEST_ABORTED", "Request aborted");
                            boolean stop = action.equals("stop");
                            var input = parse(data, stop);
                            var headers = rc.request().headers();
                            String sid = input.path("threadId").textValue();
                            if (sid == null || !sid.matches("[A-Za-z0-9_-]{1,64}"))
                                throw new Problem(
                                        400,
                                        stop ? "INVALID_STOP" : "INVALID_AG_UI_REQUEST",
                                        "Invalid threadId");
                            var values = headers.getAll(Constants.SESSION_HEADER);
                            if (!values.equals(List.of(sid)))
                                throw new Problem(
                                        400,
                                        "SESSION_ID_MISMATCH",
                                        "X-Hw-Agentarts-Session-Id must equal threadId");
                            String uid = headers.get(Constants.USER_ID_HEADER);
                            if (headers.getAll(Constants.USER_ID_HEADER).size() > 1
                                    || (uid != null && !uid.matches("[A-Za-z0-9_-]{1,128}")))
                                throw new Problem(400, "INVALID_AG_UI_REQUEST", "Invalid user ID");
                            var channels = headers.getAll("X-Channel-Id");
                            if (channels.size() > 1
                                    || (!channels.isEmpty()
                                            && !ProtocolWire.validChannel(channels.get(0))))
                                throw new Problem(400, "INVALID_AG_UI_REQUEST", "Invalid channel");
                            var ctx =
                                    new Context(
                                            principal,
                                            sid,
                                            uid,
                                            UUID.randomUUID().toString(),
                                            new AtomicBoolean(),
                                            channels.isEmpty() ? "web" : channels.get(0));
                            String scope = null;
                            if (session != null) {
                                var resolved = session.apply(ctx);
                                require(resolved == null || validId(resolved));
                                scope =
                                        HexFormat.of()
                                                .formatHex(
                                                        MessageDigest.getInstance("SHA-256")
                                                                .digest(
                                                                        MAPPER.writeValueAsBytes(
                                                                                resolved == null
                                                                                        ? List.of()
                                                                                        : List.of(
                                                                                                resolved))));
                            }
                            return handler.handle(app, rc, action, ctx, input, scope);
                        },
                        false)
                .onComplete(
                        result -> {
                            if (result.failed()) {
                                fail(rc, result.cause());
                                return;
                            }
                            var reply = result.result();
                            if (rc.response().ended()
                                    || rc.response().closed()
                                    || disconnected.get()) {
                                if (reply.stream() != null) reply.stream().subscribe().dispose();
                                return;
                            }
                            if (reply.stream() != null) {
                                rc.response()
                                        .putHeader("X-Accel-Buffering", "no")
                                        .putHeader(
                                                Constants.SESSION_HEADER,
                                                rc.request().getHeader(Constants.SESSION_HEADER));
                                app.sendProtocol(rc, reply.stream());
                            } else rc.response().setStatusCode(204).end();
                        });
    }

    static long prepare(ObjectNode body) {
        ProtocolWire.normalizeAgui(body);
        for (var msg : body.path("messages")) {
            if (msg.path("content").isArray()) {
                for (var part : msg.path("content")) {
                    var source = part.path("source");
                    if ("data".equals(source.path("type").asText())) {
                        String value = source.path("value").asText();
                        int length = value.length();
                        while (length > 0 && value.charAt(length - 1) == '=') length--;
                        if (length * 6L / 8 > (64L << 20))
                            throw new Problem(413, "PAYLOAD_TOO_LARGE", "Attachment too large");
                    }
                }
            }
        }
        return ProtocolWire.attachSequence(body);
    }

    static void textInput(ObjectNode input) {
        var state = input.path("state");
        if (!input.path("resume").isEmpty()
                || (input.hasNonNull("state") && (!state.isObject() || !state.isEmpty()))
                || input.path("messages").size() > 128) throw unsupported();
        int index = 0;
        for (var message : input.path("messages")) {
            if (!Set.of("user", "assistant").contains(message.path("role").asText())
                    || !message.path("toolCalls").isEmpty()) throw unsupported();
            var content = message.path("content");
            StringBuilder text = new StringBuilder();
            if (content.isArray()) {
                for (var part : content)
                    if ("text".equals(part.path("type").asText()))
                        text.append(part.path("text").asText());
            } else text.append(content.asText(""));
            if (text.length() > 65536) {
                var error =
                        new Problem(400, "INVALID_AG_UI_REQUEST", "Text content limit exceeded")
                                .detail("too_big", "messages", index, "content");
                ((ObjectNode) error.details.get(0))
                        .put("limit", 65536)
                        .put("actual", text.length());
                throw error;
            }
            ((ObjectNode) message).put("content", text.toString());
            index++;
        }
    }

    private static Problem unsupported() {
        return new Problem(
                400,
                "EXECUTOR_INPUT_UNSUPPORTED",
                "Only user/assistant text conversations are supported");
    }
}
