package com.huaweicloud.agentarts.toolkit.commands;

import com.fasterxml.jackson.databind.JsonNode;
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceListResponse;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceResponse;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreSpaceResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceResponse;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * Golden-output regression for the memory command group. ControlPlaneClient is mocked (no network).
 * Every operation calls the generated invokers via
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}. The generated space show/create/update
 * responses (flat space fields, no {@code body} wrapper) are converted into the legacy
 * {@code SpaceInfo} / {@code SpaceListResponse} DTOs, so stdout keeps its shape; explicit wire nulls
 * and undeclared keys inside the typed sub-models are not preserved. Space list uses the generated
 * {@code listCoreSpacesInvoker}. Data-plane operations are out of scope.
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
    void createSpaceTableOutputAndApiKeyFlow() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreSpaceApiKeyRequest, CreateCoreSpaceApiKeyResponse> keyInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceApiKeyInvoker(any(CreateCoreSpaceApiKeyRequest.class))).thenReturn(keyInvoker);
        SyncInvoker<CreateCoreSpaceRequest, CreateCoreSpaceResponse> spaceInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceInvoker(any(CreateCoreSpaceRequest.class))).thenReturn(spaceInvoker);
        try (MockedConstruction<ControlPlaneClient> mocked = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreSpaceApiKey"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(KEY_JSON, CreateCoreSpaceApiKeyResponse.class));
                    when(m.invoke(eq("CreateCoreSpace"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(SPACE_JSON, CreateCoreSpaceResponse.class));
                })) {
            MemoryCommand.Create cmd = new MemoryCommand.Create();
            cmd.name = "n";
            cmd.ttl = 168;
            cmd.publicAccess = true;
            cmd.output = "table";
            cmd.run();
            ArgumentCaptor<CreateCoreSpaceRequest> captor = ArgumentCaptor.forClass(CreateCoreSpaceRequest.class);
            Mockito.verify(api).createCoreSpaceInvoker(captor.capture());
            assertEquals("key-id", captor.getValue().getBody().getApiKeyId());
            assertEquals(168, captor.getValue().getBody().getMessageTtlHours());
            assertEquals(Boolean.TRUE, captor.getValue().getBody().getNetworkAccess().getPublicAccessEnable());
        }
        assertEquals("Space created successfully!\n  Space ID: " + SPACE_ID + "\n  Status: ACTIVE\n", stdout());
        assertEquals("", stderr());
    }

    @Test
    void createSpaceJsonInjectsAndRedactsApiKey() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreSpaceApiKeyRequest, CreateCoreSpaceApiKeyResponse> keyInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceApiKeyInvoker(any(CreateCoreSpaceApiKeyRequest.class))).thenReturn(keyInvoker);
        SyncInvoker<CreateCoreSpaceRequest, CreateCoreSpaceResponse> spaceInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceInvoker(any(CreateCoreSpaceRequest.class))).thenReturn(spaceInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreSpaceApiKey"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(KEY_JSON, CreateCoreSpaceApiKeyResponse.class));
                    when(m.invoke(eq("CreateCoreSpace"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(SPACE_JSON, CreateCoreSpaceResponse.class));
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
    void createSpaceFailureReportsError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreSpaceApiKeyRequest, CreateCoreSpaceApiKeyResponse> keyInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceApiKeyInvoker(any(CreateCoreSpaceApiKeyRequest.class))).thenReturn(keyInvoker);
        SyncInvoker<CreateCoreSpaceRequest, CreateCoreSpaceResponse> spaceInvoker = mock(SyncInvoker.class);
        when(api.createCoreSpaceInvoker(any(CreateCoreSpaceRequest.class))).thenReturn(spaceInvoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreSpaceApiKey"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(KEY_JSON, CreateCoreSpaceApiKeyResponse.class));
                    when(m.invoke(eq("CreateCoreSpace"), any(SyncInvoker.class)))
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
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreSpaceRequest, ShowCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreSpaceInvoker(any(ShowCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreSpace"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(SPACE_JSON, ShowCoreSpaceResponse.class));
                })) {
            MemoryCommand.Get cmd = new MemoryCommand.Get();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            cmd.run();
            ArgumentCaptor<ShowCoreSpaceRequest> captor = ArgumentCaptor.forClass(ShowCoreSpaceRequest.class);
            Mockito.verify(api).showCoreSpaceInvoker(captor.capture());
            assertEquals(SPACE_ID, captor.getValue().getSpaceId().toString());
        }
        assertEquals("Space Details\n  Space ID: " + SPACE_ID + "\n  Status: ACTIVE\n  Message TTL: 168 hours\n",
                stdout());
    }

    @Test
    void getSpaceNotFoundReportsError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreSpaceRequest, ShowCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreSpaceInvoker(any(ShowCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreSpace"), any(SyncInvoker.class)))
                            .thenThrow(serviceError(404, "absent"));
                })) {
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
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<UpdateCoreSpaceRequest, UpdateCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.updateCoreSpaceInvoker(any(UpdateCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("UpdateCoreSpace"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(SPACE_JSON, UpdateCoreSpaceResponse.class));
                })) {
            MemoryCommand.Update cmd = new MemoryCommand.Update();
            cmd.spaceId = SPACE_ID;
            cmd.ttl = 336;
            cmd.output = "table";
            cmd.run();
            ArgumentCaptor<UpdateCoreSpaceRequest> captor = ArgumentCaptor.forClass(UpdateCoreSpaceRequest.class);
            Mockito.verify(api).updateCoreSpaceInvoker(captor.capture());
            assertEquals(SPACE_ID, captor.getValue().getSpaceId().toString());
            assertEquals(336, captor.getValue().getBody().getMessageTtlHours());
        }
        assertEquals("Space updated successfully!\n  Space ID: " + SPACE_ID + "\n", stdout());
    }

    @Test
    void updateSpaceFailureReportsError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<UpdateCoreSpaceRequest, UpdateCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.updateCoreSpaceInvoker(any(UpdateCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("UpdateCoreSpace"), any(SyncInvoker.class)))
                            .thenThrow(serviceError(404, "absent"));
                })) {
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
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreSpaceRequest, ShowCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreSpaceInvoker(any(ShowCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreSpace"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(SPACE_JSON, ShowCoreSpaceResponse.class));
                })) {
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
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreSpaceRequest, ShowCoreSpaceResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreSpaceInvoker(any(ShowCoreSpaceRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreSpace"), any(SyncInvoker.class)))
                            .thenThrow(new RuntimeException("boom"));
                })) {
            MemoryCommand.Status cmd = new MemoryCommand.Status();
            cmd.spaceId = SPACE_ID;
            cmd.output = "table";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Failed to get memory space status: boom\n", stderr());
    }

    // ---------------------------------------------------------------- wire fidelity (live-service shapes)

    /**
     * Representative flat ShowCoreSpace wire (live service): explicit nulls inside the strategy steps
     * and free-form public_access/api_key maps.
     */
    private static final String LIVE_SPACE_WIRE = "{\"id\":\"" + SPACE_ID + "\",\"name\":\"n\",\"description\":null,"
            + "\"message_ttl_hours\":2160,\"memory_extract_enabled\":true,\"memory_extract_idle_seconds\":10,"
            + "\"memory_strategies_builtin\":[{\"id\":\"00000000-0000-0000-0000-000000000001\","
            + "\"name\":\"Semantic Memory\",\"type\":\"semantic\",\"steps\":[{\"step_order\":1,"
            + "\"step_type\":\"extraction\",\"isolation_level\":null,\"instruction\":\"extract\"},"
            + "{\"step_order\":2,\"step_type\":null,\"isolation_level\":null,\"output_schema\":\"schema\"}]}],"
            + "\"public_access\":{\"domain_name\":\"memory.example.com\",\"ip\":\"1.2.3.4\"},"
            + "\"api_key\":{\"id\":\"key-id\",\"masked_key\":\"sk-***\"},\"status\":\"running\","
            + "\"created_at\":\"2026-10-27T16:07:43.304527+08:00\",\"updated_at\":\"2026-10-27T18:06:55.024645+08:00\"}";

    /**
     * The generated response converted to the legacy DTO keeps every space field, the timestamp text
     * and the sub-objects the generated model declares; the explicit wire nulls inside the typed
     * strategy steps are not preserved (the response is read as generated, no compensation).
     */
    @Test
    @SuppressWarnings("unchecked")
    void generatedSpaceResponseConvertsToTheLegacyDto() {
        ShowCoreSpaceResponse response = JsonUtils.toObject(LIVE_SPACE_WIRE, ShowCoreSpaceResponse.class);

        SpaceInfo space = CliSupport.convertUpstream(response, SpaceInfo.class);

        assertEquals(SPACE_ID, space.getId());
        assertEquals("n", space.getName());
        assertNull(space.getDescription());
        assertEquals(2160, space.getMessageTtlHours());
        assertTrue(space.isMemoryExtractEnabled());
        assertEquals(Integer.valueOf(10), space.getMemoryExtractIdleSeconds());
        assertEquals("running", space.getStatus());
        assertEquals("2026-10-27T16:07:43.304527+08:00", space.getCreatedAt());
        assertEquals("2026-10-27T18:06:55.024645+08:00", space.getUpdatedAt());
        assertEquals("memory.example.com", space.getPublicAccess().get("domain_name"));
        assertEquals("1.2.3.4", space.getPublicAccess().get("ip"));
        assertEquals("sk-***", ((Map<String, Object>) space.getApiKey()).get("masked_key"));

        assertEquals(1, space.getMemoryStrategiesBuiltin().size());
        List<Map<String, Object>> steps = (List<Map<String, Object>>) space.getMemoryStrategiesBuiltin().get(0)
                .get("steps");
        assertEquals(2, steps.size());
        assertEquals("extraction", steps.get(0).get("step_type"));
        assertEquals("extract", steps.get(0).get("instruction"));
        // The explicit wire nulls are dropped by the generated typed step model.
        assertFalse(steps.get(0).containsKey("isolation_level"), steps.get(0).toString());
        assertEquals("schema", steps.get(1).get("output_schema"));
        assertFalse(steps.get(1).containsKey("step_type"), steps.get(1).toString());
        assertFalse(steps.get(1).containsKey("isolation_level"), steps.get(1).toString());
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
