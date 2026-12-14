package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.core.TypeCasts;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpMethod;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.http.LocationType;

import java.util.List;

/**
 * TEMPORARY SUPPLEMENT — request definition binding {@code ListCoreRuntimes} to
 * {@link ListCoreRuntimesResponseEx} (U6).
 *
 * <p>Upstream has not fixed this yet: {@code CoreRunAgentRuntimeBasic.workload_identity_urn} is
 * typed {@code UUID} while the service returns a URN string, and the generated
 * {@code AgentArtsMeta.genForListCoreRuntimes()} pins the response type to
 * {@code ListCoreRuntimesResponse}. A response subclass therefore cannot be used: the only way to
 * read the list with the correct item type is a custom {@code HttpRequestDef}. Because this change
 * must go to test (转测) before upstream catches up, that definition is supplied here
 * temporarily.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the definition mirrors
 * {@code AgentArtsMeta.genForListCoreRuntimes()} exactly (same GET uri, same query fields
 * {@code runtime_ids}/{@code name}/{@code offset}/{@code limit} plus the 3.1.226 tag filters
 * {@code tag_key_exists}/{@code tag_key_matches}/{@code tag_value_matches}/{@code tag_match_policy}
 * and {@code match_type}, all {@code NULL_IGNORE}) and
 * reuses the generated {@link ListCoreRuntimesRequest}. It is executed by
 * {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, listCoreRuntimes)}, i.e. the same
 * HcClient, credentials, endpoint and connection pool as the generated client. Field parity with
 * the generated definition is asserted by {@code SupplementSerializationTest}.</p>
 *
 * <p>DELETE THIS CLASS and call the generated {@code AgentArtsClient.listCoreRuntimes} once
 * upstream types {@code workload_identity_urn} as a string.</p>
 */
public final class ListCoreRuntimesMeta {

    private ListCoreRuntimesMeta() {
    }

    public static final HttpRequestDef<ListCoreRuntimesRequest, ListCoreRuntimesResponseEx> listCoreRuntimes =
            genForListCoreRuntimes();

    private static HttpRequestDef<ListCoreRuntimesRequest, ListCoreRuntimesResponseEx> genForListCoreRuntimes() {
        // basic — mirrors AgentArtsMeta.genForListCoreRuntimes()
        HttpRequestDef.Builder<ListCoreRuntimesRequest, ListCoreRuntimesResponseEx> builder =
                HttpRequestDef.builder(HttpMethod.GET, ListCoreRuntimesRequest.class,
                                ListCoreRuntimesResponseEx.class)
                        .withName("ListCoreRuntimes")
                        .withUri("/v1/core/runtimes")
                        .withContentType("application/json");

        // requests — every query field of the generated definition, in the same order
        builder.<String>withRequestField("runtime_ids",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(String.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getRuntimeIds, ListCoreRuntimesRequest::setRuntimeIds));
        builder.<String>withRequestField("name",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(String.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getName, ListCoreRuntimesRequest::setName));
        builder.<Integer>withRequestField("offset",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(Integer.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getOffset, ListCoreRuntimesRequest::setOffset));
        builder.<Integer>withRequestField("limit",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(Integer.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getLimit, ListCoreRuntimesRequest::setLimit));
        builder.<List<String>>withRequestField("tag_key_exists",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(List.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getTagKeyExists, ListCoreRuntimesRequest::setTagKeyExists));
        builder.<List<String>>withRequestField("tag_key_matches",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(List.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getTagKeyMatches,
                        ListCoreRuntimesRequest::setTagKeyMatches));
        builder.<List<String>>withRequestField("tag_value_matches",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(List.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getTagValueMatches,
                        ListCoreRuntimesRequest::setTagValueMatches));
        builder.<ListCoreRuntimesRequest.TagMatchPolicyEnum>withRequestField("tag_match_policy",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(ListCoreRuntimesRequest.TagMatchPolicyEnum.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getTagMatchPolicy,
                        ListCoreRuntimesRequest::setTagMatchPolicy));
        builder.<ListCoreRuntimesRequest.MatchTypeEnum>withRequestField("match_type",
                LocationType.Query,
                FieldExistence.NULL_IGNORE,
                TypeCasts.uncheckedConversion(ListCoreRuntimesRequest.MatchTypeEnum.class),
                f -> f.withMarshaller(ListCoreRuntimesRequest::getMatchType, ListCoreRuntimesRequest::setMatchType));

        // response

        return builder.build();
    }
}