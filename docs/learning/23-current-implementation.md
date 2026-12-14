# 第23课：当前实现与学习顺序

最新全量证据：固定提交6940f08的[完整CI记录](../verification/enterprise-ci-6940f08-2026-12-14.md)已核实：Java1104项零失败/错误/跳过，含新增并发2项；Python33、交付工具163、前端133及生产构建通过。它覆盖此时已提交的预算链，不覆盖当前新增MCP评估适配，也不替代供应商账单、独立业务质量或完整28课验收。下文旧失败及429记录保留其原结果。

本课仍在实现与验收中。正式知识Worker已接入逐次模型预算，知识Agent把可信父run与原截止交给Worker；不要再将它概括为“Worker尚未记账”。模型计费能力、业务质量和个人掌握状态分别判断。

先理解四个问题：谁有权调用、这次调用属于哪个执行、还能消耗多少额度、什么时候必须停止。内部一次性票据恢复actor/run/deadline；浏览器JSON、会话号和trace不能选择预算账户。独立知识回答由Worker创建服务端执行，Agent调用则复用已核实的父run。

每次生成及逐条judge都独立预留；已返回完整usage，即使以后撤权或业务格式错误也应结算。没有可信usage则保留UNKNOWN，不能按零退款。权限短事务只覆盖网络启动或结果准入，不持锁等待模型；原期限覆盖初始化、检索、模型与发布，门控等待也不能重新计时。

| 当前工程单元 | 已验证范围 | 明细 |
| --- | --- | --- |
| Worker预算与Servlet | 54项组合，真实PG与受控模型HTTP；父/独立执行、逐次结算、额度拒绝、撤权、demo及短期限发布 | [Servlet记录](../verification/lesson23-worker-answer-servlet.md) |
| 独立发布scope | 42项组合，私有request scope恢复服务端执行；较短期限不可延长，无context demo亦受期限限制 | [发布记录](../verification/lesson23-independent-worker-publication.md) |
| 知识Agent父执行 | 10项组合，当前Provider显式传父run、30秒原期限、取消及追加权限 | [父run记录](../verification/lesson23-knowledge-parent-budget.md) |
| 绑定/签票拒绝审计 | 48项组合，预期拒绝提交审计而不签发票据；不吞基础设施异常 | [审计补验](../verification/lesson23/2026-12-11-execution-issuance-audit.md) |
| 隔离主服务、Worker.main及TLS页面 | 正常结算、引用/历史/语言操作和额度拒绝，真实PG与本地HTTPS固定模型分层核验 | [正常页面](../verification/lesson23/2026-12-12-worker-ui-normal.md)、[额度拒绝](../verification/lesson23/2026-12-12-worker-ui-quota.md) |
| 租户日调用额度并发 | 25项组合含新2场景：同租户不同run争抢periodCalls=1/2，在途预留及最终HTTP/PG计数一致；B租户在A结算后顺序验证隔离 | [并发记录](../verification/lesson23-worker-period-concurrency-2026-12-14.md)、[实际数值](../verification/lesson23-worker-period-concurrency-2026-12-14.json) |
| Worker真实供应商单例 | 一次ANSWERED，2次调用均SETTLED，应用观察usage合计812 tokens、reserved0，无业务重试或fallback | [单例记录](../verification/lesson23-worker-real-supplier-2026-12-14.md)、[PG结算](../verification/lesson23-worker-real-supplier-2026-12-14.json) |
| HTTP预算及可信票据基础 | usage严格校验、期限门控、拒绝后恢复不可重放；历史基础证据分别记录 | [HTTP预算](../verification/lesson23-http-answer-budget.md)、[可信执行](23-trusted-worker-execution.md) |

这些组合包含继承重复回归，不应相加为独立业务场景数，也不是完整企业部署验收。此次Worker新接线已有上表正常真实供应商单例；历史发送边界证据仍保留在[原记录](23-usage-integration.md)，两者范围分别判断。

隔离主服务环境与TLS业务页面已有正常和额度拒绝验收：正常3账户各2次调用/10 tokens；拒绝2账户各1次调用/5 tokens，judge没有增加，旧账户不变。usage=5是固定模型夹具，须与另一次真实供应商单例的812 tokens分开。真实供应商单例不是独立账单审计，qwen-plus是动态别名，也不证明完整业务质量。上述结果均不代表线上部署已更新。

下一步仍需独立供应商账单对账、embedding/reranker成本及执行上下文生命周期容量验收。新并发专项只验证同租户的两个受控交错；另一租户是在原租户结算后顺序运行，未验证两租户同时在途，也未压力验证periodTokens=1000。个人课程进度和笔记不因代码提交自动改变，本课继续in-progress。

全量回归边界：原1ba版本CI实际1102项中1失败、3错误，涉及旧Provider mock、Servlet测试配置污染和严格期限断言。对应测试契约已分别在dcc792c的[18项专项](../verification/lesson23-provider-ci-contract-2026-12-12.md)与5fa1c25的[27项专项](../verification/lesson23-ci-profile-deadline-2026-12-12.md)中修复验证，不能据此把原全量改写为通过。56c0ce1的[CI运行49131479818](https://github.com/ZxlDragonDoctor/zxl-Ai-agent/actions/runs/49131479818)原attempt及失败作业重跑，Java均在Maven Central下载parent POM时遇HTTP429，尚未进入测试；两次前端作业均success。该记录不提供全量Java绿的证据，后续完整结果仍需单独核查。
