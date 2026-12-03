# 28 课工程交付进度

更新：2026-12-03。长期入口为前端 `/learning`。此表记录**工程和证据**，个人掌握、笔记与阅读进度由本人维护；完成代码、测试或发布学习任务不会自动标记已掌握。

## 长期执行约定

最新真实结果：干净`6d0b120`甲乙v5/30秒第三次judge后仍误放伪造“用户报告已核验”，**语义验收FAILED**，没有提案或审批。见[正式语义门实测](../images/lesson27-semantic-gate-live-2026-12-03/README.md)和[前a0正式实测](../images/lesson27-quality-v2-formal-2026-12-02/README.md)。85项控制回归通过不等于模型质量通过，整课仍进行中。

2026-12-03增量：第23课`04e62cd`正式Love预算接线，父任务干净18项回归通过，真实Love页面及供应商一次SETTLED/120token/预留归零，见[Love预算](23-love-budget-boundary.md)。第26课新增HTTP连接探针及8项脚本测试，只验证受控连接/响应丢失边界，真实供应商根因未知，见[HTTP边界](26-http-connection-failure-boundary.md)。第27课`9075b4d`/`6d0b120`候选门干净85项（PG14）通过，真实甲乙均误放、质量未通过；隔离fixture审批补验甲拒绝409、乙原Cookie撤销401，PG零新工单，不替代真实模型，见[候选门](27-candidate-publication-gate.md)、[受控审批](27-controlled-approval-lab.md)。以下表中原真实模型批次的失败及待验记录保留；个人状态和整课状态不变。

用户已授权按批依次推进剩余课程。当前补齐第十课版本演进与恢复、推进第二十七课完整业务验收；第十七、十八、二十二至二十六课仍保留各自尚缺的工程与验收，再完成第二十八课交付材料。已有实现先核实、复用和补验，不重做整套。必要的外部依赖不可用时，保留具体未验收项，不以替代品声称原主线成功。

每批完成一个完整功能单元：概念与代码定位 → 子 Agent 实现/补齐 → 失败优先测试及相关回归 → 真实依赖/模型验证 → 前端逐按钮截图 → 发布下一课完整任务 → 同步课程/图谱/边界 → 按职责细分提交并推送。进度持续写入本表和各课实现记录；表中的计划不表示未来课程已经实施。

## 工程进度表

| 课次 | 主题 | 工程状态与已知边界 | 任务/证据入口 |
| --- | --- | --- | --- |
| 1 | 模型、消息与上下文 | 已有基础实现与课程；个人学习完成由用户报告 | [第一课](01-model-context-and-agent-loop.md) |
| 2 | 真实工具调用 | 工具已接通；图谱保留 `in-progress`，不推断个人掌握 | [第二课](02-tool-calling.md) |
| 3 | 执行循环与统一结果 | 已实现，48 项专项与模型页面证据；覆盖范围见记录 | [验收](03-acceptance.md) |
| 4 | 会话与历史恢复 | 已实现；当时未新增/运行自动测试，后续相关回归不能改写原证据 | [实现](04-implementation.md) |
| 5 | 计划与依赖数据流 | 已实现严格计划校验、只读依赖快照与真实报告；未覆盖项见记录 | [实现](05-implementation.md) |
| 6 | 生命周期与失败传播 | 已实现，原子终态、失败根因及受控验收 | [实现](06-implementation.md) |
| 7 | 截止、取消与容量 | 已实现共享截止/协作取消/资源所有权；受控测试不等于生产压测 | [实现](07-implementation.md) |
| 8 | 重试与业务幂等 | 已实现单 JVM 工单实验；未开放 Agent 审批写入 | [实现](08-implementation.md) |
| 9 | 持久化与故障恢复 | 独立持久工单实验已实现；原多 Agent DAG 未迁移跨进程恢复 | [实现](09-implementation.md) |
| 10 | Temporal 工作流对照 | 独立Temporal模块已实现，26项测试通过；真实持久服务/Worker重启与信号恢复、PG单工单已有证据。旧UI的CSP白屏已用固定独立UI2.58.1复验修复；固定旧历史/getVersion及真实顺序Worker升级已补验；已补精确提交后杀自有Worker并恢复，原run/operation/deadline不变、attempt2原回执、PG仅1单；多版本混合领取等仍待验收 | [提交后恢复](10-postcommit-worker-recovery.md) · [实现](10-implementation.md) · [真实恢复](../images/lesson10-temporal-2026-11-29/README.md) |
| 11 | 上下文预算与裁剪 | 已实现初始预算、完整工具轮次和可追溯原文摘录 | [实现](11-implementation.md) |
| 12 | PG 知识接入与增量索引 | 独立 PostgreSQL + pgvector 主线已实现；迁移/事务/并发/检索/重启分项记录 | [实现](12-implementation.md) |
| 13 | 检索、混合召回与重排 | 已实现，专项/真实 PG/22 题/页面证据；非 BM25、无 ANN 生产主张 | [实现](13-implementation.md) |
| 14 | 引用、拒答与确认事实 | 工程已实现并分层验证；原始真实 judge 门槛未过，已知注入守卫不等于独立留出通过 | [实现](14-implementation.md) |
| 15 | MCP 工具契约与适配 | 已实现；47专项+194相关回归、真实SSE/PG/模型与逐状态截图分层验收，固定演示身份 | [实现与边界](15-implementation.md) |
| 16 | Skill 与受控业务策略 | 已实现，97项专项/受影响回归、真实PG/MCP/模型、版本回滚及逐状态截图分层验收；固定课堂身份，无真实写入 | [任务](16-skills-business-policies-and-controlled-tools.md) / [证据与边界](16-implementation.md) |
| 17 | 身份、权限与租户隔离 | **进行中**：正式多 Agent 支持私有报告和取消，已记录真实混合检索及引用回答的成功与失败。旧历史已支持显式只读归档，真实 PG 并发、回滚和重启有证据；独立浏览器验证归档隔离。部分事实记忆和 Skill 撤权验收待补 | [任务包](17-tenant-authorization-and-tool-policy.md) / [实现与边界](17-implementation.md) / [旧历史归档](17-legacy-history-archive.md) |
| 18 | 注入防护与运行隔离 | **进行中**。研究回答使用固定证据字段，本地回源有流式字节上限，工具事件复核后发布。已实测一例恶意来源。文件与网络隔离及完整攻击评估待实施 | [任务包](18-prompt-injection-and-runtime-isolation.md) · [实现记录](18-implementation.md) |
| 19 | 人工审批与业务写入 | **已验收**。真实模型和 MCP 生成草稿，浏览器双人审批，PostgreSQL 写入及回执重放已核对 | [课程](19-human-approval-and-ticket-write.md) · [真实链路截图](../images/lesson19-live-2026-11-13/README.md) |
| 20 | 执行事件与断线恢复 | **已验收**。正式多 Agent 支持 SSE 自动重连、重启后恢复列表和发布超时后的终态补记 | [课程与工程任务](20-execution-events-and-reconnection.md) |
| 21 | 日志、指标与追踪 | **已验收**。已验证真实模型用量、JMX 指标快照与 MCP 到 Worker 的 W3C 父子追踪。已验证 Worker 不可用后的工具失败和本地清理。本地 Collector 已接收三段知识链路 span | [学习任务](21-agent-observability.md) |
| 22 | Agent 评估与持续改进 | **进行中**。30 个固定案例和离线评分器已实现，真实冒烟、证据汇总和报告面板已接通。已实测空召回拒答和模型等待超时。已跑一组真实提示词配对。已实测两道拒答保留题，页面区分实测与缺证据。5 道知识引用题已实测，4 道通过。权限组 5 题、2 道草稿待审批题已有真实证据。空库冗余向量请求已修正，25 项检索测试通过，新 Worker 已有真实 HTTP 无降级拒答证据；保留旧模型与降级失败。全量案例与重复对照待完成 | [课程](22-agent-evaluation.md) |
| 23 | 预算、路由与降级 | **进行中**。可选开关接入正式多 Agent/Research，真实 HTTP 拒答闭环结算 1869 token；有限主备通过夹具验收。已补运行创建日归集的租户共享周期预算，29项定向回归通过；新周期机制真实HTTP双层结算2114已验证；其他入口与持久审计待补齐 | [课程与边界](23-budget-routing-and-fallback.md) · [调用边界](23-usage-integration.md) |
| 24 | 可复现部署与交付 | 进行中：低权限容器、真实模型、有序恢复和PG逻辑备份恢复已验证，12表/1024维向量/报告预算匹配；文件卷与PG成对恢复及新写入已验证；兼容小版本A/B回退及数据读写已验证；本地CA HTTPS、Secure Cookie、SSE与可信重启已实测；云端CI通过814项Java/真实PG、115项前端、136项交付工具测试；产物核验见持续集成记录。公网证书续期和完整业务待补齐 | [任务](24-reproducible-deployment.md) · [备份恢复证据](../images/lesson24-recovery-2026-11-23/README.md) · [文件卷恢复](../images/lesson24-paired-recovery-2026-11-23/README.md) · [应用回退](../images/lesson24-release-2026-11-24/README.md) · [HTTPS](../images/lesson24-tls-2026-11-24/README.md) · [CI](24-continuous-integration.md) |
| 25 | 容量、性能与背压 | 已实现有界负载、双层拒绝指标和单实例租户准入；真实模型小负载、双租户、PG结算、页面和恢复后新任务有证据。拒绝遗留账户已用受守卫事务修复，15项真实PG回归及修复版连续5次HTTP拒绝复验通过，账户/归属无持久残留；旧失败现场保留。本地队列1→4→1单参数对照已完成，不外推生产吞吐/P95或分布式公平配额；完整容量基线仍未声明 | [课程](25-capacity-and-backpressure.md) · [分层证据](../images/lesson25-capacity-2026-11-25/README.md) · [补偿边界](25-rejected-run-budget-cleanup.md) |
| 26 | 故障演练与恢复 | **进行中**：终态快照工具已实现；正式Worker独立进程与相关回归43项通过。真实HTTPembedding知识页面完成停机→明确错误→原资料恢复→新写入→英文刷新，PG哈希/修订/1024维向量独立核对通过。预算独立进程、PG在途事务和真实HTTP模型流故障分别通过17/21/45项相关回归；主JVM重启终态与双租户页面保持；在途JVM死亡后真实lease到期只补1条interrupted且不退款/重发，17项相关回归通过。旧失败保留；真实供应商故障及综合矩阵仍待补，不把单项恢复外推为整课通过 | [任务](26-failure-drills-and-recovery.md) · [实现](26-implementation.md) · [真实恢复](../images/lesson26-live-2026-11-29/README.md) |
| 27 | 完整业务链验收 | 进行中：固定8fb版甲乙真实引用→独立审批→各1工单/同回执、来源及账本独立PG核对通过，旧失败/UNKNOWN保留。甲回答含未证实已核验表述待改进；已补乙审批负例及原会话撤销；甲网络失败、拒绝后执行和控制/容量/故障仍待补。两版8题真实组件评估保留未过质量门，不当作PG整链通过 | [矩阵](27-acceptance-matrix.md) · [双租户实测](../images/lesson27-diagnostics-live-2026-12-02/README.md) · [任务](27-enterprise-acceptance.md) · [v5实测](../images/lesson27-v5-live-2026-12-01/README.md) · [安全诊断](27-safe-skill-diagnostics.md) |
| 28 | 面试复盘与独立设计 | 完整学习材料及10张源码证据卡已交付；用户独立设计、编码和表达尚未评估，不代表全部工程结项 | [课程](28-interview-and-independent-design.md) · [证据卡](28-interview-evidence-cards.md) |

## 下一批

第十六课已交付。第十七课已补正式事实记忆页面和两类业务的撤权竞争测试，见[记忆与撤权导读](17-memory-and-skill-revocation.md)。Skill v3 已通过真实引用隔离、越权请求的只读边界和独立浏览器并发查询，带计时的单次复跑曾超时。[真实 Skill 验收与诊断](17-skill-live-diagnostics.md)

在途撤权已用真实 Skill 链路验证，历史记录会及时关闭为固定失败终态。正式链路已验证提交前 PostgreSQL 断连拒绝、恢复原会话及另一次新请求完成，保留恢复后首次模型超时的记录。第十课已补真实Temporal服务/Worker及恢复，UI兼容已有固定新版镜像和正常Chrome证据，固定旧历史/顺序版本演进与提交后自有Worker中断恢复已补验，多版本混合领取仍未覆盖。[撤权后的运行收尾](17-rejected-run-terminal.md) · [断连与恢复](17-pg-connection-recovery.md)

每课的实现记录保存实际测试数量、命令、失败/跳过、模型及数据版本、截图和边界。最新总回归以当批验收记录为准，不能把历史测试数量相加为当前全部通过，也不能将一次模型成功外推为普遍质量保证。
