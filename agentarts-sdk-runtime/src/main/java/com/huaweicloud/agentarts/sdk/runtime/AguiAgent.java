package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.fge.jsonpatch.JsonPatch;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;

import io.vertx.ext.web.RoutingContext;

import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Register one instance per logical agent. Thread keys include authenticated identity and session.
 */
public final class AguiAgent {
    public interface Execute {
        JsonNode run(ObjectNode input, Run context) throws Exception;
    }

    public record Key(String namespace, Principal principal, String session, String threadId) {}

    public interface Storage {
        ObjectNode read(Key key);

        void save(Key key, ObjectNode value);
    }

    public static final class MemoryStorage implements Storage {
        private final Map<Key, byte[]> records = new HashMap<>();
        private long used;

        public synchronized ObjectNode read(Key key) {
            try {
                return records.containsKey(key)
                        ? (ObjectNode) MAPPER.readTree(records.get(key))
                        : MAPPER.createObjectNode();
            } catch (Exception e) {
                throw new Failure(500);
            }
        }

        public synchronized void save(Key key, ObjectNode value) {
            try {
                byte[] encoded = MAPPER.writeValueAsBytes(value);
                long total = used + encoded.length - records.getOrDefault(key, new byte[0]).length;
                if (encoded.length > 4 * 1024 * 1024
                        || total > 64 * 1024 * 1024
                        || (!records.containsKey(key) && records.size() >= 1024))
                    throw new Failure(503);
                records.put(key, encoded);
                used = total;
            } catch (java.io.IOException e) {
                throw new Failure(500);
            }
        }
    }

    private final Storage store;
    private final Execute execute;
    private final Set<Key> active = ConcurrentHashMap.newKeySet();
    private final String namespace;

    public AguiAgent(String namespace, Storage store, Execute execute) {
        this.namespace = Objects.requireNonNull(namespace);
        this.store = Objects.requireNonNull(store);
        this.execute = Objects.requireNonNull(execute);
    }

    public void mount(AgentArtsRuntimeApp app, Function<RoutingContext, Principal> auth) {
        mount(app, auth, ctx -> null);
    }

    public void mount(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> auth,
            Function<Context, String> resolveSessionScope) {
        Objects.requireNonNull(auth);
        Objects.requireNonNull(resolveSessionScope);
        app.registerProtocol(
                router ->
                        router.post("/ag-ui")
                                .handler(
                                        rc ->
                                                route(
                                                        app,
                                                        rc,
                                                        auth,
                                                        false,
                                                        true,
                                                        (req, ctx, input) ->
                                                                begin(
                                                                        app,
                                                                        ctx,
                                                                        input,
                                                                        resolveSessionScope.apply(
                                                                                ctx)))));
    }

    private static Frame encode(JsonNode event) {
        return new Frame("data: " + event + "\n\n");
    }

    private static ObjectNode event(String type) {
        return MAPPER.createObjectNode().put("type", type);
    }

    private static String uuid() {
        return UUID.randomUUID().toString();
    }

    private Reply begin(AgentArtsRuntimeApp app, Context ctx, ObjectNode input, String scope) {
        ProtocolWire.agui(input);
        String v = input.path("protocolVersion").asText("1.0");
        if (v.matches("[0-9]+\\.[0-9]+")) require(v.matches("0*1\\.[0-9]+"));
        String thread = input.path("threadId").asText(), id = input.path("runId").asText();
        Key key = new Key(namespace, ctx.principal(), scope, thread);
        if (!active.add(key)) throw new Failure(409);
        boolean acquired = false;
        try {
            ObjectNode record = store.read(key);
            ArrayNode runs = record.withArray("runs");
            var start =
                    event("RUN_STARTED")
                            .put("threadId", thread)
                            .put("runId", id)
                            .put("protocolVersion", "1.0");
            if (input.has("parentRunId")) start.set("parentRunId", input.get("parentRunId"));
            for (JsonNode old : runs) {
                if (id.equals(old.path("id").asText())) {
                    if (!old.has("terminal") || !old.path("input").equals(input))
                        throw new Failure(409);
                    Frame messages =
                            encode(
                                    event("MESSAGES_SNAPSHOT")
                                            .set("messages", old.path("messages")));
                    Frame state =
                            encode(event("STATE_SNAPSHOT").set("snapshot", old.path("state")));
                    active.remove(key);
                    return Reply.events(
                            Flux.just(
                                    encode(start), messages, state, encode(old.path("terminal"))));
                }
            }
            ObjectNode entry = MAPPER.createObjectNode().put("id", id);
            entry.set("input", input.deepCopy());
            Map<String, JsonNode> answers = new HashMap<>();
            require(!input.has("resume") || input.path("resume").isArray());
            for (JsonNode answer : input.path("resume")) {
                require(
                        answer.path("interruptId").isTextual()
                                && Set.of("resolved", "cancelled")
                                        .contains(answer.path("status").asText()));
                require(answers.put(answer.path("interruptId").asText(), answer) == null);
            }
            ArrayNode resume = input.putArray("resume");
            for (JsonNode pending : record.path("interrupts")) {
                JsonNode answer = answers.get(pending.path("id").asText());
                require(answer != null);
                if (pending.has("expiresAt") && "resolved".equals(answer.path("status").asText()))
                    require(
                            Instant.parse(pending.path("expiresAt").asText())
                                    .isAfter(Instant.now()));
                resume.add(answer);
            }
            if (!input.has("state"))
                input.set(
                        "state",
                        runs.isEmpty()
                                ? MAPPER.createObjectNode()
                                : runs.get(runs.size() - 1).path("state").deepCopy());
            if (!app.protocolSlots().tryAcquire()) throw new Failure(503);
            acquired = true;
            if (runs.size() >= 8) runs.remove(0);
            runs.add(entry);
            entry.set("messages", input.path("messages").deepCopy());
            entry.set("state", input.path("state").deepCopy());
            store.save(key, record);
            var execution = new ExecutionState(key, ctx, input, record, entry, start);
            Flux<Frame> events =
                    Flux.create(
                            sink -> {
                                sink.onCancel(() -> ctx.cancelled().set(true));
                                Schedulers.boundedElastic()
                                        .schedule(() -> executeRun(app, execution, sink));
                            });
            var timeout =
                    event("RUN_ERROR")
                            .put("code", "EXECUTION_FAILED")
                            .put("message", "Execution timed out");
            return Reply.events(
                    events.timeout(java.time.Duration.ofSeconds(120), Flux.just(encode(timeout))));
        } catch (Throwable t) {
            active.remove(key);
            if (acquired) app.protocolSlots().release();
            throw t;
        }
    }

    private record ExecutionState(
            Key key,
            Context ctx,
            ObjectNode input,
            ObjectNode record,
            ObjectNode entry,
            ObjectNode start) {}

    /** Release capacity only after the adapter stops, even when the HTTP stream closes earlier. */
    private void executeRun(AgentArtsRuntimeApp app, ExecutionState state, FluxSink<Frame> sink) {
        var ctx = state.ctx();
        var entry = state.entry();
        var record = state.record();
        var key = state.key();
        try {
            sink.next(encode(state.start()));
            var run = new Run(ctx, state.input(), record, sink, () -> store.save(key, record));
            JsonNode result = ctx.cancelled().get() ? null : execute.run(state.input(), run);
            if (run.textId != null)
                run.emit(event("TEXT_MESSAGE_END").put("messageId", run.textId));
            require(run.texts.isEmpty() && run.calls.isEmpty());
            ObjectNode outcome =
                    ctx.cancelled().get()
                            ? MAPPER.createObjectNode().put("type", "cancelled")
                            : run.outcome;
            ObjectNode end =
                    event("RUN_FINISHED")
                            .put("threadId", key.threadId())
                            .put("runId", entry.get("id").asText());
            end.set("outcome", outcome);
            if (result != null && !ctx.cancelled().get()) end.set("result", result);
            require(MAPPER.writeValueAsBytes(end).length <= run.remaining);
            entry.set("messages", run.messages);
            entry.set("state", run.state);
            entry.set("terminal", end);
            record.set(
                    "interrupts",
                    outcome.has("interrupts")
                            ? outcome.get("interrupts")
                            : MAPPER.createArrayNode());
            store.save(key, record);
            sink.next(encode(end));
        } catch (Exception error) {
            ObjectNode failed =
                    event("RUN_ERROR")
                            .put("message", "Agent execution failed")
                            .put("code", "EXECUTION_FAILED");
            entry.set("terminal", failed);
            try {
                store.save(key, record);
            } finally {
                sink.next(encode(failed));
            }
        } finally {
            active.remove(key);
            app.protocolSlots().release();
            sink.complete();
        }
    }

    public static final class Run {
        public final Context context;
        public final JsonNode resume;
        private final ObjectNode record;
        private final Set<String> tools = new HashSet<>();
        private final Map<String, ObjectNode> texts = new HashMap<>(), calls = new HashMap<>();
        private final FluxSink<Frame> output;
        private final Runnable save;
        private ArrayNode messages;
        private JsonNode state;
        private ObjectNode outcome = MAPPER.createObjectNode().put("type", "success");
        private String textId;
        private int remaining = 1024 * 1024;

        private Run(
                Context ctx,
                ObjectNode input,
                ObjectNode record,
                FluxSink<Frame> sink,
                Runnable save) {
            this.context = ctx;
            this.record = record;
            this.output = sink;
            this.save = save;
            this.messages = input.path("messages").deepCopy();
            this.state = input.path("state").deepCopy();
            this.resume = input.path("resume").deepCopy();
            input.path("tools").forEach(t -> tools.add(t.path("name").asText()));
        }

        public JsonNode checkpoint() {
            return record.path("checkpoint").deepCopy();
        }

        public JsonNode state() {
            return state.deepCopy();
        }

        public void saveCheckpoint(JsonNode value) {
            require(
                    value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                            <= 256 * 1024);
            record.set("checkpoint", value.deepCopy());
            save.run();
        }

        public void interrupt(ArrayNode items, JsonNode checkpoint) {
            require(!items.isEmpty());
            Set<String> ids = new HashSet<>();
            for (JsonNode item : items)
                require(
                        item.path("id").isTextual()
                                && !item.path("id").asText().isEmpty()
                                && ids.add(item.path("id").asText()));
            if (checkpoint != null) saveCheckpoint(checkpoint);
            outcome = MAPPER.createObjectNode().put("type", "interrupt");
            outcome.set("interrupts", items.deepCopy());
        }

        public void emitText(String delta) {
            if (textId == null) {
                textId = uuid();
                emit(event("TEXT_MESSAGE_START").put("role", "assistant").put("messageId", textId));
            }
            emit(event("TEXT_MESSAGE_CONTENT").put("messageId", textId).put("delta", delta));
        }

        public String callTool(String name, JsonNode args) {
            require(tools.contains(name));
            String id = uuid();
            emit(event("TOOL_CALL_START").put("toolCallId", id).put("toolCallName", name));
            emit(event("TOOL_CALL_ARGS").put("toolCallId", id).put("delta", args.toString()));
            emit(event("TOOL_CALL_END").put("toolCallId", id));
            return id;
        }

        public void toolResult(String id, JsonNode content) {
            emit(
                    event("TOOL_CALL_RESULT")
                            .put("toolCallId", id)
                            .put("messageId", uuid())
                            .set("content", content));
        }

        public void emit(ObjectNode event) {
            require(!context.cancelled().get() && event.path("type").isTextual());
            ProtocolWire.event(event);
            String type = event.path("type").asText(), mid = event.path("messageId").asText();
            String tid = event.path("toolCallId").asText();
            Frame frame = encode(event);
            remaining -= frame.wire().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            require(remaining >= 0);
            switch (type) {
                case "RUN_STARTED", "RUN_FINISHED", "RUN_ERROR" ->
                        throw new IllegalArgumentException("Reserved event");
                case "MESSAGES_SNAPSHOT" -> messages = event.path("messages").deepCopy();
                case "STATE_SNAPSHOT" -> state = event.path("snapshot").deepCopy();
                case "STATE_DELTA" -> {
                    try {
                        state = JsonPatch.fromJson(event.path("delta")).apply(state);
                    } catch (Exception ex) {
                        throw new IllegalArgumentException("Invalid state patch");
                    }
                }
                case "TEXT_MESSAGE_START" -> {
                    require(!texts.containsKey(mid));
                    texts.put(
                            mid,
                            messages.addObject()
                                    .put("role", event.path("role").asText("assistant"))
                                    .put("id", mid)
                                    .put("content", ""));
                }
                case "TEXT_MESSAGE_CONTENT" -> {
                    ObjectNode text = texts.get(mid);
                    text.put(
                            "content",
                            text.path("content").asText() + event.path("delta").asText());
                }
                case "TEXT_MESSAGE_END" -> require(texts.remove(mid) != null);
                case "TOOL_CALL_START" -> {
                    ObjectNode fn =
                            messages.addObject()
                                    .put("role", "assistant")
                                    .put("id", uuid())
                                    .putArray("toolCalls")
                                    .addObject()
                                    .put("type", "function")
                                    .put("id", tid)
                                    .putObject("function");
                    calls.put(
                            tid,
                            fn.put("name", event.path("toolCallName").asText())
                                    .put("arguments", ""));
                }
                case "TOOL_CALL_ARGS" -> {
                    ObjectNode fn = calls.get(tid);
                    fn.put(
                            "arguments",
                            fn.path("arguments").asText() + event.path("delta").asText());
                }
                case "TOOL_CALL_END" -> require(calls.remove(tid) != null);
                case "TOOL_CALL_RESULT" ->
                        messages.addObject()
                                .put("role", "tool")
                                .put("id", mid)
                                .put("toolCallId", tid)
                                .set("content", event.path("content"));
                default -> {}
            }
            output.next(frame);
        }
    }
}
