package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunAgentRuntimeBasicEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunInvokeConfigEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CreateCoreRuntimeMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CreateCoreRuntimeResponseEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesResponseEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.UpdateCoreRuntimeMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.UpdateCoreRuntimeResponseEx;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfig;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfigList;
import com.huaweicloud.agentarts.sdk.core.config.BaseConfig;
import com.huaweicloud.agentarts.sdk.core.config.InvokeConfig;
import com.huaweicloud.agentarts.sdk.core.config.RuntimeConfig;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRunInvokeConfig;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.core.utils.JsonUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Golden-output regression for the deploy command after migrating its runtime create-or-update to
 * the raw control-plane channel.
 *
 * <p>Asserts stdout/stderr text and return values are unchanged versus the previous implementation,
 * and that the fields upstream has not released yet still reach the wire through the temporary
 * supplements. The generated client is mocked, so no network access occurs; {@code --skip-build}
 * with a configured artifact URL keeps Docker out of the path. The find-by-name lookup and the
 * create/update calls all go through the temporary U6 supplements' {@code HttpRequestDef}s, now
 * routed via {@code ControlPlaneClient.invoke(request, meta)} (which builds a SyncInvoker on the
 * shared HcClient and applies retry plus failure logging). The helper is stubbed on the mocked
 * ControlPlaneClient.</p>
 */
class DeployOperationControlPlaneTest {

    private static final String NAME = "demo-agent";
    private static final String REGION = "cn-southwest-2";
    private static final String IMAGE = "registry.example/demo:latest";
    private static final UUID GATEWAY_ID = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private PrintStream originalOut;
    private PrintStream originalErr;
    private String originalUserDir;

    @TempDir
    Path tempDir;

    @BeforeEach
    void captureStreamsAndRedirectConfig() {
        originalOut = System.out;
        originalErr = System.err;
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        originalUserDir = System.getProperty("user.dir");
        System.setProperty("user.dir", tempDir.toString());
        ConfigOperation.setConfigFileOverride(tempDir.resolve(".agentarts_config.yaml").toFile());
    }

    @AfterEach
    void restore() {
        System.setOut(originalOut);
        System.setErr(originalErr);
        if (originalUserDir != null) {
            System.setProperty("user.dir", originalUserDir);
        }
        ConfigOperation.clearConfigFileOverride();
    }

    private String stdout() {
        return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private String stderr() {
        return err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** Config that lets cloud deploy run with --skip-build and no Docker. */
    private void writeConfig() {
        BaseConfig base = new BaseConfig();
        base.setName(NAME);
        base.setRegion(REGION);

        InvokeConfig invoke = new InvokeConfig();
        invoke.setProtocol("HTTP");
        invoke.setPort(8080);
        invoke.setUrlMatchType("ACCURATE_MATCH");
        invoke.setFileTransferConfig(new LinkedHashMap<>(Map.of("enabled", false)));

        RuntimeConfig runtime = new RuntimeConfig();
        runtime.setArtifactSource(new LinkedHashMap<>(Map.of("url", IMAGE)));
        runtime.setInvokeConfig(invoke);
        runtime.setNetworkConfig(new LinkedHashMap<>(Map.of("network_mode", "PUBLIC")));
        runtime.setAgentGatewayId(GATEWAY_ID.toString());

        AgentArtsConfig agent = new AgentArtsConfig();
        agent.setBase(base);
        agent.setRuntime(runtime);

        AgentArtsConfigList config = new AgentArtsConfigList();
        config.addAgent(NAME, agent);
        config.setDefaultAgent(NAME);
        ConfigOperation.saveConfig(config);
    }

    private static String expectedSuccess(UUID runtimeId) {
        return "Deploy Configuration:\n"
                + "  Agent: " + NAME + "\n"
                + "  Mode: cloud\n"
                + "  Region: " + REGION + "\n"
                + "Step 1/1: Using configured image URL " + IMAGE + " (--skip-build)\n"
                + "Step 5/5: Creating AgentArts runtime for '" + NAME + "'\n"
                + "  Wrote agent_id=" + runtimeId + " to .agentarts_config.yaml\n"
                + "Deployment complete!\n"
                + "  Agent Name: " + NAME + "\n"
                + "  Runtime ID: " + runtimeId + "\n"
                + "  Image: " + IMAGE + "\n"
                + "  Region: " + REGION + "\n";
    }

    private static String expectedConfiguration() {
        return "Deploy Configuration:\n"
                + "  Agent: " + NAME + "\n"
                + "  Mode: cloud\n"
                + "  Region: " + REGION + "\n";
    }

    private static String expectedUpToRuntimeStep() {
        return expectedConfiguration()
                + "Step 1/1: Using configured image URL " + IMAGE + " (--skip-build)\n"
                + "Step 5/5: Creating AgentArts runtime for '" + NAME + "'\n";
    }

    private static ListCoreRuntimesResponseEx listing(CoreRunAgentRuntimeBasicEx... items) {
        return new ListCoreRuntimesResponseEx().withItems(List.of(items)).withTotal(items.length);
    }

    private static CoreRunAgentRuntimeBasicEx item(String name, UUID id) {
        return new CoreRunAgentRuntimeBasicEx().withId(id).withName(name);
    }

    private static CoreRunAgentRuntimeBasicEx item(String name, UUID id, CoreRunAgentRuntimeBasic.ArchEnum arch) {
        CoreRunAgentRuntimeBasicEx item = item(name, id);
        item.setArch(arch);
        return item;
    }

    /** The find-by-name lookup is routed through ControlPlaneClient.invoke(request, meta). */
    private static void stubList(ControlPlaneClient m, ListCoreRuntimesResponseEx response) {
        when(m.invoke(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes)))
                .thenReturn(response);
    }

    /** Create is routed through ControlPlaneClient.invoke(request, meta). */
    private static void stubCreate(ControlPlaneClient m, CreateCoreRuntimeResponseEx response) {
        when(m.invoke(any(CreateCoreRuntimeRequest.class), eq(CreateCoreRuntimeMeta.createCoreRuntime)))
                .thenReturn(response);
    }

    /** Update is routed through ControlPlaneClient.invoke(request, meta). */
    private static void stubUpdate(ControlPlaneClient m, UpdateCoreRuntimeResponseEx response) {
        when(m.invoke(any(UpdateCoreRuntimeRequest.class), eq(UpdateCoreRuntimeMeta.updateCoreRuntime)))
                .thenReturn(response);
    }

    private static CreateCoreRuntimeResponseEx createResponse(UUID id) {
        CreateCoreRuntimeResponseEx response = new CreateCoreRuntimeResponseEx();
        response.setId(id);
        return response;
    }

    private static UpdateCoreRuntimeResponseEx updateResponse(UUID id) {
        UpdateCoreRuntimeResponseEx response = new UpdateCoreRuntimeResponseEx();
        response.setId(id);
        return response;
    }

    private static boolean deploy() throws Exception {
        return DeployOperation.deployProject(null, "cloud", "latest", null, null, null,
                null, true, false, null);
    }

    @Test
    void createsRuntimeWithUnchangedOutput() throws Exception {
        writeConfig();
        UUID runtimeId = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing());
                    stubCreate(mm, createResponse(runtimeId));
                })) {
            result = deploy();
            m = mocked.constructed().get(0);
        }

        assertTrue(result);
        assertEquals(expectedSuccess(runtimeId), stdout());
        assertEquals("", stderr());
        verify(m, never()).invoke(any(UpdateCoreRuntimeRequest.class),
                eq(UpdateCoreRuntimeMeta.updateCoreRuntime));
        // Create/update no longer touch the generated client methods at all.
        verifyNoInteractions(api);
    }

    @Test
    void createRequestStillCarriesUrlMatchTypeOnTheWire() throws Exception {
        writeConfig();
        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing());
                    stubCreate(mm, createResponse(UUID.randomUUID()));
                })) {
            deploy();
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<CreateCoreRuntimeRequest> captor = ArgumentCaptor.forClass(CreateCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(), eq(CreateCoreRuntimeMeta.createCoreRuntime));
        assertInstanceOf(CoreRunInvokeConfigEx.class, captor.getValue().getBody().getInvokeConfig());

        // Serialize exactly what HcClient.buildRequestBody serializes.
        String json = JsonUtils.toJSON(captor.getValue().getBody());
        assertTrue(json.contains("\"url_match_type\":\"ACCURATE_MATCH\""), json);
        assertTrue(json.contains("\"file_transfer_config\":{\"enabled\":false}"), json);
        assertTrue(json.contains("\"network_config\":{\"network_mode\":\"PUBLIC\"}"), json);
        assertTrue(json.contains("\"agent_gateway_id\":\"" + GATEWAY_ID + "\""), json);
        assertTrue(json.contains("\"name\":\"" + NAME + "\""), json);
    }

    @Test
    void createRequestDropsTemplateIdentityPlaceholdersOnTheWire() throws Exception {
        writeConfig();
        // The init template's identity_configuration: unconfigured custom_jwt and key_auth.
        Map<String, Object> jwt = new LinkedHashMap<>();
        jwt.put("discovery_url", null);
        jwt.put("allowed_audience", List.of());
        jwt.put("allowed_clients", List.of());
        jwt.put("allowed_scopes", List.of());
        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("custom_jwt", jwt);
        auth.put("key_auth", new LinkedHashMap<>(Map.of("api_keys", List.of())));
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("authorizer_type", "IAM");
        identity.put("authorizer_configuration", auth);
        AgentArtsConfigList config = ConfigOperation.loadConfig();
        config.getAgent(NAME).getRuntime().setIdentityConfiguration(identity);
        ConfigOperation.saveConfig(config);

        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing());
                    stubCreate(mm, createResponse(UUID.randomUUID()));
                })) {
            assertTrue(deploy());
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<CreateCoreRuntimeRequest> captor = ArgumentCaptor.forClass(CreateCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(), eq(CreateCoreRuntimeMeta.createCoreRuntime));
        String json = JsonUtils.toJSON(captor.getValue().getBody());
        assertTrue(json.contains("\"identity_configuration\":{\"authorizer_type\":\"IAM\"}"), json);
        assertFalse(json.contains("discovery_url"), json);
        assertFalse(json.contains("custom_jwt"), json);
        assertFalse(json.contains("key_auth"), json);
    }

    @Test
    void createRequestDropsTemplateVpcPlaceholderOnTheWire() throws Exception {
        writeConfig();
        // The init template's network_config: PUBLIC mode with an unconfigured vpc_config.
        Map<String, Object> vpc = new LinkedHashMap<>();
        vpc.put("vpc_id", null);
        vpc.put("subnet_id", null);
        vpc.put("security_group_id", List.of());
        Map<String, Object> network = new LinkedHashMap<>();
        network.put("network_mode", "PUBLIC");
        network.put("vpc_config", vpc);
        AgentArtsConfigList config = ConfigOperation.loadConfig();
        config.getAgent(NAME).getRuntime().setNetworkConfig(network);
        ConfigOperation.saveConfig(config);

        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing());
                    stubCreate(mm, createResponse(UUID.randomUUID()));
                })) {
            assertTrue(deploy());
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<CreateCoreRuntimeRequest> captor = ArgumentCaptor.forClass(CreateCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(), eq(CreateCoreRuntimeMeta.createCoreRuntime));
        String json = JsonUtils.toJSON(captor.getValue().getBody());
        assertTrue(json.contains("\"network_config\":{\"network_mode\":\"PUBLIC\"}"), json);
        assertFalse(json.contains("vpc_config"), json);
    }

    @Test
    void updatesExistingRuntimeWithUnchangedOutput() throws Exception {
        writeConfig();
        UUID runtimeId = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing(item(NAME, runtimeId)));
                    stubUpdate(mm, updateResponse(runtimeId));
                })) {
            result = deploy();
            m = mocked.constructed().get(0);
        }

        assertTrue(result);
        assertEquals(expectedSuccess(runtimeId), stdout());
        assertEquals("", stderr());
        verify(m, never()).invoke(any(CreateCoreRuntimeRequest.class),
                eq(CreateCoreRuntimeMeta.createCoreRuntime));
        // Create/update no longer touch the generated client methods at all.
        verifyNoInteractions(api);

        ArgumentCaptor<UpdateCoreRuntimeRequest> captor = ArgumentCaptor.forClass(UpdateCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(), eq(UpdateCoreRuntimeMeta.updateCoreRuntime));
        assertEquals(runtimeId, captor.getValue().getRuntimeId());
    }

    @Test
    void updateRequestSendsOnlyUpstreamDeclaredFields() throws Exception {
        writeConfig();
        UUID runtimeId = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing(item(NAME, runtimeId)));
                    stubUpdate(mm, updateResponse(runtimeId));
                })) {
            deploy();
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<UpdateCoreRuntimeRequest> captor = ArgumentCaptor.forClass(UpdateCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(), eq(UpdateCoreRuntimeMeta.updateCoreRuntime));
        assertInstanceOf(UpdateCoreRuntimeRequestBody.class, captor.getValue().getBody());
        assertInstanceOf(UpdateCoreRunInvokeConfig.class, captor.getValue().getBody().getInvokeConfig());

        String json = JsonUtils.toJSON(captor.getValue().getBody());
        assertTrue(json.contains("\"port\":8080"), json);
        assertTrue(json.contains("\"protocol\":\"HTTP\""), json);
        // Aligned with the upstream update definition: create-only fields are not sent.
        assertFalse(json.contains("\"url_match_type\""), json);
        assertFalse(json.contains("\"file_transfer_config\""), json);
        assertFalse(json.contains("\"network_config\""), json);
        assertFalse(json.contains("\"agent_gateway_id\""), json);
        assertFalse(json.contains("\"name\""), json);
        assertFalse(json.contains("\"arch\""), json);
        assertFalse(json.contains("\"identity_configuration\""), json);
    }

    @Test
    void matchesExactNameOnlyWhenDecidingToUpdate() throws Exception {
        writeConfig();
        UUID wanted = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing(item(NAME + "-canary", UUID.randomUUID()), item(NAME, wanted)));
                    stubUpdate(mm, updateResponse(wanted));
                })) {
            assertTrue(deploy());
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<UpdateCoreRuntimeRequest> captor = ArgumentCaptor.forClass(UpdateCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(), eq(UpdateCoreRuntimeMeta.updateCoreRuntime));
        assertEquals(wanted, captor.getValue().getRuntimeId());
    }

    @Test
    void nullItemsFallsBackToCreate() throws Exception {
        writeConfig();
        UUID runtimeId = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, new ListCoreRuntimesResponseEx());
                    stubCreate(mm, createResponse(runtimeId));
                })) {
            assertTrue(deploy());
            m = mocked.constructed().get(0);
        }

        assertEquals(expectedSuccess(runtimeId), stdout());
        verify(m, never()).invoke(any(UpdateCoreRuntimeRequest.class),
                eq(UpdateCoreRuntimeMeta.updateCoreRuntime));
        // Create/update no longer touch the generated client methods at all.
        verifyNoInteractions(api);
    }

    @Test
    void keepsPreviousPagingWindow() throws Exception {
        writeConfig();
        AgentArtsClient api = mock(AgentArtsClient.class);

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    stubList(mm, listing());
                    stubCreate(mm, createResponse(UUID.randomUUID()));
                })) {
            deploy();
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<ListCoreRuntimesRequest> captor = ArgumentCaptor.forClass(ListCoreRuntimesRequest.class);
        verify(m).invoke(captor.capture(), eq(ListCoreRuntimesMeta.listCoreRuntimes));
        assertEquals(NAME, captor.getValue().getName());
        assertEquals(ListCoreRuntimesRequest.MatchTypeEnum.EXACT, captor.getValue().getMatchType());
        assertEquals(1, captor.getValue().getOffset());
        assertEquals(10, captor.getValue().getLimit());
    }

    @Test
    void createFailurePrintsErrorAndReturnsFalse() throws Exception {
        writeConfig();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(m, listing());
                    when(m.invoke(any(CreateCoreRuntimeRequest.class), eq(CreateCoreRuntimeMeta.createCoreRuntime)))
                            .thenThrow(new RuntimeException("boom"));
                })) {
            result = deploy();
        }

        assertFalse(result);
        assertEquals(expectedUpToRuntimeStep(), stdout());
        assertEquals("Failed to create runtime: boom\n", stderr());
        assertNull(ConfigOperation.loadConfig().getAgent(NAME).getRuntime().getAgentId());
    }

    @Test
    void updateFailurePrintsErrorAndReturnsFalse() throws Exception {
        writeConfig();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(m, listing(item(NAME, UUID.randomUUID())));
                    when(m.invoke(any(UpdateCoreRuntimeRequest.class), eq(UpdateCoreRuntimeMeta.updateCoreRuntime)))
                            .thenThrow(new RuntimeException("upstream rejected"));
                })) {
            result = deploy();
        }

        assertFalse(result);
        assertEquals(expectedUpToRuntimeStep(), stdout());
        assertEquals("Failed to create runtime: upstream rejected\n", stderr());
    }

    @Test
    void lookupFailurePrintsErrorAndReturnsFalse() throws Exception {
        writeConfig();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> {
                    when(mm.getSyncClient()).thenReturn(api);
                    when(mm.invoke(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes)))
                            .thenThrow(new RuntimeException("list failed"));
                })) {
            result = deploy();
            m = mocked.constructed().get(0);
        }

        assertFalse(result);
        // The lookup now precedes the image step, so nothing of the deploy steps has been printed.
        assertEquals(expectedConfiguration(), stdout());
        assertEquals("Failed to create runtime: list failed\n", stderr());
        verify(m, never()).invoke(any(CreateCoreRuntimeRequest.class),
                eq(CreateCoreRuntimeMeta.createCoreRuntime));
        verify(m, never()).invoke(any(UpdateCoreRuntimeRequest.class),
                eq(UpdateCoreRuntimeMeta.updateCoreRuntime));
        // Create/update no longer touch the generated client methods at all.
        verifyNoInteractions(api);
    }

    @Test
    void existingRuntimeArchIsNormalizedAndOptional() {
        assertNull(DeployOperation.existingRuntimeArch(null));
        assertNull(DeployOperation.existingRuntimeArch(item(NAME, UUID.randomUUID())));
        assertEquals("arm64", DeployOperation.existingRuntimeArch(
                item(NAME, UUID.randomUUID(), CoreRunAgentRuntimeBasic.ArchEnum.ARM64)));
        assertEquals("x86_64", DeployOperation.existingRuntimeArch(
                item(NAME, UUID.randomUUID(), CoreRunAgentRuntimeBasic.ArchEnum.X86_64)));
    }

    @Test
    void imageFollowsTheArchitectureOfAnExistingRuntime() {
        // An update cannot change a runtime's architecture: the image is built for the runtime.
        assertEquals("arm64", DeployOperation.alignArchWithRuntime("x86_64", "arm64"));
        assertTrue(stdout().contains("Warning: the existing runtime uses architecture 'arm64' "
                + "while this deploy targets 'x86_64'; building the image for linux/arm64"), stdout());

        // No warning when both agree or when no runtime exists yet.
        out.reset();
        assertEquals("arm64", DeployOperation.alignArchWithRuntime("arm64", "arm64"));
        assertEquals("x86_64", DeployOperation.alignArchWithRuntime("x86_64", null));
        assertEquals("", stdout());
    }

    @Test
    void explicitPlatformIsKeptOnlyWhenItMatchesTheExistingRuntime() {
        out.reset();
        // Matches the runtime architecture: kept. Conflicts: ignored with a warning. Unset: unset.
        assertEquals("linux/arm64", DeployOperation.platformMatchingRuntime("linux/arm64", "arm64"));
        assertEquals("", stdout());
        assertNull(DeployOperation.platformMatchingRuntime("linux/amd64", "arm64"));
        assertTrue(stdout().contains("Warning: --platform 'linux/amd64' is ignored; building the image "
                + "for linux/arm64 to match the existing runtime."), stdout());
        assertNull(DeployOperation.platformMatchingRuntime(null, "arm64"));
    }

    @Test
    void missingResponseIdIsReportedAsFailure() throws Exception {
        writeConfig();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(m, listing());
                    stubCreate(m, createResponse(null));
                })) {
            result = deploy();
        }

        assertFalse(result);
        assertEquals(expectedUpToRuntimeStep(), stdout());
        assertEquals("", stderr());
    }

    // ---------------------------------------------------- live workload_identity_urn payload (U6)

    /** The URN the service really returns; upstream types the field UUID and cannot parse it. */
    private static final String WORKLOAD_URN =
            "agentIdentity:cn-southwest-2:6cb708a465b6475ab8157e844e5b4e7f:workloadIdentity:"
                    + "workloadIdentityDirectory/default/agent-" + NAME;

    private static String runtimePayload(UUID runtimeId) {
        return "{\"id\":\"" + runtimeId + "\",\"name\":\"" + NAME + "\","
                + "\"workload_identity_urn\":\"" + WORKLOAD_URN + "\",\"arch\":\"arm64\"}";
    }

    @Test
    void createSucceedsWhenTheServiceReturnsAWorkloadIdentityUrn() throws Exception {
        writeConfig();
        UUID runtimeId = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(m, listing());
                    // Deserialize the real service payload rather than hand-building the response: reading it is
                    // the exact step that made `agentarts deploy` exit 1 after creating the runtime server-side.
                    stubCreate(m, JsonUtils.toObject(runtimePayload(runtimeId), CreateCoreRuntimeResponseEx.class));
                })) {
            result = deploy();
        }

        assertTrue(result);
        assertEquals(expectedSuccess(runtimeId), stdout());
        assertEquals("", stderr());
    }

    @Test
    void updateSucceedsWhenTheServiceReturnsAWorkloadIdentityUrn() throws Exception {
        writeConfig();
        UUID runtimeId = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(m, listing(item(NAME, runtimeId)));
                    stubUpdate(m, JsonUtils.toObject(runtimePayload(runtimeId), UpdateCoreRuntimeResponseEx.class));
                })) {
            result = deploy();
        }

        assertTrue(result);
        assertEquals(expectedSuccess(runtimeId), stdout());
        assertEquals("", stderr());
    }
}