package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import java.util.Objects;

/**
 * Request body for {@code POST /spaces/{space_id}/memories}.
 *
 * <p>Required server-side: {@code content} (1-16000 chars), {@code strategy_type},
 * {@code strategy_id}. Optional: {@code actor_id}, {@code assistant_id},
 * {@code session_id}, {@code meta}, {@code scope}.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateMemoryRequest {

    @JsonProperty("content") private String content;
    @JsonProperty("strategy_type") private String strategyType;
    @JsonProperty("strategy_id") private String strategyId;
    @JsonProperty("actor_id") private String actorId;
    @JsonProperty("assistant_id") private String assistantId;
    @JsonProperty("session_id") private String sessionId;
    @JsonProperty("meta") private Object meta;
    @JsonProperty("scope") private Map<String, String> scope;

    public CreateMemoryRequest() {}

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public CreateMemoryRequest withContent(String content) { this.content = content; return this; }

    public String getStrategyType() { return strategyType; }
    public void setStrategyType(String strategyType) { this.strategyType = strategyType; }
    public CreateMemoryRequest withStrategyType(String strategyType) { this.strategyType = strategyType; return this; }

    public String getStrategyId() { return strategyId; }
    public void setStrategyId(String strategyId) { this.strategyId = strategyId; }
    public CreateMemoryRequest withStrategyId(String strategyId) { this.strategyId = strategyId; return this; }

    public String getActorId() { return actorId; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public CreateMemoryRequest withActorId(String actorId) { this.actorId = actorId; return this; }

    public String getAssistantId() { return assistantId; }
    public void setAssistantId(String assistantId) { this.assistantId = assistantId; }
    public CreateMemoryRequest withAssistantId(String assistantId) { this.assistantId = assistantId; return this; }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public CreateMemoryRequest withSessionId(String sessionId) { this.sessionId = sessionId; return this; }

    public Object getMeta() { return meta; }
    public void setMeta(Object meta) { this.meta = meta; }
    public CreateMemoryRequest withMeta(Object meta) { this.meta = meta; return this; }

    public Map<String, String> getScope() { return scope; }
    public void setScope(Map<String, String> scope) { this.scope = scope; }
    public CreateMemoryRequest withScope(Map<String, String> scope) { this.scope = scope; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CreateMemoryRequest that)) return false;
        return Objects.equals(content, that.content)
                && Objects.equals(strategyType, that.strategyType)
                && Objects.equals(strategyId, that.strategyId)
                && Objects.equals(actorId, that.actorId)
                && Objects.equals(assistantId, that.assistantId)
                && Objects.equals(sessionId, that.sessionId)
                && Objects.equals(meta, that.meta)
                && Objects.equals(scope, that.scope);
    }

    @Override
    public int hashCode() {
        return Objects.hash(content, strategyType, strategyId, actorId, assistantId, sessionId, meta, scope);
    }

    @Override
    public String toString() {
        return "CreateMemoryRequest{"
                + "content=" + (content == null ? "null" : "[REDACTED, length=" + content.length() + "]")
                + ", strategyType='" + strategyType + '\''
                + ", strategyId='" + strategyId + '\''
                + ", actorId='" + actorId + '\''
                + ", assistantId='" + assistantId + '\''
                + ", sessionId='" + sessionId + '\''
                + ", scope=" + scope
                + '}';
    }
}
