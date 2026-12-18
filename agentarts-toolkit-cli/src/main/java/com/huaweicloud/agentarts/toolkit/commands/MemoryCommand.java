package com.huaweicloud.agentarts.toolkit.commands;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceBodyMeta;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreSpaceResponseEx;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceListResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CoreSpacePrivateNetworkRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreSpaceTag;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceNetworkRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceRequestBody;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Memory space management subcommand group.
 *
 * <p>CLI command: manage memory spaces. Each subcommand routes its management-plane call through
 * {@link ControlPlaneClient} (control-plane AK/SK read from the environment via {@code Constants}) on
 * the shared upstream HcClient, and prints the result as JSON to stdout when {@code --output json} is
 * set. API-key creation and deletion call the generated {@code AgentArtsClient} invokers directly via
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}. Space show/create/update bind the
 * minimal typed supplements ({@link CoreSpaceResponseEx}/{@link CoreSpaceEx}): the generated space
 * definitions declare no {@code body} response field and the generated responses bind the flat wire
 * only into typed sub-models that drop the explicit wire nulls the CLI renders. The lossless
 * payload is read via {@code getBody()} and converted into the same
 * {@code SpaceInfo}/{@code SpaceListResponse} DTOs the legacy {@code MemoryClient} rendered, so stdout
 * is unchanged. Space list calls the generated {@code listCoreSpacesInvoker} directly since 3.1.226
 * declares {@code message_ttl_hours} on {@code CoreSpaceSummary}. Data-plane operations
 * (session/message/memory search and retrieval, API-Key auth) are
 * not part of this group and remain untouched.</p>
 */
@Command(
    name = "memory",
    mixinStandardHelpOptions = true,
    description = "Memory space management",
    subcommands = {
        MemoryCommand.Create.class,
        MemoryCommand.Get.class,
        MemoryCommand.List.class,
        MemoryCommand.Update.class,
        MemoryCommand.Delete.class,
        MemoryCommand.Status.class
    }
)
public class MemoryCommand implements Runnable {
    @Override
    public void run() {
        System.out.println("Use 'agentarts memory --help' for available subcommands.");
    }

    private static boolean isJson(String output) {
        return output != null && "json".equalsIgnoreCase(output.trim());
    }

    private static java.util.List<String> parseStrategies(String raw) {
        if (raw == null) return null;
        java.util.List<String> parsed = new ArrayList<>();
        for (String value : raw.split(",", -1)) {
            String strategy = value.trim();
            if (strategy.isEmpty()) {
                CliSupport.fail("Invalid memory strategies: values must be non-empty");
            }
            parsed.add(strategy);
        }
        return parsed;
    }

    private static java.util.List<Map<String, String>> parseTags(String raw) {
        if (raw == null) return null;
        java.util.List<Map<String, String>> parsed = new ArrayList<>();
        for (String pair : raw.split(",", -1)) {
            int separator = pair.indexOf('=');
            if (separator < 1) {
                CliSupport.fail("Invalid tags: use key=value pairs separated by commas");
            }
            String key = pair.substring(0, separator).trim();
            String value = pair.substring(separator + 1).trim();
            if (key.isEmpty()) {
                CliSupport.fail("Invalid tags: tag keys must be non-empty");
            }
            Map<String, String> tag = new LinkedHashMap<>();
            tag.put("key", key);
            tag.put("value", value);
            parsed.add(tag);
        }
        return parsed;
    }

    private static void validateTtl(Integer ttl) {
        if (ttl != null && (ttl < 1 || ttl > 8760)) {
            CliSupport.fail("Message TTL must be between 1 and 8760 hours");
        }
    }

    /** Bind the CLI's key=value tag maps to the generated tag type, preserving every pair. */
    private static java.util.List<CoreSpaceTag> toTags(java.util.List<Map<String, String>> parsedTags) {
        if (parsedTags == null) {
            return null;
        }
        java.util.List<CoreSpaceTag> tags = new ArrayList<>();
        for (Map<String, String> tag : parsedTags) {
            tags.add(new CoreSpaceTag().withKey(tag.get("key")).withValue(tag.get("value")));
        }
        return tags;
    }

    /** Bind built-in strategy names; {@code fromValue} keeps the exact wire string. */
    private static <E> java.util.List<E> toStrategies(java.util.List<String> parsed,
                                                      java.util.function.Function<String, E> fromValue) {
        if (parsed == null) {
            return null;
        }
        java.util.List<E> strategies = new ArrayList<>();
        for (String value : parsed) {
            strategies.add(fromValue.apply(value));
        }
        return strategies;
    }

    /**
     * Convert the supplemented space payload into the legacy rendering DTO. {@link CoreSpaceEx}
     * mirrors {@code SpaceInfo}'s field set, types and primitive defaults, so this conversion
     * reproduces the legacy {@code MAPPER.treeToValue(body, SpaceInfo.class)} byte-for-byte.
     */
    private static SpaceInfo toSpaceInfo(CoreSpaceEx body) {
        return body == null ? null : CliSupport.MAPPER.convertValue(body, SpaceInfo.class);
    }

    /**
     * Convert the list response into the legacy rendering DTO (spaces -> items).
     * Generated {@code CoreSpaceSummary} carries {@code OffsetDateTime}, so the conversion goes
     * through the java.time-aware upstream mapper (see {@link CliSupport#convertUpstream}).
     */
    private static SpaceListResponse toSpaceListResponse(ListCoreSpacesResponse response) {
        return CliSupport.convertUpstream(response, SpaceListResponse.class);
    }

    @Command(name = "create", mixinStandardHelpOptions = true, description = "Create a Memory Space")
    static class Create implements Runnable {
        @Parameters(index = "0", description = "Space name (1-128 chars)") String name;
        @Option(names = {"-t", "--ttl"}, description = "Message TTL in hours (1-8760)", defaultValue = "168") int ttl;
        @Option(names = {"-d", "--description"}) String description;
        @Option(names = "--extract-idle") Integer extractIdle;
        @Option(names = "--extract-tokens") Integer extractTokens;
        @Option(names = "--extract-messages") Integer extractMessages;
        @Option(names = {"-s", "--strategies"}, description = "Built-in strategies (comma-separated)") String strategies;
        @Option(names = "--tags", description = "Tags (key1=value1,key2=value2)") String tags;
        @Option(names = "--public", description = "Enable public access", defaultValue = "true") boolean publicAccess;
        @Option(names = "--vpc-id") String vpcId;
        @Option(names = "--subnet-id") String subnetId;
        @Option(names = {"-r", "--region"}) String region;
        @Option(names = {"-o", "--output"}, description = "Output format: table, json", defaultValue = "table") String output;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            if (name == null || name.isBlank() || name.trim().length() > 128) {
                CliSupport.fail("Space name must contain between 1 and 128 characters");
            }
            validateTtl(ttl);
            if ((vpcId == null) != (subnetId == null)
                    || (vpcId != null && (vpcId.isBlank() || subnetId.isBlank()))) {
                CliSupport.fail("Both non-empty VPC ID and subnet ID are required for private access");
            }
            java.util.List<String> parsedStrategies = parseStrategies(strategies);
            java.util.List<Map<String, String>> parsedTags = parseTags(tags);
            try {
                ControlPlaneClient control = new ControlPlaneClient(region, skipSsl);
                // Create the API key first — space creation requires api_key_id (legacy MemoryClient flow).
                CreateCoreSpaceApiKeyResponse keyResult = control.invoke("CreateCoreSpaceApiKey",
                        control.getSyncClient().createCoreSpaceApiKeyInvoker(new CreateCoreSpaceApiKeyRequest()));
                String apiKeyId = keyResult != null ? keyResult.getId() : null;
                String apiKeyValue = keyResult != null ? keyResult.getApiKey() : null;

                String privateVpcId = vpcId == null ? null : vpcId.trim();
                String privateSubnetId = subnetId == null ? null : subnetId.trim();
                CreateCoreSpaceNetworkRequestBody network = new CreateCoreSpaceNetworkRequestBody()
                        .withPublicAccessEnable(publicAccess);
                if (privateVpcId != null && privateSubnetId != null) {
                    network.withPrivateAccessConfig(new CoreSpacePrivateNetworkRequestBody()
                            .withEnable(true).withVpcId(privateVpcId).withSubnetId(privateSubnetId));
                }
                CreateCoreSpaceRequestBody body = new CreateCoreSpaceRequestBody()
                        .withName(name.trim())
                        .withMessageTtlHours(ttl)
                        .withDescription(description)
                        .withApiKeyId(apiKeyId)
                        .withTags(toTags(parsedTags))
                        .withNetworkAccess(network)
                        .withMemoryExtractIdleSeconds(extractIdle)
                        .withMemoryExtractMaxTokens(extractTokens)
                        .withMemoryExtractMaxMessages(extractMessages)
                        .withMemoryStrategiesBuiltin(toStrategies(parsedStrategies,
                                CreateCoreSpaceRequestBody.MemoryStrategiesBuiltinEnum::fromValue));
                CoreSpaceResponseEx response = control.invoke(
                        new CreateCoreSpaceRequest().withBody(body), CoreSpaceBodyMeta.createCoreSpace);
                SpaceInfo space = toSpaceInfo(response.getBody());
                // Inject the api_key into the response (server doesn't return it), as the legacy client did.
                if (space != null && apiKeyValue != null) {
                    space.setApiKey(apiKeyValue);
                }
                if (space != null && apiKeyId != null) {
                    space.setApiKeyId(apiKeyId);
                }
                if (isJson(output)) {
                    CliSupport.printJson(space);
                } else {
                    System.out.println("Space created successfully!");
                    System.out.println("  Space ID: " + space.getId());
                    System.out.println("  Status: " + (space.getStatus() != null ? space.getStatus() : "N/A"));
                }
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Failed to create memory space: " + e.getMessage());
            }
        }
    }

    @Command(name = "get", mixinStandardHelpOptions = true, description = "Get Space details")
    static class Get implements Runnable {
        @Parameters(index = "0", description = "Space ID") String spaceId;
        @Option(names = {"-r", "--region"}) String region;
        @Option(names = {"-o", "--output"}, defaultValue = "table") String output;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(region, skipSsl);
                CoreSpaceResponseEx response = control.invoke(
                        new ShowCoreSpaceRequest().withSpaceId(UUID.fromString(spaceId)),
                        CoreSpaceBodyMeta.showCoreSpace);
                SpaceInfo space = toSpaceInfo(response.getBody());
                if (isJson(output)) {
                    CliSupport.printJson(space);
                } else {
                    System.out.println("Space Details");
                    System.out.println("  Space ID: " + (space.getId() != null ? space.getId() : spaceId));
                    System.out.println("  Status: " + (space.getStatus() != null ? space.getStatus() : "N/A"));
                    System.out.println("  Message TTL: " + space.getMessageTtlHours() + " hours");
                }
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Failed to get memory space: " + e.getMessage());
            }
        }
    }

    @Command(name = "list", mixinStandardHelpOptions = true, description = "List Memory Spaces")
    static class List implements Runnable {
        @Option(names = {"-l", "--limit"}, defaultValue = "20") int limit;
        @Option(names = "--offset", defaultValue = "0") int offset;
        @Option(names = {"-r", "--region"}) String region;
        @Option(names = {"-o", "--output"}, defaultValue = "table") String output;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(region, skipSsl);
                ListCoreSpacesResponse response = control.invoke("ListCoreSpaces",
                        control.getSyncClient().listCoreSpacesInvoker(
                                new ListCoreSpacesRequest().withLimit(limit).withOffset(offset)));
                SpaceListResponse listResponse = toSpaceListResponse(response);
                // The generated list model carries no offset; report the requested one as legacy did.
                listResponse.setOffset(offset);
                if (isJson(output)) {
                    CliSupport.printJson(listResponse);
                } else {
                    int total = listResponse.getTotal() != 0 ? listResponse.getTotal()
                            : (listResponse.getItems() != null ? listResponse.getItems().size() : 0);
                    System.out.println("Spaces (Total: " + total + ")");
                    if (listResponse.getItems() != null) {
                        for (SpaceInfo space : listResponse.getItems()) {
                            System.out.println("  " + (space.getId() != null ? space.getId() : "N/A")
                                    + "  " + (space.getStatus() != null ? space.getStatus() : "N/A"));
                        }
                    }
                }
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Failed to list memory spaces: " + e.getMessage());
            }
        }
    }

    @Command(name = "update", mixinStandardHelpOptions = true, description = "Update a Memory Space")
    static class Update implements Runnable {
        @Parameters(index = "0", description = "Space ID") String spaceId;
        @Option(names = {"-t", "--ttl"}) Integer ttl;
        @Option(names = {"-d", "--description"}) String description;
        @Option(names = "--extract-idle") Integer extractIdle;
        @Option(names = "--extract-tokens") Integer extractTokens;
        @Option(names = "--extract-messages") Integer extractMessages;
        @Option(names = {"-s", "--strategies"}) String strategies;
        @Option(names = "--tags") String tags;
        @Option(names = {"-r", "--region"}) String region;
        @Option(names = {"-o", "--output"}, defaultValue = "table") String output;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            validateTtl(ttl);
            java.util.List<String> parsedStrategies = parseStrategies(strategies);
            java.util.List<Map<String, String>> parsedTags = parseTags(tags);
            try {
                ControlPlaneClient control = new ControlPlaneClient(region, skipSsl);
                UpdateCoreSpaceRequestBody body = new UpdateCoreSpaceRequestBody()
                        .withDescription(description)
                        .withMessageTtlHours(ttl)
                        .withMemoryExtractIdleSeconds(extractIdle)
                        .withMemoryExtractMaxTokens(extractTokens)
                        .withMemoryExtractMaxMessages(extractMessages)
                        .withTags(toTags(parsedTags))
                        .withMemoryStrategiesBuiltin(toStrategies(parsedStrategies,
                                UpdateCoreSpaceRequestBody.MemoryStrategiesBuiltinEnum::fromValue));
                CoreSpaceResponseEx response = control.invoke(
                        new UpdateCoreSpaceRequest().withSpaceId(UUID.fromString(spaceId)).withBody(body),
                        CoreSpaceBodyMeta.updateCoreSpace);
                SpaceInfo space = toSpaceInfo(response.getBody());
                if (isJson(output)) {
                    Map<String, Object> wrapper = new LinkedHashMap<>();
                    wrapper.put("space_id", spaceId);
                    wrapper.put("space", space);
                    CliSupport.printJson(wrapper);
                } else {
                    System.out.println("Space updated successfully!");
                    System.out.println("  Space ID: " + spaceId);
                }
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Failed to update memory space: " + e.getMessage());
            }
        }
    }

    @Command(name = "delete", mixinStandardHelpOptions = true, description = "Delete a Memory Space")
    static class Delete implements Runnable {
        @Parameters(index = "0", description = "Space ID") String spaceId;
        @Option(names = {"-r", "--region"}) String region;
        @Option(names = {"-f", "--force"}, description = "Force deletion without confirmation") boolean force;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            if (!CliSupport.confirmDestructiveAction("delete memory space '" + spaceId + "'", force)) {
                return;
            }
            try {
                ControlPlaneClient control = new ControlPlaneClient(region, skipSsl);
                control.invoke("DeleteCoreSpace", control.getSyncClient().deleteCoreSpaceInvoker(
                        new DeleteCoreSpaceRequest().withSpaceId(UUID.fromString(spaceId))));
                System.out.println("Space deleted successfully!");
                System.out.println("  Space ID: " + spaceId);
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Failed to delete memory space: " + e.getMessage());
            }
        }
    }

    @Command(name = "status", mixinStandardHelpOptions = true, description = "Check Space status")
    static class Status implements Runnable {
        @Parameters(index = "0", description = "Space ID") String spaceId;
        @Option(names = {"-r", "--region"}) String region;
        @Option(names = {"-o", "--output"}, defaultValue = "table") String output;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(region, skipSsl);
                CoreSpaceResponseEx response = control.invoke(
                        new ShowCoreSpaceRequest().withSpaceId(UUID.fromString(spaceId)),
                        CoreSpaceBodyMeta.showCoreSpace);
                SpaceInfo space = toSpaceInfo(response.getBody());
                if (isJson(output)) {
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("space_id", spaceId);
                    Map<String, Object> statusAvailable = new LinkedHashMap<>();
                    statusAvailable.put("status", space.getStatus() != null ? space.getStatus() : "unknown");
                    statusAvailable.put("message_ttl_hours", space.getMessageTtlHours());
                    statusAvailable.put("memory_extract_enabled", space.isMemoryExtractEnabled());
                    out.put("status_available", statusAvailable);
                    out.put("health_status", computeHealth(space.getStatus()));
                    CliSupport.printJson(out);
                } else {
                    System.out.println("Memory Space Status");
                    System.out.println("  Space ID: " + spaceId);
                    System.out.println("  Status: " + (space.getStatus() != null ? space.getStatus() : "unknown"));
                    System.out.println("  Health: " + computeHealth(space.getStatus()));
                }
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Failed to get memory space status: " + e.getMessage());
            }
        }

        private static String computeHealth(String status) {
            if (status == null) return "unknown";
            String s = status.toUpperCase();
            if (s.equals("ERROR") || s.equals("FAILED")) return "error";
            if (s.equals("STOPPED") || s.equals("INACTIVE")) return "warning";
            if (s.equals("ACTIVE") || s.equals("RUNNING") || s.equals("READY")) return "healthy";
            return "unknown";
        }
    }
}
