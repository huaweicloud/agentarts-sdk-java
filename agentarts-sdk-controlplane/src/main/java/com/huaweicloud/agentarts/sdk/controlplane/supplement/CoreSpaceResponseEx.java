package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.core.SdkResponse;

/**
 * TEMPORARY SUPPLEMENT — space show/create/update response carrying the flat payload under
 * {@code body}, matching the generated {@code ShowCoreSpaceResponse}/{@code CreateCoreSpaceResponse}/
 * {@code UpdateCoreSpaceResponse} accessor shape ({@code getBody()}).
 *
 * <p>Upstream gap: {@code AgentArtsMeta} declares no {@code body} response field for the space
 * operations. Since 3.1.227 the generated responses bind the flat wire themselves, but only into
 * typed sub-models that drop the explicit wire nulls the CLI renders.
 * {@link CoreSpaceBodyMeta} declares the {@code body} response field, which makes
 * {@code HcClient} bind the whole flat payload into {@link CoreSpaceEx} and write it here — the same
 * whole-body mechanism upstream uses for e.g. {@code ListOpsDatasetSchemas}. The CLI then reads
 * {@code getBody()} exactly as it would from the generated response.</p>
 *
 * <p>DELETE THIS CLASS once the generated space responses carry the free-form sub-objects
 * losslessly; then the generated responses can be used directly.</p>
 */
public class CoreSpaceResponseEx extends SdkResponse {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "body")
    private CoreSpaceEx body;

    public CoreSpaceResponseEx withBody(CoreSpaceEx body) {
        this.body = body;
        return this;
    }

    public CoreSpaceEx getBody() {
        return body;
    }

    public void setBody(CoreSpaceEx body) {
        this.body = body;
    }
}