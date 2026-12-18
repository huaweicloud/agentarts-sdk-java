# 模型提供商 SDK 使用指南

## 概述

模型提供商 SDK 提供模型网关下的模型提供商、模型服务与模型代理管理能力，支持创建、配置和管理自定义模型提供商及其模型服务，为模型提供商创建模型代理，并查询模型管理配额。

Java SDK 未提供模型提供商相关的高层封装方法（无存量方法）。模型提供商、模型服务、模型代理与配额管理均为管理面方法，通过 `ControlPlaneClient` 使用华为云SDK的请求类构造参数，调用后返回对应的响应类。

管理面方法的通用调用方式、配置项与异常说明，请参见[管理面API调用方式变更说明](management_plane_migration.md)。

## 环境要求

- JDK 17+
- Maven 3.9+
- 已安装 AgentArts Java SDK，在项目中添加如下依赖（版本由 `agentarts-sdk-bom` 统一管理）：

```xml
<dependency>
    <groupId>com.huaweicloud.agentarts</groupId>
    <artifactId>agentarts-sdk-controlplane</artifactId>
</dependency>
```

## 认证配置

### 华为云 AK/SK 认证

模型提供商管理面方法使用华为云 AK/SK 进行身份认证，推荐通过环境变量配置：

```bash
# Linux / macOS
export HUAWEICLOUD_SDK_AK="your-access-key"
export HUAWEICLOUD_SDK_SK="your-secret-key"
export HUAWEICLOUD_SDK_REGION="cn-southwest-2"
```

```powershell
# Windows PowerShell
$env:HUAWEICLOUD_SDK_AK = "your-access-key"
$env:HUAWEICLOUD_SDK_SK = "your-secret-key"
$env:HUAWEICLOUD_SDK_REGION = "cn-southwest-2"
```

区域未配置时默认使用 `cn-southwest-2`。更多环境变量（项目 ID、服务端地址覆盖等）请参见[环境变量配置](environment_variables.md)。

### 获取 AK/SK

1. 登录华为云控制台
2. 进入"我的凭证"页面
3. 在"访问密钥"标签页创建或查看 AK/SK

## 快速开始

以下示例完成"创建模型提供商 → 创建模型服务 → 创建模型代理 → 查询列表与配额"的完整流程：

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateModelProxyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateModelProxyRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateModelProxyResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProviderModelsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProviderModelsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListModelManagementQuotasRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListModelManagementQuotasResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ModelManagementQuota;

import java.util.List;
import java.util.UUID;

public class ModelProviderQuickStart {
    public static void main(String[] args) {
        ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");

        // 创建模型提供商
        CreateCustomModelProviderResponse providerResp = cp.getSyncClient().createCustomModelProvider(
                new CreateCustomModelProviderRequest().withBody(
                        new CreateCustomModelProviderRequestBody()
                                .withName("my-provider")
                                .withBaseUrl("https://example.com/v1")
                                .withDescription("我的模型提供商")));
        UUID providerId = providerResp.getId();
        System.out.println("模型提供商创建成功，ID: " + providerId);

        // 创建模型服务
        CreateCustomModelProviderModelResponse modelResp = cp.getSyncClient().createCustomModelProviderModel(
                new CreateCustomModelProviderModelRequest()
                        .withCustomModelProviderId(providerId)
                        .withBody(new CreateCustomModelProviderModelRequestBody()
                                .withModel("qwen2.5-72b")
                                .withModelServiceName("my-model")
                                .withType(List.of(CreateCustomModelProviderModelRequestBody.TypeEnum.COMPLETIONS))
                                .withProtocol(CreateCustomModelProviderModelRequestBody.ProtocolEnum.OPENAI)
                                .withDescription("我的模型服务")));
        System.out.println("模型服务创建成功，ID: " + modelResp.getId());

        // 创建模型代理（agencyName 需为已创建的 IAM 委托，Java SDK 不会自动创建委托）
        CreateModelProxyResponse proxyResp = cp.getSyncClient().createModelProxy(
                new CreateModelProxyRequest().withBody(new CreateModelProxyRequestBody()
                        .withCustomModelProviderId(providerId)
                        .withDescription("我的模型代理")
                        .withAgencyName("AgentArtsCoreGateway")));
        System.out.println("模型代理创建成功，ID: " + proxyResp.getGatewayId());

        // 查询模型提供商列表
        ListCustomModelProvidersResponse listResp = cp.getSyncClient().listCustomModelProviders(
                new ListCustomModelProvidersRequest().withLimit(10));
        System.out.println("总模型提供商数: " + listResp.getTotal());

        // 查询模型服务列表
        ListCustomModelProviderModelsResponse modelsResp = cp.getSyncClient().listCustomModelProviderModels(
                new ListCustomModelProviderModelsRequest()
                        .withCustomModelProviderId(providerId)
                        .withLimit(10));
        System.out.println("总模型服务数: " + modelsResp.getTotal());

        // 查询模型管理配额
        ListModelManagementQuotasResponse quotasResp = cp.getSyncClient().listModelManagementQuotas(
                new ListModelManagementQuotasRequest());
        if (quotasResp.getQuotas() != null) {
            for (ModelManagementQuota quota : quotasResp.getQuotas()) {
                System.out.println(quota.getType().getValue() + ": "
                        + quota.getUsed() + "/" + quota.getQuota());
            }
        }
    }
}
```

> 资源 ID（模型提供商 ID、模型 ID、模型代理网关 ID）均为标准 UUID 格式，Java 中类型为 `java.util.UUID`。从字符串构造时使用 `UUID.fromString("...")`。

> 需要复刻存量 SDK 的“自动创建默认委托”效果时，可先调用公开的 `GatewayClient.ensureIamAgency()` 创建/复用 `AgentArtsCoreGateway`，再把返回值传给 `withAgencyName(...)`：

```java
import com.huaweicloud.agentarts.sdk.gateway.GatewayClient;

String agencyName;
try (GatewayClient legacy = new GatewayClient(true)) {
    agencyName = legacy.ensureIamAgency();
}
```

## 管理面方法调用

Java SDK 未提供模型提供商相关的存量封装方法，因此不涉及存量方法迁移：以下管理面方法直接通过 `ControlPlaneClient` 使用请求类构造参数调用，调用后返回对应的响应类。

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersResponse;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
ListCustomModelProvidersResponse resp = cp.getSyncClient()
        .listCustomModelProviders(new ListCustomModelProvidersRequest().withLimit(10));
```

请求类通过 `withXxx(...)` 链式设置参数，响应类通过 `getXxx()` 读取字段。客户端的区域、服务端地址、SSL 校验、超时、重试等配置说明，请参见[管理面API调用方式变更说明](management_plane_migration.md)。

**管理面方法与请求/响应类一览**

| 分类 | 管理面方法 | 请求类 | 响应类 | 说明 |
| --- | --- | --- | --- | --- |
| 模型提供商管理 | createCustomModelProvider | CreateCustomModelProviderRequest | CreateCustomModelProviderResponse | 创建模型提供商 |
| 模型提供商管理 | showCustomModelProvider | ShowCustomModelProviderRequest | ShowCustomModelProviderResponse | 获取模型提供商详情 |
| 模型提供商管理 | listCustomModelProviders | ListCustomModelProvidersRequest | ListCustomModelProvidersResponse | 查询模型提供商列表 |
| 模型提供商管理 | updateCustomModelProvider | UpdateCustomModelProviderRequest | UpdateCustomModelProviderResponse | 更新模型提供商 |
| 模型提供商管理 | deleteCustomModelProvider | DeleteCustomModelProviderRequest | DeleteCustomModelProviderResponse | 删除模型提供商 |
| 模型服务管理 | createCustomModelProviderModel | CreateCustomModelProviderModelRequest | CreateCustomModelProviderModelResponse | 创建模型服务 |
| 模型服务管理 | showCustomModelProviderModel | ShowCustomModelProviderModelRequest | ShowCustomModelProviderModelResponse | 获取模型服务详情 |
| 模型服务管理 | listCustomModelProviderModels | ListCustomModelProviderModelsRequest | ListCustomModelProviderModelsResponse | 查询模型服务列表 |
| 模型服务管理 | updateCustomModelProviderModel | UpdateCustomModelProviderModelRequest | UpdateCustomModelProviderModelResponse | 更新模型服务 |
| 模型服务管理 | deleteCustomModelProviderModel | DeleteCustomModelProviderModelRequest | DeleteCustomModelProviderModelResponse | 删除模型服务 |
| 模型代理管理 | createModelProxy | CreateModelProxyRequest | CreateModelProxyResponse | 创建模型代理 |
| 模型代理管理 | updateModelProxy | UpdateModelProxyRequest | UpdateModelProxyResponse | 更新模型代理 |
| 模型代理管理 | batchDisassociateModelProxies | BatchDisassociateModelProxiesRequest | BatchDisassociateModelProxiesResponse | 批量解绑模型代理 |
| 配额管理 | listModelManagementQuotas | ListModelManagementQuotasRequest | ListModelManagementQuotasResponse | 查询模型管理配额 |
| 标签管理 | batchCreateCustomModelProviderTags | BatchCreateCustomModelProviderTagsRequest | BatchCreateCustomModelProviderTagsResponse | 批量添加模型提供商标签 |
| 标签管理 | batchDeleteCustomModelProviderTags | BatchDeleteCustomModelProviderTagsRequest | BatchDeleteCustomModelProviderTagsResponse | 批量删除模型提供商标签 |
| 标签管理 | listCustomModelProviderTags | ListCustomModelProviderTagsRequest | ListCustomModelProviderTagsResponse | 查询模型提供商标签列表 |
| 标签管理 | listAllCustomModelProviderTags | ListAllCustomModelProviderTagsRequest | ListAllCustomModelProviderTagsResponse | 查询账号下所有模型提供商标签 |
| 标签管理 | listCustomModelProvidersByTags | ListCustomModelProvidersByTagsRequest | ListCustomModelProvidersByTagsResponse | 根据标签查询模型提供商列表 |
| 标签管理 | showCustomModelProviderNumsByTags | ShowCustomModelProviderNumsByTagsRequest | ShowCustomModelProviderNumsByTagsResponse | 根据标签查询模型提供商数量 |

字段说明、是否必选、取值范围请参见API参考中对应接口页，例如[创建模型提供商](https://support.huaweicloud.com/api-agentarts/CreateCustomModelProvider.html)、[创建模型服务](https://support.huaweicloud.com/api-agentarts/CreateCustomModelProviderModel.html)、[创建模型代理](https://support.huaweicloud.com/api-agentarts/CreateModelProxy.html)、[查询配额](https://support.huaweicloud.com/api-agentarts/ListModelManagementQuotas.html)。

## API 参考

### 模型提供商管理

#### createCustomModelProvider — 创建模型提供商

请求参数通过 `CreateCustomModelProviderRequestBody` 设置：

| 参数（withXxx） | 类型 | 必填 | 说明 |
|------|------|------|------|
| withName | String | 是 | 模型提供商名称，账户下唯一（不区分大小写），2-40 个字符，以小写字母开头、以小写字母或数字结尾，中间可包含小写字母、数字或连字符 |
| withBaseUrl | String | 是 | 模型提供商的默认 API 基础地址，以 https:// 开头的完整 URL，1-2048 个字符 |
| withCredentialConfiguration | CoreModelProviderCredentialConfiguration | 是 | 模型提供商的凭证信息 |
| withNetworkConfiguration | CoreModelProviderOutboundNetworkConfiguration | 否 | 网络配置信息，networkMode 可为 PUBLIC（public）或 VPC（vpc） |
| withDescription | String | 否 | 模型提供商的详细描述，0-1000 个字符 |
| withTags | List\<CoreModelProviderTag\> | 否 | 资源标签列表，数组长度 0-20 |

**示例：创建使用 API Key 凭证的模型提供商**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayApiKeyCredentialProvider;
import com.huaweicloud.sdk.agentarts.v1.model.CoreModelProviderCredentialConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreModelProviderCredentialProvider;
import com.huaweicloud.sdk.agentarts.v1.model.CoreModelProviderCredentialProviderConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderResponse;

CreateCustomModelProviderResponse resp = cp.getSyncClient().createCustomModelProvider(
        new CreateCustomModelProviderRequest().withBody(
                new CreateCustomModelProviderRequestBody()
                        .withName("my-provider")
                        .withBaseUrl("https://example.com/v1")
                        .withCredentialConfiguration(new CoreModelProviderCredentialConfiguration()
                                .withProviderConfiguration(new CoreModelProviderCredentialProviderConfiguration()
                                        .withCredentialProviderType(
                                                CoreModelProviderCredentialProviderConfiguration.CredentialProviderTypeEnum.API_KEY)
                                        .withCredentialProvider(new CoreModelProviderCredentialProvider()
                                                .withApiKeyCredentialProvider(new CoreGatewayApiKeyCredentialProvider()
                                                        .withProviderName("my-provider-key")
                                                        .withCredentialLocation(
                                                                CoreGatewayApiKeyCredentialProvider.CredentialLocationEnum.HEADER)))))));
System.out.println(resp.getId());
```

凭证类型（`CredentialProviderTypeEnum`）支持 `API_KEY` 与 `IAM`；API Key 凭证的传递位置（`CredentialLocationEnum`）支持 `HEADER` 与 `QUERY`。

#### listCustomModelProviders — 查询模型提供商列表

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderResponseBody;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersResponse;

ListCustomModelProvidersResponse resp = cp.getSyncClient().listCustomModelProviders(
        new ListCustomModelProvidersRequest().withLimit(10));
System.out.println(resp.getTotal());
if (resp.getModelProviders() != null) {
    for (CreateCustomModelProviderResponseBody item : resp.getModelProviders()) {
        System.out.println(item.getId() + " " + item.getName());
    }
}
```

支持的过滤参数：`withName`（名称模糊匹配）、`withId`（UUID）、`withTagKeyExists`、`withTagKeyMatches`、`withTagValueMatches`、`withTagMatchPolicy`（`TagMatchPolicyEnum.ALL` / `ANY`）、`withLimit`、`withOffset`。

#### showCustomModelProvider — 获取模型提供商详情

```java
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderResponse;

ShowCustomModelProviderResponse resp = cp.getSyncClient().showCustomModelProvider(
        new ShowCustomModelProviderRequest().withCustomModelProviderId(providerId));
System.out.println(resp.getName() + " " + resp.getBaseUrl());
```

响应中的 `getGateways()` 返回该提供商关联的模型代理网关详情列表（`ShowCustomModelProviderGatewayDetails`，含 `getId()`、`getName()`、`getEndpointUrl()` 等）。

#### updateCustomModelProvider — 更新模型提供商

```java
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCustomModelProviderRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCustomModelProviderRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCustomModelProviderResponse;

UpdateCustomModelProviderResponse resp = cp.getSyncClient().updateCustomModelProvider(
        new UpdateCustomModelProviderRequest()
                .withCustomModelProviderId(providerId)
                .withBody(new UpdateCustomModelProviderRequestBody()
                        .withDescription("新的描述")));
```

请求体支持 `withName`、`withBaseUrl`、`withCredentialConfiguration`、`withNetworkConfiguration`、`withDescription`、`withTags`，至少设置一个更新字段。

#### deleteCustomModelProvider — 删除模型提供商

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCustomModelProviderRequest;

cp.getSyncClient().deleteCustomModelProvider(
        new DeleteCustomModelProviderRequest().withCustomModelProviderId(providerId));
```

响应类 `DeleteCustomModelProviderResponse` 无业务字段。建议先删除提供商下的模型服务，再删除提供商。

### 模型服务管理

#### createCustomModelProviderModel — 创建模型服务

请求参数通过 `CreateCustomModelProviderModelRequestBody` 设置：

| 参数（withXxx） | 类型 | 必填 | 说明 |
|------|------|------|------|
| withModel | String | 是 | 模型名称，如 qwen2.5-72b，1-256 个字符，支持 * 前缀/后缀通配 |
| withModelServiceName | String | 是 | 显示名称，2-64 个字符，支持中英文、数字及符号 . _ / \| -，须以中英文或数字开头结尾 |
| withType | List\<TypeEnum\> | 是 | 模型的类型列表，数组长度 1-10 |
| withProtocol | ProtocolEnum | 是 | API 接口协议 |
| withDescription | String | 否 | 模型的详细描述，0-1000 个字符 |

`TypeEnum` 取值：`COMPLETIONS`、`RESPONSES`、`EMBEDDINGS`、`RERANK`、`MESSAGES`、`REALTIME`、`TOKEN_COUNT`；`ProtocolEnum` 取值：`OPENAI`（openai）、`ANTHROPIC`（anthropic）、`MAAS_V1`（maas_v1）。两个枚举均定义在 `CreateCustomModelProviderModelRequestBody` 内。

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelResponse;

import java.util.List;

CreateCustomModelProviderModelResponse resp = cp.getSyncClient().createCustomModelProviderModel(
        new CreateCustomModelProviderModelRequest()
                .withCustomModelProviderId(providerId)
                .withBody(new CreateCustomModelProviderModelRequestBody()
                        .withModel("qwen2.5-72b")
                        .withModelServiceName("my-model")
                        .withType(List.of(CreateCustomModelProviderModelRequestBody.TypeEnum.COMPLETIONS))
                        .withProtocol(CreateCustomModelProviderModelRequestBody.ProtocolEnum.OPENAI)));
System.out.println(resp.getId());
```

#### listCustomModelProviderModels — 查询模型服务列表

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCustomModelProviderModelResponseBody;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProviderModelsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProviderModelsResponse;

ListCustomModelProviderModelsResponse resp = cp.getSyncClient().listCustomModelProviderModels(
        new ListCustomModelProviderModelsRequest()
                .withCustomModelProviderId(providerId)
                .withLimit(10));
System.out.println(resp.getTotal());
if (resp.getModels() != null) {
    for (CreateCustomModelProviderModelResponseBody item : resp.getModels()) {
        System.out.println(item.getId() + " " + item.getModelServiceName());
    }
}
```

支持的过滤参数：`withModelServiceName`（显示名称模糊匹配）、`withId`（模型 ID，UUID）、`withLimit`、`withOffset`。

#### showCustomModelProviderModel / updateCustomModelProviderModel / deleteCustomModelProviderModel

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCustomModelProviderModelRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderModelRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderModelResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCustomModelProviderModelRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCustomModelProviderModelRequestBody;

// 获取详情
ShowCustomModelProviderModelResponse showResp = cp.getSyncClient().showCustomModelProviderModel(
        new ShowCustomModelProviderModelRequest()
                .withCustomModelProviderId(providerId)
                .withModelId(modelId));

// 更新（请求体支持 withModel、withModelServiceName、withType、withProtocol、withDescription）
cp.getSyncClient().updateCustomModelProviderModel(
        new UpdateCustomModelProviderModelRequest()
                .withCustomModelProviderId(providerId)
                .withModelId(modelId)
                .withBody(new UpdateCustomModelProviderModelRequestBody()
                        .withDescription("新的描述")));

// 删除
cp.getSyncClient().deleteCustomModelProviderModel(
        new DeleteCustomModelProviderModelRequest()
                .withCustomModelProviderId(providerId)
                .withModelId(modelId));
```

### 模型代理管理

#### createModelProxy — 创建模型代理

请求参数通过 `CreateModelProxyRequestBody` 设置：

| 参数（withXxx） | 类型 | 必填 | 说明 |
|------|------|------|------|
| withCustomModelProviderId | UUID | 是 | 模型提供商 ID |
| withName | String | 否 | 模型代理名称，账户下唯一（不区分大小写），2-40 个字符 |
| withDescription | String | 否 | 模型代理的详细描述，0-1000 个字符 |
| withInboundAuthorizerType | InboundAuthorizerTypeEnum | 否 | 入站认证类型：`IAM`（iam）或 `API_KEY`（api_key，须配置授权器） |
| withInboundAuthorizerConfiguration | CoreModelProxyAuthorizerConfiguration | 否 | 授权器配置 |
| withAgencyName | String | 否 | 委托名称，用于指定模型代理使用的委托身份，1-64 个字符 |
| withAgentGatewayId | UUID | 否 | 入网配置 ID，关联底层 AgentGateway 实例 |
| withTags | List\<CoreGatewayTagForRequest\> | 否 | 资源标签列表，数组长度 0-20 |

> Java SDK 不会自动创建委托。使用 `withAgencyName` 时请传入已创建的 IAM 委托名称。

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateModelProxyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateModelProxyRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateModelProxyResponse;

import java.util.UUID;

CreateModelProxyResponse resp = cp.getSyncClient().createModelProxy(
        new CreateModelProxyRequest().withBody(new CreateModelProxyRequestBody()
                .withCustomModelProviderId(providerId)
                .withDescription("我的模型代理")
                .withAgencyName("AgentArtsCoreGateway")));
UUID gatewayId = resp.getGatewayId();
System.out.println(resp.getEndpointUrl());
```

响应字段：`getGatewayId()`（模型代理网关 ID，UUID）、`getName()`、`getEndpointUrl()`（访问地址）、`getInboundAuthorizerType()`、`getTags()`、`getCustomModelProviderId()`、`getCreatedAt()`、`getUpdatedAt()`。

#### updateModelProxy — 更新模型代理

当前请求体仅支持更新标签：

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTagForRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateModelProxyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateModelProxyRequestBody;

import java.util.List;

cp.getSyncClient().updateModelProxy(
        new UpdateModelProxyRequest()
                .withGatewayId(gatewayId)
                .withBody(new UpdateModelProxyRequestBody()
                        .withTags(List.of(new CoreGatewayTagForRequest()
                                .withKey("env").withValue("prod")))));
```

#### batchDisassociateModelProxies — 批量解绑模型代理

模型代理通过解绑而非直接删除。当模型代理没有任何模型提供商关联时，系统会自动删除该代理。

```java
import com.huaweicloud.sdk.agentarts.v1.model.BatchDisassociateModelProxiesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.BatchDisassociateModelProxiesRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.BatchDisassociateModelProxiesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CoreModelProxyDetails;

import java.util.List;

BatchDisassociateModelProxiesResponse resp = cp.getSyncClient().batchDisassociateModelProxies(
        new BatchDisassociateModelProxiesRequest().withBody(
                new BatchDisassociateModelProxiesRequestBody().withUnbindings(List.of(
                        new CoreModelProxyDetails()
                                .withCustomModelProviderId(providerId)
                                .withGatewayId(gatewayId)))));
System.out.println("成功: " + (resp.getSuccessDetails() == null ? 0 : resp.getSuccessDetails().size()));
if (resp.getFailedDetails() != null) {
    resp.getFailedDetails().forEach(item ->
            System.out.println("失败: " + item.getGatewayId() + " " + item.getFailedReason()));
}
```

### 配额管理

#### listModelManagementQuotas — 查询模型管理配额

查询当前认证账号的模型提供商、模型代理、模型的有效配额信息。请求参数：`withCustomModelProviderId`（可选，指定时仅返回按提供商维度的配额）、`withLimit`、`withOffset`。

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListModelManagementQuotasRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListModelManagementQuotasResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ModelManagementQuota;

ListModelManagementQuotasResponse resp = cp.getSyncClient().listModelManagementQuotas(
        new ListModelManagementQuotasRequest());
if (resp.getQuotas() != null) {
    for (ModelManagementQuota quota : resp.getQuotas()) {
        System.out.println(quota.getType().getValue() + ": "
                + quota.getUsed() + "/" + quota.getQuota());
    }
}
```

`ModelManagementQuota` 字段：`getType()`（配额类型）、`getQuota()`（配额上限）、`getUsed()`（已使用）、`getMin()`、`getMax()`。配额类型取值：`model_providers_count`、`total_model_proxies_count`、`model_proxies_count_per_model_provider`、`models_count_per_model_provider`。

### 标签管理

**批量添加/删除模型提供商标签**

```java
import com.huaweicloud.sdk.agentarts.v1.model.BatchCreateCustomModelProviderTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.BatchCreateCustomModelProviderTagsRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewaysTagForPostTMS;

import java.util.List;

cp.getSyncClient().batchCreateCustomModelProviderTags(
        new BatchCreateCustomModelProviderTagsRequest()
                .withCustomModelProviderId(providerId)
                .withBody(new BatchCreateCustomModelProviderTagsRequestBody()
                        .withTags(List.of(new CoreGatewaysTagForPostTMS()
                                .withKey("env").withValue("prod")))));
```

删除标签使用 `batchDeleteCustomModelProviderTags`，请求类为 `BatchDeleteCustomModelProviderTagsRequest` / `BatchDeleteCustomModelProviderTagsRequestBody`，标签类相同。

**查询标签**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListAllCustomModelProviderTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListAllCustomModelProviderTagsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProviderTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProviderTagsResponse;

// 查询指定模型提供商的标签
ListCustomModelProviderTagsResponse tagsResp = cp.getSyncClient().listCustomModelProviderTags(
        new ListCustomModelProviderTagsRequest().withCustomModelProviderId(providerId));
if (tagsResp.getTags() != null) {
    tagsResp.getTags().forEach(tag -> System.out.println(tag.getKey() + "=" + tag.getValue()));
}

// 查询账号下所有模型提供商标签（响应字段为 getTotalCount() 与 getTags()，每个标签含 getKey() 与 getValues()）
ListAllCustomModelProviderTagsResponse allResp = cp.getSyncClient().listAllCustomModelProviderTags(
        new ListAllCustomModelProviderTagsRequest().withLimit(10));
System.out.println(allResp.getTotalCount());
```

**按标签过滤与统计**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewaysTagValuesForTMS;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersByTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersByTagsRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersByTagsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderNumsByTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderNumsByTagsRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCustomModelProviderNumsByTagsResponse;

import java.util.List;

// 按标签查询模型提供商列表（响应字段为 getTotalCount() 与 getResources()）
ListCustomModelProvidersByTagsResponse byTagsResp = cp.getSyncClient().listCustomModelProvidersByTags(
        new ListCustomModelProvidersByTagsRequest()
                .withLimit(10)
                .withBody(new ListCustomModelProvidersByTagsRequestBody()
                        .withTags(List.of(new CoreGatewaysTagValuesForTMS()
                                .withKey("env").withValues(List.of("prod"))))));
System.out.println(byTagsResp.getTotalCount());

// 按标签统计模型提供商数量（响应字段为 getTotalCount()）
ShowCustomModelProviderNumsByTagsResponse numsResp = cp.getSyncClient().showCustomModelProviderNumsByTags(
        new ShowCustomModelProviderNumsByTagsRequest()
                .withBody(new ShowCustomModelProviderNumsByTagsRequestBody()
                        .withTags(List.of(new CoreGatewaysTagValuesForTMS()
                                .withKey("env").withValues(List.of("prod"))))));
System.out.println(numsResp.getTotalCount());
```

请求体还支持 `withWithoutAnyTag`（查询不含任何标签的资源）与 `withMatches`（`CoreGatewaysMatchForTMS`，按资源名称等条件匹配）。

## 响应字段说明

管理面方法返回华为云SDK的响应类，常用字段如下（均通过 `getXxx()` 读取）：

| 响应类 | 常用字段 | 类型 | 说明 |
|------|------|------|------|
| CreateCustomModelProviderResponse | getId() | UUID | 模型提供商 ID |
| CreateCustomModelProviderResponse | getName() / getBaseUrl() / getDescription() | String | 基本信息 |
| ListCustomModelProvidersResponse | getTotal() / getSize() | Integer | 总数 / 本页条数 |
| ListCustomModelProvidersResponse | getModelProviders() | List\<CreateCustomModelProviderResponseBody\> | 模型提供商列表 |
| CreateCustomModelProviderModelResponse | getId() | UUID | 模型服务 ID |
| ListCustomModelProviderModelsResponse | getTotal() / getSize() | Integer | 总数 / 本页条数 |
| ListCustomModelProviderModelsResponse | getModels() | List\<CreateCustomModelProviderModelResponseBody\> | 模型服务列表 |
| CreateModelProxyResponse | getGatewayId() | UUID | 模型代理网关 ID |
| CreateModelProxyResponse | getEndpointUrl() | String | 模型代理访问地址 |
| BatchDisassociateModelProxiesResponse | getSuccessDetails() / getFailedDetails() | List | 解绑成功 / 失败明细 |
| ListModelManagementQuotasResponse | getTotal() / getQuotas() | Integer / List\<ModelManagementQuota\> | 配额总数 / 配额列表 |
| ListAllCustomModelProviderTagsResponse | getTotalCount() / getTags() | Integer / List | 标签总数 / 标签列表 |
| ListCustomModelProvidersByTagsResponse | getTotalCount() / getResources() | Integer / List | 资源总数 / 资源列表 |
| ShowCustomModelProviderNumsByTagsResponse | getTotalCount() | Integer | 资源数量 |

> 列表类响应字段可能为 `null`，遍历前请先判空。分页参数为 `limit` / `offset`，不应假定单页包含全部资源。

## 异步调用

异步调用使用 `cp.getAsyncClient()`，方法名以 `Async` 结尾，返回 `CompletableFuture`：

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersResponse;

import java.util.concurrent.CompletableFuture;

CompletableFuture<ListCustomModelProvidersResponse> future = cp.getAsyncClient()
        .listCustomModelProvidersAsync(new ListCustomModelProvidersRequest().withLimit(10));
ListCustomModelProvidersResponse resp = future.join();
```

## 超时与重试

通过构造函数配置超时与重试，并使用 `withRetry(invoker)` 应用重试策略（仅对连接异常重试，取值 0~30，默认 0）：

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.service.auth.CredentialProviders;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCustomModelProvidersResponse;
import com.huaweicloud.sdk.core.invoker.SyncInvoker;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2", false,
        CredentialProviders.defaultBasicProvider(), 30, 3);
ListCustomModelProvidersRequest req = new ListCustomModelProvidersRequest().withLimit(10);
SyncInvoker<ListCustomModelProvidersRequest, ListCustomModelProvidersResponse> invoker =
        cp.withRetry(cp.getSyncClient().listCustomModelProvidersInvoker(req));
ListCustomModelProvidersResponse resp = invoker.invoke();
```

超时（`timeoutSeconds`，默认 30 秒）同时作用于连接与读超时。SSL 校验默认开启，`ignoreSslVerification` 传 `true` 时跳过校验，仅建议在内网测试环境使用。

## 错误处理

调用失败时抛出华为云SDK的异常，不做转换：

| 场景 | 异常 |
|------|------|
| 凭据缺失或不完整 | `IllegalStateException` |
| HTTP 非 2xx | `ServiceResponseException` |
| 连接失败 | `ConnectionException`（可通过 `withRetry` 重试） |

```java
import com.huaweicloud.sdk.core.exception.ServiceResponseException;

try {
    cp.getSyncClient().createCustomModelProvider(
            new CreateCustomModelProviderRequest().withBody(
                    new CreateCustomModelProviderRequestBody()
                            .withName("my-provider")
                            .withBaseUrl("https://example.com/v1")));
} catch (ServiceResponseException e) {
    System.err.println("HTTP " + e.getHttpStatusCode() + ": " + e.getErrorMsg());
}
```

调用方应把非 2xx 当作失败，并记录状态码、request ID 和脱敏后的错误摘要。不要记录签名头、AK/SK、credential provider 返回值或完整响应头。

## 最佳实践

1. **认证信息管理**：使用环境变量存储 AK/SK，避免硬编码；生产环境建议使用密钥管理服务，并定期轮换访问密钥。
2. **命名规范**：模型提供商与模型代理名称需以小写字母开头、以小写字母或数字结尾，中间可包含小写字母、数字或连字符，例如 `myapp-prod-openai-compatible`。
3. **凭证配置**：`api_key` 类型适合提供 OpenAI 兼容 API 的外部模型服务；`iam` 类型适合华为云内部服务调用。凭证传递位置支持 header 与 query。
4. **网络配置**：公网模式（public）适合公网可访问的模型服务；VPC 内网模式（vpc）适合 VPC 内部服务调用，需配置 VPC 信息。
5. **资源管理**：先删除模型提供商下的模型服务，再删除模型提供商；及时解绑不再使用的模型代理（无关联的模型代理会自动删除）；使用标签进行资源分类；定期检查模型管理配额的使用情况。
6. **复用客户端**：每个进程复用少量 `ControlPlaneClient` 实例，避免每次调用都新建客户端。

## 常见问题

### Q1: 创建模型代理时提示委托相关错误？

**原因**：`agencyName` 指定的委托不存在或权限不足。Java SDK 不会自动创建委托。

**解决方案**：先在 IAM 中创建委托，再通过 `withAgencyName` 传入委托名称。

### Q2: 创建模型提供商时返回 409（名称重复）？

**原因**：账户下模型提供商名称唯一（不区分大小写）。

**解决方案**：更换名称后重试，可通过 `listCustomModelProviders` 查看已有名称。

### Q3: 如何选择模型服务的协议类型？

根据模型服务端点支持的 API 风格选择：
- **openai**：标准 OpenAI 协议，兼容性最好
- **anthropic**：Anthropic 协议
- **maas_v1**：MaaS 标准 API V1

### Q4: 如何清理模型代理？

模型代理通过解绑（`batchDisassociateModelProxies`）而非直接删除：
1. 调用 `batchDisassociateModelProxies`，在 `unbindings` 中传入提供商 ID 与网关 ID 的组合
2. 当模型代理没有任何模型提供商关联时，系统会自动删除该代理

### Q5: 列表响应为什么拿不到全部资源？

列表接口按 `limit` / `offset` 分页，请根据 `getTotal()` 循环翻页，不应假定单页包含全部资源。

## 相关文档

- [管理面API调用方式变更说明](management_plane_migration.md)
- [环境变量配置](environment_variables.md)
- [Gateway 使用指导](gateway_user_guide.md)
- [API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0001.html)