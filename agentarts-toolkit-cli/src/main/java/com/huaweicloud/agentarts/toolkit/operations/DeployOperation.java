package com.huaweicloud.agentarts.toolkit.operations;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunAgentRuntimeBasicEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunIdentityCreateReqBodyEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunInvokeConfigEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunOutboundNetworkEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CreateCoreRuntimeMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CreateCoreRuntimeResponseEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesResponseEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.UpdateCoreRuntimeMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.UpdateCoreRuntimeResponseEx;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfig;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfigList;
import com.huaweicloud.agentarts.sdk.core.config.InvokeConfig;
import com.huaweicloud.agentarts.sdk.core.config.RuntimeConfig;
import com.huaweicloud.agentarts.sdk.core.config.SWRConfig;
import com.huaweicloud.agentarts.sdk.core.util.HostArch;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import com.huaweicloud.agentarts.sdk.service.runtime.model.CreateAgentRequest;
import com.huaweicloud.agentarts.sdk.service.swr.SWRServiceClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunArtifactSource;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunEnvironmentVariable;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunFileTransferConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunInvokeConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunObservability;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunOutboundNetwork;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunStorageConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunTagItem;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunVpcConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRunInvokeConfig;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequest;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Deploy operation: build → SWR push → runtime create.
 *
 * <p>Operation: build and deploy an agent to cloud or local environment.
 * Cloud flow: project build → docker build → SWR namespace/repo create →
 * SWR login secret → docker login/tag/push → runtime create-or-update.
 * The created agent id is written back to {@code .agentarts_config.yaml}.</p>
 */
public class DeployOperation {

    private static final ObjectMapper MAPPER = JsonUtils.MAPPER;

    /**
     * Deploy an agent to Huawei Cloud or run locally.
     *
     * @param agentName   agent name to deploy (uses default agent from config when null)
     * @param mode        deployment mode: "cloud" or "local"
     * @param imageTag    Docker image tag (default "latest")
     * @param localPort   port for local mode (nullable)
     * @param swrOrg      SWR organization (overrides config)
     * @param swrRepo     SWR repository (overrides config)
     * @param description agent description (overrides config)
     * @param skipBuild   skip Docker build/push, use the configured artifact URL directly
     * @param skipSsl     skip SSL verification
     * @param platform    Docker build platform (e.g. "linux/amd64", "linux/arm64"); defaults to the
     *                    platform of the runtime architecture (existing runtime, configured arch or host)
     * @return {@code true} on success
     */
    public static boolean deployProject(String agentName, String mode, String imageTag,
                                         Integer localPort, String swrOrg, String swrRepo,
                                         String description, boolean skipBuild, boolean skipSsl,
                                         String platform) throws Exception {
        boolean local = "local".equals(mode);
        if (!local && !"cloud".equals(mode)) {
            throw new IllegalArgumentException("mode must be 'cloud' or 'local', got: " + mode);
        }
        String tag = (imageTag == null || imageTag.isBlank()) ? "latest" : imageTag;
        if (!tag.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}")) {
            throw new IllegalArgumentException("Docker image tag is invalid: " + tag);
        }
        if (localPort != null && (localPort < 1 || localPort > 65535)) {
            throw new IllegalArgumentException("local port must be between 1 and 65535");
        }
        boolean verifySsl = !skipSsl;

        // Resolve the project dir against the live `user.dir` system property
        // instead of `Paths.get(".")` — Java caches the process CWD at JVM
        // startup, so a relative path ignores runtime `user.dir` updates (tests
        // redirect CWD by setting the property; real CLI use is unaffected since
        // `user.dir` equals the CWD at startup).
        Path projectDir = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        AgentArtsConfigList configList = ConfigOperation.loadConfig();
        String agentKey = resolveAgentKey(configList, agentName);
        if (agentKey == null) {
            throw new IllegalStateException("No agent specified and no default agent configured. "
                    + "Run 'agentarts init' or 'agentarts config add' first.");
        }
        AgentArtsConfig agentCfg = configList.getAgent(agentKey);
        if (agentCfg == null) {
            throw new IllegalStateException("Agent '" + agentKey + "' not found in .agentarts_config.yaml");
        }
        if (agentCfg.getBase() == null) {
            throw new IllegalStateException("Agent '" + agentKey + "' is missing its base configuration");
        }

        String actualAgentName = agentCfg.getBase().getName() != null
                ? agentCfg.getBase().getName() : agentKey;
        String region = (agentCfg.getBase().getRegion() != null && !agentCfg.getBase().getRegion().isBlank())
                ? agentCfg.getBase().getRegion() : Constants.getRegion();
        RuntimeConfig runtimeCfg = agentCfg.getRuntime() != null ? agentCfg.getRuntime() : new RuntimeConfig();

        String actualArch = resolveArch(runtimeCfg.getArch());
        runtimeCfg.setArch(actualArch);
        // Only an image built here for the cloud runtime must match the runtime architecture; the
        // platform is settled once the existing runtime is known (see the cloud mode below).
        // A local image, a pre-built image (--skip-build) or a configured image URL is not bound
        // by it, so an explicit platform is used as given there.
        String configArtifactUrl = configuredArtifactUrl(runtimeCfg);
        boolean buildsCloudImage = !local && !skipBuild && configArtifactUrl == null;
        String actualPlatform = buildsCloudImage ? null : resolveFreePlatform(platform, actualArch);

        int servicePort = (runtimeCfg.getInvokeConfig() != null) ? runtimeCfg.getInvokeConfig().getPort() : 8080;

        System.out.println("Deploy Configuration:");
        System.out.println("  Agent: " + actualAgentName);
        System.out.println("  Mode: " + mode);
        System.out.println("  Region: " + region);

        if (skipBuild && local) {
            throw new IllegalArgumentException("--skip-build is only supported for cloud mode");
        }

        if (!skipBuild && !dockerAvailable()) {
            throw new IllegalStateException("Docker is not available or not running. "
                    + "Start Docker and try again.");
        }
        if (!skipBuild && !Files.isRegularFile(projectDir.resolve("Dockerfile"))) {
            throw new IllegalStateException("Dockerfile not found in current directory. "
                    + "Run 'agentarts init' to generate one first.");
        }

        // ---- Local mode: build + run a container ----
        if (local) {
            String localImage = actualAgentName + ":" + tag;
            System.out.println("Step 1/2: Building Docker image " + localImage);
            if (!buildProjectAndImage(actualAgentName, tag, projectDir, region, actualPlatform)) {
                return false;
            }
            int port = localPort != null ? localPort : servicePort;
            System.out.println("Step 2/2: Starting local container on port " + port);
            return runContainer(actualAgentName, tag, port, projectDir);
        }

        // ---- Cloud mode ----
        // Validate the inputs before any request is made.
        SWRConfig swrCfg = agentCfg.getSwrConfig() != null ? agentCfg.getSwrConfig() : new SWRConfig();
        String finalOrg = (swrOrg != null && !swrOrg.isBlank()) ? swrOrg : swrCfg.getOrganization();
        String finalRepo = (swrRepo != null && !swrRepo.isBlank()) ? swrRepo : swrCfg.getRepository();
        if (skipBuild && configArtifactUrl == null) {
            throw new IllegalStateException("No artifact URL found in configuration. "
                    + "When using --skip-build, set runtime.artifact_source.url in .agentarts_config.yaml.");
        }
        if (buildsCloudImage
                && (finalOrg == null || finalOrg.isBlank() || finalRepo == null || finalRepo.isBlank())) {
            throw new IllegalStateException("SWR organization and repository must be configured "
                    + "(--swr-org/--swr-repo or swr_config in .agentarts_config.yaml).");
        }

        // Look the runtime up before any image is built: its architecture decides the image
        // platform (an update cannot change it), and the result is reused by the
        // create-or-update step below.
        ControlPlaneClient control = new ControlPlaneClient(region, !verifySsl);
        CoreRunAgentRuntimeBasicEx existing;
        try {
            existing = findByName(control, actualAgentName);
        } catch (Exception e) {
            System.err.println("Failed to create runtime: " + e.getMessage());
            return false;
        }
        if (buildsCloudImage) {
            String runtimeArch = existingRuntimeArch(existing);
            String explicitPlatform = platform;
            if (runtimeArch != null && !runtimeArch.equals(actualArch)) {
                actualArch = alignArchWithRuntime(actualArch, runtimeArch);
                explicitPlatform = platformMatchingRuntime(explicitPlatform, actualArch);
            }
            runtimeCfg.setArch(actualArch);
            actualPlatform = resolvePlatform(
                    explicitPlatform, agentCfg.getBase().getPlatform(), actualArch);
        }

        String finalImage;
        if (skipBuild) {
            finalImage = configArtifactUrl;
            System.out.println("Step 1/1: Using configured image URL " + finalImage + " (--skip-build)");
        } else if (configArtifactUrl != null) {
            // A pre-configured image URL takes precedence over building.
            finalImage = configArtifactUrl;
            System.out.println("Using artifact_source.url from configuration: " + finalImage);
        } else {
            String localImage = actualAgentName + ":" + tag;
            System.out.println("Step 1/5: Building Docker image " + localImage);
            if (!buildProjectAndImage(actualAgentName, tag, projectDir, region, actualPlatform)) {
                return false;
            }

            System.out.println("Step 2/5: Setting up SWR resources (org=" + finalOrg
                    + ", repo=" + finalRepo + ")");
            try (SWRServiceClient swr = new SWRServiceClient(region, !verifySsl)) {
                if (swrCfg.isOrganizationAutoCreate()) {
                    swr.createNamespaceIfNotExists(finalOrg);
                    System.out.println("  Organization ready: " + finalOrg);
                } else {
                    swr.showNamespace(new com.huaweicloud.sdk.swr.v2.model.ShowNamespaceRequest()
                            .withNamespace(finalOrg));
                    System.out.println("  Using existing organization: " + finalOrg);
                }
                if (swrCfg.isRepositoryAutoCreate()) {
                    swr.createRepoIfNotExists(finalOrg, finalRepo);
                    System.out.println("  Repository ready: " + finalOrg + "/" + finalRepo);
                } else {
                    swr.showRepository(new com.huaweicloud.sdk.swr.v2.model.ShowRepositoryRequest()
                            .withNamespace(finalOrg).withRepository(finalRepo));
                    System.out.println("  Using existing repository: " + finalOrg + "/" + finalRepo);
                }

                System.out.println("Step 3/5: Getting SWR credentials");
                String[] secret = swr.createSwrSecret();
                String loginServer = secret[0];
                String username = secret[1];
                String password = secret[2];
                if (username.isEmpty() || password.isEmpty()) {
                    throw new IllegalStateException("Failed to obtain SWR login credentials.");
                }

                if (!dockerLogin(loginServer, username, password, projectDir)) {
                    throw new IllegalStateException("Failed to login to SWR registry " + loginServer);
                }

                finalImage = swr.getFullImageName(finalOrg, finalRepo, tag);
                System.out.println("Step 4/5: Tagging and pushing image");
                System.out.println("  Source: " + localImage);
                System.out.println("  Target: " + finalImage);
                if (!dockerTag(localImage, finalImage, projectDir)) {
                    throw new IllegalStateException("Failed to tag image " + localImage + " -> " + finalImage);
                }
                if (!dockerPush(finalImage, projectDir)) {
                    throw new IllegalStateException("Failed to push image " + finalImage);
                }
                System.out.println("  Image deployed to " + finalImage);
            }
        }

        // ---- Runtime create-or-update ----
        System.out.println("Step 5/5: Creating AgentArts runtime for '" + actualAgentName + "'");
        String runtimeId = createAgentartsRuntime(control, existing, actualAgentName, finalImage,
                runtimeCfg, description);
        if (runtimeId == null) {
            return false;
        }

        // Write agent_id back to config.
        AgentArtsConfigList fresh = ConfigOperation.loadConfig();
        AgentArtsConfig freshAgent = fresh.getAgent(agentKey);
        if (freshAgent != null && freshAgent.getRuntime() != null) {
            freshAgent.getRuntime().setAgentId(runtimeId);
            ConfigOperation.saveConfig(fresh);
            System.out.println("  Wrote agent_id=" + runtimeId + " to .agentarts_config.yaml");
        }

        System.out.println("Deployment complete!");
        System.out.println("  Agent Name: " + actualAgentName);
        System.out.println("  Runtime ID: " + runtimeId);
        System.out.println("  Image: " + finalImage);
        System.out.println("  Region: " + region);
        return true;
    }

    /**
     * Create or update the AgentArts runtime through the raw control plane.
     *
     * <p>Migrated off the hand-written {@code RuntimeClient}: the create-or-update decision
     * (find-by-name → update-by-id, else create) and the failure output are unchanged, but the calls
     * now go to {@code CreateCoreRuntime}/{@code UpdateCoreRuntime} through {@link ControlPlaneClient}
     * on the shared {@code HcClient}, using the temporary supplement request definitions
     * {@link CreateCoreRuntimeMeta} / {@link UpdateCoreRuntimeMeta}.</p>
     *
     * <p>Fields upstream has not released yet are carried by the temporary supplements
     * ({@link CoreRunInvokeConfigEx}) so {@code url_match_type},
     * {@code file_transfer_config}, {@code network_config} and {@code agent_gateway_id} are not
     * silently dropped. Placeholder blocks the service rejects are handled by
     * {@link CoreRunIdentityCreateReqBodyEx} and {@link CoreRunOutboundNetworkEx} at serialization
     * time. The runtime lookup uses {@link ListCoreRuntimesResponseEx} and the create/update calls use
     * {@link CreateCoreRuntimeResponseEx} / {@link UpdateCoreRuntimeResponseEx} because upstream types
     * {@code workload_identity_urn} as UUID while the service returns a URN — without them the runtime
     * is created server-side but deploy still fails while reading the response. They all still travel
     * through {@code ControlPlaneClient}; drop them once the generated models catch up.</p>
     *
     * @param existing the runtime found by name beforehand ({@code null} to create), looked up by the
     *                 caller before the image is built so its architecture can decide the platform
     * @return the runtime id, or {@code null} when the call failed (already reported on stderr)
     */
    static String createAgentartsRuntime(ControlPlaneClient control, CoreRunAgentRuntimeBasicEx existing,
                                         String agentName, String swrImage, RuntimeConfig runtimeCfg,
                                         String description) {
        try {
            CreateAgentRequest payload = buildCreateRequest(agentName, swrImage, runtimeCfg, description);

            UUID runtimeId;
            if (existing != null) {
                UpdateCoreRuntimeResponseEx response = control.invoke(
                        new UpdateCoreRuntimeRequest()
                                .withRuntimeId(existing.getId())
                                .withBody(toUpdateBody(payload)),
                        UpdateCoreRuntimeMeta.updateCoreRuntime);
                runtimeId = response.getId();
            } else {
                payload.withName(agentName);
                CreateCoreRuntimeResponseEx response = control.invoke(
                        new CreateCoreRuntimeRequest().withBody(toCreateBody(payload)),
                        CreateCoreRuntimeMeta.createCoreRuntime);
                runtimeId = response.getId();
            }
            return runtimeId != null ? runtimeId.toString() : null;
        } catch (Exception e) {
            System.err.println("Failed to create runtime: " + e.getMessage());
            return null;
        }
    }

    /**
     * Mirrors the migrated {@link DestroyOperation} lookup: same paging window, exact-name match.
     *
     * <p>The list call goes through the temporary U6 supplement on the shared HcClient: the
     * generated item types {@code workload_identity_urn} as UUID, which fails deserialization for
     * every existing runtime. Delete the supplement and call {@code listCoreRuntimes} once
     * upstream fixes the type.</p>
     */
    private static CoreRunAgentRuntimeBasicEx findByName(ControlPlaneClient control, String name) {
        ListCoreRuntimesResponseEx response = control.invoke(
                new ListCoreRuntimesRequest().withName(name)
                        .withMatchType(ListCoreRuntimesRequest.MatchTypeEnum.EXACT)
                        .withOffset(1).withLimit(10),
                ListCoreRuntimesMeta.listCoreRuntimes);
        if (response.getItems() == null) {
            return null;
        }
        for (CoreRunAgentRuntimeBasicEx item : response.getItems()) {
            if (name.equals(item.getName())) {
                return item;
            }
        }
        return null;
    }

    /** Architecture of an existing runtime (normalized), or {@code null} when it is not reported. */
    static String existingRuntimeArch(CoreRunAgentRuntimeBasicEx existing) {
        return (existing == null || existing.getArch() == null) ? null
                : HostArch.normalizeArch(existing.getArch().getValue());
    }

    /**
     * Architecture to build the image for: an update cannot change a runtime's architecture, so
     * the image follows an existing runtime instead of the configured or host architecture.
     */
    static String alignArchWithRuntime(String arch, String runtimeArch) {
        if (runtimeArch == null || runtimeArch.equals(arch)) {
            return arch;
        }
        System.out.println("Warning: the existing runtime uses architecture '" + runtimeArch
                + "' while this deploy targets '" + arch + "'; building the image for "
                + HostArch.platformForArch(runtimeArch) + " because a runtime's architecture cannot be updated.");
        return runtimeArch;
    }

    /**
     * The explicit {@code --platform} to keep once the runtime architecture is authoritative: it is
     * returned as given when it matches that architecture, otherwise it is ignored with a warning
     * (an error would wrongly blame a {@code --platform} that matches the existing runtime).
     */
    static String platformMatchingRuntime(String explicitPlatform, String runtimeArch) {
        if (explicitPlatform == null || explicitPlatform.isBlank()
                || explicitPlatform.trim().equals(HostArch.platformForArch(runtimeArch))) {
            return explicitPlatform;
        }
        System.out.println("Warning: --platform '" + explicitPlatform.trim() + "' is ignored; building the image for "
                + HostArch.platformForArch(runtimeArch) + " to match the existing runtime.");
        return null;
    }

    /**
     * Translate the normalized deploy payload into the generated create body.
     *
     * <p>{@link #buildCreateRequest} stays the single place where config defaults, null filtering
     * and the {@code storage_config} array shape are decided; this method only binds that payload to
     * the upstream models. Keys the generated models do not declare are ignored by the mapper.
     * Placeholder authorizer/vpc blocks are dropped at serialization time by the temporary
     * {@link CoreRunIdentityCreateReqBodyEx} / {@link CoreRunOutboundNetworkEx} supplements, so the
     * config maps are bound straight through without any pre-filtering here.</p>
     */
    static CreateCoreRuntimeRequestBody toCreateBody(CreateAgentRequest payload) {
        CreateCoreRuntimeRequestBody body = new CreateCoreRuntimeRequestBody()
                .withName(payload.getName())
                .withDescription(payload.getDescription())
                .withArtifactSource(toArtifactSource(payload.getArtifactSource()))
                .withEnvironmentVariables(toEnvironmentVariables(payload.getEnvironmentVariables()))
                .withIdentityConfiguration(
                        convert(payload.getIdentityConfiguration(), CoreRunIdentityCreateReqBodyEx.class))
                .withExecutionAgencyName(payload.getExecutionAgencyName())
                .withNetworkConfig(toNetworkConfig(payload.getNetworkConfig()))
                .withAgentGatewayId(toUuid(payload.getAgentGatewayId()))
                .withInvokeConfig(toCreateInvokeConfig(payload.getInvokeConfig()))
                .withObservability(convert(payload.getObservability(), CoreRunObservability.class))
                .withStorageConfig(convert(payload.getStorageConfig(), CoreRunStorageConfig.class))
                .withTags(toTags(payload.getTags()));
        if (payload.getArch() != null && !payload.getArch().isBlank()) {
            body.withArch(CreateCoreRuntimeRequestBody.ArchEnum.fromValue(payload.getArch()));
        }
        return body;
    }

    /**
     * Translate the same payload into the generated update body, sending only the fields the
     * upstream update definition declares (aligned with the upstream design: network_config,
     * agent_gateway_id and arch exist on create only, so updates do not send them).
     *
     * <p>The previous implementation also sent network_config/agent_gateway_id on update; that
     * legacy behaviour is intentionally dropped here together with the temporary supplement.</p>
     */
    static UpdateCoreRuntimeRequestBody toUpdateBody(CreateAgentRequest payload) {
        return new UpdateCoreRuntimeRequestBody()
                .withDescription(payload.getDescription())
                .withArtifactSource(toArtifactSource(payload.getArtifactSource()))
                .withEnvironmentVariables(toEnvironmentVariables(payload.getEnvironmentVariables()))
                .withInvokeConfig(toUpdateInvokeConfig(payload.getInvokeConfig()))
                .withObservability(convert(payload.getObservability(), CoreRunObservability.class))
                .withStorageConfig(convert(payload.getStorageConfig(), CoreRunStorageConfig.class))
                .withTags(toTags(payload.getTags()))
                .withExecutionAgencyName(payload.getExecutionAgencyName());
    }

    /** Create-path invoke_config; {@code url_match_type} rides on the temporary supplement. */
    static CoreRunInvokeConfigEx toCreateInvokeConfig(Map<String, Object> invokeConfig) {
        if (invokeConfig == null) {
            return null;
        }
        CoreRunInvokeConfigEx invoke = new CoreRunInvokeConfigEx();
        invoke.setPort(toInteger(invokeConfig.get("port")));
        invoke.setProtocol(CoreRunInvokeConfig.ProtocolEnum.fromValue(asString(invokeConfig.get("protocol"))));
        invoke.setFileTransferConfig(
                convert(asMap(invokeConfig.get("file_transfer_config")), CoreRunFileTransferConfig.class));
        invoke.setUrlMatchType(asString(invokeConfig.get("url_match_type")));
        return invoke;
    }

    /**
     * Update-path invoke_config: the upstream update definition declares only port/protocol
     * (file_transfer_config and url_match_type are create-only, aligned with the upstream design).
     */
    static UpdateCoreRunInvokeConfig toUpdateInvokeConfig(Map<String, Object> invokeConfig) {
        if (invokeConfig == null) {
            return null;
        }
        UpdateCoreRunInvokeConfig invoke = new UpdateCoreRunInvokeConfig();
        invoke.setPort(toInteger(invokeConfig.get("port")));
        invoke.setProtocol(UpdateCoreRunInvokeConfig.ProtocolEnum.fromValue(asString(invokeConfig.get("protocol"))));
        return invoke;
    }

    /** Canonical runtime architecture, defaulting to the host when unset. */
    static String resolveArch(String configuredArch) {
        return (configuredArch == null || configuredArch.isBlank())
                ? HostArch.detectArch() : HostArch.normalizeArch(configuredArch);
    }

    /**
     * Derive the Docker platform from the runtime architecture. A requested platform
     * (CLI flag or {@code base.platform}) must agree with it; a mismatch is rejected instead of
     * producing an image whose architecture differs from the runtime.
     */
    static String resolvePlatform(String explicitPlatform, String configuredPlatform, String arch) {
        String derived = HostArch.platformForArch(arch);
        if (explicitPlatform != null && !explicitPlatform.isBlank()
                && !explicitPlatform.trim().equals(derived)) {
            throw new IllegalArgumentException("platform '" + explicitPlatform
                    + "' conflicts with runtime.arch '" + arch + "' (expected " + derived
                    + "). Update --platform so both target the same architecture.");
        }
        if (configuredPlatform != null && !configuredPlatform.isBlank()
                && !configuredPlatform.trim().equals(derived)) {
            // Old init templates wrote platform=linux/amd64 together with arch=arm64. The
            // runtime architecture is authoritative; correct the stale value instead of
            // blocking the deployment.
            System.out.println("Warning: base.platform '" + configuredPlatform
                    + "' conflicts with runtime.arch '" + arch + "'; using " + derived + ".");
        }
        return derived;
    }

    /**
     * Platform for an image that is not bound to the cloud runtime (local mode, {@code --skip-build}
     * or a configured image URL): the requested platform when given, else the one derived from arch.
     */
    static String resolveFreePlatform(String explicitPlatform, String arch) {
        return (explicitPlatform != null && !explicitPlatform.isBlank())
                ? explicitPlatform.trim() : HostArch.platformForArch(arch);
    }

    /** Image URL configured in {@code runtime.artifact_source.url}, or {@code null} when unset. */
    static String configuredArtifactUrl(RuntimeConfig runtimeCfg) {
        if (runtimeCfg.getArtifactSource() == null) {
            return null;
        }
        Object url = runtimeCfg.getArtifactSource().get("url");
        return (url != null && !"".equals(url) && !"null".equals(url)) ? String.valueOf(url) : null;
    }

    /**
     * Bind {@code runtime.artifact_source} to the generated model without silently dropping keys.
     * The generated model only declares {@code url}/{@code commands}; values it cannot carry must
     * fail loudly instead of producing a deployment that differs from the user's configuration.
     */
    static CoreRunArtifactSource toArtifactSource(Map<String, Object> source) {
        if (source == null) {
            return null;
        }
        CoreRunArtifactSource result = new CoreRunArtifactSource();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            switch (key) {
                case "url":
                    result.setUrl(asString(value));
                    break;
                case "commands":
                    result.setCommands(toStringList("runtime.artifact_source.commands", value));
                    break;
                case "swr_instance_id":
                    throw new IllegalArgumentException(
                            "runtime.artifact_source.swr_instance_id is not supported by the generated SDK; "
                                    + "remove it or use runtime.artifact_source.url");
                default:
                    throw new IllegalArgumentException(
                            "Unsupported runtime.artifact_source field: " + key);
            }
        }
        return result;
    }

    /**
     * Bind {@code runtime.network_config} explicitly, mapping the template's legacy
     * {@code security_group_id} key to the generated {@code security_group_ids} field and rejecting
     * keys that would otherwise be dropped by the mapper.
     */
    static CoreRunOutboundNetworkEx toNetworkConfig(Map<String, Object> source) {
        if (source == null) {
            return null;
        }
        CoreRunOutboundNetworkEx result = new CoreRunOutboundNetworkEx();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            switch (key) {
                case "network_mode":
                    result.setNetworkMode(CoreRunOutboundNetwork.NetworkModeEnum.fromValue(asString(value)));
                    break;
                case "vpc_config":
                    if (!(value instanceof Map)) {
                        throw new IllegalArgumentException("runtime.network_config.vpc_config must be an object");
                    }
                    result.setVpcConfig(toVpcConfig(asMap(value)));
                    break;
                default:
                    throw new IllegalArgumentException(
                            "Unsupported runtime.network_config field: " + key);
            }
        }
        return result;
    }

    private static CoreRunVpcConfig toVpcConfig(Map<String, Object> vpc) {
        if (vpc == null) {
            return null;
        }
        Object pluralGroups = vpc.get("security_group_ids");
        Object singularGroup = vpc.get("security_group_id");
        if (pluralGroups != null && singularGroup != null) {
            throw new IllegalArgumentException(
                    "runtime.network_config.vpc_config must use either security_group_id or "
                            + "security_group_ids, not both");
        }
        CoreRunVpcConfig result = new CoreRunVpcConfig();
        for (Map.Entry<String, Object> entry : vpc.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            switch (key) {
                case "vpc_id":
                    result.setVpcId(asString(value));
                    break;
                case "subnet_id":
                    result.setSubnetId(asString(value));
                    break;
                case "security_group_id":
                case "security_group_ids":
                    List<String> groups = toStringList("runtime.network_config.vpc_config." + key, value);
                    if (!groups.isEmpty()) {
                        result.setSecurityGroupIds(groups);
                    }
                    break;
                default:
                    throw new IllegalArgumentException(
                            "Unsupported runtime.network_config.vpc_config field: " + key);
            }
        }
        return result;
    }

    private static List<String> toStringList(String field, Object value) {
        if (value instanceof String) {
            return List.of((String) value);
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(field + " must be a string or a list of strings");
        }
        List<String> result = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof String)) {
                throw new IllegalArgumentException(field + " must contain only strings");
            }
            result.add((String) item);
        }
        return result;
    }

    private static <T> T convert(Map<String, Object> source, Class<T> type) {
        return source == null ? null : MAPPER.convertValue(source, type);
    }

    private static List<CoreRunEnvironmentVariable> toEnvironmentVariables(List<Map<String, String>> source) {
        if (source == null) {
            return null;
        }
        List<CoreRunEnvironmentVariable> result = new ArrayList<>();
        for (Map<String, String> entry : source) {
            result.add(new CoreRunEnvironmentVariable().withKey(entry.get("key")).withValue(entry.get("value")));
        }
        return result;
    }

    private static List<CoreRunTagItem> toTags(List<Map<String, String>> source) {
        if (source == null) {
            return null;
        }
        List<CoreRunTagItem> result = new ArrayList<>();
        for (Map<String, String> entry : source) {
            result.add(new CoreRunTagItem().withKey(entry.get("key")).withValue(entry.get("value")));
        }
        return result;
    }

    private static UUID toUuid(String value) {
        return (value == null || value.isBlank()) ? null : UUID.fromString(value);
    }

    private static Integer toInteger(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    private static String asString(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    /**
     * Normalize the YAML runtime config into the deploy payload: defaults, null filtering and the
     * {@code storage_config} array shape.
     *
     * <p>This is now a pure config-normalization step, not a control-plane call. The payload is
     * translated into the generated upstream models by {@link #toCreateBody}/{@link #toUpdateBody}
     * and sent through {@link ControlPlaneClient}; {@code CreateAgentRequest} is only reused as the
     * intermediate DTO so the normalization rules (and their tests) stay in one place.</p>
     */
    @SuppressWarnings("unchecked")
    static CreateAgentRequest buildCreateRequest(String agentName, String swrImage,
                                                  RuntimeConfig runtimeCfg, String description) {
        // artifact_source: config map (with url overridden) or default {url, commands:[]}
        Map<String, Object> artifactSource = runtimeCfg.getArtifactSource() != null
                ? new LinkedHashMap<>(runtimeCfg.getArtifactSource()) : new LinkedHashMap<>();
        artifactSource.put("url", swrImage);
        if (!artifactSource.containsKey("commands")) {
            artifactSource.put("commands", List.of());
        }

        // invoke_config: from config or default
        InvokeConfig ic = runtimeCfg.getInvokeConfig();
        Map<String, Object> invokeConfig = new LinkedHashMap<>();
        invokeConfig.put("protocol", (ic != null && ic.getProtocol() != null && !ic.getProtocol().isBlank())
                ? ic.getProtocol() : "HTTP");
        invokeConfig.put("port", ic != null ? ic.getPort() : 8080);
        Map<String, Object> ftc;
        if (ic != null && ic.getFileTransferConfig() != null && !ic.getFileTransferConfig().isEmpty()) {
            ftc = new LinkedHashMap<>(ic.getFileTransferConfig());
        } else {
            ftc = new LinkedHashMap<>();
            ftc.put("enabled", false);
        }
        if (!ftc.containsKey("enabled")) {
            ftc.put("enabled", false);
        }
        invokeConfig.put("file_transfer_config", ftc);
        invokeConfig.put("url_match_type", (ic != null && ic.getUrlMatchType() != null && !ic.getUrlMatchType().isBlank())
                ? ic.getUrlMatchType() : "ACCURATE_MATCH");

        String desc = (description != null && !description.isBlank())
                ? description
                : "Agent created by AgentArts SDK Toolkit, deployed from " + swrImage;

        CreateAgentRequest req = new CreateAgentRequest()
                .withName(agentName)
                .withDescription(desc)
                .withArtifactSource(artifactSource)
                .withStorageConfig(resolveStorageConfig(runtimeCfg.getStorageConfig()))
                .withInvokeConfig(invokeConfig)
                .withNetworkConfig(runtimeCfg.getNetworkConfig())
                .withObservability(runtimeCfg.getObservability())
                .withExecutionAgencyName(runtimeCfg.getExecutionAgencyName())
                .withAgentGatewayId(runtimeCfg.getAgentGatewayId())
                .withIdentityConfiguration(runtimeCfg.getIdentityConfiguration());

        // environment_variables: Map<String,String> -> [{key,value}]
        if (runtimeCfg.getEnvironmentVariables() != null && !runtimeCfg.getEnvironmentVariables().isEmpty()) {
            List<Map<String, String>> envVars = new ArrayList<>();
            runtimeCfg.getEnvironmentVariables().forEach((k, v) -> {
                if (k != null && v != null) {
                    Map<String, String> kv = new LinkedHashMap<>();
                    kv.put("key", k);
                    kv.put("value", v);
                    envVars.add(kv);
                }
            });
            req.withEnvironmentVariables(envVars);
        }
        // tags: Map<String,String> -> [{key,value}]
        if (runtimeCfg.getTags() != null && !runtimeCfg.getTags().isEmpty()) {
            List<Map<String, String>> tags = new ArrayList<>();
            runtimeCfg.getTags().forEach((k, v) -> {
                if (k != null && v != null) {
                    Map<String, String> kv = new LinkedHashMap<>();
                    kv.put("key", k);
                    kv.put("value", v);
                    tags.add(kv);
                }
            });
            req.withTags(tags);
        }
        if (runtimeCfg.getArch() != null && !runtimeCfg.getArch().isBlank()) {
            req.withArch(runtimeCfg.getArch());
        }
        return req;
    }

    /**
     * Resolve the API payload for {@code storage_config}, mirroring the Python
     * SDK's {@code create_agentarts_runtime} (deploy.py:115-129).
     *
     * <p>The config YAML holds {@code sfs_turbo} as a single object, but the
     * API expects an array. A storage_config without {@code sfs_turbo_id} is
     * treated as unset (nothing is sent); when {@code sfs_turbo_id} is set,
     * {@code mount_path} is required. Returns {@code null} when SFS Turbo is
     * not configured so the field is omitted from the request.</p>
     */
    static Map<String, Object> resolveStorageConfig(Map<String, Object> storageConfig) {
        if (storageConfig == null || storageConfig.isEmpty()) {
            return null;
        }
        Object sfsTurboObj = storageConfig.get("sfs_turbo");
        if (!(sfsTurboObj instanceof Map<?, ?> sfsTurbo)) {
            return null;
        }
        Object sfsTurboId = sfsTurbo.get("sfs_turbo_id");
        if (sfsTurboId == null || String.valueOf(sfsTurboId).isBlank()) {
            return null;
        }
        Object mountPath = sfsTurbo.get("mount_path");
        if (mountPath == null || String.valueOf(mountPath).isBlank()) {
            throw new IllegalArgumentException(
                    "storage_config.sfs_turbo.mount_path is required when sfs_turbo_id is set");
        }
        // API expects sfs_turbo as an array; null fields are dropped
        // (matches the Python SDK's exclude_none behavior).
        Map<String, Object> item = new LinkedHashMap<>();
        sfsTurbo.forEach((k, v) -> {
            if (v != null) {
                item.put(String.valueOf(k), v);
            }
        });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sfs_turbo", List.of(item));
        return result;
    }

    static String resolveAgentKey(AgentArtsConfigList configList, String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            if (configList.getAgent(agentName) != null) {
                return agentName;
            }
            // Fall back to the default agent (the name may be the runtime name, not the config key).
        }
        String def = configList.getDefaultAgent();
        if (def != null && configList.getAgent(def) != null) {
            return def;
        }
        // First agent in the map.
        if (!configList.getAgents().isEmpty()) {
            return configList.getAgents().keySet().iterator().next();
        }
        return null;
    }

    // ========================
    // Project + Docker build
    // ========================

    /**
     * Build the project artifact (mvn package) then the Docker image.
     * The generated Dockerfile expects {@code target/<name>.jar}, so the project
     * must be packaged first.
     */
    private static boolean buildProjectAndImage(String agentName, String tag, Path projectDir,
                                                 String region, String platform) {
        // 1. Maven package (produces the fat jar via the shade plugin).
        if (Files.isRegularFile(projectDir.resolve("pom.xml"))) {
            // Choose Maven executable based on OS: mvn.cmd on Windows, mvn on other systems
            String osName = System.getProperty("os.name", "").toLowerCase();
            String mvnCommand = osName.contains("windows") ? "mvn.cmd" : "mvn";
            String mvn = findOnPath(mvnCommand);
            if (mvn == null) {
                // Best-effort: assume mvn is invokable by name on PATH
                mvn = mvnCommand;
            }
            System.out.println("  Building project artifact (mvn package)...");
            int code = runProcess(Arrays.asList(mvn, "-q", "-B", "-DskipTests", "package"),
                    projectDir.toFile(), null, "mvn package");
            if (code != 0) {
                System.err.println("  mvn package failed (exit " + code + ")");
                return false;
            }
        }
        // 2. docker build. Disable buildx provenance/attestation and pin a single
        // platform: Docker Desktop's default buildx builder emits an OCI manifest
        // LIST (with an attestation manifest) which SWR cannot parse — pushes fail
        // with "Invalid image, fail to parse 'manifest.json'". A single-platform
        // build with --provenance=false yields a classic Docker v2 schema-2
        // manifest that SWR accepts.
        //
        // --provenance is a BuildKit-only flag: the legacy builder exits 125 with
        // "unknown flag: --provenance". SWR basic edition needs the legacy builder
        // (DOCKER_BUILDKIT=0), which already emits a classic single-platform
        // schema-2 image, so the flag is only passed when BuildKit is in use.
        // --platform is accepted by both builders and stays unconditional.
        List<String> buildCmd = dockerBuildCommand(agentName, tag, platform,
                System.getenv("DOCKER_BUILDKIT"));
        int code = runProcess(buildCmd, projectDir.toFile(), null, "docker build");
        if (code != 0) {
            System.err.println("  docker build failed (exit " + code + ")");
            return false;
        }
        return true;
    }

    /**
     * Assemble the {@code docker build} command. {@code --provenance} is BuildKit-only, so it is
     * omitted when {@code DOCKER_BUILDKIT=0} selects the legacy builder; {@code --platform} is
     * accepted by both.
     */
    static List<String> dockerBuildCommand(String agentName, String tag, String platform,
                                           String buildKitEnv) {
        List<String> cmd = new ArrayList<>(Arrays.asList("docker", "build"));
        if (!"0".equals(buildKitEnv)) {
            cmd.add("--provenance=false");
        }
        cmd.addAll(Arrays.asList("--platform=" + platform, "-t", agentName + ":" + tag, "."));
        return cmd;
    }

    private static boolean runContainer(String imageName, String tag, int port, Path projectDir) {
        // Stop any prior container with the same name, then run a new one.
        runProcess(Arrays.asList("docker", "rm", "-f", imageName),
                projectDir.toFile(), null, "docker rm");
        int code = runProcess(Arrays.asList("docker", "run", "-d", "--rm",
                "--name", imageName, "-p", port + ":8080", imageName + ":" + tag),
                projectDir.toFile(), null, "docker run");
        if (code != 0) {
            System.err.println("  docker run failed (exit " + code + ")");
            return false;
        }
        System.out.println("  Container " + imageName + " running on http://localhost:" + port);
        return true;
    }

    private static boolean dockerLogin(String server, String username, String password, Path projectDir) {
        // `docker login` reads the password from stdin to avoid leaking it on the command line.
        int code = runProcess(Arrays.asList("docker", "login", "-u", username,
                "--password-stdin", server), projectDir.toFile(), password, "docker login");
        return code == 0;
    }

    private static boolean dockerTag(String source, String target, Path projectDir) {
        return runProcess(Arrays.asList("docker", "tag", source, target),
                projectDir.toFile(), null, "docker tag") == 0;
    }

    private static boolean dockerPush(String image, Path projectDir) {
        return runProcess(Arrays.asList("docker", "push", image),
                projectDir.toFile(), null, "docker push") == 0;
    }

    // ========================
    // Process helpers
    // ========================

    static boolean dockerAvailable() {
        return runProcess(Arrays.asList("docker", "version", "--format", "{{.Client.Version}}"),
                null, null, "docker version") == 0;
    }

    private static String findOnPath(String name) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            if (dir.isEmpty()) continue;
            File f = new File(dir, name);
            if (f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    /**
     * Run a process, streaming stdout/stderr to the console, optionally piping
     * a string to stdin. Returns the exit code.
     */
    private static int runProcess(List<String> command, File workDir, String stdin, String label) {
        return ProcessRunner.run(command, workDir, stdin, label,
                ProcessRunner.configuredTimeout());
    }
}
