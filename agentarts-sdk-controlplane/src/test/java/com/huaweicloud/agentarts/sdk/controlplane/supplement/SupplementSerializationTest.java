package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.agentarts.v1.AgentArtsMeta;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntime;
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
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRunInvokeConfig;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeResponse;
import com.huaweicloud.sdk.core.exception.SdkException;
import com.huaweicloud.sdk.core.http.Field;
import com.huaweicloud.sdk.core.http.FieldExistence;
import com.huaweicloud.sdk.core.http.HttpMethod;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    // -------------------------------------------- show runtime access endpoint (U6 keeps the supplement)

    @Test
    void generatedShowResponseBindsTopLevelAccessEndpoint() {
        // Upstream 3.1.226 declares the top-level field; the minimal response still exists only
        // because workload_identity_urn is typed UUID (U6), not because the field is missing.
        String json = "{\"id\":\"12345678-1234-1234-1234-123456789012\",\"name\":\"demo-agent\","
                + "\"access_endpoint\":\"demo-agent.agentarts.cn-southwest-2.myhuaweicloud.com\","
                + "\"version_detail\":{\"version\":\"v1\",\"invoke_config\":{\"port\":8080,"
                + "\"protocol\":\"HTTP\"}}}";

        ShowCoreRuntimeResponse generated = JsonUtils.toObject(json, ShowCoreRuntimeResponse.class);

        assertEquals("demo-agent.agentarts.cn-southwest-2.myhuaweicloud.com", generated.getAccessEndpoint());
        assertNotNull(generated.getVersionDetail());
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

    // ---------------------------------------------------------------- workload_identity_urn (Problem C / U6)

    private static final String WORKLOAD_URN =
            "agentIdentity:cn-southwest-2:6cb708a465b6475ab8157e844e5b4e7f:workloadIdentity:"
                    + "workloadIdentityDirectory/default/agent-my-agent";

    private static final String ITEM_JSON = "{\"id\":\"12345678-1234-1234-1234-123456789012\","
            + "\"name\":\"my-agent\",\"description\":\"demo\",\"latest_version\":\"v1\","
            + "\"created_at\":\"2026-12-10T10:00:00+08:00\","
            + "\"agent_gateway_id\":\"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee\","
            + "\"updated_at\":\"2026-12-10T11:00:00+08:00\","
            + "\"workload_identity_urn\":\"" + WORKLOAD_URN + "\","
            + "\"tags\":[{\"key\":\"env\",\"value\":\"test\"}],\"arch\":\"arm64\"}";

    private static final String LIST_JSON = "{\"total\":1,\"items\":[" + ITEM_JSON + "]}";

    @Test
    void listSupplementReadsUrnAsString() {
        ListCoreRuntimesResponseEx response = JsonUtils.toObject(LIST_JSON, ListCoreRuntimesResponseEx.class);

        assertNotNull(response);
        assertEquals(1, response.getTotal());
        assertEquals(1, response.getItems().size());
        CoreRunAgentRuntimeBasicEx item = response.getItems().get(0);
        assertEquals(WORKLOAD_URN, item.getWorkloadIdentityUrn());
        assertEquals(UUID.fromString("12345678-1234-1234-1234-123456789012"), item.getId());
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
    void generatedItemStillFailsOnUrn() {
        // Negative control: the generated UUID-typed field cannot parse the URN the service
        // returns, which is why every generated listCoreRuntimes call fails today.
        assertThrows(SdkException.class, () -> JsonUtils.toObject(ITEM_JSON, CoreRunAgentRuntimeBasic.class));
        assertThrows(SdkException.class, () -> JsonUtils.toObject(LIST_JSON, ListCoreRuntimesResponse.class));
    }

    @Test
    void supplementListRequestDefMirrorsGeneratedListCoreRuntimes() {
        HttpRequestDef<ListCoreRuntimesRequest, ListCoreRuntimesResponse> generated =
                AgentArtsMeta.listCoreRuntimes;
        HttpRequestDef<ListCoreRuntimesRequest, ListCoreRuntimesResponseEx> supplement =
                ListCoreRuntimesMeta.listCoreRuntimes;

        assertEquals(generated.getMethod(), supplement.getMethod());
        assertEquals(HttpMethod.GET, supplement.getMethod());
        assertEquals(generated.getUri(), supplement.getUri());
        assertEquals("/v1/core/runtimes", supplement.getUri());
        assertEquals(generated.getName(), supplement.getName());
        assertEquals(generated.getContentType(), supplement.getContentType());
        assertEquals(generated.getRequestType(), supplement.getRequestType());
        assertEquals(ListCoreRuntimesResponseEx.class, supplement.getResponseType());

        assertEquals(generated.getRequestFields().size(), supplement.getRequestFields().size());
        for (String field : new String[] {"runtime_ids", "name", "offset", "limit",
                "tag_key_exists", "tag_key_matches", "tag_value_matches", "tag_match_policy", "match_type"}) {
            assertEquals(LocationType.Query, supplement.getRequestField(field).getLocation(), field);
            assertEquals(FieldExistence.NULL_IGNORE, supplement.getRequestField(field).getExistence(), field);
        }
    }

    // ------------------------------------------------- create/update workload_identity_urn (U6)

    /**
     * The flat payload the service returns after a successful create/update: the same 11 fields the
     * generated responses declare directly on themselves (no {@code body} wrapper), with
     * {@code version_detail} included.
     */
    private static final String RUNTIME_JSON = "{\"id\":\"12345678-1234-1234-1234-123456789012\","
            + "\"name\":\"my-agent\",\"description\":\"demo\",\"latest_version\":\"v1\","
            + "\"created_at\":\"2026-12-10T10:00:00+08:00\","
            + "\"agent_gateway_id\":\"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee\","
            + "\"updated_at\":\"2026-12-10T11:00:00+08:00\","
            + "\"workload_identity_urn\":\"" + WORKLOAD_URN + "\","
            + "\"tags\":[{\"key\":\"env\",\"value\":\"test\"}],\"arch\":\"arm64\","
            + "\"version_detail\":{\"version\":\"v1\",\"invoke_config\":{\"port\":8080,"
            + "\"protocol\":\"HTTP\"}}}";

    @Test
    void createSupplementReadsUrnAsString() {
        assertRuntimePayload(JsonUtils.toObject(RUNTIME_JSON, CreateCoreRuntimeResponseEx.class));
    }

    @Test
    void updateSupplementReadsUrnAsString() {
        assertRuntimePayload(JsonUtils.toObject(RUNTIME_JSON, UpdateCoreRuntimeResponseEx.class));
    }

    /** Both response supplements carry the same flat mirror, so one assertion set covers both. */
    private static void assertRuntimePayload(CoreRunAgentRuntimeEx response) {
        assertNotNull(response);
        assertEquals(WORKLOAD_URN, response.getWorkloadIdentityUrn());
        assertEquals(UUID.fromString("12345678-1234-1234-1234-123456789012"), response.getId());
        assertEquals("my-agent", response.getName());
        assertEquals("demo", response.getDescription());
        assertEquals("v1", response.getLatestVersion());
        assertNotNull(response.getCreatedAt());
        assertNotNull(response.getUpdatedAt());
        assertEquals(UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"), response.getAgentGatewayId());
        assertEquals(CoreRunAgentRuntime.ArchEnum.ARM64, response.getArch());
        assertEquals(1, response.getTags().size());
        assertEquals("env", response.getTags().get(0).getKey());
        // version_detail reuses the generated type unchanged.
        assertNotNull(response.getVersionDetail());
        assertEquals("v1", response.getVersionDetail().getVersion());
        assertEquals(Integer.valueOf(8080), response.getVersionDetail().getInvokeConfig().getPort());
    }

    @Test
    void generatedCreateAndUpdateResponsesStillFailOnUrn() {
        // Negative control: this is the payload the service returned after the runtime was created
        // successfully. The generated UUID-typed field cannot parse the URN, which is why deploy
        // exited 1 even though the runtime existed server-side.
        assertThrows(SdkException.class, () -> JsonUtils.toObject(RUNTIME_JSON, CreateCoreRuntimeResponse.class));
        assertThrows(SdkException.class, () -> JsonUtils.toObject(RUNTIME_JSON, UpdateCoreRuntimeResponse.class));
    }

    @Test
    void generatedResponsesParseTheSamePayloadOnceTheUrnIsRemoved() {
        // Isolates the root cause: nothing else in the payload is at fault, only workload_identity_urn.
        String withoutUrn = RUNTIME_JSON.replace("\"workload_identity_urn\":\"" + WORKLOAD_URN + "\",", "");
        assertFalse(withoutUrn.contains("workload_identity_urn"), withoutUrn);

        assertEquals(UUID.fromString("12345678-1234-1234-1234-123456789012"),
                JsonUtils.toObject(withoutUrn, CreateCoreRuntimeResponse.class).getId());
        assertEquals(UUID.fromString("12345678-1234-1234-1234-123456789012"),
                JsonUtils.toObject(withoutUrn, UpdateCoreRuntimeResponse.class).getId());
    }

    @Test
    void runtimeMirrorDeclaresTheSameTwelveFieldsAsTheGeneratedResponses() {
        List<String> generatedCreate = jsonPropertyNames(CreateCoreRuntimeResponse.class);

        assertEquals(generatedCreate, jsonPropertyNames(UpdateCoreRuntimeResponse.class));
        assertEquals(generatedCreate, jsonPropertyNames(CoreRunAgentRuntimeEx.class));
        assertEquals(12, generatedCreate.size());
        // The generated responses are flat, so there is no "body" wrapper to mirror.
        assertFalse(generatedCreate.contains("body"), generatedCreate.toString());
    }

    @Test
    void runtimeMirrorRetypesOnlyWorkloadIdentityUrn() {
        for (String name : jsonPropertyNames(CreateCoreRuntimeResponse.class)) {
            java.lang.reflect.Field generated = jsonField(CreateCoreRuntimeResponse.class, name);
            java.lang.reflect.Field mirror = jsonField(CoreRunAgentRuntimeEx.class, name);
            if ("workload_identity_urn".equals(name)) {
                assertEquals(UUID.class, generated.getType(), name);
                assertEquals(String.class, mirror.getType(), name);
            } else if ("arch".equals(name)) {
                // Each generated class declares its own structurally identical ArchEnum; the mirror
                // reuses one of them instead of re-declaring it.
                assertEquals("ArchEnum", generated.getType().getSimpleName(), name);
                assertEquals(CoreRunAgentRuntime.ArchEnum.class, mirror.getType(), name);
            } else if ("status".equals(name)) {
                assertEquals("StatusEnum", generated.getType().getSimpleName(), name);
                assertEquals(CoreRunAgentRuntime.StatusEnum.class, mirror.getType(), name);
            } else {
                assertEquals(generated.getGenericType(), mirror.getGenericType(), name);
            }
        }
    }

    private static List<String> jsonPropertyNames(Class<?> type) {
        List<String> names = new ArrayList<>();
        for (java.lang.reflect.Field field : type.getDeclaredFields()) {
            JsonProperty property = field.getAnnotation(JsonProperty.class);
            if (property != null) {
                names.add(property.value());
            }
        }
        names.sort(String::compareTo);
        return names;
    }

    private static java.lang.reflect.Field jsonField(Class<?> type, String jsonName) {
        for (java.lang.reflect.Field field : type.getDeclaredFields()) {
            JsonProperty property = field.getAnnotation(JsonProperty.class);
            if (property != null && jsonName.equals(property.value())) {
                return field;
            }
        }
        throw new AssertionError("no @JsonProperty(\"" + jsonName + "\") on " + type.getSimpleName());
    }

    // ---------------------------------------------------------------- create/update definition parity

    @Test
    void supplementCreateRequestDefMirrorsGeneratedCreateCoreRuntime() {
        HttpRequestDef<CreateCoreRuntimeRequest, CreateCoreRuntimeResponse> generated =
                AgentArtsMeta.createCoreRuntime;
        HttpRequestDef<CreateCoreRuntimeRequest, CreateCoreRuntimeResponseEx> supplement =
                CreateCoreRuntimeMeta.createCoreRuntime;

        assertRequestDefMirrors(generated, supplement);
        assertEquals(HttpMethod.POST, supplement.getMethod());
        assertEquals("/v1/core/runtimes", supplement.getUri());
        assertEquals("CreateCoreRuntime", supplement.getName());
        assertEquals(CreateCoreRuntimeResponseEx.class, supplement.getResponseType());

        assertEquals(1, supplement.getRequestFields().size());
        assertEquals(LocationType.Body, supplement.getRequestField("body").getLocation());
        assertEquals(FieldExistence.NON_NULL_NON_EMPTY, supplement.getRequestField("body").getExistence());
        assertEquals(CreateCoreRuntimeRequestBody.class, supplement.getRequestField("body").getFieldType());
    }

    @Test
    void supplementUpdateRequestDefMirrorsGeneratedUpdateCoreRuntime() {
        HttpRequestDef<UpdateCoreRuntimeRequest, UpdateCoreRuntimeResponse> generated =
                AgentArtsMeta.updateCoreRuntime;
        HttpRequestDef<UpdateCoreRuntimeRequest, UpdateCoreRuntimeResponseEx> supplement =
                UpdateCoreRuntimeMeta.updateCoreRuntime;

        assertRequestDefMirrors(generated, supplement);
        assertEquals(HttpMethod.PUT, supplement.getMethod());
        assertEquals("/v1/core/runtimes/{runtime_id}", supplement.getUri());
        assertEquals("UpdateCoreRuntime", supplement.getName());
        assertEquals(UpdateCoreRuntimeResponseEx.class, supplement.getResponseType());

        assertEquals(2, supplement.getRequestFields().size());
        assertEquals(LocationType.Path, supplement.getRequestField("runtime_id").getLocation());
        assertEquals(FieldExistence.NON_NULL_NON_EMPTY,
                supplement.getRequestField("runtime_id").getExistence());
        assertEquals(UUID.class, supplement.getRequestField("runtime_id").getFieldType());
        assertEquals(LocationType.Body, supplement.getRequestField("body").getLocation());
        assertEquals(FieldExistence.NON_NULL_NON_EMPTY, supplement.getRequestField("body").getExistence());
        assertEquals(UpdateCoreRuntimeRequestBody.class, supplement.getRequestField("body").getFieldType());
    }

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

    @Test
    void supplementCreateDefReadsAndWritesTheGeneratedRequestBody() {
        // Metadata parity is not enough: the marshaller must actually bind the generated request.
        CreateCoreRuntimeRequestBody body = new CreateCoreRuntimeRequestBody().withName("my-agent");
        CreateCoreRuntimeRequest request = new CreateCoreRuntimeRequest().withBody(body);
        Field<CreateCoreRuntimeRequest, ?> field = CreateCoreRuntimeMeta.createCoreRuntime.getRequestField("body");

        assertSame(body, field.readValue(request).orElse(null));

        CreateCoreRuntimeRequest written = new CreateCoreRuntimeRequest();
        field.writeValueSafe(written, body, CreateCoreRuntimeRequestBody.class);
        assertSame(body, written.getBody());
    }

    @Test
    void supplementUpdateDefBindsPathIdAndBody() {
        UUID runtimeId = UUID.randomUUID();
        UpdateCoreRuntimeRequestBody body = new UpdateCoreRuntimeRequestBody().withDescription("updated");
        UpdateCoreRuntimeRequest request = new UpdateCoreRuntimeRequest().withRuntimeId(runtimeId).withBody(body);

        Field<UpdateCoreRuntimeRequest, ?> path = UpdateCoreRuntimeMeta.updateCoreRuntime.getRequestField("runtime_id");
        assertSame(runtimeId, path.readValue(request).orElse(null));

        Field<UpdateCoreRuntimeRequest, ?> bodyField = UpdateCoreRuntimeMeta.updateCoreRuntime.getRequestField("body");
        assertSame(body, bodyField.readValue(request).orElse(null));

        UpdateCoreRuntimeRequest written = new UpdateCoreRuntimeRequest();
        path.writeValueSafe(written, runtimeId, UUID.class);
        bodyField.writeValueSafe(written, body, UpdateCoreRuntimeRequestBody.class);
        assertEquals(runtimeId, written.getRuntimeId());
        assertSame(body, written.getBody());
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
    void generatedSpaceResponseBindsNothingFromTheFlatWire() {
        // Negative control: the generated definitions declare no "body" response field, so the flat
        // wire never reaches getBody() — this is the gap CoreSpaceBodyMeta supplies.
        com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceResponse generated =
                JsonUtils.toObject(SPACE_WIRE, com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceResponse.class);
        assertNull(generated.getBody(), "upstream gap closed? delete CoreSpaceBodyMeta");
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