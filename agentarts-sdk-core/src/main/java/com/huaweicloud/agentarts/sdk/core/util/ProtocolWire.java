package com.huaweicloud.agentarts.sdk.core.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Stateless checks and request-scoped diagnostics shared by both sides of the protocol. */
public final class ProtocolWire {
    private ProtocolWire() {}

    private static final Pattern CREDENTIAL =
            Pattern.compile(
                    "(?i)accesskeyid|awsaccesskeyid|signature|token|security-?token|x-(obs|amz)-(signature|credential|security-token)");
    private static final Pattern SIGNING =
            Pattern.compile(
                    "(?i)access[-_]?key([-_]?id)?|secret[-_]?key|ak|sk|authorization|credential|password|api[-_]?key|"
                        + "(access|security|auth|session)[-_]?token|expires|x-(obs|amz)-(algorithm|date|expires|signedheaders)");

    public static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid protocol input");
    }

    public static final class AguiInputException extends IllegalArgumentException {
        private final String code;
        private final ArrayNode detail;

        AguiInputException(String code, String message, ArrayNode detail) {
            super(message);
            this.code = code;
            this.detail = detail;
        }

        public String code() {
            return code;
        }

        public ArrayNode detail() {
            return detail.deepCopy();
        }
    }

    public static boolean validChannel(String channel) {
        return channel != null && channel.matches("[^\\x00-\\x1f\\x7f]{1,64}");
    }

    public static boolean validAguiId(String field, String value) {
        if (value == null || value.isEmpty() || value.codePointCount(0, value.length()) > 128)
            return false;
        return switch (field) {
            case "threadId" -> value.matches("[A-Za-z0-9_-]{1,64}");
            case "runId" -> value.matches("[^\\x00-\\x1f\\x7f]+");
            default -> true;
        };
    }

    public static boolean isToolContent(JsonNode content) {
        return AguiInput.toolContent(content);
    }

    /** Last received sequence, or -1 for a new run. */
    public static long attachSequence(JsonNode body) {
        var options = body.at("/forwardedProps/agentarts");
        if (options.isMissingNode() || (options.isObject() && !options.has("attach"))) return -1;
        var cursor = options.at("/attach/afterSequence");
        if (!cursor.isIntegralNumber()
                || !cursor.canConvertToLong()
                || cursor.longValue() < 0
                || !body.path("messages").isArray()
                || !body.path("messages").isEmpty()
                || !body.path("resume").isEmpty())
            throw new AguiInputException(
                    "INVALID_ATTACH", "Invalid attach input", JsonUtils.MAPPER.createArrayNode());
        return cursor.longValue();
    }

    public static void normalizeAgui(ObjectNode input) {
        new AguiInput().normalize(input);
    }

    public static ArrayNode aguiMessages(JsonNode input) {
        return AguiInput.validateMessages(input);
    }

    public static void agui(JsonNode input) {
        require(input instanceof ObjectNode);
        normalizeAgui((ObjectNode) input);
    }

    private static final Map<String, List<String>> EVENT_FIELDS =
            Map.ofEntries(
                    Map.entry("RUN_ERROR", List.of("message")),
                    Map.entry("RUN_STARTED", List.of("threadId", "runId")),
                    Map.entry("RUN_FINISHED", List.of("threadId", "runId")),
                    Map.entry("TEXT_MESSAGE_START", List.of("messageId")),
                    Map.entry("TEXT_MESSAGE_END", List.of("messageId")),
                    Map.entry("TEXT_MESSAGE_CONTENT", List.of("messageId", "delta")),
                    Map.entry("TEXT_MESSAGE_CHUNK", List.of()),
                    Map.entry("TOOL_CALL_START", List.of("toolCallId", "toolCallName")),
                    Map.entry("TOOL_CALL_ARGS", List.of("toolCallId", "delta")),
                    Map.entry("TOOL_CALL_END", List.of("toolCallId")),
                    Map.entry("TOOL_CALL_CHUNK", List.of()),
                    Map.entry("TOOL_CALL_RESULT", List.of("messageId", "toolCallId")),
                    Map.entry("STATE_SNAPSHOT", List.of()),
                    Map.entry("STATE_DELTA", List.of()),
                    Map.entry("MESSAGES_SNAPSHOT", List.of()),
                    Map.entry("STEP_STARTED", List.of("stepName")),
                    Map.entry("STEP_FINISHED", List.of("stepName")),
                    Map.entry("CUSTOM", List.of("name")),
                    Map.entry("RAW", List.of()),
                    Map.entry("REASONING_START", List.of("messageId")),
                    Map.entry("REASONING_END", List.of("messageId")),
                    Map.entry("REASONING_MESSAGE_START", List.of("messageId", "role")),
                    Map.entry("REASONING_MESSAGE_END", List.of("messageId")),
                    Map.entry("REASONING_MESSAGE_CONTENT", List.of("messageId", "delta")),
                    Map.entry("REASONING_MESSAGE_CHUNK", List.of()),
                    Map.entry(
                            "REASONING_ENCRYPTED_VALUE",
                            List.of("entityId", "subtype", "encryptedValue")),
                    Map.entry("ACTIVITY_SNAPSHOT", List.of("messageId", "activityType")),
                    Map.entry("ACTIVITY_DELTA", List.of("messageId", "activityType")),
                    Map.entry("SUBAGENT_STARTED", List.of("subagentRunId", "name")),
                    Map.entry("SUBAGENT_FINISHED", List.of("subagentRunId")),
                    Map.entry("SUBAGENT_ERROR", List.of("subagentRunId", "message")));

    public static void event(JsonNode data) {
        var kind = data.path("type").asText("");
        var required = EVENT_FIELDS.get(kind);
        require(required != null);
        for (String name : required) require(data.path(name).isTextual());
        for (String name :
                List.of(
                        "subagentRunId",
                        "parentRunId",
                        "protocolVersion",
                        "parentMessageId",
                        "parentSubagentRunId",
                        "parentToolCallId")) require(!data.has(name) || data.get(name).isTextual());
        for (String field : List.of("threadId", "runId", "parentRunId"))
            if (data.has(field)) require(validAguiId(field, data.path(field).textValue()));
        if (kind.equals("RUN_ERROR") && data.has("code")) require(data.path("code").isTextual());
        if (kind.endsWith("_CHUNK"))
            for (String name : List.of("messageId", "toolCallId", "toolCallName", "delta", "name"))
                require(!data.has(name) || data.get(name).isTextual());
        require(!data.has("timestamp") || data.path("timestamp").isNumber());
        require(!data.has("metadata") || data.path("metadata").isObject());
        if (data.has("usage")) {
            require(data.get("usage").isArray());
            for (var entry : data.get("usage")) {
                require(entry.isObject());
                for (String key : List.of("model", "provider"))
                    require(!entry.has(key) || entry.get(key).isTextual());
                for (String key :
                        List.of(
                                "inputTokens",
                                "outputTokens",
                                "totalTokens",
                                "reasoningTokens",
                                "cachedInputTokens",
                                "cacheWriteInputTokens")) {
                    if (!entry.has(key)) continue;
                    JsonNode count = entry.get(key);
                    require(
                            count.isIntegralNumber()
                                    && count.canConvertToLong()
                                    && count.longValue() >= 0
                                    && count.longValue() <= 9007199254740991L);
                }
            }
        }
        switch (kind) {
            case "STATE_DELTA" -> require(data.path("delta").isArray());
            case "STATE_SNAPSHOT" -> require(data.has("snapshot"));
            case "MESSAGES_SNAPSHOT" -> aguiMessages(data.path("messages"));
            case "ACTIVITY_SNAPSHOT" -> require(data.path("content").isObject());
            case "ACTIVITY_DELTA" -> require(data.path("patch").isArray());
            case "TOOL_CALL_RESULT" -> require(isToolContent(data.path("content")));
            case "REASONING_MESSAGE_START" ->
                    require(data.path("role").asText().equals("reasoning"));
            case "REASONING_ENCRYPTED_VALUE" ->
                    require(Set.of("message", "tool-call").contains(data.path("subtype").asText()));
            case "TEXT_MESSAGE_START", "TEXT_MESSAGE_CHUNK" ->
                    require(
                            !data.has("role")
                                    || Set.of("developer", "system", "assistant", "user")
                                            .contains(data.path("role").asText()));
            case "RUN_FINISHED" -> {
                if (data.has("outcome")) {
                    var outcome = data.get("outcome");
                    String type = outcome.path("type").asText();
                    require(Set.of("success", "cancelled", "interrupt").contains(type));
                    if (type.equals("interrupt")) {
                        var interrupts = outcome.path("interrupts");
                        require(interrupts.isArray() && !interrupts.isEmpty());
                        for (var item : interrupts) {
                            require(
                                    validAguiId("id", item.path("id").textValue())
                                            && item.path("reason").isTextual());
                            for (var key :
                                    List.of("subagentRunId", "message", "toolCallId", "expiresAt"))
                                require(!item.has(key) || item.get(key).isTextual());
                            for (var key : List.of("responseSchema", "metadata"))
                                require(!item.has(key) || item.get(key).isObject());
                        }
                    }
                }
            }
            default -> {
                /* required fields already validated */
            }
        }
    }

    public static List<String> playground(JsonNode body) {
        require(body.path("query").isTextual() && !body.path("query").asText().isEmpty());
        require(
                !body.has("memory")
                        && !body.has("model")
                        && !body.has("project_dir")
                        && !body.path("tools").has("mcp"));
        Set<String> secrets = new HashSet<>();
        for (String field : List.of("skills", "plugins")) {
            boolean plugin = field.equals("plugins");
            require(!body.has(field) || body.get(field).isArray());
            for (JsonNode item : body.path(field)) {
                if (!plugin)
                    for (String old : List.of("skill_id", "skill_name", "description", "version"))
                        require(!item.has(old));
                String url = (plugin ? item : item.path("obs")).path("obs_url").asText("");
                require(!url.isEmpty());
                secrets.add(url);
                try {
                    URI uri = URI.create(url);
                    if (plugin)
                        require(
                                url.length() <= 16383
                                        && url.startsWith("https://")
                                        && uri.getHost() != null
                                        && uri.getRawUserInfo() == null
                                        && uri.getRawFragment() == null);
                    if (uri.getRawQuery() == null) continue;
                    for (String pair : uri.getRawQuery().split("&")) {
                        String[] kv = pair.split("=", 2);
                        String key = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
                        boolean secret = CREDENTIAL.matcher(key).matches();
                        if (plugin) require(!secret && !SIGNING.matcher(key).matches());
                        if (secret && kv.length == 2 && !kv[1].isEmpty()) {
                            secrets.add(kv[1]);
                            secrets.add(URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
                        }
                    }
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Invalid Playground archive URL");
                }
            }
        }
        return secrets.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    public static String redact(String text, List<String> secrets) {
        if (text == null) return "Request failed";
        List<String> pieces = List.of(text);
        for (String key : secrets) {
            if (!text.contains(key)) continue;
            List<String> next = new ArrayList<>();
            for (String part : pieces) Collections.addAll(next, part.split(Pattern.quote(key), -1));
            pieces = next;
        }
        return String.join("[REDACTED]", pieces);
    }

    public static JsonNode redact(JsonNode value, List<String> secrets, boolean root) {
        if (secrets.isEmpty()) return value;
        var mapper = JsonUtils.MAPPER;
        if (value.isTextual())
            return mapper.getNodeFactory().textNode(redact(value.asText(), secrets));
        if (value.isArray()) {
            var out = mapper.createArrayNode();
            value.forEach(item -> out.add(redact(item, secrets, false)));
            return out;
        }
        if (!value.isObject()) return value;
        ObjectNode out = mapper.createObjectNode();
        value.fields()
                .forEachRemaining(
                        e -> {
                            String name = e.getKey();
                            if (root
                                    && Set.of("event_type", "request_id", "session_id")
                                            .contains(name)
                                    && e.getValue().isTextual()) out.set(name, e.getValue());
                            else
                                out.set(
                                        root && name.equals("error") ? name : redact(name, secrets),
                                        redact(e.getValue(), secrets, false));
                        });
        return out;
    }
}
