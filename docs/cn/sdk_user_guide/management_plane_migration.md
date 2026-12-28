# 管理面API调用方式变更说明

## 变更说明

> **须知**
>
> 为与华为云SDK保持同步更新，管理面方法的调用方式发生变更，需使用请求类构造参数，调用后返回对应的响应类。原有调用方式暂时保留，后续不再更新，计划下线，建议您尽快完成切换。

管理面API指创建、查询、更新、删除云上资源的接口，例如智能体、智能体端点、网关、记忆空间、代码解释器的管理接口。

**智能体调用、流式输出、文件上传下载等数据面接口的调用方式不变**，无需修改。

## 新的调用方式

通过`ControlPlaneClient`获取客户端，使用华为云SDK提供的请求类构造参数并发起调用，调用后返回对应的响应类。

### Java

```java
import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreRuntimesResponse;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2");
ListCoreRuntimesResponse resp = cp.getSyncClient()
        .listCoreRuntimes(new ListCoreRuntimesRequest().withLimit(10));
System.out.println(resp.getTotal());
```

请求类通过`withXxx(...)`链式设置参数，响应类通过`getXxx()`读取字段。

异步调用使用`cp.getAsyncClient()`，方法名以`Async`结尾，返回`CompletableFuture`：

```java
import java.util.concurrent.CompletableFuture;

CompletableFuture<ListCoreRuntimesResponse> future = cp.getAsyncClient()
        .listCoreRuntimesAsync(new ListCoreRuntimesRequest().withLimit(10));
ListCoreRuntimesResponse resp = future.join();
```

Maven 依赖（版本由 BOM 统一管理）：

```xml
<dependency>
    <groupId>com.huaweicloud.agentarts</groupId>
    <artifactId>agentarts-sdk-controlplane</artifactId>
</dependency>
```

### Python

```python
from agentarts.sdk.service import ControlPlaneClient
from huaweicloudsdkagentarts.v1 import ListCoreRuntimesRequest

cp = ControlPlaneClient("cn-southwest-2")
resp = cp.sync_client.list_core_runtimes(ListCoreRuntimesRequest(limit=10))
print(resp.total)
```

异步调用使用`cp.async_client`，方法名以`_async`结尾。

## 各服务的方法对照

具体方法名对照、请求类与响应类名称、调用示例，请参见对应服务的使用指导：

- [Runtime 使用指导](runtime_user_guide.md)（智能体、智能体端点）
- [Tools 使用指导](tools_user_guide.md)（代码解释器）
- [Gateway 使用指导](gateway_user_guide.md)（网关、网关目标）
- [Memory 使用指导](memory_user_guide.md)（记忆空间）

请求类与响应类的字段说明、是否必选、取值范围，请参见[API参考](https://support.huaweicloud.com/api-agentarts/agentarts_07_0001.html)。

## 配置项

区域与访问密钥的配置方式与原有方式一致，支持通过环境变量配置，详见[环境变量配置](environment_variables.md)。

| 能力 | Java | Python |
| --- | --- | --- |
| 区域 | 构造入参；为空时从环境变量解析 | 构造入参；为空时从环境变量解析 |
| 服务端地址 | `AGENTARTS_CONTROL_ENDPOINT`环境变量覆盖，否则按区域拼接 | 同左 |
| SSL校验 | `ignoreSslVerification`，默认`false`（校验开启） | `verify_ssl`：`True` / `False` / CA证书路径 |
| 超时 | 构造参数`timeoutSeconds`，默认30秒，作用于连接与读超时 | `timeout`，默认30秒 |
| 重试 | 构造参数`retryTimes`，取值0~30，默认0；配合`withRetry(invoker)`使用，仅对连接异常重试 | `retry_times`，默认0 |

Java 重试示例：

```java
import com.huaweicloud.agentarts.sdk.service.auth.CredentialProviders;

ControlPlaneClient cp = new ControlPlaneClient("cn-southwest-2", false,
        CredentialProviders.defaultBasicProvider(), 30, 3);
ListCoreRuntimesRequest req = new ListCoreRuntimesRequest().withLimit(10);
var invoker = cp.withRetry(cp.getSyncClient().listCoreRuntimesInvoker(req));
ListCoreRuntimesResponse resp = invoker.invoke();
```

> 未提供项目ID时，SDK会在构造客户端阶段查询项目ID。离线环境或单元测试请设置`HUAWEICLOUD_SDK_PROJECT_ID`以避免该查询。

## 异常说明

调用失败时抛出华为云SDK的异常，不做转换：

| 场景 | Java | Python |
| --- | --- | --- |
| 凭据缺失或不完整 | `IllegalStateException` | 凭据链异常 |
| HTTP非2xx | `ServiceResponseException` | `ClientRequestException` / `ServerResponseException` |
| SSL校验失败 | `SSLHandshakeException` | `ssl.SSLError` |

构造客户端时会输出一条摘要日志（区域、服务端地址、超时、重试、SSL模式、凭据来源类型、SDK版本），**不记录访问密钥、Authorization、token或请求体**。

## 原有调用方式

原有高层方法（如`RuntimeClient`、`CodeInterpreterClient`、`GatewayClient`、`MemoryClient`等提供的方法）的签名、参数、返回值与异常保持不变，存量代码无需改动即可继续运行。

这些方法后续不再更新，计划下线。新增代码建议直接使用本文的调用方式。