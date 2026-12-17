# 第十课：同队列版本路由与等待阶段 PG 停机恢复

2026-12-16 的真实实验补齐了此前未验的混合版本路由和本课专用 PG 停机恢复。原课六个功能单元的架构选择见 [ADR-0001](../../architecture/adr-0001-workflow-authority.md)，已有历史回放、取消、幂等与提交后进程中断证据继续保留。本批没有调用付费模型，也没有接入正式审批。

## 固定版本与边界

Java17、SDK1.31.0、CLI1.5.1、Temporal Server1.29.1，独立 SQLite 开发历史库；业务 PG 使用专用容器、`lesson10_temporal` 数据库和原有事务约束。CLI ZIP/EXE 摘要及原始观测失败见 [接手记录](2026-12-16-routing-observer.md)。官方 Windows UI Server2.58.1 原生运行于回环19369，直接连接同一19365服务；不依赖失效的 Docker Desktop 端口转发。

| 代码版本 | 实际源码 | Workflow 命令 | JAR SHA256 |
| --- | --- | --- | --- |
| `old-b01ea0d` | `b01ea0dbb10d9d7ab96820ae365d78a3992245db` | Draft → Create | `d5f1ad3451e140d0657ec3958b7ab80b44083130f9fae225dcc59732ab0ef0b8` |
| `new-review-v1` | `90118b0bf26581632cc1a168572ebb1079888801` | Draft → ReviewDraft → Create | `f551f0485e74b595300560d7471dc6189396c60ea8194335ee05174eef160eb1` |

两套 classpath 不混入其他版本业务类。公开 [实验启动器](../../../lesson10-temporal/tools/README.md) 的编译 class 与实际使用的私有启动器逐字节相同；新版本调用正式 `WorkerDeploymentConfiguration`，旧业务代码保持原样。不是给相同实现换两个标签。

## 实际同队列路由

服务、namespace、task queue 和 deployment 均专用于本实验，后3项同名 `lesson10-routing-67971fe23c874c87`。

1. 旧版本设为 current，旧流程进入等待。新版本加入同一队列并设为 current，新流程进入等待。
2. 结束已核对归属的旧 Worker，两条原流程均收到各自确认 Signal。新流程完成；只有新 poller 时，旧流程至少10秒内仍没有 Create 或完成事件，并继续绑定旧 build。
3. 恢复相同旧 JAR/build 后，旧原流程完成。不是重新启动一条业务流程，也不是两个不同队列各自运行。
4. 初始/最终描述、Query 和完成 Outcome 分别核对：run ID、operationId、原绝对 deadline、PINNED deployment version 不变；PG 每个业务操作仅一张工单，ticketId 与 Outcome 相同。

| 流程 | 原 run ID | 结果 |
| --- | --- | --- |
| `lesson10-routing-old-67971fe23c874c87` | `01a27f6b-392a-7c61-9f62-1659a03ffae4` | SUCCEEDED；旧命令序列、旧 build、PG 1单 |
| `lesson10-routing-new-67971fe23c874c87` | `01a27f6b-5655-770c-a8d4-0ba3e9aa6034` | SUCCEEDED；新命令序列、新 build、PG 1单 |

## 真实 PG 停机时保留确认

另一个独立故障场景为 `lesson10-pg-wait-outage-07674de3430e4172`，原 run `01a27f79-5114-7bc2-9a90-a2a5c4cd259e`。它已进入等待，且 PG 尚无该 operation 的工单。停止本次专用 poller 后，只停止经过 ID、标签、镜像、端口和 volume 核对的 PG 容器：

| 事件 | 实际 UTC 时间 |
| --- | --- |
| 专用 PG 已停止 | `2026-12-16T15:29:48.954040633Z` |
| 原确认 Signal 写入 Temporal 历史 | `2026-12-16T15:29:49.611123100Z` |
| 同一 PG 容器及 volume 重启 | `2026-12-16T15:29:50.264893057Z` |

停机期间没有 Create。PG 内部与 Windows19497入口就绪后，恢复同 build 的 poller，原 run/operation/deadline/PINNED版本不变，最终 SUCCEEDED。PG 恰好1个 operation、1张工单；总计3个业务回执，先前两条回执完全不变。这证明等待阶段业务 PG 停机时消息持久、恢复后继续；不外推为在途事务断电、数据损坏或备份灾备演练。

## 自动化、页面与未覆盖范围

原任务收口映射如下，不用额外生产扩展替代或扩大原六单元：

| 原任务 | 对应工程和证据 |
| --- | --- |
| 权威边界与固定环境 | 独立模块/数据库/队列，本文固定构建、实际服务及ADR |
| 确定性Workflow与Activity | TicketWorkflowImpl / PgTicketStore；I/O只在Activity，固定历史回放不重新调用外部动作 |
| 超时、错误与幂等 | 31项模块检查中的期限、最多3次重试、永久错误、并发事务及响应丢失；原operationId保持 |
| 可恢复等待、确认与取消 | 既有真实等待恢复、取消竞争和本批PG停机窗口Signal；已提交写入不回滚 |
| 同故障点对照 | 固定历史/getVersion、提交后杀Worker取回原回执、本批两build混合路由与真实PG等待恢复；各自范围单列 |
| 架构选择 | ADR-0001明确正式PG调度保留、Temporal独立对照、迁移/回退及业务约束 |

固定 `df790884a46fcc36ecec9fd285b829d620aff34b` 的 [第十课 CI](https://github.com/ZxlDragonDoctor/zxl-ai-agent/actions/runs/49724826887) 为31项 Java与10项 Python检查通过；[主项目 CI](https://github.com/ZxlDragonDoctor/zxl-ai-agent/actions/runs/49724826869) 为1117项 Java、48项评估契约、133项前端与163项交付检查通过。这些是同一固定源码的不同范围，不相加为覆盖率或真实部署实验次数。公开实验启动器另有编译与字节码一致性检查。

真实 UI 的普通 Chrome 流程见 [本批页面验收](../../images/lesson10-pinned-routing-2026-12-16/README.md)。保留的基础设施/观察失败包括：Docker run 超时但 UI 实际已创建、默认零 count 被省略、最终 describe 参数名不同、Desktop 转发失效和嵌入 UI2.42.1 的 CSP 白屏。修复观察和连接后沿同一实验及两条原业务 run 完成，不把这些问题改称业务拒绝或删除失败证据。更早47caaa实验的原 run 已从原 SQLite 读出 TIMED_OUT，不冒充成功恢复。

第十课工程验收按原六任务收口。当前正式链路仍用自身 PG 调度，Temporal 为独立对照；不宣称生产 Temporal 集群、正式审批、任意历史或跨SDK升级已验收。旧 Server1.28等待恢复、当前1.29混合路由/PG等待恢复分别有证据，没有声称所有版本和故障组合都已实测。个人掌握和笔记不自动改变。
