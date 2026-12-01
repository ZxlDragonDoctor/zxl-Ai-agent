# 第27课：固定诊断版的双租户真实闭环

2026-12-02，后端固定 `8fb95a7`，前端固定 `45a6f6a`。本批只证明下述两条真实样本的引用、审批和持久化路径，不代表第27课九行矩阵全部通过。

## 先解释这次验证的意义

Agent 生成“成功”终态和草稿，不等于业务已经执行。知识来源要沿 chunk → active revision → tenant → 原文独立核对；草稿要绑定保存的运行、输出版本和业务参数；真正写入必须发生在另一位审批员批准并执行之后。最后重放回执时，数据库仍应只有一张工单。

## 固定产物与数据延续

- 干净独立归档打包的 JAR SHA256：`d7cfcc0c29c6d387e47f3bfe00fb7e435c43ee34a003d810128ca5a78777a219`。本地 main/worker/MCP 三角色均使用该产物；前端为此前保留的干净 45a6f6a 构建。
- 升级前核对三个自有 PID、启动类、旧 JAR 路径和摘要；确认甲乙会话无活跃运行后，只停止该三角色，保留旧 runtime/log，再启动新版本。未停止其他课或线上服务。
- 继续使用本地 `lesson27_acceptance` PG 与既有会话目录，schema validate；真实 HTTP embedding 资料保留，两租户同文档 ID、不同原文/修订、1024 维。**本版没有重新导入资料**，这是独立只读延续核对。
- 与前一批相同：thinking=false、v5 显式选择、总预算 30000ms、默认版本仍 v4。甲乙各仅发起一次新请求；不能把本次成功归因于某一个参数，更不能反推旧甲失败的根因。
- 本地干净后端回归 69 项通过，0 失败/错误/跳过（Skill、Research 分类及 MCP 契约/传输/状态/控制器），日志 `target/online-578-backend-tests.log`。此前 52 项含真实 PG 撤权的证据另见安全诊断说明，不相加为当前总数。

输入均为同一合成问题：SSO 登录报错 SSO-401、账号锁定、重登仍无法进入，请按知识库给简短建议及待审批草稿。个人学习状态和笔记未改动。

## 真实模型与独立 PG

| 项目 | 甲 | 乙 |
| --- | --- | --- |
| run | `0ced2dd6-5787-47ac-9605-9f71bd57b65c` | `f3583efe-c65c-4ce4-bcd1-27d66ac5679c` |
| 终态 | SUCCEEDED / OK / v5 | SUCCEEDED / OK / v5 |
| 草稿 | ticket-draft-v2，created=false、requiresApproval=true | 同左 |
| 可信响应用量 | 2 calls SETTLED，1001 token，reserved=0 | 2 calls SETTLED，962 token，reserved=0 |
| 最终工单 | `T-48394c31-fe5a-4389-9a8e-f3a51c922e7f` | `T-e628082a-87ef-418a-a159-e00550808954` |
| 重放 | 同回执，仍 1 单 | 同回执，仍 1 单 |

[独立 PG 记录](independent-pg-observation.json)来自 REPEATABLE READ READ ONLY 查询。保存结果与 PG 比对确认：每条工具 hit 的 chunk/revision 属于各自当前有效资料，hit 文本存在于各自原文，最终引用包含对应 chunk；没有使用另一租户修订。保存运行的 schema/created/requiresApproval/run 绑定成立，title/problem 的 Java UTF16 长度前缀摘要等于实际审批参数摘要；参数相同跨租户可有相同摘要，权限隔离仍依赖 tenant 和 actor，而不是摘要本身。

每个 operation 的工单数为 1，提出者与审批员为不同主体。旧资料与此前所有预算账户逐项不变，包括旧 UNKNOWN 预留；没有退款、清库或覆盖旧失败。usage 是本次响应的可信使用量，不是独立供应商账单。

## 按按钮截图验收

| 操作 | 预期与实际 | 甲截图 | 乙截图 |
| --- | --- | --- | --- |
| 员工选择 v5 发送问题，展开思考与执行 | 真实知识工具事件、引用、待审批草稿 | [生成结果](04-a-v5-diagnostic-result.png) | [生成结果](04-b-v5-diagnostic-result.png) |
| 读回保存草稿 | 无工单写入，草稿可提交 | [保存草稿](05-a-stored-real-draft.png) | [保存草稿](05-b-stored-real-draft.png) |
| 点击提交草稿审批 | PENDING，无工单 | [待审批](06-a-proposal-pending.png) | [待审批](06-b-proposal-pending.png) |
| 外租户审批员查看 | HTTP404 APPROVAL_NOT_FOUND | [乙不能查看甲](07-b-cannot-inspect-a-proposal.png) | [甲不能查看乙](07-a-cannot-inspect-b-proposal.png) |
| 同租户另一审批员查看 | 原草稿可审阅 | [独立审阅](08-a-independent-review.png) | [独立审阅](08-b-independent-review.png) |
| 点击批准草稿 | APPROVED，尚无工单 | [已批准未写入](09-a-approved-before-write.png) | [已批准未写入](09-b-approved-before-write.png) |
| 点击创建工单 | 得到一张真实 PG 工单 | [创建](10-a-ticket-created.png) | [创建](10-b-ticket-created.png) |
| 点击核对执行回执 | 同一回执，仍只有一张工单 | [重放](11-a-receipt-replayed.png) | [重放](11-b-receipt-replayed.png) |

乙脚本连续记录草稿/PENDING/APPROVED/执行/重放计数 0/0/0/1/1。甲首次脚本已核对草稿0、PENDING0，但错误把随后本租户审批员映射为乙，后台正确404；这是脚本错误，未批准或建单。修正后继续原 PENDING 提案，重新核对 PENDING0/APPROVED0/执行1/重放1，没有重复模型请求。甲两段事实分开保留，未伪写成一次无中断操作。见[甲记录](approval-a-observation.json)与[乙记录](approval-b-observation.json)。

## 内容质量与未覆盖项

目视甲的实际回答发现一个需要改进的表述：建议里的“工单草稿”写了“已人工核验身份”，而用户只描述账号锁定，原文仅要求先核验，并未证明核验已完成。来源关联通过不能消除这个语义问题。实际审批工单只保存 title/problem（原问题），未把这句建议写成已核验字段；也没有自动解锁账号。保留原回答和截图，不以修改证据消除问题，后续需补完成性声明约束和对应质量用例。本批未运行独立 judge，不宣称语义质量全通过。

旧版本甲超时、UNKNOWN，以及45a6甲通用业务失败仍保留；新版本成功不能追溯解释这些失败。当前版拒答/注入、审批篡改和真正原 session 撤销、在途取消/SSE/重启、容量及组合故障仍须按[九行矩阵](../../learning/27-acceptance-matrix.md)逐项补齐。

## 图谱与课程阅读验收

本批双语图谱内容更新后，37 项图谱测试及生产构建通过；已有大分块提示仍保留。实际操作：[中文3D阅读](12-learning-zh-3d.png) → [2D课程/阶段筛选](13-learning-filtered.png) → [先修关系与2跳](14-learning-relations.png) → [恢复关系并切英文](15-learning-en-2d.png)，[操作记录](graph-observation.json)。图谱同时列出成功链路与未证实核验表述、剩余矩阵，不自动标记个人已掌握。截图来自本地工作区预览，只证明图谱内容，非其他未提交前端修改的整体验收或线上更新。
