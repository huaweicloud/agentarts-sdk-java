package com.huaweicloud.agentarts.sdk.core.util;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Schema-owned keys are closed. Keep application data and metadata opaque. */
final class AguiInput {
    private static final String BASE = "id role subagentRunId metadata content";
    private static final String COMMON = BASE + " name encryptedValue";
    private static final Map<String, String> MESSAGE =
            Map.of(
                    "user",
                    COMMON,
                    "assistant",
                    COMMON + " toolCalls",
                    "developer",
                    COMMON,
                    "system",
                    COMMON,
                    "tool",
                    BASE + " encryptedValue toolCallId error",
                    "reasoning",
                    BASE + " encryptedValue",
                    "activity",
                    BASE + " activityType");
    private final ArrayNode details = MAPPER.createArrayNode();

    private void issue(ArrayNode path, String code, String message) {
        if (details.size() < 8)
            details.addObject().put("code", code).put("message", message).set("path", path);
    }

    private void invalid(ArrayNode path) {
        issue(path, "invalid_value", "Invalid input");
    }

    private boolean expect(JsonNode value, ArrayNode path, String type) {
        String actual =
                switch (value.getNodeType()) {
                    case MISSING -> "undefined";
                    case STRING -> "string";
                    case NULL -> "null";
                    case OBJECT -> "object";
                    case ARRAY -> "array";
                    case BOOLEAN -> "boolean";
                    default -> "number";
                };
        if (actual.equals(type)) return true;
        issue(path, "invalid_type", "Invalid input: expected " + type + ", received " + actual);
        return false;
    }

    private ObjectNode pick(
            JsonNode input, ArrayNode path, String fields, String required, String optional) {
        ObjectNode value = MAPPER.createObjectNode();
        if (!expect(input, path, "object")) return value;
        for (String key : fields.split(" ")) if (input.has(key)) value.set(key, input.get(key));
        if (!required.isEmpty())
            for (String name : required.split(" "))
                expect(value.path(name), path.deepCopy().add(name), "string");
        if (!optional.isEmpty())
            for (String name : optional.split(" "))
                if (value.has(name)) expect(value.path(name), path.deepCopy().add(name), "string");
        if (value.has("metadata")
                && !fields.contains("source")
                && !fields.contains("text")
                && !value.path("metadata").isObject())
            issue(path.deepCopy().add("metadata"), "custom", "Invalid input");
        return value;
    }

    private ArrayNode parts(JsonNode input, ArrayNode path, boolean managed) {
        ArrayNode result = MAPPER.createArrayNode();
        for (int n = 0; n < input.size(); n++) {
            JsonNode raw = input.get(n);
            var at = path.deepCopy().add(n);
            if (!raw.path("type").isTextual()) {
                issue(at, "invalid_union", "Invalid input");
                continue;
            }
            switch (raw.get("type").asText()) {
                case "text" -> result.add(pick(raw, at, "type id text metadata", "text", "id"));
                case "image", "audio", "video", "document" -> {
                    var src = raw.path("source");
                    if (!src.path("type").isTextual()) {
                        issue(at.add("source"), "invalid_union", "Invalid input");
                        continue;
                    }
                    String type = src.get("type").asText();
                    if (!Set.of("data", "file", "url").contains(type)
                            || (managed && type.equals("file"))) {
                        invalid(at.add("source").add("type"));
                        continue;
                    }
                    ObjectNode part = pick(raw, at, "type id source metadata", "", "id");
                    String keys =
                            type.equals("file")
                                    ? "type value mimeType provider"
                                    : "type value mimeType";
                    part.set(
                            "source",
                            pick(
                                    src,
                                    at.add("source"),
                                    keys,
                                    !managed && type.equals("data") ? "value mimeType" : "value",
                                    "mimeType provider"));
                    result.add(part);
                }
                default -> {
                    invalid(at.add("type"));
                }
            }
        }
        return result;
    }

    private ArrayNode calls(JsonNode items, ArrayNode path) {
        ArrayNode result = MAPPER.createArrayNode();
        if (expect(items, path, "array"))
            for (int i = 0; i < items.size(); i++) {
                var at = path.deepCopy().add(i);
                ObjectNode call =
                        pick(
                                items.get(i),
                                at,
                                "id type function encryptedValue metadata",
                                "id",
                                "encryptedValue");
                if (!call.path("type").asText().equals("function"))
                    invalid(at.deepCopy().add("type"));
                call.set(
                        "function",
                        pick(
                                call.path("function"),
                                at.add("function"),
                                "name arguments",
                                "name arguments",
                                ""));
                result.add(call);
            }
        return result;
    }

    private ArrayNode messages(JsonNode raw, boolean managed) {
        ArrayNode result = MAPPER.createArrayNode();
        if (!expect(raw, MAPPER.createArrayNode().add("messages"), "array")) return result;
        for (int i = 0; i < raw.size(); i++) {
            var at = MAPPER.createArrayNode().add("messages").add(i);
            JsonNode item = raw.get(i);
            if (!item.path("role").isTextual()) {
                issue(at, "invalid_union", "Invalid input");
                continue;
            }
            String role = item.get("role").asText();
            if (!MESSAGE.containsKey(role) || (managed && !role.equals("user"))) {
                invalid(at.add("role"));
                continue;
            }
            var msg =
                    pick(
                            item,
                            at,
                            MESSAGE.get(role),
                            "id",
                            "name subagentRunId encryptedValue error");
            var content = msg.path("content");
            var path = at.deepCopy().add("content");
            switch (role) {
                case "user", "tool" -> {
                    if (content.isArray()) msg.set("content", parts(content, path, managed));
                    else if (!content.isTextual()) issue(path, "invalid_union", "Invalid input");
                    if (role.equals("tool"))
                        expect(msg.path("toolCallId"), at.add("toolCallId"), "string");
                }
                case "activity" -> {
                    expect(msg.path("activityType"), at.add("activityType"), "string");
                    expect(content, path, "object");
                }
                case "assistant" -> {
                    if (msg.has("content")) expect(content, path, "string");
                    if (msg.has("toolCalls"))
                        msg.set("toolCalls", calls(msg.get("toolCalls"), at.add("toolCalls")));
                }
                default -> expect(content, path, "string");
            }
            result.add(msg);
        }
        return result;
    }

    private void entries(ObjectNode value, String field, String keys, String required) {
        var entries = value.path(field);
        var path = MAPPER.createArrayNode().add(field);
        ArrayNode clean = value.putArray(field);
        if (!entries.isMissingNode() && expect(entries, path, "array")) {
            for (int i = 0; i < entries.size(); i++) {
                var at = path.deepCopy().add(i);
                ObjectNode item = pick(entries.get(i), at, keys, required, "");
                if (field.equals("resume")
                        && !Set.of("resolved", "cancelled").contains(item.path("status").asText()))
                    invalid(at.deepCopy().add("status"));
                if (field.equals("resume")
                        && !ProtocolWire.validAguiId(
                                "interruptId", item.path("interruptId").textValue()))
                    invalid(at.deepCopy().add("interruptId"));
                clean.add(item);
            }
        }
    }

    static ArrayNode validateMessages(JsonNode value) {
        var parser = new AguiInput();
        var result = parser.messages(value, false);
        if (!parser.details.isEmpty() || result.size() != value.size())
            throw new ProtocolWire.AguiInputException(
                    "INVALID_INPUT", "Invalid AG-UI input", parser.details);
        return result;
    }

    static boolean toolContent(JsonNode content) {
        if (content.isTextual()) return true;
        if (!content.isArray() || content.size() > 1000) return false;
        var parser = new AguiInput();
        var parts = parser.parts(content, MAPPER.createArrayNode(), false);
        if (!parser.details.isEmpty()) return false;
        for (var part : parts) {
            if (part.has("id") && !ProtocolWire.validAguiId("id", part.path("id").textValue()))
                return false;
            if (part.has("metadata") && !part.path("metadata").isObject()) return false;
            String text = part.path("text").asText("");
            if (text.codePointCount(0, text.length()) > 1048576) return false;
        }
        return true;
    }

    void normalize(ObjectNode input) {
        var body =
                pick(
                        input,
                        MAPPER.createArrayNode(),
                        "threadId runId protocolVersion parentRunId state messages tools context"
                                + " forwardedProps resume",
                        "threadId runId",
                        "parentRunId");
        for (String field : List.of("threadId", "runId", "parentRunId")) {
            var id = body.path(field);
            if (id.isTextual() && !ProtocolWire.validAguiId(field, id.textValue()))
                invalid(MAPPER.createArrayNode().add(field));
        }
        for (String field : List.of("state", "forwardedProps"))
            expect(body.path(field), MAPPER.createArrayNode().add(field), "object");
        if (!body.has("context")) invalid(MAPPER.createArrayNode().add("context"));
        body.set("messages", messages(body.path("messages"), true));
        entries(body, "context", "description value", "description value");
        if (body.has("resume"))
            entries(body, "resume", "interruptId status payload metadata", "interruptId status");
        if (!details.isEmpty())
            throw new ProtocolWire.AguiInputException(
                    "INVALID_INPUT", "Invalid AG-UI input", details);
        if (ProtocolWire.attachSequence(body) < 0
                && body.path("messages").isEmpty()
                && body.path("resume").isEmpty())
            throw new ProtocolWire.AguiInputException(
                    "INVALID_INPUT", "Expected user input or resume", details);
        input.removeAll();
        input.setAll(body);
    }
}
