package com.huaweicloud.agentarts.sdk.controlplane;

import com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.ListCoreRuntimesResponseEx;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsAsyncClient;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsMeta;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;
import com.huaweicloud.sdk.core.HcClient;
import com.huaweicloud.sdk.core.auth.BasicCredentials;
import com.huaweicloud.sdk.core.auth.ICredentialProvider;
import com.huaweicloud.sdk.core.exception.CallTimeoutException;
import com.huaweicloud.sdk.core.exception.ConnectionException;
import com.huaweicloud.sdk.core.exception.ConnectionTimeoutException;
import com.huaweicloud.sdk.core.exception.SdkException;
import com.huaweicloud.sdk.core.exception.ServiceResponseException;
import com.huaweicloud.sdk.core.exception.SslHandShakeException;
import com.huaweicloud.sdk.core.exchange.SdkExchange;
import com.huaweicloud.sdk.core.invoker.SyncInvoker;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the management-plane client built on the generated AgentArts SDK.
 *
 * <p>A project id is supplied so the upstream credential chain does not call IAM
 * during client construction; no network access is required.</p>
 */
class ControlPlaneClientTest {

    private static final String REGION = "cn-southwest-2";
    private static final String EXPECTED_ENDPOINT = "https://agentarts.cn-southwest-2.myhuaweicloud.com";

    private static ICredentialProvider testProvider() {
        return () -> new BasicCredentials()
                .withAk("unit-test-ak")
                .withSk("unit-test-sk")
                .withProjectId("unit-test-project");
    }

    private static ControlPlaneClient newClient() {
        return new ControlPlaneClient(REGION, false, testProvider());
    }

    @Test
    void resolvesRegionAndEndpoint() {
        ControlPlaneClient cp = newClient();
        assertEquals(REGION, cp.getRegion());
        assertEquals(EXPECTED_ENDPOINT, cp.getEndpoint());
    }

    @Test
    void exposesGeneratedClients() {
        ControlPlaneClient cp = newClient();
        assertInstanceOf(AgentArtsClient.class, cp.getSyncClient());
        assertInstanceOf(AgentArtsAsyncClient.class, cp.getAsyncClient());
    }

    @Test
    void appliesDefaultTimeoutAndRetry() {
        ControlPlaneClient cp = newClient();
        assertEquals(30, cp.getTimeoutSeconds());
        assertEquals(0, cp.getRetryTimes());
    }

    @Test
    void appliesCustomTimeoutAndRetry() {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 12, 3);
        assertEquals(12, cp.getTimeoutSeconds());
        assertEquals(3, cp.getRetryTimes());
    }

    @Test
    void rejectsRetryTimesBelowRange() {
        ICredentialProvider provider = testProvider();
        assertThrows(IllegalArgumentException.class,
                () -> new ControlPlaneClient(REGION, false, provider, 30, -1));
    }

    @Test
    void rejectsRetryTimesAboveRange() {
        ICredentialProvider provider = testProvider();
        assertThrows(IllegalArgumentException.class,
                () -> new ControlPlaneClient(REGION, false, provider, 30, 31));
    }

    @Test
    void acceptsRetryUpperBound() {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 30);
        assertEquals(30, cp.getRetryTimes());
    }

    @Test
    void withRetryReturnsInvoker() {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 2);
        SyncInvoker<ListCoreRuntimesRequest, ListCoreRuntimesResponse> invoker =
                cp.getSyncClient().listCoreRuntimesInvoker(new ListCoreRuntimesRequest().withLimit(1));

        SyncInvoker<ListCoreRuntimesRequest, ListCoreRuntimesResponse> wrapped = cp.withRetry(invoker);

        assertNotNull(wrapped);
        assertSame(invoker, wrapped);
    }

    @Test
    void rejectsIncompleteCredentials() {
        ICredentialProvider incomplete = () -> new BasicCredentials().withAk("only-ak");
        assertThrows(IllegalStateException.class,
                () -> new ControlPlaneClient(REGION, false, incomplete));
    }

    @Test
    void wrapsProviderFailure() {
        ICredentialProvider failing = () -> {
            throw new IllegalStateException("credential source unavailable");
        };
        assertThrows(IllegalStateException.class,
                () -> new ControlPlaneClient(REGION, false, failing));
    }

    /** Security check (FE ch.9): TLS verification stays on unless explicitly disabled. */
    @Test
    void keepsTlsVerificationEnabledByDefault() throws Exception {
        ControlPlaneClient cp = newClient();
        assertFalse(readIgnoreSsl(cp.getSyncClient()));

        ControlPlaneClient insecure = new ControlPlaneClient(REGION, true, testProvider());
        assertTrue(readIgnoreSsl(insecure.getSyncClient()));
    }

    /** Security check (FE ch.9): the construction log must never contain AK/SK. */
    @Test
    void constructionLogOmitsCredentials() {
        PrintStream originalErr = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            newClient();
        } finally {
            System.setErr(originalErr);
        }

        String log = captured.toString(StandardCharsets.UTF_8);
        assertFalse(log.contains("unit-test-ak"), "AK must not be logged");
        assertFalse(log.contains("unit-test-sk"), "SK must not be logged");
        assertTrue(log.contains(REGION), "region should be logged for diagnostics");
        assertTrue(log.contains(EXPECTED_ENDPOINT), "endpoint should be logged for diagnostics");
    }

    /** The generated client keeps its HcClient protected; read it only for assertions. */
    private static boolean readIgnoreSsl(AgentArtsClient client) throws Exception {
        return readHcClient(client).getHttpConfig().isIgnoreSSLVerification();
    }

    private static HcClient readHcClient(AgentArtsClient client) throws Exception {
        Field field = AgentArtsClient.class.getDeclaredField("hcClient");
        field.setAccessible(true);
        return (HcClient) field.get(client);
    }

    /**
     * The client exposed for the temporary supplements must be the very same HcClient the
     * generated sync client uses — no second client and no second connection pool.
     */
    @Test
    void exposesTheSharedHcClientWithoutCreatingASecondOne() throws Exception {
        ControlPlaneClient cp = newClient();

        assertNotNull(cp.getHcClient());
        assertSame(readHcClient(cp.getSyncClient()), cp.getHcClient());
    }

    /** Exposing the HcClient must not change the public sync-client type or its TLS settings. */
    @Test
    void sharedHcClientKeepsTlsSettings() throws Exception {
        ControlPlaneClient insecure = new ControlPlaneClient(REGION, true, testProvider());
        assertTrue(insecure.getHcClient().getHttpConfig().isIgnoreSSLVerification());
        assertSame(readHcClient(insecure.getSyncClient()), insecure.getHcClient());
    }

    // ------------------------------------------------------------------ L1: configured retry takes effect

    /**
     * Replaces the shared HcClient (on both the ControlPlaneClient and its generated sync client)
     * with a mock, so the real {@code invoke} helper — retry policy and failure logging — runs
     * against a controllable transport. No network access occurs.
     */
    private static HcClient injectMockHc(ControlPlaneClient cp) throws Exception {
        HcClient hc = mock(HcClient.class);
        Field cpField = ControlPlaneClient.class.getDeclaredField("hcClient");
        cpField.setAccessible(true);
        cpField.set(cp, hc);
        Field clientField = AgentArtsClient.class.getDeclaredField("hcClient");
        clientField.setAccessible(true);
        clientField.set(cp.getSyncClient(), hc);
        return hc;
    }

    @Test
    void invokeAppliesConfiguredRetryOnConnectionFailure() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 2);
        HcClient hc = injectMockHc(cp);
        ListCoreRuntimesResponseEx response = new ListCoreRuntimesResponseEx();
        when(hc.syncInvokeHttp(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes),
                any(SdkExchange.class), any()))
                .thenThrow(new ConnectionException("connection refused"))
                .thenReturn(response);

        ListCoreRuntimesResponseEx result = cp.invoke(
                new ListCoreRuntimesRequest().withName("demo"), ListCoreRuntimesMeta.listCoreRuntimes);

        assertSame(response, result);
        verify(hc, times(2)).syncInvokeHttp(any(ListCoreRuntimesRequest.class),
                eq(ListCoreRuntimesMeta.listCoreRuntimes), any(SdkExchange.class), any());
    }

    @Test
    void invokeAppliesConfiguredRetryOnTimeoutFailure() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 2);
        HcClient hc = injectMockHc(cp);
        ListCoreRuntimesResponseEx response = new ListCoreRuntimesResponseEx();
        when(hc.syncInvokeHttp(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes),
                any(SdkExchange.class), any()))
                .thenThrow(new CallTimeoutException("read timed out"))
                .thenReturn(response);

        ListCoreRuntimesResponseEx result = cp.invoke(
                new ListCoreRuntimesRequest().withName("demo"), ListCoreRuntimesMeta.listCoreRuntimes);

        assertSame(response, result);
        verify(hc, times(2)).syncInvokeHttp(any(ListCoreRuntimesRequest.class),
                eq(ListCoreRuntimesMeta.listCoreRuntimes), any(SdkExchange.class), any());
    }

    @Test
    void rejectsNonPositiveTimeout() {
        assertThrows(IllegalArgumentException.class,
                () -> new ControlPlaneClient(REGION, false, testProvider(), 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new ControlPlaneClient(REGION, false, testProvider(), -1, 0));
    }

    @Test
    void invokeDoesNotRetrySslHandshakeFailures() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 2);
        HcClient hc = injectMockHc(cp);
        when(hc.syncInvokeHttp(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes),
                any(SdkExchange.class), any()))
                .thenThrow(new SslHandShakeException("handshake failed"));

        assertThrows(SslHandShakeException.class, () -> cp.invoke(
                new ListCoreRuntimesRequest(), ListCoreRuntimesMeta.listCoreRuntimes));

        verify(hc, times(1)).syncInvokeHttp(any(ListCoreRuntimesRequest.class),
                eq(ListCoreRuntimesMeta.listCoreRuntimes), any(SdkExchange.class), any());
    }

    @Test
    void invokeMakesExactlyOneAttemptWhenRetryTimesIsZero() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 0);
        HcClient hc = injectMockHc(cp);
        when(hc.syncInvokeHttp(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes),
                any(SdkExchange.class), any()))
                .thenThrow(new ConnectionException("connection refused"));

        assertThrows(ConnectionException.class, () -> cp.invoke(
                new ListCoreRuntimesRequest(), ListCoreRuntimesMeta.listCoreRuntimes));

        verify(hc, times(1)).syncInvokeHttp(any(ListCoreRuntimesRequest.class),
                eq(ListCoreRuntimesMeta.listCoreRuntimes), any(SdkExchange.class), any());
    }

    @Test
    void invokeAppliesRetryToGeneratedInvoker() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 1);
        HcClient hc = injectMockHc(cp);
        ListCoreRuntimesResponse response = new ListCoreRuntimesResponse();
        when(hc.syncInvokeHttp(any(ListCoreRuntimesRequest.class), eq(AgentArtsMeta.listCoreRuntimes),
                any(SdkExchange.class), any()))
                .thenThrow(new ConnectionException("reset by peer"))
                .thenReturn(response);

        ListCoreRuntimesResponse result = cp.invoke("ListCoreRuntimes",
                cp.getSyncClient().listCoreRuntimesInvoker(new ListCoreRuntimesRequest()));

        assertSame(response, result);
        verify(hc, times(2)).syncInvokeHttp(any(ListCoreRuntimesRequest.class),
                eq(AgentArtsMeta.listCoreRuntimes), any(SdkExchange.class), any());
    }

    // ------------------------------------------------------------------ L2: failure diagnosis without a stack trace

    /**
     * Drives a failing management-plane call through the real {@code invoke} helper and captures the
     * SLF4J output (slf4j-simple writes to stderr), mirroring {@link #constructionLogOmitsCredentials}.
     */
    private static String captureInvokeFailureLog(ControlPlaneClient cp, HcClient hc, SdkException failure) {
        when(hc.syncInvokeHttp(any(ListCoreRuntimesRequest.class), eq(ListCoreRuntimesMeta.listCoreRuntimes),
                any(SdkExchange.class), any())).thenThrow(failure);
        PrintStream originalErr = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            assertThrows(SdkException.class, () -> cp.invoke(
                    new ListCoreRuntimesRequest().withName("demo"), ListCoreRuntimesMeta.listCoreRuntimes));
        } finally {
            System.setErr(originalErr);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    private static void assertDiagnoses(String log, String classification) {
        assertTrue(log.contains("ListCoreRuntimes"), log);
        assertTrue(log.contains(EXPECTED_ENDPOINT), log);
        assertTrue(log.contains("classification=" + classification), log);
        assertTrue(log.contains("timeoutSeconds=30"), log);
        assertTrue(log.contains("retryTimes=0"), log);
        assertTrue(log.contains("ERROR"), log);
        assertFalse(log.contains("unit-test-ak"), "AK must not be logged");
        assertFalse(log.contains("unit-test-sk"), "SK must not be logged");
    }

    @Test
    void failureLogDiagnosesReadTimeout() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 0);
        String log = captureInvokeFailureLog(cp, injectMockHc(cp), new CallTimeoutException("Read timed out"));
        assertDiagnoses(log, "timeout");
        assertTrue(log.contains("WARN"), log);
    }

    @Test
    void failureLogDiagnosesConnectionTimeout() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 0);
        String log = captureInvokeFailureLog(cp, injectMockHc(cp),
                new ConnectionTimeoutException("connect timed out"));
        assertDiagnoses(log, "timeout");
        assertTrue(log.contains("WARN"), log);
    }

    @Test
    void failureLogDiagnosesConnectionFailure() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 0);
        String log = captureInvokeFailureLog(cp, injectMockHc(cp), new ConnectionException("connection refused"));
        assertDiagnoses(log, "connection");
        assertTrue(log.contains("WARN"), log);
    }

    @Test
    void failureLogDiagnosesSslFailure() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 30, 0);
        String log = captureInvokeFailureLog(cp, injectMockHc(cp),
                new SslHandShakeException("handshake failed"));
        assertDiagnoses(log, "ssl");
        assertTrue(log.contains("WARN"), log);
    }

    @Test
    void failureLogDiagnosesServiceErrorWithStatusAndRequestId() throws Exception {
        ControlPlaneClient cp = new ControlPlaneClient(REGION, false, testProvider(), 12, 3);
        HcClient hc = injectMockHc(cp);
        String log = captureInvokeFailureLog(cp, hc,
                new ServiceResponseException(500, "AgentArts.500", "internal service error", "req-abc-123"));

        assertTrue(log.contains("ListCoreRuntimes"), log);
        assertTrue(log.contains(EXPECTED_ENDPOINT), log);
        assertTrue(log.contains("classification=service-side"), log);
        assertTrue(log.contains("timeoutSeconds=12"), log);
        assertTrue(log.contains("retryTimes=3"), log);
        assertTrue(log.contains("httpStatus=500"), log);
        assertTrue(log.contains("requestId=req-abc-123"), log);
        assertTrue(log.contains("ERROR"), log);
        // Service-side errors are not network failures: no WARN, and never the response body/msg.
        assertFalse(log.contains("WARN"), log);
        assertFalse(log.contains("internal service error"), log);
        assertFalse(log.contains("unit-test-ak"), "AK must not be logged");
        assertFalse(log.contains("unit-test-sk"), "SK must not be logged");
        // A service-side error is not retried (only ConnectionException is).
        verify(hc, times(1)).syncInvokeHttp(any(ListCoreRuntimesRequest.class),
                eq(ListCoreRuntimesMeta.listCoreRuntimes), any(SdkExchange.class), any());
    }
}
