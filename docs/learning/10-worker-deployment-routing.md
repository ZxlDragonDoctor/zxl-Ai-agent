# 第十课：两个版本同时在线时，任务交给谁

`Workflow.getVersion` 解决历史回放时应该走哪段代码；Worker Deployment Versioning 解决服务应该把任务交给哪个部署版本。二者作用不同。此前停止旧 Worker 再启动新 Worker 的顺序升级，没有验证两个版本同时领取同一队列的行为。

本模块新增可选部署配置：

| 环境变量 | 含义 |
| --- | --- |
| `LESSON10_DEPLOYMENT_NAME` | 部署名称，同一组版本共用；本课限定 1–64 位字母、数字、下划线或短横线，首位字母/数字 |
| `LESSON10_BUILD_ID` | 实际代码构建的标识；本课限定 1–128 位，额外允许点号，首位字母/数字 |

两项都不存在时保持原有不分版本的教学 Worker。配置任意一项就必须完整、合法，不修剪空白、不悄悄退回原模式。`WorkerDeploymentConfiguration` 使用固定 Java SDK 1.31.0 的 `WorkerDeploymentOptions`，开启 deployment versioning，默认工作流行为为 `PINNED`；不混用旧 Build-ID 兼容集合 API。它是部署配置，用户消息或模型参数不能指定版本。

`PINNED` 的学习目标是：旧流程留在开始时的代码版本，新流程在切换 current 后由新版本接收。原版本 Worker 停止时，旧流程等待其版本恢复，不能因为另一个版本空闲就交给它执行。只有两个版本使用相同队列，并且独立历史记录证明具体构建归属，才能验收版本路由；两个不同队列或只换标签的相同代码不能证明代码升级。

## 固定版本依据

固定 [Java SDK v1.31.0 配置源码](https://github.com/temporalio/sdk-java/blob/v1.31.0/temporal-sdk/src/main/java/io/temporal/worker/WorkerDeploymentOptions.java) 已提供 deployment version 和默认行为设置，并标注 Experimental。新实验选择 CLI 1.5.1，其 [固定 go.mod](https://github.com/temporalio/cli/blob/v1.5.1/go.mod) 指定 Server 1.29.1。此前 CLI 1.4.1 / Server 1.28.0 环境保留，不用它证明新版部署路由。

当前官方概念见 [Worker Versioning](https://docs.temporal.io/worker-versioning)。运行时仍须以本课固定版本的实际命令、协议响应和历史为证据，不能照抄较新 SDK 才有的 API。SQLite 开发服务只用于本地持久对照，不表示项目已经部署生产 Temporal 集群；业务工单真相仍由专用 PG 持有。

## 验证层次

1. 配置测试确认缺省、完整、半配、非法输入和 SDK Worker 注册，不启动 poller；这不证明服务端路由。
2. 原模块回归继续验证超时、取消、版本历史、PG 事务、幂等和提交后恢复。PG 用真实独立数据库；测试环境回放不代替真实服务。
3. 真实部署实验需两套不同代码、同一队列、版本切换和原流程恢复，再分别核对 Temporal 历史与 PG 工单。
4. PG 停机恢复是另一项故障实验，必须在本课自有数据库执行，并保留原 operation、run、截止时间和失败重试记录，不能重建一条成功流程冒充恢复。

## 配置实现与回归（2026-12-16）

`DemoMain` 在建立服务客户端和访问 PG 前校验部署参数。新 `WorkerDeploymentConfigurationTest` 的 5 个方法覆盖缺省、PINNED 选项、半配拒绝、非法名称，以及同一队列上两个 SDK Worker 的注册（不启动 poller）。新增类型尚未实现时的编译红记录在本地 `target/lesson10-deployment-config-red.log`，这不是已复现的生产路由漏洞。

同版完整模块 `verify` 31/31，失败/错误/跳过均为 0（原26项加新5项），北京时间 2026-12-16 00:35:26 完成；日志 `target/lesson10-deployment-config-final-green.log`。PG 使用本批新建独立容器的 `127.0.0.1:19497/lesson10_temporal`，没有读取旧环境凭据、停止或重建旧数据库。

源码 `90118b0bf26581632cc1a168572ebb1079888801` 的 [独立模块 CI 49591616881](https://github.com/ZxlDragonDoctor/zxl-ai-agent/actions/runs/49591616881) 已成功完成，真实 PG job 的测试与报告守卫均通过。后续 CI 守卫还明确要求新部署配置测试套件存在，并将最低测试数由 26 提升至 31；该守卫代码已用本地实际 Surefire XML 执行通过。固定源码 CI 与后续守卫变更分别记录，不声称前者执行了后者。

上述自动化结果证明配置与原模块回归。后续已取得独立的真实同队列两版本路由、PG等待阶段停机与普通Chrome页面证据，见 [2026-12-16完整实跑](../verification/lesson10/2026-12-16-pinned-routing.md)。服务端实际部署与配置单测分别报告，个人掌握状态不改变。

实际服务初次路由实验在Query观测解析处中断，失败时的10项Python修复和依赖限制见 [接手记录](../verification/lesson10/2026-12-16-routing-observer.md)。后来通过独立Linux引擎入口恢复Docker访问，原47caaa流程从原历史读出TIMED_OUT，随后在明确的新67971实验中取得成功；原Workflow和失败保留，没有把新的成功冒充原流程恢复。
