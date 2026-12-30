package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** Session information.

 *  <p>{@code apiKey} is a sensitive credential: it is only returned when the
 *  session was created with {@code enable_session_auth=true}. Avoid logging
 *  or printing it.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SessionInfo {
    @JsonProperty("id") private String id;
    @JsonProperty("space_id") private String spaceId;
    @JsonProperty("actor_id") private String actorId;
    @JsonProperty("assistant_id") private String assistantId;
    @JsonProperty("meta") private Map<String, Object> meta;
    @JsonProperty("api_key") private String apiKey;
    @JsonProperty("scope") private Map<String, String> scope;
    @JsonProperty("created_at") private String createdAt;
    @JsonProperty("updated_at") private String updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSpaceId() { return spaceId; }
    public String getActorId() { return actorId; }
    public String getAssistantId() { return assistantId; }
    public Map<String, Object> getMeta() { return meta; }
    /** Session-scoped API key; only non-null when session auth was enabled. */
    public String getApiKey() { return apiKey; }
    public Map<String, String> getScope() { return scope; }
    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }
}
