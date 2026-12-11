# 第23课：当前实现与学习顺序

本课仍在实现与验收中。正式知识Worker已接入逐次模型预算，知识Agent把可信父run与原截止交给Worker；不要再将它概括为“Worker尚未记账”。模型计费能力、业务质量和个人掌握状态分别判断。

先理解四个问题：谁有权调用、这次调用属于哪个执行、还能消耗多少额度、什么时候必须停止。内部一次性票据恢复actor/run/deadline；浏览器JSON、会话号和trace不能选择预算账户。独立知识回答由Worker创建服务端执行，Agent调用则复用已核实的父run。

每次生成及逐条judge都独立预留；已返回完整usage，即使以后撤权或业务格式错误也应结算。没有可信usage则保留UNKNOWN，不能按零退款。权限短事务只覆盖网络启动或结果准入，不持锁等待模型；原期限覆盖初始化、检索、模型与发布，门控等待也不能重新计时。

| 当前工程单元 | 已验证范围 | 明细 |
| --- | --- | --- |
| Worker预算与Servlet | 54项组合，真实PG与受控模型HTTP；父/独立执行、逐次结算、额度拒绝、撤权、demo及短期限发布 | [Servlet记录](../verification/lesson23-worker-answer-servlet.md) |
| 独立发布scope | 42项组合，私有request scope恢复服务端执行；较短期限不可延长，无context demo亦受期限限制 | [发布记录](../verification/lesson23-independent-worker-publication.md) |
| 知识Agent父执行 | 10项组合，当前Provider显式传父run、30秒原期限、取消及追加权限 | [父run记录](../verification/lesson23-knowledge-parent-budget.md) |
| 绑定/签票拒绝审计 | 48项组合，预期拒绝提交审计而不签发票据；不吞基础设施异常 | [审计补验](../verification/lesson23/2026-12-11-execution-issuance-audit.md) |
| HTTP预算及可信票据基础 | usage严格校验、期限门控、拒绝后恢复不可重放；历史基础证据分别记录 | [HTTP预算](../verification/lesson23-http-answer-budget.md)、[可信执行](23-trusted-worker-execution.md) |

这些组合包含继承重复回归，不应相加为独立业务场景数，也不是完整企业部署验收。历史真实供应商证据仍保留在[原发送边界记录](23-usage-integration.md)，不自动覆盖此次Worker新接线。

下一步需验证正式主服务环境、TLS业务页面连续操作及截图、新预算链真实供应商调用、并发租户日额度与独立账单审计。Embedding/reranker成本及上下文生命周期容量仍是公开待补边界。个人课程进度和笔记不因代码提交自动改变。
