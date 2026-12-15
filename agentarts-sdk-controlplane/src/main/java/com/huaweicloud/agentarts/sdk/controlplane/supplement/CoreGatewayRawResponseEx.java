package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.huaweicloud.sdk.core.SdkResponse;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * TEMPORARY SUPPLEMENT — gateway create/show/update responses carried verbatim.
 *
 * <p>Legacy CLI scripts receive the service JSON as-is. The generated response models only
 * declare the contract fields, so unknown keys and the original key order are lost. This response
 * keeps every top-level key in insertion order and is bound to custom request definitions in
 * {@link GatewayMetas}.</p>
 *
 * <p>DELETE THIS CLASS (and {@link GatewayMetas}) once the CLI no longer needs byte-for-byte
 * response output, or once the generated models preserve unknown keys.</p>
 */
public class CoreGatewayRawResponseEx extends SdkResponse {

    private final Map<String, Object> values = new LinkedHashMap<>();

    @JsonAnySetter
    public void put(String name, Object value) {
        values.put(name, value);
    }

    @JsonIgnore
    public Map<String, Object> getValues() {
        return values;
    }
}
