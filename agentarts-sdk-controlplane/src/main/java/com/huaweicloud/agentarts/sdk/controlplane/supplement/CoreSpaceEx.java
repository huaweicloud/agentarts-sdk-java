package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * TEMPORARY SUPPLEMENT — the flat memory-space payload the CLI renders, carried verbatim.
 *
 * <p>Upstream gaps (verified against the live service):</p>
 * <ol>
 *   <li>{@code AgentArtsMeta.genForShowCoreSpace()/genForCreateCoreSpace()/genForUpdateCoreSpace()}
 *       declare no {@code body} response field. Up to 3.1.226 the generated responses only declared
 *       {@code body}, so {@code getBody()} came back null and the entire payload was lost. Since
 *       3.1.227 the generated responses bind the flat wire themselves, but only into the typed
 *       sub-models of the next point. (The Python SDK's deserializer has a flat-to-body
 *       fallback; the Java one only applies it when the definition declares a {@code body} response
 *       field, which {@link CoreSpaceBodyMeta} supplies.)</li>
 *   <li>The generated space responses type {@code memory_strategies_builtin}/{@code customized},
 *       {@code public_access}/{@code private_access} and {@code api_key} as fixed models. The CLI
 *       renders those sub-objects as maps, and the service sends explicit nulls inside them
 *       (e.g. {@code steps[].isolation_level:null}); the generated {@code NON_NULL} serialization
 *       drops those keys, changing stdout. This mirror keeps them as maps/objects so every wire key
 *       and null survives, exactly as the legacy {@code SpaceInfo} parsing did.</li>
 * </ol>
 *
 * <p>The field set, types and primitive defaults mirror the legacy rendering DTO
 * ({@code com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo}) so binding the flat wire here and
 * converting to that DTO is byte-identical to the legacy {@code MAPPER.treeToValue(body, SpaceInfo)}.
 * The control-plane module cannot depend on the memory module, hence the mirror. Scalars stay
 * strings (ids, status, timestamps) so no wire text is normalized.</p>
 *
 * <p>DELETE THIS CLASS once the generated space responses carry the
 * free-form sub-objects losslessly; then bind the generated response directly.</p>
 */
public class CoreSpaceEx {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("id")
    private String id;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("name")
    private String name;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("description")
    private String description;

    @JsonProperty("message_ttl_hours")
    private int messageTtlHours = 168;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("status")
    private String status;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("created_at")
    private String createdAt;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("updated_at")
    private String updatedAt;

    @JsonProperty("memory_extract_enabled")
    private boolean memoryExtractEnabled;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("memory_extract_idle_seconds")
    private Integer memoryExtractIdleSeconds;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("memory_extract_max_tokens")
    private Integer memoryExtractMaxTokens;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("memory_extract_max_messages")
    private Integer memoryExtractMaxMessages;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("memory_strategies_builtin")
    private List<Map<String, Object>> memoryStrategiesBuiltin;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("memory_strategies_customized")
    private List<Map<String, Object>> memoryStrategiesCustomized;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("vpc_id")
    private String vpcId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("subnet_id")
    private String subnetId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("public_access")
    private Map<String, Object> publicAccess;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("private_access")
    private Map<String, Object> privateAccess;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("api_key")
    private Object apiKey;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("api_key_id")
    private String apiKeyId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("public_domain")
    private String publicDomain;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("private_domain")
    private String privateDomain;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("private_ip")
    private String privateIp;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public int getMessageTtlHours() {
        return messageTtlHours;
    }

    public void setMessageTtlHours(int messageTtlHours) {
        this.messageTtlHours = messageTtlHours;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean isMemoryExtractEnabled() {
        return memoryExtractEnabled;
    }

    public void setMemoryExtractEnabled(boolean memoryExtractEnabled) {
        this.memoryExtractEnabled = memoryExtractEnabled;
    }

    public Integer getMemoryExtractIdleSeconds() {
        return memoryExtractIdleSeconds;
    }

    public void setMemoryExtractIdleSeconds(Integer memoryExtractIdleSeconds) {
        this.memoryExtractIdleSeconds = memoryExtractIdleSeconds;
    }

    public Integer getMemoryExtractMaxTokens() {
        return memoryExtractMaxTokens;
    }

    public void setMemoryExtractMaxTokens(Integer memoryExtractMaxTokens) {
        this.memoryExtractMaxTokens = memoryExtractMaxTokens;
    }

    public Integer getMemoryExtractMaxMessages() {
        return memoryExtractMaxMessages;
    }

    public void setMemoryExtractMaxMessages(Integer memoryExtractMaxMessages) {
        this.memoryExtractMaxMessages = memoryExtractMaxMessages;
    }

    public List<Map<String, Object>> getMemoryStrategiesBuiltin() {
        return memoryStrategiesBuiltin;
    }

    public void setMemoryStrategiesBuiltin(List<Map<String, Object>> memoryStrategiesBuiltin) {
        this.memoryStrategiesBuiltin = memoryStrategiesBuiltin;
    }

    public List<Map<String, Object>> getMemoryStrategiesCustomized() {
        return memoryStrategiesCustomized;
    }

    public void setMemoryStrategiesCustomized(List<Map<String, Object>> memoryStrategiesCustomized) {
        this.memoryStrategiesCustomized = memoryStrategiesCustomized;
    }

    public String getVpcId() {
        return vpcId;
    }

    public void setVpcId(String vpcId) {
        this.vpcId = vpcId;
    }

    public String getSubnetId() {
        return subnetId;
    }

    public void setSubnetId(String subnetId) {
        this.subnetId = subnetId;
    }

    public Map<String, Object> getPublicAccess() {
        return publicAccess;
    }

    public void setPublicAccess(Map<String, Object> publicAccess) {
        this.publicAccess = publicAccess;
    }

    public Map<String, Object> getPrivateAccess() {
        return privateAccess;
    }

    public void setPrivateAccess(Map<String, Object> privateAccess) {
        this.privateAccess = privateAccess;
    }

    public Object getApiKey() {
        return apiKey;
    }

    public void setApiKey(Object apiKey) {
        this.apiKey = apiKey;
    }

    public String getApiKeyId() {
        return apiKeyId;
    }

    public void setApiKeyId(String apiKeyId) {
        this.apiKeyId = apiKeyId;
    }

    public String getPublicDomain() {
        return publicDomain;
    }

    public void setPublicDomain(String publicDomain) {
        this.publicDomain = publicDomain;
    }

    public String getPrivateDomain() {
        return privateDomain;
    }

    public void setPrivateDomain(String privateDomain) {
        this.privateDomain = privateDomain;
    }

    public String getPrivateIp() {
        return privateIp;
    }

    public void setPrivateIp(String privateIp) {
        this.privateIp = privateIp;
    }
}