# Gateway SDK 使用指南

AgentArts Gateway SDK 提供 MCP 网关和目标的管理能力，始终使用 AK/SK 签名认证。

> 生产行为：客户端保留服务端 HTTP 状态和错误体，不把 401/403/5xx 转成空结果；创建默认 IAM agency 时仅将“已存在”的 409 视为幂等成功。

## 概述

Gateway 是 Model Context Protocol 的服务端网关，用于管理 MCP 工具的路由和调用。SDK 提供完整的网关和目标 CRUD 操作。

## 身份验证

Gateway 始终使用 AK/SK 签名认证：

```bash
export HUAWEICLOUD_SDK_AK="your-access-key"
export HUAWEICLOUD_SDK_SK="your-secret-key"
```

```powershell
$env:HUAWEICLOUD_SDK_AK = "your-access-key"
$env:HUAWEICLOUD_SDK_SK = "your-secret-key"
```

## 快速入门

> 以下为存量`GatewayClient`示例；管理面接口的新调用方式见[管理面方法调用](#管理面方法调用)。

```java
import com.fasterxml.jackson.databind.JsonNode;
import com.huaweicloud.agentarts.sdk.gateway.GatewayClient;
import com.huaweicloud.agentarts.sdk.service.http.RequestResult;
import java.util.Map;

try (GatewayClient legacyGateway = new GatewayClient()) {
    // 创建网关
    RequestResult gw = legacyGateway.createGateway("my-gateway", "测试网关");
    JsonNode gwData = (JsonNode) gw.getData();
    String gatewayId = gwData.has("id") ? gwData.get("id").asText()
            : gwData.get("gateway_id").asText();

    // 创建目标（targetConfiguration 必填）
    RequestResult target = legacyGateway.createGatewayTarget(
            gatewayId, "my-target", "测试目标",
            Map.of("mcp_server", Map.of(
                    "endpoint", "https://example.com/mcp",
                    "server_type", "sse")),
            null);

    // 列出网关
    RequestResult list = legacyGateway.listGateways();
}
```

## 管理面方法调用

> **须知**
>
> 为与华为云SDK保持同步更新，管理面方法的调用方式发生变更，需使用请求类构造参数，调用后返回对应的响应类。原有调用方式暂时保留，后续不再更新，计划下线，建议您尽快完成切换。

网关与网关目标的管理面方法通过`ControlPlaneClient`调用：使用华为云SDK提供的请求类构造参数，调用后返回对应的响应类。配置项与异常说明请参见[管理面API调用方式变更说明](management_plane_migration.md)。

**表1** 存量管理面方法对照

| 存量管理面方法（暂时保留） | 新方法 | 说明 |
| --- | --- | --- |
| `createGateway(name, description)` 等重载 | **createCoreGateway** | 创建网关 |
| `updateGateway(gatewayId, description)` 等重载 | **updateCoreGateway** | 更新网关 |
| `deleteGateway(gatewayId)` | **deleteCoreGateway** | 删除网关 |
| `getGateway(gatewayId)` | **showCoreGateway** | 获取网关详情 |
| `listGateways()` / `listGateways(name, limit, offset)` 等重载 | **listCoreGateways** | 查询网关列表 |
| `createGatewayTarget(gatewayId, name, description)` 等重载 | **createCoreGatewayTarget** | 创建网关目标 |
| `updateGatewayTarget(gatewayId, targetId, name, description, targetConfiguration, credentialProviderConfiguration)` | **updateCoreGatewayTarget** | 更新网关目标 |
| `deleteGatewayTarget(gatewayId, targetId)` | **deleteCoreGatewayTarget** | 删除网关目标 |
| `getGatewayTarget(gatewayId, targetId)` | **showCoreGatewayTarget** | 获取网关目标详情 |
| `listGatewayTargets(gatewayId)` / `listGatewayTargets(gatewayId, limit, offset)` | **listCoreGatewayTargets** | 查询网关目标列表 |

存量`createGateway`与`createGatewayTarget`会在 SDK 内补默认值并编排 IAM 委托；生成接口直接透传请求体。**等价于存量行为的写法**：

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.gateway.GatewayClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayLogDeliveryConfigurationRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayMcpServerTargetConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayOutboundNetworkConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequestBody;

import java.util.UUID;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");

// 1. 复刻存量 createGateway 的 IAM 委托引导（已存在则复用）
String agencyName;
try (GatewayClient legacy = new GatewayClient(true)) {
    agencyName = legacy.ensureIamAgency();
}

// 2. 复刻存量 createGateway 的默认值（name 存量为 gateway-<8位随机串>）
CreateCoreGatewayResponse resp = cp.getSyncClient().createCoreGateway(
        new CreateCoreGatewayRequest().withBody(new CreateCoreGatewayRequestBody()
                .withName("gateway-xxxxxxxx")
                .withProtocolType(CreateCoreGatewayRequestBody.ProtocolTypeEnum.MCP)
                .withAuthorizerType(CreateCoreGatewayRequestBody.AuthorizerTypeEnum.IAM)
                .withAgencyName(agencyName)
                .withLogDeliveryConfiguration(
                        new CoreGatewayLogDeliveryConfigurationRequestBody().withEnabled(false))
                .withOutboundNetworkConfiguration(
                        new CoreGatewayOutboundNetworkConfiguration()
                                .withNetworkMode(CoreGatewayOutboundNetworkConfiguration.NetworkModeEnum.PUBLIC))));
UUID gatewayId = resp.getGatewayId();

// 3. 创建目标：提供 targetConfiguration 时可不显式设置 credentialProviderConfiguration。
cp.getSyncClient().createCoreGatewayTarget(
        new CreateCoreGatewayTargetRequest()
                .withGatewayId(gatewayId)
                .withBody(new CreateCoreGatewayTargetRequestBody()
                        .withName("target-xxxxxxxx")   // 存量为 target-<8位随机串>
                        .withTargetConfiguration(new CoreGatewayTargetConfiguration()
                                .withMcpServer(new CoreGatewayMcpServerTargetConfiguration()
                                        .withEndpoint("https://example.com/mcp")
                                        .withServerType(CoreGatewayMcpServerTargetConfiguration.ServerTypeEnum.SSE)))));
```

> 存量`updateGateway`与`updateGatewayTarget`会校验至少提供一个可更新字段；新接口不做客户端校验，请自行保证请求体非空。

**表2** 管理面方法请求与响应类

| 新方法 | 请求类 | 响应类 | 参数说明 |
| --- | --- | --- | --- |
| createCoreGateway | CreateCoreGatewayRequest | CreateCoreGatewayResponse | [创建网关](https://support.huaweicloud.com/api-agentarts/CreateCoreGateway.html) |
| updateCoreGateway | UpdateCoreGatewayRequest | UpdateCoreGatewayResponse | [网关](https://support.huaweicloud.com/api-agentarts/agentarts_07_0028.html) |
| deleteCoreGateway | DeleteCoreGatewayRequest | DeleteCoreGatewayResponse | 同上 |
| showCoreGateway | ShowCoreGatewayRequest | ShowCoreGatewayResponse | 同上 |
| listCoreGateways | ListCoreGatewaysRequest | ListCoreGatewaysResponse | 同上 |
| createCoreGatewayTarget | CreateCoreGatewayTargetRequest | CreateCoreGatewayTargetResponse | [创建网关目标](https://support.huaweicloud.com/api-agentarts/CreateCoreGatewayTarget.html) |
| updateCoreGatewayTarget | UpdateCoreGatewayTargetRequest | UpdateCoreGatewayTargetResponse | [网关](https://support.huaweicloud.com/api-agentarts/agentarts_07_0028.html) |
| deleteCoreGatewayTarget | DeleteCoreGatewayTargetRequest | DeleteCoreGatewayTargetResponse | 同上 |
| showCoreGatewayTarget | ShowCoreGatewayTargetRequest | ShowCoreGatewayTargetResponse | 同上 |
| listCoreGatewayTargets | ListCoreGatewayTargetsRequest | ListCoreGatewayTargetsResponse | 同上 |

字段说明、是否必选、取值范围请参见[API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0028.html)中对应接口页。请求类通过`withXxx(...)`链式设置参数，响应类通过`getXxx()`读取字段。

> 请求类中的`gatewayId`、`targetId`类型为`java.util.UUID`，响应类的`getGatewayId()`、`getTargetId()`同样返回`UUID`。若手上是字符串 ID，请用`UUID.fromString(id)`转换。

**创建网关**

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayLogDeliveryConfigurationRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayOutboundNetworkConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayResponse;

import java.util.UUID;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
// authorizerType 为 iam 时须先创建委托（见上文等价示例），并显式提供 agencyName、
// logDeliveryConfiguration、outboundNetworkConfiguration，否则请求会被拒绝
CreateCoreGatewayResponse resp = cp.getSyncClient().createCoreGateway(
        new CreateCoreGatewayRequest().withBody(new CreateCoreGatewayRequestBody()
                .withName("my-gateway")
                .withDescription("我的网关")
                .withProtocolType(CreateCoreGatewayRequestBody.ProtocolTypeEnum.MCP)
                .withAuthorizerType(CreateCoreGatewayRequestBody.AuthorizerTypeEnum.IAM)
                .withAgencyName("AgentArtsCoreGateway")
                .withLogDeliveryConfiguration(
                        new CoreGatewayLogDeliveryConfigurationRequestBody().withEnabled(false))
                .withOutboundNetworkConfiguration(
                        new CoreGatewayOutboundNetworkConfiguration()
                                .withNetworkMode(CoreGatewayOutboundNetworkConfiguration.NetworkModeEnum.PUBLIC))));
UUID gatewayId = resp.getGatewayId();
System.out.println(gatewayId);
```

**查询网关列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewaySummary;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewaysRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewaysResponse;

ListCoreGatewaysResponse resp = cp.getSyncClient().listCoreGateways(
        new ListCoreGatewaysRequest().withLimit(10));
System.out.println(resp.getTotal());
if (resp.getGateways() != null) {
    for (CoreGatewaySummary item : resp.getGateways()) {
        System.out.println(item.getGatewayId() + " " + item.getName());
    }
}
```

**获取网关详情与更新**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequestBody;

ShowCoreGatewayResponse detail = cp.getSyncClient().showCoreGateway(
        new ShowCoreGatewayRequest().withGatewayId(gatewayId));
System.out.println(detail.getStatus() + " " + detail.getAuthorizerType());

cp.getSyncClient().updateCoreGateway(
        new UpdateCoreGatewayRequest()
                .withGatewayId(gatewayId)
                .withBody(new UpdateCoreGatewayRequestBody()
                        .withDescription("updated description")));
```

**创建网关目标**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayMcpServerTargetConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetResponse;

CreateCoreGatewayTargetResponse resp = cp.getSyncClient().createCoreGatewayTarget(
        new CreateCoreGatewayTargetRequest()
                .withGatewayId(gatewayId)
                .withBody(new CreateCoreGatewayTargetRequestBody()
                        .withName("your_target_name")
                        .withTargetConfiguration(new CoreGatewayTargetConfiguration()
                                .withMcpServer(new CoreGatewayMcpServerTargetConfiguration()
                                        .withEndpoint("https://example.com/mcp")
                                        .withServerType(CoreGatewayMcpServerTargetConfiguration.ServerTypeEnum.SSE)))));
UUID targetId = resp.getTarget().getTargetId();
```

**查询、获取、更新与删除网关目标**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetSummary;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewayTargetsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewayTargetsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequestBody;

ListCoreGatewayTargetsResponse targets = cp.getSyncClient().listCoreGatewayTargets(
        new ListCoreGatewayTargetsRequest().withGatewayId(gatewayId).withLimit(10));
System.out.println(targets.getTotal());
if (targets.getTargets() != null) {
    for (CoreGatewayTargetSummary item : targets.getTargets()) {
        System.out.println(item.getTargetId() + " " + item.getName());
    }
}

System.out.println(cp.getSyncClient().showCoreGatewayTarget(
                new ShowCoreGatewayTargetRequest()
                        .withGatewayId(gatewayId)
                        .withTargetId(targetId))
        .getTarget().getStatus());

cp.getSyncClient().updateCoreGatewayTarget(
        new UpdateCoreGatewayTargetRequest()
                .withGatewayId(gatewayId)
                .withTargetId(targetId)
                .withBody(new UpdateCoreGatewayTargetRequestBody()
                        .withDescription("updated target description")));

cp.getSyncClient().deleteCoreGatewayTarget(
        new DeleteCoreGatewayTargetRequest()
                .withGatewayId(gatewayId)
                .withTargetId(targetId));
```

**删除网关**

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayRequest;

cp.getSyncClient().deleteCoreGateway(
        new DeleteCoreGatewayRequest().withGatewayId(gatewayId));
```

**异步调用**

异步调用使用`cp.getAsyncClient()`，方法名以`Async`结尾，返回`CompletableFuture`：

```java
import java.util.concurrent.CompletableFuture;

CompletableFuture<ListCoreGatewaysResponse> future = cp.getAsyncClient()
        .listCoreGatewaysAsync(new ListCoreGatewaysRequest().withLimit(10));
ListCoreGatewaysResponse resp = future.join();
```

网关会话、工具调用等数据面方法的调用方式不变，无需修改。

## API 参考

### 构造函数

```java
// 默认 SSL 验证
GatewayClient legacyGateway = new GatewayClient();

// 禁用 SSL 验证
GatewayClient legacyGateway = new GatewayClient(false);
```

### 存量管理面方法：网关管理

> 存量方法，后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。

#### createGateway — 创建网关

```java
RequestResult result = legacyGateway.createGateway(
    "my-gateway",     // name: 网关名称
    "描述文本",        // description: 可选描述
    "mcp",            // protocolType: 协议类型（默认 "mcp"）
    "iam",            // authorizerType: 认证类型（默认 "iam"）
    null              // agencyName: IAM 代理名称（可选）
);
```

**返回**：`RequestResult`（success, data, error, statusCode）

#### updateGateway — 更新网关

```java
RequestResult result = legacyGateway.updateGateway("gateway-id", "新描述");
```

#### deleteGateway — 删除网关

```java
RequestResult result = legacyGateway.deleteGateway("gateway-id");
```

#### getGateway — 获取网关

```java
RequestResult result = legacyGateway.getGateway("gateway-id");
if (result.isSuccess()) {
    JsonNode data = result.getDataAsJson();
}
```

#### listGateways — 列出网关

```java
RequestResult result = legacyGateway.listGateways(
    null,  // name: 按名称过滤（可选）
    10,    // limit: 分页大小
    0      // offset: 偏移量
);
```

### 存量管理面方法：目标管理

> 存量方法，后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。

#### createGatewayTarget — 创建目标

```java
RequestResult result = legacyGateway.createGatewayTarget(
    "gateway-id",          // gatewayId
    "my-target",           // name
    "目标描述",             // description
    null,                  // targetConfiguration（可选）
    null                   // credentialProviderConfiguration（可选）
);
```

#### updateGatewayTarget — 更新目标

```java
RequestResult result = legacyGateway.updateGatewayTarget(
    "gateway-id", "target-id",
    "new-name", "new-description",
    null, null
);
```

#### deleteGatewayTarget — 删除目标

```java
RequestResult result = legacyGateway.deleteGatewayTarget("gateway-id", "target-id");
```

#### getGatewayTarget — 获取目标

```java
RequestResult result = legacyGateway.getGatewayTarget("gateway-id", "target-id");
```

#### listGatewayTargets — 列出目标

```java
RequestResult result = legacyGateway.listGatewayTargets("gateway-id", 10, 0);
// gatewayId, limit, offset
```

## RequestResult 返回类型

存量`GatewayClient`的所有方法返回`RequestResult`；新方法返回对应的响应类，请参见[管理面方法调用](#管理面方法调用)：

| 属性 | 类型 | 说明 |
|------|------|------|
| `isSuccess()` | boolean | 请求是否成功（2xx 状态码） |
| `getStatusCode()` | int | HTTP 状态码 |
| `getData()` | Object | JSON 响应为 `JsonNode`，文本为 `String`，二进制为 `byte[]` |
| `getError()` | String | 错误信息（失败时） |
| `getHeaders()` | Map | 响应头 |

## 错误处理

```java
RequestResult result = legacyGateway.createGateway("my-gw", "desc");
if (!result.isSuccess()) {
    System.err.println("Error " + result.getStatusCode() + ": " + result.getError());
} else {
    JsonNode data = result.getDataAsJson();
    String gatewayId = data.path("id").asText();
}
```

调用方应把非 2xx 当作失败，并记录状态码、request ID 和脱敏后的错误摘要。不要记录签名头、AK/SK、credential provider 返回值或完整响应头。

新方法调用失败时直接抛出华为云SDK的异常（如`ServiceResponseException`），不做转换，详见[管理面API调用方式变更说明](management_plane_migration.md)。

## IAM agency 与分页

以下 agency 自动创建与幂等处理逻辑仅在存量方法中生效；新方法`createCoreGateway`不会自动创建委托，请通过`withAgencyName(...)`显式指定。

未显式传入 `agencyName` 时，SDK 会确保默认 agency 和系统策略存在：创建成功后读取嵌套的 agency ID；遇到 409 时按名称分页查找并复用；策略已绑定的 409 同样按幂等成功处理。401、403、429 和 5xx 会继续向上抛出。

IAM marker 分页会检测重复 marker，避免后端异常导致无限循环。业务列表 API 仍由调用方根据 `limit`/`offset` 分页，不应假定单页包含全部网关或目标。

## 最佳实践

1. **使用 try-with-resources** 确保客户端资源正确释放
2. **检查 `isSuccess()`** 在访问 `getData()` 之前
3. **处理 403 错误** — 可能表示租户未开通 Gateway 服务
4. **复用客户端** — 每个进程复用少量客户端，并在关闭时调用 `close()`
5. **设置唯一名称和清理策略** — 自动化创建的网关/目标应携带运行标识，并在失败路径清理
