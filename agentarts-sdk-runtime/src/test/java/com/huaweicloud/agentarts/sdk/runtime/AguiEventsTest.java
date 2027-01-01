package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

import java.util.*;

class AguiEventsTest {
    private final List<String> events = new ArrayList<>();
    private final AguiEvents session =
            new AguiEvents(input(), e -> events.add(e.get("type").asText()));

    private static ObjectNode input() {
        ObjectNode node = MAPPER.createObjectNode();
        node.putArray("messages");
        return node;
    }

    private ObjectNode event(String type) {
        return MAPPER.createObjectNode().put("type", type);
    }

    @Test
    void expandsAndClosesChunksInOrder() {
        session.emit(event("TEXT_MESSAGE_CHUNK").put("messageId", "m").put("delta", "hel"));
        session.emit(event("TEXT_MESSAGE_CHUNK").put("delta", "lo"));
        session.emit(
                event("TOOL_CALL_CHUNK")
                        .put("toolCallId", "call")
                        .put("toolCallName", "lookup")
                        .put("delta", "{}"));
        session.emit(
                event("TOOL_CALL_RESULT")
                        .put("messageId", "t")
                        .put("toolCallId", "call")
                        .put("content", "ok"));
        session.finish();
        assertEquals(
                List.of(
                        "TEXT_MESSAGE_START",
                        "TEXT_MESSAGE_CONTENT",
                        "TEXT_MESSAGE_CONTENT",
                        "TEXT_MESSAGE_END",
                        "TOOL_CALL_START",
                        "TOOL_CALL_ARGS",
                        "TOOL_CALL_END",
                        "TOOL_CALL_RESULT"),
                events);
        assertEquals("hello", session.messages.at("/0/content").asText());
        assertEquals("call", session.messages.at("/1/id").asText());
        assertEquals("{}", session.messages.at("/1/toolCalls/0/function/arguments").asText());
        assertEquals("tool", session.messages.at("/2/role").asText());
    }

    @Test
    void reducesActivityReasoningAndSubagentText() {
        session.emit(
                event("REASONING_MESSAGE_CHUNK").put("messageId", "reason").put("delta", "why"));
        ObjectNode activity =
                event("ACTIVITY_SNAPSHOT").put("activityType", "progress").put("messageId", "a");
        activity.putObject("content").put("done", 0);
        session.emit(activity);
        var delta = event("ACTIVITY_DELTA").put("activityType", "progress").put("messageId", "a");
        delta.putArray("patch")
                .addObject()
                .put("op", "replace")
                .put("path", "/done")
                .put("value", 1);
        session.emit(delta);
        session.emit(event("SUBAGENT_STARTED").put("subagentRunId", "child").put("name", "worker"));
        session.emit(
                event("TEXT_MESSAGE_CHUNK")
                        .put("messageId", "m")
                        .put("subagentRunId", "child")
                        .put("delta", "hi"));
        session.emit(event("SUBAGENT_FINISHED").put("subagentRunId", "child"));
        session.finish();
        assertEquals("reasoning", session.messages.at("/0/role").asText());
        assertEquals(1, session.messages.at("/1/content/done").asInt());
        assertEquals("child", session.messages.at("/2/subagentRunId").asText());
    }

    @Test
    void malformedSequencesCannotBeCommitted() {
        assertThrows(
                IllegalArgumentException.class,
                () -> session.emit(event("STEP_FINISHED").put("stepName", "no")));
        assertThrows(IllegalArgumentException.class, session::finish);
        assertTrue(events.isEmpty());
    }
}
