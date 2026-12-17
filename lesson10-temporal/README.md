# 第十课：Temporal 独立实验

这个模块把“流程恢复”和“业务幂等”分开：Temporal 保存流程历史并调度 Activity；PostgreSQL 保存工单和操作回执。停止 Worker 不意味着丢失流程。重试 Activity 也不意味着可以重复创建工单。

本模块使用受控草稿，不调用付费模型。`confirm` 只是教学 Signal，不是生产审批接口，不接入正式 Agent、身份系统或第九课任务领取队列。

## 当前交付和证据边界

- Java 17 独立 Maven 模块，独立 `target/`，不修改根项目打包或依赖。
- Workflow：草稿 Activity → 版本化校验 Activity（新执行）→ 绝对截止前等待确认 → 幂等创建 Activity；只用 Temporal 的时间和等待接口。
- Signal 必须匹配 operationId；重复和迟到确认不产生新写入。Query 只读状态和草稿。
- Activity：5 秒 StartToClose、最多 30 秒 ScheduleToClose 且受剩余业务时间限制，最多 3 次重试，间隔 1 秒并按 2 倍退避，最大间隔 4 秒；永久冲突不重试。
- PG：只允许专用数据库名 `lesson10_temporal`，固定 `lesson10_demo` schema 和 `lesson10-demo` scope。操作 ID、版本化指纹、工单和回执在同一事务中处理，支持并发去重和提交后响应丢失。
- 取消等待中的流程可阻止后续写入；已经提交的工单保留，取消不是数据库回滚。取消与正在执行的 Activity 竞争时应查询业务回执，不能宣称“已取消所以绝无工单”。

2026-11-29 首批验证：10 项 `TestWorkflowEnvironment` 工作流测试、4 项真实 PG 适配测试、1 项 Temporal 测试环境与真实 PG 的提交后响应丢失测试，合计 **15 项通过，0 失败、0 跳过**；当时仅证明同版即时历史回放。

随后补齐固定旧历史与 `getVersion` 演进：[版本化记录](../docs/learning/10-history-versioning.md)。在草稿后为新执行增加 `ReviewDraft` Activity；固定的无标记旧历史保留原命令序列，新历史记录 `lesson10-draft-review` / `1`。operationId 和绝对截止不变。联合取消竞争补充用例后的独立模块 `verify` 实测 **22 项通过，0 失败/错误/跳过**（11 项基础 Workflow、4 项版本演进、4 项 PG、1 项 PG 集成、2 项取消竞争）。

父级独立重跑首批15项通过，并完成固定CLI校验、独立Worker及持久服务重启、原确认信号恢复与PG单工单核对，见[真实恢复记录](../docs/images/lesson10-temporal-2026-11-29/README.md)。旧内置UI2.39.0的Chrome CSP白屏已定位并保留失败；使用固定官方UI2.58.1独立镜像连接原服务后，普通Chrome列表→时间线→历史→刷新通过，无bypassCSP。父级已进一步完成同服务下旧Worker停止/新Worker启动：旧等待流程跳过ReviewDraft，新流程记录Version并执行ReviewDraft，各仅1张PG工单；见[真实升级](../docs/images/lesson10-versioning-2026-11-29/README.md)。多版本Worker同时领取和完整故障矩阵仍待补，第十课尚未整体结课。

## 版本锁和官方证据

| 依赖 | 固定值 | 依据 |
| --- | --- | --- |
| Java | 17 | 与主项目一致；SDK 普通发布编译目标为 Java 8，可用于 Java 17 |
| temporal-sdk / temporal-testing | 1.31.0 / 1.31.0 | [官方 Release](https://github.com/temporalio/sdk-java/releases/tag/v1.31.0)、[编译目标](https://github.com/temporalio/sdk-java/blob/v1.31.0/gradle/java.gradle)、[测试模块](https://github.com/temporalio/sdk-java/blob/v1.31.0/temporal-testing/build.gradle) |
| PostgreSQL JDBC | 42.7.5 | 独立模块显式锁定，不改变根应用 JDBC 解析结果 |
| JUnit Jupiter | 5.11.4 | 独立测试依赖 |
| 本地 Temporal CLI，已校验并实际运行 | 1.4.1 | [官方固定版本](https://github.com/temporalio/cli/releases/tag/v1.4.1)、[该版本持久文件及端口实现](https://github.com/temporalio/cli/blob/v1.4.1/temporalcli/commands.server.go) |

CLI Windows amd64 ZIP已通过官方Release API的SHA256校验：`aa93be9a3ab71ad6732f179c77f49699dea6c3fc8b896bfe83ec73f980d569a2`。实际版本输出为CLI1.4.1、Server1.28.0、UI2.39.0，二进制摘要和恢复记录另存。以上版本不是自动采用最新版本。

## 运行与测试

从仓库根目录执行：

```powershell
mvn -f lesson10-temporal/pom.xml test
```

未配置 PG 时，7 项数据库相关测试会明确 **Skipped**；这不算 PG 验收通过。要验证正式数据库路径，先建立专用教学数据库 `lesson10_temporal`，通过环境变量设置连接（值来自本机环境，不写入仓库）：

```powershell
# 自行在当前终端设置 LESSON10_PG_URL、LESSON10_PG_USER、LESSON10_PG_PASSWORD
# URL 形如 jdbc:postgresql://127.0.0.1:<port>/lesson10_temporal
mvn -f lesson10-temporal/pom.xml test
```

测试仅清理自身随机 operationId 对应的 ticket/operation，不清空整张表。初始化脚本 `src/main/resources/db/V1__lesson10.sql` 在事务与 PG advisory lock 下运行，只增加专属 schema。现有第一版表结构保持幂等；后续升级必须增加新迁移并单独验证，不靠 `CREATE TABLE IF NOT EXISTS` 改写已有列。

真实服务实验命令（本批实际使用独立持久文件，见恢复证据）：

```powershell
# 先核验本机 temporal --version 为 1.4.1，检查这些端口未被占用
# 从 lesson10-temporal 目录执行，.runtime 为被忽略的本地运行数据
temporal server start-dev --ip 127.0.0.1 --port 17333 --ui-port 18333 --namespace lesson10-demo --db-filename .runtime/temporal.db
```

默认 `start-dev` 未传 `--db-filename` 时使用内存；这个实验必须使用文件。开发服务的 SQLite 历史库用于本地持久恢复对照，不等于部署了生产 Temporal 集群。业务真相始终保存在 PG。

下面的入口已经随模块编译，依赖已运行的真实 Temporal 服务：

```powershell
# 在单独终端保持 Worker 运行，PG 变量必须在此终端存在
mvn -f lesson10-temporal/pom.xml exec:java -Dexec.mainClass=com.zxl.lesson10.DemoMain -Dexec.args="worker"
# 其他终端：operationId 固定，不能通过更换重试次数生成新 ID
mvn -f lesson10-temporal/pom.xml exec:java -Dexec.mainClass=com.zxl.lesson10.DemoMain -Dexec.args="start demo-operation-01 300"
mvn -f lesson10-temporal/pom.xml exec:java -Dexec.mainClass=com.zxl.lesson10.DemoMain -Dexec.args="status demo-operation-01"
mvn -f lesson10-temporal/pom.xml exec:java -Dexec.mainClass=com.zxl.lesson10.DemoMain -Dexec.args="confirm demo-operation-01"
mvn -f lesson10-temporal/pom.xml exec:java -Dexec.mainClass=com.zxl.lesson10.DemoMain -Dexec.args="result demo-operation-01"
```

同一入口支持 `cancel` 和 `history`。默认服务地址 `127.0.0.1:17333`、namespace `lesson10-demo`、task queue `lesson10-demo-v1`；可用 `LESSON10_TEMPORAL_TARGET` / `LESSON10_TEMPORAL_NAMESPACE` 调整专属环境。Client 显式拒绝相同 Workflow ID 重启；业务 operationId 仍独立校验，不能把 Workflow ID 去重当作数据库幂等。

在专属 Worker 终端设置 `LESSON10_LOSE_FIRST_RESPONSE=true` 可注入“业务已提交、Activity 未返回”故障：新提交后抛出可重试错误，下一次 Activity 读取原操作回执。生产发布前应删除教学故障入口或限制在专属教学环境。

## ADR：正式链路保持单一调度权威

选择隔离实验：保留第九课调度器用于 lease/fencing/短事务教学；使用 Temporal 对照事件历史、等待和 Activity 重试。两套调度器不领取同一任务。

收益是减少自行维护流程恢复逻辑；代价是增加 Temporal 服务、Worker 部署、历史兼容和运维负担。无论选哪种调度器，业务 operationId、指纹冲突检测、数据库唯一约束和权限校验都不能删除。

采纳的架构选择、责任比较、迁移及回退约束见 [ADR-0001](../docs/architecture/adr-0001-workflow-authority.md)：当前正式 PG 调度与 Temporal 独立实验分开，两套调度器不领取同一任务。实际 PG、历史与服务恢复证据分别记录，不把教学 Signal 暴露为生产审批。混合版本实验用的固定旧/新构建启动器和说明见 [tools](tools/README.md)，普通新 Worker 可直接通过 `LESSON10_DEPLOYMENT_NAME` 和 `LESSON10_BUILD_ID` 配置 PINNED 行为。

## 持续集成

提交 PG 后终止 Worker、恢复原 Workflow 并取回原回执的独立演练，见[提交后故障恢复](../docs/learning/10-postcommit-worker-recovery.md)。显式故障注入要求以本模块目录作为工作目录；默认不开启，也不改变原任务队列。

独立工作流 .github/workflows/lesson10-temporal.yml 使用固定PG镜像和Java17执行模块verify，要求八个测试类齐全、至少31项且零失败/错误/跳过，另运行10项Python CLI观测解析检查。它证明Temporal测试环境和真实PG，不运行持久开发服务重启或普通浏览器。固定源码 `df79088` 的两个CI均已通过；最新真实服务、版本路由和页面证据以课程实现记录为准，不把不同范围结果相加为覆盖率。

## Chrome 158+ 教学UI兼容

CLI内置UI2.39.0在新Chrome中因CSP动态import白屏。[官方问题4125](https://github.com/temporalio/ui/issues/4125)及[2.58.1修复](https://github.com/temporalio/ui/releases/tag/v2.58.1)已核对。保留CLI/Server及历史文件，单独运行固定UI镜像；本地Docker Desktop中host.docker.internal指向原教学服务：

```powershell
# 检查18433未占用，名称不要复用已存在容器
docker run --detach --name lesson10-ui-fixed --publish 127.0.0.1:18433:8080 --env TEMPORAL_ADDRESS=host.docker.internal:17333 --env TEMPORAL_CORS_ORIGINS=http://127.0.0.1:18433 temporalio/ui@sha256:ac3c13eddb4547d830991bb5eee93a5d97140134522b7297fdb2be1fe25ef925
```

打开 http://127.0.0.1:18433/namespaces/lesson10-demo/workflows 。不关闭浏览器CSP；该UI仅绑定回环地址供本地学习，不是生产公开部署方案。真实普通Chrome截图见恢复目录08–11，旧诊断截图不覆盖新UI结论。
