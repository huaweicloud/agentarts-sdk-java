package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Objects;

/**
 * Request body for {@code PUT /spaces/{space_id}/profiles/{profile_id}}.
 *
 * <p>{@code schema} is required: 1-200 {@link ProfileMemValue} items, each with
 * {@code name} and {@code value}; names must be unique and defined in the
 * template.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UpdateProfileMemRequest {

    @JsonProperty("schema") private List<ProfileMemValue> schema;

    public UpdateProfileMemRequest() {}

    public List<ProfileMemValue> getSchema() { return schema; }
    public void setSchema(List<ProfileMemValue> schema) { this.schema = schema; }
    public UpdateProfileMemRequest withSchema(List<ProfileMemValue> schema) { this.schema = schema; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UpdateProfileMemRequest that)) return false;
        return Objects.equals(schema, that.schema);
    }

    @Override
    public int hashCode() {
        return Objects.hash(schema);
    }

    @Override
    public String toString() {
        return "UpdateProfileMemRequest{"
                + "schema=" + (schema == null ? "null" : "count=" + schema.size())
                + '}';
    }
}
