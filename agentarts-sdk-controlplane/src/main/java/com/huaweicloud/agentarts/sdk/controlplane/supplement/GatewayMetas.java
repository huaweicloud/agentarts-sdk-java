package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequestBody;
import com.huaweicloud.sdk.core.TypeCasts;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpMethod;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.http.LocationType;

import java.util.UUID;

/**
 * TEMPORARY SUPPLEMENT — request definitions binding gateway create/show/update to
 * {@link CoreGatewayRawResponseEx} so CLI output keeps the service JSON keys and order.
 *
 * <p>Field parity with {@code AgentArtsMeta} is asserted by {@code SupplementSerializationTest}.
 * The response definitions declare no response field, so {@code HcClient} binds the flat service
 * JSON into the response class.</p>
 *
 * <p>DELETE THIS CLASS together with {@link CoreGatewayRawResponseEx} once raw response output is
 * no longer required.</p>
 */
public final class GatewayMetas {

    private GatewayMetas() {
    }

    public static final HttpRequestDef<CreateCoreGatewayRequest, CoreGatewayRawResponseEx>
            createCoreGateway = genForCreateCoreGateway();

    public static final HttpRequestDef<ShowCoreGatewayRequest, CoreGatewayRawResponseEx>
            showCoreGateway = genForShowCoreGateway();

    public static final HttpRequestDef<UpdateCoreGatewayRequest, CoreGatewayRawResponseEx>
            updateCoreGateway = genForUpdateCoreGateway();

    private static HttpRequestDef<CreateCoreGatewayRequest, CoreGatewayRawResponseEx>
            genForCreateCoreGateway() {
        HttpRequestDef.Builder<CreateCoreGatewayRequest, CoreGatewayRawResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.POST, CreateCoreGatewayRequest.class,
                                CoreGatewayRawResponseEx.class)
                        .withName("CreateCoreGateway")
                        .withUri("/v1/core/gateways")
                        .withContentType("application/json");

        builder.<CreateCoreGatewayRequestBody>withRequestField("body",
                LocationType.Body,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(CreateCoreGatewayRequestBody.class),
                f -> f.withMarshaller(CreateCoreGatewayRequest::getBody, CreateCoreGatewayRequest::setBody));

        return builder.build();
    }

    private static HttpRequestDef<ShowCoreGatewayRequest, CoreGatewayRawResponseEx>
            genForShowCoreGateway() {
        HttpRequestDef.Builder<ShowCoreGatewayRequest, CoreGatewayRawResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.GET, ShowCoreGatewayRequest.class,
                                CoreGatewayRawResponseEx.class)
                        .withName("ShowCoreGateway")
                        .withUri("/v1/core/gateways/{gateway_id}")
                        .withContentType("application/json");

        builder.<UUID>withRequestField("gateway_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(ShowCoreGatewayRequest::getGatewayId, ShowCoreGatewayRequest::setGatewayId));

        return builder.build();
    }

    private static HttpRequestDef<UpdateCoreGatewayRequest, CoreGatewayRawResponseEx>
            genForUpdateCoreGateway() {
        HttpRequestDef.Builder<UpdateCoreGatewayRequest, CoreGatewayRawResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.PUT, UpdateCoreGatewayRequest.class,
                                CoreGatewayRawResponseEx.class)
                        .withName("UpdateCoreGateway")
                        .withUri("/v1/core/gateways/{gateway_id}")
                        .withContentType("application/json");

        builder.<UUID>withRequestField("gateway_id",
                LocationType.Path,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UUID.class),
                f -> f.withMarshaller(UpdateCoreGatewayRequest::getGatewayId, UpdateCoreGatewayRequest::setGatewayId));
        builder.<UpdateCoreGatewayRequestBody>withRequestField("body",
                LocationType.Body,
                FieldExistence.NON_NULL_NON_EMPTY,
                TypeCasts.uncheckedConversion(UpdateCoreGatewayRequestBody.class),
                f -> f.withMarshaller(UpdateCoreGatewayRequest::getBody, UpdateCoreGatewayRequest::setBody));

        return builder.build();
    }
}
