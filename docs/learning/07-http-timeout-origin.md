# HTTP 读取超时与真实取消的区别

2026-12-18，固定 `befd4e0` 的远程 CI 在原真实 HTTP 150ms 超时测试中失败：Spring Web 6.2.7 的 `JdkClientHttpRequest$TimeoutHandler.lambda$new$0` 直接取消 future，裸 `CancellationException` 漏过 Spring 的包装路径。不能放宽测试为“任意异常即可”，也不能把所有取消当成超时。

`MultiAgentModelFactory` 现在给同步请求工厂增加透明适配，只在取消异常堆栈包含该固定版本的精确内部定时器帧时转换为 `HttpTimeoutException`，由 RestClient 按 I/O 失败包装。原取消保留为 suppressed，避免进入 cause 链干扰取消判断；其他取消原样传播。请求方法、URI、headers、attributes、普通和流式 body、response/close 均透传。连接/读取预算、重试和模型切换规则保持原值；升级 Spring 后必须重新核对该兼容适配。

验证：真实原用例本地首次通过，但远程失败仍保留；确定性定时器来源夹具先红，再修复。最终干净 `befd4e0` 仅覆盖本次四份源码，七类 **31 项通过，零失败、错误、跳过**，包括精确来源/真实取消区分、真实150ms服务端闩锁、真实POST请求体，以及执行运行时、容量、指标、路由和研究失败分类。夹具曾因 Mockito 重建异常堆栈出现两项失败，改用保留原实例的抛出方式后重跑，未放宽生产匹配或原断言。

本地证据：`target/timeout-origin-fixture-red-20261218.log`、`target/timeout-fixed-final-befd-20261218.log`。原远程失败：[CI 50317023510](https://github.com/ZxlDragonDoctor/zxl-Ai-agent/actions/runs/50317023510)。这些是传输与回归证据，不是付费供应商、页面或整课完成证明，也不保证服务端工作随客户端超时而终止。

修复提交 `4c4c4cd` 的远程复验已通过：Java **1133 项，零失败、错误、跳过**，前端交付任务也成功。[固定版本 CI 记录](evidence/07-timeout-ci-4c4c4cd.json)与原失败分开保留；不覆盖后续尚未提交的知识页文案修改。
