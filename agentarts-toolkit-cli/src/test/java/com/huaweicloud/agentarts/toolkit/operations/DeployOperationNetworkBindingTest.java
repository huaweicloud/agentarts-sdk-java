package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunOutboundNetworkEx;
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
 * Problem B: the init template's placeholder vpc_config must not reach the service: it is rejected
 * with "子网ID不能为空". Mirrors the Python SDK's _serialize_without_empty_vpc_config.
 *
 * <p>The placeholder handling now lives in the {@link CoreRunOutboundNetworkEx} supplement (custom
 * Jackson serializer), not in a Map-filtering helper. These tests bind the config Map straight to
 * the supplement — exactly what {@code DeployOperation.toCreateBody}/{@code toUpdateBody} do — and
 * assert the emitted JSON.</p>
 */
class DeployOperationNetworkBindingTest {

    private static Map<String, Object> publicNetworkWithPlaceholderVpc() {
        Map<String, Object> vpc = new LinkedHashMap<>();
        vpc.put("vpc_id", null);
        vpc.put("subnet_id", null);
        vpc.put("security_group_id", List.of());

        Map<String, Object> network = new LinkedHashMap<>();
        network.put("network_mode", "PUBLIC");
        network.put("vpc_config", vpc);
        return network;
    }

    /** The same direct binding DeployOperation performs: no pre-filtering of the config Map. */
    private static CoreRunOutboundNetworkEx bind(Map<String, Object> source) {
        return JsonUtils.MAPPER.convertValue(source, CoreRunOutboundNetworkEx.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> vpcOf(Map<String, Object> network) {
        return (Map<String, Object>) network.get("vpc_config");
    }

    @Test
    @DisplayName("Placeholder vpc_config is dropped, network_mode kept")
    void placeholderDropped() throws Exception {
        String json = JsonUtils.MAPPER.writeValueAsString(bind(publicNetworkWithPlaceholderVpc()));
        assertEquals("{\"network_mode\":\"PUBLIC\"}", json);
        assertFalse(json.contains("vpc_config"), json);
    }

    @Test
    @DisplayName("Fully configured vpc_config is kept")
    void configuredVpcKept() throws Exception {
        Map<String, Object> network = publicNetworkWithPlaceholderVpc();
        vpcOf(network).put("vpc_id", "vpc-1");
        vpcOf(network).put("subnet_id", "subnet-1");

        String json = JsonUtils.MAPPER.writeValueAsString(bind(network));
        assertEquals("{\"network_mode\":\"PUBLIC\",\"vpc_config\":"
                + "{\"vpc_id\":\"vpc-1\",\"subnet_id\":\"subnet-1\"}}", json);
    }

    @Test
    @DisplayName("Configured vpc_config keeps security_group_ids and VPC mode")
    void configuredVpcWithSecurityGroupsKept() throws Exception {
        Map<String, Object> network = publicNetworkWithPlaceholderVpc();
        network.put("network_mode", "VPC");
        vpcOf(network).put("vpc_id", "vpc-1");
        vpcOf(network).put("subnet_id", "subnet-1");
        vpcOf(network).put("security_group_ids", List.of("sg-1"));

        String json = JsonUtils.MAPPER.writeValueAsString(bind(network));
        assertEquals("{\"network_mode\":\"VPC\",\"vpc_config\":{\"vpc_id\":\"vpc-1\","
                + "\"subnet_id\":\"subnet-1\",\"security_group_ids\":[\"sg-1\"]}}", json);
    }

    @Test
    @DisplayName("Half configured vpc_config is dropped")
    void halfConfiguredDropped() throws Exception {
        Map<String, Object> vpcOnly = publicNetworkWithPlaceholderVpc();
        vpcOf(vpcOnly).put("vpc_id", "vpc-1");
        String json = JsonUtils.MAPPER.writeValueAsString(bind(vpcOnly));
        assertEquals("{\"network_mode\":\"PUBLIC\"}", json);
        assertFalse(json.contains("vpc_config"), json);

        Map<String, Object> subnetOnly = publicNetworkWithPlaceholderVpc();
        vpcOf(subnetOnly).put("subnet_id", "subnet-1");
        json = JsonUtils.MAPPER.writeValueAsString(bind(subnetOnly));
        assertEquals("{\"network_mode\":\"PUBLIC\"}", json);
        assertFalse(json.contains("vpc_config"), json);
    }

    @Test
    @DisplayName("Blank ids count as unconfigured")
    void blankIdsDropped() throws Exception {
        Map<String, Object> network = publicNetworkWithPlaceholderVpc();
        vpcOf(network).put("vpc_id", "vpc-1");
        vpcOf(network).put("subnet_id", "   ");

        String json = JsonUtils.MAPPER.writeValueAsString(bind(network));
        assertEquals("{\"network_mode\":\"PUBLIC\"}", json);
    }

    @Test
    @DisplayName("Null source stays null")
    void nullSource() {
        assertNull(bind(null));
    }

    @Test
    @DisplayName("Source map is not mutated")
    void sourceNotMutated() throws Exception {
        Map<String, Object> network = publicNetworkWithPlaceholderVpc();
        JsonUtils.MAPPER.writeValueAsString(bind(network));
        assertTrue(network.containsKey("vpc_config"));
        assertTrue(vpcOf(network).containsKey("vpc_id"));
        assertNull(vpcOf(network).get("vpc_id"));
        assertEquals("PUBLIC", network.get("network_mode"));
    }
}