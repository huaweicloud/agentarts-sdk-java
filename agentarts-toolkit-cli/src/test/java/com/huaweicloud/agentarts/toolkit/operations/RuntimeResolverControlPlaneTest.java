package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRuntimeAccessEndpointMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRuntimeAccessEndpointResponse;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfig;
import com.huaweicloud.agentarts.sdk.core.config.AgentArtsConfigList;
import com.huaweicloud.agentarts.sdk.core.config.BaseConfig;
import com.huaweicloud.agentarts.sdk.core.config.RuntimeConfig;
import com.huaweicloud.agentarts.sdk.service.runtime.RuntimeClient;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeRequest;
import com.huaweicloud.sdk.core.invoker.SyncInvoker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Golden-output regression for runtime access-endpoint discovery after migrating it to the raw
 * control-plane channel.
 *
 * <p>Discovery prints nothing, so the golden contract here is the returned client's data-plane
 * endpoint plus the exact exception messages on the not-found/failure branches. The lookup order
 * (agentId → agentName → configKey) and the paging window must stay identical to the previous implementation.</p>
 *
 * <p>The list lookup goes through the generated {@code listCoreRuntimes} invoker (upstream 3.1.227
 * types {@code workload_identity_urn} as a string), routed via
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}; {@code access_endpoint} is still read
 * through the temporary {@link CoreRuntimeAccessEndpointResponse} supplement via
 * {@code ControlPlaneClient.invoke(request, meta)}, because the generated nested model does not
 * declare the {@code version_detail.invoke_config.access_endpoint} location. Both apply retry plus
 * failure logging. The generated client and the helper are stubbed on mocks; no network access
 * occurs.</p>
 */
class RuntimeResolverControlPlaneTest {

    private static final String NAME = "demo-agent";
    private static final String REGION = "cn-southwest-2";
    private static final String ENDPOINT = "demo-agent.agentarts.cn-southwest-2.myhuaweicloud.com";
    private static final String NO_ENDPOINT_MESSAGE =
            "No runtime data endpoint configured and access endpoint discovery failed";

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private PrintStream originalOut;
    private PrintStream originalErr;
    private String originalUserDir;
    private String originalDataEndpoint;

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
        // Force the discovery branch: no data endpoint from env/property.
        originalDataEndpoint = System.getProperty(Constants.ENV_AGENTARTS_RUNTIME_DATA_ENDPOINT);
        System.clearProperty(Constants.ENV_AGENTARTS_RUNTIME_DATA_ENDPOINT);
    }

    @AfterEach
    void restore() {
        System.setOut(originalOut);
        System.setErr(originalErr);
        if (originalUserDir != null) {
            System.setProperty("user.dir", originalUserDir);
        }
        if (originalDataEndpoint != null) {
            System.setProperty(Constants.ENV_AGENTARTS_RUNTIME_DATA_ENDPOINT, originalDataEndpoint);
        }
        ConfigOperation.clearConfigFileOverride();
    }

    private String stdout() {
        return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private String stderr() {
        return err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private void writeConfig(String agentId) {
        BaseConfig base = new BaseConfig();
        base.setName(NAME);
        base.setRegion(REGION);

        RuntimeConfig runtime = new RuntimeConfig();
        runtime.setAgentId(agentId);

        AgentArtsConfig agent = new AgentArtsConfig();
        agent.setBase(base);
        agent.setRuntime(runtime);

        AgentArtsConfigList config = new AgentArtsConfigList();
        config.addAgent(NAME, agent);
        config.setDefaultAgent(NAME);
        ConfigOperation.saveConfig(config);
    }

    private static CoreRuntimeAccessEndpointResponse endpointResponse(String accessEndpoint) {
        return new CoreRuntimeAccessEndpointResponse().withVersionDetail(
                new CoreRuntimeAccessEndpointResponse.VersionDetail().withInvokeConfig(
                        new CoreRuntimeAccessEndpointResponse.InvokeConfig().withAccessEndpoint(accessEndpoint)));
    }

    private static ListCoreRuntimesResponse listing(CoreRunAgentRuntimeBasic... items) {
        return new ListCoreRuntimesResponse().withItems(List.of(items)).withTotal(items.length);
    }

    private static CoreRunAgentRuntimeBasic item(String name, UUID id) {
        return new CoreRunAgentRuntimeBasic().withId(id).withName(name);
    }

    /** The list lookup goes through the generated invoker + invoke(operation, invoker). */
    @SuppressWarnings("unchecked")
    private static void stubList(AgentArtsClient api, ControlPlaneClient m, ListCoreRuntimesResponse listing) {
        SyncInvoker<ListCoreRuntimesRequest, ListCoreRuntimesResponse> invoker = mock(SyncInvoker.class);
        when(api.listCoreRuntimesInvoker(any(ListCoreRuntimesRequest.class))).thenReturn(invoker);
        when(m.invoke(eq("ListCoreRuntimes"), any(SyncInvoker.class))).thenReturn(listing);
    }

    /** The mocked generated client handed to the ControlPlaneClient under test. */
    private static AgentArtsClient api() {
        return mock(AgentArtsClient.class);
    }

    /** The endpoint read goes through ControlPlaneClient.invoke(request, meta); stub the req def. */
    private static void stubReads(AgentArtsClient api, ControlPlaneClient m, ListCoreRuntimesResponse listing,
                                  String accessEndpoint) {
        when(m.getSyncClient()).thenReturn(api);
        stubList(api, m, listing);
        when(m.invoke(any(ShowCoreRuntimeRequest.class),
                eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint)))
                .thenReturn(endpointResponse(accessEndpoint));
    }

    /** RuntimeClient keeps the override private; read it only to assert the golden result. */
    private static String dataEndpointOf(RuntimeClient client) throws Exception {
        Field field = RuntimeClient.class.getDeclaredField("dataEndpointOverride");
        field.setAccessible(true);
        return (String) field.get(client);
    }

    @Test
    void discoversByAgentIdWithoutListing() throws Exception {
        UUID agentId = UUID.randomUUID();
        writeConfig(agentId.toString());

        RuntimeClient client;
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> stubReads(api(), mm, listing(), ENDPOINT))) {
            client = RuntimeResolver.resolve(NAME, REGION, true, "bearer-token");
            m = mocked.constructed().get(0);
        }

        assertNotNull(client);
        assertEquals(ENDPOINT, dataEndpointOf(client));
        assertEquals("", stdout());
        assertEquals("", stderr());
        verify(m.getSyncClient(), never()).listCoreRuntimesInvoker(any(ListCoreRuntimesRequest.class));

        ArgumentCaptor<ShowCoreRuntimeRequest> captor = ArgumentCaptor.forClass(ShowCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(),
                eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint));
        assertEquals(agentId, captor.getValue().getRuntimeId());
    }

    @Test
    void fallsBackToAgentNameWhenNoAgentId() throws Exception {
        writeConfig(null);
        UUID runtimeId = UUID.randomUUID();

        RuntimeClient client;
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> stubReads(api(), mm, listing(item(NAME, runtimeId)), ENDPOINT))) {
            client = RuntimeResolver.resolve(NAME, REGION, true, "bearer-token");
            m = mocked.constructed().get(0);
        }

        assertEquals(ENDPOINT, dataEndpointOf(client));

        ArgumentCaptor<ListCoreRuntimesRequest> listCaptor = ArgumentCaptor.forClass(ListCoreRuntimesRequest.class);
        verify(m.getSyncClient()).listCoreRuntimesInvoker(listCaptor.capture());
        assertEquals(NAME, listCaptor.getValue().getName());
        assertEquals(1, listCaptor.getValue().getOffset());
        assertEquals(10, listCaptor.getValue().getLimit());

        ArgumentCaptor<ShowCoreRuntimeRequest> showCaptor = ArgumentCaptor.forClass(ShowCoreRuntimeRequest.class);
        verify(m).invoke(showCaptor.capture(),
                eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint));
        assertEquals(runtimeId, showCaptor.getValue().getRuntimeId());
    }

    @Test
    void fallsBackToConfigKeyWhenAgentNameIsAbsent() throws Exception {
        writeConfig(null);
        UUID runtimeId = UUID.randomUUID();

        RuntimeClient client;
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> stubReads(api(), mm, listing(item(NAME, runtimeId)), ENDPOINT))) {
            client = RuntimeResolver.resolve(null, REGION, true, "bearer-token");
            m = mocked.constructed().get(0);
        }

        assertEquals(ENDPOINT, dataEndpointOf(client));
        ArgumentCaptor<ListCoreRuntimesRequest> captor = ArgumentCaptor.forClass(ListCoreRuntimesRequest.class);
        verify(m.getSyncClient()).listCoreRuntimesInvoker(captor.capture());
        assertEquals(NAME, captor.getValue().getName());
    }

    @Test
    void matchesExactNameOnly() throws Exception {
        writeConfig(null);
        UUID wanted = UUID.randomUUID();

        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class,
                (mm, ctx) -> stubReads(api(), mm, listing(item(NAME + "-canary", UUID.randomUUID()), item(NAME, wanted)),
                        ENDPOINT))) {
            RuntimeResolver.resolve(NAME, REGION, true, "bearer-token");
            m = mocked.constructed().get(0);
        }

        ArgumentCaptor<ShowCoreRuntimeRequest> captor = ArgumentCaptor.forClass(ShowCoreRuntimeRequest.class);
        verify(m).invoke(captor.capture(),
                eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint));
        assertEquals(wanted, captor.getValue().getRuntimeId());
    }

    @Test
    void notFoundKeepsTheSameFailureMessage() {
        writeConfig(null);
        ControlPlaneClient m;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> stubReads(api(), mm, listing(), ENDPOINT))) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> RuntimeResolver.resolve(NAME, REGION, true, "bearer-token"));
            assertEquals(NO_ENDPOINT_MESSAGE, thrown.getMessage());
            m = mocked.constructed().get(0);
        }

        assertEquals("", stdout());
        assertEquals("", stderr());
        verify(m, never()).invoke(any(ShowCoreRuntimeRequest.class),
                eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint));
    }

    @Test
    void nullItemsKeepsTheSameFailureMessage() {
        writeConfig(null);
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> stubReads(api(), mm, new ListCoreRuntimesResponse(), ENDPOINT))) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> RuntimeResolver.resolve(NAME, REGION, true, "bearer-token"));
            assertEquals(NO_ENDPOINT_MESSAGE, thrown.getMessage());
        }
    }

    @Test
    void missingAccessEndpointKeepsTheSameFailureMessage() {
        writeConfig(UUID.randomUUID().toString());
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> when(m.invoke(any(ShowCoreRuntimeRequest.class),
                        eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint)))
                        .thenReturn(new CoreRuntimeAccessEndpointResponse()))) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> RuntimeResolver.resolve(NAME, REGION, true, "bearer-token"));
            assertEquals(NO_ENDPOINT_MESSAGE, thrown.getMessage());
        }
    }

    @Test
    void blankAccessEndpointKeepsTheSameFailureMessage() {
        writeConfig(UUID.randomUUID().toString());
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (mm, ctx) -> stubReads(api(), mm, listing(), ""))) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> RuntimeResolver.resolve(NAME, REGION, true, "bearer-token"));
            assertEquals(NO_ENDPOINT_MESSAGE, thrown.getMessage());
        }
    }

    @Test
    void discoveryFailurePropagatesUnchanged() {
        writeConfig(UUID.randomUUID().toString());
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> when(m.invoke(any(ShowCoreRuntimeRequest.class),
                        eq(CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint)))
                        .thenThrow(new RuntimeException("show failed")))) {
            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> RuntimeResolver.resolve(NAME, REGION, true, "bearer-token"));
            assertEquals("show failed", thrown.getMessage());
        }
    }

    @Test
    void explicitDataEndpointSkipsControlPlaneEntirely() throws Exception {
        writeConfig(UUID.randomUUID().toString());

        RuntimeClient client;
        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class)) {
            client = RuntimeResolver.resolve(NAME, REGION, true, "bearer-token", "https://explicit.example.com");
            assertEquals(0, mocked.constructed().size());
        }

        assertEquals("https://explicit.example.com", dataEndpointOf(client));
    }

    @Test
    void nonIamWithoutBearerTokenStillFailsClosed() {
        writeConfig(UUID.randomUUID().toString());

        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class)) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> RuntimeResolver.resolve(NAME, REGION, true, null));
            assertEquals("Bearer token is required for non-IAM or unknown authentication", thrown.getMessage());
            assertEquals(0, mocked.constructed().size());
        }
    }
}