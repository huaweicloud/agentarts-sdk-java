package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Objects;

/**
 * Request body for {@code PUT /spaces/{space_id}/memories/{memory_id}}.
 *
 * <p>All fields optional; at least one must be set. {@code meta} replaces the
 * previous user-defined metadata; {@code content} must be 1-16000 chars.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UpdateMemoryRequest {

    @JsonProperty("content") private String content;
    @JsonProperty("meta") private Object meta;

    public UpdateMemoryRequest() {}

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public UpdateMemoryRequest withContent(String content) { this.content = content; return this; }

    public Object getMeta() { return meta; }
    public void setMeta(Object meta) { this.meta = meta; }
    public UpdateMemoryRequest withMeta(Object meta) { this.meta = meta; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UpdateMemoryRequest that)) return false;
        return Objects.equals(content, that.content) && Objects.equals(meta, that.meta);
    }

    @Override
    public int hashCode() {
        return Objects.hash(content, meta);
    }

    @Override
    public String toString() {
        return "UpdateMemoryRequest{"
                + "content=" + (content == null ? "null" : "[REDACTED, length=" + content.length() + "]")
                + ", meta=" + meta
                + '}';
    }
}
