package com.huaweicloud.agentarts.sdk.core.util;

/**
 * Host architecture detection, shared by the config defaults and the CLI's Docker build platform.
 *
 * <p>Mirrors the Python SDK's {@code detect_arch()} so both languages pick the same target on the
 * same machine. An unrecognised architecture falls back to arm64 because the AgentArts backend is
 * predominantly arm.</p>
 */
public final class HostArch {

    private HostArch() {
    }

    /** Runtime architecture value: {@code arm64} or {@code x86_64}. */
    public static String detectArch() {
        String machine = System.getProperty("os.arch", "").toLowerCase();
        if (machine.equals("aarch64") || machine.equals("arm64")) {
            return "arm64";
        }
        if (machine.equals("x86_64") || machine.equals("amd64")) {
            return "x86_64";
        }
        return "arm64";
    }

    /** Docker build platform matching {@link #detectArch()}: {@code linux/arm64} or {@code linux/amd64}. */
    public static String detectPlatform() {
        return platformForArch(detectArch());
    }

    /** Canonical runtime architecture: {@code arm64} or {@code x86_64}. */
    public static String normalizeArch(String arch) {
        String normalized = arch == null ? "" : arch.trim().toLowerCase();
        if (normalized.equals("aarch64") || normalized.equals("arm64")) {
            return "arm64";
        }
        if (normalized.equals("x86_64") || normalized.equals("amd64") || normalized.equals("x64")) {
            return "x86_64";
        }
        throw new IllegalArgumentException(
                "Unsupported runtime arch: " + arch + " (expected arm64 or x86_64)");
    }

    /** Docker build platform for a runtime architecture value. */
    public static String platformForArch(String arch) {
        return "x86_64".equals(normalizeArch(arch)) ? "linux/amd64" : "linux/arm64";
    }
}
