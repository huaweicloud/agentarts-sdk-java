package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.core.TypeCasts;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpMethod;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.http.LocationType;

import java.util.UUID;

/**
 * TEMPORARY SUPPLEMENT — request definition binding {@code UpdateCoreRuntime} to
 * {@link UpdateCoreRuntimeResponseEx} (U6).
 *
 * <p>Upstream has not fixed this yet: {@code UpdateCoreRuntimeResponse.workload_identity_urn} is
 * typed {@code UUID} while the service returns a URN string, and the generated
 * {@code AgentArtsMeta.genForUpdateCoreRuntime()} pins the response type to
 * {@code UpdateCoreRuntimeResponse}. A response subclass therefore cannot be used: the only way to
 * read the updated runtime is a custom {@code HttpRequestDef}. Because this change must go to test
 * (转测) before upstream catches up, that definition is supplied here temporarily.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the definition mirrors
 * {@code AgentArtsMeta.genForUpdateCoreRuntime()} exactly (same PUT
 * {@code /v1/core/runtimes/{runtime_id}}, same name and content type, same {@code runtime_id} path
 * field and {@code body} field, both {@code NON_NULL_NON_EMPTY}) and reuses the generated
 * {@link UpdateCoreRuntimeRequest} and {@link UpdateCoreRuntimeRequestBody} directly. It is
 * executed by
 * {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, updateCoreRuntime)}, i.e. the same
 * HcClient, credentials, endpoint and connection pool as the generated client. Field parity with the
 * generated definition is asserted by {@code SupplementSerializationTest}.</p>
 *
 * <p>DELETE THIS CLASS and call the generated {@code AgentArtsClient.updateCoreRuntime} once upstream
 * types {@code workload_identity_urn} as a string.</p>
 */
public final class UpdateCoreRuntimeMeta {

    private UpdateCoreRuntimeMeta() {
    }

    public static final HttpRequestDef<UpdateCoreRuntimeRequest, UpdateCoreRuntimeResponseEx> updateCoreRuntime =
            genForUpdateCoreRuntime();

    private static HttpRequestDef<UpdateCoreRuntimeRequest, UpdateCoreRuntimeResponseEx> genForUpdateCoreRuntime() {
        // basic — mirrors AgentArtsMeta.genForUpdateCoreRuntime()
        HttpRequestDef.Builder<UpdateCoreRuntimeRequest, UpdateCoreRuntimeResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.PUT, UpdateCoreRuntimeRequest.class,
                                UpdateCoreRuntimeResponseEx.class)
                        .withName("UpdateCoreRuntime")
                        .withUri("/v1/core/runtimes/{runtime_id}")
                        .withContentType("application/json");

        // requests — every field of the generated definition, in the same order
        builder.<UUID>withRequestField("runtime_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(UpdateCoreRuntimeRequest::getRuntimeId, UpdateCoreRuntimeRequest::setRuntimeId));
        builder.<UpdateCoreRuntimeRequestBody>withRequestField("body",
                LocationType.Body,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UpdateCoreRuntimeRequestBody.class),
                f -> f.withMarshaller(UpdateCoreRuntimeRequest::getBody, UpdateCoreRuntimeRequest::setBody));

        // response

        return builder.build();
    }
}
