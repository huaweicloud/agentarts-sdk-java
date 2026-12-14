package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntime;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunRuntimeVersion;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunTagItemResp;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeResponse;
import com.huaweicloud.sdk.core.SdkResponse;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * TEMPORARY SUPPLEMENT — the create/update runtime payload with {@code workload_identity_urn} as a
 * {@code String} (U6, same root cause as {@link CoreRunAgentRuntimeBasicEx}).
 *
 * <p>Upstream has not fixed this yet: the generated {@link CreateCoreRuntimeResponse} and
 * {@link UpdateCoreRuntimeResponse} declare {@code workload_identity_urn} as {@code java.util.UUID},
 * but the service returns a URN such as {@code agentIdentity:cn-southwest-2:
 * 6cb708a465b6475ab8157e844e5b4e7f:workloadIdentity:workloadIdentityDirectory/default/agent-my-agent}.
 * Jackson then throws {@code InvalidFormatException: Cannot deserialize value of type java.util.UUID
 * from String "...": UUID has to be represented by standard 36-char representation}. The runtime is
 * created/updated successfully server-side and the CLI still exits 1, because the failure happens
 * while reading the response. The Python SDK declares the same field {@code str} and works. Because
 * this change must go to test (转测) before upstream catches up, the payload is mirrored here
 * temporarily with the URN as a {@code String}.</p>
 *
 * <p>This is a standalone mirror, not a subclass: a subclass cannot change the parent field's type.
 * Only the field list of the generated 3.1.226 model is re-declared — {@code id},
 * {@code description}, {@code name}, {@code latest_version}, {@code created_at},
 * {@code agent_gateway_id}, {@code updated_at}, {@code workload_identity_urn}, {@code tags},
 * {@code arch}, {@code status}, {@code version_detail} (12 fields). The generated
 * {@link CoreRunAgentRuntime.ArchEnum} / {@code StatusEnum}, {@link CoreRunTagItemResp} and
 * {@link CoreRunRuntimeVersion}
 * types are reused as-is, so nothing else is forked. Unknown properties are ignored by the upstream
 * mapper ({@code FAIL_ON_UNKNOWN_PROPERTIES=false}).</p>
 *
 * <p>The name follows the generated {@link CoreRunAgentRuntime} model, which declares exactly these
 * 12 fields. {@code CreateCoreRuntimeResponse}, {@code UpdateCoreRuntimeResponse} and
 * {@code ShowCoreRuntimeResponse} declare the same 12 fields <em>directly on the response</em>
 * (there is no {@code body} wrapper), so this mirror extends {@link SdkResponse} and
 * {@link CreateCoreRuntimeResponseEx} / {@link UpdateCoreRuntimeResponseEx} simply extend it. Each
 * generated class declares its own structurally identical {@code ArchEnum}; they all bind the same
 * {@code arm64}/{@code x86_64} wire values, so one of them is reused here.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: a response subclass would never be
 * instantiated because {@code AgentArtsMeta} pins the response type, so this payload is carried by
 * {@link CreateCoreRuntimeResponseEx} / {@link UpdateCoreRuntimeResponseEx} bound to
 * {@link CreateCoreRuntimeMeta#createCoreRuntime} / {@link UpdateCoreRuntimeMeta#updateCoreRuntime}
 * and invoked with {@code ControlPlaneClient.getHcClient().syncInvokeHttp(request, reqDef)} — the
 * same HcClient and connection pool the generated client uses, no second client.</p>
 *
 * <p>DELETE THIS CLASS (and {@link CreateCoreRuntimeResponseEx} / {@link UpdateCoreRuntimeResponseEx}
 * / {@link CreateCoreRuntimeMeta} / {@link UpdateCoreRuntimeMeta}) and call the generated
 * {@code AgentArtsClient.createCoreRuntime} / {@code updateCoreRuntime} once upstream types
 * {@code workload_identity_urn} as a string.</p>
 */
public class CoreRunAgentRuntimeEx extends SdkResponse {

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
    private CoreRunAgentRuntime.ArchEnum arch;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "status")
    private CoreRunAgentRuntime.StatusEnum status;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(value = "version_detail")
    private CoreRunRuntimeVersion versionDetail;

    public CoreRunAgentRuntimeEx withId(UUID id) {
        this.id = id;
        return this;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public CoreRunAgentRuntimeEx withDescription(String description) {
        this.description = description;
        return this;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public CoreRunAgentRuntimeEx withName(String name) {
        this.name = name;
        return this;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public CoreRunAgentRuntimeEx withLatestVersion(String latestVersion) {
        this.latestVersion = latestVersion;
        return this;
    }

    public String getLatestVersion() {
        return latestVersion;
    }

    public void setLatestVersion(String latestVersion) {
        this.latestVersion = latestVersion;
    }

    public CoreRunAgentRuntimeEx withCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public CoreRunAgentRuntimeEx withAgentGatewayId(UUID agentGatewayId) {
        this.agentGatewayId = agentGatewayId;
        return this;
    }

    public UUID getAgentGatewayId() {
        return agentGatewayId;
    }

    public void setAgentGatewayId(UUID agentGatewayId) {
        this.agentGatewayId = agentGatewayId;
    }

    public CoreRunAgentRuntimeEx withUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
        return this;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public CoreRunAgentRuntimeEx withWorkloadIdentityUrn(String workloadIdentityUrn) {
        this.workloadIdentityUrn = workloadIdentityUrn;
        return this;
    }

    public String getWorkloadIdentityUrn() {
        return workloadIdentityUrn;
    }

    public void setWorkloadIdentityUrn(String workloadIdentityUrn) {
        this.workloadIdentityUrn = workloadIdentityUrn;
    }

    public CoreRunAgentRuntimeEx withTags(List<CoreRunTagItemResp> tags) {
        this.tags = tags;
        return this;
    }

    public List<CoreRunTagItemResp> getTags() {
        return tags;
    }

    public void setTags(List<CoreRunTagItemResp> tags) {
        this.tags = tags;
    }

    public CoreRunAgentRuntimeEx withArch(CoreRunAgentRuntime.ArchEnum arch) {
        this.arch = arch;
        return this;
    }

    public CoreRunAgentRuntime.ArchEnum getArch() {
        return arch;
    }

    public void setArch(CoreRunAgentRuntime.ArchEnum arch) {
        this.arch = arch;
    }

    public CoreRunAgentRuntimeEx withStatus(CoreRunAgentRuntime.StatusEnum status) {
        this.status = status;
        return this;
    }

    public CoreRunAgentRuntime.StatusEnum getStatus() {
        return status;
    }

    public void setStatus(CoreRunAgentRuntime.StatusEnum status) {
        this.status = status;
    }

    public CoreRunAgentRuntimeEx withVersionDetail(CoreRunRuntimeVersion versionDetail) {
        this.versionDetail = versionDetail;
        return this;
    }

    public CoreRunRuntimeVersion getVersionDetail() {
        return versionDetail;
    }

    public void setVersionDetail(CoreRunRuntimeVersion versionDetail) {
        this.versionDetail = versionDetail;
    }
}
