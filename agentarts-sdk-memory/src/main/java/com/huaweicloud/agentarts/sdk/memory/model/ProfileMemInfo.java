package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Profile memory record returned by the profile-mem APIs. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileMemInfo {
    @JsonProperty("profile_id") private String profileId;
    @JsonProperty("space_id") private String spaceId;
    @JsonProperty("template_id") private String templateId;
    @JsonProperty("scope") private String scope;
    @JsonProperty("schema") private List<ProfileMemSchema> schema;
    @JsonProperty("created_at") private String createdAt;

    public String getProfileId() { return profileId; }
    public String getSpaceId() { return spaceId; }
    public String getTemplateId() { return templateId; }

    /** Locator string: {@code "dimension:value"} pairs joined with {@code ;}. */
    public String getScope() { return scope; }

    /** Attribute definitions plus current values, 1-200 items. */
    public List<ProfileMemSchema> getSchema() { return schema; }

    /** ISO 8601 creation time in UTC. */
    public String getCreatedAt() { return createdAt; }
}
