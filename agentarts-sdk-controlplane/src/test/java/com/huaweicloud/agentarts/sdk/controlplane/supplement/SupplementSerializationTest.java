package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.huaweicloud.sdk.agentarts.v1.AgentArtsMeta;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunApiKey;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAuthorizerConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAuthorizerType;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunCustomJWTAuthorizerConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunFileTransferConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunIdentityCreateReqBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunInvokeConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunKeyAuthAuthorizerConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunOutboundNetwork;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunVpcConfig;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeResponse;
import com.huaweicloud.sdk.core.http.Field;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpRequestDef;
import com.huaweicloud.sdk.core.http.LocationType;
import com.huaweicloud.sdk.core.utils.JsonUtils;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Empirical wire-format check for the temporary supplements.
 *
 * <p>The whole supplement design rests on one assumption: {@code HcClient.buildRequestBody} calls
 * {@code JsonUtils.toJSON(reqValue)} on a mapper without {@code USE_STATIC_TYPING}, so Jackson binds
 * the <em>runtime</em> subclass and emits the extra {@code @JsonProperty} fields even though the
 * generated setter/parameter type is the parent. These tests run the real upstream serializer over
 * the real generated request bodies rather than assuming it.</p>
 *
 * <p>They also pin the opposite direction: the plain generated classes must NOT emit the missing
 * fields, which is what makes the supplements necessary in the first place.</p>
 */
class SupplementSerializationTest {

    @Test
    void gatewayRawResponsePreservesUnknownKeysAndOrder() {
        String json = "{\"gateway_id\":\"gw-1\",\"unknown\":\"keep\",\"name\":\"gw\"}";

        CoreGatewayRawResponseEx response = JsonUtils.toObject(json, CoreGatewayRawResponseEx.class);

        assertEquals(List.of("gateway_id", "unknown", "name"),
                new ArrayList<>(response.getValues().keySet()));
        assertEquals("keep", response.getValues().get("unknown"));
    }

    @Test
    void gatewayTargetResponsePreservesUnknownConfigurationKeys() {
        String json = "{\"target\":{\"target_id\":\"target-1\","
                + "\"target_configuration\":{\"mcp_server\":{\"url\":\"u\"},\"custom\":\"keep\"}}}";

        CoreGatewayTargetResponseEx response = JsonUtils.toObject(json, CoreGatewayTargetResponseEx.class);

        assertNotNull(response.getTarget());
        @SuppressWarnings("unchecked")
        Map<String, Object> configuration =
                (Map<String, Object>) response.getTarget().get("target_configuration");
        assertEquals("keep", configuration.get("custom"));
    }

    // ---------------------------------------------------------------- create invoke_config

    @Test
    void createInvokeConfigSupplementEmitsUrlMatchType() {
        CoreRunInvokeConfigEx ex = new CoreRunInvokeConfigEx()
                .withUrlMatchType("ACCURATE_MATCH");
        ex.setPort(8080);
        ex.setProtocol(CoreRunInvokeConfig.ProtocolEnum.HTTP);
        ex.setFileTransferConfig(new CoreRunFileTransferConfig().withEnabled(false));

        String json = JsonUtils.toJSON(ex);

        assertTrue(json.contains("\"url_match_type\":\"ACCURATE_MATCH\""), json);
        // Generated parent fields must survive unchanged.
        assertTrue(json.contains("\"port\":8080"), json);
        assertTrue(json.contains("\"protocol\":\"HTTP\""), json);
        assertTrue(json.contains("\"file_transfer_config\":{\"enabled\":false}"), json);
    }

    @Test
    void createInvokeConfigSupplementEmitsUrlMatchTypeThroughParentTypedReference() {
        // This is the shape the generated client sees: withInvokeConfig(CoreRunInvokeConfig).
        CoreRunInvokeConfig declaredAsParent = new CoreRunInvokeConfigEx().withUrlMatchType("PREFIX_MATCH");

        String json = JsonUtils.toJSON(declaredAsParent);

        assertTrue(json.contains("\"url_match_type\":\"PREFIX_MATCH\""), json);
    }

    @Test
    void createBodyCarriesUrlMatchTypeOnTheWire() {
        CoreRunInvokeConfigEx invoke = new CoreRunInvokeConfigEx().withUrlMatchType("ACCURATE_MATCH");
        invoke.setPort(9443);
        CreateCoreRuntimeRequestBody body = new CreateCoreRuntimeRequestBody()
                .withName("demo-agent")
                .withInvokeConfig(invoke);

        // HcClient.buildRequestBody serializes exactly this object (the LocationType.Body field).
        String json = JsonUtils.toJSON(new CreateCoreRuntimeRequest().withBody(body).getBody());

        assertTrue(json.contains("\"url_match_type\":\"ACCURATE_MATCH\""), json);
        assertTrue(json.contains("\"name\":\"demo-agent\""), json);
        assertTrue(json.contains("\"port\":9443"), json);
    }

    @Test
    void generatedCreateInvokeConfigStillLacksUrlMatchType() {
        CoreRunInvokeConfig generated = new CoreRunInvokeConfig().withPort(8080);

        assertFalse(JsonUtils.toJSON(generated).contains("url_match_type"),
                "upstream gap closed? delete CoreRunInvokeConfigEx and use the generated class");
    }

    @Test
    void unsetSupplementFieldIsOmitted() {
        assertFalse(JsonUtils.toJSON(new CoreRunInvokeConfigEx()).contains("url_match_type"));
    }

    // -------------------------------------------- show runtime access endpoint (still a supplement)

    @Test
    void generatedShowResponseBindsTopLevelAccessEndpoint() {
        // Upstream declares the top-level field, and since 3.1.227 the whole generated response binds
        // (workload_identity_urn is a String). The minimal response still exists only because the
        // nested version_detail.invoke_config.access_endpoint is not declared upstream.
        String json = "{\"id\":\"12345678-1234-1234-1234-123456789012\",\"name\":\"demo-agent\","
                + "\"access_endpoint\":\"demo-agent.agentarts.cn-southwest-2.myhuaweicloud.com\","
                + "\"version_detail\":{\"version\":\"v1\",\"invoke_config\":{\"port\":8080,"
                + "\"protocol\":\"HTTP\"}}}";

        ShowCoreRuntimeResponse generated = JsonUtils.toObject(json, ShowCoreRuntimeResponse.class);

        assertEquals("demo-agent.agentarts.cn-southwest-2.myhuaweicloud.com", generated.getAccessEndpoint());
        assertNotNull(generated.getVersionDetail());
    }

    @Test
    void generatedInvokeConfigRespStillLacksAccessEndpoint() {
        // Negative control: the service has been observed returning the endpoint at
        // version_detail.invoke_config.access_endpoint, which the generated nested model does not
        // declare, so a nested-only wire is lost by the generated response.
        ShowCoreRuntimeResponse generated = JsonUtils.toObject(
                "{\"id\":\"12345678-1234-1234-1234-123456789012\","
                        + "\"version_detail\":{\"invoke_config\":{\"access_endpoint\":\"nested.example.com\"}}}",
                ShowCoreRuntimeResponse.class);

        assertNull(generated.getAccessEndpoint());
        assertFalse(JsonUtils.toJSON(generated).contains("nested.example.com"),
                "upstream gap closed? delete CoreRuntimeAccessEndpointMeta/CoreRuntimeAccessEndpointResponse");
    }

    @Test
    void accessEndpointSupplementPrefersTopLevelAndFallsBackToNested() {
        CoreRuntimeAccessEndpointResponse topLevel = JsonUtils.toObject(
                "{\"access_endpoint\":\"top.example.com\",\"workload_identity_urn\":\"urn:not-a-uuid\","
                        + "\"version_detail\":{\"invoke_config\":{\"access_endpoint\":\"nested.example.com\"}}}",
                CoreRuntimeAccessEndpointResponse.class);
        assertEquals("top.example.com", topLevel.accessEndpoint());

        CoreRuntimeAccessEndpointResponse nested = JsonUtils.toObject(
                "{\"workload_identity_urn\":\"urn:not-a-uuid\","
                        + "\"version_detail\":{\"invoke_config\":{\"access_endpoint\":\"nested.example.com\"}}}",
                CoreRuntimeAccessEndpointResponse.class);
        assertEquals("nested.example.com", nested.accessEndpoint());

        assertNull(JsonUtils.toObject("{}", CoreRuntimeAccessEndpointResponse.class).accessEndpoint());
        assertNull(JsonUtils.toObject("{\"version_detail\":{\"invoke_config\":{}}}",
                CoreRuntimeAccessEndpointResponse.class).accessEndpoint());
    }

    @Test
    void supplementRequestDefMirrorsGeneratedShowCoreRuntime() {
        HttpRequestDef<ShowCoreRuntimeRequest, ShowCoreRuntimeResponse> generated =
                AgentArtsMeta.showCoreRuntime;
        HttpRequestDef<ShowCoreRuntimeRequest, CoreRuntimeAccessEndpointResponse> supplement =
                CoreRuntimeAccessEndpointMeta.showCoreRuntimeAccessEndpoint;

        assertEquals(generated.getMethod(), supplement.getMethod());
        assertEquals("/v1/core/runtimes/{runtime_id}", supplement.getUri());
        assertEquals(generated.getName(), supplement.getName());
        assertEquals(generated.getContentType(), supplement.getContentType());
        assertEquals(generated.getRequestType(), supplement.getRequestType());
        assertEquals(generated.getRequestFields().size(), supplement.getRequestFields().size());
        assertEquals(LocationType.Path, supplement.getRequestField("runtime_id").getLocation());
        assertEquals(FieldExistence.NON_NULL_NON_EMPTY,
                supplement.getRequestField("runtime_id").getExistence());
    }


    // ---------------------------------------------------------------- identity placeholders (Problem A)

    /** The init template's identity_configuration: every authorizer block unconfigured. */
    private static CoreRunIdentityCreateReqBodyEx templateIdentity() {
        CoreRunIdentityCreateReqBodyEx ex = new CoreRunIdentityCreateReqBodyEx();
        ex.withAuthorizerType(CoreRunAuthorizerType.IAM);
        ex.withAuthorizerConfiguration(new CoreRunAuthorizerConfiguration()
                .withCustomJwt(new CoreRunCustomJWTAuthorizerConfiguration()
                        .withDiscoveryUrl(null)
                        .withAllowedAudience(List.of())
                        .withAllowedClients(List.of())
                        .withAllowedScopes(List.of()))
                .withKeyAuth(new CoreRunKeyAuthAuthorizerConfiguration().withApiKeys(List.of())));
        return ex;
    }

    @Test
    void identitySupplementDropsTemplatePlaceholders() {
        assertEquals("{\"authorizer_type\":\"IAM\"}", JsonUtils.toJSON(templateIdentity()));
    }

    @Test
    void identitySupplementKeepsConfiguredJwtVerbatim() {
        CoreRunIdentityCreateReqBodyEx ex = templateIdentity();
        ex.getAuthorizerConfiguration().getCustomJwt()
                .setDiscoveryUrl("https://example.com/.well-known/openid-configuration");

        assertEquals("{\"authorizer_type\":\"IAM\",\"authorizer_configuration\":{\"custom_jwt\":"
                + "{\"discovery_url\":\"https://example.com/.well-known/openid-configuration\","
                + "\"allowed_audience\":[],\"allowed_clients\":[],\"allowed_scopes\":[]}}}",
                JsonUtils.toJSON(ex));
    }

    @Test
    void identitySupplementKeepsConfiguredKeyAuthVerbatim() {
        CoreRunIdentityCreateReqBodyEx ex = templateIdentity();
        ex.getAuthorizerConfiguration().getKeyAuth()
                .setApiKeys(List.of(new CoreRunApiKey().withApiKey("k1").withApiKeyName("primary")));

        assertEquals("{\"authorizer_type\":\"IAM\",\"authorizer_configuration\":{\"key_auth\":"
                + "{\"api_keys\":[{\"api_key\":\"k1\",\"api_key_name\":\"primary\"}]}}}",
                JsonUtils.toJSON(ex));
    }

    @Test
    void identitySupplementDropsBlankDiscoveryUrl() {
        CoreRunIdentityCreateReqBodyEx ex = templateIdentity();
        ex.getAuthorizerConfiguration().getCustomJwt().setDiscoveryUrl("   ");

        assertEquals("{\"authorizer_type\":\"IAM\"}", JsonUtils.toJSON(ex));
    }

    @Test
    void identitySupplementWorksThroughParentTypedReference() {
        // This is the shape the generated client sees: withIdentityConfiguration(CoreRunIdentityCreateReqBody).
        CoreRunIdentityCreateReqBody declaredAsParent = templateIdentity();

        assertEquals("{\"authorizer_type\":\"IAM\"}", JsonUtils.toJSON(declaredAsParent));
    }

    @Test
    void createBodyCarriesSanitizedIdentityOnTheWire() {
        CreateCoreRuntimeRequestBody body = new CreateCoreRuntimeRequestBody()
                .withName("demo-agent")
                .withIdentityConfiguration(templateIdentity());

        // HcClient.buildRequestBody serializes exactly this object (the LocationType.Body field).
        String json = JsonUtils.toJSON(new CreateCoreRuntimeRequest().withBody(body).getBody());

        assertTrue(json.contains("\"identity_configuration\":{\"authorizer_type\":\"IAM\"}"), json);
        assertFalse(json.contains("discovery_url"), json);
        assertFalse(json.contains("custom_jwt"), json);
        assertFalse(json.contains("key_auth"), json);
    }

    @Test
    void generatedIdentityStillSendsPlaceholderBlocks() {
        // Negative control: the generated model drops the null discovery_url key (NON_NULL) but
        // keeps the empty placeholder blocks — exactly the payload the service rejects with
        // "Discovery URL length must be between 1 and 2048 characters".
        CoreRunIdentityCreateReqBody generated = new CoreRunIdentityCreateReqBody()
                .withAuthorizerType(CoreRunAuthorizerType.IAM)
                .withAuthorizerConfiguration(new CoreRunAuthorizerConfiguration()
                        .withCustomJwt(new CoreRunCustomJWTAuthorizerConfiguration()
                                .withAllowedAudience(List.of()))
                        .withKeyAuth(new CoreRunKeyAuthAuthorizerConfiguration().withApiKeys(List.of())));

        String json = JsonUtils.toJSON(generated);

        assertTrue(json.contains("\"authorizer_configuration\""), json);
        assertTrue(json.contains("\"custom_jwt\""), json);
        assertTrue(json.contains("\"key_auth\""), json);
        assertFalse(json.contains("discovery_url"),
                "upstream gap closed? delete CoreRunIdentityCreateReqBodyEx");
    }

    // ---------------------------------------------------------------- vpc placeholder (Problem B)

    /** The init template's network_config: PUBLIC mode with an unconfigured vpc_config. */
    private static CoreRunOutboundNetworkEx templateNetwork() {
        CoreRunOutboundNetworkEx ex = new CoreRunOutboundNetworkEx();
        ex.withNetworkMode(CoreRunOutboundNetwork.NetworkModeEnum.PUBLIC);
        ex.withVpcConfig(new CoreRunVpcConfig()
                .withVpcId(null)
                .withSubnetId(null)
                .withSecurityGroupIds(List.of()));
        return ex;
    }

    @Test
    void networkSupplementDropsPlaceholderVpcAndKeepsNetworkMode() {
        assertEquals("{\"network_mode\":\"PUBLIC\"}", JsonUtils.toJSON(templateNetwork()));
    }

    @Test
    void networkSupplementKeepsConfiguredVpcVerbatim() {
        CoreRunOutboundNetworkEx ex = new CoreRunOutboundNetworkEx();
        ex.withNetworkMode(CoreRunOutboundNetwork.NetworkModeEnum.VPC);
        ex.withVpcConfig(new CoreRunVpcConfig()
                .withVpcId("vpc-1")
                .withSubnetId("subnet-1")
                .withSecurityGroupIds(List.of("sg-1")));

        assertEquals("{\"network_mode\":\"VPC\",\"vpc_config\":{\"vpc_id\":\"vpc-1\","
                + "\"subnet_id\":\"subnet-1\",\"security_group_ids\":[\"sg-1\"]}}",
                JsonUtils.toJSON(ex));
    }

    @Test
    void networkSupplementDropsHalfConfiguredVpc() {
        CoreRunOutboundNetworkEx vpcOnly = templateNetwork();
        vpcOnly.getVpcConfig().setVpcId("vpc-1");
        assertEquals("{\"network_mode\":\"PUBLIC\"}", JsonUtils.toJSON(vpcOnly));

        CoreRunOutboundNetworkEx subnetOnly = templateNetwork();
        subnetOnly.getVpcConfig().setSubnetId("subnet-1");
        assertEquals("{\"network_mode\":\"PUBLIC\"}", JsonUtils.toJSON(subnetOnly));

        CoreRunOutboundNetworkEx blankSubnet = templateNetwork();
        blankSubnet.getVpcConfig().setVpcId("vpc-1");
        blankSubnet.getVpcConfig().setSubnetId("   ");
        assertEquals("{\"network_mode\":\"PUBLIC\"}", JsonUtils.toJSON(blankSubnet));
    }

    @Test
    void networkSupplementWorksThroughParentTypedReference() {
        CoreRunOutboundNetwork declaredAsParent = templateNetwork();

        assertEquals("{\"network_mode\":\"PUBLIC\"}", JsonUtils.toJSON(declaredAsParent));
    }

    @Test
    void createBodyCarriesSanitizedNetworkOnTheWire() {
        // Update no longer sends network_config: aligned with the upstream update definition.
        CreateCoreRuntimeRequestBody createBody = new CreateCoreRuntimeRequestBody()
                .withName("demo-agent")
                .withNetworkConfig(templateNetwork());
        String createJson = JsonUtils.toJSON(new CreateCoreRuntimeRequest().withBody(createBody).getBody());
        assertTrue(createJson.contains("\"network_config\":{\"network_mode\":\"PUBLIC\"}"), createJson);
    }

    @Test
    void generatedNetworkStillSendsPlaceholderVpc() {
        // Negative control: the generated model keeps the empty vpc_config block — exactly the
        // payload the service rejects with "子网ID不能为空".
        CoreRunOutboundNetwork generated = new CoreRunOutboundNetwork()
                .withNetworkMode(CoreRunOutboundNetwork.NetworkModeEnum.PUBLIC)
                .withVpcConfig(new CoreRunVpcConfig().withSecurityGroupIds(List.of()));

        String json = JsonUtils.toJSON(generated);

        assertTrue(json.contains("\"vpc_config\":{\"security_group_ids\":[]}"), json);
        assertFalse(json.contains("vpc_id"), json);
    }

    // ------------------------------------------ workload_identity_urn (upstream fixed in 3.1.227)

    private static final String WORKLOAD_URN =
            "agentIdentity:cn-southwest-2:6cb708a465b6475ab8157e844e5b4e7f:workloadIdentity:"
                    + "workloadIdentityDirectory/default/agent-my-agent";

    private static final String UUID_TEXT = "12345678-1234-1234-1234-123456789012";

    private static final String ITEM_JSON = "{\"id\":\"" + UUID_TEXT + "\","
            + "\"name\":\"my-agent\",\"description\":\"demo\",\"latest_version\":\"v1\","
            + "\"created_at\":\"2026-12-10T10:00:00+08:00\","
            + "\"agent_gateway_id\":\"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee\","
            + "\"updated_at\":\"2026-12-10T11:00:00+08:00\","
            + "\"workload_identity_urn\":\"" + WORKLOAD_URN + "\","
            + "\"tags\":[{\"key\":\"env\",\"value\":\"test\"}],\"arch\":\"arm64\"}";

    private static final String LIST_JSON = "{\"total\":1,\"items\":[" + ITEM_JSON + "]}";

    /**
     * The flat payload the service returns after a successful create/update/show: the fields the
     * generated responses declare directly on themselves (no {@code body} wrapper).
     */
    private static final String RUNTIME_JSON = "{\"id\":\"" + UUID_TEXT + "\","
            + "\"name\":\"my-agent\",\"description\":\"demo\",\"latest_version\":\"v1\","
            + "\"created_at\":\"2026-12-10T10:00:00+08:00\","
            + "\"agent_gateway_id\":\"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee\","
            + "\"updated_at\":\"2026-12-10T11:00:00+08:00\","
            + "\"workload_identity_urn\":\"" + WORKLOAD_URN + "\","
            + "\"tags\":[{\"key\":\"env\",\"value\":\"test\"}],\"arch\":\"arm64\","
            + "\"version_detail\":{\"version\":\"v1\",\"invoke_config\":{\"port\":8080,"
            + "\"protocol\":\"HTTP\"}}}";

    /**
     * Regression guard for the deleted U6 supplements ({@code CoreRunAgentRuntimeBasicEx},
     * {@code CoreRunAgentRuntimeEx}, {@code CreateCoreRuntimeResponseEx},
     * {@code UpdateCoreRuntimeResponseEx}, {@code ListCoreRuntimesResponseEx} and their custom
     * {@code HttpRequestDef}s): up to 3.1.226 the generated models typed
     * {@code workload_identity_urn} as {@code UUID} and threw on the URN the service returns. 3.1.227
     * types it as a {@code String}, so the generated list and the generated create/update responses
     * bind the real payload.
     */
    @Test
    void generatedListReadsTheWorkloadIdentityUrnAsString() {
        ListCoreRuntimesResponse response = JsonUtils.toObject(LIST_JSON, ListCoreRuntimesResponse.class);

        assertEquals(Integer.valueOf(1), response.getTotal());
        assertEquals(1, response.getItems().size());
        CoreRunAgentRuntimeBasic item = response.getItems().get(0);
        assertEquals(WORKLOAD_URN, item.getWorkloadIdentityUrn());
        assertEquals(UUID.fromString(UUID_TEXT), item.getId());
        assertEquals("my-agent", item.getName());
        assertEquals("demo", item.getDescription());
        assertEquals("v1", item.getLatestVersion());
        assertNotNull(item.getCreatedAt());
        assertNotNull(item.getUpdatedAt());
        assertEquals(UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"), item.getAgentGatewayId());
        assertEquals(CoreRunAgentRuntimeBasic.ArchEnum.ARM64, item.getArch());
        assertEquals(1, item.getTags().size());
        assertEquals("env", item.getTags().get(0).getKey());
    }

    @Test
    void generatedCreateAndUpdateResponsesReadTheWorkloadIdentityUrnAsString() {
        CreateCoreRuntimeResponse created = JsonUtils.toObject(RUNTIME_JSON, CreateCoreRuntimeResponse.class);
        UpdateCoreRuntimeResponse updated = JsonUtils.toObject(RUNTIME_JSON, UpdateCoreRuntimeResponse.class);
        ShowCoreRuntimeResponse shown = JsonUtils.toObject(RUNTIME_JSON, ShowCoreRuntimeResponse.class);

        for (String urn : new String[] {created.getWorkloadIdentityUrn(), updated.getWorkloadIdentityUrn(),
                shown.getWorkloadIdentityUrn()}) {
            assertEquals(WORKLOAD_URN, urn);
        }
        assertEquals(UUID.fromString(UUID_TEXT), created.getId());
        assertEquals(UUID.fromString(UUID_TEXT), updated.getId());
        assertEquals(UUID.fromString(UUID_TEXT), shown.getId());
        assertEquals("my-agent", created.getName());
        assertEquals("demo", created.getDescription());
        assertEquals("v1", created.getLatestVersion());
        assertNotNull(created.getCreatedAt());
        assertNotNull(created.getUpdatedAt());
        assertEquals(UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"), created.getAgentGatewayId());
        assertEquals(CreateCoreRuntimeResponse.ArchEnum.ARM64, created.getArch());
        assertEquals(1, created.getTags().size());
        assertEquals("env", created.getTags().get(0).getKey());
        // version_detail is the generated nested type, bound as-is.
        assertNotNull(created.getVersionDetail());
        assertEquals("v1", created.getVersionDetail().getVersion());
        assertEquals(Integer.valueOf(8080), created.getVersionDetail().getInvokeConfig().getPort());
    }

    // ---------------------------------------------------------------- request definition parity
    /**
     * Field-by-field parity against the real generated definition: same count, same order, and for
     * every field the same name, {@code LocationType}, {@code FieldExistence}, field type and inner
     * container type. Only the response type is allowed to differ.
     */
    private static <R> void assertRequestDefMirrors(HttpRequestDef<R, ?> generated, HttpRequestDef<R, ?> supplement) {
        assertEquals(generated.getMethod(), supplement.getMethod());
        assertEquals(generated.getUri(), supplement.getUri());
        assertEquals(generated.getName(), supplement.getName());
        assertEquals(generated.getContentType(), supplement.getContentType());
        assertEquals(generated.getRequestType(), supplement.getRequestType());

        List<Field<R, ?>> expectedFields = generated.getRequestFields();
        List<Field<R, ?>> actualFields = supplement.getRequestFields();
        assertEquals(expectedFields.size(), actualFields.size());
        for (int i = 0; i < expectedFields.size(); i++) {
            Field<R, ?> expected = expectedFields.get(i);
            Field<R, ?> actual = actualFields.get(i);
            assertEquals(expected.getName(), actual.getName(), "field order at index " + i);
            assertEquals(expected.getLocation(), actual.getLocation(), expected.getName());
            assertEquals(expected.getExistence(), actual.getExistence(), expected.getName());
            assertEquals(expected.getFieldType(), actual.getFieldType(), expected.getName());
            assertEquals(expected.getInnerContainerType(), actual.getInnerContainerType(), expected.getName());
            // Reachable by name too, not just by position.
            assertEquals(expected.getName(), supplement.getRequestField(expected.getName()).getName());
        }
    }

    // ---------------------------------------------------------------- space body supplement
    // Representative flat ShowCoreSpace wire (live service): explicit nulls inside the strategy
    // steps and free-form public_access/api_key maps that the CLI renders verbatim.
    private static final String SPACE_WIRE =
            "{\"id\":\"ff368977-4344-4b66-9017-738843f5dbdd\",\"name\":\"memory-13lfi9ee\",\"description\":null,"
                    + "\"message_ttl_hours\":2160,\"memory_extract_enabled\":true,\"memory_extract_idle_seconds\":10,"
                    + "\"memory_extract_max_tokens\":20480,\"memory_extract_max_messages\":10,"
                    + "\"memory_strategies_builtin\":[{\"id\":\"00000000-0000-0000-0000-000000000001\","
                    + "\"name\":\"Semantic Memory\",\"type\":\"semantic\",\"steps\":[{\"step_order\":1,"
                    + "\"step_type\":\"extraction\",\"isolation_level\":null,\"instruction\":\"extract\"},"
                    + "{\"step_order\":2,\"step_type\":null,\"isolation_level\":null,\"output_schema\":\"schema\"}]}],"
                    + "\"memory_strategies_customized\":null,\"vpc_id\":null,\"subnet_id\":null,"
                    + "\"public_access\":{\"domain_name\":\"memory.cn-southwest-2.huaweicloud-agentarts.com\",\"ip\":\"1.95.124.133\"},"
                    + "\"private_access\":null,\"api_key\":{\"id\":\"6b899ff9-413a-4199-9c74-8c41bb834333\",\"masked_key\":\"sk-***8a01\"},"
                    + "\"status\":\"running\",\"created_at\":\"2026-10-27T16:07:43.304527+08:00\","
                    + "\"updated_at\":\"2026-10-27T18:06:55.024645+08:00\"}";

    @Test
    void spaceSupplementKeepsFlatPayloadAndNestedNulls() {
        CoreSpaceEx space = JsonUtils.toObject(SPACE_WIRE, CoreSpaceEx.class);

        assertEquals("ff368977-4344-4b66-9017-738843f5dbdd", space.getId());
        assertEquals(2160, space.getMessageTtlHours());
        assertEquals("running", space.getStatus());
        assertTrue(space.isMemoryExtractEnabled());
        // Explicit nulls inside the strategy steps survive (the generated typed steps drop them).
        String json = JsonUtils.toJSON(space);
        assertTrue(json.contains("\"isolation_level\":null"), json);
        assertTrue(json.contains("\"step_type\":null"), json);
        assertTrue(json.contains("\"domain_name\":\"memory.cn-southwest-2.huaweicloud-agentarts.com\""), json);
        assertTrue(json.contains("\"masked_key\":\"sk-***8a01\""), json);
    }

    @Test
    void generatedCoreSpaceDropsNestedNulls() {
        // Negative control: the generated typed steps omit the explicit wire nulls.
        com.huaweicloud.sdk.agentarts.v1.model.CoreSpace generated =
                JsonUtils.toObject(SPACE_WIRE, com.huaweicloud.sdk.agentarts.v1.model.CoreSpace.class);
        String json = JsonUtils.toJSON(generated);

        assertFalse(json.contains("\"isolation_level\":null"),
                "upstream gap closed? revisit CoreSpaceEx");
        assertFalse(json.contains("\"step_type\":null"), json);
    }

    @Test
    void generatedSpaceResponseBindsTheFlatWireButDropsNestedNulls() {
        // 3.1.227 declares the flat space fields on the generated response itself (no body wrapper),
        // but the definition still declares no "body" response field and the bound sub-objects are
        // typed models that drop the explicit wire nulls. This is the gap CoreSpaceBodyMeta /
        // CoreSpaceResponseEx / CoreSpaceEx still fill.
        assertFalse(AgentArtsMeta.showCoreSpace.hasResponseField("body"));

        ShowCoreSpaceResponse generated = JsonUtils.toObject(SPACE_WIRE, ShowCoreSpaceResponse.class);

        assertEquals(UUID.fromString("ff368977-4344-4b66-9017-738843f5dbdd"), generated.getId());
        assertEquals(Integer.valueOf(2160), generated.getMessageTtlHours());
        String json = JsonUtils.toJSON(generated);
        assertFalse(json.contains("\"isolation_level\":null"),
                "upstream gap closed? revisit CoreSpaceBodyMeta / CoreSpaceResponseEx / CoreSpaceEx");
        assertFalse(json.contains("\"step_type\":null"), json);
    }

    @Test
    void spaceBodyMetaMirrorsGeneratedRequestsAndDeclaresBodyResponseField() {
        assertRequestDefMirrors(AgentArtsMeta.showCoreSpace, CoreSpaceBodyMeta.showCoreSpace);
        assertRequestDefMirrors(AgentArtsMeta.createCoreSpace, CoreSpaceBodyMeta.createCoreSpace);
        assertRequestDefMirrors(AgentArtsMeta.updateCoreSpace, CoreSpaceBodyMeta.updateCoreSpace);

        for (HttpRequestDef<?, CoreSpaceResponseEx> def : new HttpRequestDef[] {
                CoreSpaceBodyMeta.showCoreSpace, CoreSpaceBodyMeta.createCoreSpace, CoreSpaceBodyMeta.updateCoreSpace}) {
            assertEquals(CoreSpaceResponseEx.class, def.getResponseType());
            assertTrue(def.hasResponseField("body"), "the missing upstream declaration");
            assertEquals(LocationType.Body, def.getResponseField("body").getLocation());
            assertEquals(CoreSpaceEx.class, def.getResponseField("body").getFieldType());
        }
    }

    @Test
    void spaceBodyResponseFieldWritesThePayload() {
        CoreSpaceEx payload = JsonUtils.toObject(SPACE_WIRE, CoreSpaceEx.class);
        CoreSpaceResponseEx response = new CoreSpaceResponseEx();
        Field<CoreSpaceResponseEx, ?> body = CoreSpaceBodyMeta.showCoreSpace.getResponseField("body");

        body.writeValueSafe(response, payload, CoreSpaceEx.class);
        assertSame(payload, response.getBody());
    }

    // ------------------------------------------------- space list (upstream fixed in 3.1.226)
    private static final String SPACE_LIST_WIRE =
            "{\"spaces\":[{\"id\":\"ff368977-4344-4b66-9017-738843f5dbdd\",\"name\":\"memory-13lfi9ee\","
                    + "\"description\":null,\"status\":\"running\",\"memory_strategy_count\":5,"
                    + "\"message_ttl_hours\":2160,\"message_ttl_days\":90,\"tags\":[],"
                    + "\"created_at\":\"2026-10-27T16:07:43.304527+08:00\",\"updated_at\":\"2026-10-27T18:06:55.024645+08:00\"}],"
                    + "\"size\":1,\"total\":1}";

    @Test
    void generatedSpaceSummaryKeepsMessageTtlHours() {
        // Regression guard for deleting ListCoreSpacesMeta/ListCoreSpacesResponseEx: 3.1.226
        // declares message_ttl_hours on CoreSpaceSummary, so listCoreSpaces binds it directly.
        com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesResponse generated =
                JsonUtils.toObject(SPACE_LIST_WIRE, com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesResponse.class);

        assertEquals(1, generated.getTotal());
        assertEquals(2160, generated.getSpaces().get(0).getMessageTtlHours());
        assertTrue(JsonUtils.toJSON(generated).contains("message_ttl_hours"), JsonUtils.toJSON(generated));
    }

    // ---------------------------------------------------------------- gateway config carriers

    @Test
    void targetConfigurationSupplementEmitsRawMapVerbatim() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("mcp_server", Map.of("url", "https://example.com"));
        raw.put("custom_unknown", "keep-me");
        String json = JsonUtils.toJSON(new CoreGatewayTargetConfigurationEx(raw));
        assertTrue(json.contains("\"custom_unknown\":\"keep-me\""), json);
        assertTrue(json.contains("\"mcp_server\""), json);
    }

    @Test
    void targetConfigurationSupplementEmitsThroughParentTypedReference() {
        com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetConfiguration parent =
                new CoreGatewayTargetConfigurationEx(Map.of("openapi", Map.of("x", 1)));
        assertTrue(JsonUtils.toJSON(parent).contains("\"openapi\""));
    }

    @Test
    void generatedTargetConfigurationDropsUnknownKeys() {
        com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetConfiguration generated =
                JsonUtils.toObject("{\"custom_unknown\":\"x\",\"mcp_server\":{}}",
                        com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetConfiguration.class);
        assertFalse(JsonUtils.toJSON(generated).contains("custom_unknown"),
                "upstream gap closed? delete CoreGatewayTargetConfigurationEx");
    }

    @Test
    void credentialConfigurationSupplementEmitsRawMapVerbatim() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("credential_provider_type", "none");
        raw.put("extra_key", "keep-me");
        String json = JsonUtils.toJSON(new CoreGatewayCredentialProviderConfigurationEx(raw));
        assertTrue(json.contains("\"credential_provider_type\":\"none\""), json);
        assertTrue(json.contains("\"extra_key\":\"keep-me\""), json);
    }

    @Test
    void generatedCredentialConfigurationDropsUnknownKeys() {
        com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayCredentialProviderConfiguration generated =
                JsonUtils.toObject("{\"credential_provider_type\":\"none\",\"extra_key\":\"x\"}",
                        com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayCredentialProviderConfiguration.class);
        assertFalse(JsonUtils.toJSON(generated).contains("extra_key"),
                "upstream gap closed? delete CoreGatewayCredentialProviderConfigurationEx");
    }

    @Test
    void createTargetBodyCarriesRawConfigurationsOnTheWire() {
        com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequestBody body =
                new com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequestBody()
                        .withName("t")
                        .withTargetConfiguration(new CoreGatewayTargetConfigurationEx(
                                Map.of("mcp_server", Map.of("url", "u"), "extra", 1)))
                        .withCredentialProviderConfiguration(new CoreGatewayCredentialProviderConfigurationEx(
                                Map.of("credential_provider_type", "none", "extra", "e")));
        String json = JsonUtils.toJSON(new com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequest()
                .withBody(body).getBody());
        assertTrue(json.contains("\"extra\""), json);
        assertTrue(json.contains("\"credential_provider_type\":\"none\""), json);
        assertTrue(json.contains("\"name\":\"t\""), json);
    }

    // ---------------------------------------------------------------- bound request wire fidelity

    @Test
    void createGatewayBodyPreservesLegacyDefaultsOnTheWire() {
        com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody body =
                new com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody()
                        .withName("gw")
                        .withProtocolType(com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody
                                .ProtocolTypeEnum.fromValue("mcp"))
                        .withAuthorizerType(com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody
                                .AuthorizerTypeEnum.fromValue("iam"))
                        .withAgencyName("AgentArtsCoreGateway")
                        .withLogDeliveryConfiguration(
                                new com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayLogDeliveryConfigurationRequestBody()
                                        .withEnabled(false))
                        .withOutboundNetworkConfiguration(
                                new com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayOutboundNetworkConfiguration()
                                        .withNetworkMode(com.huaweicloud.sdk.agentarts.v1.model
                                                .CoreGatewayOutboundNetworkConfiguration.NetworkModeEnum.fromValue("public")));
        String json = JsonUtils.toJSON(body);
        assertTrue(json.contains("\"protocol_type\":\"mcp\""), json);
        assertTrue(json.contains("\"authorizer_type\":\"iam\""), json);
        assertTrue(json.contains("\"log_delivery_configuration\":{\"enabled\":false}"), json);
        assertTrue(json.contains("\"outbound_network_configuration\":{\"network_mode\":\"public\"}"), json);
    }

    @Test
    void createSpaceNetworkAccessPreservesLegacyShapeOnTheWire() {
        com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceNetworkRequestBody network =
                new com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceNetworkRequestBody()
                        .withPublicAccessEnable(false)
                        .withPrivateAccessConfig(
                                new com.huaweicloud.sdk.agentarts.v1.model.CoreSpacePrivateNetworkRequestBody()
                                        .withEnable(true).withVpcId("vpc").withSubnetId("subnet"));
        String json = JsonUtils.toJSON(network);
        assertTrue(json.contains("\"public_access_enable\":false"), json);
        assertTrue(json.contains("\"private_access_config\":{\"enable\":true,\"vpc_id\":\"vpc\",\"subnet_id\":\"subnet\"}"),
                json);
    }
}
