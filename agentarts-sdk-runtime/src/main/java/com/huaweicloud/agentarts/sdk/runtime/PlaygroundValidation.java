package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.ProtocolWire.require;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/** Server-side constraints applied before acquiring capacity or invoking the adapter. */
final class PlaygroundValidation {
    private PlaygroundValidation() {}

    private static String text(JsonNode node, int min, int max) {
        require(node.isTextual());
        String value = node.textValue();
        require(value.length() >= min && value.length() <= max);
        return value;
    }

    private static JsonNode entries(JsonNode parent, String field, int max) {
        JsonNode list = parent.path(field);
        require(list.isMissingNode() || (list.isArray() && list.size() <= max));
        return list;
    }

    private static void provider(JsonNode model) {
        if (model.has("credential_provider_name"))
            require(text(model.path("credential_provider_name"), 1, 128).matches("[A-Za-z0-9_-]+"));
    }

    private static void https(JsonNode url, int max) {
        require(text(url, 8, max).matches("https://.[\\s\\S]*"));
    }

    private static void endpoint(JsonNode tool) {
        https(tool.path("endpoint"), 2048);
        provider(tool);
    }

    static void validate(JsonNode input) {
        validate(input, new RuntimeProtocols.PlaygroundLimits());
    }

    static void validate(JsonNode input, RuntimeProtocols.PlaygroundLimits limits) {
        text(input.path("query"), 1, 1048576);
        if (input.has("system_prompt")) text(input.get("system_prompt"), 0, 32768);
        for (var name : entries(input, "allowed_tools", limits.maxAllowedTools()))
            text(name, 1, 128);
        for (String field : List.of("skills", "plugins")) {
            boolean plugin = field.equals("plugins");
            for (var item :
                    entries(input, field, plugin ? limits.maxPlugins() : limits.maxSkills())) {
                var archive = plugin ? item : item.path("obs");
                text(archive.path("name"), 1, 128);
                https(archive.path("obs_url"), 16383);
                if (archive.has("description")) text(archive.get("description"), 0, 4096);
                if (plugin)
                    for (String key : List.of("id", "type"))
                        if (item.has(key)) text(item.get(key), 1, 128);
            }
        }
        if (input.has("model_config")) {
            var model = input.get("model_config");
            text(model.path("name"), 1, 128);
            text(model.path("base_url"), 8, 2048);
            provider(model);
            require(!model.has("use_model_proxy") || model.get("use_model_proxy").isBoolean());
            if (model.has("credential_provider_type"))
                require(
                        model.path("use_model_proxy").asBoolean()
                                && "api_key"
                                        .equals(model.get("credential_provider_type").textValue()));
        }
        var tools = input.path("tools");
        require(tools.isMissingNode() || tools.isObject());
        for (String field : List.of("browser", "code_interpreter")) {
            if (!tools.has(field)) continue;
            var tool = tools.get(field);
            endpoint(tool);
            require(text(tool.path("name"), 1, 64).matches("[A-Za-z0-9_-]+"));
        }
        for (var server : entries(tools, "mcp_config", limits.maxMcpServers())) {
            endpoint(server);
            require(
                    text(server.path("id"), 36, 36)
                            .matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"));
            require(text(server.path("name"), 2, 40).matches("[a-z][a-z0-9-]{0,38}[a-z0-9]"));
            Map.of(
                            "auth_type",
                            "api_key",
                            "auth_location",
                            "header",
                            "auth_param_name",
                            "Authorization",
                            "protocol_type",
                            "mcp")
                    .forEach(
                            (key, value) ->
                                    require(
                                            !server.has(key)
                                                    || value.equals(server.get(key).textValue())));
            require(
                    !server.has("protocol_configuration")
                            || server.get("protocol_configuration").isObject());
        }
    }
}
