package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Objects;

/**
 * Request body for {@code POST /spaces/{space_id}/profiles}.
 *
 * <p>Required server-side: {@code templateId} (must belong to the space),
 * {@code scope} (locator string {@code "dimension:value"} pairs joined with
 * {@code ;}, 1-8 pairs, key set must equal the template's scope keys) and
 * {@code schema} (1-200 {@link ProfileMemValue} items).</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateProfileMemRequest {

    @JsonProperty("template_id") private String templateId;
    @JsonProperty("scope") private String scope;
    @JsonProperty("schema") private List<ProfileMemValue> schema;

    public CreateProfileMemRequest() {}

    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }
    public CreateProfileMemRequest withTemplateId(String templateId) { this.templateId = templateId; return this; }

    public String getScope() { return scope; }
    public void setScope(String scope) { this.scope = scope; }
    public CreateProfileMemRequest withScope(String scope) { this.scope = scope; return this; }

    public List<ProfileMemValue> getSchema() { return schema; }
    public void setSchema(List<ProfileMemValue> schema) { this.schema = schema; }
    public CreateProfileMemRequest withSchema(List<ProfileMemValue> schema) { this.schema = schema; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CreateProfileMemRequest that)) return false;
        return Objects.equals(templateId, that.templateId)
                && Objects.equals(scope, that.scope)
                && Objects.equals(schema, that.schema);
    }

    @Override
    public int hashCode() {
        return Objects.hash(templateId, scope, schema);
    }

    @Override
    public String toString() {
        return "CreateProfileMemRequest{"
                + "templateId='" + templateId + '\''
                + ", scope='" + scope + '\''
                + ", schema=" + (schema == null ? "null" : "count=" + schema.size())
                + '}';
    }
}
