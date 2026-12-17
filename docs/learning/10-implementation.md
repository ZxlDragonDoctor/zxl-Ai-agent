# 第十课工程补齐记录

## 当前工程结论（2026-12-17）

按原六个工程单元完成验收：独立工作流/PG幂等、原截止与等待取消、固定历史兼容、真实提交后Worker恢复、同队列两版本PINNED路由、等待阶段PG实际停机恢复和架构决策均有分层证据。31项Java和10项CLI解析测试、固定源码CI、普通Chrome16张页面截图分别记录，个人学习掌握不自动变化。

[最新真实路由与PG恢复](../verification/lesson10/2026-12-16-pinned-routing.md) · [实际页面及最终对账](../images/lesson10-pinned-routing-2026-12-16/README.md) · [ADR-0001](../architecture/adr-0001-workflow-authority.md) · [可编译实验启动器](../../lesson10-temporal/tools/README.md)。主项目保持现有正式PG调度，Temporal是独立对照；当前未部署生产Temporal集群，不声称所有版本的故障组合都已实测。下文按日期保留历史批次和原失败。

日期：2026-11-29。原课程：[用 Temporal 对照自建任务恢复](10-durable-workflows-with-temporal.md)。

第十课此前只有学习任务包，本批补上实际可编译、可运行的独立模块 [lesson10-temporal](../../lesson10-temporal/README.md)，尚未整体验收结课。

## 概念到代码

| 概念 | 本模块代码 | 验收结果 |
| --- | --- | --- |
| Workflow 确定性、绝对截止 | `TicketWorkflowImpl`：Temporal 时间、等待、Activity 调度 | 过期输入无草稿/写入，等待到期不写，迟到确认不写，通过 |
| 确认 Signal / Query | `TicketWorkflow` / `Snapshot` | 操作 ID 匹配、重复确认、只读状态，通过；教学确认不是生产鉴权审批 |
| 有界 Activity 重试 | `TicketWorkflowImpl.options` | 临时错误最多 3 次、永久冲突 1 次，通过 |
| 业务幂等 | `Draft.fingerprint` / `PgTicketStore` | 真实 PG 相同操作返回原回执、不同内容永久冲突、6 路并发仅 1 个工单，通过 |
| 提交后响应丢失 | `ControlledTicketActivities` / `PgWorkflowTest` | 真实 PG 提交后故障，Temporal 测试环境重试后成功且仅 1 个工单，通过 |
| 取消 | Workflow 取消等待与后续写入边界 | 等待阶段取消后无写入，通过；已经提交不回滚 |
| 历史回放 | `TicketWorkflowTest.completedHistoryReplaysWithoutExecutingActivities` | 同版即时导出历史回放通过，Activity 不再次执行；不是跨版本旧历史升级证明 |

PG 连接仅允许专用 `lesson10_temporal` 数据库，使用 `lesson10_demo` schema，未重用第九课任务领取队列。工作流、业务回执和个人学习掌握状态分离，不自动修改个人进度。

## 本次实际执行

1. 先新增测试并确认缺少 Workflow/业务适配类型导致失败，再实现模块；新增 PG Activity 集成用例再次确认缺少实现的失败后补齐。
2. `mvn -f lesson10-temporal/pom.xml test`：使用合成教学 PG 的环境变量，10 项 Workflow、4 项 PG、1 项 PG+Temporal 测试环境集成，合计 **15 通过 / 0 失败 / 0 错误 / 0 跳过**。报告在模块自己的 `target/surefire-reports/`，不提交构建产物或凭据。
3. 真实 PG 独立数据库完成初始化、事务与并发检查；未停止或重启原有容器，未改动其他课程数据库。测试清理自身随机操作记录。

## 保留的未验收范围

- 固定版本CLI已校验，真实持久服务及Worker重启已补验，见下方独立记录。
- 等待确认中Worker停止、信号入历史、服务及Worker重启、提交后响应丢失重试已组合验证；Activity在提交瞬间被杀的精确窗口仍未验证。
- 固定旧版本历史 Fixture 和代码版本升级兼容；当前同版即时回放不能替代。
- 取消与正在提交 Activity 的竞态、永久错误更多分类，以及 PG 服务重启的本课独立恢复验证。
- 课程入口、图谱双语阅读与2D切换已由整合批次截图验证；普通新版UI核心导航已通过，未覆盖官方UI所有管理按钮。

本批父级独立重跑15项通过，真实服务恢复证据见[运行与页面边界](../images/lesson10-temporal-2026-11-29/README.md)。内置UI2.39.0正常Chrome的CSP白屏已定位官方问题4125；固定独立UI2.58.1镜像连接原服务，普通Chrome列表/时间线/历史/刷新实际通过，未设置bypassCSP。旧失败与诊断仍保留，见目录08–11及fixed-ui-observation.json。完整版本来源、启动示例和 ADR 草案见模块 README。

## 固定历史与版本升级补验

新增固定旧历史、getVersion分支和新校验Activity，父独立verify22项通过（0失败/错误/跳过）；真实PG取消竞争证明已提交工单不回滚，写前零写仅是显式夹具守卫，不是供应商取消保证。[版本知识](10-history-versioning.md)与[真实Worker升级](../images/lesson10-versioning-2026-11-29/README.md)分别记录。旧等待流程升级后保持Draft/Create，新流程执行ReviewDraft并记录Version；PG各1单。早期未覆盖说明为当时状态，固定旧历史/该特定顺序升级现已补验，多版本混合路由和精确提交后杀Worker仍未覆盖。

## 2026-12-02：提交后进程中断补验

上文“精确提交后杀 Worker 未覆盖”是此前状态。本批使用独立队列和默认关闭的观察钩子，先独立确认 PG 已提交，再结束核对过身份的自有 Worker；同队列恢复后，原 Workflow 的 Create 第二次尝试读回原回执，原 operationId 和截止时间不变，PG 仅一张工单。父任务独立复核历史、回执、PG 计数，并重新运行完整模块：26 项通过，0 失败/错误/跳过。

实现和边界见[提交后恢复](10-postcommit-worker-recovery.md)，普通 Chrome 的真实原流程 Timeline → Event History → 刷新见[截图验收](../images/lesson10-postcommit-2026-12-02/README.md)。本批不覆盖多版本混合领取、任意外部副作用、生产审批或本课 PG 服务器停机，不能据此声称整课所有场景已通过。

## 2026-12-16：部署版本配置与观测协议

新增显式 PINNED 部署配置，不完整配置在连接服务或迁移数据库前拒绝；原有未配置模式保持。模块31项在新独立PG及固定源码CI均通过。新CLI1.5.1/Server1.29.1已核验官方完整SHA，但首次真实路由实验在Query观测解析处中断，不能称服务端路由通过。

观测解析已用实际原始响应复现并修复，10项独立Python测试通过；这10项不是新的Temporal部署实验。接手时原业务截止时间已过，Docker引擎无响应，未重建原Workflow或重启共享环境。详见[版本路由知识](10-worker-deployment-routing.md)、[真实失败与未验范围](../verification/lesson10/2026-12-16-routing-observer.md)。整课仍进行中，混合版本路由、PG停机恢复和本批最终部署UI截图待补；图谱阅读的截图不能替代这些部署验收。
