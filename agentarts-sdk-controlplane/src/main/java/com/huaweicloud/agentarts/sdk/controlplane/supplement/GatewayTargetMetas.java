package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequestBody;
import com.huaweicloud.sdk.core.TypeCasts;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpMethod;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.http.LocationType;

import java.util.UUID;

/**
 * TEMPORARY SUPPLEMENT — request definitions binding the gateway target create/show/update
 * operations to {@link CoreGatewayTargetResponseEx}.
 *
 * <p>Field parity with {@code AgentArtsMeta} is asserted by {@code SupplementSerializationTest}.
 * The response definitions declare no response field, so {@code HcClient} binds the flat service
 * JSON into the response class; {@code target} then receives the whole object as a map.</p>
 *
 * <p>DELETE THIS CLASS together with {@link CoreGatewayTargetResponseEx} once the generated
 * responses can retain arbitrary target configuration keys.</p>
 */
public final class GatewayTargetMetas {

    private GatewayTargetMetas() {
    }

    public static final HttpRequestDef<CreateCoreGatewayTargetRequest, CoreGatewayTargetResponseEx>
            createCoreGatewayTarget = genForCreateCoreGatewayTarget();

    public static final HttpRequestDef<ShowCoreGatewayTargetRequest, CoreGatewayTargetResponseEx>
            showCoreGatewayTarget = genForShowCoreGatewayTarget();

    public static final HttpRequestDef<UpdateCoreGatewayTargetRequest, CoreGatewayTargetResponseEx>
            updateCoreGatewayTarget = genForUpdateCoreGatewayTarget();

    private static HttpRequestDef<CreateCoreGatewayTargetRequest, CoreGatewayTargetResponseEx>
            genForCreateCoreGatewayTarget() {
        HttpRequestDef.Builder<CreateCoreGatewayTargetRequest, CoreGatewayTargetResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.POST, CreateCoreGatewayTargetRequest.class,
                                CoreGatewayTargetResponseEx.class)
                        .withName("CreateCoreGatewayTarget")
                        .withUri("/v1/core/gateways/{gateway_id}/targets")
                        .withContentType("application/json");

        builder.<UUID>withRequestField("gateway_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(CreateCoreGatewayTargetRequest::getGatewayId,
                        CreateCoreGatewayTargetRequest::setGatewayId));
        builder.<CreateCoreGatewayTargetRequestBody>withRequestField("body",
                LocationType.Body,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(CreateCoreGatewayTargetRequestBody.class),
                f -> f.withMarshaller(CreateCoreGatewayTargetRequest::getBody,
                        CreateCoreGatewayTargetRequest::setBody));

        return builder.build();
    }

    private static HttpRequestDef<ShowCoreGatewayTargetRequest, CoreGatewayTargetResponseEx>
            genForShowCoreGatewayTarget() {
        HttpRequestDef.Builder<ShowCoreGatewayTargetRequest, CoreGatewayTargetResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.GET, ShowCoreGatewayTargetRequest.class,
                                CoreGatewayTargetResponseEx.class)
                        .withName("ShowCoreGatewayTarget")
                        .withUri("/v1/core/gateways/{gateway_id}/targets/{target_id}")
                        .withContentType("application/json");

        builder.<UUID>withRequestField("gateway_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(ShowCoreGatewayTargetRequest::getGatewayId,
                        ShowCoreGatewayTargetRequest::setGatewayId));
        builder.<UUID>withRequestField("target_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(ShowCoreGatewayTargetRequest::getTargetId,
                        ShowCoreGatewayTargetRequest::setTargetId));

        return builder.build();
    }

    private static HttpRequestDef<UpdateCoreGatewayTargetRequest, CoreGatewayTargetResponseEx>
            genForUpdateCoreGatewayTarget() {
        HttpRequestDef.Builder<UpdateCoreGatewayTargetRequest, CoreGatewayTargetResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.PUT, UpdateCoreGatewayTargetRequest.class,
                                CoreGatewayTargetResponseEx.class)
                        .withName("UpdateCoreGatewayTarget")
                        .withUri("/v1/core/gateways/{gateway_id}/targets/{target_id}")
                        .withContentType("application/json");

        builder.<UUID>withRequestField("gateway_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(UpdateCoreGatewayTargetRequest::getGatewayId,
                        UpdateCoreGatewayTargetRequest::setGatewayId));
        builder.<UUID>withRequestField("target_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(UpdateCoreGatewayTargetRequest::getTargetId,
                        UpdateCoreGatewayTargetRequest::setTargetId));
        builder.<UpdateCoreGatewayTargetRequestBody>withRequestField("body",
                LocationType.Body,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UpdateCoreGatewayTargetRequestBody.class),
                f -> f.withMarshaller(UpdateCoreGatewayTargetRequest::getBody,
                        UpdateCoreGatewayTargetRequest::setBody));

        return builder.build();
    }
}