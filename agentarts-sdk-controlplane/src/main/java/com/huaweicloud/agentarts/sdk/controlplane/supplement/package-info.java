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
 * generated SDK (huaweicloud-sdk-agentarts 3.1.227) through
 * {@link com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient}. A handful of request
 * fields the CLI already sends are still missing from the generated models, and the generated
 * models serialize some placeholder blocks exactly in the form the service rejects. Upstream has
 * <em>not</em> fixed those gaps yet, and this change has to go to test (转测) now. So the gaps are
 * supplied here temporarily instead of forking the generated client or falling back to the
 * hand-written {@code RuntimeClient}.</p>
 *
 * <p><b>Everything here still goes through {@code ControlPlaneClient}.</b> Every remaining
 * supplement is a subclass of a generated <em>request</em> model, so the stock generated client
 * methods accept them unchanged (their parameters are the parent type) and they share the single
 * upstream connection pool. Where a field is missing the subclass carries an extra
 * {@code @JsonProperty}; where the wire format itself must differ (placeholder blocks the service
 * rejects, arbitrary configuration maps) the subclass carries a {@code @JsonSerialize} serializer.
 * The upstream mapper has no {@code USE_STATIC_TYPING}, so it honours both on the runtime type.
 * There are no response supplements: every operation reads and prints the generated response as it
 * comes (up to 3.1.226 the runtime list/create/update/show responses needed standalone mirrors
 * because upstream declared {@code workload_identity_urn} as {@code UUID}; 3.1.227 types it as a
 * {@code String}, and since 3.1.227 the space show/create/update responses carry the flat space
 * fields themselves, so those mirrors and the raw/catch-all gateway, gateway-target and runtime
 * endpoint responses were removed in favour of the generated models).</p>
 *
 * <p><b>Delete this package once upstream catches up.</b> As soon as the generated models carry the
 * fields, remove the supplement classes and use the generated classes directly; no CLI behaviour
 * should change. Each class lists the exact gap it fills.</p>
 *
 * <p><b>Supplements that remain</b> (all request-side):</p>
 * <ul>
 *   <li>{@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunInvokeConfigEx} — adds
 *       {@code invoke_config.url_match_type} to the create-runtime request.</li>
 *   <li>{@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunIdentityCreateReqBodyEx}
 *       — drops the unconfigured {@code custom_jwt} / {@code key_auth} placeholder blocks from
 *       {@code identity_configuration}.</li>
 *   <li>{@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunOutboundNetworkEx} —
 *       drops an unconfigured {@code vpc_config} from {@code network_config}.</li>
 *   <li>{@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreGatewayTargetConfigurationEx}
 *       and
 *       {@link com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreGatewayCredentialProviderConfigurationEx}
 *       — carry the arbitrary target/credential configuration maps the CLI posts verbatim, because
 *       the generated configuration models are typed trees that drop unknown user keys.</li>
 * </ul>
 *
 * <p><b>Gateway / memory CLI groups.</b> The {@code gateway} and {@code memory} subcommands call the
 * generated {@code AgentArtsClient} invokers directly (wrapped by
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}) for every operation, and runtime
 * access-endpoint discovery reads the top-level {@code access_endpoint} of the generated
 * {@code ShowCoreRuntimeResponse} the same way. The JSON these commands print therefore follows
 * the generated models: keys the model does not declare are dropped (unknown gateway keys, unknown
 * keys inside a user-supplied {@code target_configuration}), explicit wire nulls are omitted and
 * key order is the model's declaration order. The space show/create/update responses are converted
 * into the legacy {@code SpaceInfo} rendering DTO, so those differences only concern the typed
 * sub-objects. These differences are accepted and not compensated. Memory
 * data-plane operations (API-Key auth) are untouched.</p>
 *
 * <p>Out of scope by request: browser APIs and {@code root_ca_certificates}.</p>
 */
package com.huaweicloud.agentarts.sdk.controlplane.supplement;
