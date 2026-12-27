package com.huaweicloud.agentarts.sdk.core.util;

import com.fasterxml.jackson.databind.JsonNode;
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

    public static void agui(JsonNode input) {
        for (String key : List.of("threadId", "runId"))
            require(input.path(key).isTextual() && !input.path(key).asText().isEmpty());
        for (String key : List.of("tools", "messages", "context"))
            require(input.path(key).isArray());
        require(!input.has("protocolVersion") || input.get("protocolVersion").isTextual());
        for (JsonNode message : input.path("messages")) {
            require(
                    message.path("id").isTextual()
                            && Set.of(
                                            "user",
                                            "assistant",
                                            "developer",
                                            "tool",
                                            "system",
                                            "activity",
                                            "reasoning")
                                    .contains(message.path("role").asText()));
        }
        for (JsonNode tool : input.path("tools")) require(tool.path("name").isTextual());
    }

    public static void event(JsonNode data) {
        String kind = data.path("type").asText("");
        require(data.path("type").isTextual() && !kind.isEmpty());
        List<String> fields =
                switch (kind) {
                    case "RUN_ERROR" -> List.of("message");
                    case "RUN_STARTED", "RUN_FINISHED" -> List.of("threadId", "runId");
                    case "TEXT_MESSAGE_START", "TEXT_MESSAGE_END" -> List.of("messageId");
                    case "TEXT_MESSAGE_CONTENT" -> List.of("messageId", "delta");
                    case "TOOL_CALL_START" -> List.of("toolCallId", "toolCallName");
                    case "TOOL_CALL_ARGS" -> List.of("toolCallId", "delta");
                    case "TOOL_CALL_END" -> List.of("toolCallId");
                    case "TOOL_CALL_RESULT" -> List.of("toolCallId", "messageId");
                    case "STEP_STARTED", "STEP_FINISHED" -> List.of("stepName");
                    case "CUSTOM" -> List.of("name");
                    default -> List.of();
                };
        for (String name : fields) require(data.path(name).isTextual());
        if (kind.equals("STATE_DELTA")) require(data.path("delta").isArray());
        if (kind.equals("MESSAGES_SNAPSHOT")) require(data.path("messages").isArray());
        if (kind.equals("STATE_SNAPSHOT")) require(data.has("snapshot"));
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
