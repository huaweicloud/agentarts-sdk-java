package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunTagItemResp;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * TEMPORARY SUPPLEMENT — {@code ListCoreRuntimes} item with {@code workload_identity_urn} as a
 * {@code String} (U6).
 *
 * <p>Upstream has not fixed this yet: the generated {@link CoreRunAgentRuntimeBasic} declares
 * {@code workload_identity_urn} as {@code java.util.UUID}, but the service returns a URN such as
 * {@code agentIdentity:cn-southwest-2:6cb708a465b6475ab8157e844e5b4e7f:workloadIdentity:
 * workloadIdentityDirectory/default/agent-my-agent}. Jackson then throws
 * {@code InvalidFormatException: UUID has to be represented by standard 36-char representation},
 * so every generated {@code listCoreRuntimes} call fails whenever any runtime exists. The Python
 * SDK declares the same field {@code str} and works. Because this change must go to test (转测)
 * before upstream catches up, the item is mirrored here temporarily with the URN as a
 * {@code String}.</p>
 *
 * <p>This is a standalone mirror, not a subclass: a subclass cannot change the parent field's
 * type. Only the field list of the generated 3.1.226 model is re-declared (id, description, name,
 * latest_version, created_at, agent_gateway_id, updated_at, workload_identity_urn, tags, arch,
 * status); the generated nested {@link CoreRunAgentRuntimeBasic.ArchEnum} /
 * {@code StatusEnum} and {@link CoreRunTagItemResp} types are reused as-is, so nothing else is
 * forked. Unknown properties are ignored by the upstream mapper
 * ({@code FAIL_ON_UNKNOWN_PROPERTIES=false}).</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: a response subclass would never be
 * instantiated because {@code AgentArtsMeta} pins the response type, so this item is carried by
 * {@link ListCoreRuntimesResponseEx} bound to {@link ListCoreRuntimesMeta#listCoreRuntimes} and
 * invoked with {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, reqDef)} — the same
 * HcClient and connection pool the generated client uses, no second client.</p>
 *
 * <p>DELETE THIS CLASS (and {@link ListCoreRuntimesResponseEx} / {@link ListCoreRuntimesMeta}) and
 * call the generated {@code AgentArtsClient.listCoreRuntimes} once upstream types
 * {@code workload_identity_urn} as a string.</p>
 */
public class CoreRunAgentRuntimeBasicEx {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "id")
    private UUID id;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "description")
    private String description;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "name")
    private String name;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "latest_version")
    private String latestVersion;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "created_at")
    private OffsetDateTime createdAt;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "agent_gateway_id")
    private UUID agentGatewayId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "updated_at")
    private OffsetDateTime updatedAt;

    /** The U6 fix: the service returns a URN, not a UUID. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "workload_identity_urn")
    private String workloadIdentityUrn;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "tags")
    private List<CoreRunTagItemResp> tags;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "arch")
    private CoreRunAgentRuntimeBasic.ArchEnum arch;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "status")
    private CoreRunAgentRuntimeBasic.StatusEnum status;

    public CoreRunAgentRuntimeBasicEx withId(UUID id) {
        this.id = id;
        return this;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public CoreRunAgentRuntimeBasicEx withDescription(String description) {
        this.description = description;
        return this;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public CoreRunAgentRuntimeBasicEx withName(String name) {
        this.name = name;
        return this;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public CoreRunAgentRuntimeBasicEx withLatestVersion(String latestVersion) {
        this.latestVersion = latestVersion;
        return this;
    }

    public String getLatestVersion() {
        return latestVersion;
    }

    public void setLatestVersion(String latestVersion) {
        this.latestVersion = latestVersion;
    }

    public CoreRunAgentRuntimeBasicEx withCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public CoreRunAgentRuntimeBasicEx withAgentGatewayId(UUID agentGatewayId) {
        this.agentGatewayId = agentGatewayId;
        return this;
    }

    public UUID getAgentGatewayId() {
        return agentGatewayId;
    }

    public void setAgentGatewayId(UUID agentGatewayId) {
        this.agentGatewayId = agentGatewayId;
    }

    public CoreRunAgentRuntimeBasicEx withUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
        return this;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public CoreRunAgentRuntimeBasicEx withWorkloadIdentityUrn(String workloadIdentityUrn) {
        this.workloadIdentityUrn = workloadIdentityUrn;
        return this;
    }

    public String getWorkloadIdentityUrn() {
        return workloadIdentityUrn;
    }

    public void setWorkloadIdentityUrn(String workloadIdentityUrn) {
        this.workloadIdentityUrn = workloadIdentityUrn;
    }

    public CoreRunAgentRuntimeBasicEx withTags(List<CoreRunTagItemResp> tags) {
        this.tags = tags;
        return this;
    }

    public List<CoreRunTagItemResp> getTags() {
        return tags;
    }

    public void setTags(List<CoreRunTagItemResp> tags) {
        this.tags = tags;
    }

    public CoreRunAgentRuntimeBasicEx withArch(CoreRunAgentRuntimeBasic.ArchEnum arch) {
        this.arch = arch;
        return this;
    }

    public CoreRunAgentRuntimeBasic.ArchEnum getArch() {
        return arch;
    }

    public void setArch(CoreRunAgentRuntimeBasic.ArchEnum arch) {
        this.arch = arch;
    }

    public CoreRunAgentRuntimeBasicEx withStatus(CoreRunAgentRuntimeBasic.StatusEnum status) {
        this.status = status;
        return this;
    }

    public CoreRunAgentRuntimeBasic.StatusEnum getStatus() {
        return status;
    }

    public void setStatus(CoreRunAgentRuntimeBasic.StatusEnum status) {
        this.status = status;
    }
}