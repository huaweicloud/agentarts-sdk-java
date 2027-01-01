package com.huaweicloud.agentarts.sdk.core.util;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

class AguiWireTest {
    ObjectNode base() {
        var body = JsonUtils.MAPPER.createObjectNode().put("threadId", "t").put("runId", "r");
        body.putObject("state");
        body.putObject("forwardedProps");
        body.putArray("context");
        body.putArray("messages");
        return body;
    }

    @Test
    void minimalAndNestedNormalization() {
        var body = base().put("future", 1);
        body.putObject("forwardedProps").put("open", true);
        var content =
                body.withArray("messages")
                        .addObject()
                        .put("role", "user")
                        .put("id", "x")
                        .put("extra", true)
                        .putArray("content");
        content.addObject().put("type", "text").put("text", "ok").put("extra", true);
        body.put("protocolVersion", "future");
        ProtocolWire.agui(body);
        assertTrue(!body.has("tools") && body.has("context") && !body.has("future"));
        assertTrue(body.at("/forwardedProps/open").asBoolean());
        assertEquals(1, body.at("/messages/0/content").size());
        assertTrue(body.at("/messages/0/content/0/extra").isMissingNode());
    }

    @Test
    void invalidContentAndIdentifiers() {
        var b = base();
        b.putArray("tools");
        b.putArray("context");
        b.withArray("messages").addObject().put("role", "user").put("id", "x").put("content", 42);
        assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(b));
        b.putArray("messages");
        b.put("threadId", "t\n");
        assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(b));
    }

    @Test
    void managedInput() {
        var body = base().put("tools", "opaque").put("runId", "x".repeat(128));
        body.withArray("messages")
                .addObject()
                .put("role", "user")
                .put("id", "q")
                .put("content", "hi");
        ProtocolWire.agui(body);
        assertEquals("opaque", body.path("tools").textValue());
        for (String field :
                java.util.List.of(
                        "state", "context", "messages", "forwardedProps", "threadId", "runId")) {
            var invalid = body.deepCopy();
            invalid.remove(field);
            assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(invalid), field);
        }
        for (String field : java.util.List.of("runId", "parentRunId", "threadId")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> ProtocolWire.agui(body.deepCopy().put(field, "a".repeat(129))));
        }
        var answer = body.deepCopy();
        answer.putArray("resume")
                .addObject()
                .put("status", "resolved")
                .put("interruptId", "a".repeat(129));
        assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(answer));
        ((ObjectNode) body.at("/messages/0")).put("role", "assistant");
        assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(body));
    }

    @Test
    void managedMediaAndUnknownVariants() {
        var body = base();
        var parts =
                body.withArray("messages")
                        .addObject()
                        .put("role", "user")
                        .put("id", "1")
                        .putArray("content");
        var source =
                parts.addObject()
                        .put("type", "image")
                        .putObject("source")
                        .put("type", "data")
                        .put("value", "opaque");
        ProtocolWire.agui(body.deepCopy());
        source.put("type", "file");
        assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(body.deepCopy()));
        source.put("type", "url");
        ProtocolWire.agui(body.deepCopy());
        parts.addObject().put("type", "unknown");
        assertThrows(IllegalArgumentException.class, () -> ProtocolWire.agui(body));
    }

    @Test
    void eventFields() {
        for (String kind :
                java.util.List.of(
                        "UNKNOWN", "REASONING_START", "ACTIVITY_DELTA", "SUBAGENT_STARTED"))
            assertThrows(
                    IllegalArgumentException.class,
                    () -> ProtocolWire.event(base().put("type", kind)));
    }
}
