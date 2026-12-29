package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A profile attribute as returned by the profile-mem APIs: the template
 * attribute definition plus the current {@code value}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileMemSchema {
    @JsonProperty("name") private String name;
    @JsonProperty("type") private String type;
    @JsonProperty("description") private String description;
    @JsonProperty("updatable") private Boolean updatable;
    @JsonProperty("options") private List<String> options;
    @JsonProperty("value") private String value;

    /** Attribute name, 1-64 chars. */
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    /** Attribute type: text, number, date, boolean, enum or array. */
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    /** Attribute description from the template; null when the template omits it. */
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    /** Whether AI extraction may write this attribute automatically. */
    public Boolean getUpdatable() { return updatable; }
    public void setUpdatable(Boolean updatable) { this.updatable = updatable; }

    /** Enum values, only present when type is enum; null otherwise. */
    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options; }

    /** Current value serialized as a string, 0-1024 chars. */
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
}
