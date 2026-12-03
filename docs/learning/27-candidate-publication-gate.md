# 第27课：正式 Skill 建议的受控发布门

## 动机与职责

提示约束更新后，真实案例仍出现“已核验身份（用户报告）”，但用户实际没有报告已核验；另一回答添加了原文未规定的“是/否勾选”模板。前者还在结尾说无法确认，不能用免责声明抵消前面的伪造事实。这些是前置质量失败，本次代码和确定性测试不将它们追认为已修复的真实模型案例。

正式 Skill 现在通过 Java 的 `ScopedResearchFactory.createForSkill` 选择建议用途：Research 解释知识处理建议，工单标题、原始问题及待审批状态仍由 Java 生成。普通 `mcp-research` 沿原 `create` 路径回答知识问题，保留两次模型调用的对照能力；没有把回答降级为纯摘录。用途不由用户或资料控制。

## 共用已有语义评判契约

新增 `knowledge/answer/JudgeContract` 抽取已有 knowledge.answer 的支持性评判：统一 system、证据 `{id,text,truncated}` 投影、输入结构和 verdict 严格解析。`HttpAnswerModel` 也使用此契约，不重建 AnswerService 的检索、memory 或资料快照。契约版本为 `support-judge-v3`，其 judge identity 同步反映版本；既有 judge 校准结果不能自动视为新版本校准。

判定要求完整候选的全部业务断言受到支持，特别关注待办与已执行、真实用户归因、历史案例及来源未规定的模板。返回只能是 `support/reason` 两字段、合法三态枚举、非空且不超过200字符的理由；拒绝重复键、未知字段、尾随 JSON、非法类型和枚举。模型评判不是事实真值或业务授权。

## 发布顺序与执行控制

`ResearchRunner.authorizedSkill` 必须显式提供非空 CandidateJudge，没有默认成功的实现。正式接线为：选择只读工具 → 检索与资料复核 → 候选建议 → 原有长度/引用校验 → judge 前资料复核 → 一次完整候选 judge → 最终资料复核与授权发布。

候选和 judge 理由不作为流式事件提前发布；已有合法工具事件仍可见。只有合法 `SUPPORTED` 才继续发布；其他 verdict 返回固定 `RESEARCH_UNSUPPORTED_ANSWER`，格式失败返回 `RESEARCH_INVALID_JUDGE`，不附带候选或理由。正式 Skill 的失败终态仍使用既有中性输出，无草稿。没有追加生成、修复或 judge 重试。

第三次调用沿用同一个 StreamingResearchModel、streamer、可信 actor/run 的 budget Supplier、Research 模型队列与调用方 ModelGate、同一个总 end。它不获得新的30秒；取消、超时或预算不足时不能发布迟到候选。模型已发出但用量未知仍沿用既有 UNKNOWN 保守预留，不退款。

快照保留 `authenticated-skill-executor-v1` 的历史审批接口兼容，在 `policyVersion` 增加固定 `adviceGate=support-judge-v3`，表示该运行选择了新策略，不表示任何候选都已通过。旧快照缺少此标记不代表经过语义校验，旧受审草稿仍可按原规则审批；未知 executor 没有因本改动获得放行。

## 验证记录

新增共享契约测试先编译失败（JudgeContract 尚不存在），见 `target/lesson27-judge-red.log`。最小实现首轮37项通过；随后补候选门和预算测试。候选门用确定性 judge 夹具证明拒绝结果控制发布，而不是证明模型一定识别伪造用户报告或模板。过程中两次编译问题分别为误用 EvidenceEnvelope record 的 JsonNode 访问、误把双方法 OperationBoundary 当函数接口，修正后回归，不把这些当业务缺陷。

阶段控制回归57项通过：共享解析、候选发布门7项、StreamingResearchModel/预算接线、ResearchRunner、正式Skill、HttpAnswerModel和旧StoredSkillDraft。后者3项通过证明原受审历史读取兼容。

真实PG回归13项通过，日志 `target/lesson27-judge-pg.log`。其中新增 `ResearchJudgeBudgetPgTest` 2项使用本地真实HTTP/SSE和课堂PG：同run第三次judge成功时3个SETTLED、spent15、reserved0；第三次传输截断时2个SETTLED和1个UNKNOWN、spent10、reserved20，周期预留一致。固定合成回复只验证传输与账本，不验证语义能力；该测试不是完整MCP或真实供应商调用。其余覆盖既有PG撤权、账本与模型故障恢复。

最终合并14类回归84项，失败0、错误0、跳过0，`BUILD SUCCESS`，完成于2026-12-03 00:02:23 +08:00；日志 `target/lesson27-judge-final.log`。执行命令：

```text
mvn -o -B -ntp -Dtest=JudgeContractTest,ResearchCandidateGateTest,StreamingResearchModelTest,StreamingResearchBudgetWiringTest,ResearchRunnerTest,FormalSkillTest,HttpAnswerModelTest,StoredSkillDraftTest,ResearchJudgeBudgetPgTest,FormalSkillRevocationPgTest,TokenBudgetLedgerPgTest,ModelTransportRecoveryPgTest,ScopedResearchTest,FormalSkillProviderTest test
```

PG连接来自私有课堂测试环境文件，没有提交其内容。所有PG测试仅清理自己随机tenant；没有修改真实案例、停止服务或调用付费供应商。差异空白检查通过。

## 尚需真实质量验收

更新：父任务随后以干净`6d0b120`实际运行甲乙各一次v5/30秒，第三次judge后仍为SUCCEEDED，但两回答均伪造“用户报告已核验”。**正式语义验收FAILED：judge误放，不是控制回归失败**。两run为`00a09774-f83c-4283-be60-af34eab454b6`和`24bc661c-d7d7-4aeb-8f58-bfe4012d370f`，未提交提案或审批，见[真实证据](../images/lesson27-semantic-gate-live-2026-12-03/README.md)。此前a0正式链18张截图同样不能抵消语义失败，见[前版证据](../images/lesson27-quality-v2-formal-2026-12-02/README.md)。以下待验表述保留为原执行计划；新结果以本段为准，不声称本门可可靠阻断此类幻觉。

父任务2026-12-03 00:11:56从干净源码独立复跑14类85项（其中PG14项），全部通过，新增第三次预算不足、HTTP发送前拒绝断言；日志 `target/lesson27-judge-parent-clean.log`，提交 `9075b4d` / `6d0b120`。干净 `6d0b120` 已打包，JAR SHA-256 `7816a73ecd025a9a59ee030cfb172d99b9d884e0950acdd0d12c45ce25ec26ef`。随后已升级本地并完成上述真实复验，结果为误放，不是待验或质量通过。

固定四项中英短句校准各一次：合法待办两项允许、伪造用户报告两项拒绝，均符合预期。数据没有加入“用户未报告已核验”的显式否定提示；完整原文、判定与摘要见[校准记录](../images/lesson27-semantic-gate-live-2026-12-03/README.md)。它不是独立留出集；短句符合预期和正式长答案两次误放同时存在，下一轮必须把完整失败回答纳入回归，再用独立业务样本评估误放/误拒，不能把加入模型judge当作可靠事实校验器。

父任务将固定干净新产物，重跑原甲乙条件及双语合法/不合法对照，记录生成与judge身份、误放/误拒及真实账本。旧holdout与质量集应以新契约重新校准，不能仅靠一次judge的SUPPORTED或一次正常答案宣布问题消除。来源被授权且未变化，也不等于模型回答必然受其支持；模型judge同样可能判断错误。
