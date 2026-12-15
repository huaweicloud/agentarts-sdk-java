package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunInvokeConfig;

/**
 * TEMPORARY SUPPLEMENT — create-path {@code invoke_config.url_match_type}.
 *
 * <p>Upstream has not yet released {@code url_match_type} on the generated
 * {@link CoreRunInvokeConfig} (3.1.226 carries only {@code port}, {@code protocol} and
 * {@code file_transfer_config}); the field only exists on the response model
 * {@code CoreRunInvokeConfigResp}. The CLI has always sent it, so dropping it would silently
 * change deployment behaviour. Because this change must go to test (转测) before upstream catches
 * up, the field is supplied here temporarily.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the class extends the generated model, so
 * {@code CreateCoreRuntimeRequestBody.withInvokeConfig(CoreRunInvokeConfig)} accepts it as-is and
 * {@code AgentArtsClient.createCoreRuntime} serializes it with the shared upstream HcClient. The
 * upstream mapper has no {@code USE_STATIC_TYPING}, so Jackson binds the runtime subclass and emits
 * the extra annotated field (asserted by {@code SupplementSerializationTest}).</p>
 *
 * <p>DELETE THIS CLASS and use the generated {@link CoreRunInvokeConfig} once upstream adds
 * {@code url_match_type} to it.</p>
 *
 * <p>The value is kept as a {@code String} on purpose: the CLI forwards the configured
 * {@code invoke_config.url_match_type} verbatim, exactly like the previous implementation did. Upstream
 * documents {@code ACCURATE_MATCH} and {@code PREFIX_MATCH} (see
 * {@code CoreRunInvokeConfigResp.UrlMatchTypeEnum}); validation stays server-side.</p>
 */
public class CoreRunInvokeConfigEx extends CoreRunInvokeConfig {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "url_match_type")
    private String urlMatchType;

    public CoreRunInvokeConfigEx withUrlMatchType(String urlMatchType) {
        this.urlMatchType = urlMatchType;
        return this;
    }

    /**
     * Get urlMatchType
     * @return urlMatchType
     */
    public String getUrlMatchType() {
        return urlMatchType;
    }

    public void setUrlMatchType(String urlMatchType) {
        this.urlMatchType = urlMatchType;
    }
}