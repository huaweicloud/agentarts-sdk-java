package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeRequest;
import com.huaweicloud.sdk.core.TypeCasts;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpMethod;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.http.LocationType;

import java.util.UUID;

/**
 * TEMPORARY SUPPLEMENT — request definition binding {@code ShowCoreRuntime} to
 * {@link CoreRuntimeAccessEndpointResponse}.
 *
 * <p>Upstream 3.1.227 types {@code ShowCoreRuntimeResponse.workload_identity_urn} as a {@code String}
 * and declares the top-level {@code access_endpoint}, so the generated show response now
 * deserializes. It still does not declare the nested
 * {@code version_detail.invoke_config.access_endpoint} the service has been observed returning
 * ({@code CoreRunInvokeConfigResp} carries only {@code port}, {@code protocol},
 * {@code file_transfer_config} and {@code url_match_type}), and the generated
 * {@code AgentArtsMeta.genForShowCoreRuntime()} pins the response type to that lossy model. A
 * response subclass cannot be used because it would never be instantiated; the only way to read the
 * endpoint from both locations is a custom {@code HttpRequestDef}. Because this change
 * must go to test (转测) before upstream catches up, that definition is supplied here
 * temporarily.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the definition mirrors
 * {@code AgentArtsMeta.genForShowCoreRuntime()} exactly (same GET uri, same {@code runtime_id} path
 * field, same optional {@code version} query field) and reuses the generated
 * {@link ShowCoreRuntimeRequest}. It is executed by
 * {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, showCoreRuntimeAccessEndpoint)},
 * i.e. the same HcClient, credentials, endpoint and connection pool as the generated client.</p>
 *
 * <p>DELETE THIS CLASS and call the generated {@code AgentArtsClient.showCoreRuntime} once upstream
 * declares {@code access_endpoint} on {@code CoreRunInvokeConfigResp}, or once a live check confirms
 * the service always returns the top-level field.</p>
 */
public final class CoreRuntimeAccessEndpointMeta {

    private CoreRuntimeAccessEndpointMeta() {
    }

    public static final HttpRequestDef<ShowCoreRuntimeRequest, CoreRuntimeAccessEndpointResponse>
            showCoreRuntimeAccessEndpoint = genForShowCoreRuntimeAccessEndpoint();

    private static HttpRequestDef<ShowCoreRuntimeRequest, CoreRuntimeAccessEndpointResponse>
            genForShowCoreRuntimeAccessEndpoint() {
        // basic — mirrors AgentArtsMeta.genForShowCoreRuntime()
        HttpRequestDef.Builder<ShowCoreRuntimeRequest, CoreRuntimeAccessEndpointResponse> builder =
                HttpRequestDef.builder(HttpMethod.GET, ShowCoreRuntimeRequest.class,
                                CoreRuntimeAccessEndpointResponse.class)
                        .withName("ShowCoreRuntime")
                        .withUri("/v1/core/runtimes/{runtime_id}")
                        .withContentType("application/json");

        // requests
        builder.<UUID>withRequestField("runtime_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(ShowCoreRuntimeRequest::getRuntimeId, ShowCoreRuntimeRequest::setRuntimeId));
        builder.<String>withRequestField("version",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(String.class),
                f -> f.withMarshaller(ShowCoreRuntimeRequest::getVersion, ShowCoreRuntimeRequest::setVersion));

        // response

        return builder.build();
    }
}