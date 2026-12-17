package com.huaweicloud.agentarts.toolkit.commands;

import com.fasterxml.jackson.databind.JsonNode;
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceBodyMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceResponseEx;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceListResponse;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreSpaceResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceRequest;
import com.huaweicloud.sdk.core.exception.ServiceResponseException;
import com.huaweicloud.sdk.core.invoker.SyncInvoker;
import com.huaweicloud.sdk.core.utils.JsonUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * Golden-output regression for the memory command group. ControlPlaneClient is mocked (no network).
 * API-key creation and deletion call the generated invokers via
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}; space show/create/update bind the typed
 * supplements ({@link CoreSpaceResponseEx}/{@link CoreSpaceEx}) whose payload is read via
 * {@code getBody()} and converted into the legacy {@code SpaceInfo} / {@code SpaceListResponse}
 * DTOs, so stdout is unchanged. Space list uses the generated {@code listCoreSpacesInvoker}.
 * Data-plane operations are out of scope.
 */
class MemoryCommandTest {

    private static final String SPACE_ID = "12345678-1234-1234-1234-123456789012";
    private static final String SPACE_JSON =
            "{\"id\":\"" + SPACE_ID + "\",\"name\":\"n\",\"status\":\"ACTIVE\",\"message_ttl_hours\":168}";
    private static final String KEY_JSON = "{\"id\":\"key-id\",\"api_key\":\"secret\"}";

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private PrintStream originalOut;
    private PrintStream originalErr;

    @BeforeEach
    void captureStreams() {
        originalOut = System.out;
        originalErr = System.err;
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreStreams() {
        System.setOut(originalOut);
        System.setErr(originalErr);
    }

    private String stdout() {
        return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private String stderr() {
        return err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static CoreSpaceResponseEx spaceResponse(String json) {
        return new CoreSpaceResponseEx().withBody(JsonUtils.toObject(json, CoreSpaceEx.class));
    }

    private static ListCoreSpacesResponse spaceListResponse(String json) {
        return JsonUtils.toObject(json, ListCoreSpacesResponse.class);
    }

    private static ServiceResponseException serviceError(int status, String msg) {
        return new ServiceResponseException(status, "AgentArts.0001", msg, "req-id");
    }

    /** Same redact + pretty pipeline CliSupport.printJson uses, for an independent JSON golden. */
    private static String printJsonExpected(Object data) throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper =
                com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
        JsonNode redacted = CliSupport.redactSensitiveValues(mapper.valueToTree(data));
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(redacted)
                .replace("\r\n", "\n") + "\n";
    }

    // ---------------------------------------------------------------- create

    @Test
    @SuppressWarnings("unchecked")
    void createSpaceTableOutputAndApiKeyFlow() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreSpaceApiKeyRequest, CreateCoreSpaceApiKeyResponse> keyInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceApiKeyInvoker(any(CreateCoreSpaceApiKeyRequest.class))).thenReturn(keyInvoker);
        try (MockedConstruction<ControlPlaneClient> mocked = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreSpaceApiKey"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(KEY_JSON, CreateCoreSpaceApiKeyResponse.class));
                    when(m.invoke(any(CreateCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.createCoreSpace)))
                            .thenReturn(spaceResponse(SPACE_JSON));
                })) {
            MemoryCommand.Create cmd = new MemoryCommand.Create();
            cmd.name = "n";
            cmd.ttl = 168;
            cmd.publicAccess = true;
            cmd.output = "table";
            cmd.run();
            ArgumentCaptor<CreateCoreSpaceRequest> captor = ArgumentCaptor.forClass(CreateCoreSpaceRequest.class);
            Mockito.verify(mocked.constructed().get(0)).invoke(captor.capture(), eq(CoreSpaceBodyMeta.createCoreSpace));
            assertEquals("key-id", captor.getValue().getBody().getApiKeyId());
            assertEquals(168, captor.getValue().getBody().getMessageTtlHours());
            assertEquals(Boolean.TRUE, captor.getValue().getBody().getNetworkAccess().getPublicAccessEnable());
        }
        assertEquals("Space created successfully!\n  Space ID: " + SPACE_ID + "\n  Status: ACTIVE\n", stdout());
        assertEquals("", stderr());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createSpaceJsonInjectsAndRedactsApiKey() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreSpaceApiKeyRequest, CreateCoreSpaceApiKeyResponse> keyInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceApiKeyInvoker(any(CreateCoreSpaceApiKeyRequest.class))).thenReturn(keyInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreSpaceApiKey"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(KEY_JSON, CreateCoreSpaceApiKeyResponse.class));
                    when(m.invoke(any(CreateCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.createCoreSpace)))
                            .thenReturn(spaceResponse(SPACE_JSON));
                })) {
            MemoryCommand.Create cmd = new MemoryCommand.Create();
            cmd.name = "n";
            cmd.ttl = 168;
            cmd.publicAccess = true;
            cmd.output = "json";
            cmd.run();
        }
        SpaceInfo expected = com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER.convertValue(
                Map.of("id", SPACE_ID, "name", "n", "status", "ACTIVE", "message_ttl_hours", 168), SpaceInfo.class);
        expected.setApiKey("secret");
        expected.setApiKeyId("key-id");
        assertEquals(printJsonExpected(expected), stdout());
        assertTrue(stdout().contains("[REDACTED]"), stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createSpaceFailureReportsError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreSpaceApiKeyRequest, CreateCoreSpaceApiKeyResponse> keyInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceApiKeyInvoker(any(CreateCoreSpaceApiKeyRequest.class))).thenReturn(keyInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreSpaceApiKey"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(KEY_JSON, CreateCoreSpaceApiKeyResponse.class));
                    when(m.invoke(any(CreateCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.createCoreSpace)))
                            .thenThrow(serviceError(400, "bad space"));
                })) {
            MemoryCommand.Create cmd = new MemoryCommand.Create();
            cmd.name = "n";
            cmd.ttl = 168;
            cmd.output = "table";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to create memory space: bad space\n", stderr());
    }

    // ---------------------------------------------------------------- get

    @Test
    void getSpaceTableOutput() {
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> when(m.invoke(any(ShowCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.showCoreSpace)))
                        .thenReturn(spaceResponse(SPACE_JSON)))) {
            MemoryCommand.Get cmd = new MemoryCommand.Get();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            cmd.run();
        }
        assertEquals("Space Details\n  Space ID: " + SPACE_ID + "\n  Status: ACTIVE\n  Message TTL: 168 hours\n",
                stdout());
    }

    @Test
    void getSpaceNotFoundReportsError() {
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> when(m.invoke(any(ShowCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.showCoreSpace)))
                        .thenThrow(serviceError(404, "absent")))) {
            MemoryCommand.Get cmd = new MemoryCommand.Get();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to get memory space: absent\n", stderr());
    }

    // ---------------------------------------------------------------- list

    @Test
    @SuppressWarnings("unchecked")
    void listSpacesTableOutput() {
        String json = "{\"spaces\":[{\"id\":\"" + SPACE_ID + "\",\"status\":\"ACTIVE\","
                + "\"created_at\":\"2026-10-27T16:07:43.304527+08:00\"}],\"total\":1,\"size\":20,\"offset\":0}";
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ListCoreSpacesRequest, ListCoreSpacesResponse> listInvoker = mock(SyncInvoker.class);
        when(api.listCoreSpacesInvoker(any(ListCoreSpacesRequest.class))).thenReturn(listInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ListCoreSpaces"), any(SyncInvoker.class)))
                            .thenReturn(spaceListResponse(json));
                })) {
            MemoryCommand.List cmd = new MemoryCommand.List();
            cmd.limit = 20;
            cmd.offset = 0;
            cmd.output = "table";
            cmd.run();
        }
        assertEquals("Spaces (Total: 1)\n  " + SPACE_ID + "  ACTIVE\n", stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSpacesJsonOutputReportsTheRequestedOffset() throws Exception {
        // The generated list model has no offset field; the legacy JSON output carried it.
        String json = "{\"spaces\":[],\"total\":0,\"size\":20,\"offset\":20}";
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ListCoreSpacesRequest, ListCoreSpacesResponse> listInvoker = mock(SyncInvoker.class);
        when(api.listCoreSpacesInvoker(any(ListCoreSpacesRequest.class))).thenReturn(listInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ListCoreSpaces"), any(SyncInvoker.class)))
                            .thenReturn(spaceListResponse(json));
                })) {
            MemoryCommand.List cmd = new MemoryCommand.List();
            cmd.limit = 20;
            cmd.offset = 20;
            cmd.output = "json";
            cmd.run();
        }
        SpaceListResponse printed = com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER
                .readValue(stdout(), SpaceListResponse.class);
        assertEquals(20, printed.getOffset());
        assertEquals(20, printed.getLimit());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSpacesFailureReportsError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ListCoreSpacesRequest, ListCoreSpacesResponse> listInvoker = mock(SyncInvoker.class);
        when(api.listCoreSpacesInvoker(any(ListCoreSpacesRequest.class))).thenReturn(listInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ListCoreSpaces"), any(SyncInvoker.class)))
                            .thenThrow(new RuntimeException("boom"));
                })) {
            MemoryCommand.List cmd = new MemoryCommand.List();
            cmd.output = "table";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to list memory spaces: boom\n", stderr());
    }

    // ---------------------------------------------------------------- update

    @Test
    void updateSpaceTableOutput() {
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> when(m.invoke(any(UpdateCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.updateCoreSpace)))
                        .thenReturn(spaceResponse(SPACE_JSON)))) {
            MemoryCommand.Update cmd = new MemoryCommand.Update();
            cmd.spaceId = SPACE_ID;
            cmd.ttl = 336;
            cmd.output = "table";
            cmd.run();
        }
        assertEquals("Space updated successfully!\n  Space ID: " + SPACE_ID + "\n", stdout());
    }

    @Test
    void updateSpaceFailureReportsError() {
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> when(m.invoke(any(UpdateCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.updateCoreSpace)))
                        .thenThrow(serviceError(404, "absent")))) {
            MemoryCommand.Update cmd = new MemoryCommand.Update();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to update memory space: absent\n", stderr());
    }

    // ---------------------------------------------------------------- delete

    @Test
    @SuppressWarnings("unchecked")
    void deleteSpaceUsesGeneratedInvokerAndPrintsSuccess() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<DeleteCoreSpaceRequest, DeleteCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreSpaceInvoker(any(DeleteCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("DeleteCoreSpace"), any(SyncInvoker.class)))
                            .thenReturn(new DeleteCoreSpaceResponse());
                })) {
            MemoryCommand.Delete cmd = new MemoryCommand.Delete();
            cmd.spaceId = SPACE_ID;
            cmd.force = true;
            cmd.run();
        }
        assertEquals("Space deleted successfully!\n  Space ID: " + SPACE_ID + "\n", stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteSpaceFailureReportsError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<DeleteCoreSpaceRequest, DeleteCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreSpaceInvoker(any(DeleteCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("DeleteCoreSpace"), any(SyncInvoker.class)))
                            .thenThrow(serviceError(404, "absent"));
                })) {
            MemoryCommand.Delete cmd = new MemoryCommand.Delete();
            cmd.spaceId = SPACE_ID;
            cmd.force = true;
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to delete memory space: absent\n", stderr());
    }

    // ---------------------------------------------------------------- status

    @Test
    void statusTableOutputComputesHealth() {
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> when(m.invoke(any(ShowCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.showCoreSpace)))
                        .thenReturn(spaceResponse(SPACE_JSON)))) {
            MemoryCommand.Status cmd = new MemoryCommand.Status();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            cmd.run();
        }
        assertEquals("Memory Space Status\n  Space ID: " + SPACE_ID + "\n  Status: ACTIVE\n  Health: healthy\n",
                stdout());
    }

    @Test
    void statusFailureReportsError() {
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> when(m.invoke(any(ShowCoreSpaceRequest.class), eq(CoreSpaceBodyMeta.showCoreSpace)))
                        .thenThrow(new RuntimeException("boom")))) {
            MemoryCommand.Status cmd = new MemoryCommand.Status();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to get memory space status: boom\n", stderr());
    }

    // ---------------------------------------------------------------- wire fidelity (live-service shapes)

    /**
     * The supplemented payload converted to the legacy DTO must render exactly like the legacy flat
     * parsing, including explicit nulls inside the free-form strategy steps. Uses a representative
     * live ShowCoreSpace wire.
     */
    @Test
    void spaceSupplementConversionMatchesLegacyDtoParsing() throws Exception {
        String wire = "{\"id\":\"" + SPACE_ID + "\",\"name\":\"n\",\"description\":null,\"message_ttl_hours\":2160,"
                + "\"memory_extract_enabled\":true,\"memory_extract_idle_seconds\":10,"
                + "\"memory_strategies_builtin\":[{\"id\":\"00000000-0000-0000-0000-000000000001\","
                + "\"name\":\"Semantic Memory\",\"type\":\"semantic\",\"steps\":[{\"step_order\":1,"
                + "\"step_type\":\"extraction\",\"isolation_level\":null,\"instruction\":\"extract\"},"
                + "{\"step_order\":2,\"step_type\":null,\"isolation_level\":null,\"output_schema\":\"schema\"}]}],"
                + "\"public_access\":{\"domain_name\":\"memory.example.com\",\"ip\":\"1.2.3.4\"},"
                + "\"api_key\":{\"id\":\"key-id\",\"masked_key\":\"sk-***\"},\"status\":\"running\","
                + "\"created_at\":\"2026-10-27T16:07:43.304527+08:00\",\"updated_at\":\"2026-10-27T18:06:55.024645+08:00\"}";
        com.fasterxml.jackson.databind.ObjectMapper mapper =
                com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;
        SpaceInfo legacy = mapper.treeToValue(mapper.readTree(wire), SpaceInfo.class);
        CoreSpaceEx supplemented = JsonUtils.toObject(wire, CoreSpaceEx.class);
        SpaceInfo converted = mapper.convertValue(supplemented, SpaceInfo.class);

        assertEquals(printJsonExpected(legacy), printJsonExpected(converted));
    }

    /** The generated list path must keep the real message_ttl_hours (3.1.226 declares it). */
    @Test
    void generatedSpaceListPreservesMessageTtlHours() {
        String wire = "{\"spaces\":[{\"id\":\"" + SPACE_ID + "\",\"status\":\"running\","
                + "\"message_ttl_hours\":2160,\"message_ttl_days\":90}],\"size\":1,\"total\":1}";
        ListCoreSpacesResponse response = JsonUtils.toObject(wire, ListCoreSpacesResponse.class);
        SpaceListResponse dto = com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER
                .convertValue(response, SpaceListResponse.class);

        assertEquals(2160, dto.getItems().get(0).getMessageTtlHours());
        assertEquals(1, dto.getTotal());
    }
}