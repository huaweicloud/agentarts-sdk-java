package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Filter for {@code GET /spaces/{space_id}/sessions}.
 *
 * <p>{@code sessionIds} joins into the comma-separated multi-value
 * {@code session_id} query parameter (at most 100 IDs server-side).</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SessionListFilter {
    private String actorId;
    private java.util.List<String> sessionIds;

    public String getActorId() { return actorId; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public SessionListFilter withActorId(String actorId) { this.actorId = actorId; return this; }

    public java.util.List<String> getSessionIds() { return sessionIds; }
    public void setSessionIds(java.util.List<String> sessionIds) { this.sessionIds = sessionIds; }
    public SessionListFilter withSessionIds(java.util.List<String> sessionIds) {
        this.sessionIds = sessionIds;
        return this;
    }

    /** Non-null query entries; {@code session_id} is comma-joined. */
    public Map<String, Object> toDict() {
        Map<String, Object> m = new HashMap<>();
        if (actorId != null) m.put("actor_id", actorId);
        if (sessionIds != null && !sessionIds.isEmpty()) {
            m.put("session_id", String.join(",", sessionIds));
        }
        return m;
    }
}
