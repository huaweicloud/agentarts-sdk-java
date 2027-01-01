# Runtime 运行时 SDK 使用指南

AgentArts Runtime SDK 提供基于 Vert.x 的轻量级 HTTP/WebSocket/SSE 服务器，以及管理云端 Agent 的客户端，用于将 Agent 逻辑包装为标准服务端点并管理其全生命周期。

> 生产入口应使用 `runUntilShutdown(...)`，以便 JVM shutdown/中断时停止 HTTP server、关闭自有 Vert.x，并按逆序释放注册的资源。`run(...)` 适用于由外部生命周期管理器控制的嵌入场景。

## 概述

运行时 SDK 包含五个核心组件：

- **AgentArtsRuntimeApp** — HTTP 服务器，暴露 `/invocations`、`/ping`、`/ws` 端点
- **RequestContext** — 请求上下文，携带 session_id、request_id、user_id 等信息
- **AgentArtsRuntimeContext** — 线程本地上下文，支持深层调用栈中的状态传递
- **RuntimeClient** — 双平面客户端，管理云端 Agent 生命周期（控制面 AK/SK）+ 数据面操作（invoke/exec/upload/download/sessions）
- **LocalRuntimeClient** — 本地开发客户端，连接本地 AgentArts Runtime 服务器（无需云凭证）

## 服务端点

| 端点 | 方法 | 说明 |
|------|------|------|
| `/invocations` | POST | 主入口点，处理 Agent 调用 |
| `/ping` | GET | 健康检查 |
| `/ws` | WebSocket | 双向流式通信 |

## 快速入门

### 基本用法

```java
import com.huaweicloud.agentarts.sdk.runtime.AgentArtsRuntimeApp;
import com.huaweicloud.agentarts.sdk.core.PingStatus;
import java.util.Map;

AgentArtsRuntimeApp app = new AgentArtsRuntimeApp();

// 注册入口点
app.setEntrypoint((Map<String, Object> payload) -> {
    String message = (String) payload.get("message");
    return Map.of("response", "Hello: " + message);
});

// 注册健康检查
app.setPingHandler(() -> PingStatus.HEALTHY);

// 阻塞运行，并在退出时释放资源
app.runUntilShutdown(8080);
```

### 使用 RequestContext

```java
import com.huaweicloud.agentarts.sdk.runtime.context.RequestContext;

app.setEntrypoint((Map<String, Object> payload, RequestContext ctx) -> {
    String sessionId = ctx.getSessionId();
    String requestId = ctx.getRequestId();
    String userId = ctx.getUserId();

    return Map.of(
        "response", "Processed",
        "session_id", sessionId != null ? sessionId : "",
        "request_id", requestId
    );
});
```

### 流式响应（SSE）

返回 `Flux` 对象即可自动启用 SSE 流式传输：

```java
import reactor.core.publisher.Flux;
import java.time.Duration;

app.setEntrypoint((Map<String, Object> payload) -> {
    // 返回 Flux 自动启用 SSE 流式传输
    return Flux.interval(Duration.ofMillis(500))
        .take(5)
        .map(i -> Map.of("chunk", i, "data", "streaming item " + i));
});
```

客户端接收格式：

```
data: {"chunk":0,"data":"streaming item 0"}

data: {"chunk":1,"data":"streaming item 1"}

...
```

## 初始化参数

```java
// 自定义并发限制
AgentArtsRuntimeApp app = new AgentArtsRuntimeApp(
    50  // maxConcurrency: 最大并发请求数（默认 15）
);
```

### 启动方法

```java
// 指定端口启动
app.run(8080);

// 使用默认端口（8080）
app.run();

// 独立进程推荐：阻塞到中断/JVM shutdown
app.runUntilShutdown(8080, "0.0.0.0");

// 将客户端等资源交给 Runtime 管理，stop() 时逆序关闭
app.registerManagedResource(closeableClient);
```

默认请求体上限为 10 MiB，可在启动前通过 `setMaxRequestBodyBytes(...)` 下调或按业务评估后调整；超过限制返回 413。不要对公网服务设置无限请求体。

## 装饰器模式（注解）

Java SDK 提供与 Python 等价的注解：

### @Entrypoint — 主处理程序

```java
import com.huaweicloud.agentarts.sdk.core.annotation.Entrypoint;

@Entrypoint
public Map<String, Object> handle(Map<String, Object> payload) {
    return Map.of("response", "processed");
}
```

### @Ping — 健康检查

```java
import com.huaweicloud.agentarts.sdk.core.annotation.Ping;

@Ping
public PingStatus healthCheck() {
    return PingStatus.HEALTHY;
}
```

### @WebSocket — WebSocket 处理

```java
import com.huaweicloud.agentarts.sdk.core.annotation.WebSocket;

@WebSocket
public void handleWebSocket(ServerWebSocket ws, RequestContext ctx) {
    ws.textMessageHandler(text -> {
        ws.writeTextMessage("Echo: " + text);
    });
}
```

## 健康检查管理

```java
// 默认健康检查
app.setPingHandler(() -> PingStatus.HEALTHY);

// 强制设置不健康状态（用于优雅关闭）
app.forcePingStatus(PingStatus.UNHEALTHY);

// 恢复正常健康检查
app.forcePingStatus(null);
```

### PingStatus 枚举

| 值 | 说明 |
|---|---|
| `HEALTHY` | 服务健康 |
| `HEALTHY_BUSY` | 服务健康但繁忙（有异步任务运行中） |
| `UNHEALTHY` | 服务不健康 |

## 并发控制

当并发请求达到 `maxConcurrency` 限制时，新请求返回 HTTP 503：

```json
{"error": "Service busy - maximum concurrency reached", "message": ""}
```

## 异步任务跟踪

```java
// 注册后台任务
long taskId = app.addTask("background-processing");

// 任务完成后标记
app.completeTask(taskId);

// 检查是否有运行中的任务
if (app.hasRunningTasks()) {
    // 返回 HEALTHY_BUSY 状态
}
```

## RequestContext 属性

`RequestContext` 从 HTTP 请求头自动提取以下属性：

| 属性 | HTTP 请求头 | 说明 |
|------|------------|------|
| `getRequestId()` | `X-Request-Id` | 请求唯一标识 |
| `getSessionId()` | `x-hw-agentarts-session-id` | 会话 ID |
| `getUserId()` | `X-HW-AgentGateway-User-Id` | 用户 ID |
| `getWorkloadAccessToken()` | `X-HW-AgentGateway-Workload-Access-Token` | 工作负载访问令牌 |

## AgentArtsRuntimeContext（线程本地上下文）

```java
import com.huaweicloud.agentarts.sdk.runtime.context.AgentArtsRuntimeContext;

// 在深层调用栈中获取上下文
public class BusinessLogic {
    public void process() {
        String sessionId = AgentArtsRuntimeContext.getSessionId();
        String requestId = AgentArtsRuntimeContext.getRequestId();
        String userId = AgentArtsRuntimeContext.getUserId();
        // 使用上下文信息...
    }
}
```

### 完整方法列表

| 方法 | 说明 |
|------|------|
| `getSessionId()` / `setSessionId(String)` | 会话 ID |
| `getRequestId()` / `setRequestId(String)` | 请求 ID |
| `getUserId()` / `setUserId(String)` | 用户 ID |
| `getWorkloadAccessToken()` / `setWorkloadAccessToken(String)` | 工作负载访问令牌 |
| `getUserToken()` / `setUserToken(String)` | 用户令牌 |
| `getOAuth2CallbackUrl()` / `setOAuth2CallbackUrl(String)` | OAuth2 回调 URL |
| `getOAuth2CustomState()` / `setOAuth2CustomState(String)` | OAuth2 自定义状态 |
| `clear()` | 清除所有上下文变量（必须在 finally 块中调用） |

## 完整示例

参见 `agentarts-sdk-examples` 模块中的 `BasicRuntimeExample`：

```bash
mvn compile exec:java -pl agentarts-sdk-examples \
  -Dexec.mainClass="com.huaweicloud.agentarts.examples.BasicRuntimeExample"
```

```powershell
mvn compile exec:java -pl agentarts-sdk-examples `
  "-Dexec.mainClass=com.huaweicloud.agentarts.examples.BasicRuntimeExample"
```

## 响应格式

### 同步 JSON 响应

```
HTTP/1.1 200 OK
Content-Type: application/json
x-hw-agentarts-session-id: session-123

{"response": "Hello!", "session_id": "session-123"}
```

### SSE 流式响应

```
HTTP/1.1 200 OK
Content-Type: text/event-stream
x-hw-agentarts-session-id: session-123

data: {"chunk":0,"text":"item 0"}

data: {"chunk":1,"text":"item 1"}

```

### 错误响应

| 状态码 | 场景 | 响应体 |
|--------|------|--------|
| 400 | 无效 JSON | `{"error": "Invalid JSON payload", "message": "..."}` |
| 404 | 未注册入口点 | `{"error": "NotFound", "message": "No entrypoint handler registered"}` |
| 500 | 处理程序异常 | `{"error": "ExceptionClassName", "message": "..."}` |
| 503 | 并发限制 | `{"error": "Service busy - maximum concurrency reached", "message": ""}` |

## RuntimeClient — 云端 Agent 管理客户端

RuntimeClient 采用**双平面架构**：

| 平面 | 认证方式 | 职责 |
|------|----------|------|
| **控制面**（Control Plane） | AK/SK 签名 | Agent CRUD、Endpoint CRUD |
| **数据面**（Data Plane） | SDK-HMAC-SHA256 或 Bearer Token | invoke、exec、upload、download、sessions |

### 创建客户端

```java
import com.huaweicloud.agentarts.sdk.service.runtime.RuntimeClient;

// 默认（自动检测 region，SSL 验证开启）
try (RuntimeClient runtimeClient = new RuntimeClient()) { ... }

// 指定 region
try (RuntimeClient runtimeClient = new RuntimeClient("cn-north-4")) { ... }

// 指定 region + 关闭 SSL 验证
try (RuntimeClient runtimeClient = new RuntimeClient("cn-southwest-2", false)) { ... }

// 设置 Bearer Token（数据面认证）
runtimeClient.setAuthToken("your-bearer-token");
```

### 管理面方法调用

> **须知**
>
> 为与华为云SDK保持同步更新，管理面方法的调用方式发生变更，需使用请求类构造参数，调用后返回对应的响应类。原有调用方式暂时保留，后续不再更新，计划下线，建议您尽快完成切换。

智能体与智能体端点的管理面方法通过`ControlPlaneClient`调用：使用华为云SDK提供的请求类构造参数，调用后返回对应的响应类。配置项与异常说明请参见[管理面API调用方式变更说明](management_plane_migration.md)。

**表1** 存量管理面方法对照

| 存量管理面方法（暂时保留） | 新方法 | 说明 |
| --- | --- | --- |
| `createAgent(name, description)` / `createAgent(CreateAgentRequest)` | **createCoreRuntime** | 创建智能体 |
| `updateAgent(agentId, UpdateAgentRequest)` | **updateCoreRuntime** | 更新智能体 |
| `getAgents()` / `getAgents(name, offset, limit)` | **listCoreRuntimes** | 查询智能体列表 |
| `findAgentById(agentId)` | **showCoreRuntime** | 获取智能体详情 |
| `findAgentByName(agentName)` | **listCoreRuntimes** | 按名称查询：`withName(...)`过滤后精确匹配名称 |
| `deleteAgentByName(agentName)` | **listCoreRuntimes** + **deleteCoreRuntime** | 按名称删除：先查列表取 ID，再按 ID 删除 |
| `createOrUpdateAgent(agentName, CreateAgentRequest)` | **listCoreRuntimes** + **createCoreRuntime** / **updateCoreRuntime** | 创建或更新：需自行组合查询与创建/更新 |
| `createAgentEndpoint(agentId, name)` / `createAgentEndpoint(agentId, name, type, config, targetVersionName)` | **createCoreRuntimeEndpoint** | 创建智能体端点 |
| `updateAgentEndpoint(agentId, endpointId, config)` | **updateCoreRuntimeEndpoint** | 更新智能体端点 |
| `findAgentEndpoint(agentId, endpointId)` | **showCoreRuntimeEndpoint** | 获取智能体端点详情 |
| `deleteAgentEndpoint(agentId, endpointId)` | **deleteCoreRuntimeEndpoint** | 删除智能体端点 |

存量方法参数中的`CreateAgentRequest`、`UpdateAgentRequest`是 SDK 自有模型类，与新方法的请求类不是同一个类。

**表2** 管理面方法请求与响应类

| 新方法 | 请求类 | 响应类 | 参数说明 |
| --- | --- | --- | --- |
| createCoreRuntime | CreateCoreRuntimeRequest | CreateCoreRuntimeResponse | [创建智能体](https://support.huaweicloud.com/api-agentarts/CreateCoreRuntime.html) |
| updateCoreRuntime | UpdateCoreRuntimeRequest | UpdateCoreRuntimeResponse | [智能体运行时](https://support.huaweicloud.com/api-agentarts/agentarts_07_0032.html) |
| deleteCoreRuntime | DeleteCoreRuntimeRequest | DeleteCoreRuntimeResponse | 同上 |
| showCoreRuntime | ShowCoreRuntimeRequest | ShowCoreRuntimeResponse | 同上 |
| listCoreRuntimes | ListCoreRuntimesRequest | ListCoreRuntimesResponse | 同上 |
| createCoreRuntimeEndpoint | CreateCoreRuntimeEndpointRequest | CreateCoreRuntimeEndpointResponse | 同上 |
| updateCoreRuntimeEndpoint | UpdateCoreRuntimeEndpointRequest | UpdateCoreRuntimeEndpointResponse | 同上 |
| deleteCoreRuntimeEndpoint | DeleteCoreRuntimeEndpointRequest | DeleteCoreRuntimeEndpointResponse | 同上 |
| showCoreRuntimeEndpoint | ShowCoreRuntimeEndpointRequest | ShowCoreRuntimeEndpointResponse | 同上 |
| listCoreRuntimeEndpoints | ListCoreRuntimeEndpointsRequest | ListCoreRuntimeEndpointsResponse | 同上 |

字段说明、是否必选、取值范围请参见[API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0001.html)中对应接口页。请求体中的嵌套配置使用华为云SDK的模型类构造，例如`CoreRunArtifactSource`、`CoreRunIdentityCreateReqBody`、`CoreRunInvokeConfig`、`CoreRunRoutingConfiguration`。

`getSyncClient()`还提供`listCoreRuntimeVersions`（查询智能体版本列表）等方法，构造对应请求类即可调用。

> 请求类中的`runtimeId`、`endpointId`类型为`java.util.UUID`，响应类的`getId()`同样返回`UUID`。若手上是字符串 ID，请用`UUID.fromString(id)`转换。

**创建智能体**

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunArtifactSource;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAuthorizerType;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunIdentityCreateReqBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeResponse;

import java.util.UUID;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
CreateCoreRuntimeResponse resp = cp.getSyncClient().createCoreRuntime(
        new CreateCoreRuntimeRequest().withBody(new CreateCoreRuntimeRequestBody()
                .withName("my-agent")
                .withDescription("my agent description")
                .withArtifactSource(new CoreRunArtifactSource()
                        .withUrl("swr.cn-southwest-2.myhuaweicloud.com/my-org/my-agent:v1"))
                .withIdentityConfiguration(new CoreRunIdentityCreateReqBody()
                        .withAuthorizerType(CoreRunAuthorizerType.IAM))));
UUID runtimeId = resp.getId();
System.out.println(resp.getName() + " " + resp.getLatestVersion());
```

**查询智能体列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAgentRuntimeBasic;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;

ListCoreRuntimesResponse resp = cp.getSyncClient().listCoreRuntimes(
        new ListCoreRuntimesRequest().withName("my-agent").withOffset(1).withLimit(10));
System.out.println(resp.getTotal());
if (resp.getItems() != null) {
    for (CoreRunAgentRuntimeBasic item : resp.getItems()) {
        System.out.println(item.getId() + " " + item.getName());
    }
}
```

**获取智能体详情**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeResponse;

ShowCoreRuntimeResponse resp = cp.getSyncClient().showCoreRuntime(
        new ShowCoreRuntimeRequest().withRuntimeId(runtimeId));
System.out.println(resp.getName());
```

**更新智能体**

```java
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeResponse;

UpdateCoreRuntimeResponse resp = cp.getSyncClient().updateCoreRuntime(
        new UpdateCoreRuntimeRequest()
                .withRuntimeId(runtimeId)
                .withBody(new UpdateCoreRuntimeRequestBody()
                        .withDescription("updated description")));
```

> **与存量更新行为的差异**：存量`UpdateAgentRequest`支持`networkConfig`/`agentGatewayId`，新`UpdateCoreRuntimeRequestBody`不包含这两个字段（以及`arch`）——它们为创建时字段，`updateCoreRuntime`无法修改；其余字段（description、artifactSource、environmentVariables、invokeConfig、observability、storageConfig、tags、executionAgencyName、lifecycleConfig、specs）与存量一一对应。

**按名称删除智能体**

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreRuntimeRequest;

ListCoreRuntimesResponse list = cp.getSyncClient().listCoreRuntimes(
        new ListCoreRuntimesRequest().withName("my-agent").withOffset(1).withLimit(10));
if (list.getItems() != null) {
    for (CoreRunAgentRuntimeBasic item : list.getItems()) {
        if ("my-agent".equals(item.getName())) {
            cp.getSyncClient().deleteCoreRuntime(
                    new DeleteCoreRuntimeRequest().withRuntimeId(item.getId()));
            break;
        }
    }
}
```

**创建智能体端点**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeEndpointRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeEndpointRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreRuntimeEndpointResponse;

CreateCoreRuntimeEndpointResponse ep = cp.getSyncClient().createCoreRuntimeEndpoint(
        new CreateCoreRuntimeEndpointRequest()
                .withRuntimeId(runtimeId)
                .withBody(new CreateCoreRuntimeEndpointRequestBody()
                        .withName("my-endpoint")
                        .withTargetVersionName("v1")));
UUID endpointId = ep.getId();
```

**查询智能体端点列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunRuntimeEndpoint;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeEndpointsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeEndpointsResponse;

ListCoreRuntimeEndpointsResponse eps = cp.getSyncClient().listCoreRuntimeEndpoints(
        new ListCoreRuntimeEndpointsRequest().withRuntimeId(runtimeId).withOffset(1).withLimit(10));
if (eps.getItems() != null) {
    for (CoreRunRuntimeEndpoint item : eps.getItems()) {
        System.out.println(item.getId() + " " + item.getName());
    }
}
```

**更新与删除智能体端点**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunRoutingConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunVersionWeight;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreRuntimeEndpointRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreRuntimeEndpointRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeEndpointRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreRuntimeEndpointRequestBody;

import java.util.List;

// 获取端点详情
cp.getSyncClient().showCoreRuntimeEndpoint(
        new ShowCoreRuntimeEndpointRequest().withRuntimeId(runtimeId).withEndpointId(endpointId));

// 更新端点：调整目标版本与版本流量权重
cp.getSyncClient().updateCoreRuntimeEndpoint(
        new UpdateCoreRuntimeEndpointRequest()
                .withRuntimeId(runtimeId)
                .withEndpointId(endpointId)
                .withBody(new UpdateCoreRuntimeEndpointRequestBody()
                        .withTargetVersionName("v2")
                        .withRoutingConfig(new CoreRunRoutingConfiguration()
                                .withVersionWeights(List.of(new CoreRunVersionWeight()
                                        .withVersionName("v2").withWeight(100.0f))))));

// 删除端点
cp.getSyncClient().deleteCoreRuntimeEndpoint(
        new DeleteCoreRuntimeEndpointRequest().withRuntimeId(runtimeId).withEndpointId(endpointId));
```

**按名称定位智能体端点（等价存量按 endpoint 名称操作）**

存量`updateAgentEndpoint`/`deleteAgentEndpoint`/`findAgentEndpoint`按端点名称定位，新接口使用`endpointId`。等价写法为先查列表取 ID：

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunRuntimeEndpoint;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeEndpointsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeEndpointsResponse;

import java.util.UUID;

ListCoreRuntimeEndpointsResponse eps = cp.getSyncClient().listCoreRuntimeEndpoints(
        new ListCoreRuntimeEndpointsRequest().withRuntimeId(runtimeId).withLimit(100));
UUID resolvedEndpointId = null;
if (eps.getItems() != null) {
    for (CoreRunRuntimeEndpoint item : eps.getItems()) {
        if ("your_endpoint_name".equals(item.getName())) {
            resolvedEndpointId = item.getId();
            break;
        }
    }
}
```

**查询版本与规格**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunRuntimeVersion;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRuntimeSpecsResp;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeSpecsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeSpecsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeVersionsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeVersionsResponse;

ListCoreRuntimeVersionsResponse versions = cp.getSyncClient().listCoreRuntimeVersions(
        new ListCoreRuntimeVersionsRequest().withRuntimeId(runtimeId).withLimit(10));
System.out.println(versions.getTotal());
if (versions.getItems() != null) {
    for (CoreRunRuntimeVersion item : versions.getItems()) {
        System.out.println(item.getVersion());
    }
}

ListCoreRuntimeSpecsResponse specs = cp.getSyncClient().listCoreRuntimeSpecs(
        new ListCoreRuntimeSpecsRequest());
if (specs.getSpecs() != null) {
    for (CoreRuntimeSpecsResp spec : specs.getSpecs()) {
        System.out.println(spec.getCpuMilliCores() + " " + spec.getMemorySize());
    }
}
```

**管理运行时标签**

```java
import com.huaweicloud.sdk.agentarts.v1.model.BatchCreateCoreRuntimeTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.BatchCreateCoreRuntimeTagsRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.BatchDeleteCoreRuntimeTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.BatchDeleteRuntimeTagsRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunTagForPostTMS;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunTagForTMS;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimeTagsResponse;

import java.util.List;

cp.getSyncClient().batchCreateCoreRuntimeTags(
        new BatchCreateCoreRuntimeTagsRequest()
                .withRuntimeId(runtimeId)
                .withBody(new BatchCreateCoreRuntimeTagsRequestBody()
                        .withTags(List.of(new CoreRunTagForPostTMS()
                                .withKey("env").withValue("prod")))));

ListCoreRuntimeTagsResponse tags = cp.getSyncClient().listCoreRuntimeTags(
        new ListCoreRuntimeTagsRequest().withRuntimeId(runtimeId));
if (tags.getTags() != null) {
    for (CoreRunTagForTMS tag : tags.getTags()) {
        System.out.println(tag.getKey() + "=" + tag.getValue());
    }
}

cp.getSyncClient().batchDeleteCoreRuntimeTags(
        new BatchDeleteCoreRuntimeTagsRequest()
                .withRuntimeId(runtimeId)
                .withBody(new BatchDeleteRuntimeTagsRequestBody()
                        .withTags(List.of(new CoreRunTagForPostTMS()
                                .withKey("env").withValue("prod")))));
```

查询账号下全部运行时标签使用`listAllCoreRuntimeTags`；按标签过滤使用`listCoreRuntimeByTags`；按标签统计数量使用`showCoreRuntimeNumsByTags`。访问方式标签方法与运行时标签方法一一对应，资源 ID 参数为`endpointId`。

**异步调用**

```java
import java.util.concurrent.CompletableFuture;

CompletableFuture<ListCoreRuntimesResponse> future = cp.getAsyncClient()
        .listCoreRuntimesAsync(new ListCoreRuntimesRequest().withLimit(10));
ListCoreRuntimesResponse resp = future.join();
```

智能体调用、命令执行、文件上传下载、会话管理等数据面方法的调用方式不变，无需修改。

### 存量管理面方法：Agent CRUD

> 存量方法，后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。

```java
// 创建 Agent（最小可调用参数：name + artifactSource + identityConfiguration）
// 只传 name/description 会返回 400：Artifact source cannot be null
// 镜像地址需为有效 URL 格式；含尖括号的占位符会被服务端拒绝：Image URL must be a valid URL format
AgentInfo agent = runtimeClient.createAgent(
    new CreateAgentRequest()
        .withName("my-agent")
        .withDescription("my agent description")
        .withArtifactSource(Map.of(
            "url", "swr.cn-southwest-2.myhuaweicloud.com/my-org/my-repo:latest"))   // 替换为你的镜像地址
        .withIdentityConfiguration(Map.of("authorizer_type", "IAM")));
String agentId = agent.getId();

// 创建 Agent（完整参数，用 CreateAgentRequest 构造）
CreateAgentRequest req = new CreateAgentRequest()
    .withName("my-agent")
    .withDescription("description")
    .withArtifactSource(artifactSourceConfig)      // 必填，Map: 制品源（镜像地址）
    .withIdentityConfiguration(identityConfig)     // 必填，Map: 身份配置（如 authorizer_type=IAM）
    .withInvokeConfig(invokeConfig)                // 可选，Map: 调用配置（端口/协议等，服务端有默认）
    .withNetworkConfig(networkConfig)              // 可选，Map: 网络配置（如 network_mode=PUBLIC）
    .withObservability(observabilityConfig)        // 可选，Map: 可观测性配置
    .withExecutionAgencyName("agency-name")        // 可选，执行 Agency
    .withAgentGatewayId("gateway-id")              // 可选，Agent 网关 ID
    .withEnvironmentVariables(envVars)             // 可选，List<Map<String,String>>: 环境变量
    .withTags(tagsConfig);                         // 可选，List<Map<String,String>>: 标签
agent = runtimeClient.createAgent(req);

// 更新 Agent
AgentInfo updated = runtimeClient.updateAgent(agentId,
    new UpdateAgentRequest().withDescription("updated description"));

// 创建或更新（先按名称查找，存在则更新，不存在则创建；
// 走创建分支时同样需要 artifactSource 与 identityConfiguration）
agent = runtimeClient.createOrUpdateAgent("my-agent",
    new CreateAgentRequest()
        .withName("my-agent")
        .withDescription("description")
        .withArtifactSource(Map.of(
            "url", "swr.cn-southwest-2.myhuaweicloud.com/my-org/my-repo:latest"))   // 替换为你的镜像地址
        .withIdentityConfiguration(Map.of("authorizer_type", "IAM")));

// 列出 Agent（分页）
AgentListResponse resp = runtimeClient.getAgents("name-filter", 1, 10);
List<AgentInfo> agents = resp.getItems();
List<AgentInfo> allAgents = runtimeClient.getAgents().getItems();  // 默认分页

// 按名称查找（null 表示未找到）
AgentInfo found = runtimeClient.findAgentByName("my-agent");

// 按 ID 查找
AgentInfo foundById = runtimeClient.findAgentById(agentId);

// 按名称删除（内部先查找 ID，再删除）
boolean deleted = runtimeClient.deleteAgentByName("my-agent");
```

### 存量管理面方法：Endpoint CRUD

> 存量方法，后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。

```java
// 创建 Endpoint（仅 agentId + 名称，返回含 endpoint UUID）
AgentEndpointInfo ep = runtimeClient.createAgentEndpoint(agentId, "my-endpoint");
String endpointId = ep.getId();  // 后续 update/find/delete 用此 UUID

// 创建 Endpoint（带类型、配置、目标版本名）
ep = runtimeClient.createAgentEndpoint(
    agentId, "my-endpoint", "invocations", Map.of("timeout", 30), "v1"
);

// 更新 Endpoint（第 2 个参数是 endpoint UUID，不是名称）
AgentEndpointInfo updated = runtimeClient.updateAgentEndpoint(
    agentId, endpointId, Map.of("timeout", 60)
);

// 查找 Endpoint（第 2 个参数是 endpoint UUID）
AgentEndpointInfo found = runtimeClient.findAgentEndpoint(agentId, endpointId);

// 删除 Endpoint（第 2 个参数是 endpoint UUID）
runtimeClient.deleteAgentEndpoint(agentId, endpointId);
```

### 数据面：调用与执行

```java
// 调用 Agent
Map<String, Object> result = runtimeClient.invokeAgent("my-agent", sessionId, "{\"msg\":\"hello\"}");

// 调用 Agent（完整参数）
Map<String, Object> result = runtimeClient.invokeAgent(
    "my-agent", sessionId, payload,
    bearerToken,    // Bearer Token 覆盖（可 null）
    endpoint,       // 自定义 endpoint URL（可 null）
    900,            // 超时秒数
    userId,         // 用户 ID（可 null）
    customPath      // 自定义路径，追加到 /invocations（可 null）
);

// 执行命令
Map<String, Object> cmdResult = runtimeClient.execCommand("my-agent", sessionId, "echo hello");

// chunked 模式返回 NDJSON 流，必须使用 raw API 并关闭响应
try (RequestResult stream = runtimeClient.execCommandRaw(
        "my-agent", sessionId, List.of("ls", "-la"),
        true, null, null, null, 900)) {
    stream.iterLines().doOnNext(System.out::println).blockLast();
}
```

`execCommand(..., chunked=true, ...)` 不会把流式响应强行缓冲为 `Map`，而是明确报错并提示使用 `execCommandRaw`。`RequestResult` 的流只能消费一次；取消、未消费或异常退出时都应关闭。

### 数据面：文件操作

```java
// 上传文件
Map<String, Object> uploadResult = runtimeClient.uploadFiles("my-agent", sessionId,
    List.of(Map.of(
        "path", "/home/user/test.txt",
        "content", "hello world",
        "description", "test file"
    ))
);

// 上传文件（完整参数：指定远程路径、权限）
Map<String, Object> uploadResult = runtimeClient.uploadFiles(
    "my-agent", sessionId, files,
    "/home/user/",    // 远程目录
    1000,             // file_user_id（可 null）
    1000,             // file_group_id（可 null）
    "0644",           // file_mode（可 null）
    null, null, null, 900
);

// 下载文件
try (RequestResult downloadResult = runtimeClient.downloadFiles(
        "my-agent", sessionId, "/home/user/test.txt")) {
    if (downloadResult.isStreaming()) {
        downloadResult.iterBytes()
                .doOnNext(chunk -> System.out.println("received " + chunk.length + " bytes"))
                .blockLast();
    } else {
        byte[] content = downloadResult.getDataAsBytes();
    }
}

// 下载文件（完整参数：递归下载）
RequestResult downloadResult = runtimeClient.downloadFiles(
    "my-agent", sessionId, "/home/user/dir",
    true,              // 递归下载
    null, null, null, 900
);
```

### 数据面：会话管理

```java
// 启动会话
Map<String, Object> session = runtimeClient.startSession("my-agent");
String sessionId = (String) session.get("session_id");

// 执行操作...
runtimeClient.execCommand("my-agent", sessionId, "echo hello");
runtimeClient.uploadFiles("my-agent", sessionId, files);

// 停止会话
runtimeClient.stopSession("my-agent", sessionId);
```

### RuntimeClient 完整方法列表

> 存量管理面方法后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。数据面方法的调用方式不变。

| 类别 | 方法 | 说明 |
|------|------|------|
| 存量管理面方法 | `createAgent(name, description)` | 创建 Agent（返回 `AgentInfo`） |
| 存量管理面方法 | `createAgent(CreateAgentRequest req)` | 创建 Agent（完整参数，用 builder 构造） |
| 存量管理面方法 | `updateAgent(id, UpdateAgentRequest req)` | 更新 Agent（返回 `AgentInfo`） |
| 存量管理面方法 | `createOrUpdateAgent(name, CreateAgentRequest req)` | 创建或更新 Agent |
| 存量管理面方法 | `getAgents(name, offset, limit)` | 列出 Agent（返回 `AgentListResponse`，`.getItems()` 取列表） |
| 存量管理面方法 | `getAgents()` | 列出 Agent（默认分页） |
| 存量管理面方法 | `findAgentByName(name)` | 按名称查找（返回 `AgentInfo`，未找到 null） |
| 存量管理面方法 | `findAgentById(id)` | 按 ID 查找（返回 `AgentInfo`） |
| 存量管理面方法 | `deleteAgentByName(name)` | 按名称删除 |
| 存量管理面方法 | `createAgentEndpoint(agentId, name)` | 创建 Endpoint（返回 `AgentEndpointInfo`，含 UUID） |
| 存量管理面方法 | `createAgentEndpoint(agentId, name, type, config, targetVersionName)` | 创建 Endpoint（完整参数） |
| 存量管理面方法 | `updateAgentEndpoint(agentId, endpointId, config)` | 更新 Endpoint（第 2 参为 endpoint UUID） |
| 存量管理面方法 | `deleteAgentEndpoint(agentId, endpointId)` | 删除 Endpoint（第 2 参为 endpoint UUID） |
| 存量管理面方法 | `findAgentEndpoint(agentId, endpointId)` | 查找 Endpoint（第 2 参为 endpoint UUID） |
| 数据面 | `invokeAgent(name, sessionId, payload)` | 调用 Agent |
| 数据面 | `invokeAgent(name, sid, payload, token, endpoint, timeout, userId, customPath)` | 调用 Agent（完整参数） |
| 数据面 | `execCommand(name, sessionId, command)` | 执行命令 |
| 数据面 | `execCommand(name, sid, cmdList, chunked, token, endpoint, userId, timeout)` | 执行命令（完整参数） |
| 数据面 | `execCommandRaw(...)` | 执行命令并保留 chunked NDJSON 流；调用方负责关闭结果 |
| 数据面 | `uploadFiles(name, sessionId, files)` | 上传文件 |
| 数据面 | `uploadFiles(name, sid, files, path, uid, gid, mode, token, ep, userId, timeout)` | 上传文件（完整参数） |
| 数据面 | `downloadFiles(name, sessionId, path)` | 下载文件 |
| 数据面 | `downloadFiles(name, sid, path, recursive, token, ep, userId, timeout)` | 下载文件（完整参数） |
| 数据面 | `startSession(name)` | 启动会话 |
| 数据面 | `startSession(name, token, endpoint, userId, timeout)` | 启动会话（完整参数） |
| 数据面 | `stopSession(name, sessionId)` | 停止会话 |
| 数据面 | `stopSession(name, sid, token, endpoint, userId, timeout)` | 停止会话（完整参数） |

## LocalRuntimeClient — 本地开发客户端

用于连接本地运行的 AgentArts Runtime 服务器，无需云凭证，适合开发调试。

```java
import com.huaweicloud.agentarts.sdk.service.runtime.LocalRuntimeClient;

// 默认连接 http://localhost:8080
try (LocalRuntimeClient localRuntimeClient = new LocalRuntimeClient()) {
    // 调用本地 Agent
    Map<String, Object> result = localRuntimeClient.invokeAgent("{\"message\":\"hello\"}");

    // 健康检查
    Map<String, Object> ping = localRuntimeClient.pingAgent();
}

// 自定义端口和主机
try (LocalRuntimeClient localRuntimeClient = new LocalRuntimeClient(3000, "127.0.0.1", 60)) {
    // 带 session ID 和 Bearer Token 调用
    Map<String, Object> result = localRuntimeClient.invokeAgent(
        "{\"message\":\"hello\"}",
        "session-123",     // sessionId（可 null）
        "bearer-token",    // bearerToken（可 null）
        "user-456",        // userId（可 null）
        "custom-path"      // customPath（可 null）
    );

    // 带 session ID 健康检查
    Map<String, Object> ping = localRuntimeClient.pingAgent("session-123");
}
```

### LocalRuntimeClient 方法列表

| 方法 | 说明 |
|------|------|
| `invokeAgent(payload)` | 调用本地 Agent |
| `invokeAgent(payload, sessionId, bearerToken, userId, customPath)` | 调用本地 Agent（完整参数） |
| `pingAgent()` | 健康检查 |
| `pingAgent(sessionId)` | 带 session ID 的健康检查 |
| `getPort()` | 获取端口 |
| `getHost()` | 获取主机 |

## AgentArts 对话、OpenAI Chat Completions 与 AG-UI

容器直接接收下表中的相对路径。通过 AgentArts 网关调用时，在路径前加 `/agents/{agent_name}/invocations`。

| 方法与路径 | 契约 |
|---|---|
| `POST /v1/chat/completions` | AgentArts 对话与人工续答。新请求带 `query`，续答带待处理的 `request_id`、`source`、`status` 和相应的回答。返回 AgentArts SSE。 |
| `POST /v1/chat/playground` | AgentArts 调试对话。由 Playground 适配器接收系统提示词、技能及工具配置，返回 AgentArts SSE。 |
| `GET /v1/chat/history` | 按会话和 `page_idx` 读取历史，固定每页 50 条，返回 `history.message` SSE。 |
| `POST /v1/chat/interrupt` | AgentArts 执行控制。支持 `cancel`、`supplement`、`pause`、`resume`，返回带 `ok` 与 `request_id` 的 JSON。 |
| `POST /openai/v1/chat/completions` | 发送本轮 `messages`，按需设置 `model` 和 `stream`。返回 `chat.completion` JSON 或 `chat.completion.chunk` SSE，正常流式响应以 `[DONE]` 结束。 |
| `POST /ag-ui/agent` | 启动或续接 AG-UI 执行，返回含数字 `id` 的 SSE。 |
| `POST /ag-ui/agent/stop` | 停止 AG-UI 执行。请求带原 `threadId` 和 `runId`，成功与记录仍保留时的重复停止均返回 204，未知执行返回 404。 |

[AgentArts API 设计文档](page://page_416eea86b3e48191b4bbecb36a2bdc9e) · [OpenAI Chat Completions](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create)

### 接入一个自定义 Harness

在 `app.run` 之前调用一次 `RuntimeProtocols.mountManagedAgent`。实现 `RuntimeProtocols.ManagedAgentHarness`，把下列回调转给现有框架。SDK 负责路由、协议校验和事件封装。应用负责认证、历史、模型推理、工具授权、执行和清理。

| 接口 | Java 回调 |
|---|---|
| Managed Chat | `startChat`、`answerQuestion`、`startPlayground`、`readHistory`、`interrupt` |
| OpenAI | `complete`，返回 `OpenAiExecution.json(...)` 或 `OpenAiExecution.stream(...)` |
| AG-UI | `run`，使用 `run.emitText(...)`、`run.emit(...)`、`run.interrupt(...)`，停止时检查 `run.context.cancelled().get()` |

```java
// authenticate 根据凭据解析可信的租户和用户，harness 是用户自己的适配器。
var app = new AgentArtsRuntimeApp();
var registration = RuntimeProtocols.mountManagedAgent(
        app, authenticate, harness, false, "my-model", Set.of("none", "low", "high"));
app.run(8080);
```

七个接口均需 `X-Hw-Agentarts-Session-Id`。只有确认网关完成认证并消费了 Authorization 时才启用 `trustedGateway`，认证回调仍要校验可信身份。网关按会话路由到实例。默认 AG-UI 存储在进程内，重启会丢失缓存和待答记录。可通过 `registration.close()` 注销，关闭应用也会释放注册资源。

### OpenAI 客户端

本机直连的 `base_url` 为 `http://127.0.0.1:8080/openai/v1`。云端地址为 `https://<gateway>/agents/{agent_name}/invocations/openai/v1`。配置后调用官方 SDK 的 `chat.completions.create`。

- HTTP 可省略 `model`，使用要求填写模型的客户端时可传 `agentarts`。具体名称须匹配挂载时的绑定模型，和网关中的智能体名称无关。未配置绑定模型时只接受省略或别名。
- 复用会话时只传本轮的一条或多条 `user` 消息。内容可为文本或由 text、image_url、input_audio、file 组成的数组。图片支持 original，URL 和音频数据不能为空白。实际媒体处理交给 Harness。
- `reasoning_effort` 为 JSON null 时客户端和服务端都会移除该字段。字符串 none 属于显式档位。支持 none、minimal、low、medium、high、xhigh、max，可在挂载时限制允许集合，未配置集合时由 Harness 判断能力。
- 不接受 `query`、`agent_config` 及客户端工具参数 `tools`、`tool_choice`、`parallel_tool_calls`、`functions`、`function_call`。其余未定义的模型选项原样交给 Harness。
- 只返回一个序号为 0 的候选，首帧标识 assistant。中间帧 `finish_reason` 为 null，结束帧为 stop。仅当 `stream=true` 且 `stream_options.include_usage=true` 时在普通帧和结束帧输出 `usage: null`，有统计再追加空 choices 的用量帧。计数可以为零，不能为负。非流式没有统计时省略 usage。
- 流内失败返回 error，不再发送 `[DONE]`。客户端应区分正常终止和断流。

云端使用运行时入站鉴权，Bearer 模式使用标准 SDK 认证头，IAM 模式使用签名适配。 [AgentArts 鉴权文档](https://support.huaweicloud.com/api-agentarts/agentarts_07_0005.html)

### AG-UI 启动、重连和停止

- 启动和续传必传 `threadId`、`runId`、`state`、`messages`、`context`、`forwardedProps`。空对象和空数组分别使用 `{}` 和 `[]`。普通启动至少一条 user 消息，续答或续传可用空消息。自定义参数放入 forwardedProps，agentarts 命名空间留给平台。可选渠道头 `X-Channel-Id` 默认为 web。
- 仅由服务端选择、授权和执行工具。请求中的 tools 和 protocolVersion 原样透传。SDK 不输出 pendingToolCallIds，统计信息放在终态事件的 usage 数组。

- 启动、续传和停止都须发送 `X-Hw-Agentarts-Session-Id`，与 `threadId` 完全一致。冲突返回 `400 SESSION_ID_MISMATCH`。会话头用于路由，授权仍由应用认证回调验证。
- SSE 从 `id: 0` 的 `RUN_STARTED` 开始。重连沿用原 `threadId` 和 `runId`，使用空 `messages`，在 `forwardedProps.agentarts.attach.afterSequence` 填入最后收到的完整事件序号。任务仍在原实例执行且缓存可用时，仅补发更大的序号。同一执行只接受一个接收连接。
- Stop 使用双 ID，协作取消后原流以 `RUN_FINISHED` 和 `outcome.type=cancelled` 结束，取消时不返回业务结果或待答问题。执行或收尾失败时收到 `RUN_ERROR`。HTTP `204` 是停止回执。适配器应响应取消信号并清理资源。
- 人工输入通过 `RUN_FINISHED` 的 `outcome.interrupts[]` 通知。回答时使用新的 `runId`，将每个待回答项的 ID 填到 `resume[].interruptId`。服务端校验待回答项归属与消费状态。
- 文本、图片、音频、视频和文档按 AG-UI 消息的内容片段表示。服务端工具结果支持文本和内容片段数组，其他 JSON 值序列化为字符串。实际媒体和工具能力由应用适配器决定，文件授权由 AgentArts 环境处理。

[AG-UI Interrupts 规范](https://docs.ag-ui.com/concepts/interrupts) · [阿里云 AgentCore AG-UI 协议](https://help.aliyun.com/zh/agentcore/ag-ui-protocol-reference)

### 分开挂载与客户端调用

- `RuntimeProtocols.mountManagedChatHttp(app, authenticate, adapter, trustedGateway)` 挂载 AgentArts 路由，其中 playground 需实现 `Playground`。对话适配器返回包含 AgentArts 事件流的 `Execution`。
- `RuntimeProtocols.mountOpenAiChatHttp(app, authenticate, openAiAdapter, trustedGateway)` 挂载 OpenAI 路由。回调返回 `OpenAiExecution.json(...)` 或 `OpenAiExecution.stream(...)`。
- `new AguiAgent(namespace, store, execute).mount(app, authenticate)` 挂载两条 AG-UI 路由。执行回调可用 `run.emitText(...)` 或 `run.emit(...)` 发事件，处理 `run.context.cancelled()` 所指示的停止。
- `RuntimeClient.invokeChat` 用于 AgentArts SSE，`invokeOpenAiChat` 发出单个完整响应或逐块发出流式响应。`invokeAgui` 发出包含 `id` 和 `data` 的对象，`stopAgui` 成功时完成 `Mono<Void>`。

### 本地复测

在仓库根目录、JDK 17 和 Maven 3.9 环境执行。下列用例只访问回环地址，不需要云端凭据或大模型。

```bash
mvn -pl agentarts-sdk-examples -am test -Dtest=ManagedAgentEchoTest,Agui*,OpenAi*,*Protocol*,ManagedChatParityTest -Dsurefire.failIfNoSpecifiedTests=false
```

[ManagedAgentEchoTest](../../../agentarts-sdk-examples/src/test/java/com/huaweicloud/agentarts/examples/ManagedAgentEchoTest.java) 启动临时网关和 Java 服务，使用 Java RuntimeClient 调用七条路径。预期历史只包含普通对话的两条消息，OpenAI 返回一条完整回答或三条数据块加一条用量帧，AG-UI 执行成功且连续两次停止均返回 204。用例结束时释放端口。

也可在 IDE 中设置环境变量 `DEMO_TOKEN` 后运行 [ManagedAgentEcho](../../../agentarts-sdk-examples/src/main/java/com/huaweicloud/agentarts/examples/ManagedAgentEcho.java)，默认监听 127.0.0.1:8080。示例仅供单用户本地验证，OpenAI 用量按空白分词演示。生产环境应替换认证、存储、用量和任务取消实现。
