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
try (RuntimeClient client = new RuntimeClient()) { ... }

// 指定 region
try (RuntimeClient client = new RuntimeClient("cn-north-4")) { ... }

// 指定 region + 关闭 SSL 验证
try (RuntimeClient client = new RuntimeClient("cn-southwest-2", false)) { ... }

// 设置 Bearer Token（数据面认证）
client.setAuthToken("your-bearer-token");
```

### 控制面：Agent CRUD

```java
// 创建 Agent（仅必填参数）
AgentInfo agent = client.createAgent("my-agent", "my agent description");
String agentId = agent.getId();

// 创建 Agent（完整参数，用 CreateAgentRequest 构造）
CreateAgentRequest req = new CreateAgentRequest()
    .withName("my-agent")
    .withDescription("description")
    .withArtifactSource(artifactSourceConfig)      // Map: 制品源配置（可省略）
    .withIdentityConfiguration(identityConfig)     // Map: 身份配置（可省略）
    .withInvokeConfig(invokeConfig)                // Map: 调用配置（可省略）
    .withNetworkConfig(networkConfig)              // Map: 网络配置（可省略）
    .withObservability(observabilityConfig)        // Map: 可观测性配置（可省略）
    .withExecutionAgencyName("agency-name")        // 执行 Agency（可省略）
    .withAgentGatewayId("gateway-id")              // Agent 网关 ID（可省略）
    .withEnvironmentVariables(envVars)             // List<Map<String,String>>: 环境变量（可省略）
    .withTags(tagsConfig);                         // List<Map<String,String>>: 标签（可省略）
agent = client.createAgent(req);

// 更新 Agent
AgentInfo updated = client.updateAgent(agentId,
    new UpdateAgentRequest().withDescription("updated description"));

// 创建或更新（先按名称查找，存在则更新，不存在则创建）
agent = client.createOrUpdateAgent("my-agent",
    new CreateAgentRequest().withDescription("description"));

// 列出 Agent（分页）
AgentListResponse resp = client.getAgents("name-filter", 1, 10);
List<AgentInfo> agents = resp.getItems();
List<AgentInfo> allAgents = client.getAgents().getItems();  // 默认分页

// 按名称查找（null 表示未找到）
AgentInfo found = client.findAgentByName("my-agent");

// 按 ID 查找
AgentInfo foundById = client.findAgentById(agentId);

// 按名称删除（内部先查找 ID，再删除）
boolean deleted = client.deleteAgentByName("my-agent");
```

### 控制面：Endpoint CRUD

```java
// 创建 Endpoint（仅 agentId + 名称，返回含 endpoint UUID）
AgentEndpointInfo ep = client.createAgentEndpoint(agentId, "my-endpoint");
String endpointId = ep.getId();  // 后续 update/find/delete 用此 UUID

// 创建 Endpoint（带类型、配置、目标版本名）
ep = client.createAgentEndpoint(
    agentId, "my-endpoint", "invocations", Map.of("timeout", 30), "v1"
);

// 更新 Endpoint（第 2 个参数是 endpoint UUID，不是名称）
AgentEndpointInfo updated = client.updateAgentEndpoint(
    agentId, endpointId, Map.of("timeout", 60)
);

// 查找 Endpoint（第 2 个参数是 endpoint UUID）
AgentEndpointInfo found = client.findAgentEndpoint(agentId, endpointId);

// 删除 Endpoint（第 2 个参数是 endpoint UUID）
client.deleteAgentEndpoint(agentId, endpointId);
```

### 数据面：调用与执行

```java
// 调用 Agent
Map<String, Object> result = client.invokeAgent("my-agent", sessionId, "{\"msg\":\"hello\"}");

// 调用 Agent（完整参数）
Map<String, Object> result = client.invokeAgent(
    "my-agent", sessionId, payload,
    bearerToken,    // Bearer Token 覆盖（可 null）
    endpoint,       // 自定义 endpoint URL（可 null）
    900,            // 超时秒数
    userId,         // 用户 ID（可 null）
    customPath      // 自定义路径，追加到 /invocations（可 null）
);

// 执行命令
Map<String, Object> cmdResult = client.execCommand("my-agent", sessionId, "echo hello");

// chunked 模式返回 NDJSON 流，必须使用 raw API 并关闭响应
try (RequestResult stream = client.execCommandRaw(
        "my-agent", sessionId, List.of("ls", "-la"),
        true, null, null, null, 900)) {
    stream.iterLines().doOnNext(System.out::println).blockLast();
}
```

`execCommand(..., chunked=true, ...)` 不会把流式响应强行缓冲为 `Map`，而是明确报错并提示使用 `execCommandRaw`。`RequestResult` 的流只能消费一次；取消、未消费或异常退出时都应关闭。

### 数据面：文件操作

```java
// 上传文件
Map<String, Object> uploadResult = client.uploadFiles("my-agent", sessionId,
    List.of(Map.of(
        "path", "/home/user/test.txt",
        "content", "hello world",
        "description", "test file"
    ))
);

// 上传文件（完整参数：指定远程路径、权限）
Map<String, Object> uploadResult = client.uploadFiles(
    "my-agent", sessionId, files,
    "/home/user/",    // 远程目录
    1000,             // file_user_id（可 null）
    1000,             // file_group_id（可 null）
    "0644",           // file_mode（可 null）
    null, null, null, 900
);

// 下载文件
try (RequestResult downloadResult = client.downloadFiles(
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
RequestResult downloadResult = client.downloadFiles(
    "my-agent", sessionId, "/home/user/dir",
    true,              // 递归下载
    null, null, null, 900
);
```

### 数据面：会话管理

```java
// 启动会话
Map<String, Object> session = client.startSession("my-agent");
String sessionId = (String) session.get("session_id");

// 执行操作...
client.execCommand("my-agent", sessionId, "echo hello");
client.uploadFiles("my-agent", sessionId, files);

// 停止会话
client.stopSession("my-agent", sessionId);
```

### RuntimeClient 完整方法列表

| 平面 | 方法 | 说明 |
|------|------|------|
| 控制面 | `createAgent(name, description)` | 创建 Agent（返回 `AgentInfo`） |
| 控制面 | `createAgent(CreateAgentRequest req)` | 创建 Agent（完整参数，用 builder 构造） |
| 控制面 | `updateAgent(id, UpdateAgentRequest req)` | 更新 Agent（返回 `AgentInfo`） |
| 控制面 | `createOrUpdateAgent(name, CreateAgentRequest req)` | 创建或更新 Agent |
| 控制面 | `getAgents(name, offset, limit)` | 列出 Agent（返回 `AgentListResponse`，`.getItems()` 取列表） |
| 控制面 | `getAgents()` | 列出 Agent（默认分页） |
| 控制面 | `findAgentByName(name)` | 按名称查找（返回 `AgentInfo`，未找到 null） |
| 控制面 | `findAgentById(id)` | 按 ID 查找（返回 `AgentInfo`） |
| 控制面 | `deleteAgentByName(name)` | 按名称删除 |
| 控制面 | `createAgentEndpoint(agentId, name)` | 创建 Endpoint（返回 `AgentEndpointInfo`，含 UUID） |
| 控制面 | `createAgentEndpoint(agentId, name, type, config, targetVersionName)` | 创建 Endpoint（完整参数） |
| 控制面 | `updateAgentEndpoint(agentId, endpointId, config)` | 更新 Endpoint（第 2 参为 endpoint UUID） |
| 控制面 | `deleteAgentEndpoint(agentId, endpointId)` | 删除 Endpoint（第 2 参为 endpoint UUID） |
| 控制面 | `findAgentEndpoint(agentId, endpointId)` | 查找 Endpoint（第 2 参为 endpoint UUID） |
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
try (LocalRuntimeClient client = new LocalRuntimeClient()) {
    // 调用本地 Agent
    Map<String, Object> result = client.invokeAgent("{\"message\":\"hello\"}");

    // 健康检查
    Map<String, Object> ping = client.pingAgent();
}

// 自定义端口和主机
try (LocalRuntimeClient client = new LocalRuntimeClient(3000, "127.0.0.1", 60)) {
    // 带 session ID 和 Bearer Token 调用
    Map<String, Object> result = client.invokeAgent(
        "{\"message\":\"hello\"}",
        "session-123",     // sessionId（可 null）
        "bearer-token",    // bearerToken（可 null）
        "user-456",        // userId（可 null）
        "custom-path"      // customPath（可 null）
    );

    // 带 session ID 健康检查
    Map<String, Object> ping = client.pingAgent("session-123");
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

## AG-UI 与 Managed Chat

在应用启动前挂载所需的协议。仅创建 `AgentArtsRuntimeApp` 时，原有 `/invocations`、`/ping` 和 `/ws` 保持原来的行为。部署到 AgentArts 时使用前缀匹配，客户端会自动在容器路径前加上 `/runtimes/{runtime_name}/invocations`。请将数据面地址配置为网关源地址。

| 容器路径 | 客户端方法 | 返回内容 |
|---|---|---|
| POST /ag-ui | `invokeAgui` | 按 type 区分的事件，RUN_FINISHED 或 RUN_ERROR 结束 |
| POST /v1/chat/completions | `invokeChat` | 发起对话或提交续答，保留 SSE 的 event、id 和 data |
| POST /v1/chat/playground | `invokeChatPlayground` | 仅本轮生效的配置，需提供调试回调 |
| POST /v1/chat/interrupt | `invokeChatInterrupt` | 单个 JSON 回执，省略请求体时默认为 cancel |
| GET /v1/chat/history | `showChatHistory` | 按页读取历史，空页仍有 status 为 done 的终帧 |

### 挂载服务端

```java
import com.huaweicloud.agentarts.sdk.runtime.AgentArtsRuntimeApp;
import com.huaweicloud.agentarts.sdk.runtime.AguiAgent;
import com.huaweicloud.agentarts.sdk.runtime.RuntimeProtocols;
import io.vertx.ext.web.RoutingContext;
import java.util.function.Function;

class ProtocolSetup {
    static void configure(AgentArtsRuntimeApp app,
            Function<RoutingContext, RuntimeProtocols.Principal> authenticate,
            RuntimeProtocols.ManagedChat adapter) {
        var agent = new AguiAgent("orders", new AguiAgent.MemoryStorage(), (input, run) -> {
            run.emitText("已收到请求");
            return null;
        });
        agent.mount(app, authenticate, RuntimeProtocols.Context::sessionId);
        RuntimeProtocols.mountManagedChatHttp(app, authenticate, adapter, false);
    }
}
```

实现 `RuntimeProtocols.ManagedChat` 接口提供对话、续答、历史和控制回调。需要 Playground 时改为实现它的子接口 `RuntimeProtocols.Playground`。回调返回的 `Execution` 可携带后台任务的完成信号，用于保持并发名额直到任务结束。参考 [路由测试](../../../agentarts-sdk-runtime/src/test/java/com/huaweicloud/agentarts/sdk/runtime/ProtocolRoutesTest.java)。

### 调用客户端

```java
import com.fasterxml.jackson.databind.JsonNode;
import com.huaweicloud.agentarts.sdk.service.runtime.RuntimeClient;
import java.util.Map;
import reactor.core.publisher.Flux;

class OrderChat {
    static Flux<JsonNode> query(RuntimeClient client, String runtime, String session) {
        return client.invokeChat(runtime, session, Map.of("query", "查询订单"));
    }
}
```

调用方持有已配置认证与数据面地址的 `RuntimeClient`，在流结束后关闭客户端。订阅返回的 Flux 才会消费流，提前停止时取消订阅。控制接口返回 `Mono<JsonNode>`。AG-UI 流在缺少终态时报告流错误。

### 在 AgentArts 上验证路由和身份

1. 创建 HTTP 运行时时选用[前缀匹配](https://support.huaweicloud.com/highcode-agentarts/agentarts_10_131.html)（`PREFIX_MATCH`）。数据面地址只填网关源地址，例如 `https://<gateway>`。客户端会拼接运行时名称及路径，请勿在地址中重复填写 `/invocations`。
2. 先调用标准入口 `POST /runtimes/{name}/invocations`，再调用 `GET /runtimes/{name}/invocations/ping`（容器需提供 `/ping`）。前者成功而后者返回 404 时，先核对运行时版本、匹配模式和容器路由。
3. 按[认证鉴权说明](https://support.huaweicloud.com/api-agentarts/agentarts_07_0005.html)配置入站认证。使用 IAM V11 时指定网关区域，临时凭证需同时提供 AK、SK 和安全令牌。同一会话沿用同一个会话 ID，另一个会话使用不同 ID。
4. 如果健康接口正常而协议返回 401，请分别核对网关认证和应用的身份回调。不要用客户端自己填写的用户 ID、会话 ID 或任意标记头证明身份。

上方示例使用 Managed Chat 直连模式。仅当部署能确保所有请求都来自已认证的可信网关，且容器无法被绕过网关直接访问时，可以把挂载调用替换为以下形式。

```java
RuntimeProtocols.mountManagedChatHttp(app, authenticate, adapter, true);
```

该选项只改变 Managed Chat 对原始认证头的检查。应用仍须验证可信身份信息并返回稳定的租户和主体，无法验证时应拒绝。AG-UI 也需要单独配置身份回调。不要假设网关会转发原始 `Authorization`，也不要同时要求该头携带 IAM 签名和业务 Bearer 令牌。

### 流式请求验收

- AG-UI 应核对首尾事件中的 `threadId` 和 `runId`。成功路径以 `RUN_FINISHED` 结束。若提前退出，主动释放流。
- Managed Chat 收到 `chat.ask_user_question` 后，提交续答时沿用会话和问题来源，使用问题的 `data.request_id`。验证同一问题只能消费一次，不要把外层 SSE 的轮次 ID 当作问题 ID。
- 取消时保持原流打开，先检查中断回执，再从原流确认业务确实停止。历史分页逐页读取，空页也应有 `status=done` 终帧。
- 断开连接后重新请求只能验证会话是否仍可用。若要验证断点续传或持久化，需要独立测试恢复位置及进程重启后的状态。

### 接入约束

- 示例中的认证函数由应用提供，应验证调用凭据并返回稳定的租户和主体。认证失败时拒绝访问。会话 ID 和用户 ID 不能代替认证。使用 IAM V11 时不要再附带 Bearer 令牌。
- 新对话由服务端生成轮次 ID。收到 `chat.ask_user_question` 时，从 `data.request_id` 读取问题 ID，保留原 `source` 和会话。续答中的 `status` 取 `answered` 或 `skipped`。回答示例见下方。外层 SSE 的 id 可以仍是原轮次 ID。
- 业务适配器负责验证问题归属、原子消费答案、历史持久化和中断行为。只有实现 Playground 回调时才挂载调试路由并启用进程内问题跟踪。适配器在续答时可返回所属轮次 ID，已跟踪的问题会核对该 ID。
- 首帧或心跳前执行失败会返回 HTTP 500 和 JSON。流已开始时服务端通过 `chat.error` 结束。正常完成不会触发 Managed Chat 的取消信号，提前断开时适配器应尽快停止相关工作。
- AG-UI 的相同请求可重放已保留的消息和状态快照。相同 runId 携带不同输入会返回 409。恢复中断时保留 threadId，使用新的 runId，并在 resume 数组中逐项回答待处理的 interruptId。
- 默认存储在进程内。持久化存储使用应用独占的私有目录和独立密钥，不同进程不要共享同一文件。需要隔离会话时请明确设置会话范围解析函数。

```json
{
  "request_id": "question-1",
  "source": "permission_interrupt",
  "status": "answered",
  "answers": [{"selected_options": ["yes"]}]
}
```
