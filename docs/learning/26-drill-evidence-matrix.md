# 第26课故障矩阵：按证据边界验收

本表记录当前实现与实测，不是全通过报告。不同提交、夹具与历史演示不能相加为同一次综合演练；每项仍需按固定源码、环境和注入点判断。个人学习状态不自动变化。

| 故障/不变量 | 本课当前证据 | 层次与边界 | 继续工作 |
| --- | --- | --- | --- |
| Worker停机明确失败，恢复可读旧数据/写新数据 | FormalWorkerRecoveryPgTest；相关43项回归；[真实页面与PG](../images/lesson26-live-2026-11-29/README.md) | 独立JVM用例使用demo embedding；真实页面使用固定0f25ac2、正式Worker/真实HTTP embedding/PG，二者分别记录 | 主服务-MCP完整模型运行中故障仍需单列，不将直接知识库页面替代 |
| 应用进程死亡不退款 | TokenBudgetProcessRecoveryPgTest；[预算说明](26-budget-process-recovery.md)，相关17项通过 | PG提交后强制结束自有producer，新JVM验证DISPATCHED/UNKNOWN预留保留；无供应商请求 | commit返回前不确定窗口、UNKNOWN运维reconcile未实现 |
| PG在途连接中断无部分提交且能重连 | SecurityDatabaseConnectionRecoveryPgTest；[事务恢复](26-pg-transaction-recovery.md)，相关21项通过 | 精确自有会话被终止，生产池/账本真实SQL失败503不重放，独立PG核对回滚，同对象新连接成功 | 不是PG服务器停机/主备切换，不代替完整HTTP页面 |
| 模型挂起/断流/取消后恢复 | ModelTransportRecoveryPgTest；[实际HTTP流与PG账本](26-model-transport-recovery.md)，相关45项通过 | 生产Research链路连接受控真实HTTP/SSE，挂起/取消/截断后UNKNOWN不退款、同对象新请求成功；无供应商请求 | 真实供应商等待故障、完整MCP权限链与页面仍单列 |
| 双人审批与重复业务写入 | [第19课工程与真实页面](19-human-approval-and-ticket-write.md)；TicketApprovalWorkflowPgTest等 | 可复用历史实现与证据，不能改写其提交版本或声称本课重新演练过 | 按本课固定版本补组合回归/故障演练，核对版本、指纹、授权、唯一工单与回执 |
| 主应用重启保留旧终态 | [终态快照与双租户页面](../images/lesson26-main-2026-11-29/README.md) | 固定0f25ac2，实际主JVM停止/启动；原会话run/终态/结果摘要/序号保持，独立A/B页面与英文刷新通过 | 不是在途工作流续跑；新业务请求与供应商在途状态另验 |
| 在途主JVM死亡后收尾与账本保持 | [在途故障组合](26-inflight-process-recovery.md)，相关17项通过 | 正式service/Planner/streamer/journal/recovery连接本地HTTP+PG；自有JVM死亡，真实lease到期补1条interrupted，预留80保留、HTTP数仍1 | 不是完整Spring Boot页面、付费供应商或自动续跑 |
| SSE断线恢复与单一终态 | [第20课](20-execution-events-and-reconnection.md)；DurableRunStorePgTest/ScopedMultiAgentServicePgTest等 | 历史持久事件/重连能力，不等同于本课综合新版本验收 | 同次演练记录cursor、补发、重启后旧终态与新请求，不把关闭SSE当取消 |
| 在途撤权停止结果发布 | [第17课撤权后的运行收尾](17-rejected-run-terminal.md)及[事实记忆与Skill撤权](17-memory-and-skill-revocation.md) | 历史正式链路记录工具执行中退出及发布/保存拒绝，不能自动迁移为本课新版本通过 | 按固定业务样例组合权限、工具执行与终态，保留失败和不确定状态 |

## 每次演练保存什么

1. 源码提交、构建摘要、schema/模型/embedding版本和数据范围；只输出脱敏标识和合成内容，不输出凭据。
2. 注入前基线、精确被控制的测试资源、注入时点，以及预期状态/副作用。只能停止本次拥有且已核对身份的进程或会话。
3. 实际错误与终态、独立PG数值/哈希/行数，以及调用/清理仍不确定的部分。终态不等于供应商停止。
4. 恢复动作、旧数据读回、后续新请求成功及逐状态截图；失败后保留现场，不用空库重建、扩大预算或排除失败用例消除问题。
5. 测试、真实依赖、供应商请求、页面各自结论及未覆盖项。目录中有证据文件不等于它支持所有业务主张。

当前本课仍进行中。[第27课完整任务](27-enterprise-acceptance.md)已发布，但业务闭环和架构交付仍须实际实现/验收；第10课Temporal及其他早期缺口也继续保留，不能因课程编号推进而视为完成。
