# 如何新增和调用管理面 API

管理面 API（创建、查询、更新、删除云上资源的接口）由华为云SDK包`huaweicloud-sdk-agentarts`提供。AgentArts SDK 通过`ControlPlaneClient`开放该包的客户端，包中的管理面方法均可直接调用。本文介绍如何调用管理面方法、如何获取新发布的管理面 API，以及如何查询可用方法与字段。

智能体调用、流式输出、文件上传下载等数据面接口的调用方式不变，请参见各服务使用指导。

> **客户端定位**：管理面统一使用 `ControlPlaneClient`；`RuntimeClient`、`MemoryClient`、`CodeInterpreterClient`、`BrowserClient`为数据面客户端，不用于管理面。`GatewayClient`、`CustomModelProviderClient`等管理面旧封装暂时保留，后续不再更新，计划下线。

> **须知**
>
> 为与华为云SDK保持同步更新，管理面方法的调用方式发生变更，需使用请求类构造参数，调用后返回对应的响应类。原有调用方式暂时保留，后续不再更新，计划下线，建议您尽快完成切换。

## 调用管理面方法

调用分为三步：构造客户端、构造请求类并发起调用、读取响应类。

### 1. 构造客户端

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
```

区域与访问密钥的配置方式与原有方式一致，详见[环境变量配置](environment_variables.md)。`ignoreSslVerification`、`timeoutSeconds`、`retryTimes`等构造参数与异常说明请参见[管理面API调用方式变更说明](management_plane_migration.md)。

### 2. 构造请求类并发起调用

请求类位于`com.huaweicloud.sdk.agentarts.v1.model`，同步调用使用`cp.getSyncClient()`：

```java
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersResponse;

ListCoreCodeInterpretersResponse resp = cp.getSyncClient()
        .listCoreCodeInterpreters(new ListCoreCodeInterpretersRequest().withLimit(10));
```

请求参数通过`withXxx(...)`链式设置。生成客户端同时提供`xxxInvoker(...)`（可配合`cp.withRetry(...)`使用）与`cp.invoke(operation, invoker)`（统一重试与失败诊断日志），按需选用。

### 3. 读取响应类

调用返回对应的响应类，通过`getXxx()`读取字段：

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolBasic;

System.out.println(resp.getTotalCount());
if (resp.getItems() != null) {
    for (CoreToolBasic item : resp.getItems()) {
        System.out.println(item.getId() + " " + item.getName());
    }
}
```

### 异步调用

异步调用使用`cp.getAsyncClient()`，方法名以`Async`结尾，返回`CompletableFuture`：

```java
import java.util.concurrent.CompletableFuture;

import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersResponse;

CompletableFuture<ListCoreCodeInterpretersResponse> future = cp.getAsyncClient()
        .listCoreCodeInterpretersAsync(new ListCoreCodeInterpretersRequest().withLimit(10));
System.out.println(future.join().getTotalCount());
```

## 获取新发布的管理面 API

管理面方法及其请求类、响应类均由`huaweicloud-sdk-agentarts`包提供。**使用新发布的管理面 API，只需升级该依赖的版本，无需修改 AgentArts SDK 代码**：华为云发布新的管理面 API 并推出对应的`huaweicloud-sdk-agentarts`版本后，升级依赖即可导入相应的请求类，通过`ControlPlaneClient`直接调用。

某个 API 是否可用，取决于您环境中使用的`huaweicloud-sdk-agentarts`版本：已使用的版本包含该 API 即可调用；尚未包含时，请升级到包含该 API 的版本。

### 升级依赖

AgentArts SDK 的 BOM 已统一管理`huaweicloud-sdk-agentarts`版本。如需使用尚未被当前 BOM 覆盖的新版本，在项目中显式声明该依赖即可（显式声明优先于传递依赖）：

```xml
<dependency>
    <groupId>com.huaweicloud.sdk</groupId>
    <artifactId>huaweicloud-sdk-agentarts</artifactId>
    <version>3.1.xxx</version>
</dependency>
```

### 确认已使用的版本

```bash
mvn dependency:tree -Dincludes=com.huaweicloud.sdk:huaweicloud-sdk-agentarts
```

或查看本地仓库中实际下载的版本目录：

```text
~/.m2/repository/com/huaweicloud/sdk/huaweicloud-sdk-agentarts/<version>/
```

确认版本后，在依赖中查阅目标 API 对应的请求类与字段（见下节），即可构造请求并调用。

## 查询可用方法与字段

- **方法列表**：依赖 jar 的`com.huaweicloud.sdk.agentarts.v1`包中，`AgentArtsClient`（同步）与`AgentArtsAsyncClient`（异步）列出了全部可调用的管理面方法。生成方法以`xxx`（同步）、`xxxInvoker`（同步 invoker）与`xxxAsync`（异步）形式提供；在 IDE 中展开依赖 jar 即可浏览。
- **请求类、响应类与字段**：`com.huaweicloud.sdk.agentarts.v1.model`包下每个类对应一个请求类或响应类，字段通过`getXxx()`/`withXxx(...)`读写；枚举字段的取值以类中的枚举类型为准。IDE 中可直接跳转到类声明查看全部字段。
- **字段说明、是否必选、取值范围**：请参见[API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0001.html)中对应接口页。
- **存量方法与新方法的对照**：请参见各服务使用指导：[Runtime 使用指导](runtime_user_guide.md)（智能体、智能体端点）、[Tools 使用指导](tools_user_guide.md)（代码解释器）、[Gateway 使用指导](gateway_user_guide.md)（网关、网关目标）、[Memory 使用指导](memory_user_guide.md)（记忆空间）、[模型管理使用指导](model_provider_user_guide.md)（模型提供商、模型服务、模型代理）。

## 完整示例

以下示例查询代码解释器列表，并逐个查询代码解释器的标签。其中“查询代码解释器标签”接口（`listCoreCodeInterpreterTags`）没有对应的存量高层方法，直接构造请求类即可调用：

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolBasic;
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolsTagItemForResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpreterTagsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpreterTagsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersResponse;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");

// 查询代码解释器列表
ListCoreCodeInterpretersResponse resp = cp.getSyncClient()
        .listCoreCodeInterpreters(new ListCoreCodeInterpretersRequest().withLimit(10));
System.out.println(resp.getTotalCount());

if (resp.getItems() != null) {
    for (CoreToolBasic item : resp.getItems()) {
        System.out.println(item.getId() + " " + item.getName());

        // 查询该代码解释器的标签
        ListCoreCodeInterpreterTagsResponse tagsResp = cp.getSyncClient()
                .listCoreCodeInterpreterTags(
                        new ListCoreCodeInterpreterTagsRequest().withCodeInterpreterId(item.getId()));
        if (tagsResp.getTags() != null) {
            for (CoreToolsTagItemForResponse tag : tagsResp.getTags()) {
                System.out.println(tag.getKey() + "=" + tag.getValue());
            }
        }
    }
}
```

## 相关文档

- [管理面API调用方式变更说明](management_plane_migration.md)
- [环境变量配置](environment_variables.md)