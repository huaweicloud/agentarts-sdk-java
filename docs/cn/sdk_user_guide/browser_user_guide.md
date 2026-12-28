# Browser SDK 使用指南

## 概述

Browser SDK 提供浏览器沙箱服务的管理能力，管理面方法覆盖以下资源：

- **浏览器**：创建、查询、更新、删除浏览器资源。
- **浏览器标签**：批量添加/删除标签、查询标签、按标签过滤与统计。
- **浏览器配置文件（Profile）**：创建、查询、删除配置文件，以及配置文件的标签管理。
- **浏览器会话**：查询会话列表、查询会话详情、终止会话。

会话的创建（启动）与浏览器自动化操作（导航、点击、截图等）属于数据面，不在本文的管理面方法范围内。

Java SDK 此前未提供浏览器管理面的封装方法，无存量方法，不涉及存量方法迁移。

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

管理面方法使用华为云 AK/SK 进行身份认证，推荐通过环境变量配置：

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

更多环境变量说明请参见[环境变量配置](environment_variables.md)。

## 管理面方法调用

管理面方法通过 `ControlPlaneClient` 获取客户端，使用华为云SDK的请求类构造参数并发起调用，调用后返回对应的响应类：

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
// 待 Java SDK 包含浏览器 API 后：
// cp.getSyncClient().createCoreBrowser(new CreateCoreBrowserRequest().withBody(...));
```

请求类通过 `withXxx(...)` 链式设置参数，响应类通过 `getXxx()` 读取字段。异步调用使用 `cp.getAsyncClient()`，方法名以 `Async` 结尾，返回 `CompletableFuture`。客户端的区域、服务端地址、SSL 校验、超时、重试等配置说明，请参见[管理面API调用方式变更说明](management_plane_migration.md)。

**管理面方法与请求/响应类一览**

以下方法名与类名按华为云SDK命名规则整理（与 Python SDK 的 `create_core_browser` 等方法一一对应），当前 Java 依赖版本尚未包含，升级后以实际发布的 SDK 为准。

浏览器管理：

| 管理面方法 | 请求类 | 响应类 | 说明 |
| --- | --- | --- | --- |
| createCoreBrowser | CreateCoreBrowserRequest | CreateCoreBrowserResponse | 创建浏览器 |
| showCoreBrowser | ShowCoreBrowserRequest | ShowCoreBrowserResponse | 查询浏览器详情 |
| listCoreBrowsers | ListCoreBrowsersRequest | ListCoreBrowsersResponse | 查询浏览器列表 |
| updateCoreBrowser | UpdateCoreBrowserRequest | UpdateCoreBrowserResponse | 更新浏览器 |
| deleteCoreBrowser | DeleteCoreBrowserRequest | DeleteCoreBrowserResponse | 删除浏览器 |

浏览器标签：

| 管理面方法 | 请求类 | 响应类 | 说明 |
| --- | --- | --- | --- |
| batchCreateCoreBrowserTags | BatchCreateCoreBrowserTagsRequest | BatchCreateCoreBrowserTagsResponse | 批量添加浏览器标签 |
| batchDeleteCoreBrowserTags | BatchDeleteCoreBrowserTagsRequest | BatchDeleteCoreBrowserTagsResponse | 批量删除浏览器标签 |
| listCoreBrowserTags | ListCoreBrowserTagsRequest | ListCoreBrowserTagsResponse | 查询浏览器标签列表 |
| listAllCoreBrowserTags | ListAllCoreBrowserTagsRequest | ListAllCoreBrowserTagsResponse | 查询账号下所有浏览器标签列表 |
| listCoreBrowsersByTags | ListCoreBrowsersByTagsRequest | ListCoreBrowsersByTagsResponse | 根据标签查询浏览器列表 |
| showCoreBrowserNumsByTags | ShowCoreBrowserNumsByTagsRequest | ShowCoreBrowserNumsByTagsResponse | 根据标签查询浏览器数量 |

配置文件管理：

| 管理面方法 | 请求类 | 响应类 | 说明 |
| --- | --- | --- | --- |
| createCoreBrowserProfile | CreateCoreBrowserProfileRequest | CreateCoreBrowserProfileResponse | 创建浏览器配置文件 |
| showCoreBrowserProfile | ShowCoreBrowserProfileRequest | ShowCoreBrowserProfileResponse | 查询浏览器配置文件详情 |
| listCoreBrowserProfiles | ListCoreBrowserProfilesRequest | ListCoreBrowserProfilesResponse | 查询浏览器配置文件列表 |
| deleteCoreBrowserProfile | DeleteCoreBrowserProfileRequest | DeleteCoreBrowserProfileResponse | 删除浏览器配置文件 |

配置文件当前不提供更新方法。

配置文件标签：

| 管理面方法 | 请求类 | 响应类 | 说明 |
| --- | --- | --- | --- |
| batchCreateCoreBrowserProfileTags | BatchCreateCoreBrowserProfileTagsRequest | BatchCreateCoreBrowserProfileTagsResponse | 批量添加配置文件标签 |
| batchDeleteCoreBrowserProfileTags | BatchDeleteCoreBrowserProfileTagsRequest | BatchDeleteCoreBrowserProfileTagsResponse | 批量删除配置文件标签 |
| listCoreBrowserProfileTags | ListCoreBrowserProfileTagsRequest | ListCoreBrowserProfileTagsResponse | 查询配置文件标签列表 |
| listAllCoreBrowserProfileTags | ListAllCoreBrowserProfileTagsRequest | ListAllCoreBrowserProfileTagsResponse | 查询账号下所有配置文件标签列表 |
| listCoreBrowserProfilesByTags | ListCoreBrowserProfilesByTagsRequest | ListCoreBrowserProfilesByTagsResponse | 根据标签查询配置文件列表 |
| showCoreBrowserProfileNumsByTags | ShowCoreBrowserProfileNumsByTagsRequest | ShowCoreBrowserProfileNumsByTagsResponse | 根据标签查询配置文件数量 |

会话管理：

| 管理面方法 | 请求类 | 响应类 | 说明 |
| --- | --- | --- | --- |
| listCoreBrowserSessions | ListCoreBrowserSessionsRequest | ListCoreBrowserSessionsResponse | 查询浏览器会话列表 |
| showCoreBrowserSession | ShowCoreBrowserSessionRequest | ShowCoreBrowserSessionResponse | 查询浏览器会话详情 |
| stopCoreBrowserSession | StopCoreBrowserSessionRequest | StopCoreBrowserSessionResponse | 终止浏览器会话 |

会话的创建（启动）是数据面操作，没有对应的管理面方法。

字段说明、是否必选、取值范围请参见[API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0001.html)中对应接口页。

## 调用示例

> 以下示例适用于 Java SDK 依赖的华为云SDK包含浏览器 API 之后；类名、方法名与字段名按华为云SDK命名规则整理，实际以发布的 SDK 为准。

### 浏览器管理

**创建浏览器**

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreBrowserRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreBrowserRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreBrowserResponse;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
CreateCoreBrowserResponse resp = cp.getSyncClient().createCoreBrowser(
        new CreateCoreBrowserRequest().withBody(new CreateCoreBrowserRequestBody()
                .withName("my-browser")
                .withDescription("我的浏览器")
                .withAuthType("API_KEY")
                .withApiKeyName("demo-key")));
System.out.println(resp.getId());
```

`authType` 取值为 `API_KEY` 或 `IAM`，默认 `IAM`；使用 `API_KEY` 认证时需指定 `apiKeyName`。请求体还支持 `description`、`isCheckPermission`（仅 `authType` 为 `IAM` 时可设为 true）、`executionAgencyName`、`observability`、`networkConfig`、`agentGatewayId`、`tags`、`rootCaCertificates` 字段。

**查询浏览器列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowsersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowsersResponse;

ListCoreBrowsersResponse resp = cp.getSyncClient().listCoreBrowsers(
        new ListCoreBrowsersRequest().withLimit(10));
System.out.println(resp.getTotalCount());
if (resp.getItems() != null) {
    resp.getItems().forEach(item ->
            System.out.println(item.getId() + " " + item.getName() + " " + item.getStatus()));
}
```

响应字段为 `totalCount`（总数）与 `items`（浏览器列表），注意不是 `total`。支持 `name`、`offset`、`limit`、`sortKey`、`sortDir` 及标签过滤参数（`tagKeyExists`、`tagKeyMatches`、`tagValueMatches`、`tagMatchPolicy`）。

**获取浏览器详情**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreBrowserRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreBrowserResponse;

ShowCoreBrowserResponse resp = cp.getSyncClient().showCoreBrowser(
        new ShowCoreBrowserRequest().withBrowserId("your_browser_id"));
System.out.println(resp.getName() + " " + resp.getStatus() + " " + resp.getAccessEndpoint());
```

**更新浏览器**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolsTag;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreBrowserRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreBrowserRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreBrowserResponse;

import java.util.List;

UpdateCoreBrowserResponse resp = cp.getSyncClient().updateCoreBrowser(
        new UpdateCoreBrowserRequest()
                .withBrowserId("your_browser_id")
                .withBody(new UpdateCoreBrowserRequestBody()
                        .withTags(List.of(new CoreToolsTag().withKey("env").withValue("prod")))));
System.out.println(resp.getId() + " " + resp.getStatus());
```

更新接口的请求体当前支持 `observability`、`tags`、`rootCaCertificates` 字段。

**删除浏览器**

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreBrowserRequest;

cp.getSyncClient().deleteCoreBrowser(
        new DeleteCoreBrowserRequest().withBrowserId("your_browser_id"));
```

### 浏览器标签

**为浏览器添加标签**

```java
import com.huaweicloud.sdk.agentarts.v1.model.BatchCreateCoreBrowserTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.BatchCreateCoreBrowserTagsRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolsTagForPostTMS;

import java.util.List;

cp.getSyncClient().batchCreateCoreBrowserTags(
        new BatchCreateCoreBrowserTagsRequest()
                .withBrowserId("your_browser_id")
                .withBody(new BatchCreateCoreBrowserTagsRequestBody()
                        .withTags(List.of(new CoreToolsTagForPostTMS()
                                .withKey("env").withValue("prod")))));
```

删除标签使用 `batchDeleteCoreBrowserTags`，请求体标签类为 `CoreToolsTagForDeleteTMS`。

**查询浏览器标签**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowserTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowserTagsResponse;

ListCoreBrowserTagsResponse resp = cp.getSyncClient().listCoreBrowserTags(
        new ListCoreBrowserTagsRequest().withBrowserId("your_browser_id"));
if (resp.getTags() != null) {
    resp.getTags().forEach(tag -> System.out.println(tag.getKey() + "=" + tag.getValue()));
}
```

查询账号下所有浏览器标签使用 `listAllCoreBrowserTags`（响应字段为 `totalCount` 与 `tags`，每个标签含 `key` 与 `values`）；按标签过滤浏览器使用 `listCoreBrowsersByTags`（响应字段为 `totalCount` 与 `resources`）；按标签统计浏览器数量使用 `showCoreBrowserNumsByTags`（响应字段为 `totalCount`）。

### 配置文件管理

**创建配置文件**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreBrowserProfileRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreBrowserProfileRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreBrowserProfileResponse;

CreateCoreBrowserProfileResponse resp = cp.getSyncClient().createCoreBrowserProfile(
        new CreateCoreBrowserProfileRequest().withBody(
                new CreateCoreBrowserProfileRequestBody().withName("my-profile")));
System.out.println(resp.getId());
```

请求体支持 `name`、`description`、`tags` 字段。

**查询配置文件列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowserProfilesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowserProfilesResponse;

ListCoreBrowserProfilesResponse resp = cp.getSyncClient().listCoreBrowserProfiles(
        new ListCoreBrowserProfilesRequest().withLimit(10));
System.out.println(resp.getTotalCount());
if (resp.getItems() != null) {
    resp.getItems().forEach(item -> System.out.println(item.getId() + " " + item.getName()));
}
```

**获取/删除配置文件**

配置文件的详情查询与删除通过请求类的配置文件 ID 参数指定，该参数为 header 参数（`X-Hw-Agentarts-Browser-Profile-Id`），对应的设置方法以实际发布的请求类为准：

```java
import java.util.UUID;

import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreBrowserProfileRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreBrowserProfileResponse;

ShowCoreBrowserProfileRequest req = new ShowCoreBrowserProfileRequest()
        .withProfileId(UUID.fromString("your_profile_id"));
// profileId 对应 header 参数 X-Hw-Agentarts-Browser-Profile-Id
ShowCoreBrowserProfileResponse resp = cp.getSyncClient().showCoreBrowserProfile(req);
// 3.1.227 起详情字段直接声明在响应类上
System.out.println(resp.getId() + " " + resp.getName());
```

删除配置文件使用 `deleteCoreBrowserProfile`，请求参数相同。配置文件当前不提供更新方法。

### 配置文件标签

配置文件标签方法与浏览器标签方法一一对应，调用方式相同，将请求类替换为上表中对应的配置文件标签类即可，配置文件 ID 的字段为 `profileId`（对应 header 参数 `X-Hw-Agentarts-Browser-Profile-Id`）。

### 会话管理

会话的创建（启动）是数据面操作。本节介绍管理面的会话查询与终止方法。会话详情与终止请求中的会话 ID 为 header 参数（`X-HW-AgentArts-Code-Interpreter-Session-Id`），对应的设置方法以实际发布的请求类为准。

**查询会话列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowserSessionsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreBrowserSessionsResponse;

ListCoreBrowserSessionsResponse resp = cp.getSyncClient().listCoreBrowserSessions(
        new ListCoreBrowserSessionsRequest()
                .withBrowserId("your_browser_id")
                .withLimit(10));
System.out.println(resp.getTotalCount());
if (resp.getItems() != null) {
    resp.getItems().forEach(item ->
            System.out.println(item.getSessionId() + " " + item.getSessionName() + " " + item.getStatus()));
}
```

支持按 `sessionId`、`sessionName`、`status` 过滤，`status` 取值为 `RUNNING`、`TERMINATING`、`TERMINATED`；分页与排序参数为 `limit`、`offset`、`sortKey`、`sortDir`。

**获取会话详情**

```java
import java.util.UUID;

import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreBrowserSessionRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreBrowserSessionResponse;

ShowCoreBrowserSessionRequest req = new ShowCoreBrowserSessionRequest()
        .withBrowserId("your_browser_id")
        .withSessionId(UUID.fromString("your_session_id"));
// sessionId 对应 header 参数 X-HW-AgentArts-Code-Interpreter-Session-Id
ShowCoreBrowserSessionResponse resp = cp.getSyncClient().showCoreBrowserSession(req);
System.out.println(resp.getSessionId() + " " + resp.getStatus());
```

响应字段包括 `sessionId`、`sessionName`、`status`、`createdAt`、`updatedAt`、`proxyConfiguration`、`profileId`。

**终止会话**

```java
import java.util.UUID;

import com.huaweicloud.sdk.agentarts.v1.model.StopCoreBrowserSessionRequest;

StopCoreBrowserSessionRequest req = new StopCoreBrowserSessionRequest()
        .withBrowserId("your_browser_id")
        .withSessionId(UUID.fromString("your_session_id"));
// sessionId 对应 header 参数 X-HW-AgentArts-Code-Interpreter-Session-Id
cp.getSyncClient().stopCoreBrowserSession(req);
```

## 数据面说明

会话的创建（启动）与浏览器自动化操作（导航、点击、截图等）属于数据面。Java SDK 当前未提供浏览器数据面的调用类；Python SDK 提供 `Browser` 类与 `browser_session` 上下文管理器，使用方法请参见 Python SDK 的 Browser 使用指导。

## 相关文档

- [管理面API调用方式变更说明](management_plane_migration.md)
- [环境变量配置](environment_variables.md)
- [API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0001.html)