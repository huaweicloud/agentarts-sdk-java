package com.huaweicloud.agentarts.sdk.controlplane;

import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.service.auth.CredentialProviders;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsAsyncClient;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsClient;
import com.huaweicloud.sdk.core.ClientBuilder;
import com.huaweicloud.sdk.core.HcClient;
import com.huaweicloud.sdk.core.auth.BasicCredentials;
import com.huaweicloud.sdk.core.auth.ICredentialProvider;
import com.huaweicloud.sdk.core.exception.ConnectionException;
import com.huaweicloud.sdk.core.exception.ConnectionTimeoutException;
import com.huaweicloud.sdk.core.exception.RequestTimeoutException;
import com.huaweicloud.sdk.core.exception.SdkException;
import com.huaweicloud.sdk.core.exception.ServiceResponseException;
import com.huaweicloud.sdk.core.exception.SslHandShakeException;
import com.huaweicloud.sdk.core.http.HttpConfig;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.invoker.SyncInvoker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Raw control-plane channel backed by the generated Huawei Cloud AgentArts SDK.
 *
 * <p>The generated clients are exposed as-is, so control-plane APIs added upstream become
 * callable by bumping {@code huaweicloud-sdk.version} alone, without declaring wrapper
 * methods here. Existing high-level clients keep their own signatures and return types.</p>
 *
 * <p>Example:</p>
 * <pre>{@code
 * ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
 * ListCoreRuntimesResponse resp = cp.getSyncClient()
 *         .listCoreRuntimes(new ListCoreRuntimesRequest().withLimit(10));
 * }</pre>
 */
public class ControlPlaneClient {

    private static final Logger LOG = LoggerFactory.getLogger(ControlPlaneClient.class);

    private static final int DEFAULT_TIMEOUT_SECONDS = 30;
    private static final int DEFAULT_RETRY_TIMES = 0;
    private static final int MAX_RETRY_TIMES = 30;

    private final AgentArtsClient syncClient;
    private AgentArtsAsyncClient asyncClient;
    private final HcClient hcClient;
    private final BasicCredentials credentials;
    private final HttpConfig httpConfig;
    private final String region;
    private final String endpoint;
    private final int timeoutSeconds;
    private final int retryTimes;

    public ControlPlaneClient() {
        this(null, false, CredentialProviders.defaultBasicProvider());
    }

    public ControlPlaneClient(String region) {
        this(region, false, CredentialProviders.defaultBasicProvider());
    }

    public ControlPlaneClient(String region, boolean ignoreSslVerification) {
        this(region, ignoreSslVerification, CredentialProviders.defaultBasicProvider());
    }

    public ControlPlaneClient(String region, boolean ignoreSslVerification,
                              ICredentialProvider credentialProvider) {
        this(region, ignoreSslVerification, credentialProvider,
                DEFAULT_TIMEOUT_SECONDS, DEFAULT_RETRY_TIMES);
    }

    /**
     * @param region                Huawei Cloud region; falls back to {@link Constants#getRegion()}
     * @param ignoreSslVerification whether to skip TLS certificate verification
     * @param credentialProvider    credential source resolved through the shared provider chain
     * @param timeoutSeconds        connection and read timeout in seconds, must be positive
     * @param retryTimes            retry count for connection/timeout failures, 0..30
     */
    public ControlPlaneClient(String region, boolean ignoreSslVerification,
                              ICredentialProvider credentialProvider,
                              int timeoutSeconds, int retryTimes) {
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException(
                    "timeoutSeconds must be positive, got " + timeoutSeconds);
        }
        if (retryTimes < 0 || retryTimes > MAX_RETRY_TIMES) {
            throw new IllegalArgumentException(
                    "retryTimes must be between 0 and " + MAX_RETRY_TIMES + ", got " + retryTimes);
        }

        this.region = region != null ? region : Constants.getRegion();
        this.endpoint = Constants.getControlPlaneEndpoint(this.region);
        this.timeoutSeconds = timeoutSeconds;
        this.retryTimes = retryTimes;

        HttpConfig httpConfig = HttpConfig.getDefaultHttpConfig()
                .withConnectionTimeout(timeoutSeconds)
                .withReadTimeout(timeoutSeconds);
        httpConfig.setIgnoreSSLVerification(ignoreSslVerification);

        BasicCredentials credentials = CredentialProviders.resolveBasic(credentialProvider);
        this.credentials = credentials;
        this.httpConfig = httpConfig;

        // The sync client is built through a thin AgentArtsClient subclass purely so the shared
        // HcClient can be exposed (see getHcClient()). Same builder, same credentials, same
        // HttpConfig: no second HcClient and no second connection pool is created.
        HcClientAwareAgentArtsClient builtSyncClient = new ClientBuilder<>(HcClientAwareAgentArtsClient::new)
                .withCredential(credentials)
                .withHttpConfig(httpConfig)
                .withEndpoint(this.endpoint)
                .build();
        this.syncClient = builtSyncClient;
        this.hcClient = builtSyncClient.sharedHcClient();

        // The async client owns a separate HcClient (the upstream async client type cannot share
        // the sync one). Build it lazily so CLI commands that never use async calls do not allocate
        // a second connection pool.

        // Credential source is a type name only; AK/SK must never reach the log.
        LOG.info("ControlPlaneClient ready: region={} endpoint={} timeoutSeconds={} retryTimes={} "
                        + "ssl={} credential={} agentartsSdk={}",
                this.region, this.endpoint, this.timeoutSeconds, this.retryTimes,
                ignoreSslVerification ? "insecure" : "verify",
                credentials.getClass().getSimpleName(), sdkVersion());
    }

    /**
     * Applies this client's retry policy to a generated invoker. Only connection and timeout
     * failures are retried; service-side errors keep the upstream semantics.
     */
    public <R, S> SyncInvoker<R, S> withRetry(SyncInvoker<R, S> invoker) {
        return invoker.withRetry(retryTimes, (response, exception) ->
                exception instanceof RequestTimeoutException
                        || (exception instanceof ConnectionException
                        && !(exception instanceof SslHandShakeException)));
    }

    /**
     * Invokes a generated invoker with this client's retry policy and, when the call ultimately
     * fails, logs the failure with enough context to diagnose it without a stack trace. The
     * exception is rethrown unchanged, so caller propagation/return behaviour is preserved.
     *
     * <p>This is the single failure-logging site for management-plane calls. Upstream already logs
     * every successful request ({@code HuaweiCloud-SDK-Access}) and every retry notice
     * ({@code SyncInvoker}); those are reused, not duplicated. Only the failure diagnosis they do
     * not carry is added here. No credentials, tokens or request/response bodies are logged.</p>
     *
     * @param operation management-plane operation name, e.g. {@code DeleteCoreRuntime}
     * @param invoker   invoker obtained from a generated {@code xxxInvoker(request)} method
     */
    public <R, S> S invoke(String operation, SyncInvoker<R, S> invoker) {
        try {
            return withRetry(invoker).invoke();
        } catch (SdkException e) {
            logFailure(operation, e);
            throw e;
        }
    }

    /**
     * Invokes a request through an explicit {@link HttpRequestDef} on the shared HcClient, applying
     * the same retry policy and failure logging as {@link #invoke(String, SyncInvoker)}. The
     * operation name is taken from {@code meta.getName()}.
     */
    public <R, S> S invoke(R request, HttpRequestDef<R, S> meta) {
        return invoke(meta.getName(), new SyncInvoker<>(request, meta, hcClient));
    }

    /**
     * Logs a final management-plane failure. Timeout/connection/SSL failures are network-level and
     * often transient or configuration-related, so they are surfaced at WARN with the diagnosis;
     * the propagating final failure is always ERROR. Service-side errors carry the HTTP status and
     * {@code X-Request-Id} (never the response body or error message text).
     */
    private void logFailure(String operation, SdkException failure) {
        String classification = classify(failure);
        if (failure instanceof ConnectionException || failure instanceof RequestTimeoutException) {
            LOG.warn("Control-plane call failed: operation={} endpoint={} classification={} "
                            + "timeoutSeconds={} retryTimes={} error={}: {}",
                    operation, endpoint, classification, timeoutSeconds, retryTimes,
                    failure.getClass().getSimpleName(), failure.getMessage());
        }
        if (failure instanceof ServiceResponseException) {
            ServiceResponseException service = (ServiceResponseException) failure;
            LOG.error("Control-plane operation failed: operation={} endpoint={} classification={} "
                            + "timeoutSeconds={} retryTimes={} httpStatus={} requestId={} errorCode={}",
                    operation, endpoint, classification, timeoutSeconds, retryTimes,
                    service.getHttpStatusCode(), service.getRequestId(), service.getErrorCode());
        } else {
            LOG.error("Control-plane operation failed: operation={} endpoint={} classification={} "
                            + "timeoutSeconds={} retryTimes={} error={}: {}",
                    operation, endpoint, classification, timeoutSeconds, retryTimes,
                    failure.getClass().getSimpleName(), failure.getMessage());
        }
    }

    /**
     * Maps the upstream exception hierarchy to a failure classification. Verified hierarchy:
     * {@code ConnectionTimeoutException} and {@code SslHandShakeException} extend
     * {@code ConnectionException}; {@code CallTimeoutException} extends {@code RequestTimeoutException};
     * {@code ServiceResponseException} (with {@code ClientRequestException}/{@code ServerResponseException})
     * is separate. Timeout checks precede the broader connection check.
     */
    private static String classify(SdkException failure) {
        if (failure instanceof ConnectionTimeoutException || failure instanceof RequestTimeoutException) {
            return "timeout";
        }
        if (failure instanceof SslHandShakeException) {
            return "ssl";
        }
        if (failure instanceof ConnectionException) {
            return "connection";
        }
        if (failure instanceof ServiceResponseException) {
            return "service-side";
        }
        return "unknown";
    }

    /** Generated synchronous client; new upstream APIs appear here after a version bump. */
    public AgentArtsClient getSyncClient() {
        return syncClient;
    }

    /** Generated asynchronous client returning {@code CompletableFuture}; built on first use. */
    public synchronized AgentArtsAsyncClient getAsyncClient() {
        if (asyncClient == null) {
            asyncClient = new ClientBuilder<>(AgentArtsAsyncClient::new)
                    .withCredential(credentials)
                    .withHttpConfig(httpConfig)
                    .withEndpoint(endpoint)
                    .build();
        }
        return asyncClient;
    }

    /**
     * The HcClient shared with {@link #getSyncClient()} — same credentials, endpoint, timeouts and
     * connection pool.
     *
     * <p>Exposed so SDK internals can invoke custom request definitions through
     * {@link #invoke(Object, HttpRequestDef)} without building a second client. Ordinary callers
     * should use the generated methods.</p>
     */
    public HcClient getHcClient() {
        return hcClient;
    }

    public String getRegion() {
        return region;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public int getRetryTimes() {
        return retryTimes;
    }

    private static String sdkVersion() {
        String version = AgentArtsClient.class.getPackage().getImplementationVersion();
        return version != null ? version : "unknown";
    }
}
