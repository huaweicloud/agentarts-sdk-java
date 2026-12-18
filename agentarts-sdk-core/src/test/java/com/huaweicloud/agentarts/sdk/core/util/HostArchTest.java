package com.huaweicloud.agentarts.sdk.core.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Arch detection must agree with the Python SDK's detect_arch() on the same machine. */
class HostArchTest {

    private final String original = System.getProperty("os.arch");

    @AfterEach
    void restore() {
        if (original != null) {
            System.setProperty("os.arch", original);
        }
    }

    @Test
    void aarch64MapsToArm64() {
        System.setProperty("os.arch", "aarch64");
        assertEquals("arm64", HostArch.detectArch());
        assertEquals("linux/arm64", HostArch.detectPlatform());
    }

    @Test
    void arm64MapsToArm64() {
        System.setProperty("os.arch", "arm64");
        assertEquals("arm64", HostArch.detectArch());
    }

    @Test
    void amd64MapsToX86() {
        System.setProperty("os.arch", "amd64");
        assertEquals("x86_64", HostArch.detectArch());
        assertEquals("linux/amd64", HostArch.detectPlatform());
    }

    @Test
    void x8664MapsToX86() {
        System.setProperty("os.arch", "x86_64");
        assertEquals("x86_64", HostArch.detectArch());
    }

    @Test
    void caseInsensitive() {
        System.setProperty("os.arch", "AMD64");
        assertEquals("x86_64", HostArch.detectArch());
    }

    @Test
    void unknownFallsBackToArm64() {
        System.setProperty("os.arch", "sparc");
        assertEquals("arm64", HostArch.detectArch());
        assertEquals("linux/arm64", HostArch.detectPlatform());
    }

    @Test
    void archAndPlatformAlwaysAgree() {
        for (String arch : new String[]{"aarch64", "arm64", "amd64", "x86_64", "unknown"}) {
            System.setProperty("os.arch", arch);
            String expected = "x86_64".equals(HostArch.detectArch()) ? "linux/amd64" : "linux/arm64";
            assertEquals(expected, HostArch.detectPlatform());
        }
    }

    @Test
    void normalizeArchAcceptsAliases() {
        assertEquals("arm64", HostArch.normalizeArch("aarch64"));
        assertEquals("arm64", HostArch.normalizeArch("ARM64"));
        assertEquals("x86_64", HostArch.normalizeArch("amd64"));
        assertEquals("x86_64", HostArch.normalizeArch("x64"));
    }

    @Test
    void platformForArchMapsToDockerValues() {
        assertEquals("linux/arm64", HostArch.platformForArch("arm64"));
        assertEquals("linux/amd64", HostArch.platformForArch("x86_64"));
        assertEquals("linux/amd64", HostArch.platformForArch("amd64"));
    }

    @Test
    void platformForArchRejectsUnknownArch() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> HostArch.platformForArch("sparc"));
    }
}