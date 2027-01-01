package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/** Explicitly public application error. Pass only reviewed, client-safe text. */
public final class AguiExecutionError extends RuntimeException {
    private final ObjectNode value;

    public AguiExecutionError(String code, String message) {
        this(code, message, null);
    }

    public AguiExecutionError(String code, String message, ArrayNode usage) {
        super(message);
        require(code != null && code.matches("[A-Za-z][A-Za-z0-9_.-]{0,127}"));
        require(
                message != null
                        && !message.isBlank()
                        && message.length() <= 1024
                        && message.matches("[^\\x00-\\x1f\\x7f]+"));
        value = generic().put("code", code).put("message", message);
        if (usage != null) value.set("usage", usage(usage));
    }

    ObjectNode event() {
        return value.deepCopy();
    }

    static ObjectNode generic() {
        return MAPPER.createObjectNode()
                .put("type", "RUN_ERROR")
                .put("message", "Agent execution failed")
                .put("code", "EXECUTION_FAILED");
    }

    static int bytes(JsonNode value) {
        try {
            return MAPPER.writeValueAsBytes(value).length;
        } catch (java.io.IOException error) {
            throw new IllegalArgumentException("Invalid JSON");
        }
    }

    static ArrayNode usage(ArrayNode values) {
        require(values != null && bytes(values) <= 256 * 1024);
        ArrayNode result = MAPPER.createArrayNode();
        for (var item : values) {
            require(item.isObject());
            var target = result.addObject();
            for (String key : List.of("provider", "model")) {
                if (!item.has(key)) continue;
                require(item.get(key).isTextual());
                target.put(key, item.get(key).textValue());
            }
            for (String key :
                    List.of(
                            "inputTokens",
                            "outputTokens",
                            "totalTokens",
                            "reasoningTokens",
                            "cachedInputTokens",
                            "cacheWriteInputTokens")) {
                if (!item.has(key)) continue;
                var count = item.get(key);
                require(
                        count.isIntegralNumber()
                                && count.canConvertToLong()
                                && count.longValue() >= 0
                                && count.longValue() <= 9007199254740991L);
                target.put(key, count.longValue());
            }
        }
        return result;
    }
}
