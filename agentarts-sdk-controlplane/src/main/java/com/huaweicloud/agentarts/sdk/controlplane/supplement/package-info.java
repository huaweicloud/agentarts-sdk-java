/**
 * INTERNAL package — temporary supplements for fields the upstream generated AgentArts SDK has not
 * released yet.
 *
 * <p><b>Not part of the public API.</b> These classes are implementation details used by the SDK's
 * own operations (CLI, deploy/invoke, memory/gateway commands); callers never construct or
 * reference them. The public entry points remain the generated {@code AgentArtsClient} invokers
 * reached through {@link com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient}. Do not
 * document these classes in user guides.</p>
 *
 * <p><b>Why this package exists.</b> The CLI management-plane migration must reuse the upstream
 * generated SDK (huaweicloud-sdk-agentarts 3.1.226) through
 * {@link com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient}. A handful of request and
 * response fields the CLI already sends/reads are still missing from the generated models. Upstream
 * has <em>not</em> fixed those gaps yet, and this change has to go to test (转测) now. So the missing
 * fields are supplied here temporarily instead of forking the generated client or falling back to
 * the hand-written {@code RuntimeClient}.</p>
 *
 * <p><b>Everything here still goes through {@code ControlPlaneClient}.</b> Request supplements are
 * subclasses of the generated models, so the stock generated client methods accept them unchanged
 * (their parameters are the parent type) and they share the single upstream connection pool; where
 * the wire format itself must differ (placeholder blocks the service rejects), the subclass carries
 * a {@code @JsonSerialize} serializer that the upstream mapper honours on the runtime type.
 * Response supplements are bound to custom {@code HttpRequestDef}s and invoked with the very same
 * {@code HcClient} that {@code ControlPlaneClient} exposes; some of them mirror a generated model
 * standalone because a subclass cannot retype a parent field ({@code workload_identity_urn} is
 * declared {@code UUID} upstream but the service returns a URN string). That U6 gap hits both the
 * list item ({@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunAgentRuntimeBasicEx})
 * and the create/update responses
 * ({@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunAgentRuntimeEx}, carried by
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CreateCoreRuntimeResponseEx} and
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.UpdateCoreRuntimeResponseEx}), whose
 * generated fields sit directly on the response rather than under a {@code body}.</p>
 *
 * <p><b>Delete this package once upstream catches up.</b> As soon as the generated models carry the
 * fields, remove the supplement classes and use the generated classes directly; no CLI behaviour
 * should change. Each class lists the exact field it fills.</p>
 *
 * <p><b>Gateway / memory CLI groups.</b> The {@code gateway} and {@code memory} subcommands call the
 * generated {@code AgentArtsClient} methods directly (wrapped by
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}) wherever the generated response preserves
 * the fields the CLI renders — verified live for {@code ListCoreGateways}, {@code DeleteCoreGateway},
 * {@code CreateCoreGatewayTarget}, {@code ShowCoreGatewayTarget}, {@code UpdateCoreGatewayTarget},
 * {@code DeleteCoreGatewayTarget}, {@code CreateCoreSpaceApiKey} and {@code DeleteCoreSpace}. Gateway
 * target responses preserve the API contract fields, but unknown keys inside a user-supplied
 * {@code target_configuration} are not reproduced in the response (mirroring the typed request tree).
 * The remaining operations have measured functional gaps and use minimal typed supplements instead of the
 * deleted raw-JSON catch-all: gateway show/create/update call the generated invokers directly
 * (key order / empty-string vpc ids are presentation-only and not required to match byte-for-byte);
 * {@code ListCoreGatewayTargets} also uses the generated invoker directly (the undocumented item
 * {@code description} is not in the API contract); the space
 * show/create/update definitions declare no {@code body} response field, so the flat wire never
 * reaches {@code getBody()}
 * ({@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceBodyMeta} +
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceResponseEx} +
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceEx}); {@code ListCoreSpaces}
 * uses the generated invoker directly since 3.1.226 declares {@code message_ttl_hours} on
 * {@code CoreSpaceSummary}. Arbitrary
 * target/credential configuration maps the CLI posts verbatim ride on
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreGatewayTargetConfigurationEx} /
 * {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreGatewayCredentialProviderConfigurationEx}
 * because the generated configuration models are typed trees that drop unknown user keys. Memory
 * data-plane operations (API-Key auth) are untouched.</p>
 *
 * <p>Out of scope by request: browser APIs and {@code root_ca_certificates}.</p>
 */
package com.huaweicloud.agentarts.sdk.controlplane.supplement;