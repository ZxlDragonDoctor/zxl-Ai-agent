# 第26课：HTTP 连接失败不等于请求未发出

本单元把一次真实网络失败和一个可控实验分开。真实请求 A 在 MODEL_SELECTION 约 20 秒后得到 `RESEARCH_MODEL_NETWORK_UNAVAILABLE`，已保存的原因类型链是 `IllegalStateException → WebClientRequestException → SocketException`；随后 B 成功。这些类型不足以证明空闲连接复用就是根因，也不足以证明 A 没有到达供应商。

2026-12-02 只读检查 `target/lesson27-private/main.out.log` 时，没有找到能区分 reset、broken pipe、连接/读取超时、DNS 或 TLS 的明确原因证据。该日志包含固定诊断标签和类型摘要，本文不发布完整错误、URL、请求正文或凭据。真实供应商原因仍为 **UNKNOWN**，保留原失败与账本，不通过重复请求刷成成功。

## 先核实际传输实现

`DashScopeAgentStreamer` 使用 `WebClient.builder()`，没有显式 connector、连接池、最大空闲时间或网络连接超时设置；其业务总期限不等同于 HTTP 连接超时。

实际运行的固定候选 JAR 只读检查得到 Spring WebFlux/Web **6.2.7**、reactor-core **3.7.6**，没有 Reactor Netty、Jetty reactive client 或 Apache HttpComponents 5；已有 Apache httpclient **4.5.13** 不能使 Spring 选择 HttpComponents 5 connector。

对固定 Spring 6.2.7 的 `DefaultWebClientBuilder.initConnector` 字节码及 `JdkClientHttpConnector` 构造函数核对：这个 classpath 最终使用 JDK connector，默认构造函数调用 `java.net.http.HttpClient.newHttpClient()`。不能因项目用了 Reactor 就假定它用了 Reactor Netty 连接池。本批没有增加 Netty 依赖或修改 maxIdle 配置。

本机实际实验 JDK 为 **Oracle Java 17.0.11+7-LTS-207**，Node 为 **22.22.2**。后续复跑会把真实 `java.version` 写入结果，不假定所有 JDK 对 RST 的检测和重试完全一致。

## 可复跑工程入口

从仓库根目录执行：

```powershell
node scripts/lesson26/http-connection-probe.mjs
node --test scripts/lesson26/*.test.mjs
```

需要可执行的 Java 17+ JDK（使用单文件源码运行模式，无 Maven 或额外依赖）。Java 源码为 `scripts/lesson26/HttpConnectionProbe.java`；运行脚本只接受零参数，不能提供供应商 URL 或任意输出路径。JSON 结果以独占新文件保存至 `target/lesson26-http-probe/probe-<timestamp>.json`，不覆盖旧记录。

服务只监听 `127.0.0.1` 的随机端口，接收固定合成 POST，最多处理 16 个连接、4 个处理线程，每个 socket 有 2.5 秒读取期限。客户端连接期限 2 秒、请求期限 3 秒，外层子进程总上限 45 秒；场景结束关闭自身 listener/socket/线程池。脚本不枚举或停止既有 Java/Worker，不启动 Spring、不读取任何凭据、不访问外部服务。JDK 17 HttpClient 没有显式 close 接口，实验在独立短进程中运行，由其退出释放客户端资源。

## 两种不同的故障

四组场景分别比较共享客户端与每次新建客户端。它们都显式使用 HTTP/1.1、无 TLS，不是完整 Spring SSE 或供应商环境。

| 受控服务行为 | 本机共享默认客户端 | 本机新客户端 |
| --- | --- | --- |
| 第一 POST 成功，空闲 150ms 后 RST 关闭；客户端 400ms 后再请求 | 两次成功，建立两连接 | 两次成功，建立两连接 |
| 第一 POST 成功，保留连接；收到复用连接的完整第二 POST 后才 RST，不发响应 | 第二次 IOException → IOException → SocketException，一连接收到两 POST | 两次成功，两连接 |

第一组中旧默认实现也通过，普通空闲关闭没有复现故障。第二组人为制造“读到 POST 才丢响应”，仅说明某种网络错误如何产生；新连接在这个夹具下通过不能证明真实供应商根因，也不是修改生产连接策略的建议。本实验没有复现真实约 20 秒耗时、HTTPS/TLS、供应商负载均衡策略或 A/B 业务输入。

报告分别记录 `postsObserved`（完整 POST 已读）、`forcedResets`、客户端成功与原因类型。只有确实收到至少两 POST、发生受控 reset 且第二响应未成功，才标记 `responseLossObserved=true`。其他 JDK 若自动重试并成功，记录实际结果、连接数和 POST 次数，不强迫测试变红。测试接受这种差异，同时拒绝“没读到 POST 却声称响应丢失”和“已成功却声称失败”的错误证据。

## 与记账和恢复的联系

在第二种故障里，服务端已经读到请求正文，客户端仍只得到网络异常。网络失败因此不能被当作“未 dispatch”退款依据，也不能自动安全重试产生副作用的操作。没有可靠供应商 usage/回执时，已有发送尝试应按项目既有规则保留 UNKNOWN，等待独立核对；实验既不修改账本，也不提供退款入口。

本单元不改变 `DashScopeAgentStreamer`、模型路由、授权、依赖、旧 UNKNOWN 集合或其他运行服务。测试先因缺少实验模块失败，再补齐实现；它是受控可观测边界，不是供应商根因修复或生产恢复验收。
