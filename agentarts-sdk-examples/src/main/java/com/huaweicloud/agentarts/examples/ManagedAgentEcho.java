package com.huaweicloud.agentarts.examples;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.runtime.AgentArtsRuntimeApp;
import com.huaweicloud.agentarts.sdk.runtime.AguiAgent;

import io.vertx.core.MultiMap;

import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Local-only, single-user fixture for all seven routes. No provider or external tools. */
public final class ManagedAgentEcho implements ManagedAgentHarness {
    private record Session(Principal principal, String id) {}

    private final Map<Session, List<JsonNode>> history = new ConcurrentHashMap<>();

    public static void main(String[] args) {
        String token = System.getenv("DEMO_TOKEN");
        if (token == null || token.isBlank())
            throw new IllegalArgumentException("Set DEMO_TOKEN before launching");
        var app = new AgentArtsRuntimeApp();
        mountManagedAgent(
                app,
                rc ->
                        ("Bearer " + token).equals(rc.request().getHeader("Authorization"))
                                ? new Principal("local", "demo")
                                : null,
                new ManagedAgentEcho(),
                false,
                "echo",
                Set.of("none"));
        app.run(args.length == 0 ? 8080 : Integer.parseInt(args[0]), "127.0.0.1");
        System.out.println("Listening on http://127.0.0.1:" + app.getPort());
    }

    private static Execution echo(String text, Context ctx) {
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < text.length(); ) {
            int end = Math.min(text.length(), i + 2048);
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            events.add(
                    new Event(
                            "chat.delta",
                            ctx.requestId(),
                            MAPPER.createObjectNode().put("content", text.substring(i, end))));
            i = end;
        }
        events.add(
                new Event(
                        "chat.final",
                        ctx.requestId(),
                        MAPPER.createObjectNode().put("is_complete", true)));
        return new Execution(Flux.fromIterable(events));
    }

    @Override
    public Execution startChat(ObjectNode input, Context ctx) {
        String text = input.path("query").asText();
        if ("/ask".equals(text)) {
            var question =
                    MAPPER.createObjectNode()
                            .put("request_id", ctx.requestId())
                            .put("source", "permission_interrupt");
            var options =
                    question.putArray("questions")
                            .addObject()
                            .put("question", "Continue?")
                            .putArray("options");
            options.addObject().put("label", "yes");
            options.addObject().put("label", "no");
            return new Execution(
                    Flux.just(new Event("chat.ask_user_question", ctx.requestId(), question)));
        }
        var key = new Session(ctx.principal(), ctx.sessionId());
        history.compute(
                key,
                (k, prior) -> {
                    var rows = prior == null ? new ArrayList<JsonNode>() : new ArrayList<>(prior);
                    rows.add(MAPPER.createObjectNode().put("role", "user").put("content", text));
                    rows.add(
                            MAPPER.createObjectNode()
                                    .put("role", "assistant")
                                    .put("content", text)
                                    .put("event_type", "chat.final"));
                    return List.copyOf(rows);
                });
        return echo(text, ctx);
    }

    @Override
    public Execution startPlayground(ObjectNode body, Context ctx, MultiMap headers) {
        return echo(body.path("system_prompt").asText("") + body.path("query").asText(), ctx);
    }

    @Override
    public History readHistory(int page, int size, Context ctx) {
        var rows = history.getOrDefault(new Session(ctx.principal(), ctx.sessionId()), List.of());
        int from = Math.min(rows.size(), (page - 1) * size);
        return new History(
                rows.subList(from, Math.min(from + size, rows.size())),
                Math.max(1, (rows.size() + size - 1) / size));
    }

    @Override
    public Execution answerQuestion(ObjectNode body, Context ctx) {
        var selected = body.at("/answers/0/selected_options");
        boolean yes =
                "answered".equals(body.path("status").asText())
                        && selected.size() == 1
                        && "yes".equals(selected.path(0).asText());
        return new Execution(
                Flux.just(
                        new Event(
                                "chat.final",
                                ctx.requestId(),
                                MAPPER.createObjectNode()
                                        .put("content", yes ? "approved" : "declined"))));
    }

    @Override
    public ObjectNode interrupt(String intent, Context ctx) {
        // Echo completes synchronously and has no pending work to cancel.
        return MAPPER.createObjectNode().put("ok", false).put("request_id", ctx.requestId());
    }

    @Override
    public OpenAiExecution complete(ObjectNode body, Context ctx) {
        StringJoiner parts = new StringJoiner(" ");
        int i = 0;
        for (var message : body.path("messages")) {
            if (!message.path("content").isTextual())
                throw new OpenAiFailure(
                        400, "text_only", "Echo accepts text only", "messages[" + i + "].content");
            parts.add(message.path("content").textValue());
            i++;
        }
        String text = parts.toString();
        // Echo counts whitespace-delimited words. Production adapters use actual provider totals.
        int count = text.isBlank() ? 0 : text.strip().split("(?U)\\s+").length;
        var usage =
                MAPPER.createObjectNode()
                        .put("prompt_tokens", count)
                        .put("completion_tokens", count)
                        .put("total_tokens", 2 * count);
        boolean stream = body.path("stream").asBoolean();
        var base =
                MAPPER.createObjectNode()
                        .put("id", ctx.requestId())
                        .put("created", Instant.now().getEpochSecond())
                        .put("model", "echo")
                        .put("object", stream ? "chat.completion.chunk" : "chat.completion");
        if (!stream) {
            base.putArray("choices")
                    .addObject()
                    .put("index", 0)
                    .put("finish_reason", "stop")
                    .putObject("message")
                    .put("role", "assistant")
                    .put("content", text);
            base.set("usage", usage);
            return OpenAiExecution.json(base);
        }
        var chunks =
                Flux.just(
                        chunk(base, "role", "assistant"),
                        chunk(base, "content", text),
                        chunk(base, null, null));
        if (body.at("/stream_options/include_usage").asBoolean()) {
            var stats = base.deepCopy();
            stats.putArray("choices");
            stats.set("usage", usage);
            chunks = chunks.concatWithValues(stats);
        }
        return OpenAiExecution.stream(chunks);
    }

    private static ObjectNode chunk(ObjectNode base, String key, String value) {
        var row = base.deepCopy();
        var choice = row.putArray("choices").addObject().put("index", 0);
        var delta = choice.putObject("delta");
        if (key == null) choice.put("finish_reason", "stop");
        else {
            delta.put(key, value);
            choice.putNull("finish_reason");
        }
        return row;
    }

    @Override
    public JsonNode run(ObjectNode body, AguiAgent.Run run) {
        if (!run.resume.isEmpty()) {
            var answer = run.resume.get(0);
            boolean cancelled = "cancelled".equals(answer.path("status").textValue());
            if (!cancelled && !answer.path("payload").isBoolean()) {
                run.interrupt(
                        MAPPER.createArrayNode().add(run.checkpoint().path("question")),
                        run.checkpoint());
                return null;
            }
            String decision =
                    cancelled
                            ? "cancelled"
                            : answer.path("payload").asBoolean() ? "approved" : "declined";
            return MAPPER.createObjectNode()
                    .put("action", run.checkpoint().path("action").asText())
                    .put("decision", decision);
        }
        var content = body.at("/messages/0/content");
        if ("/approve-demo".equals(content.textValue())) {
            var question =
                    MAPPER.createObjectNode()
                            .put("id", UUID.randomUUID().toString())
                            .put("reason", "approval")
                            .put("message", "Continue?");
            question.putObject("responseSchema").put("type", "boolean");
            run.interrupt(
                    MAPPER.createArrayNode().add(question),
                    MAPPER.createObjectNode().put("action", "demo").set("question", question));
        } else run.emitText(content.isTextual() ? content.textValue() : "Received media");
        return null;
    }
}
