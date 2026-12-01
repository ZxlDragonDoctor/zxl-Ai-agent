# 第十课补验：提交之后丢失 Activity 回执

工单已提交到 PostgreSQL，并不代表 Temporal 已收到 Activity 的完成回执。如果 Worker 在这两件事之间退出，恢复后的 Activity 会重试。业务层必须根据原 `operationId` 读取原回执，避免重新创建工单；取消和重启也不会撤销已经提交的业务事务。

## 实现与默认行为

- `lesson10-temporal/.../DemoMain.java` 从受信任的启动环境读取 `LESSON10_TASK_QUEUE`，默认仍为 `lesson10-demo-v1`。覆盖值限制为 1–128 个字母、数字、点、下划线或连字符，不取自业务请求。
- `ControlledTicketActivities` 在 `PgTicketStore.create` 已返回、Activity 尚未返回时调用观察钩子。幂等重放得到 `replayed=true` 时跳过钩子，保留原业务截止时间和原回执。
- `PostCommitPause` 只有显式设置 `LESSON10_PAUSE_AFTER_COMMIT=true` 才启用。标记必须是模块 `target` 内的新文件，仅允许本演练格式的合成 operation/ticket；完整内容通过同目录硬链接独占发布后等待最多 60 秒。关闭时不创建文件、不等待。文件系统不支持硬链接时明确失败，此工具只用于离线故障注入。

Worker 的工作目录必须是 `lesson10-temporal`；`target` 按进程工作目录解析，而不是根据 JAR 路径自动定位。本次启动脚本显式设置该工作目录。钩子不是生产提交协议，也不是供应商的取消保证。Activity 原有 5 秒执行超时和最多 3 次重试保持不变；故障窗口内先提交 PG，再让 Worker 退出，恢复后通过已有幂等实现取回结果。

## 测试证据

本次先运行新增契约测试：3 项失败，原因是队列覆盖、暂停钩子和提交后观察构造入口尚不存在（`lesson10-temporal/target/postcommit-red.log`）。补齐最小实现后运行完整模块：

```text
# 工作目录 lesson10-temporal，使用课堂 PG 环境变量
mvn -o -B -ntp verify
Tests run: 26, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

最终实现日志为 `lesson10-temporal/target/postcommit-final-green.log`，完成于 2026-12-02 00:23:41 +08:00。父任务独立重跑完整 `verify`，26 项、零失败/错误/跳过，完成于 00:32:41，日志 `target/postcommit-parent-verify.log`（相对模块目录）。包含原有 22 项及新增 4 项：默认队列与覆盖校验、默认关闭、显式暂停与线程回收，以及真实 PG 提交后观察失败仍能重放原回执。PG 测试仅清理自己的随机 operation，不清空共享表。

## 持久 Temporal 服务上的实际演练

2026-12-02 使用现有本地 CLI 持久服务 `127.0.0.1:17333`、namespace `lesson10-demo`，真实 PG `lesson10_temporal`（本地 15497）。这不是 `TestWorkflowEnvironment` 的时间跳跃实验，也没有重启 Temporal 服务或 PG。

[脱敏聚合证据](../../lesson10-temporal/evidence/postcommit-2026-12-02/observation.json)保留以下实际结果：

| 核对项 | 结果 |
| --- | --- |
| 独立任务队列 | `postcommit-lab-b0604523-bd7b-4a61-ab4c-96141ab4ddfa` |
| 原 Workflow run | `01a2326d-1ccc-7629-9413-971e363bfc40` |
| operationId | `postcommit-bb13ae14-4ad5-441c-942c-610c1d3277ac` |
| 原业务 deadlineAt | `1796142518929`，恢复前后不变 |
| 提交后终止的自有 Worker | PID `37460` |
| 同队列恢复的自有 Worker | PID `10844` |
| 原有 Worker | PID `12456` 保留，未停止 |
| 最终结果 | 原 Workflow run 为 `SUCCEEDED` |
| 恢复的 Create Activity | attempt `2`，前次为 `TIMEOUT_TYPE_START_TO_CLOSE` |
| 业务回执 | 原 ticket `d7a67e8d-cc9e-4567-ba8e-39b7d3b31be7`，`replayed=true` |
| 独立 PG 只读核对 | 对应 operation 仅 1 条工单、1 条幂等记录 |

操作顺序为：启动独立 Worker → 启动并确认 Workflow → 观察完整提交标记并用 PG 独立核对工单已存在 → 再次校验该 PID 的唯一实验 JAR 命令行后仅结束它 → 保存尚无 Create 完成事件的历史 → 关闭暂停注入、同队列启动新 Worker → 查询原 Workflow 的成功结果、历史和 PG。没有创建替代 Workflow，也没有延长原截止时间。

恢复历史中同一个 Create 调度事件的第二次尝试返回原回执，最终只有一条业务写入。结束 Worker 前的历史没有 Create 完成事件；Temporal 历史会合并重试尝试信息，因此第一次实际进入 Activity 的证据同时依赖完整提交标记和独立 PG 核对，不能仅靠该时刻的历史推断。

本次实际执行的模块 JAR SHA-256 为 `719ca33def416a41b2c06b0d185b887c0900573a50ce2b0d35f495ee99519583`。它是待审查的工作区候选产物；证据中的 `sourceBaseCommit` 仅表示构建时基线，不声称该基线已经包含新增钩子。父任务审查后单独提交源码。原始历史和启动日志保留在被忽略的模块 `target/postcommit-live`，其中包含机器/Worker 身份元数据，因此公开证据只保留聚合和原始文件哈希，不提交原始历史、环境或凭据。

## 验收边界

本次证明既有 PG 幂等写入在这个精确故障窗口可恢复：原流程、原 operation 和原截止时间最终得到原回执，只创建一张工单。测试保留了合成业务记录及独立恢复 Worker，便于复核；没有修改旧运行记录。

这不等于任意外部副作用都恰好一次，也不覆盖真实模型、生产审批、Temporal 服务重启或 PG 服务器停机。任务队列来自可信启动配置，故障钩子默认关闭；它们不提供给业务用户作为任意调度或阻塞入口。
