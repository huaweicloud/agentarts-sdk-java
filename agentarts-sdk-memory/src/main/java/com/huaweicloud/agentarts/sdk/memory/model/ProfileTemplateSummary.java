package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Profile template summary returned by
 * {@code GET /spaces/{space_id}/profile-templates}: no {@code prompt} or
 * {@code schema}; use show for the full detail.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileTemplateSummary {
    @JsonProperty("template_id") private String templateId;
    @JsonProperty("space_id") private String spaceId;
    @JsonProperty("name") private String name;
    @JsonProperty("scope_keys") private List<String> scopeKeys;
    @JsonProperty("description") private String description;
    @JsonProperty("enabled") private Boolean enabled;
    @JsonProperty("created_at") private String createdAt;
    @JsonProperty("updated_at") private String updatedAt;

    public String getTemplateId() { return templateId; }
    public String getSpaceId() { return spaceId; }
    public String getName() { return name; }
    public List<String> getScopeKeys() { return scopeKeys; }
    public String getDescription() { return description; }
    public Boolean getEnabled() { return enabled; }
    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }
}
