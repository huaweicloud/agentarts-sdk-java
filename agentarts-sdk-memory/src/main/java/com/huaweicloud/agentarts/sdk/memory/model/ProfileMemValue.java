package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Objects;

/**
 * A single profile attribute value written via
 * {@code POST /spaces/{space_id}/profiles} or
 * {@code PUT /spaces/{space_id}/profiles/{profile_id}}.
 *
 * <p>Both {@code name} and {@code value} are required; {@code name} must match
 * an attribute defined in the profile template, and {@code value} is the
 * attribute serialized as a string per the template type.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ProfileMemValue {

    @JsonProperty("name") private String name;
    @JsonProperty("value") private String value;

    public ProfileMemValue() {}

    public ProfileMemValue(String name, String value) {
        this.name = name;
        this.value = value;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public ProfileMemValue withName(String name) { this.name = name; return this; }

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
    public ProfileMemValue withValue(String value) { this.value = value; return this; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ProfileMemValue that)) return false;
        return Objects.equals(name, that.name) && Objects.equals(value, that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, value);
    }

    @Override
    public String toString() {
        return "ProfileMemValue{name='" + name + "', value=[REDACTED]}";
    }
}
