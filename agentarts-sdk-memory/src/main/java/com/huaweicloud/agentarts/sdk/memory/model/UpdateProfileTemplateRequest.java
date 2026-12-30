package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Objects;

/**
 * Request body for {@code PUT /spaces/{space_id}/profile-templates/{template_id}}.
 *
 * <p>All fields optional; only the fields present are updated. {@code scopeKeys}
 * and {@code schema} replace the previous values wholesale. The template must
 * be disabled ({@code enabled=false}) before it can be deleted.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UpdateProfileTemplateRequest {

    @JsonProperty("name") private String name;
    @JsonProperty("scope_keys") private List<String> scopeKeys;
    @JsonProperty("description") private String description;
    @JsonProperty("prompt") private String prompt;
    @JsonProperty("schema") private List<ProfileTemplateSchema> schema;
    @JsonProperty("enabled") private Boolean enabled;

    public UpdateProfileTemplateRequest() {}

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public UpdateProfileTemplateRequest withName(String name) { this.name = name; return this; }

    public List<String> getScopeKeys() { return scopeKeys; }
    public void setScopeKeys(List<String> scopeKeys) { this.scopeKeys = scopeKeys; }
    public UpdateProfileTemplateRequest withScopeKeys(List<String> scopeKeys) {
        this.scopeKeys = scopeKeys;
        return this;
    }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public UpdateProfileTemplateRequest withDescription(String description) {
        this.description = description;
        return this;
    }

    public String getPrompt() { return prompt; }
    public void setPrompt(String prompt) { this.prompt = prompt; }
    public UpdateProfileTemplateRequest withPrompt(String prompt) { this.prompt = prompt; return this; }

    public List<ProfileTemplateSchema> getSchema() { return schema; }
    public void setSchema(List<ProfileTemplateSchema> schema) { this.schema = schema; }
    public UpdateProfileTemplateRequest withSchema(List<ProfileTemplateSchema> schema) {
        this.schema = schema;
        return this;
    }

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }
    public UpdateProfileTemplateRequest withEnabled(Boolean enabled) { this.enabled = enabled; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UpdateProfileTemplateRequest that)) return false;
        return Objects.equals(name, that.name)
                && Objects.equals(scopeKeys, that.scopeKeys)
                && Objects.equals(description, that.description)
                && Objects.equals(prompt, that.prompt)
                && Objects.equals(schema, that.schema)
                && Objects.equals(enabled, that.enabled);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, scopeKeys, description, prompt, schema, enabled);
    }

    @Override
    public String toString() {
        return "UpdateProfileTemplateRequest{"
                + "name='" + name + '\''
                + ", scopeKeys=" + scopeKeys
                + ", prompt=" + (prompt == null ? "null" : "[REDACTED, length=" + prompt.length() + "]")
                + ", schema=" + (schema == null ? "null" : "count=" + schema.size())
                + ", enabled=" + enabled
                + '}';
    }
}
