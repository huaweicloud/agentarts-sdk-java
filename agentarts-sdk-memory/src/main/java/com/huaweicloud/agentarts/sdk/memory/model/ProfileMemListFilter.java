package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Filter for {@code GET /spaces/{space_id}/profiles}.
 *
 * <p>{@code scope} uses the locator string format
 * {@code "dimension:value;dimension:value"}; matching is exact and
 * key-order-insensitive server-side.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileMemListFilter {
    private String templateId;
    private String scope;
    private Long startTime;
    private Long endTime;

    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }
    public ProfileMemListFilter withTemplateId(String templateId) { this.templateId = templateId; return this; }

    public String getScope() { return scope; }
    public void setScope(String scope) { this.scope = scope; }
    public ProfileMemListFilter withScope(String scope) { this.scope = scope; return this; }

    public Long getStartTime() { return startTime; }
    public void setStartTime(Long startTime) { this.startTime = startTime; }
    public ProfileMemListFilter withStartTime(Long startTime) { this.startTime = startTime; return this; }

    public Long getEndTime() { return endTime; }
    public void setEndTime(Long endTime) { this.endTime = endTime; }
    public ProfileMemListFilter withEndTime(Long endTime) { this.endTime = endTime; return this; }

    /** Non-null query entries. */
    public Map<String, Object> toDict() {
        Map<String, Object> m = new HashMap<>();
        if (templateId != null) m.put("template_id", templateId);
        if (scope != null) m.put("scope", scope);
        if (startTime != null) m.put("start_time", startTime);
        if (endTime != null) m.put("end_time", endTime);
        return m;
    }
}
