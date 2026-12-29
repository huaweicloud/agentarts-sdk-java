package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import java.util.Objects;

/** Request body for creating a memory session. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateMemorySessionRequest {

    @JsonProperty("id") private String id;
    @JsonProperty("actor_id") private String actorId;
    @JsonProperty("assistant_id") private String assistantId;
    @JsonProperty("enable_session_auth") private Boolean enableSessionAuth;
    @JsonProperty("meta") private Map<String, Object> meta;
    @JsonProperty("scope") private Map<String, String> scope;

    public CreateMemorySessionRequest() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public CreateMemorySessionRequest withId(String id) { this.id = id; return this; }

    public String getActorId() { return actorId; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public CreateMemorySessionRequest withActorId(String actorId) { this.actorId = actorId; return this; }

    public String getAssistantId() { return assistantId; }
    public void setAssistantId(String assistantId) { this.assistantId = assistantId; }
    public CreateMemorySessionRequest withAssistantId(String assistantId) { this.assistantId = assistantId; return this; }

    /** Whether to enable session-level permission isolation (response then carries api_key). */
    public Boolean getEnableSessionAuth() { return enableSessionAuth; }
    public void setEnableSessionAuth(Boolean enableSessionAuth) { this.enableSessionAuth = enableSessionAuth; }
    public CreateMemorySessionRequest withEnableSessionAuth(Boolean enableSessionAuth) {
        this.enableSessionAuth = enableSessionAuth;
        return this;
    }

    public Map<String, Object> getMeta() { return meta; }
    public void setMeta(Map<String, Object> meta) { this.meta = meta; }
    public CreateMemorySessionRequest withMeta(Map<String, Object> meta) { this.meta = meta; return this; }

    public Map<String, String> getScope() { return scope; }
    public void setScope(Map<String, String> scope) { this.scope = scope; }
    public CreateMemorySessionRequest withScope(Map<String, String> scope) { this.scope = scope; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CreateMemorySessionRequest that)) return false;
        return Objects.equals(id, that.id)
                && Objects.equals(actorId, that.actorId)
                && Objects.equals(assistantId, that.assistantId)
                && Objects.equals(enableSessionAuth, that.enableSessionAuth)
                && Objects.equals(meta, that.meta)
                && Objects.equals(scope, that.scope);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, actorId, assistantId, enableSessionAuth, meta, scope);
    }

    @Override
    public String toString() {
        return "CreateMemorySessionRequest{"
                + "id='" + id + '\''
                + ", actorId='" + actorId + '\''
                + ", assistantId='" + assistantId + '\''
                + '}';
    }
}
