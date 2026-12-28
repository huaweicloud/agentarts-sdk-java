package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreRuntimeResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;
import com.huaweicloud.sdk.core.invoker.SyncInvoker;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Golden-output regression for the destroy command after moving it to the
 * management-plane client built on the generated AgentArts SDK.
 *
 * <p>Asserts stdout/stderr text and return values are unchanged versus the previous implementation.
 * The generated client is mocked, so no network access occurs. The list lookup
 * goes through the generated {@code listCoreRuntimes} invoker (upstream 3.1.227 types
 * {@code workload_identity_urn} as a string), and the delete goes through the generated
 * {@code deleteCoreRuntimeInvoker}; both are routed via
 * {@code ControlPlaneClient.invoke(operation, invoker)}, which applies retry and failure logging on
 * the shared HcClient. The generated client and the helper are stubbed on the mocks.</p>
 */
class DestroyOperationTest {

    private static final String NAME = "demo-agent";
    private static final String REGION = "cn-southwest-2";
    private static final String START_LINE = "Destroying agent '" + NAME + "' in region " + REGION + "...";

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

    private static CoreRunAgentRuntimeBasic item(String name, UUID id) {
        return new CoreRunAgentRuntimeBasic().withId(id).withName(name);
    }

    private static ListCoreRuntimesResponse listing(CoreRunAgentRuntimeBasic... items) {
        return new ListCoreRuntimesResponse().withItems(List.of(items)).withTotal(items.length);
    }

    /** The list lookup goes through the generated invoker + invoke(operation, invoker). */
    @SuppressWarnings("unchecked")
    private static void stubList(AgentArtsClient api, ControlPlaneClient m, ListCoreRuntimesResponse response) {
        SyncInvoker<ListCoreRuntimesRequest, ListCoreRuntimesResponse> invoker = mock(SyncInvoker.class);
        when(api.listCoreRuntimesInvoker(any(ListCoreRuntimesRequest.class))).thenReturn(invoker);
        when(m.invoke(eq("ListCoreRuntimes"), any(SyncInvoker.class))).thenReturn(response);
    }

    /** The delete is routed through the generated invoker + ControlPlaneClient.invoke(operation, invoker). */
    @SuppressWarnings("unchecked")
    private static void stubDelete(ControlPlaneClient m, AgentArtsClient api) {
        SyncInvoker<DeleteCoreRuntimeRequest, DeleteCoreRuntimeResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreRuntimeInvoker(any(DeleteCoreRuntimeRequest.class))).thenReturn(invoker);
        when(m.invoke(eq("DeleteCoreRuntime"), any(SyncInvoker.class))).thenReturn(new DeleteCoreRuntimeResponse());
    }

    @Test
    void destroysExistingAgentWithUnchangedOutput() throws Exception {
        UUID id = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> ignored = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(api, m, listing(item(NAME, id)));
                    stubDelete(m, api);
                })) {
            result = DestroyOperation.destroyAgent(NAME, REGION, false);
        }

        assertTrue(result);
        assertEquals(START_LINE + "\nAgent '" + NAME + "' destroyed successfully.\n", stdout());

        ArgumentCaptor<DeleteCoreRuntimeRequest> captor = ArgumentCaptor.forClass(DeleteCoreRuntimeRequest.class);
        verify(api).deleteCoreRuntimeInvoker(captor.capture());
        assertEquals(id, captor.getValue().getRuntimeId());
    }

    @Test
    void absentAgentIsTreatedAsSuccessAndSkipsDelete() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);

        boolean result;
        try (MockedConstruction<ControlPlaneClient> ignored = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(api, m, listing());
                })) {
            result = DestroyOperation.destroyAgent(NAME, REGION, false);
        }

        assertTrue(result);
        assertEquals(START_LINE + "\nAgent '" + NAME + "' not found (already destroyed).\n", stdout());
        verify(api, never()).deleteCoreRuntimeInvoker(any());
    }

    @Test
    void matchesExactNameOnly() throws Exception {
        UUID wanted = UUID.randomUUID();
        AgentArtsClient api = mock(AgentArtsClient.class);

        try (MockedConstruction<ControlPlaneClient> ignored = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(api, m, listing(item(NAME + "-canary", UUID.randomUUID()), item(NAME, wanted)));
                    stubDelete(m, api);
                })) {
            DestroyOperation.destroyAgent(NAME, REGION, false);
        }

        ArgumentCaptor<DeleteCoreRuntimeRequest> captor = ArgumentCaptor.forClass(DeleteCoreRuntimeRequest.class);
        verify(api).deleteCoreRuntimeInvoker(captor.capture());
        assertEquals(wanted, captor.getValue().getRuntimeId());
    }

    @Test
    void keepsPreviousPagingWindow() throws Exception {
        AgentArtsClient api = mock(AgentArtsClient.class);

        try (MockedConstruction<ControlPlaneClient> mocked = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(api, m, listing());
                })) {
            DestroyOperation.destroyAgent(NAME, REGION, false);
            ArgumentCaptor<ListCoreRuntimesRequest> captor = ArgumentCaptor.forClass(ListCoreRuntimesRequest.class);
            verify(api).listCoreRuntimesInvoker(captor.capture());
            assertEquals(NAME, captor.getValue().getName());
            assertEquals(1, captor.getValue().getOffset());
            assertEquals(10, captor.getValue().getLimit());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void failurePrintsErrorAndRethrows() {
        AgentArtsClient api = mock(AgentArtsClient.class);
        SyncInvoker<DeleteCoreRuntimeRequest, DeleteCoreRuntimeResponse> invoker = mock(SyncInvoker.class);
        when(api.deleteCoreRuntimeInvoker(any(DeleteCoreRuntimeRequest.class))).thenReturn(invoker);

        try (MockedConstruction<ControlPlaneClient> ignored = Mockito.mockConstruction(
                ControlPlaneClient.class, (m, ctx) -> {
                    when(m.getSyncClient()).thenReturn(api);
                    stubList(api, m, listing(item(NAME, UUID.randomUUID())));
                    when(m.invoke(eq("DeleteCoreRuntime"), any(SyncInvoker.class)))
                            .thenThrow(new RuntimeException("boom"));
                })) {
            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> DestroyOperation.destroyAgent(NAME, REGION, false));
            assertEquals("boom", thrown.getMessage());
        }

        assertEquals("Failed to destroy agent '" + NAME + "': boom\n", stderr());
    }
}