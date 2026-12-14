package com.huaweicloud.agentarts.toolkit.commands;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.gateway.GatewayClient;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetResponse;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayTargetResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewayTargetsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewayTargetsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewaysRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewaysResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayTargetResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetResponse;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * Golden-output regression for the gateway command group. The generated client / ControlPlaneClient
 * is mocked, so no network access occurs. Operations whose generated response round-trips the wire
 * losslessly (list/delete gateway, create/show/update/delete target) are routed via
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)} on the generated invokers. stdout/stderr
 * and exit behaviour are asserted versus the legacy {@code GatewayClient} path without requiring
 * byte-identical wire order.
 */
class GatewayCommandTest {

    private static final String GW_ID = "12345678-1234-1234-1234-123456789012";
    private static final String TARGET_ID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    private static final String GW_JSON = "{\"gateway_id\":\"" + GW_ID + "\",\"name\":\"gw\",\"status\":\"ACTIVE\"}";
    private static final String TARGET_JSON = "{\"target\":{\"target_id\":\"" + TARGET_ID + "\",\"name\":\"t\"}}";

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

    /** The exact pretty JSON the legacy printJson(result.getData()) produced for this body. */
    private static String pretty(String json) throws Exception {
        return com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER.readTree(json))
                .replace("\r\n", "\n") + "\n";
    }

    private static ServiceResponseException serviceError(int status, String msg) {
        return new ServiceResponseException(status, "AgentArts.0001", msg, "req-id");
    }

    // ---------------------------------------------------------------- get-gateway

    @Test
    @SuppressWarnings("unchecked")
    void getGatewayPrintsBody() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreGatewayRequest, ShowCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreGatewayInvoker(any(ShowCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreGateway"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(GW_JSON, ShowCoreGatewayResponse.class));
                })) {
            GatewayCommand.GetGateway cmd = new GatewayCommand.GetGateway();
            cmd.gatewayId = GW_ID;
            cmd.run();
        }
        assertEquals(pretty(GW_JSON), stdout());
        assertEquals("", stderr());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getGatewayNotFoundReportsHttpStatus() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreGatewayRequest, ShowCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreGatewayInvoker(any(ShowCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreGateway"), any(SyncInvoker.class)))
                            .thenThrow(serviceError(404, "gateway not found"));
                })) {
            GatewayCommand.GetGateway cmd = new GatewayCommand.GetGateway();
            cmd.gatewayId = GW_ID;
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Error getting gateway (HTTP 404): gateway not found\n", stderr());
        assertEquals("", stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getGatewayConnectionFailureReportsGenericError() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreGatewayRequest, ShowCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreGatewayInvoker(any(ShowCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreGateway"), any(SyncInvoker.class)))
                            .thenThrow(new RuntimeException("boom"));
                })) {
            GatewayCommand.GetGateway cmd = new GatewayCommand.GetGateway();
            cmd.gatewayId = GW_ID;
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Error getting gateway: boom\n", stderr());
    }

    // ---------------------------------------------------------------- list-gateways

    @Test
    @SuppressWarnings("unchecked")
    void listGatewaysPrintsVerbatimBodyAndBindsFilters() throws Exception {
        // The generated ListCoreGatewaysResponse declares gateways/size/total in that order, which
        // matches the live service wire; the fixture uses that order.
        String json = "{\"gateways\":[],\"size\":20,\"total\":0}";
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ListCoreGatewaysRequest, ListCoreGatewaysResponse> invoker = mock(SyncInvoker.class);
        when(api.listCoreGatewaysInvoker(any(ListCoreGatewaysRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> mocked = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ListCoreGateways"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(json, ListCoreGatewaysResponse.class));
                })) {
            GatewayCommand.ListGateways cmd = new GatewayCommand.ListGateways();
            cmd.name = "gw";
            cmd.status = "ACTIVE";
            cmd.limit = 20;
            cmd.offset = 0;
            cmd.run();
            ArgumentCaptor<ListCoreGatewaysRequest> captor = ArgumentCaptor.forClass(ListCoreGatewaysRequest.class);
            Mockito.verify(api).listCoreGatewaysInvoker(captor.capture());
            assertEquals("gw", captor.getValue().getName());
            assertEquals("ACTIVE", captor.getValue().getStatus().getValue());
            assertEquals(20, captor.getValue().getLimit());
        }
        assertEquals(pretty(json), stdout());
    }

    // ---------------------------------------------------------------- create-gateway

    @Test
    @SuppressWarnings("unchecked")
    void createGatewayWithExplicitAgencyPrintsBody() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreGatewayRequest, CreateCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.createCoreGatewayInvoker(any(CreateCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreGateway"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(GW_JSON, CreateCoreGatewayResponse.class));
                })) {
            GatewayCommand.CreateGateway cmd = new GatewayCommand.CreateGateway();
            cmd.name = "gw";
            cmd.agencyName = "my-agency";
            cmd.run();
            ArgumentCaptor<CreateCoreGatewayRequest> captor = ArgumentCaptor.forClass(CreateCoreGatewayRequest.class);
            Mockito.verify(api).createCoreGatewayInvoker(captor.capture());
            assertEquals("my-agency", captor.getValue().getBody().getAgencyName());
            assertEquals("gw", captor.getValue().getBody().getName());
        }
        assertEquals(pretty(GW_JSON), stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createGatewayEnsuresDefaultAgencyWhenNoneGiven() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreGatewayRequest, CreateCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.createCoreGatewayInvoker(any(CreateCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreGateway"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(GW_JSON, CreateCoreGatewayResponse.class));
                });
             MockedConstruction<GatewayClient> iam = mockConstruction(GatewayClient.class,
                     (m, ctx) -> when(m.ensureIamAgency()).thenReturn("AgentArtsCoreGateway"))) {
            GatewayCommand.CreateGateway cmd = new GatewayCommand.CreateGateway();
            cmd.name = "gw";
            cmd.run();
            assertEquals(1, iam.constructed().size());
            Mockito.verify(iam.constructed().get(0)).ensureIamAgency();
            ArgumentCaptor<CreateCoreGatewayRequest> captor = ArgumentCaptor.forClass(CreateCoreGatewayRequest.class);
            Mockito.verify(api).createCoreGatewayInvoker(captor.capture());
            assertEquals("AgentArtsCoreGateway", captor.getValue().getBody().getAgencyName());
        }
        assertEquals(pretty(GW_JSON), stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createGatewayServiceFailureReportsHttpStatus() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreGatewayRequest, CreateCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.createCoreGatewayInvoker(any(CreateCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreGateway"), any(SyncInvoker.class)))
                            .thenThrow(serviceError(400, "bad request"));
                })) {
            GatewayCommand.CreateGateway cmd = new GatewayCommand.CreateGateway();
            cmd.name = "gw";
            cmd.agencyName = "my-agency";
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Error creating gateway (HTTP 400): bad request\n", stderr());
    }

    // ---------------------------------------------------------------- update-gateway

    @Test
    @SuppressWarnings("unchecked")
    void updateGatewayPrintsBody() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<UpdateCoreGatewayRequest, UpdateCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.updateCoreGatewayInvoker(any(UpdateCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("UpdateCoreGateway"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(GW_JSON, UpdateCoreGatewayResponse.class));
                })) {
            GatewayCommand.UpdateGateway cmd = new GatewayCommand.UpdateGateway();
            cmd.gatewayId = GW_ID;
            cmd.description = "updated";
            cmd.run();
        }
        assertEquals(pretty(GW_JSON), stdout());
    }

    @Test
    void updateGatewayWithoutFieldsFails() {
        GatewayCommand.UpdateGateway cmd = new GatewayCommand.UpdateGateway();
        cmd.gatewayId = GW_ID;
        assertThrows(CliSupport.CliFailure.class, cmd::run);
        assertEquals("Error updating gateway: At least one gateway field must be provided for update\n", stderr());
    }

    // ---------------------------------------------------------------- delete-gateway

    @Test
    @SuppressWarnings("unchecked")
    void deleteGatewayEmptyBodyPrintsSuccess() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<DeleteCoreGatewayRequest, DeleteCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreGatewayInvoker(any(DeleteCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("DeleteCoreGateway"), any(SyncInvoker.class)))
                            .thenReturn(new DeleteCoreGatewayResponse());
                })) {
            GatewayCommand.DeleteGateway cmd = new GatewayCommand.DeleteGateway();
            cmd.gatewayId = GW_ID;
            cmd.force = true;
            cmd.run();
        }
        assertEquals("Gateway deleted successfully: " + GW_ID + "\n", stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteGatewayNotFoundReportsHttpStatus() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<DeleteCoreGatewayRequest, DeleteCoreGatewayResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreGatewayInvoker(any(DeleteCoreGatewayRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("DeleteCoreGateway"), any(SyncInvoker.class)))
                            .thenThrow(serviceError(404, "absent"));
                })) {
            GatewayCommand.DeleteGateway cmd = new GatewayCommand.DeleteGateway();
            cmd.gatewayId = GW_ID;
            cmd.force = true;
            assertThrows(CliSupport.CliFailure.class, cmd::run);
        }
        assertEquals("Error deleting gateway (HTTP 404): absent\n", stderr());
    }

    // ---------------------------------------------------------------- targets

    @Test
    @SuppressWarnings("unchecked")
    void createTargetCarriesRawConfigurationsAndPrintsBody() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<CreateCoreGatewayTargetRequest, CreateCoreGatewayTargetResponse> invoker = mock(SyncInvoker.class);
        when(api.createCoreGatewayTargetInvoker(any(CreateCoreGatewayTargetRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> mocked = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("CreateCoreGatewayTarget"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(TARGET_JSON, CreateCoreGatewayTargetResponse.class));
                })) {
            GatewayCommand.CreateTarget cmd = new GatewayCommand.CreateTarget();
            cmd.gatewayId = GW_ID;
            cmd.name = "t";
            cmd.targetConfig = "{\"mcp_server\":{\"url\":\"u\"},\"custom\":\"keep\"}";
            cmd.run();
            ArgumentCaptor<CreateCoreGatewayTargetRequest> captor =
                    ArgumentCaptor.forClass(CreateCoreGatewayTargetRequest.class);
            Mockito.verify(api).createCoreGatewayTargetInvoker(captor.capture());
            String wire = JsonUtils.toJSON(captor.getValue().getBody());
            assertTrue(wire.contains("\"custom\":\"keep\""), wire);
            assertTrue(wire.contains("\"credential_provider_type\":\"none\""), wire);
        }
        assertEquals(pretty(TARGET_JSON), stdout());
    }

    @Test
    void updateTargetWithoutFieldsFails() {
        GatewayCommand.UpdateTarget cmd = new GatewayCommand.UpdateTarget();
        cmd.gatewayId = GW_ID;
        cmd.targetId = TARGET_ID;
        assertThrows(CliSupport.CliFailure.class, cmd::run);
        assertEquals("Error updating gateway target: At least one gateway target field must be provided for update\n",
                stderr());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateTargetPrintsBody() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<UpdateCoreGatewayTargetRequest, UpdateCoreGatewayTargetResponse> invoker = mock(SyncInvoker.class);
        when(api.updateCoreGatewayTargetInvoker(any(UpdateCoreGatewayTargetRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("UpdateCoreGatewayTarget"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(TARGET_JSON, UpdateCoreGatewayTargetResponse.class));
                })) {
            GatewayCommand.UpdateTarget cmd = new GatewayCommand.UpdateTarget();
            cmd.gatewayId = GW_ID;
            cmd.targetId = TARGET_ID;
            cmd.description = "d";
            cmd.run();
        }
        assertEquals(pretty(TARGET_JSON), stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteTargetEmptyBodyPrintsSuccess() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<DeleteCoreGatewayTargetRequest, DeleteCoreGatewayTargetResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreGatewayTargetInvoker(any(DeleteCoreGatewayTargetRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("DeleteCoreGatewayTarget"), any(SyncInvoker.class)))
                            .thenReturn(new DeleteCoreGatewayTargetResponse());
                })) {
            GatewayCommand.DeleteTarget cmd = new GatewayCommand.DeleteTarget();
            cmd.gatewayId = GW_ID;
            cmd.targetId = TARGET_ID;
            cmd.force = true;
            cmd.run();
        }
        assertEquals("Target deleted successfully: " + TARGET_ID + "\n", stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getTargetPrintsVerbatimBody() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ShowCoreGatewayTargetRequest, ShowCoreGatewayTargetResponse> invoker = mock(SyncInvoker.class);
        when(api.showCoreGatewayTargetInvoker(any(ShowCoreGatewayTargetRequest.class))).thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ShowCoreGatewayTarget"), any(SyncInvoker.class)))
                            .thenReturn(JsonUtils.toObject(TARGET_JSON, ShowCoreGatewayTargetResponse.class));
                })) {
            GatewayCommand.GetTarget cmd = new GatewayCommand.GetTarget();
            cmd.gatewayId = GW_ID;
            cmd.targetId = TARGET_ID;
            cmd.run();
        }
        assertEquals(pretty(TARGET_JSON), stdout());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listTargetsPrintsGeneratedBody() throws Exception {
        String json = "{\"targets\":[],\"total\":0,\"size\":20}";
        ListCoreGatewayTargetsResponse parsed =
                JsonUtils.toObject(json, ListCoreGatewayTargetsResponse.class);
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<ListCoreGatewayTargetsRequest, ListCoreGatewayTargetsResponse> invoker =
                mock(SyncInvoker.class);
        when(api.listCoreGatewayTargetsInvoker(any(ListCoreGatewayTargetsRequest.class)))
                .thenReturn(invoker);
        try (MockedConstruction<ControlPlaneClient> ignored = mockConstruction(ControlPlaneClient.class,
                (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    when(m.invoke(eq("ListCoreGatewayTargets"), any(SyncInvoker.class)))
                            .thenReturn(parsed);
                })) {
            GatewayCommand.ListTargets cmd = new GatewayCommand.ListTargets();
            cmd.gatewayId = GW_ID;
            cmd.run();
        }
        assertEquals(pretty(JsonUtils.toJSON(parsed)), stdout());
    }
}