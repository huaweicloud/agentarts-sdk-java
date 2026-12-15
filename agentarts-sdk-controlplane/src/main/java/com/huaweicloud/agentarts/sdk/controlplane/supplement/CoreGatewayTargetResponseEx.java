package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.core.SdkResponse;

import java.util.Map;

/**
 * TEMPORARY SUPPLEMENT — gateway target responses carried as maps.
 *
 * <p>The generated target responses bind {@code target.target_configuration} to a typed tree that
 * only declares the contract fields; arbitrary keys supplied by the user are silently dropped when
 * the response is printed. The legacy CLI echoed the service JSON, so this response keeps the whole
 * {@code target} object as a map (Jackson preserves the wire key order) and is bound to custom
 * request definitions in {@link GatewayTargetMetas}.</p>
 *
 * <p>DELETE THIS CLASS (and {@link GatewayTargetMetas}) once the generated models can retain
 * arbitrary target configuration keys, then call the generated target methods directly.</p>
 */
public class CoreGatewayTargetResponseEx extends SdkResponse {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "target")
    private Map<String, Object> target;

    public CoreGatewayTargetResponseEx withTarget(Map<String, Object> target) {
        this.target = target;
        return this;
    }

    public Map<String, Object> getTarget() {
        return target;
    }

    public void setTarget(Map<String, Object> target) {
        this.target = target;
    }
}
