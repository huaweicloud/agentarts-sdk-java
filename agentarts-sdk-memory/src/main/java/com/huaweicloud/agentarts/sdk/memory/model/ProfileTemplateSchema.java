package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Objects;

/**
 * A profile template attribute definition, used by both
 * {@code POST /spaces/{space_id}/profile-templates} and
 * {@code PUT /spaces/{space_id}/profile-templates/{template_id}}.
 *
 * <p>Required: {@code name} (1-64 chars) and {@code type}
 * (text, number, date, boolean, enum or array). Optional: {@code description}
 * (1-256 chars), {@code updatable}, {@code options} (enum values, 1-50
 * non-repeating, only when type is enum).</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ProfileTemplateSchema {

    @JsonProperty("name") private String name;
    @JsonProperty("type") private String type;
    @JsonProperty("description") private String description;
    @JsonProperty("updatable") private Boolean updatable;
    @JsonProperty("options") private List<String> options;

    public ProfileTemplateSchema() {}

    public ProfileTemplateSchema(String name, String type) {
        this.name = name;
        this.type = type;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public ProfileTemplateSchema withName(String name) { this.name = name; return this; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public ProfileTemplateSchema withType(String type) { this.type = type; return this; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public ProfileTemplateSchema withDescription(String description) { this.description = description; return this; }

    public Boolean getUpdatable() { return updatable; }
    public void setUpdatable(Boolean updatable) { this.updatable = updatable; }
    public ProfileTemplateSchema withUpdatable(Boolean updatable) { this.updatable = updatable; return this; }

    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options; }
    public ProfileTemplateSchema withOptions(List<String> options) { this.options = options; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ProfileTemplateSchema that)) return false;
        return Objects.equals(name, that.name)
                && Objects.equals(type, that.type)
                && Objects.equals(description, that.description)
                && Objects.equals(updatable, that.updatable)
                && Objects.equals(options, that.options);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, type, description, updatable, options);
    }

    @Override
    public String toString() {
        return "ProfileTemplateSchema{name='" + name + "', type='" + type + "'}";
    }
}
