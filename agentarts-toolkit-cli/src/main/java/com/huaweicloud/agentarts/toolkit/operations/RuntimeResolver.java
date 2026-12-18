package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRuntimeAccessEndpointMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRuntimeAccessEndpointResponse;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.SignMode;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfig;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfigList;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import com.huaweicloud.agentarts.sdk.service.runtime.RuntimeClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeRequest;

import java.io.File;
import java.util.Map;
import java.util.UUID;

/** Resolves a production-ready runtime data-plane client from CLI configuration. */
public final class RuntimeResolver {

    private RuntimeResolver() {}

    /**
     * Resolve the authentication mode and data-plane endpoint for an agent.
     * Unknown/non-IAM authentication fails closed unless a bearer token is supplied.
     */
    public static RuntimeClient resolve(String agentName, String regionHint,
                                         boolean verifySsl, String bearerToken) {
        return resolve(agentName, regionHint, verifySsl, bearerToken, null);
    }

    /** Resolve a runtime client, preferring an explicitly supplied data endpoint. */
    public static RuntimeClient resolve(String agentName, String regionHint,
                                         boolean verifySsl, String bearerToken,
                                         String dataEndpointHint) {
        AgentArtsConfigList config = loadConfigIfExists();
        String key = JsonUtils.isNotBlank(agentName) ? agentName : config.getDefaultAgent();
        AgentArtsConfig agentConfig = key != null ? config.getAgent(key) : null;

        String region = resolveRegion(regionHint, agentConfig);
        String agentId = agentConfig != null && agentConfig.getRuntime() != null
                ? agentConfig.getRuntime().getAgentId() : null;
        String authType = resolveAuthType(agentConfig);

        SignMode signMode;
        if (authType != null && "IAM".equalsIgnoreCase(authType)) {
            signMode = SignMode.V11_HMAC_SHA256;
        } else if (JsonUtils.isNotBlank(bearerToken)) {
            signMode = SignMode.SDK_HMAC_SHA256;
        } else {
            throw new IllegalArgumentException(
                    "Bearer token is required for non-IAM or unknown authentication");
        }

        String dataEndpoint = JsonUtils.isNotBlank(dataEndpointHint)
                ? dataEndpointHint : Constants.getRuntimeDataPlaneEndpoint();
        if (!JsonUtils.isNotBlank(dataEndpoint)) {
            dataEndpoint = discoverAccessEndpoint(agentName, key, agentId, region, verifySsl);
        }
        if (!JsonUtils.isNotBlank(dataEndpoint)) {
            throw new IllegalStateException(
                    "No runtime data endpoint configured and access endpoint discovery failed");
        }

        RuntimeClient client = new RuntimeClient(region, verifySsl, signMode);
        client.setDataPlaneEndpoint(dataEndpoint);
        return client;
    }

    /** Resolve an explicit agent name or the configured default without creating a config file. */
    public static String resolveAgentName(String agentName) {
        if (JsonUtils.isNotBlank(agentName)) return agentName;
        return loadConfigIfExists().getDefaultAgent();
    }

    private static AgentArtsConfigList loadConfigIfExists() {
        File file = new File(System.getProperty("user.dir", "."), ".agentarts_config.yaml");
        return file.exists() ? ConfigOperation.loadConfig() : new AgentArtsConfigList();
    }

    private static String resolveRegion(String regionHint, AgentArtsConfig agentConfig) {
        if (JsonUtils.isNotBlank(regionHint)) return regionHint;
        if (agentConfig != null && agentConfig.getBase() != null
                && JsonUtils.isNotBlank(agentConfig.getBase().getRegion())) {
            return agentConfig.getBase().getRegion();
        }
        return Constants.getRegion();
    }

    private static String resolveAuthType(AgentArtsConfig agentConfig) {
        if (agentConfig == null || agentConfig.getRuntime() == null) return null;
        Map<String, Object> identity = agentConfig.getRuntime().getIdentityConfiguration();
        if (identity == null) return null;
        Object value = identity.get("authorizer_type");
        return value != null ? String.valueOf(value) : null;
    }

    /**
     * Discover the runtime's data-plane {@code access_endpoint} through the raw control plane.
     *
     * <p>Lookup order and null/blank behaviour are unchanged from the previous implementation:
     * agentId → agentName → configKey, then read
     * {@code version_detail.invoke_config.access_endpoint}.</p>
     *
     * <p>The generated {@code ShowCoreRuntimeResponse} declares the top-level {@code access_endpoint}
     * (and, since upstream 3.1.227, types {@code workload_identity_urn} as a string), but it still
     * does not declare the nested {@code version_detail.invoke_config.access_endpoint} the service
     * has been observed returning. The read therefore keeps the temporary
     * {@link CoreRuntimeAccessEndpointResponse} supplement (top-level field preferred, nested wire
     * field as fallback) bound to its own {@code HttpRequestDef}. It still runs on
     * {@link ControlPlaneClient}'s shared HcClient. Delete the supplement and call
     * {@code showCoreRuntime} once upstream declares the nested field (or once a live check confirms
     * the service always returns the top-level one).</p>
     */
    private static String discoverAccessEndpoint(String agentName, String configKey,
                                                  String agentId, String region,
                                                  boolean verifySsl) {
        ControlPlaneClient control = new ControlPlaneClient(region, !verifySsl);

        UUID runtimeId = null;
        if (JsonUtils.isNotBlank(agentId)) {
            try {
                runtimeId = UUID.fromString(agentId);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                        "agent_id '" + agentId + "' is not a valid UUID", e);
            }
        }
        if (runtimeId == null && JsonUtils.isNotBlank(agentName)) {
            runtimeId = findIdByName(control, agentName);
        }
        if (runtimeId == null && JsonUtils.isNotBlank(configKey)) {
            runtimeId = findIdByName(control, configKey);
        }
        if (runtimeId == null) {
            return null;
        }

        CoreRuntimeAccessEndpointResponse response = control.invoke(
                new ShowCoreRuntimeRequest().withRuntimeId(runtimeId),
                CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint);
        return response != null ? response.accessEndpoint() : null;
    }

    /**
     * Same lookup the migrated {@link DestroyOperation} uses: list with the previous paging window
     * and match the name exactly client-side (parity with the legacy behaviour; the request gained
     * {@code match_type} in 3.1.226 but the CLI does not rely on it).
     *
     * <p>The list call goes through the generated {@code listCoreRuntimes} invoker on the shared
     * HcClient: upstream 3.1.227 types {@code workload_identity_urn} as a string, so the generated
     * items deserialize for every existing runtime.</p>
     */
    private static UUID findIdByName(ControlPlaneClient control, String name) {
        ListCoreRuntimesResponse response = control.invoke("ListCoreRuntimes",
                control.getSyncClient().listCoreRuntimesInvoker(new ListCoreRuntimesRequest().withName(name)
                        .withMatchType(ListCoreRuntimesRequest.MatchTypeEnum.EXACT)
                        .withOffset(1).withLimit(10)));
        if (response.getItems() == null) {
            return null;
        }
        for (CoreRunAgentRuntimeBasic item : response.getItems()) {
            if (name.equals(item.getName())) {
                return item.getId();
            }
        }
        return null;
    }
}
