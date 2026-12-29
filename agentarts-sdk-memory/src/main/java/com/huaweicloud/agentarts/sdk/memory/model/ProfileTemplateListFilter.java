package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Filter for {@code GET /spaces/{space_id}/profile-templates}.
 *
 * <p>{@code scopeKeys} joins into the comma-separated {@code scope_keys} query
 * parameter; a template matches only when all dimensions hit. Server-side
 * {@code limit} range is 1-20 (default 20).</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileTemplateListFilter {
    private String templateId;
    private List<String> scopeKeys;

    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }
    public ProfileTemplateListFilter withTemplateId(String templateId) { this.templateId = templateId; return this; }

    public List<String> getScopeKeys() { return scopeKeys; }
    public void setScopeKeys(List<String> scopeKeys) { this.scopeKeys = scopeKeys; }
    public ProfileTemplateListFilter withScopeKeys(List<String> scopeKeys) {
        this.scopeKeys = scopeKeys;
        return this;
    }

    /** Non-null query entries; {@code scope_keys} is comma-joined. */
    public Map<String, Object> toDict() {
        Map<String, Object> m = new HashMap<>();
        if (templateId != null) m.put("template_id", templateId);
        if (scopeKeys != null && !scopeKeys.isEmpty()) {
            m.put("scope_keys", String.join(",", scopeKeys));
        }
        return m;
    }
}
