package com.huaweicloud.agentarts.toolkit.operations;

import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreRunOutboundNetworkEx;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunArtifactSource;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunOutboundNetwork;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeployOperationConfigValidationTest {

    @Test
    void derivesPlatformFromArchAndRejectsExplicitConflicts() {
        assertEquals("linux/arm64", DeployOperation.resolvePlatform(null, null, "arm64"));
        assertEquals("linux/amd64", DeployOperation.resolvePlatform(null, "linux/amd64", "x86_64"));
        assertEquals("linux/arm64",
                DeployOperation.resolvePlatform(null, "linux/amd64", "arm64"));
        assertThrows(IllegalArgumentException.class,
                () -> DeployOperation.resolvePlatform("linux/amd64", null, "arm64"));
    }

    @Test
    void resolveArchNormalizesAliasesAndDefaultsWhenBlank() {
        assertEquals("arm64", DeployOperation.resolveArch("aarch64"));
        assertEquals("x86_64", DeployOperation.resolveArch("amd64"));
        assertEquals(com.huaweicloud.agentarts.sdk.core.util.HostArch.detectArch(),
                DeployOperation.resolveArch(" "));
        assertThrows(IllegalArgumentException.class, () -> DeployOperation.resolveArch("sparc"));
    }

    @Test
    void freePlatformKeepsAnExplicitPlatformRegardlessOfArch() {
        // Local mode, --skip-build and a configured image URL build no image for the runtime.
        assertEquals("linux/amd64", DeployOperation.resolveFreePlatform("linux/amd64", "arm64"));
        assertEquals("linux/arm64", DeployOperation.resolveFreePlatform(" ", "arm64"));
    }

    @Test
    void configuredArtifactUrlIgnoresBlankAndNullPlaceholders() {
        com.huaweicloud.agentarts.sdk.core.config.RuntimeConfig runtime =
                new com.huaweicloud.agentarts.sdk.core.config.RuntimeConfig();
        assertNull(DeployOperation.configuredArtifactUrl(runtime));
        runtime.setArtifactSource(new LinkedHashMap<>(Map.of("url", "null")));
        assertNull(DeployOperation.configuredArtifactUrl(runtime));
        runtime.setArtifactSource(new LinkedHashMap<>(Map.of("url", "swr.example.com/org/agent:v1")));
        assertEquals("swr.example.com/org/agent:v1", DeployOperation.configuredArtifactUrl(runtime));
    }

    @Test
    void mapsArtifactSourceKnownFields() {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("url", "swr.example.com/org/agent:v1");
        source.put("commands", List.of("echo ok"));
        source.put("swr_instance_id", null);

        CoreRunArtifactSource artifact = DeployOperation.toArtifactSource(source);

        assertEquals("swr.example.com/org/agent:v1", artifact.getUrl());
        assertEquals(List.of("echo ok"), artifact.getCommands());
    }

    @Test
    void rejectsUnsupportedOrUnknownArtifactFields() {
        Map<String, Object> unsupported = new LinkedHashMap<>();
        unsupported.put("swr_instance_id", "instance-id");
        assertThrows(IllegalArgumentException.class, () -> DeployOperation.toArtifactSource(unsupported));

        Map<String, Object> unknown = new LinkedHashMap<>();
        unknown.put("custom", "value");
        assertThrows(IllegalArgumentException.class, () -> DeployOperation.toArtifactSource(unknown));
    }

    @Test
    void mapsSecurityGroupSingularAliasAndDropsEmptyLists() {
        Map<String, Object> vpc = new LinkedHashMap<>();
        vpc.put("vpc_id", "vpc-1");
        vpc.put("subnet_id", "subnet-1");
        vpc.put("security_group_id", List.of("sg-1", "sg-2"));
        Map<String, Object> network = new LinkedHashMap<>();
        network.put("network_mode", "PUBLIC");
        network.put("vpc_config", vpc);

        CoreRunOutboundNetworkEx result = DeployOperation.toNetworkConfig(network);

        assertEquals(CoreRunOutboundNetwork.NetworkModeEnum.PUBLIC, result.getNetworkMode());
        assertEquals(List.of("sg-1", "sg-2"), result.getVpcConfig().getSecurityGroupIds());

        Map<String, Object> emptyGroups = new LinkedHashMap<>(vpc);
        emptyGroups.put("security_group_id", List.of());
        CoreRunOutboundNetworkEx emptyResult = DeployOperation.toNetworkConfig(
                Map.of("network_mode", "PUBLIC", "vpc_config", emptyGroups));
        assertNull(emptyResult.getVpcConfig().getSecurityGroupIds());
    }

    @Test
    void rejectsUnknownNetworkFields() {
        assertThrows(IllegalArgumentException.class, () -> DeployOperation.toNetworkConfig(
                Map.of("network_mode", "PUBLIC", "custom", "value")));
        assertThrows(IllegalArgumentException.class, () -> DeployOperation.toNetworkConfig(
                Map.of("network_mode", "PUBLIC",
                        "vpc_config", Map.of("vpc_id", "vpc-1", "custom", "value"))));
        assertThrows(IllegalArgumentException.class, () -> DeployOperation.toNetworkConfig(
                Map.of("network_mode", "PUBLIC", "vpc_config", Map.of(
                        "vpc_id", "vpc-1",
                        "security_group_id", List.of("sg-1"),
                        "security_group_ids", List.of("sg-1")))));
    }
}