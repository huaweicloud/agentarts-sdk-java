package com.huaweicloud.agentarts.toolkit.commands;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import picocli.CommandLine;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Shared helpers for CLI command implementations: JSON output and error handling.
 *
 * <p>Commands print results as pretty-printed JSON to stdout (matching the
 * reference CLI output format) and surface failures by printing to stderr and
 * raising a {@link CliFailure} (a {@code RuntimeException}). The {@code CommandLine}
 * is configured with an execution-exception handler that turns a {@link CliFailure}
 * into a non-zero exit code without dumping a stack trace.</p>
 */
public final class CliSupport {

    private CliSupport() {}

    /** Shared {@link ObjectMapper} (use the SDK singleton, never create new instances). */
    static final ObjectMapper MAPPER = JsonUtils.MAPPER;

    /**
     * Serialize and print a value as pretty JSON to stdout. Falls back to a
     * plain string representation if serialization fails.
     */
    public static void printJson(Object data) {
        if (data == null) {
            System.out.println("{}");
            return;
        }
        try {
            JsonNode redacted = redactSensitiveValues(MAPPER.valueToTree(data));
            System.out.println(MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(redacted));
        } catch (Exception e) {
            fail("Unable to serialize CLI output safely");
        }
    }

    /**
     * Serialize and print a generated upstream SDK model as pretty JSON to stdout.
     *
     * <p>The shared CLI {@link #MAPPER} has no {@code JavaTimeModule}, so it cannot serialize the
     * {@code OffsetDateTime} fields the generated responses declare. The upstream
     * {@code com.huaweicloud.sdk.core.utils.JsonUtils} mapper is java.time-aware and writes ISO-8601
     * text that matches the service wire (verified against live responses), so the model is
     * serialized there first, then run through the same redact + pretty pipeline as
     * {@link #printJson(Object)}. Key order is the model's declaration order.</p>
     */
    public static void printUpstreamJson(Object response) {
        if (response == null) {
            System.out.println("{}");
            return;
        }
        try {
            JsonNode tree = MAPPER.readTree(com.huaweicloud.sdk.core.utils.JsonUtils.toJSON(response));
            System.out.println(MAPPER.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(redactSensitiveValues(tree)));
        } catch (Exception e) {
            fail("Unable to serialize CLI output safely");
        }
    }

    /**
     * Convert a generated upstream response into a legacy rendering DTO.
     *
     * <p>The CLI {@link #MAPPER} has no {@code JavaTimeModule}, so {@code convertValue} cannot walk
     * generated models carrying {@code OffsetDateTime} fields. Serialize with the java.time-aware
     * upstream mapper first (the same pipeline as {@link #printUpstreamJson(Object)}), then bind the
     * JSON tree to the DTO.</p>
     */
    static <T> T convertUpstream(Object response, Class<T> type) {
        if (response == null) {
            return null;
        }
        try {
            return MAPPER.treeToValue(
                    MAPPER.readTree(com.huaweicloud.sdk.core.utils.JsonUtils.toJSON(response)), type);
        } catch (Exception e) {
            fail("Unable to convert upstream response safely");
            return null;
        }
    }

    /** Return a deep copy with credential-like fields replaced by a fixed marker. */
    public static JsonNode redactSensitiveValues(JsonNode source) {
        if (source == null) return MAPPER.nullNode();
        if (source.isObject()) {
            ObjectNode result = MAPPER.createObjectNode();
            source.properties().forEach(entry -> result.set(
                    entry.getKey(),
                    isSensitiveName(entry.getKey())
                            ? MAPPER.getNodeFactory().textNode("[REDACTED]")
                            : redactSensitiveValues(entry.getValue())));
            return result;
        }
        if (source.isArray()) {
            ArrayNode result = MAPPER.createArrayNode();
            source.forEach(value -> result.add(redactSensitiveValues(value)));
            return result;
        }
        return source.deepCopy();
    }

    /** Whether a field or environment-variable name is likely to contain credentials. */
    public static boolean isSensitiveName(String name) {
        if (name == null) return false;
        String normalized = name.toUpperCase(java.util.Locale.ROOT).replace('-', '_');
        return normalized.contains("PASSWORD")
                || normalized.contains("SECRET")
                || normalized.contains("TOKEN")
                || normalized.contains("API_KEY")
                || normalized.contains("ACCESS_KEY")
                || normalized.contains("PRIVATE_KEY")
                || normalized.contains("AUTHORIZATION")
                || normalized.contains("CREDENTIAL");
    }

    /** Resolve an explicitly supplied token, falling back to the reference CLI environment variable. */
    public static String resolveBearerToken(String explicitToken) {
        if (explicitToken != null && !explicitToken.isBlank()) {
            return explicitToken;
        }
        String environmentToken = System.getenv("BEARER_TOKEN");
        return environmentToken == null || environmentToken.isBlank() ? null : environmentToken;
    }

    /** Split a command string while preserving quoted arguments and safe backslash escapes. */
    public static List<String> parseCommandArguments(String command) {
        if (command == null || command.isBlank()) {
            fail("Command cannot be empty");
        }
        List<String> arguments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean singleQuoted = false;
        boolean doubleQuoted = false;
        boolean tokenStarted = false;
        for (int index = 0; index < command.length(); index++) {
            char character = command.charAt(index);
            if (character == '\'' && !doubleQuoted) {
                singleQuoted = !singleQuoted;
                tokenStarted = true;
            } else if (character == '"' && !singleQuoted) {
                doubleQuoted = !doubleQuoted;
                tokenStarted = true;
            } else if (character == '\\' && !singleQuoted) {
                if (index + 1 < command.length()) {
                    char next = command.charAt(index + 1);
                    if (Character.isWhitespace(next) || next == '\\' || next == '\'' || next == '"') {
                        current.append(next);
                        tokenStarted = true;
                        index++;
                    } else {
                        current.append(character);
                        tokenStarted = true;
                    }
                } else {
                    fail("Command cannot end with an escape character");
                }
            } else if (Character.isWhitespace(character) && !singleQuoted && !doubleQuoted) {
                if (tokenStarted) {
                    arguments.add(current.toString());
                    current.setLength(0);
                    tokenStarted = false;
                }
            } else {
                current.append(character);
                tokenStarted = true;
            }
        }
        if (singleQuoted || doubleQuoted) {
            fail("Command contains an unclosed quote");
        }
        if (tokenStarted) {
            arguments.add(current.toString());
        }
        if (arguments.isEmpty()) {
            fail("Command cannot be empty");
        }
        return arguments;
    }

    /** Read a regular file while enforcing a hard byte limit to avoid exhausting the CLI heap. */
    public static byte[] readFileBytes(Path path, long maximumBytes) {
        if (path == null || !Files.isRegularFile(path)) {
            fail("Local file not found: " + path);
        }
        if (maximumBytes < 1 || maximumBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("maximumBytes must be between 1 and Integer.MAX_VALUE");
        }
        try {
            long declaredSize = Files.size(path);
            if (declaredSize > maximumBytes) {
                fail("Local file exceeds the " + maximumBytes + " byte upload limit: " + path);
            }
            try (InputStream input = Files.newInputStream(path);
                 ByteArrayOutputStream output = new ByteArrayOutputStream(
                         (int) Math.min(declaredSize, 8192L))) {
                byte[] buffer = new byte[8192];
                long total = 0;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > maximumBytes) {
                        fail("Local file exceeds the " + maximumBytes
                                + " byte upload limit while being read: " + path);
                    }
                    output.write(buffer, 0, read);
                }
                return output.toByteArray();
            }
        } catch (CliFailure e) {
            throw e;
        } catch (IOException e) {
            fail("Failed to read file " + path + ": " + e.getMessage());
            return null; // unreachable
        }
    }

    /** Persist downloaded bytes through a same-directory temporary file. */
    public static Path writeFileAtomically(Path outputPath, byte[] bytes, boolean replaceExisting) {
        if (bytes == null) throw new IllegalArgumentException("bytes must not be null");
        return writeChunksAtomically(outputPath, List.of(bytes), replaceExisting);
    }

    /** Persist a bounded-memory byte stream through a same-directory temporary file. */
    public static Path writeChunksAtomically(Path outputPath, Iterable<byte[]> chunks,
                                             boolean replaceExisting) {
        if (outputPath == null) throw new IllegalArgumentException("outputPath must not be null");
        if (chunks == null) throw new IllegalArgumentException("chunks must not be null");
        Path target = outputPath.toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent == null) throw new IllegalArgumentException("Output path has no parent: " + outputPath);
        Path temporary = null;
        try {
            Files.createDirectories(parent);
            if (Files.exists(target) && !replaceExisting) {
                fail("Output file already exists; use --force to replace it: " + outputPath);
            }
            String filename = target.getFileName() != null ? target.getFileName().toString() : "download";
            temporary = Files.createTempFile(parent, "." + filename + ".", ".tmp");
            try (OutputStream output = Files.newOutputStream(
                    temporary, StandardOpenOption.TRUNCATE_EXISTING)) {
                for (byte[] chunk : chunks) {
                    if (chunk == null) {
                        throw new IllegalArgumentException("Download stream emitted a null chunk");
                    }
                    output.write(chunk);
                }
            }
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            try {
                if (replaceExisting) {
                    Files.move(temporary, target,
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
                }
            } catch (AtomicMoveNotSupportedException e) {
                if (replaceExisting) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.move(temporary, target);
                }
            }
            return target;
        } catch (CliFailure e) {
            throw e;
        } catch (IOException e) {
            fail("Failed to write output file " + outputPath + ": " + e.getMessage());
            return null; // unreachable
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // Best effort cleanup after the primary operation has already completed or failed.
                }
            }
        }
    }

    /** Read a sensitive value without echo when a console is available, or from piped stdin. */
    public static String readSecretValue(String prompt) {
        java.io.Console console = System.console();
        if (console != null) {
            char[] characters = console.readPassword("%s", prompt);
            if (characters == null) {
                fail("Sensitive value is required");
            }
            try {
                return new String(characters);
            } finally {
                java.util.Arrays.fill(characters, '\0');
            }
        }
        System.out.print(prompt);
        System.out.flush();
        try {
            String value = new BufferedReader(new InputStreamReader(
                    System.in, StandardCharsets.UTF_8)).readLine();
            if (value == null) {
                fail("Sensitive value is required; pipe it on stdin or provide the positional value");
            }
            return value;
        } catch (IOException e) {
            fail("Unable to read sensitive value from stdin");
            return null; // unreachable
        }
    }

    /**
     * Require explicit confirmation before a destructive operation. An EOF or
     * unreadable stdin is treated as a failure, so non-interactive callers must
     * deliberately supply the command's force flag.
     */
    public static boolean confirmDestructiveAction(String description, boolean force) {
        if (force) return true;
        System.out.print("Are you sure you want to " + description + "? [y/N]: ");
        System.out.flush();
        final String answer;
        try {
            answer = new BufferedReader(new InputStreamReader(
                    System.in, StandardCharsets.UTF_8)).readLine();
        } catch (IOException e) {
            fail("Unable to read confirmation; use --force for non-interactive execution");
            return false; // unreachable
        }
        if (answer == null) {
            fail("Confirmation required; use --force for non-interactive execution");
        }
        if (!"y".equalsIgnoreCase(answer.trim()) && !"yes".equalsIgnoreCase(answer.trim())) {
            System.out.println("Aborted.");
            return false;
        }
        return true;
    }

    /**
     * Print an error message to stderr and raise a {@link CliFailure} so the
     * CLI exits non-zero. The {@code CommandLine} execution-exception handler
     * turns this into exit code 1 without a stack trace.
     */
    static void fail(String message) {
        System.err.println(message);
        throw new CliFailure(message);
    }

    /**
     * Print an error message to stderr and raise a {@link CliFailure} so the
     * CLI exits non-zero. Public for cross-package operations that drive the CLI
     * flow but live outside {@code commands}.
     */
    public static void failCli(String message) {
        fail(message);
    }

    /**
     * Parse a JSON string into a {@code Map<String,Object>}. Returns {@code null}
     * when the input is blank. On invalid JSON, prints an error and raises
     * {@link CliFailure}.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> parseJsonMap(String json, String fieldName) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, Map.class);
        } catch (Exception e) {
            fail("Invalid JSON for " + fieldName + ": " + e.getMessage());
            return null; // unreachable — fail() throws
        }
    }

    /**
     * Configure a {@link CommandLine} so a {@link CliFailure} raised from a
     * command body produces exit code 1 without a noisy stack trace (the
     * message is already written to stderr by {@link #fail(String)}).
     */
    public static CommandLine withCleanExit(CommandLine cli) {
        cli.setExecutionExceptionHandler((ex, commandLine, parseResult) -> {
            if (ex instanceof CliFailure) {
                return 1;
            }
            // Unexpected error: surface the message, then exit non-zero.
            System.err.println("Error: " + ex.getMessage());
            return 1;
        });
        return cli;
    }

    /** Unchecked exception carrying a CLI failure (caught by the exit handler). */
    static final class CliFailure extends RuntimeException {
        CliFailure(String message) {
            super(message);
        }
    }
}
