package com.huaweicloud.agentarts.sdk.controlplane;

import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.core.HcClient;

/**
 * Minimal {@link AgentArtsClient} subclass that exposes the inherited {@code protected} HcClient.
 *
 * <p>The generated client keeps {@code hcClient} protected, so callers cannot reach the raw
 * {@code syncInvokeHttp(request, reqDef)} entry point. That entry point is needed for the temporary
 * response supplements (see
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesMeta}),
 * whose response type is not the one pinned by {@code AgentArtsMeta}.</p>
 *
 * <p>This subclass adds no state and creates no client of its own: it is instantiated by the very
 * same {@code ClientBuilder} call that already builds the sync client, so there is still exactly one
 * HcClient and one connection pool per {@link ControlPlaneClient}.</p>
 */
final class HcClientAwareAgentArtsClient extends AgentArtsClient {

    HcClientAwareAgentArtsClient(HcClient hcClient) {
        super(hcClient);
    }

    /** The shared upstream HcClient backing every generated call on this client. */
    HcClient sharedHcClient() {
        return hcClient;
    }
}