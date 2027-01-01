package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.fge.jsonpatch.JsonPatch;
import com.huaweicloud.agentarts.sdk.core.util.ProtocolWire;

import java.util.*;
import java.util.function.Consumer;

/** Per-run reducer. Public frames are emitted only after validation and normalization. */
final class AguiEvents {
    private final Consumer<ObjectNode> publish;
    private final Map<String, ObjectNode> texts = new HashMap<>();
    private final Map<String, ObjectNode> calls = new HashMap<>();
    private final Set<String> reasoning = new HashSet<>();
    private final Set<String> children = new HashSet<>();
    private final Deque<String> steps = new ArrayDeque<>();
    private boolean closed;
    private Chunk pending;
    ArrayNode messages;
    JsonNode state;

    AguiEvents(ObjectNode input, Consumer<ObjectNode> publish) {
        this.publish = publish;
        messages = input.path("messages").deepCopy();
        state =
                input.hasNonNull("state")
                        ? input.get("state").deepCopy()
                        : MAPPER.createObjectNode();
    }

    private record Chunk(String prefix, String key, String id, String child) {
        ObjectNode event(String suffix) {
            var event = MAPPER.createObjectNode().put("type", prefix + suffix).put(key, id);
            if (child != null) event.put("subagentRunId", child);
            return event;
        }
    }

    private void closeChunk() {
        if (pending != null) {
            var done = pending;
            pending = null;
            apply(done.event("_END"));
        }
    }

    void finish() {
        require(!closed);
        closeChunk();
        closed = true;
        require(
                texts.isEmpty()
                        && calls.isEmpty()
                        && steps.isEmpty()
                        && reasoning.isEmpty()
                        && children.isEmpty());
    }

    void emit(ObjectNode raw) {
        require(!closed);
        try {
            ProtocolWire.event(raw);
            String type = raw.path("type").asText();
            if (!type.endsWith("_CHUNK")) {
                closeChunk();
                apply(raw.deepCopy());
                return;
            }
            String prefix = type.substring(0, type.length() - 6);
            boolean tool = prefix.equals("TOOL_CALL");
            String key = tool ? "toolCallId" : "messageId";
            String child = raw.path("subagentRunId").asText(null);
            if (pending != null
                    && (!pending.prefix.equals(prefix)
                            || raw.has(key) && !pending.id.equals(raw.get(key).asText())
                            || child != null && !Objects.equals(child, pending.child)))
                closeChunk();
            if (pending == null) {
                require(raw.hasNonNull(key));
                pending = new Chunk(prefix, key, raw.get(key).asText(), child);
                ObjectNode start = pending.event("_START");
                if (tool) {
                    require(raw.hasNonNull("toolCallName"));
                    start.set("toolCallName", raw.get("toolCallName"));
                    copy(raw, start, "parentMessageId");
                } else {
                    start.put(
                            "role",
                            prefix.equals("REASONING_MESSAGE")
                                    ? "reasoning"
                                    : raw.path("role").asText("assistant"));
                    copy(raw, start, "name");
                }
                copy(raw, start, "metadata");
                apply(start);
            }
            if (raw.hasNonNull("delta") && !raw.get("delta").asText().isEmpty())
                apply(
                        pending.event(tool ? "_ARGS" : "_CONTENT")
                                .put("delta", raw.get("delta").asText()));
        } catch (RuntimeException e) {
            closed = true;
            throw e;
        }
    }

    private static void copy(ObjectNode src, ObjectNode target, String field) {
        if (src.has(field)) target.set(field, src.get(field).deepCopy());
    }

    private ObjectNode find(String id) {
        for (int i = messages.size() - 1; i >= 0; --i) {
            JsonNode m = messages.get(i);
            if (id.equals(m.path("id").asText())) return (ObjectNode) m;
        }
        return null;
    }

    private ObjectNode append(ObjectNode event, String id, String role) {
        ObjectNode message = messages.addObject().put("id", id).put("role", role);
        copy(event, message, "subagentRunId");
        copy(event, message, "metadata");
        return message;
    }

    private static JsonNode patch(JsonNode before, JsonNode changes) {
        try {
            return JsonPatch.fromJson(changes).apply(before.deepCopy());
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid AG-UI patch");
        }
    }

    private void encrypt(ObjectNode event) {
        String id = event.get("entityId").asText();
        if ("message".equals(event.get("subtype").asText())) {
            var target = find(id);
            if (target != null) copy(event, target, "encryptedValue");
        } else {
            for (JsonNode msg : messages)
                for (JsonNode call : msg.path("toolCalls"))
                    if (id.equals(call.path("id").asText()))
                        copy(event, (ObjectNode) call, "encryptedValue");
        }
    }

    private void apply(ObjectNode event) {
        ProtocolWire.event(event);
        String type = event.path("type").asText(), mid = event.path("messageId").asText();
        String tid = event.path("toolCallId").asText(),
                child = event.path("subagentRunId").asText();
        switch (type) {
            case "RUN_STARTED", "RUN_FINISHED", "RUN_ERROR" ->
                    throw new IllegalArgumentException("Reserved event");
            case "MESSAGES_SNAPSHOT" -> {
                require(texts.isEmpty() && calls.isEmpty());
                messages = ProtocolWire.aguiMessages(event.get("messages"));
            }
            case "STATE_SNAPSHOT" -> state = event.get("snapshot").deepCopy();
            case "STATE_DELTA" -> state = patch(state, event.get("delta"));
            case "STEP_STARTED" -> steps.push(event.get("stepName").asText());
            case "STEP_FINISHED" ->
                    require(!steps.isEmpty() && steps.pop().equals(event.get("stepName").asText()));
            case "REASONING_START" -> require(reasoning.add(mid));
            case "REASONING_END" -> require(reasoning.remove(mid));
            case "REASONING_ENCRYPTED_VALUE" -> encrypt(event);
            case "SUBAGENT_STARTED" -> require(children.add(child));
            case "SUBAGENT_FINISHED", "SUBAGENT_ERROR" -> require(children.remove(child));
            case "ACTIVITY_SNAPSHOT" -> {
                ObjectNode m = find(mid);
                if (m == null) m = append(event, mid, "activity");
                else {
                    require("activity".equals(m.path("role").asText()));
                    if (!event.path("replace").asBoolean(true)) break;
                }
                m.set("activityType", event.get("activityType"));
                m.set("content", event.get("content").deepCopy());
            }
            case "ACTIVITY_DELTA" -> {
                ObjectNode m = find(mid);
                require(m != null && event.get("activityType").equals(m.get("activityType")));
                m.set("content", patch(m.path("content"), event.get("patch")));
            }
            case "TEXT_MESSAGE_START", "REASONING_MESSAGE_START" -> {
                require(!texts.containsKey(mid));
                var m =
                        append(event, mid, event.path("role").asText("assistant"))
                                .put("content", "");
                copy(event, m, "name");
                texts.put(mid, m);
            }
            case "TEXT_MESSAGE_CONTENT", "REASONING_MESSAGE_CONTENT" -> {
                ObjectNode text = texts.get(mid);
                require(
                        text != null
                                && type.startsWith("REASONING")
                                        == text.path("role").asText().equals("reasoning"));
                text.put("content", text.path("content").asText() + event.get("delta").asText());
            }
            case "TEXT_MESSAGE_END", "REASONING_MESSAGE_END" -> {
                ObjectNode text = texts.remove(mid);
                require(
                        text != null
                                && type.startsWith("REASONING")
                                        == text.path("role").asText().equals("reasoning"));
            }
            case "TOOL_CALL_START" -> {
                require(!calls.containsKey(tid));
                String parent = event.path("parentMessageId").asText(tid);
                ObjectNode m = find(parent);
                if (m == null) m = append(event, parent, "assistant");
                require("assistant".equals(m.path("role").asText()));
                var fn =
                        m.withArray("toolCalls")
                                .addObject()
                                .put("type", "function")
                                .put("id", tid)
                                .putObject("function")
                                .put("name", event.get("toolCallName").asText())
                                .put("arguments", "");
                calls.put(tid, fn);
            }
            case "TOOL_CALL_ARGS" -> {
                ObjectNode fn = calls.get(tid);
                require(fn != null);
                fn.put("arguments", fn.path("arguments").asText() + event.get("delta").asText());
            }
            case "TOOL_CALL_END" -> require(calls.remove(tid) != null);
            case "TOOL_CALL_RESULT" ->
                    append(event, mid, "tool")
                            .put("toolCallId", tid)
                            .set("content", event.get("content").deepCopy());
            case "CUSTOM", "RAW" -> {
                /* observer-only */
            }
            default -> throw new IllegalArgumentException("Unsupported AG-UI event");
        }
        publish.accept(event);
    }
}
