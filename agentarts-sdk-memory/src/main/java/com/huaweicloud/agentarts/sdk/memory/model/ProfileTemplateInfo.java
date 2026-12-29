package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Full profile template detail returned by create/show/update. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileTemplateInfo {
    @JsonProperty("template_id") private String templateId;
    @JsonProperty("space_id") private String spaceId;
    @JsonProperty("name") private String name;
    @JsonProperty("scope_keys") private List<String> scopeKeys;
    @JsonProperty("description") private String description;
    @JsonProperty("prompt") private String prompt;
    @JsonProperty("schema") private List<ProfileTemplateSchema> schema;
    @JsonProperty("enabled") private Boolean enabled;
    @JsonProperty("created_at") private String createdAt;
    @JsonProperty("updated_at") private String updatedAt;

    public String getTemplateId() { return templateId; }
    public String getSpaceId() { return spaceId; }
    public String getName() { return name; }

    /** Locator dimension names, 1-8 items. */
    public List<String> getScopeKeys() { return scopeKeys; }

    public String getDescription() { return description; }

    /** Extraction prompt, the sole guidance used during extraction. */
    public String getPrompt() { return prompt; }

    /** Attribute definitions, 1-200 items. */
    public List<ProfileTemplateSchema> getSchema() { return schema; }

    /** Enabled templates participate in profile extraction. */
    public Boolean getEnabled() { return enabled; }

    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }
}
