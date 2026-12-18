# 第十七课：排队之后撤权，为什么还要重新检查

工作队列等待的是执行线程，模型队列等待的是模型并发许可。入队时有权限，不能保证拿到线程或许可时仍有权限。本项目在实际出队和模型许可等待循环中重新查询当前权威权限。

## 两个真实 PG 实验

两个测试均使用真实 `ActorBoundary`、`AuthorizationService` 和 PostgreSQL 16.16；另一个数据库连接提交成员撤权，不用自定义授权替身。模型出口使用本机 HTTP 接收器和实际 `DashScopeAgentStreamer`，没有调用付费供应商。

| 实验 | 怎样证明确实排队 | 撤权后结果 | 恢复正向对照 |
| --- | --- | --- | --- |
| `QueuedWorkerRevocationPgTest` | 唯一工作线程被闩锁占用，真实 `queuedWorkers=1`；撤权提交后仍为 1 | 释放线程后实际出队检查拒绝；Task 保持 PENDING，supplier/HTTP/delta 均 0，PG 拒绝审计存在 | 新任务实际 HTTP 1 次，最终队列 0，执行器终止 |
| `QueuedModelRevocationPgTest` | 唯一模型许可被占用；相同运行至少两次允许的 DEQUEUE 审计，证明经历过实际许可获取超时 | 许可仍被占用时，后续 PG 检查拒绝；supplier/HTTP/delta 均 0，无私有公开事件，模型调用计数 0 | 释放许可、恢复权限后新任务实际 HTTP 1 次，最终许可占用 0 |

这证明“撤权事务提交后，下一个受保护动作被阻止”，不能撤回此前已经发往外部服务的字节，也不代表完整业务页面的撤权展示已经验收。

## 固定版本与测试

干净 `c74504cb9ba829bed2888cc9d19b231f0ca205ad` 仅覆盖两个新测试及 `ScopedTaskStartTest` 的初始化顺序修正。2026-12-18 08:28:09 +08:00，五类 **16 项通过，零失败、错误、跳过**：两个队列实验各 1、ScopedTaskStart 2、DashScopeAuthorization 8、FormalSkillRevocationPg 4。其中 6 项使用真实 PG，HTTP 接收器是确定性实验组件；不把它称为真实供应商或整课通过。

旧 ScopedTaskStart 测试曾在 Mockito 冷启动耗尽五秒业务截止后失败。本批将 fixture 初始化放在创建业务截止之前，保留原时钟、五秒时限和原断言；没有修改生产预算。失败日志仍保留。新增队列覆盖首次通过，未复现新的生产授权缺陷。

可复核的[结构化结果](evidence/17-two-queue-pg-2026-12-18.json)含源码摘要、测试组成和计数。本地日志为 `target/lesson17-queued-two-stage-final16-20261218.log`，实验只清理随机生成的测试主体及租户，不删除用户会话、个人掌握或笔记。

第十七课原案例 8 的两种实际排队组合已补齐。其余同版 HTTP/MCP/真实模型矩阵、同页切换身份后的迟到流页面验证继续推进，工程状态保持进行中。
