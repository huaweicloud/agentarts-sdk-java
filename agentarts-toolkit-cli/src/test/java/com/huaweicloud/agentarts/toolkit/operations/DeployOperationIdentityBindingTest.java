package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunIdentityCreateReqBodyEx;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Problem A: the init template's placeholder authorizer blocks must not reach the service. Typed
 * binding drops an explicit {@code discovery_url: null} that the previous client used to send, and the
 * service then rejects the create with a discoveryUrl length validation error.
 *
 * <p>The placeholder handling now lives in the {@link CoreRunIdentityCreateReqBodyEx} supplement
 * (custom Jackson serializer), not in a Map-filtering helper. These tests bind the config Map
 * straight to the supplement — exactly what {@code DeployOperation.toCreateBody} does — and assert
 * the emitted JSON.</p>
 */
class DeployOperationIdentityBindingTest {

    private static Map<String, Object> templateIdentity() {
        Map<String, Object> jwt = new LinkedHashMap<>();
        jwt.put("discovery_url", null);
        jwt.put("allowed_audience", List.of());
        jwt.put("allowed_clients", List.of());
        jwt.put("allowed_scopes", List.of());

        Map<String, Object> keyAuth = new LinkedHashMap<>();
        keyAuth.put("api_keys", List.of());

        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("custom_jwt", jwt);
        auth.put("key_auth", keyAuth);

        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("authorizer_type", "IAM");
        identity.put("authorizer_configuration", auth);
        return identity;
    }

    /** The same direct binding DeployOperation performs: no pre-filtering of the config Map. */
    private static CoreRunIdentityCreateReqBodyEx bind(Map<String, Object> source) {
        return JsonUtils.MAPPER.convertValue(source, CoreRunIdentityCreateReqBodyEx.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> authOf(Map<String, Object> identity) {
        return (Map<String, Object>) identity.get("authorizer_configuration");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> blockOf(Map<String, Object> identity, String block) {
        return (Map<String, Object>) authOf(identity).get(block);
    }

    @Test
    @DisplayName("Unconfigured placeholders are omitted entirely")
    void placeholdersDropped() throws Exception {
        String json = JsonUtils.MAPPER.writeValueAsString(bind(templateIdentity()));
        assertEquals("{\"authorizer_type\":\"IAM\"}", json);
        assertFalse(json.contains("custom_jwt"), json);
        assertFalse(json.contains("key_auth"), json);
        assertFalse(json.contains("authorizer_configuration"), json);
        assertFalse(json.contains("discovery_url"), json);
    }

    @Test
    @DisplayName("Configured custom_jwt is kept verbatim")
    void configuredJwtKept() throws Exception {
        Map<String, Object> identity = templateIdentity();
        blockOf(identity, "custom_jwt").put("discovery_url",
                "https://example.com/.well-known/openid-configuration");

        String json = JsonUtils.MAPPER.writeValueAsString(bind(identity));
        assertEquals("{\"authorizer_type\":\"IAM\",\"authorizer_configuration\":{\"custom_jwt\":"
                + "{\"discovery_url\":\"https://example.com/.well-known/openid-configuration\","
                + "\"allowed_audience\":[],\"allowed_clients\":[],\"allowed_scopes\":[]}}}", json);
        assertFalse(json.contains("key_auth"), json);
    }

    @Test
    @DisplayName("Configured key_auth is kept verbatim")
    void configuredKeyAuthKept() throws Exception {
        Map<String, Object> identity = templateIdentity();
        blockOf(identity, "key_auth").put("api_keys",
                List.of(Map.of("api_key", "k1", "api_key_name", "primary")));

        String json = JsonUtils.MAPPER.writeValueAsString(bind(identity));
        assertEquals("{\"authorizer_type\":\"IAM\",\"authorizer_configuration\":{\"key_auth\":"
                + "{\"api_keys\":[{\"api_key\":\"k1\",\"api_key_name\":\"primary\"}]}}}", json);
        assertFalse(json.contains("custom_jwt"), json);
    }

    @Test
    @DisplayName("Both configured blocks are kept")
    void bothConfiguredBlocksKept() throws Exception {
        Map<String, Object> identity = templateIdentity();
        blockOf(identity, "custom_jwt").put("discovery_url", "https://example.com/oidc");
        blockOf(identity, "key_auth").put("api_keys", List.of(Map.of("api_key", "k1")));

        String json = JsonUtils.MAPPER.writeValueAsString(bind(identity));
        assertTrue(json.contains("\"custom_jwt\":{\"discovery_url\":\"https://example.com/oidc\""), json);
        assertTrue(json.contains("\"key_auth\":{\"api_keys\":[{\"api_key\":\"k1\"}]}"), json);
    }

    @Test
    @DisplayName("Blank discovery_url counts as unconfigured")
    void blankDiscoveryUrlDropped() throws Exception {
        Map<String, Object> identity = templateIdentity();
        blockOf(identity, "custom_jwt").put("discovery_url", "   ");

        String json = JsonUtils.MAPPER.writeValueAsString(bind(identity));
        assertEquals("{\"authorizer_type\":\"IAM\"}", json);
        assertFalse(json.contains("custom_jwt"), json);
    }

    @Test
    @DisplayName("Null source stays null")
    void nullSource() {
        assertNull(bind(null));
    }

    @Test
    @DisplayName("Source map is not mutated")
    void sourceNotMutated() throws Exception {
        Map<String, Object> identity = templateIdentity();
        JsonUtils.MAPPER.writeValueAsString(bind(identity));
        assertTrue(authOf(identity).containsKey("custom_jwt"));
        assertTrue(authOf(identity).containsKey("key_auth"));
        assertTrue(blockOf(identity, "custom_jwt").containsKey("discovery_url"));
        assertNull(blockOf(identity, "custom_jwt").get("discovery_url"));
        assertEquals(List.of(), blockOf(identity, "key_auth").get("api_keys"));
    }
}