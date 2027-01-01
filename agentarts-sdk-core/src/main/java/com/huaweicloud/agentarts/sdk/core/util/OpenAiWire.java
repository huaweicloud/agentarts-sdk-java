package com.huaweicloud.agentarts.sdk.core.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Set;

/** Managed Agent Chat Completions contract shared by the HTTP server and the Java client. */
public final class OpenAiWire {
    private OpenAiWire() {}

    public static final Set<String> EFFORTS =
            Set.of("none", "minimal", "low", "medium", "high", "xhigh", "max");
    public static final List<String> CLIENT_TOOLS =
            List.of("tools", "tool_choice", "parallel_tool_calls", "functions", "function_call");

    private static void check(boolean valid, String field) {
        if (!valid) throw new IllegalArgumentException(field);
    }

    private static boolean text(JsonNode node) {
        return node.isTextual()
                && node.textValue()
                        .codePoints()
                        .anyMatch(
                                c ->
                                        !Character.isWhitespace(c)
                                                && !Character.isSpaceChar(c)
                                                && c != 0x85);
    }

    /** Validate an SDK-owned copy. Unknown model options are left to the Harness. */
    public static void request(ObjectNode body) {
        for (String key : CLIENT_TOOLS) check(!body.has(key), key);
        check(!body.has("query"), "query");
        check(!body.has("model") || text(body.path("model")), "model");
        if (body.path("reasoning_effort").isNull()) body.remove("reasoning_effort");
        check(
                !body.has("reasoning_effort")
                        || EFFORTS.contains(body.path("reasoning_effort").asText()),
                "reasoning_effort");
        var messages = body.path("messages");
        check(messages.isArray() && !messages.isEmpty(), "messages");
        int i = 0;
        for (var message : messages) {
            String path = "messages[" + (i++) + "]";
            check(message.isObject(), path);
            check("user".equals(message.path("role").textValue()), path + ".role");
            check(!message.has("name") || message.path("name").isTextual(), path + ".name");
            var content = message.path("content");
            if (content.isTextual()) continue;
            check(content.isArray() && !content.isEmpty(), path + ".content");
            int j = 0;
            for (var part : content) part(part, path + ".content[" + (j++) + "]");
        }
        check(!body.has("agent_config"), "agent_config");
        check(!body.hasNonNull("stream") || body.path("stream").isBoolean(), "stream");
        if (body.has("stream_options")) {
            var options = body.path("stream_options");
            check(body.path("stream").asBoolean() && options.isObject(), "stream_options");
            check(
                    !options.has("include_usage") || options.path("include_usage").isBoolean(),
                    "stream_options.include_usage");
        }
    }

    private static void part(JsonNode item, String path) {
        check(item.isObject(), path);
        String kind = item.path("type").asText();
        check(Set.of("text", "image_url", "input_audio", "file").contains(kind), path + ".type");
        var value = item.path(kind);
        String field = path + "." + kind;
        if (kind.equals("text")) {
            check(value.isTextual(), field);
            return;
        }
        check(value.isObject(), field);
        switch (kind) {
            case "image_url" -> {
                check(text(value.path("url")), field + ".url");
                check(
                        !value.has("detail")
                                || Set.of("auto", "low", "high", "original")
                                        .contains(value.path("detail").asText()),
                        field + ".detail");
            }
            case "input_audio" -> {
                check(text(value.path("data")), field + ".data");
                check(
                        Set.of("wav", "mp3").contains(value.path("format").asText()),
                        field + ".format");
            }
            case "file" -> {
                for (String key : List.of("file_id", "filename", "file_data"))
                    check(!value.has(key) || value.path(key).isTextual(), field + "." + key);
            }
        }
    }

    /** One validator per HTTP response. A stop can be followed by one usage-only chunk. */
    public static final class Completion {
        private record Identity(String id, long created, String model) {}

        private final boolean stream, includeUsage;
        private Identity identity;
        private boolean finished, usageSeen;

        public Completion(boolean stream, boolean includeUsage) {
            this.stream = stream;
            this.includeUsage = includeUsage;
        }

        private static void require(boolean condition) {
            if (!condition) throw new IllegalStateException("Invalid Chat Completions response");
        }

        public boolean finished() {
            return finished;
        }

        public void end() {
            require(finished);
        }

        /**
         * Validate the public wire format without silently dropping unexpected assistant fields.
         */
        public JsonNode fromWire(JsonNode row) {
            validate(row);
            if (row.has("usage")) require(stream ? includeUsage : row.hasNonNull("usage"));
            if (!row.path("choices").isEmpty()) {
                var answer = row.at(stream ? "/choices/0/delta" : "/choices/0/message");
                answer.fieldNames()
                        .forEachRemaining(
                                key -> require(key.equals("role") || key.equals("content")));
            }
            return row;
        }

        /** Expose only the final answer. A null return suppresses unrequested usage. */
        public ObjectNode fromAdapter(ObjectNode row) {
            require(row != null);
            var result = row.deepCopy();
            validate(result);
            if (result.path("choices").isEmpty()) return includeUsage ? result : null;
            var answer = (ObjectNode) result.at(stream ? "/choices/0/delta" : "/choices/0/message");
            answer.retain("role", "content");
            if (stream && includeUsage) result.putNull("usage");
            else if (stream || result.path("usage").isNull()) result.remove("usage");
            return result;
        }

        private void validate(JsonNode row) {
            require(!usageSeen && row != null && row.isObject() && !row.has("error"));
            require(
                    (stream ? "chat.completion.chunk" : "chat.completion")
                            .equals(row.path("object").textValue()));
            var created = row.path("created");
            require(
                    text(row.path("id"))
                            && text(row.path("model"))
                            && created.isIntegralNumber()
                            && created.canConvertToLong());
            var current =
                    new Identity(
                            row.path("id").textValue(),
                            created.longValue(),
                            row.path("model").textValue());
            boolean first = identity == null;
            if (first) identity = current;
            else require(identity.equals(current));

            if (row.hasNonNull("usage")) usage(row.path("usage"));
            var choices = row.path("choices");
            require(choices.isArray());
            if (choices.isEmpty()) {
                require(stream && finished && row.hasNonNull("usage"));
                usageSeen = true;
                return;
            }
            require(!finished && choices.size() == 1);
            var choice = choices.get(0);
            var index = choice.path("index");
            require(index.isIntegralNumber() && index.canConvertToInt() && index.intValue() == 0);
            var answer = choice.path(stream ? "delta" : "message");
            require(
                    answer.isObject()
                            && !answer.hasNonNull("tool_calls")
                            && !answer.hasNonNull("function_call"));
            if (first || answer.has("role"))
                require("assistant".equals(answer.path("role").textValue()));
            require(
                    (stream && !answer.hasNonNull("content"))
                            || answer.path("content").isTextual());
            if (stream) require(!row.hasNonNull("usage"));
            var reason = choice.path("finish_reason");
            if (stream && reason.isNull()) return;
            require("stop".equals(reason.textValue()));
            finished = true;
        }

        private static void usage(JsonNode value) {
            for (String field : List.of("prompt_tokens", "completion_tokens", "total_tokens"))
                count(value.path(field));
            details(
                    value.path("completion_tokens_details"),
                    "accepted_prediction_tokens",
                    "audio_tokens",
                    "reasoning_tokens",
                    "text_tokens",
                    "rejected_prediction_tokens");
            details(
                    value.path("prompt_tokens_details"),
                    "audio_tokens",
                    "cached_tokens",
                    "text_tokens",
                    "image_tokens",
                    "cache_write_tokens");
        }

        private static void details(JsonNode details, String... keys) {
            if (details.isMissingNode()) return;
            require(details.isObject());
            for (String key : keys) if (details.has(key)) count(details.path(key));
        }

        private static void count(JsonNode value) {
            require(value.isIntegralNumber() && value.bigIntegerValue().signum() >= 0);
        }
    }
}
