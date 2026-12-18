package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.core.SdkResponse;

/**
 * TEMPORARY SUPPLEMENT — {@code ShowCoreRuntime} response field
 * {@code version_detail.invoke_config.access_endpoint}.
 *
 * <p>Upstream 3.1.227 declares {@code access_endpoint} on {@code ShowCoreRuntimeResponse} and now
 * types {@code workload_identity_urn} as a {@code String}, so the generated show response
 * deserializes. Its nested {@code version_detail.invoke_config} is still bound to the generated
 * {@code CoreRunInvokeConfigResp}, which does not declare {@code access_endpoint} — the location the
 * service has been observed returning. This minimal model declares {@code access_endpoint} (top
 * level, per the upstream spec) plus the {@code version_detail.invoke_config.access_endpoint} path
 * observed on the wire; every other property is ignored by the upstream mapper
 * ({@code FAIL_ON_UNKNOWN_PROPERTIES=false}).</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: unlike the request side, a response subclass
 * would never be instantiated because {@code AgentArtsMeta} pins the response type. So this model is
 * bound to {@link CoreRuntimeAccessEndpointMeta#showCoreRuntimeAccessEndpoint} and invoked with
 * {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, reqDef)} — the same HcClient and
 * connection pool the generated client uses, no second client.</p>
 *
 * <p>DELETE THIS CLASS (and {@link CoreRuntimeAccessEndpointMeta}) and call the generated
 * {@code AgentArtsClient.showCoreRuntime} once upstream declares {@code access_endpoint} on
 * {@code CoreRunInvokeConfigResp}, or once a live check confirms the service always returns the
 * top-level field.</p>
 */
public class CoreRuntimeAccessEndpointResponse extends SdkResponse {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "version_detail")
    private VersionDetail versionDetail;

    /** Declared by upstream on the show response itself (since 3.1.226). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "access_endpoint")
    private String accessEndpoint;

    public CoreRuntimeAccessEndpointResponse withVersionDetail(VersionDetail versionDetail) {
        this.versionDetail = versionDetail;
        return this;
    }

    /**
     * Get versionDetail
     * @return versionDetail
     */
    public VersionDetail getVersionDetail() {
        return versionDetail;
    }

    public void setVersionDetail(VersionDetail versionDetail) {
        this.versionDetail = versionDetail;
    }

    /**
     * Null-safe walk: prefer the top-level {@code access_endpoint} (the documented upstream field),
     * fall back to {@code version_detail.invoke_config.access_endpoint} observed on the wire.
     */
    @JsonIgnore
    public String accessEndpoint() {
        if (accessEndpoint != null && !accessEndpoint.isEmpty()) {
            return accessEndpoint;
        }
        if (versionDetail == null || versionDetail.getInvokeConfig() == null) {
            return null;
        }
        return versionDetail.getInvokeConfig().getAccessEndpoint();
    }

    /** Minimal stand-in for the generated {@code CoreRunRuntimeVersion}: invoke_config only. */
    public static class VersionDetail {

        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty(value = "invoke_config")
        private InvokeConfig invokeConfig;

        public VersionDetail withInvokeConfig(InvokeConfig invokeConfig) {
            this.invokeConfig = invokeConfig;
            return this;
        }

        /**
         * Get invokeConfig
         * @return invokeConfig
         */
        public InvokeConfig getInvokeConfig() {
            return invokeConfig;
        }

        public void setInvokeConfig(InvokeConfig invokeConfig) {
            this.invokeConfig = invokeConfig;
        }
    }

    /** Minimal stand-in for the generated {@code CoreRunInvokeConfigResp}: access_endpoint only. */
    public static class InvokeConfig {

        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty(value = "access_endpoint")
        private String accessEndpoint;

        public InvokeConfig withAccessEndpoint(String accessEndpoint) {
            this.accessEndpoint = accessEndpoint;
            return this;
        }

        /**
         * Get accessEndpoint
         * @return accessEndpoint
         */
        public String getAccessEndpoint() {
            return accessEndpoint;
        }

        public void setAccessEndpoint(String accessEndpoint) {
            this.accessEndpoint = accessEndpoint;
        }
    }
}