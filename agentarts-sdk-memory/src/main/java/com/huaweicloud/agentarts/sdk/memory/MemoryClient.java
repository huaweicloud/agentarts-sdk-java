package com.huaweicloud.agentarts.sdk.memory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.core.Constants;
import com.huaweicloud.agentarts.sdk.core.SignMode;
import com.huaweicloud.agentarts.sdk.core.util.UrlUtils;
import com.huaweicloud.agentarts.sdk.memory.model.*;
import com.huaweicloud.agentarts.sdk.service.http.BaseHttpClient;
import com.huaweicloud.agentarts.sdk.service.http.RequestConfig;
import com.huaweicloud.agentarts.sdk.service.http.RequestResult;

import java.util.*;
import reactor.core.publisher.Mono;

/**
 * Memory client with dual-plane architecture (AK/SK control + API Key data).
 * Control plane operations use AK/SK signing.
 * Data plane operations use API Key (Bearer token) authentication.
 *
 * <h2>Control Plane (AK/SK signed):</h2>
 * <ul>
 *   <li>{@link #createSpace} / {@link #getSpace} / {@link #listSpaces}</li>
 *   <li>{@link #updateSpace} / {@link #deleteSpace} / {@link #createApiKey}</li>
 *   <li>{@link #createProfileTemplate} / {@link #listProfileTemplates} / {@link #getProfileTemplate}</li>
 *   <li>{@link #updateProfileTemplate} / {@link #deleteProfileTemplate}</li>
 * </ul>
 *
 * <h2>Data Plane (API Key auth):</h2>
 * <ul>
 *   <li>{@link #createMemorySession} / {@link #listMemorySessions} / {@link #getMemorySession}</li>
 *   <li>{@link #deleteMemorySession} / {@link #addMessages} / {@link #getLastKMessages}</li>
 *   <li>{@link #getMessage} / {@link #listMessages} / {@link #searchMemories}</li>
 *   <li>{@link #getMemory} / {@link #listMemories} / {@link #deleteMemory}</li>
 *   <li>{@link #createMemory} / {@link #updateMemory}</li>
 *   <li>{@link #createProfileMem} / {@link #listProfileMems} / {@link #getProfileMem}</li>
 *   <li>{@link #updateProfileMem} / {@link #deleteProfileMem}</li>
 * </ul>
 */
public class MemoryClient implements AutoCloseable {

    private static final ObjectMapper MAPPER = com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;

    private final String regionName;
    private final String apiKey;
    private final boolean verifySsl;

    private BaseHttpClient controlPlaneClient;
    private BaseHttpClient dataPlaneClient;

    /**
     * Create a MemoryClient with full configuration.
     *
     * @param regionName Huawei Cloud region (nullable, auto-detected if null)
     * @param apiKey     data plane API key for Bearer auth (nullable, falls back to env)
     * @param verifySsl  whether to verify SSL certificates
     */
    public MemoryClient(String regionName, String apiKey, boolean verifySsl) {
        this(regionName, apiKey, verifySsl, null, null);
    }

    MemoryClient(String regionName, String apiKey, boolean verifySsl,
                 BaseHttpClient controlPlaneClient, BaseHttpClient dataPlaneClient) {
        this.regionName = regionName != null ? regionName : Constants.getRegion();
        this.apiKey = apiKey;
        this.verifySsl = verifySsl;
        this.controlPlaneClient = controlPlaneClient;
        this.dataPlaneClient = dataPlaneClient;
    }

    /** Create a MemoryClient with SSL verification enabled. */
    public MemoryClient(String regionName, String apiKey) {
        this(regionName, apiKey, true);
    }

    /** Create a MemoryClient with default region and SSL settings. */
    public MemoryClient() {
        this(null, null, true);
    }

    // ========================
    // Lazy client initialization
    // ========================

    private synchronized BaseHttpClient getControlPlaneClient() {
        if (controlPlaneClient == null) {
            String endpoint = Constants.getMemoryEndpoint("control", regionName) + "/v1/core";
            RequestConfig config = RequestConfig.builder()
                    .baseUrl(endpoint)
                    .verifySsl(verifySsl)
                    .build();
            controlPlaneClient = new BaseHttpClient(config, true, SignMode.SDK_HMAC_SHA256, regionName);
        }
        return controlPlaneClient;
    }

    private synchronized BaseHttpClient getDataPlaneClient() {
        if (dataPlaneClient == null) {
            String endpoint = Constants.getMemoryEndpoint("data", regionName) + "/v1/core";
            RequestConfig config = RequestConfig.builder()
                    .baseUrl(endpoint)
                    .verifySsl(verifySsl)
                    .build();
            dataPlaneClient = new BaseHttpClient(config, false, SignMode.SDK_HMAC_SHA256, regionName);
            // Set API key auth
            String key = apiKey;
            if (key == null || key.isEmpty()) {
                key = System.getenv("HUAWEICLOUD_SDK_MEMORY_API_KEY");
            }
            if (com.huaweicloud.agentarts.sdk.core.util.JsonUtils.isNotBlank(key)) {
                dataPlaneClient.setAuthToken("Bearer", key);
            } else {
                dataPlaneClient.close();
                dataPlaneClient = null;
                throw new IllegalStateException(
                        "Memory data-plane API key is required; pass apiKey or set HUAWEICLOUD_SDK_MEMORY_API_KEY");
            }
        }
        return dataPlaneClient;
    }

    // ========================
    // Control Plane: Space management
    // ========================

    /**
     * Create a memory space (Control Plane, AK/SK signed).
     *
     * @param name             space name
     * @param messageTtlHours  message TTL in hours (default 168 = 7 days)
     * @param description      optional description
     * @return created space info
     */
    public SpaceInfo createSpace(String name, int messageTtlHours, String description) {
        return createSpace(
                name,
                messageTtlHours,
                description,
                null,
                null,
                null,
                null,
                true,
                null,
                null,
                null,
                null);
    }

    /** Create a memory space with every configuration option exposed by the Python SDK. */
    public SpaceInfo createSpace(
            String name,
            int messageTtlHours,
            String description,
            List<Map<String, String>> tags,
            Integer memoryExtractIdleSeconds,
            Integer memoryExtractMaxTokens,
            Integer memoryExtractMaxMessages,
            boolean publicAccessEnable,
            String privateVpcId,
            String privateSubnetId,
            List<String> memoryStrategiesBuiltin,
            List<Map<String, Object>> memoryStrategiesCustomized) {
        // Create API key first — space creation requires api_key_id
        ApiKeyInfo keyResult = createApiKey();
        String apiKeyId = keyResult != null ? keyResult.getId() : null;
        String apiKeyValue = keyResult != null ? keyResult.getApiKey() : null;

        Map<String, Object> networkAccess = new LinkedHashMap<>();
        networkAccess.put("public_access_enable", publicAccessEnable);
        if (privateVpcId != null && privateSubnetId != null) {
            networkAccess.put(
                    "private_access_config",
                    Map.of(
                            "enable", true,
                            "vpc_id", privateVpcId,
                            "subnet_id", privateSubnetId));
        }

        CreateSpaceRequest req = new CreateSpaceRequest()
                .withName(name)
                .withMessageTtlHours(messageTtlHours)
                .withDescription(description)
                .withApiKeyId(apiKeyId)
                .withTags(tags)
                .withNetworkAccess(networkAccess)
                .withMemoryExtractIdleSeconds(memoryExtractIdleSeconds)
                .withMemoryExtractMaxTokens(memoryExtractMaxTokens)
                .withMemoryExtractMaxMessages(memoryExtractMaxMessages)
                .withMemoryStrategiesBuiltin(memoryStrategiesBuiltin)
                .withMemoryStrategiesCustomized(memoryStrategiesCustomized);

        RequestResult result = getControlPlaneClient()
                .post("/spaces", null, req).block();
        SpaceInfo space = parseResult(result, SpaceInfo.class);
        // Inject the api_key into the response (server doesn't return it)
        if (space != null && apiKeyValue != null) {
            space.setApiKey(apiKeyValue);
        }
        if (space != null && apiKeyId != null) {
            space.setApiKeyId(apiKeyId);
        }
        return space;
    }

    /** Create a memory space with default TTL (168 hours). */
    public SpaceInfo createSpace(String name) {
        return createSpace(name, 168, null);
    }

    /** Get a memory space by ID (Control Plane). */
    public SpaceInfo getSpace(String spaceId) {
        RequestResult result = getControlPlaneClient()
                .get("/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")).block();
        return parseResult(result, SpaceInfo.class);
    }

    /** List memory spaces with pagination (Control Plane). */
    public SpaceListResponse listSpaces(int limit, int offset) {
        Map<String, List<String>> query = paginationQuery(limit, offset);
        RequestResult result = getControlPlaneClient()
                .request("GET", "/spaces", null, null, query).block();
        return parseResult(result, SpaceListResponse.class);
    }

    /** List memory spaces with default pagination (limit=20, offset=0). */
    public SpaceListResponse listSpaces() {
        return listSpaces(20, 0);
    }

    /** Update a memory space (Control Plane). Null fields are not updated. */
    public SpaceInfo updateSpace(String spaceId, String name, String description, Integer messageTtlHours) {
        return updateSpace(
                spaceId,
                name,
                description,
                messageTtlHours,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /** Update every mutable space field supported by the Python SDK. */
    public SpaceInfo updateSpace(
            String spaceId,
            String name,
            String description,
            Integer messageTtlHours,
            Boolean memoryExtractEnabled,
            Integer memoryExtractIdleSeconds,
            Integer memoryExtractMaxTokens,
            Integer memoryExtractMaxMessages,
            List<Map<String, String>> tags,
            List<String> memoryStrategiesBuiltin) {
        UpdateSpaceRequest req = new UpdateSpaceRequest()
                .withName(name)
                .withDescription(description)
                .withMessageTtlHours(messageTtlHours)
                .withMemoryExtractEnabled(memoryExtractEnabled)
                .withMemoryExtractIdleSeconds(memoryExtractIdleSeconds)
                .withMemoryExtractMaxTokens(memoryExtractMaxTokens)
                .withMemoryExtractMaxMessages(memoryExtractMaxMessages)
                .withTags(tags)
                .withMemoryStrategiesBuiltin(memoryStrategiesBuiltin);

        RequestResult result = getControlPlaneClient()
                .put("/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId"), null, req).block();
        return parseResult(result, SpaceInfo.class);
    }

    /** Delete a memory space (Control Plane). */
    public void deleteSpace(String spaceId) {
        ensureSuccess(getControlPlaneClient().delete(
                "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")).block());
    }

    /** Create an API key for data plane access (Control Plane). */
    public ApiKeyInfo createApiKey() {
        RequestResult result = getControlPlaneClient()
                .post("/space-keys", null, Map.of()).block();
        return parseResult(result, ApiKeyInfo.class);
    }

    // ========================
    // Data Plane: Session management
    // ========================

    /**
     * Create a memory session (Data Plane, API Key auth).
     *
     * @param spaceId     space ID
     * @param id          optional session ID (auto-generated if null)
     * @param actorId     optional actor identifier
     * @param assistantId optional assistant identifier
     * @return created session info
     */
    public SessionInfo createMemorySession(String spaceId, String id, String actorId, String assistantId) {
        return createMemorySession(spaceId, id, actorId, assistantId, null);
    }

    /** Create a memory session with optional metadata (Data Plane, API Key auth). */
    public SessionInfo createMemorySession(
            String spaceId,
            String id,
            String actorId,
            String assistantId,
            Map<String, Object> meta) {
        return createMemorySessionAsync(spaceId, id, actorId, assistantId, meta).block();
    }

    /**
     * Create a memory session with session auth and scope (Data Plane).
     *
     * <p>When {@code enableSessionAuth} is true the response carries a session
     * API key (see {@link SessionInfo#getApiKey()}). {@code scope} assigns the
     * session's business collection dimensions.</p>
     */
    public SessionInfo createMemorySession(
            String spaceId,
            String id,
            String actorId,
            String assistantId,
            Map<String, Object> meta,
            Boolean enableSessionAuth,
            Map<String, String> scope) {
        return createMemorySessionAsync(
                spaceId, id, actorId, assistantId, meta, enableSessionAuth, scope).block();
    }

    /** Create a memory session with auto-generated ID (Data Plane). */
    public SessionInfo createMemorySession(String spaceId) {
        return createMemorySession(spaceId, null, null, null);
    }

    /**
     * List sessions of a space with pagination and optional filters (Data Plane).
     *
     * @param spaceId space ID
     * @param limit   page size (1-100, server default 20)
     * @param offset  page offset (from 0)
     * @param filters optional actor / session-ID filters
     * @return paginated session list
     */
    public SessionListResponse listMemorySessions(
            String spaceId, int limit, int offset, SessionListFilter filters) {
        return listMemorySessionsAsync(spaceId, limit, offset, filters).block();
    }

    /** List sessions with default pagination (limit=20, offset=0, Data Plane). */
    public SessionListResponse listMemorySessions(String spaceId) {
        return listMemorySessions(spaceId, 20, 0, null);
    }

    /** Get a single session by ID (Data Plane). */
    public SessionInfo getMemorySession(String spaceId, String sessionId) {
        return getMemorySessionAsync(spaceId, sessionId).block();
    }

    /** Delete a session by ID (Data Plane). */
    public void deleteMemorySession(String spaceId, String sessionId) {
        deleteMemorySessionAsync(spaceId, sessionId).block();
    }

    // ========================
    // Data Plane: Messages
    // ========================

    /**
     * Add messages to a session (Data Plane).
     *
     * @param spaceId          space ID
     * @param sessionId        session ID
     * @param messages         list of TextMessage, ToolCallMessage, or ToolResultMessage
     * @param timestamp        optional message timestamp
     * @param idempotencyKey   optional idempotency key
     * @param isForceExtract   whether to force memory extraction
     * @return batch response with added messages
     */
    public MessageBatchResponse addMessages(String spaceId, String sessionId,
                                              List<?> messages,
                                              Long timestamp, String idempotencyKey,
                                              boolean isForceExtract) {
        return addMessagesAsync(spaceId, sessionId, messages, timestamp,
                idempotencyKey, isForceExtract).block();
    }

    /**
     * Add messages to a session (Data Plane).
     *
     * @param spaceId            space ID
     * @param sessionId          session ID
     * @param messages           list of TextMessage, ToolCallMessage, or ToolResultMessage
     * @param timestamp          optional message timestamp
     * @param idempotencyKey     optional idempotency key
     * @param isForceExtract     whether to force memory extraction
     * @param customExtractPrompt optional custom extraction instruction appended to the
     *                            strategy; server-side rule: requires
     *                            {@code isForceExtract=true}, omit otherwise
     * @return batch response with added messages
     */
    public MessageBatchResponse addMessages(String spaceId, String sessionId,
                                              List<?> messages,
                                              Long timestamp, String idempotencyKey,
                                              boolean isForceExtract, String customExtractPrompt) {
        return addMessagesAsync(spaceId, sessionId, messages, timestamp,
                idempotencyKey, isForceExtract, customExtractPrompt).block();
    }

    /** Add messages with a custom extraction prompt (forces extraction, as the
     *  server requires {@code is_force_extract=true} together with the prompt). */
    public MessageBatchResponse addMessages(String spaceId, String sessionId,
                                              List<?> messages, String customExtractPrompt) {
        return addMessages(spaceId, sessionId, messages, null, null, true, customExtractPrompt);
    }

    private static AddMessagesRequest buildAddMessagesRequest(
            List<?> messages, Long timestamp, String idempotencyKey, boolean isForceExtract,
            String customExtractPrompt) {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("messages must not be null or empty");
        }
        if (messages.size() > 100) {
            throw new IllegalArgumentException("messages can contain at most 100 items");
        }
        List<Map<String, Object>> msgDicts = new ArrayList<>();
        for (Object msg : messages) {
            if (msg instanceof TextMessage tm) {
                msgDicts.add(tm.toDict());
            } else if (msg instanceof ToolCallMessage tcm) {
                msgDicts.add(tcm.toDict());
            } else if (msg instanceof ToolResultMessage trm) {
                msgDicts.add(trm.toDict());
            } else {
                String type = msg == null ? "null" : msg.getClass().getName();
                throw new IllegalArgumentException(
                        "Unsupported message type: " + type + ". "
                        + "addMessages only accepts typed message objects (the SDK converts them "
                        + "to the backend's 'parts' format). Pass one of: "
                        + "TextMessage(role, content) for plain text, "
                        + "ToolCallMessage for tool invocations, "
                        + "ToolResultMessage for tool outputs. "
                        + "Raw Maps / LinkedHashMap / POJOs are not accepted. "
                        + "Example: List.of(new TextMessage(\"user\", \"hello\"))");
            }
        }

        return new AddMessagesRequest()
                .withMessages(msgDicts)
                .withTimestamp(timestamp)
                .withIdempotencyKey(idempotencyKey)
                .withIsForceExtract(isForceExtract)
                .withCustomExtractPrompt(customExtractPrompt);
    }

    /** Add messages with default options (Data Plane). */
    public MessageBatchResponse addMessages(String spaceId, String sessionId, List<?> messages) {
        return addMessages(spaceId, sessionId, messages, null, null, false);
    }

    /** Get the last K messages from a session (Data Plane). */
    public List<MessageInfo> getLastKMessages(String sessionId, int k, String spaceId) {
        return getLastKMessagesAsync(sessionId, k, spaceId).block();
    }

    /** Get a single message by ID (Data Plane). */
    public MessageInfo getMessage(String messageId, String spaceId, String sessionId) {
        return getMessageAsync(messageId, spaceId, sessionId).block();
    }

    /** List messages with pagination (Data Plane). */
    public MessageListResponse listMessages(String spaceId, String sessionId, int limit, int offset) {
        return listMessagesAsync(spaceId, sessionId, limit, offset).block();
    }

    /**
     * List messages with pagination, ordering and cursor pagination (Data Plane).
     *
     * <p>Pass the previous page's {@link MessageListResponse#getNextCursor()} as
     * {@code filters.cursor} to page through; stop when
     * {@link MessageListResponse#getHasMore()} is false.</p>
     */
    public MessageListResponse listMessages(
            String spaceId, String sessionId, int limit, int offset, MessageListFilter filters) {
        return listMessagesAsync(spaceId, sessionId, limit, offset, filters).block();
    }

    /**
     * List messages with default pagination (Data Plane).
     *
     * @deprecated The space-level messages path is not part of the official API —
     *             messages are always scoped to a session. Use
     *             {@link #listMessages(String, String, int, int)} or
     *             {@link #listMessages(String, String, int, int, MessageListFilter)}.
     */
    @Deprecated
    public MessageListResponse listMessages(String spaceId) {
        return listMessages(spaceId, null, 10, 0);
    }

    // ========================
    // Data Plane: Memories
    // ========================

    /** Search memories with optional filters (Data Plane). */
    public MemorySearchResponse searchMemories(String spaceId, MemorySearchFilter filters) {
        return searchMemoriesAsync(spaceId, filters).block();
    }

    /** Search memories without filters (Data Plane). */
    public MemorySearchResponse searchMemories(String spaceId) {
        return searchMemories(spaceId, null);
    }

    /** List memories with pagination and optional filters (Data Plane). */
    public MemoryListResponse listMemories(String spaceId, int limit, int offset, MemoryListFilter filters) {
        return listMemoriesAsync(spaceId, limit, offset, filters).block();
    }

    /** List memories with default pagination (Data Plane). */
    public MemoryListResponse listMemories(String spaceId) {
        return listMemories(spaceId, 10, 0, null);
    }

    /** Get a memory by ID (Data Plane). */
    public MemoryInfo getMemory(String spaceId, String memoryId) {
        return getMemoryAsync(spaceId, memoryId).block();
    }

    /** Delete a memory by ID (Data Plane). */
    public void deleteMemory(String spaceId, String memoryId) {
        deleteMemoryAsync(spaceId, memoryId).block();
    }

    // ========================
    // Data Plane: Memory records
    // ========================

    /**
     * Create a long-term memory record directly (Data Plane).
     *
     * <p>Requires {@code content} (1-16000 chars), {@code strategyType} and
     * {@code strategyId}; see {@link CreateMemoryRequest}.</p>
     */
    public MemoryInfo createMemory(String spaceId, CreateMemoryRequest request) {
        return createMemoryAsync(spaceId, request).block();
    }

    /**
     * Update a memory record (Data Plane). At least one of
     * {@code content} or {@code meta} must be set.
     */
    public MemoryInfo updateMemory(String spaceId, String memoryId, UpdateMemoryRequest request) {
        return updateMemoryAsync(spaceId, memoryId, request).block();
    }

    // ========================
    // Data Plane: Profile memories
    // ========================

    /**
     * Create a profile memory from a template (Data Plane).
     *
     * <p>Requires {@code templateId}, a {@code scope} locator string of
     * {@code "dimension:value"} pairs joined with {@code ;} (key set must equal
     * the template's scope keys) and a non-empty {@code schema} of
     * {@link ProfileMemValue} items.</p>
     */
    public ProfileMemInfo createProfileMem(String spaceId, CreateProfileMemRequest request) {
        return createProfileMemAsync(spaceId, request).block();
    }

    /**
     * List profile memories with pagination and optional filters (Data Plane).
     *
     * @param filters optional template / scope / time-range filters
     */
    public ProfileMemListResponse listProfileMems(
            String spaceId, int limit, int offset, ProfileMemListFilter filters) {
        return listProfileMemsAsync(spaceId, limit, offset, filters).block();
    }

    /** List profile memories with default pagination (Data Plane). */
    public ProfileMemListResponse listProfileMems(String spaceId) {
        return listProfileMems(spaceId, 20, 0, null);
    }

    /** Get a profile memory by ID (Data Plane). */
    public ProfileMemInfo getProfileMem(String spaceId, String profileId) {
        return getProfileMemAsync(spaceId, profileId).block();
    }

    /** Update profile memory attribute values (Data Plane). */
    public ProfileMemInfo updateProfileMem(
            String spaceId, String profileId, UpdateProfileMemRequest request) {
        return updateProfileMemAsync(spaceId, profileId, request).block();
    }

    /** Delete a profile memory by ID (Data Plane). */
    public void deleteProfileMem(String spaceId, String profileId) {
        deleteProfileMemAsync(spaceId, profileId).block();
    }

    // ========================
    // Control Plane: Profile templates
    // ========================

    /**
     * Create a profile template (Control Plane, AK/SK signed).
     *
     * <p>Requires {@code name}, {@code scopeKeys} (1-8 non-repeating dimension
     * names), {@code prompt} and {@code schema} (1-200 attribute definitions);
     * see {@link CreateProfileTemplateRequest}.</p>
     */
    public ProfileTemplateInfo createProfileTemplate(
            String spaceId, CreateProfileTemplateRequest request) {
        return createProfileTemplateAsync(spaceId, request).block();
    }

    /**
     * List profile templates with pagination and optional filters (Control Plane).
     * Returns summaries without {@code prompt}/{@code schema}; the server-side
     * {@code limit} range is 1-20 (default 20).
     */
    public ProfileTemplateListResponse listProfileTemplates(
            String spaceId, int limit, int offset, ProfileTemplateListFilter filters) {
        return listProfileTemplatesAsync(spaceId, limit, offset, filters).block();
    }

    /** List profile templates with default pagination (Control Plane). */
    public ProfileTemplateListResponse listProfileTemplates(String spaceId) {
        return listProfileTemplates(spaceId, 20, 0, null);
    }

    /** Get a profile template with full detail by ID (Control Plane). */
    public ProfileTemplateInfo getProfileTemplate(String spaceId, String templateId) {
        return getProfileTemplateAsync(spaceId, templateId).block();
    }

    /**
     * Update a profile template (Control Plane). Null fields are not updated;
     * {@code scopeKeys}/{@code schema} replace wholesale when present.
     */
    public ProfileTemplateInfo updateProfileTemplate(
            String spaceId, String templateId, UpdateProfileTemplateRequest request) {
        return updateProfileTemplateAsync(spaceId, templateId, request).block();
    }

    /** Delete a profile template by ID (Control Plane).
     *
     *  <p>The template must be disabled first — update it with
     *  {@code enabled=false} before deleting.</p>
     */
    public void deleteProfileTemplate(String spaceId, String templateId) {
        deleteProfileTemplateAsync(spaceId, templateId).block();
    }

    // ========================
    // Helpers
    // ========================

    private static void requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be null or blank");
        }
    }

    private static void validateCreateMemoryRequest(CreateMemoryRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        requireNonBlank(request.getContent(), "content");
        if (request.getContent().length() > 16000) {
            throw new IllegalArgumentException("content length must be 1-16000");
        }
        requireNonBlank(request.getStrategyType(), "strategyType");
        requireNonBlank(request.getStrategyId(), "strategyId");
    }

    private static void validateUpdateMemoryRequest(UpdateMemoryRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        if (request.getContent() == null && request.getMeta() == null) {
            throw new IllegalArgumentException("at least one of content or meta must be set");
        }
        if (request.getContent() != null) {
            requireNonBlank(request.getContent(), "content");
        }
    }

    /** Profile scope locator: "dimension:value" pairs joined with ';', 1-8 pairs. */
    private static void validateProfileScope(String scope) {
        requireNonBlank(scope, "scope");
        String[] pairs = scope.split(";");
        if (pairs.length > 8) {
            throw new IllegalArgumentException("scope must contain 1-8 dimension pairs");
        }
        for (String pair : pairs) {
            int sep = pair.indexOf(':');
            if (sep <= 0 || sep == pair.length() - 1) {
                throw new IllegalArgumentException(
                        "scope must be \"dimension:value\" pairs joined with ';' — bad pair: '" + pair + "'");
            }
        }
    }

    private static void validateProfileMemValues(List<ProfileMemValue> schema) {
        if (schema == null || schema.isEmpty()) {
            throw new IllegalArgumentException("schema must not be null or empty");
        }
        if (schema.size() > 200) {
            throw new IllegalArgumentException("schema supports at most 200 items");
        }
        for (ProfileMemValue item : schema) {
            if (item == null || item.getName() == null || item.getName().isBlank()
                    || item.getValue() == null) {
                throw new IllegalArgumentException(
                        "each schema item requires a non-blank name and a non-null value");
            }
        }
    }

    private static void validateProfileTemplateSchema(List<ProfileTemplateSchema> schema) {
        if (schema == null || schema.isEmpty()) {
            throw new IllegalArgumentException("schema must not be null or empty");
        }
        if (schema.size() > 200) {
            throw new IllegalArgumentException("schema supports at most 200 items");
        }
        for (ProfileTemplateSchema item : schema) {
            if (item == null || item.getName() == null || item.getName().isBlank()
                    || item.getType() == null || item.getType().isBlank()) {
                throw new IllegalArgumentException(
                        "each schema item requires a non-blank name and type");
            }
        }
    }

    private static void validateScopeKeys(List<String> scopeKeys) {
        if (scopeKeys == null || scopeKeys.isEmpty()) {
            throw new IllegalArgumentException("scopeKeys must contain 1-8 dimension names");
        }
        if (scopeKeys.size() > 8) {
            throw new IllegalArgumentException("scopeKeys supports at most 8 entries");
        }
        if (new HashSet<>(scopeKeys).size() != scopeKeys.size()) {
            throw new IllegalArgumentException("scopeKeys must not repeat");
        }
    }

    private static void validateCreateProfileMemRequest(CreateProfileMemRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        requireNonBlank(request.getTemplateId(), "templateId");
        validateProfileScope(request.getScope());
        validateProfileMemValues(request.getSchema());
    }

    private static void validateCreateProfileTemplateRequest(CreateProfileTemplateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        requireNonBlank(request.getName(), "name");
        requireNonBlank(request.getPrompt(), "prompt");
        validateScopeKeys(request.getScopeKeys());
        validateProfileTemplateSchema(request.getSchema());
    }

    private static void validateUpdateProfileTemplateRequest(UpdateProfileTemplateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        if (request.getScopeKeys() != null) {
            validateScopeKeys(request.getScopeKeys());
        }
        if (request.getSchema() != null) {
            validateProfileTemplateSchema(request.getSchema());
        }
    }

    private static Map<String, List<String>> paginationQuery(int limit, int offset) {
        Map<String, List<String>> query = new LinkedHashMap<>();
        query.put("limit", List.of(String.valueOf(limit)));
        query.put("offset", List.of(String.valueOf(offset)));
        return query;
    }

    private <T> T parseResult(RequestResult result, Class<T> type) {
        if (result == null || !result.isSuccess()) {
            int status = result != null ? result.getStatusCode() : 0;
            String err = result != null ? result.getError() : "null response";
            throw new APIException(status, "memory_api", err);
        }
        try {
            JsonNode data = result.getDataAsJson();
            if (data != null) {
                return MAPPER.treeToValue(data, type);
            }
            return null;
        } catch (Exception e) {
            throw new APIException(result.getStatusCode(), "memory_api",
                    "Failed to parse response: " + e.getMessage(), e);
        }
    }

    private void ensureSuccess(RequestResult result) {
        if (result == null || !result.isSuccess()) {
            int status = result != null ? result.getStatusCode() : 0;
            String err = result != null ? result.getError() : "null response";
            throw new APIException(status, "memory_api", err);
        }
    }

    @Override
    public synchronized void close() {
        if (controlPlaneClient != null) {
            controlPlaneClient.close();
            controlPlaneClient = null;
        }
        if (dataPlaneClient != null) {
            dataPlaneClient.close();
            dataPlaneClient = null;
        }
    }

    public String getRegionName() { return regionName; }

    // ========================
    // Async (Reactor) variants
    // ========================
    //
    // Each method is cold and composes BaseHttpClient's non-blocking transport.
    // Synchronous methods above are compatibility wrappers around this core.

    /** Async variant of {@link #createMemorySession(String, String, String, String, Map)}. */
    public Mono<SessionInfo> createMemorySessionAsync(
            String spaceId,
            String id,
            String actorId,
            String assistantId,
            Map<String, Object> meta) {
        return createMemorySessionAsync(spaceId, id, actorId, assistantId, meta, null, null);
    }

    /** Async variant of {@link #createMemorySession(String, String, String, String, Map, Boolean, Map)}. */
    public Mono<SessionInfo> createMemorySessionAsync(
            String spaceId,
            String id,
            String actorId,
            String assistantId,
            Map<String, Object> meta,
            Boolean enableSessionAuth,
            Map<String, String> scope) {
        return Mono.defer(() -> {
            CreateMemorySessionRequest request = new CreateMemorySessionRequest()
                    .withId(id)
                    .withActorId(actorId)
                    .withAssistantId(assistantId)
                    .withEnableSessionAuth(enableSessionAuth)
                    .withMeta(meta)
                    .withScope(scope);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/sessions";
            return getDataPlaneClient().post(url, null, request)
                    .map(result -> parseResult(result, SessionInfo.class));
        });
    }

    /** Async variant without session metadata. */
    public Mono<SessionInfo> createMemorySessionAsync(String spaceId, String id,
                                                       String actorId, String assistantId) {
        return createMemorySessionAsync(spaceId, id, actorId, assistantId, null);
    }

    /** Async variant of {@link #addMessages(String, String, List, Long, String, boolean)}. */
    public Mono<MessageBatchResponse> addMessagesAsync(String spaceId, String sessionId,
                                                         List<?> messages, Long timestamp,
                                                         String idempotencyKey, boolean isForceExtract) {
        return addMessagesAsync(spaceId, sessionId, messages, timestamp,
                idempotencyKey, isForceExtract, null);
    }

    /** Async variant of {@link #addMessages(String, String, List, Long, String, boolean, String)}. */
    public Mono<MessageBatchResponse> addMessagesAsync(String spaceId, String sessionId,
                                                         List<?> messages, Long timestamp,
                                                         String idempotencyKey, boolean isForceExtract,
                                                         String customExtractPrompt) {
        return Mono.defer(() -> {
            AddMessagesRequest request = buildAddMessagesRequest(
                    messages, timestamp, idempotencyKey, isForceExtract, customExtractPrompt);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/sessions/" + UrlUtils.encodePathSegment(sessionId, "sessionId")
                    + "/messages";
            return getDataPlaneClient().post(url, null, request)
                    .map(result -> parseResult(result, MessageBatchResponse.class));
        });
    }

    /** Async variant of {@link #addMessages(String, String, List)}. */
    public Mono<MessageBatchResponse> addMessagesAsync(String spaceId, String sessionId,
                                                         List<?> messages) {
        return addMessagesAsync(spaceId, sessionId, messages, null, null, false);
    }

    /** Async variant of {@link #getLastKMessages(String, int, String)}. */
    public Mono<List<MessageInfo>> getLastKMessagesAsync(String sessionId, int k, String spaceId) {
        return listMessagesAsync(spaceId, sessionId, 1, 0)
                .flatMap(first -> {
                    int offset = Math.max(0, first.getTotal() - k);
                    return listMessagesAsync(spaceId, sessionId, k, offset);
                })
                .map(response -> response.getItems() != null ? response.getItems() : List.of());
    }

    /** Async variant of {@link #getMessage(String, String, String)}. */
    public Mono<MessageInfo> getMessageAsync(String messageId, String spaceId, String sessionId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/sessions/" + UrlUtils.encodePathSegment(sessionId, "sessionId")
                    + "/messages/" + UrlUtils.encodePathSegment(messageId, "messageId");
            return getDataPlaneClient().get(url)
                    .map(result -> parseResult(result, MessageInfo.class));
        });
    }

    /** Async variant of {@link #listMessages(String, String, int, int)}. */
    public Mono<MessageListResponse> listMessagesAsync(String spaceId, String sessionId,
                                                         int limit, int offset) {
        return listMessagesAsync(spaceId, sessionId, limit, offset, null);
    }

    /** Async variant of {@link #listMessages(String, String, int, int, MessageListFilter)}. */
    public Mono<MessageListResponse> listMessagesAsync(String spaceId, String sessionId,
                                                         int limit, int offset,
                                                         MessageListFilter filters) {
        return Mono.defer(() -> {
            String url = sessionId != null
                    ? "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                            + "/sessions/" + UrlUtils.encodePathSegment(sessionId, "sessionId")
                            + "/messages"
                    : "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId") + "/messages";
            Map<String, List<String>> query = paginationQuery(limit, offset);
            if (filters != null) {
                filters.toDict().forEach(
                        (key, value) -> query.put(key, List.of(String.valueOf(value))));
            }
            return getDataPlaneClient()
                    .request("GET", url, null, null, query)
                    .map(result -> parseResult(result, MessageListResponse.class));
        });
    }

    /** Async variant of {@link #searchMemories(String, MemorySearchFilter)}. */
    public Mono<MemorySearchResponse> searchMemoriesAsync(String spaceId, MemorySearchFilter filters) {
        return Mono.defer(() -> {
            Map<String, Object> body = filters != null ? filters.toDict() : Map.of();
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/memories/search";
            return getDataPlaneClient().post(url, null, body)
                    .map(result -> parseResult(result, MemorySearchResponse.class));
        });
    }

    /** Async variant of {@link #searchMemories(String)}. */
    public Mono<MemorySearchResponse> searchMemoriesAsync(String spaceId) {
        return searchMemoriesAsync(spaceId, null);
    }

    /** Async variant of {@link #listMemories(String, int, int, MemoryListFilter)}. */
    public Mono<MemoryListResponse> listMemoriesAsync(String spaceId, int limit, int offset,
                                                        MemoryListFilter filters) {
        return Mono.defer(() -> {
            Map<String, List<String>> query = paginationQuery(limit, offset);
            if (filters != null) {
                filters.toDict().forEach(
                        (key, value) -> query.put(key, List.of(String.valueOf(value))));
            }
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId") + "/memories";
            return getDataPlaneClient().request("GET", url, null, null, query)
                    .map(result -> parseResult(result, MemoryListResponse.class));
        });
    }

    /** Async variant of {@link #listMemories(String)}. */
    public Mono<MemoryListResponse> listMemoriesAsync(String spaceId) {
        return listMemoriesAsync(spaceId, 10, 0, null);
    }

    /** Async variant of {@link #getMemory(String, String)}. */
    public Mono<MemoryInfo> getMemoryAsync(String spaceId, String memoryId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/memories/" + UrlUtils.encodePathSegment(memoryId, "memoryId");
            return getDataPlaneClient().get(url)
                    .map(result -> parseResult(result, MemoryInfo.class));
        });
    }

    /** Async variant of {@link #deleteMemory(String, String)}. */
    public Mono<Void> deleteMemoryAsync(String spaceId, String memoryId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/memories/" + UrlUtils.encodePathSegment(memoryId, "memoryId");
            return getDataPlaneClient().delete(url)
                    .doOnNext(this::ensureSuccess)
                    .then();
        });
    }

    /** Async variant of {@link #listMemorySessions(String, int, int, SessionListFilter)}. */
    public Mono<SessionListResponse> listMemorySessionsAsync(
            String spaceId, int limit, int offset, SessionListFilter filters) {
        return Mono.defer(() -> {
            Map<String, List<String>> query = paginationQuery(limit, offset);
            if (filters != null) {
                filters.toDict().forEach(
                        (key, value) -> query.put(key, List.of(String.valueOf(value))));
            }
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId") + "/sessions";
            return getDataPlaneClient()
                    .request("GET", url, null, null, query)
                    .map(result -> parseResult(result, SessionListResponse.class));
        });
    }

    /** Async variant of {@link #getMemorySession(String, String)}. */
    public Mono<SessionInfo> getMemorySessionAsync(String spaceId, String sessionId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/sessions/" + UrlUtils.encodePathSegment(sessionId, "sessionId");
            return getDataPlaneClient().get(url)
                    .map(result -> parseResult(result, SessionInfo.class));
        });
    }

    /** Async variant of {@link #deleteMemorySession(String, String)}. */
    public Mono<Void> deleteMemorySessionAsync(String spaceId, String sessionId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/sessions/" + UrlUtils.encodePathSegment(sessionId, "sessionId");
            return getDataPlaneClient().delete(url)
                    .doOnNext(this::ensureSuccess)
                    .then();
        });
    }

    /** Async variant of {@link #createMemory(String, CreateMemoryRequest)}. */
    public Mono<MemoryInfo> createMemoryAsync(String spaceId, CreateMemoryRequest request) {
        return Mono.defer(() -> {
            validateCreateMemoryRequest(request);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/memories";
            return getDataPlaneClient().post(url, null, request)
                    .map(result -> parseResult(result, MemoryInfo.class));
        });
    }

    /** Async variant of {@link #updateMemory(String, String, UpdateMemoryRequest)}. */
    public Mono<MemoryInfo> updateMemoryAsync(
            String spaceId, String memoryId, UpdateMemoryRequest request) {
        return Mono.defer(() -> {
            validateUpdateMemoryRequest(request);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/memories/" + UrlUtils.encodePathSegment(memoryId, "memoryId");
            return getDataPlaneClient().put(url, null, request)
                    .map(result -> parseResult(result, MemoryInfo.class));
        });
    }

    /** Async variant of {@link #createProfileMem(String, CreateProfileMemRequest)}. */
    public Mono<ProfileMemInfo> createProfileMemAsync(
            String spaceId, CreateProfileMemRequest request) {
        return Mono.defer(() -> {
            validateCreateProfileMemRequest(request);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profiles";
            return getDataPlaneClient().post(url, null, request)
                    .map(result -> parseResult(result, ProfileMemInfo.class));
        });
    }

    /** Async variant of {@link #listProfileMems(String, int, int, ProfileMemListFilter)}. */
    public Mono<ProfileMemListResponse> listProfileMemsAsync(
            String spaceId, int limit, int offset, ProfileMemListFilter filters) {
        return Mono.defer(() -> {
            Map<String, List<String>> query = paginationQuery(limit, offset);
            if (filters != null) {
                filters.toDict().forEach(
                        (key, value) -> query.put(key, List.of(String.valueOf(value))));
            }
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profiles";
            return getDataPlaneClient()
                    .request("GET", url, null, null, query)
                    .map(result -> parseResult(result, ProfileMemListResponse.class));
        });
    }

    /** Async variant of {@link #getProfileMem(String, String)}. */
    public Mono<ProfileMemInfo> getProfileMemAsync(String spaceId, String profileId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profiles/" + UrlUtils.encodePathSegment(profileId, "profileId");
            return getDataPlaneClient().get(url)
                    .map(result -> parseResult(result, ProfileMemInfo.class));
        });
    }

    /** Async variant of {@link #updateProfileMem(String, String, UpdateProfileMemRequest)}. */
    public Mono<ProfileMemInfo> updateProfileMemAsync(
            String spaceId, String profileId, UpdateProfileMemRequest request) {
        return Mono.defer(() -> {
            if (request == null) {
                throw new IllegalArgumentException("request must not be null");
            }
            validateProfileMemValues(request.getSchema());
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profiles/" + UrlUtils.encodePathSegment(profileId, "profileId");
            return getDataPlaneClient().put(url, null, request)
                    .map(result -> parseResult(result, ProfileMemInfo.class));
        });
    }

    /** Async variant of {@link #deleteProfileMem(String, String)}. */
    public Mono<Void> deleteProfileMemAsync(String spaceId, String profileId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profiles/" + UrlUtils.encodePathSegment(profileId, "profileId");
            return getDataPlaneClient().delete(url)
                    .doOnNext(this::ensureSuccess)
                    .then();
        });
    }

    /** Async variant of {@link #createProfileTemplate(String, CreateProfileTemplateRequest)}. */
    public Mono<ProfileTemplateInfo> createProfileTemplateAsync(
            String spaceId, CreateProfileTemplateRequest request) {
        return Mono.defer(() -> {
            validateCreateProfileTemplateRequest(request);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profile-templates";
            return getControlPlaneClient().post(url, null, request)
                    .map(result -> parseResult(result, ProfileTemplateInfo.class));
        });
    }

    /** Async variant of {@link #listProfileTemplates(String, int, int, ProfileTemplateListFilter)}. */
    public Mono<ProfileTemplateListResponse> listProfileTemplatesAsync(
            String spaceId, int limit, int offset, ProfileTemplateListFilter filters) {
        return Mono.defer(() -> {
            Map<String, List<String>> query = paginationQuery(limit, offset);
            if (filters != null) {
                filters.toDict().forEach(
                        (key, value) -> query.put(key, List.of(String.valueOf(value))));
            }
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profile-templates";
            return getControlPlaneClient()
                    .request("GET", url, null, null, query)
                    .map(result -> parseResult(result, ProfileTemplateListResponse.class));
        });
    }

    /** Async variant of {@link #getProfileTemplate(String, String)}. */
    public Mono<ProfileTemplateInfo> getProfileTemplateAsync(String spaceId, String templateId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profile-templates/" + UrlUtils.encodePathSegment(templateId, "templateId");
            return getControlPlaneClient().get(url)
                    .map(result -> parseResult(result, ProfileTemplateInfo.class));
        });
    }

    /** Async variant of {@link #updateProfileTemplate(String, String, UpdateProfileTemplateRequest)}. */
    public Mono<ProfileTemplateInfo> updateProfileTemplateAsync(
            String spaceId, String templateId, UpdateProfileTemplateRequest request) {
        return Mono.defer(() -> {
            validateUpdateProfileTemplateRequest(request);
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profile-templates/" + UrlUtils.encodePathSegment(templateId, "templateId");
            return getControlPlaneClient().put(url, null, request)
                    .map(result -> parseResult(result, ProfileTemplateInfo.class));
        });
    }

    /** Async variant of {@link #deleteProfileTemplate(String, String)}. */
    public Mono<Void> deleteProfileTemplateAsync(String spaceId, String templateId) {
        return Mono.defer(() -> {
            String url = "/spaces/" + UrlUtils.encodePathSegment(spaceId, "spaceId")
                    + "/profile-templates/" + UrlUtils.encodePathSegment(templateId, "templateId");
            return getControlPlaneClient().delete(url)
                    .doOnNext(this::ensureSuccess)
                    .then();
        });
    }
}
