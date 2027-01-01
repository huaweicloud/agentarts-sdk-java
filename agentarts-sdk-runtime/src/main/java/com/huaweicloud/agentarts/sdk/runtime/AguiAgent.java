package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;
import com.huaweicloud.agentarts.sdk.runtime.AguiHttp.Problem;

import io.vertx.ext.web.RoutingContext;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/**
 * Register one instance per logical agent. Thread keys include authenticated identity and session.
 */
public final class AguiAgent implements AutoCloseable {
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

    public interface TextExecute {
        String run(ObjectNode input, Context context, java.util.function.Consumer<String> emitText)
                throws Exception;
    }

    /** Configure before constructing an agent. Each agent takes its own copy. */
    public static final class Options implements Cloneable {
        String path = "/ag-ui/agent";
        int maxRequests = 64, maxBodyBytes = 96 << 20, maxOutputBytes = 16 << 20;
        int bodyTimeoutMs = 10000, executionTimeoutMs = 120000;
        List<String> origins = List.of(),
                headers =
                        List.of(
                                "authorization",
                                "content-type",
                                "x-api-key",
                                "x-channel-id",
                                "x-sdk-content-sha256",
                                "x-security-token",
                                "x-sdk-date",
                                Constants.USER_ID_HEADER.toLowerCase(Locale.ROOT),
                                Constants.SESSION_HEADER);

        private Options copy() {
            try {
                Options value = (Options) super.clone();
                return value;
            } catch (CloneNotSupportedException impossible) {
                throw new AssertionError(impossible);
            }
        }

        private static int bounded(int n, int lower, int upper) {
            require(n >= lower && n <= upper);
            return n;
        }

        public Options path(String path) {
            require(path.matches("(/[A-Za-z0-9._~-]+)+"));
            for (String part : path.split("/")) require(!part.equals(".") && !part.equals(".."));
            this.path = path;
            return this;
        }

        public Options allowedOrigins(String... values) {
            require(values.length <= 32);
            origins = Arrays.stream(values).map(AguiHttp::origin).distinct().toList();
            return this;
        }

        public Options extraAllowedHeaders(String... values) {
            var names =
                    new LinkedHashSet<>(
                            List.of(
                                    "authorization",
                                    "content-type",
                                    "x-api-key",
                                    "x-channel-id",
                                    "x-sdk-content-sha256",
                                    "x-security-token",
                                    "x-sdk-date",
                                    Constants.USER_ID_HEADER.toLowerCase(Locale.ROOT),
                                    Constants.SESSION_HEADER));
            for (String name : values) {
                require(name.matches("[A-Za-z0-9!#$%&'*+.^_|~\u0060-]+") && !name.equals("*"));
                names.add(name.toLowerCase(Locale.ROOT));
            }
            headers = List.copyOf(names);
            return this;
        }

        public Options maxRequests(int n) {
            maxRequests = bounded(n, 1, Integer.MAX_VALUE);
            return this;
        }

        public Options maxBodyBytes(int n) {
            maxBodyBytes = bounded(n, 1, 96 << 20);
            return this;
        }

        public Options maxOutputBytes(int n) {
            maxOutputBytes = bounded(n, 1, 16 << 20);
            return this;
        }

        public Options bodyTimeoutMs(int n) {
            bodyTimeoutMs = bounded(n, 1, Integer.MAX_VALUE);
            return this;
        }

        public Options executionTimeoutMs(int n) {
            executionTimeoutMs = bounded(n, 1, Integer.MAX_VALUE);
            return this;
        }
    }

    // A running owner is valid only while its callback is outstanding in this JVM.
    // Stale claims after a restart cannot be reattached or overwrite a later turn.
    private static final Set<String> OWNERS = ConcurrentHashMap.newKeySet();
    private final Storage store;
    private final Execute execute;
    private final String namespace;
    private final Options options;
    private final Map<Key, Live> active = new ConcurrentHashMap<>();
    private final List<io.vertx.ext.web.Route> routes = new ArrayList<>();
    private boolean mounted, closed, textOnly;

    public AguiAgent(String namespace, Storage store, Execute execute) {
        this(namespace, store, new Options(), execute);
    }

    public AguiAgent(String namespace, Storage store, Options options, Execute execute) {
        require(!namespace.contains("\0"));
        this.namespace = namespace;
        this.store = Objects.requireNonNull(store);
        this.execute = Objects.requireNonNull(execute);
        this.options = options.copy();
    }

    /** A text-only callback on the same execution and stop routes. */
    public static AguiAgent textAdapter(Options options, TextExecute callback) {
        Objects.requireNonNull(callback);
        var config = options.copy();
        var adapter =
                new AguiAgent(
                        "text:" + config.path,
                        new MemoryStorage(),
                        config,
                        (input, run) -> {
                            var text = new StringBuilder();
                            String result =
                                    callback.run(
                                            input,
                                            run.context,
                                            delta -> {
                                                if (!delta.isEmpty()) {
                                                    run.emitText(delta);
                                                    text.append(delta);
                                                }
                                            });
                            if (result == null) result = text.toString();
                            else if (text.isEmpty() && !result.isEmpty()) run.emitText(result);
                            return MAPPER.getNodeFactory().textNode(result);
                        });
        adapter.textOnly = true;
        return adapter;
    }

    public void mount(AgentArtsRuntimeApp app, Function<RoutingContext, Principal> auth) {
        mount(app, auth, null);
    }

    public synchronized void mount(
            AgentArtsRuntimeApp app,
            Function<RoutingContext, Principal> auth,
            Function<Context, String> resolveSessionScope) {
        if (mounted || closed) throw new IllegalStateException("Agent cannot be mounted twice");
        var http =
                new AguiHttp(
                        app,
                        options,
                        Objects.requireNonNull(auth),
                        resolveSessionScope,
                        this::handle);
        app.registerStreamingProtocol(
                router -> {
                    synchronized (this) {
                        if (!closed) routes.addAll(http.register(router));
                    }
                });
        app.registerManagedResource(this);
        mounted = true;
    }

    /** Unmount this agent and wait for cooperative callbacks to release their execution slots. */
    @Override
    public void close() {
        List<Live> pending;
        synchronized (this) {
            closed = true;
            routes.forEach(io.vertx.ext.web.Route::remove);
            routes.clear();
            pending = List.copyOf(active.values());
        }
        pending.forEach(Live::cancel);
        pending.forEach(run -> run.done.join());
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

    private Reply handle(
            AgentArtsRuntimeApp app,
            RoutingContext rc,
            String action,
            Context ctx,
            ObjectNode input,
            String scope)
            throws Exception {
        boolean stop = "stop".equals(action);
        String thread = input.path("threadId").textValue(), id = input.path("runId").textValue();
        if (!ProtocolWire.validAguiId("threadId", thread) || !ProtocolWire.validAguiId("runId", id))
            throw new Problem(
                    400, stop ? "INVALID_STOP" : "INVALID_AG_UI_REQUEST", "Invalid identifiers");
        Key key = new Key(namespace, ctx.principal(), scope, thread);
        if (stop) return stop(key, id);
        long after = AguiHttp.prepare(input);
        if (textOnly && after < 0) AguiHttp.textInput(input);
        synchronized (this) {
            if (closed) throw new Problem(503, "RUNTIME_DRAINING", "Agent is shutting down");
            synchronized (store instanceof AguiFileStorage file ? file.claimLock() : store) {
                return begin(app, ctx, input, key, id, after);
            }
        }
    }

    private static JsonNode find(ObjectNode record, String id) {
        for (var run : record.path("runs")) if (id.equals(run.path("id").asText())) return run;
        return null;
    }

    private static Problem missing() {
        return new Problem(404, "RUN_NOT_FOUND", "Run not found");
    }

    private Reply stop(Key key, String id) {
        Live live = active.get(key);
        if (live != null && id.equals(live.id)) live.cancel();
        else if (find(store.read(key), id) == null) throw missing();
        return new Reply(null, null);
    }

    private Reply begin(
            AgentArtsRuntimeApp app,
            Context ctx,
            ObjectNode input,
            Key key,
            String id,
            long after) {
        var start = event("RUN_STARTED").put("threadId", key.threadId()).put("runId", id);
        var record = store.read(key).deepCopy();
        var old = find(record, id);
        var live = active.get(key);
        if (after >= 0) {
            if (old == null) throw missing();
            if (old.has("terminal") || old.path("failed").asBoolean())
                throw new Problem(409, "RUN_ALREADY_TERMINAL", "Run has ended");
            if (live == null || !live.id.equals(id)) throw missing();
            return Reply.events(live.journal.observe(after == Long.MAX_VALUE ? after : after + 1));
        }
        if (old != null) throw new Problem(409, "RUN_ALREADY_EXISTS", "Run already exists");
        if (live != null || OWNERS.contains(record.path("owner").asText()))
            throw new Problem(409, "SESSION_UNAVAILABLE", "Session is busy");
        var entry = MAPPER.createObjectNode().put("id", id);
        if (!textOnly) {
            resume(record, input);
            if (!input.path("resume").isEmpty()) record.remove("interrupts");
        }
        var runs = record.withArray("runs");
        if (input.has("parentRunId") && !textOnly)
            start.set("parentRunId", input.get("parentRunId"));
        entry.set("state", input.path("state").deepCopy());
        if (runs.size() >= 8) runs.remove(0);
        runs.add(entry);
        if (!app.protocolSlots().tryAcquire())
            throw new Problem(429, "RUNTIME_CAPACITY_EXCEEDED", "Service busy");
        Live running = new Live(id, ctx, options.maxOutputBytes);
        record.put("owner", running.owner);
        OWNERS.add(running.owner);
        try {
            save(key, record);
            active.put(key, running);
            var state = new ExecutionState(key, ctx, input, record, entry, start);
            Flux<Frame> events = running.journal.observe(0);
            Schedulers.boundedElastic().schedule(() -> executeRun(app, state, running));
            return Reply.events(events);
        } catch (Throwable t) {
            OWNERS.remove(running.owner);
            active.remove(key, running);
            app.protocolSlots().release();
            throw t;
        }
    }

    private static void resume(ObjectNode record, ObjectNode input) {
        Map<String, JsonNode> answers = new LinkedHashMap<>();
        for (JsonNode answer : input.path("resume")) {
            if (answers.put(answer.path("interruptId").asText(), answer) != null)
                throw new Problem(400, "INVALID_RESUME", "Duplicate resume entries")
                        .detail("duplicate_interrupt", "resume", answers.size());
        }
        Set<String> open = new HashSet<>();
        for (JsonNode pending : record.path("interrupts")) {
            open.add(pending.path("id").asText());
        }
        if (!open.containsAll(answers.keySet()))
            throw new Problem(400, "INVALID_RESUME", "Resume must reference a pending interrupt");
        for (JsonNode pending : record.path("interrupts")) {
            String id = pending.path("id").asText();
            var answer = answers.get(id);
            if (answer == null)
                throw new Problem(
                                400,
                                "INCOMPLETE_RESUME",
                                "Every pending interrupt needs an explicit answer")
                        .detail("missing_interrupt", "resume", id);
            if (pending.has("expiresAt") && "resolved".equals(answer.path("status").asText())) {
                try {
                    if (!Instant.parse(pending.path("expiresAt").asText()).isAfter(Instant.now()))
                        throw new Problem(
                                        400,
                                        "EXPIRED_INTERRUPT",
                                        "Expired interrupt must be cancelled")
                                .detail("expired_interrupt", "resume", id);
                } catch (java.time.format.DateTimeParseException ignored) {
                    // Only a parseable expiry is enforced.
                }
            }
        }
    }

    private void save(Key key, ObjectNode record) {
        var runs = record.withArray("runs");
        while (runs.size() > 1 && AguiExecutionError.bytes(record) > 3 * 1024 * 1024)
            runs.remove(0);
        for (; ; ) {
            try {
                store.save(key, record.deepCopy());
                return;
            } catch (Failure full) {
                if (full.status != 503 || runs.size() <= 1) throw full;
                runs.remove(0);
            }
        }
    }

    private record ExecutionState(
            Key key,
            Context ctx,
            ObjectNode input,
            ObjectNode record,
            ObjectNode entry,
            ObjectNode start) {}

    private static final class Live {
        final String owner = uuid();
        final String id;
        final Context context;
        final AguiJournal journal;
        final CompletableFuture<Void> done = new CompletableFuture<>();

        Live(String id, Context context, int maxBytes) {
            this.id = id;
            this.context = context;
            this.journal = new AguiJournal(Math.max(512 * 1024, maxBytes));
        }

        void cancel() {
            context.cancelled().set(true);
        }
    }

    private void executeRun(AgentArtsRuntimeApp app, ExecutionState state, Live live) {
        var ctx = state.ctx();
        var entry = state.entry();
        var record = state.record();
        var key = state.key();
        var timer =
                Schedulers.parallel()
                        .schedule(live::cancel, options.executionTimeoutMs, TimeUnit.MILLISECONDS);
        var run =
                new Run(
                        ctx,
                        state.input(),
                        record,
                        live.journal,
                        () -> {
                            require(
                                    OWNERS.contains(live.owner)
                                            && live.owner.equals(record.path("owner").asText()));
                            save(key, record);
                        });
        run.remaining = options.maxOutputBytes - AguiExecutionError.bytes(state.start());
        try {
            require(run.remaining >= 0);
            live.journal.next(encode(state.start()));
            boolean skipped = ctx.cancelled().get();
            JsonNode result = skipped ? null : execute.run(state.input(), run);
            if (run.textId != null)
                run.emit(event("TEXT_MESSAGE_END").put("messageId", run.textId));
            run.events.finish();
            ObjectNode outcome =
                    ctx.cancelled().get()
                            ? MAPPER.createObjectNode().put("type", "cancelled")
                            : run.outcome;
            ObjectNode end =
                    event("RUN_FINISHED").put("threadId", key.threadId()).put("runId", live.id);
            end.set("outcome", outcome);
            if (run.usage != null) end.set("usage", run.usage);

            if (result != null && !"cancelled".equals(outcome.path("type").asText()))
                end.set("result", result.deepCopy());
            ProtocolWire.event(end);
            require(AguiExecutionError.bytes(end) <= Math.min(run.remaining, 1024 * 1024));
            entry.set("state", run.events.state);
            entry.set("terminal", end);
            if (!skipped)
                record.set(
                        "interrupts",
                        outcome.has("interrupts")
                                ? outcome.get("interrupts")
                                : MAPPER.createArrayNode());
            record.remove("owner");

            save(key, record);
            live.journal.next(encode(end));
        } catch (Throwable error) {
            ObjectNode failed =
                    error instanceof AguiExecutionError known && !textOnly
                            ? known.event()
                            : AguiExecutionError.generic();
            if (AguiExecutionError.bytes(failed) > run.remaining)
                failed = AguiExecutionError.generic();
            try {
                persistFailure(key, live.id, run, failed, false);
            } catch (Exception rejected) {
                failed = AguiExecutionError.generic();
                try {
                    persistFailure(key, live.id, run, failed, true);
                } catch (Exception unavailable) {
                    System.getLogger(AguiAgent.class.getName())
                            .log(
                                    System.Logger.Level.WARNING,
                                    "AG-UI failure could not be persisted");
                }
            }
            live.journal.next(encode(failed));
        } finally {
            timer.dispose();
            app.protocolSlots().release();
            OWNERS.remove(live.owner);
            active.remove(key, live);
            live.journal.finish();
            live.done.complete(null);
        }
    }

    private void persistFailure(Key key, String id, Run run, ObjectNode failed, boolean minimal) {
        var record = store.read(key).deepCopy();
        var entry = (ObjectNode) find(record, id);
        if (!minimal) {
            entry.set("state", run.events.state);
        }
        record.remove("owner");
        // The failed marker always fits in the space reserved by the running owner.
        if (minimal) entry.put("failed", true);
        else entry.set("terminal", failed);
        save(key, record);
    }

    public static final class Run {
        public final Context context;
        public final JsonNode resume;
        private final ObjectNode record;
        private final AguiEvents events;
        private final AguiJournal output;
        private final Runnable save;
        private ObjectNode outcome = MAPPER.createObjectNode().put("type", "success");
        private String textId;
        private int remaining;
        private ArrayNode usage;

        /** Snapshot provider call statistics for this run only. */
        public void usage(ArrayNode values) {
            usage = AguiExecutionError.usage(values);
        }

        public void cancel() {
            context.cancelled().set(true);
        }

        private Run(
                Context ctx, ObjectNode input, ObjectNode record, AguiJournal sink, Runnable save) {
            this.context = ctx;
            this.record = record;
            this.output = sink;
            this.save = save;
            this.events = new AguiEvents(input, this::publish);
            this.resume = input.path("resume").deepCopy();
        }

        public JsonNode checkpoint() {
            return record.path("checkpoint").deepCopy();
        }

        public JsonNode state() {
            return events.state.deepCopy();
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
                        item.path("reason").isTextual()
                                && item.path("id").isTextual()
                                && ProtocolWire.validAguiId(
                                        "interruptId", item.path("id").textValue())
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
            require(name != null && !name.isBlank());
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
            if ("TOOL_CALL_RESULT".equals(event.path("type").asText())
                    && event.has("content")
                    && !ProtocolWire.isToolContent(event.path("content")))
                event = event.deepCopy().put("content", event.get("content").toString());
            events.emit(event);
        }

        private void publish(ObjectNode event) {
            int bytes = AguiExecutionError.bytes(event);
            require(bytes <= 1024 * 1024);
            remaining -= bytes;
            require(remaining >= 0);
            output.next(encode(event));
        }
    }
}
