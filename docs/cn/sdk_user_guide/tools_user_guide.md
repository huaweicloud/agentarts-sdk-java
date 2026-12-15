# Code Interpreter（代码解释器）SDK 使用指南

AgentArts Code Interpreter SDK 提供代码沙箱执行能力，支持代码执行、命令执行、文件上传/下载和包安装。

> Code Interpreter 会执行不受信任代码并产生计费。生产环境应使用预置实例、最小权限凭证、显式会话超时和 `CodeSession`/`close()` 生命周期管理；不要把来自公网的任意代码或 shell 命令直接透传。

## 概述

Code Interpreter SDK 分为管理面与数据面两部分：

- **管理面**（AK/SK 签名）— 创建/管理代码解释器实例
- **数据面**（API Key 或 IAM 认证）— 在沙箱中执行代码和操作文件

## 身份验证

### AK/SK 认证（管理面）

```bash
export HUAWEICLOUD_SDK_AK="your-access-key"
export HUAWEICLOUD_SDK_SK="your-secret-key"
```

```powershell
$env:HUAWEICLOUD_SDK_AK = "your-access-key"
$env:HUAWEICLOUD_SDK_SK = "your-secret-key"
```

### API Key 认证（数据面）

```bash
export HUAWEICLOUD_SDK_CODE_INTERPRETER_API_KEY="your-ci-api-key"
```

```powershell
$env:HUAWEICLOUD_SDK_CODE_INTERPRETER_API_KEY = "your-ci-api-key"
```

### 数据面端点（可选）

```bash
export AGENTARTS_CODEINTERPRETER_DATA_ENDPOINT="https://your-ci-endpoint.com"
```

```powershell
$env:AGENTARTS_CODEINTERPRETER_DATA_ENDPOINT = "https://your-ci-endpoint.com"
```

## 快速入门

### 使用 CodeSession 上下文管理器（推荐）

`CodeSession` 自动管理会话生命周期，退出时自动关闭会话：

```java
import com.huaweicloud.agentarts.sdk.tools.CodeSession;
import com.huaweicloud.agentarts.sdk.tools.CodeInterpreterClient;

try (CodeSession session = CodeSession.start("cn-southwest-2", "my-ci-name", "my-session")) {
    CodeInterpreterClient codeInterpreterClient = session.getClient();

    // 执行代码
    Map<String, Object> result = codeInterpreterClient.executeCode("print(1+1)");

    // 执行命令
    Map<String, Object> cmdResult = codeInterpreterClient.executeCommand("echo hello");

    // 上传文件
    codeInterpreterClient.uploadFile("/home/user/test.txt", "file content", "description");

    // 下载文件
    Object content = codeInterpreterClient.downloadFile("/home/user/test.txt");
}
// 退出 try 块时自动调用 stopSession()
```

### 手动管理会话

```java
import com.huaweicloud.agentarts.sdk.tools.CodeInterpreterClient;

CodeInterpreterClient codeInterpreterClient = new CodeInterpreterClient("cn-southwest-2");

// 启动会话
String sessionId = codeInterpreterClient.startSession("my-ci-name", "my-session");

// 执行代码
Map<String, Object> result = codeInterpreterClient.executeCode("print('Hello World')", "python", false);

// 执行命令
Map<String, Object> cmdResult = codeInterpreterClient.executeCommand("ls -la");

// 获取会话状态
CodeInterpreterSessionInfo session = codeInterpreterClient.getSession("my-ci-name", sessionId);

// 关闭会话
codeInterpreterClient.stopSession();
codeInterpreterClient.close();
```

## 管理面方法调用

> **须知**
>
> 为与华为云SDK保持同步更新，管理面方法的调用方式发生变更，需使用请求类构造参数，调用后返回对应的响应类。原有调用方式暂时保留，后续不再更新，计划下线，建议您尽快完成切换。

代码解释器的管理面方法通过`ControlPlaneClient`调用：使用华为云SDK提供的请求类构造参数，调用后返回对应的响应类。配置项与异常说明请参见[管理面API调用方式变更说明](management_plane_migration.md)。

**表1** 存量管理面方法对照

| 存量管理面方法（暂时保留） | 新方法 | 说明 |
| --- | --- | --- |
| `createCodeInterpreter(name)` / `createCodeInterpreter(name, description)` / `createCodeInterpreter(CreateCodeInterpreterRequest)` | **createCoreCodeInterpreter** | 创建代码解释器 |
| `listCodeInterpreters()` / `listCodeInterpreters(name, limit, offset)` | **listCoreCodeInterpreters** | 查询代码解释器列表 |
| `getCodeInterpreter(codeInterpreterId)` | **showCoreCodeInterpreter** | 获取代码解释器详情 |
| `updateCodeInterpreter(codeInterpreterId, updates)` / `updateCodeInterpreter(codeInterpreterId, observability, tags)` | **updateCoreCodeInterpreter** | 更新代码解释器 |
| `deleteCodeInterpreter(codeInterpreterId)` | **deleteCoreCodeInterpreter** | 删除代码解释器 |

存量方法参数中的`CreateCodeInterpreterRequest`是 SDK 自有模型类，与新方法的请求类不是同一个类。

**表2** 管理面方法请求与响应类

| 新方法 | 请求类 | 响应类 | 参数说明 |
| --- | --- | --- | --- |
| createCoreCodeInterpreter | CreateCoreCodeInterpreterRequest | CreateCoreCodeInterpreterResponse | [创建代码解释器](https://support.huaweicloud.com/api-agentarts/CreateCoreCodeInterpreter.html) |
| listCoreCodeInterpreters | ListCoreCodeInterpretersRequest | ListCoreCodeInterpretersResponse | [查询代码解释器列表](https://support.huaweicloud.com/api-agentarts/ListCoreCodeInterpreters.html) |
| showCoreCodeInterpreter | ShowCoreCodeInterpreterRequest | ShowCoreCodeInterpreterResponse | [查询代码解释器详情](https://support.huaweicloud.com/api-agentarts/ShowCoreCodeInterpreter.html) |
| updateCoreCodeInterpreter | UpdateCoreCodeInterpreterRequest | UpdateCoreCodeInterpreterResponse | [更新代码解释器](https://support.huaweicloud.com/api-agentarts/UpdateCoreCodeInterpreter.html) |
| deleteCoreCodeInterpreter | DeleteCoreCodeInterpreterRequest | DeleteCoreCodeInterpreterResponse | [删除代码解释器](https://support.huaweicloud.com/api-agentarts/DeleteCoreCodeInterpreter.html) |

字段说明、是否必选、取值范围请参见上表“参数说明”列的API参考链接。请求类通过`withXxx(...)`链式设置参数，响应类通过`getXxx()`读取字段。

> 请求类中的`codeInterpreterId`类型为`java.util.UUID`，响应类的`getId()`同样返回`UUID`。若手上是字符串 ID，请用`UUID.fromString(id)`转换。

**创建代码解释器**

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreCodeInterpreterRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreCodeInterpreterRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreCodeInterpreterResponse;

import java.util.UUID;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
CreateCoreCodeInterpreterResponse resp = cp.getSyncClient().createCoreCodeInterpreter(
        new CreateCoreCodeInterpreterRequest().withBody(new CreateCoreCodeInterpreterRequestBody()
                .withName("your_code_interpreter_name")
                .withAuthType(CreateCoreCodeInterpreterRequestBody.AuthTypeEnum.API_KEY)
                .withApiKeyName("your_api_key_name")));
UUID codeInterpreterId = resp.getId();
System.out.println(resp.getId() + " " + resp.getAccessEndpoint());
```

> **与存量创建行为的差异**：存量便捷重载`createCodeInterpreter(name)` / `createCodeInterpreter(name, description)`默认使用 IAM 认证；完整重载在`authType`为空时默认 API_KEY，且要求`apiKeyName`。生成接口没有隐式默认。存量还会做名称格式与 API_KEY/apiKeyName 的客户端校验，新接口不再校验，请按API参考填写。若从便捷重载迁移，等价写法如下：

```java
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreCodeInterpreterRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreCodeInterpreterRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreCodeInterpreterResponse;

CreateCoreCodeInterpreterResponse resp = cp.getSyncClient().createCoreCodeInterpreter(
        new CreateCoreCodeInterpreterRequest().withBody(new CreateCoreCodeInterpreterRequestBody()
                .withName("your_code_interpreter_name")
                .withAuthType(CreateCoreCodeInterpreterRequestBody.AuthTypeEnum.IAM)));
```

**查询代码解释器列表**

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolBasic;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreCodeInterpretersResponse;

ListCoreCodeInterpretersResponse resp = cp.getSyncClient().listCoreCodeInterpreters(
        new ListCoreCodeInterpretersRequest().withLimit(10));
System.out.println(resp.getTotalCount());
if (resp.getItems() != null) {
    for (CoreToolBasic item : resp.getItems()) {
        System.out.println(item.getId() + " " + item.getName());
    }
}
```

**查询代码解释器详情**

```java
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreCodeInterpreterRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreCodeInterpreterResponse;

ShowCoreCodeInterpreterResponse resp = cp.getSyncClient().showCoreCodeInterpreter(
        new ShowCoreCodeInterpreterRequest().withCodeInterpreterId(codeInterpreterId));
System.out.println(resp.getStatus());
```

**更新代码解释器**

更新请求体支持`observability`、`tags`，其余配置在创建时确定。

```java
import com.huaweicloud.sdk.agentarts.v1.model.CoreToolsTag;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreCodeInterpreterRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreCodeInterpreterRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreCodeInterpreterResponse;

import java.util.List;

UpdateCoreCodeInterpreterResponse resp = cp.getSyncClient().updateCoreCodeInterpreter(
        new UpdateCoreCodeInterpreterRequest()
                .withCodeInterpreterId(codeInterpreterId)
                .withBody(new UpdateCoreCodeInterpreterRequestBody()
                        .withTags(List.of(new CoreToolsTag().withKey("env").withValue("test")))));
```

**删除代码解释器**

```java
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreCodeInterpreterRequest;

cp.getSyncClient().deleteCoreCodeInterpreter(
        new DeleteCoreCodeInterpreterRequest().withCodeInterpreterId(codeInterpreterId));
```

**异步调用**

异步调用使用`cp.getAsyncClient()`，方法名以`Async`结尾，返回`CompletableFuture`：

```java
import java.util.concurrent.CompletableFuture;

CompletableFuture<ListCoreCodeInterpretersResponse> future = cp.getAsyncClient()
        .listCoreCodeInterpretersAsync(new ListCoreCodeInterpretersRequest().withLimit(10));
ListCoreCodeInterpretersResponse resp = future.join();
```

代码解释器会话的创建、调用、文件传输等数据面方法的调用方式不变，无需修改。

## API 参考

### 构造函数

```java
// 使用默认认证类型（API_KEY）
CodeInterpreterClient codeInterpreterClient = new CodeInterpreterClient(region);

// 指定数据端点
CodeInterpreterClient codeInterpreterClient = new CodeInterpreterClient(region, dataEndpoint);

// 完整参数
CodeInterpreterClient codeInterpreterClient = new CodeInterpreterClient(region, dataEndpoint, authType, verifySsl);
```

| 参数 | 说明 | 默认值 |
|------|------|--------|
| `region` | 华为云区域 | `Constants.getRegion()` |
| `dataEndpoint` | 数据面端点 URL | 自动检测 |
| `authType` | 认证类型：`"API_KEY"` 或 `"IAM"` | `"API_KEY"` |
| `verifySsl` | 是否验证 SSL | `true` |

生产环境必须保持 `verifySsl=true`。关闭证书验证仅用于隔离的本地诊断，不能作为证书问题的长期规避方案。

### 存量管理面方法：代码解释器管理

> 存量方法，后续不再更新，计划下线。建议改用新方法，请参见[管理面方法调用](#管理面方法调用)。

#### createCodeInterpreter — 创建代码解释器

```java
CodeInterpreterInfo ci = codeInterpreterClient.createCodeInterpreter("my-ci", "描述");
// ci.getId() → 代码解释器 ID
```

#### listCodeInterpreters — 列出代码解释器

```java
CodeInterpreterListResponse result = codeInterpreterClient.listCodeInterpreters(null, 10, 0);
// name, limit, offset
```

#### getCodeInterpreter — 获取代码解释器

```java
CodeInterpreterInfo ci = codeInterpreterClient.getCodeInterpreter("ci-id-123");
```

#### updateCodeInterpreter — 更新代码解释器

```java
Map<String, Object> updates = Map.of("tags", List.of(Map.of("key", "env", "value", "test")));
CodeInterpreterInfo updated = codeInterpreterClient.updateCodeInterpreter("ci-id-123", updates);
```

#### deleteCodeInterpreter — 删除代码解释器

```java
codeInterpreterClient.deleteCodeInterpreter("ci-id-123");
```

### 数据面：会话管理

#### startSession — 启动会话

```java
String sessionId = codeInterpreterClient.startSession("ci-name", "session-name", 900);
// codeInterpreterName, sessionName, sessionTimeout(秒)
```

#### getSession — 获取会话状态

```java
CodeInterpreterSessionInfo session = codeInterpreterClient.getSession("ci-name", "session-id");
```

#### stopSession — 关闭会话

```java
boolean success = codeInterpreterClient.stopSession();
```

### 数据面：代码执行

#### executeCode — 执行代码

```java
Map<String, Object> result = codeInterpreterClient.executeCode(
    "print(1+1)",       // code: 代码字符串
    "python",           // language: 编程语言
    false               // clearContext: 是否清除上下文
);
```

#### executeCommand — 执行 Shell 命令

```java
Map<String, Object> result = codeInterpreterClient.executeCommand("echo hello");
```

#### invoke — 通用调用

```java
Map<String, Object> result = codeInterpreterClient.invoke("execute_code", Map.of(
    "code", "print(1+1)",
    "language", "python",
    "clear_context", false
));
```

### 数据面：文件操作

#### uploadFile — 上传单个文件

```java
Map<String, Object> result = codeInterpreterClient.uploadFile(
    "/home/user/test.txt",  // path: 沙箱内路径
    "file content",          // content: 文件内容
    "description"            // description: 文件描述
);
```

#### uploadFiles — 上传多个文件

```java
List<Map<String, String>> files = List.of(
    Map.of("path", "/home/user/a.txt", "content", "content a"),
    Map.of("path", "/home/user/b.txt", "content", "content b")
);
Map<String, Object> result = codeInterpreterClient.uploadFiles(files);
```

#### downloadFile — 下载单个文件

```java
Object content = codeInterpreterClient.downloadFile("/home/user/test.txt");
```

#### downloadFiles — 下载多个文件

```java
Map<String, Object> result = codeInterpreterClient.downloadFiles(List.of("/home/user/a.txt", "/home/user/b.txt"));
```

文件路径被限制在沙箱默认目录 `/home/user` 下：相对路径会在该目录解析，绝对路径必须位于该目录内，包含控制字符或规范化后越界的 `..` 路径会被拒绝。HTTP 客户端默认将单次请求体和响应体分别限制为 64 MiB；大文件应拆分，并同时遵守服务端配额。

### 数据面：环境管理

#### installPackages — 安装包

```java
Map<String, Object> result = codeInterpreterClient.installPackages(List.of("numpy", "pandas"), false);
// packages, upgrade
```

#### clearContext — 清除上下文

```java
Map<String, Object> result = codeInterpreterClient.clearContext();
```

## CodeSession 上下文管理器

```java
// 基本用法
try (CodeSession session = CodeSession.start(region, ciName, sessionName)) {
    CodeInterpreterClient codeInterpreterClient = session.getClient();
    // 使用 codeInterpreterClient 执行操作...
}
// 自动调用 stopSession()

// 使用完整参数
try (CodeSession session = CodeSession.start(region, ciName, sessionName, authType, verifySsl)) {
    // ...
}
```

`CodeSession.close()` 会尽力停止远端 session，并始终关闭底层客户端；停止失败会抛给调用方。手工管理时应在 `finally` 中执行 `stopSession()` 和 `close()`，避免沙箱继续占用和计费。

## 完整示例

参见 `agentarts-sdk-examples` 模块中的 `CodeInterpreterExample`：

```bash
export HUAWEICLOUD_SDK_CODE_INTERPRETER_API_KEY=your-api-key
export AGENTARTS_CODE_INTERPRETER_NAME=your-ci-name
mvn compile exec:java -pl agentarts-sdk-examples \
  -Dexec.mainClass="com.huaweicloud.agentarts.examples.tools.CodeInterpreterExample"
```

```powershell
$env:HUAWEICLOUD_SDK_CODE_INTERPRETER_API_KEY = "your-api-key"
$env:AGENTARTS_CODE_INTERPRETER_NAME = "your-ci-name"
mvn compile exec:java -pl agentarts-sdk-examples `
  "-Dexec.mainClass=com.huaweicloud.agentarts.examples.tools.CodeInterpreterExample"
```
