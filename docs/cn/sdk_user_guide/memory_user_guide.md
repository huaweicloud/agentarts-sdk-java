# Memory SDK 使用指南

AgentArts Memory SDK 提供对话记忆管理能力，支持空间管理、会话管理、消息存储和记忆搜索。

> 生产建议：复用并关闭客户端；API Key 由环境或 Secret Manager 注入，不写入源码。同步与异步客户端共享相同的管理面/数据面契约。

## 概述

Memory SDK 分为管理面与数据面两部分：

- **管理面**（AK/SK 签名）— 管理空间（Space）和 API Key
- **数据面**（API Key 认证）— 管理会话（Session）、消息（Message）和记忆（Memory）

## 身份验证

### 管理面（AK/SK）

```bash
export HUAWEICLOUD_SDK_AK="your-access-key"
export HUAWEICLOUD_SDK_SK="your-secret-key"
```

```powershell
$env:HUAWEICLOUD_SDK_AK = "your-access-key"
$env:HUAWEICLOUD_SDK_SK = "your-secret-key"
```

### 数据面（API Key）

```bash
export HUAWEICLOUD_SDK_MEMORY_API_KEY="your-memory-api-key"
```

```powershell
$env:HUAWEICLOUD_SDK_MEMORY_API_KEY = "your-memory-api-key"
```

### 数据面端点（可选）

```bash
export AGENTARTS_MEMORY_DATA_ENDPOINT="https://memory.cn-southwest-2.huaweicloud-agentarts.com"
```

```powershell
$env:AGENTARTS_MEMORY_DATA_ENDPOINT = "https://memory.cn-southwest-2.huaweicloud-agentarts.com"
```

## 快速入门

### 客户端模式

> 管理面（空间、API Key）的新调用方式见[管理面方法调用](#管理面方法调用)；以下示例为存量`MemoryClient`的端到端流程（含旧管理面封装）。

```java
import com.huaweicloud.agentarts.sdk.memory.MemoryClient;
import com.huaweicloud.agentarts.sdk.memory.model.*;
import java.util.List;

try (MemoryClient memoryClient = new MemoryClient()) {
    // 创建空间（管理面）
    SpaceInfo space = memoryClient.createSpace("my-space", 168, "测试空间");

    // 创建会话
    SessionInfo session = memoryClient.createMemorySession(space.getId());

    // 添加消息
    TextMessage userMsg = new TextMessage("user", "你好！");
    TextMessage assistantMsg = new TextMessage("assistant", "你好！有什么可以帮助你的？");
    memoryClient.addMessages(space.getId(), session.getId(), List.of(userMsg, assistantMsg));

    // 获取最近消息
    List<MessageInfo> messages = memoryClient.getLastKMessages(session.getId(), 10, space.getId());

    // 搜索记忆
    MemorySearchResponse searchResult = memoryClient.searchMemories(space.getId());

    // 列出记忆
    MemoryListResponse memories = memoryClient.listMemories(space.getId());
}
```

### 会话模式（MemorySession）

`MemorySession` 预绑定 space_id 和 session_id，简化 API 调用：

```java
import com.huaweicloud.agentarts.sdk.memory.MemorySession;
import com.huaweicloud.agentarts.sdk.memory.model.*;
import java.util.List;

try (MemorySession session = MemorySession.of(
        "space-123", "user-456", null, "cn-southwest-2", null)) {
    // 添加消息
    session.addMessages(List.of(new TextMessage("user", "Hello!")));

    // 获取最近消息
    List<MessageInfo> last = session.getLastKMessages(10);

    // 搜索记忆
    MemorySearchResponse result = session.searchMemories();

    // 列出记忆
    MemoryListResponse memories = session.listMemories();
}
```

### 异步模式

`AsyncMemoryClient` 与 `AsyncMemorySession` 的数据面方法返回 cold Reactor `Mono`：创建对象不会发请求，订阅时才使用非阻塞 HTTP transport。不要在 event-loop 线程调用 `.block()`。

```java
import com.huaweicloud.agentarts.sdk.memory.AsyncMemorySession;
import com.huaweicloud.agentarts.sdk.memory.model.TextMessage;
import java.util.List;

try (AsyncMemorySession session = AsyncMemorySession.of("space-123", "user-456")) {
    session.initialize()
            .then(session.addMessages(List.of(new TextMessage("user", "Hello"))))
            .then(session.getLastKMessages(10))
            .doOnNext(messages -> System.out.println("count=" + messages.size()))
            .block(); // 仅用于命令行示例；服务端应返回/组合 Mono
}
```

包装外部 `MemoryClient` 构造的 session 不拥有该客户端；`of(...)` 创建的 session 会在关闭时释放内部客户端。失败的懒初始化可重试，并发订阅共享同一次初始化请求。

## 管理面方法调用

> **须知**
>
> 为与华为云SDK保持同步更新，管理面方法的调用方式发生变更，需使用请求类构造参数，调用后返回对应的响应类。原有调用方式暂时保留，后续不再更新，计划下线，建议您尽快完成切换。

记忆空间的管理面方法通过`ControlPlaneClient`调用：使用华为云SDK提供的请求类构造参数，调用后返回对应的响应类。配置项与异常说明请参见[管理面API调用方式变更说明](management_plane_migration.md)。

**表1** 存量管理面方法对照

| 存量管理面方法（暂时保留） | 新方法 | 说明 |
| --- | --- | --- |
| `createSpace(name)` / `createSpace(name, messageTtlHours, description)` 等重载 | **createCoreSpace** | 创建记忆空间 |
| `listSpaces()` / `listSpaces(limit, offset)` | **listCoreSpaces** | 查询记忆空间列表 |
| `getSpace(spaceId)` | **showCoreSpace** | 获取记忆空间详情 |
| `updateSpace(spaceId, name, description, messageTtlHours)` 等重载 | **updateCoreSpace** | 更新记忆空间 |
| `deleteSpace(spaceId)` | **deleteCoreSpace** | 删除记忆空间 |
| `listMemories(spaceId)` / `listMemories(spaceId, limit, offset, filters)` | **listCoreSpaceMemories** | 查询记忆列表 |
| `createApiKey()` | **createCoreSpaceApiKey** | 创建 API Key |

存量`createSpace`会自动创建 API Key 并回填到返回结果；新方法`createCoreSpace`不会自动创建 API Key，如需数据面访问请另行调用`createCoreSpaceApiKey`。存量`listMemories`使用数据面 API Key 认证；新方法`listCoreSpaceMemories`为管理面接口，使用 AK/SK 认证。

此外，存量`createSpace`默认`messageTtlHours`由调用方传入（常用 168）、默认开启公网访问（`public_access_enable=true`），并把`getApiKey()`明文回填到返回结果。**等价于存量 createSpace 的写法**：

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceNetworkRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceResponse;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
CreateCoreSpaceApiKeyResponse key = cp.getSyncClient().createCoreSpaceApiKey(
        new CreateCoreSpaceApiKeyRequest());
CreateCoreSpaceResponse space = cp.getSyncClient().createCoreSpace(
        new CreateCoreSpaceRequest().withBody(new CreateCoreSpaceRequestBody()
                .withName("your_space_name")
                .withMessageTtlHours(168)
                .withApiKeyId(key.getId())
                .withNetworkAccess(new CreateCoreSpaceNetworkRequestBody()
                        .withPublicAccessEnable(true))));
System.out.println(space.getId() + " " + key.getApiKey());
```

**表2** 记忆空间管理方法请求与响应类

| 新方法 | 请求类 | 响应类 |
| --- | --- | --- |
| createCoreSpace | CreateCoreSpaceRequest | CreateCoreSpaceResponse |
| listCoreSpaces | ListCoreSpacesRequest | ListCoreSpacesResponse |
| showCoreSpace | ShowCoreSpaceRequest | ShowCoreSpaceResponse |
| updateCoreSpace | UpdateCoreSpaceRequest | UpdateCoreSpaceResponse |
| deleteCoreSpace | DeleteCoreSpaceRequest | DeleteCoreSpaceResponse |
| listCoreSpaceMemories | ListCoreSpaceMemoriesRequest | ListCoreSpaceMemoriesResponse |
| createCoreSpaceApiKey | CreateCoreSpaceApiKeyRequest | CreateCoreSpaceApiKeyResponse |

字段说明、是否必选、取值范围请参见API参考中对应接口页，例如[创建记忆空间](https://support.huaweicloud.com/api-agentarts/CreateCoreSpace.html)。请求类通过`withXxx(...)`链式设置参数，响应类通过`getXxx()`读取字段。

> 请求类中的`spaceId`类型为`java.util.UUID`，响应类中`CoreSpace.getId()`同样返回`UUID`。若手上是字符串 ID，请用`UUID.fromString(id)`转换。

**创建记忆空间**

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceResponse;

import java.util.UUID;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
CreateCoreSpaceResponse resp = cp.getSyncClient().createCoreSpace(
        new CreateCoreSpaceRequest().withBody(new CreateCoreSpaceRequestBody()
                .withName("your_space_name")));
UUID spaceId = resp.getId();
System.out.println(spaceId);
```

**查询记忆空间列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreSpaceSummary;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpacesResponse;

ListCoreSpacesResponse resp = cp.getSyncClient().listCoreSpaces(
        new ListCoreSpacesRequest().withLimit(20).withOffset(0)); // 存量 listSpaces 默认 20/0
System.out.println(resp.getTotal());
if (resp.getSpaces() != null) {
    for (CoreSpaceSummary item : resp.getSpaces()) {
        System.out.println(item.getId() + " " + item.getName());
    }
}
```

**获取详情、更新与删除**

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreSpaceResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreSpaceRequestBody;

ShowCoreSpaceResponse detail = cp.getSyncClient().showCoreSpace(
        new ShowCoreSpaceRequest().withSpaceId(spaceId));
System.out.println(detail.getStatus());

cp.getSyncClient().updateCoreSpace(
        new UpdateCoreSpaceRequest()
                .withSpaceId(spaceId)
                .withBody(new UpdateCoreSpaceRequestBody()
                        .withDescription("updated description")
                        .withMessageTtlHours(168)));

cp.getSyncClient().deleteCoreSpace(
        new DeleteCoreSpaceRequest().withSpaceId(spaceId));
```

**查询记忆列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpaceMemoriesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreSpaceMemoriesResponse;
import com.huaweicloud.sdk.agentarts.v1.model.MemoryRecord;

ListCoreSpaceMemoriesResponse resp = cp.getSyncClient().listCoreSpaceMemories(
        new ListCoreSpaceMemoriesRequest().withSpaceId(spaceId).withLimit(10));
System.out.println(resp.getTotal());
if (resp.getItems() != null) {
    for (MemoryRecord item : resp.getItems()) {
        System.out.println(item.getId() + " " + item.getContent());
    }
}
```

**创建 API Key**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreSpaceApiKeyResponse;

CreateCoreSpaceApiKeyResponse resp = cp.getSyncClient().createCoreSpaceApiKey(
        new CreateCoreSpaceApiKeyRequest());
System.out.println(resp.getId());
```

响应中的`getApiKey()`为密钥明文，请妥善保存，避免打印或写入日志。

**异步调用**

异步调用使用`cp.getAsyncClient()`，方法名以`Async`结尾，返回`CompletableFuture`：

```java
import java.util.concurrent.CompletableFuture;

CompletableFuture<ListCoreSpacesResponse> future = cp.getAsyncClient()
        .listCoreSpacesAsync(new ListCoreSpacesRequest().withLimit(10));
ListCoreSpacesResponse resp = future.join();
```

会话管理、消息管理、记忆检索等数据面方法的调用方式不变，无需修改。

## API 参考

### 构造函数

```java
// 完整参数
MemoryClient memoryClient = new MemoryClient(regionName, apiKey, verifySsl);

// 默认 SSL 验证
MemoryClient memoryClient = new MemoryClient(regionName, apiKey);

// 使用环境变量默认值
MemoryClient memoryClient = new MemoryClient();
```

### 存量管理面方法：空间管理

> 存量方法，后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。

#### createSpace — 创建空间

```java
SpaceInfo space = memoryClient.createSpace(
    "my-space",     // name: 空间名称
    168,            // messageTtlHours: 消息 TTL（小时）
    "描述文本"       // description: 可选描述
);
```

**返回**：`SpaceInfo`（id, name, description, status, apiKey, apiKeyId, publicDomain, createdAt, updatedAt）

#### listSpaces — 列出空间

```java
SpaceListResponse result = memoryClient.listSpaces(20, 0);  // limit, offset
List<SpaceInfo> spaces = result.getItems();
int total = result.getTotal();
```

#### getSpace — 获取空间

```java
SpaceInfo space = memoryClient.getSpace("space-id-123");
```

#### updateSpace — 更新空间

```java
SpaceInfo updated = memoryClient.updateSpace(
    "space-id-123",     // spaceId
    "new-name",         // name（可选，null 跳过）
    "new description",  // description（可选）
    336                 // messageTtlHours（可选）
);
```

#### deleteSpace — 删除空间

```java
memoryClient.deleteSpace("space-id-123");
```

#### createApiKey — 创建 API Key

```java
ApiKeyInfo key = memoryClient.createApiKey();
// key.getApiKey() → API Key 字符串
// key.getId() → Key ID
```

### 数据面：会话管理

#### createMemorySession — 创建会话

```java
SessionInfo session = memoryClient.createMemorySession(
    spaceId,        // 空间 ID
    null,           // 可选 session ID（null 自动生成）
    "actor-1",      // 可选 actor ID
    null            // 可选 assistant ID
);
```

### 数据面：消息管理

#### addMessages — 添加消息

```java
TextMessage msg1 = new TextMessage("user", "你好！");
TextMessage msg2 = new TextMessage("assistant", "你好！");
ToolCallMessage toolCall = new ToolCallMessage("call-1", "search", "{\"query\":\"test\"}");
ToolResultMessage toolResult = new ToolResultMessage("call-1", "搜索结果");

MessageBatchResponse batch = memoryClient.addMessages(spaceId, sessionId, List.of(msg1, msg2));
// batch.getItems() → 添加的消息列表
```

#### 消息类型

```java
// 文本消息
TextMessage textMsg = new TextMessage("user", "Hello");
textMsg.setActorId("actor-1");

// 工具调用消息
ToolCallMessage toolCallMsg = new ToolCallMessage("call-id", "tool-name", "{\"arg\":\"value\"}");

// 工具结果消息
ToolResultMessage toolResultMsg = new ToolResultMessage("call-id", "result data");
```

#### listMessages — 列出消息

```java
MessageListResponse result = memoryClient.listMessages(spaceId, sessionId, 10, 0);
// result.getItems() → List<MessageInfo>
// result.getTotal() → 总数
```

#### getLastKMessages — 获取最近 K 条消息

```java
List<MessageInfo> messages = memoryClient.getLastKMessages(sessionId, 10, spaceId);
```

#### getMessage — 获取单条消息

```java
MessageInfo msg = memoryClient.getMessage("message-id", spaceId, sessionId);
```

### 数据面：记忆管理

#### searchMemories — 搜索记忆

```java
// 无过滤条件
MemorySearchResponse result = memoryClient.searchMemories(spaceId);

// 带过滤条件
MemorySearchFilter filter = new MemorySearchFilter();
filter.setQuery("关键词");
filter.setActorId("actor-1");
filter.setTopK(5);
filter.setMinScore(0.7);
MemorySearchResponse result = memoryClient.searchMemories(spaceId, filter);
```

#### listMemories — 列出记忆

> 存量方法，后续不再更新，计划下线。建议改用新方法`listCoreSpaceMemories`，请参见[管理面方法调用](#管理面方法调用)。

```java
MemoryListResponse result = memoryClient.listMemories(spaceId);
// 或带分页和过滤
MemoryListResponse result = memoryClient.listMemories(spaceId, 10, 0, null);
```

#### getMemory — 获取单条记忆

```java
MemoryInfo memory = memoryClient.getMemory(spaceId, "memory-id");
```

#### deleteMemory — 删除记忆

```java
memoryClient.deleteMemory(spaceId, "memory-id");
```

### 数据面：会话管理（新增）

```java
// 创建会话（可启用会话级鉴权与 scope 隔离维度）
SessionInfo session = memoryClient.createMemorySession(
    spaceId, null, "actor-1", "assistant-1",
    Map.of("title", "support-chat"),            // meta
    true,                                        // enableSessionAuth：响应携带 api_key
    Map.of("actor_id", "actor-1"));              // scope：仅预置维度，自定义维度需先在 Space 登记

// 列出会话（actor_id 过滤 + session_id 多值）
SessionListResponse sessions = memoryClient.listMemorySessions(spaceId, 20, 0,
    new SessionListFilter().withActorId("actor-1").withSessionIds(List.of("s-1", "s-2")));

// 查询 / 删除会话
SessionInfo detail = memoryClient.getMemorySession(spaceId, "session-id");
memoryClient.deleteMemorySession(spaceId, "session-id");
```

### 数据面：消息扩展（新增）

```java
// custom_extract_prompt 必须搭配 is_force_extract=true
memoryClient.addMessages(spaceId, sessionId, messages, null, null, true,
    "只抽取长期偏好，忽略寒暄");

// 消息级 id 与 skip_extract（TextMessage / ToolCallMessage / ToolResultMessage 均支持）
TextMessage msg = new TextMessage("user", "hello");
msg.setId("fixed-msg-id");      // 幂等：冲突报错
msg.setSkipExtract(true);       // 入库但跳过记忆抽取

// 游标分页 + 排序（order: asc|desc，sort_by: seq|message_time）
MessageListResponse page = memoryClient.listMessages(spaceId, sessionId, 2, 0,
    new MessageListFilter().withOrder("asc").withSortBy("seq"));
while (Boolean.TRUE.equals(page.getHasMore())) {
    page = memoryClient.listMessages(spaceId, sessionId, 2, 0,
        new MessageListFilter().withCursor(page.getNextCursor()));
}
```

### 数据面：记忆写入（新增）

```java
// 直接创建长期记忆（scope 键集合必须与写入策略的 scope_keys 一致）
MemoryInfo created = memoryClient.createMemory(spaceId, new CreateMemoryRequest()
    .withContent("用户偏好 Java")
    .withStrategyType("semantic")
    .withStrategyId(strategyId)     // 可从 Space 内置策略或 listMemories 获取
    .withActorId("actor-1")
    .withMeta(Map.of("fact", "preference")));

// 更新记忆（content / meta 至少一个）
MemoryInfo updated = memoryClient.updateMemory(spaceId, created.getId(),
    new UpdateMemoryRequest().withContent("用户偏好 Kotlin"));

// searchMemories 新过滤字段：only_actived / rerank / scope
MemorySearchFilter filter = new MemorySearchFilter();
filter.setQuery("偏好");
filter.setOnlyActived(true);
filter.setRerank(true);
MemorySearchResponse resp = memoryClient.searchMemories(spaceId, filter);
for (MemorySearchResult r : resp.getResults()) {
    r.getRecord().getContent();  r.getScore();
}
```

> `MemorySearchResponse.getResults()` 返回类型由 `List<Map<String,Object>>` 变更为类型安全的 `List<MemorySearchResult>`（`getRecord()`/`getScore()`）；`getRecords()` 可直接取记录列表。

### 数据面：画像记忆 Profile Mem（新增）

```java
// 画像值写入（scope 为 "维度:值" 分号串联的定位串，键集合须等于模板 scope_keys）
ProfileMemInfo profile = memoryClient.createProfileMem(spaceId, new CreateProfileMemRequest()
    .withTemplateId(templateId)
    .withScope("actor_id:actor-1;session_id:session-1")
    .withSchema(List.of(new ProfileMemValue("preferred_language", "java"))));

// 查询 / 列出 / 更新 / 删除
ProfileMemInfo detail = memoryClient.getProfileMem(spaceId, profile.getProfileId());
ProfileMemListResponse list = memoryClient.listProfileMems(spaceId, 20, 0,
    new ProfileMemListFilter().withTemplateId(templateId).withScope("actor_id:actor-1"));
ProfileMemInfo updated = memoryClient.updateProfileMem(spaceId, profile.getProfileId(),
    new UpdateProfileMemRequest().withSchema(List.of(new ProfileMemValue("preferred_language", "go"))));
memoryClient.deleteProfileMem(spaceId, profile.getProfileId());
```

### 管理面：画像模板 Profile Template（新增，AK/SK）

```java
// 画像模板走控制面（AK/SK 签名），位于 /spaces/{space_id}/profile-templates
ProfileTemplateInfo template = memoryClient.createProfileTemplate(spaceId,
    new CreateProfileTemplateRequest()
        .withName("user-profile")
        .withScopeKeys(List.of("actor_id", "session_id"))
        .withPrompt("只记录长期稳定的画像事实")
        .withSchema(List.of(
            new ProfileTemplateSchema("preferred_language", "enum")
                .withUpdatable(true).withOptions(List.of("java", "python", "go")),
            new ProfileTemplateSchema("response_style", "text")))
        .withEnabled(true));

ProfileTemplateInfo detail = memoryClient.getProfileTemplate(spaceId, template.getTemplateId());
ProfileTemplateListResponse list = memoryClient.listProfileTemplates(spaceId, 20, 0,
    new ProfileTemplateListFilter().withScopeKeys(List.of("actor_id")));
ProfileTemplateInfo updated = memoryClient.updateProfileTemplate(spaceId, template.getTemplateId(),
    new UpdateProfileTemplateRequest().withDescription("更新描述"));

// 删除前必须先停用
memoryClient.updateProfileTemplate(spaceId, template.getTemplateId(),
    new UpdateProfileTemplateRequest().withEnabled(false));
memoryClient.deleteProfileTemplate(spaceId, template.getTemplateId());
```

## MemorySession 会话包装器

```java
MemorySession session = MemorySession.of(
    "space-123",    // spaceId
    "user-456",     // actorId
    null,           // sessionId（null 自动创建）
    "cn-southwest-2",  // regionName
    null             // apiKey；null 时从环境读取
);

// 预绑定的 API 调用
session.addMessages(List.of(new TextMessage("user", "Hello")));
List<MessageInfo> last = session.getLastKMessages(10);
MessageListResponse listed = session.listMessages();
MemorySearchResponse searched = session.searchMemories();
MemoryListResponse memories = session.listMemories();
MemoryInfo memory = session.getMemory("memory-id");
session.deleteMemory("memory-id");

// 关闭时释放资源
session.close();
```

## 返回类型

### SpaceInfo

| 字段 | 类型 | 说明 |
|------|------|------|
| `getId()` | String | 空间 ID |
| `getName()` | String | 空间名称 |
| `getDescription()` | String | 描述 |
| `getStatus()` | String | 状态 |
| `getApiKey()` | Object | API Key（创建时返回明文，get 时可能为加密标记） |
| `getApiKeyId()` | String | API Key ID |
| `getPublicDomain()` | String | 公网域名 |
| `getCreatedAt()` | String | 创建时间 |
| `getUpdatedAt()` | String | 更新时间 |

### SessionInfo

| 字段 | 类型 | 说明 |
|------|------|------|
| `getId()` | String | 会话 ID |
| `getSpaceId()` | String | 空间 ID |
| `getActorId()` | String | Actor ID |
| `getAssistantId()` | String | Assistant ID |
| `getCreatedAt()` | String | 创建时间 |

### MessageInfo

| 字段 | 类型 | 说明 |
|------|------|------|
| `getId()` | String | 消息 ID |
| `getSessionId()` | String | 会话 ID |
| `getSeq()` | int | 消息序号 |
| `getRole()` | String | 角色（user/assistant/system/tool） |
| `getParts()` | List | 消息内容（OpenAPI parts 格式） |
| `getCreatedAt()` | String | 创建时间 |

### MemoryInfo

| 字段 | 类型 | 说明 |
|------|------|------|
| `getId()` | String | 记忆 ID |
| `getSpaceId()` | String | 空间 ID |
| `getContent()` | String | 记忆内容 |
| `getMemoryType()` | String | 记忆类型 |
| `getCreatedAt()` | String | 创建时间 |

## 错误处理

```java
try {
    SpaceInfo space = memoryClient.createSpace("my-space");
} catch (RuntimeException e) {
    // 记录状态/请求标识和脱敏摘要，不记录请求体或凭证
    System.err.println("Memory request failed: " + e.getMessage());
}
```

## 完整示例

参见 `agentarts-sdk-examples` 模块中的 `MemoryUsageExample`：

```bash
export HUAWEICLOUD_SDK_MEMORY_API_KEY=your-api-key
export AGENTARTS_MEMORY_SPACE_ID=your-space-id
mvn compile exec:java -pl agentarts-sdk-examples \
  -Dexec.mainClass="com.huaweicloud.agentarts.examples.memory.MemoryUsageExample"
```

```powershell
$env:HUAWEICLOUD_SDK_MEMORY_API_KEY = "your-api-key"
$env:AGENTARTS_MEMORY_SPACE_ID = "your-space-id"
mvn compile exec:java -pl agentarts-sdk-examples `
  "-Dexec.mainClass=com.huaweicloud.agentarts.examples.memory.MemoryUsageExample"
```
