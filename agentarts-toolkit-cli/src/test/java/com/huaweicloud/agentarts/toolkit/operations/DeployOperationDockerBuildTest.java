package com.huaweicloud.agentarts.toolkit.operations;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The legacy Docker builder rejects {@code --provenance} with "unknown flag" (exit 125), and SWR
 * basic edition requires that builder via {@code DOCKER_BUILDKIT=0}.
 */
class DeployOperationDockerBuildTest {

    @Test
    @DisplayName("BuildKit unset: provenance flag present")
    void buildKitUnsetKeepsProvenance() {
        List<String> cmd = DeployOperation.dockerBuildCommand("my-agent", "latest", "linux/amd64", null);
        assertTrue(cmd.contains("--provenance=false"));
        assertTrue(cmd.contains("--platform=linux/amd64"));
    }

    @Test
    @DisplayName("BuildKit enabled: provenance flag present")
    void buildKitEnabledKeepsProvenance() {
        List<String> cmd = DeployOperation.dockerBuildCommand("my-agent", "latest", "linux/amd64", "1");
        assertTrue(cmd.contains("--provenance=false"));
    }

    @Test
    @DisplayName("BuildKit disabled: provenance flag omitted, platform kept")
    void buildKitDisabledOmitsProvenance() {
        List<String> cmd = DeployOperation.dockerBuildCommand("my-agent", "latest", "linux/amd64", "0");
        assertFalse(cmd.contains("--provenance=false"));
        assertTrue(cmd.contains("--platform=linux/amd64"));
        assertEquals(List.of("docker", "build", "--platform=linux/amd64",
                "-t", "my-agent:latest", "."), cmd);
    }

    @Test
    @DisplayName("Image name and tag are passed through unchanged")
    void nameAndTagPreserved() {
        List<String> cmd = DeployOperation.dockerBuildCommand("other", "v2", "linux/arm64", "0");
        assertTrue(cmd.contains("other:v2"));
        assertTrue(cmd.contains("--platform=linux/arm64"));
        assertEquals(".", cmd.get(cmd.size() - 1));
    }
}