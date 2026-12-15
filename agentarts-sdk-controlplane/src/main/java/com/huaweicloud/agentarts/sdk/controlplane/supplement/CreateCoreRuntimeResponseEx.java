package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeResponse;

/**
 * TEMPORARY SUPPLEMENT — {@code CreateCoreRuntime} response with the U6-fixed
 * {@code workload_identity_urn} type.
 *
 * <p>Upstream has not fixed this yet: the generated {@link CreateCoreRuntimeResponse} declares
 * {@code workload_identity_urn} as {@code java.util.UUID} while the service returns a URN string, so
 * {@code agentarts deploy} creates the runtime successfully server-side and then fails deserializing
 * the response (see {@link CoreRunAgentRuntimeEx}). Because this change must go to test (转测) before
 * upstream catches up, the response is supplied here temporarily.</p>
 *
 * <p>The generated response carries its 12 fields <em>directly</em> — there is no {@code body}
 * wrapper — so this class adds no fields of its own: it extends {@link CoreRunAgentRuntimeEx}, which
 * mirrors that exact flat shape with the URN as a {@code String}. It exists only to give
 * {@link CreateCoreRuntimeMeta#createCoreRuntime} its own response type, exactly as
 * {@link ListCoreRuntimesResponseEx} does for the list path.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: a response subclass would never be
 * instantiated because {@code AgentArtsMeta} pins the response type, so this model is bound to
 * {@link CreateCoreRuntimeMeta#createCoreRuntime} and invoked with
 * {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, reqDef)} — the same HcClient and
 * connection pool the generated client uses, no second client.</p>
 *
 * <p>DELETE THIS CLASS (and {@link CoreRunAgentRuntimeEx} / {@link CreateCoreRuntimeMeta}) and call
 * the generated {@code AgentArtsClient.createCoreRuntime} once upstream types
 * {@code workload_identity_urn} as a string.</p>
 */
public class CreateCoreRuntimeResponseEx extends CoreRunAgentRuntimeEx {
}
