# 基础课 2 / 4 / 11 的实现与证据映射

2026-12-19 后续补验：[第四课文件与生命周期回归](04-file-and-lifecycle-regression.md)已补本表发现的确定性测试缺格，七类37项通过。下文保留审计时的发现与历史范围；不能把后续测试倒写成原批已执行。第十一课实际预算预览/长历史页面仍在核对。

本表是只读核对，不是本日重跑报告。依据原课程任务、当前源码/测试方法和明确记载的历史验收；没有调用模型、PG 或浏览器，没有改个人掌握状态。不同日期、版本的证据分别使用，不能拼成一次“当前全部通过”。下文 Java 源码路径相对 `src/main/java/com/zxl/zxlaiagent/`，测试类位于对应 `src/test/java/com/zxl/zxlaiagent/` 包。“存在测试方法”表示可以复用的回归入口，只有引用的历史报告明确运行过才作为已执行证据。

## 第二课：真实 Java 工具调用

原范围见 [02-tool-calling](02-tool-calling.md)：时间工具、注册、定义到模型、真实回调、结果回填、页面状态及有效/无效时区；不要求重新研发 MCP 或多 Agent。

| 原要求 | 当前源码与可复用自动化 | 已有实际证据与边界 |
| --- | --- | --- |
| `@Tool` / `@ToolParam` 定义时间工具，校验时区 | `tools/CurrentTimeTool.java`、`tools/ToolRegistration.java`；`UnifiedToolContractTest.timeToolReturnsStructuredSuccessAndParameterErrors`、`everyLocalToolUsesTheSameReturnContract` | 第三课把原文本返回升级为 ToolResult，非第二课代码失效。方法直接调用测试不证明模型选择工具。 |
| 注册→模型定义→实际执行→结果回填 | `agent/ToolCallAgent.think/act`、`agent/stream/DashScopeAgentStreamer`、`ToolCallingManager.executeToolCalls`；`UnifiedToolContractTest.callbackSerializesAnObjectRatherThanAnEncodedJsonString` | 第二课记载 2026-10-16 上海时间真实调用；第三课随后记录工具调用、返回及下一轮解释，不能只凭模型自述调用。 |
| 失败回填，不能把失败当成功 | `AgentOutcomeTest.businessFailureIsReturnedToModelAndCanBeExplained`、`annotatedToolExceptionAbortsRatherThanBecomingPlainText`、`unknownToolFailsAtExecution` | [03-acceptance](03-acceptance.md) 2026-10-18：实际 Mars/Olympus 卡片 INVALID_ZONE、下一轮解释、整体 ANSWER_READY；工具失败与整个回答结束分开。 |
| 页面显示真实名字、参数、耗时、结果和最终回答 | `components/AgentExecutionFlow.vue`、`AgentOutcomeTest.streamExposesTheReasonAndRetainsCompletedToolsWhenModelFails` | 同一验收记录中的 [真实时间](../images/lesson3-time-query.jpg)、[无效时区](../images/lesson3-tool-error-recheck.jpg)、[模型失败](../images/lesson3-model-error.jpg)；首次连接重置后手动新尝试成功，失败未抹去。 |

固定历史自动化记录：[03-acceptance](03-acceptance.md) 明确五类48项通过，其中时间参数/序列化与 Agent 失败回填直接支持本课，不把48项全部称为第二课独立场景数。历史真实模型为 qwen-plus；截图记录当时的真实时间，不能当当前时间。

**判断：原工程闭环及必要有效/无效时区页面证据已有，主要缺少跨课映射，不需要重做整课。** 本次没有复验当前发布版调用，不能声称当前在线供应商可用；用户能否自行解释四个连接点属于个人学习验收，不由代码完成代替。

## 第四课：会话、恢复、类型与并发

原范围见 [04-conversations-and-memory](04-conversations-and-memory.md) 的六项任务及八行集中验收，不把后续“所有数据迁到PG”追加成第四课要求。当前普通会话正文仍由文件仓储保存，正式身份/归属由后续PG授权链保护，不能将第九课工作流数据库仓储误称为已经替换此文件仓储。

| 原要求 | 当前实现/测试入口 | 证据结论 |
| --- | --- | --- |
| Conversation / Run / Message / ToolCall DTO，创建时固定 Agent 类型；统一页面扩展 Provider | `conversation/model/`、`conversation/agent/ConversationAgentProvider.java`、`ConversationAgentRegistry`、`ConversationService`、`FormalConversationController` | [04-implementation](04-implementation.md) 的同页通用工具/恋爱助手图；后续正式控制器 `FormalConversationControllerTest` 校验身份字段不能进入创建体。这些后续测试不倒写为10月19日已测试。 |
| JSON文件、UUID路径、临时文件原子替换、不同读写错误明确失败 | `conversation/repository/FileConversationRepository` 的 create/find/save/write/delete，`LegacyConversationFiles` | 原实现记录明确构建通过，但文件损坏/不可写故障未实测。`LegacyConversationFilesTest.verifiesSameBytesAndNeverRewritesSource`、`rejectsWrongIdDigestAndStrictJson` 保护旧归档读取，不能替代普通 FileConversationRepository 写故障测试。 |
| 新 Agent 从历史恢复，当前用户消息不重复，工具请求/结果 ID 配对，保存当前 run 后释放执行权 | `AgentConversationService`、`ConversationMessageMapper`、`ConversationContextWindow`；`ConversationContextIntegrationTest.actualConversationServiceUsesProjectionAndCapturesOnlyCurrentRun`、`shortNewConversationRequestCreatesAndCapturesRunUsingOneProviderAgent` | 第十一课固定84项组合中该集成类4项实际通过；FakeAgent/仓储替身验证服务接线，不证明文件重启或真实模型记忆。 |
| 刷新、重启仍记住A昵称，B没有A昵称；工具历史恢复 | [04-implementation](04-implementation.md) 的真实操作表 | [刷新](../images/lesson4-memory-refresh.jpg)、[重启](../images/lesson4-memory-restart.jpg)、[B隔离](../images/lesson4-conversation-isolation.jpg)、[工具历史](../images/lesson4-tool-history.jpg)；记录昵称“星河”、原ID恢复和工具参数。它们是原版本页面证据，不是本日重新启动。 |
| 完整轮次窗口，超过窗口不删原历史 | `ContextAssemblerTest.keepsCompleteToolGroupWithSourcesAndDoesNotMutateHistory`、`incompleteToolGroupNeverEntersModelContext`、`oversizedToolResultDropsWholeRunRatherThanLeavingOrphanCalls`、`retainsNewestRunAndSummarizesOnlyOlderRun` | 十一课原窗口/预算测试可复用。证明模型输入投影与原历史分离；没有找到第四课“超过8轮实际页面”的独立记录，不能称该页面格已验。 |
| 同会话只允许一个执行，不同会话可同时执行，忙时不删，重复完成不重复保存 | `ConversationRunGuard`；`AgentConversationService.finish` 按 runId/状态去重；`ScopedConversationServiceTest.preparedRequestAbandonReleasesLeaseWithoutStartingAgent`、`deleteDenialReleasesLeaseAndNeverTouchesFile` | 部分租约释放/拒绝路径已有测试；未找到明确把同会话两个同时 chat、另会话并行成功、忙时删除及重复完成回调组合起来的原范围回归。不能用“有Guard代码”代替时序测试。 |
| 读写失败不能伪装成空会话/已保存成功 | `FileConversationRepository.find` 区分 missing/corrupt/read failure，write 失败抛 `CONVERSATION_WRITE_FAILED`；`AgentConversationService` 持久终态逻辑 | 当前源码有错误处理，但直接检索测试未找到这些普通文件错误码的明确断言。后续PG撤权和归档摘要错误是不同故障，不能填此格。 |

后续真实证据还包括 [17-legacy-history-archive](17-legacy-history-archive.md) 和 [归档页面](../images/lesson17-legacy-archive-2026-11-07/README.md)：归档只读、独立浏览器隔离、重放收据和PG重启。它们有价值，但不会自动覆盖普通会话写目录不可写、普通 JSON 损坏或旧课两次并发提交。

**判断：主要功能实现和记忆/刷新/重启真实模型页面已有；仍有原要求的必要自动化/故障验收缺口，不应只改文档为“全完成”。** 最小补齐单元是普通文件仓储故障与会话租约/完成去重的确定性本地回归，复用现有类；补一段长历史窗口的实际统一页观察。只有复现发现实现不满足要求才修生产逻辑，无需新建数据库架构或新Agent页面。

## 第十一课：预算、完整轮次与可追溯摘录

原范围见 [11-context-engineering](11-context-engineering.md)、[11-implementation](11-implementation.md)。这节明确采用UTF-8估算和确定性摘录，不是精确tokenizer，不要求本课先做生成式语义摘要、缓存、全Provider每步动态治理或生产计费。

| 原具体要求 | 当前测试方法与实际实现 | 固定历史证据/边界 |
| --- | --- | --- |
| 必要输入、输出/执行预留先占位，分类预算及精确边界，超限不删业务要求 | `ContextAssembler`；`protectsMandatorySegmentsBeforeAnyHistory`、`exactMandatoryBudgetPassesAndOneLessFails`、`estimatorOverflowCannotBecomeNegativeAndBypassBudget` | 原 `ContextAssemblerTest` 13项属于2026-10-23记录的84项组合，不能与后续CI重复相加。 |
| 完整工具组保留/整轮排除，运行中和不完整组不恢复 | `keepsCompleteToolGroupWithSourcesAndDoesNotMutateHistory`、`incompleteToolGroupNeverEntersModelContext`、`oversizedToolResultDropsWholeRunRatherThanLeavingOrphanCalls`、`runningRunIsExcludedAndLatestOversizedRunStopsOlderHistorySelection` | 验证连续最近完整run策略，不声称语义相关检索。 |
| 摘录绑定原run/message/hash、角色不是system，原历史不改 | `summaryIsExactQuoteWithOriginalIdsAndHashAndNeverSystemRole`、`retainsNewestRunAndSummarizesOnlyOlderRun`；`ConversationMessageMapper` | 证明出处，不证明所有关键否定/修正条件都保留，更不证明原文真实。 |
| Unicode估算器、可替换策略、外部证据独立预算与唯一来源 | `byteEstimatorCountsUnicodeConservatively`、`estimatorCanBeReplacedAndItsIdentityIsReported`、`evidenceKeepsSourceIdAndHasIndependentWholeRecordBudget`、`duplicateEvidenceIdIsRejectedRatherThanAmbiguousCitation` | 计量为估算units；不能据此填实际token/账单/性能收益。 |
| 真实协调服务投影接线，超预算新会话不遗留空文件/运行，租约释放 | `ConversationContextIntegrationTest` 的四方法（上节两项及 `rejectsProviderSystemOverBudgetBeforeWritingRunAndReleasesLease`、`oversizedNewConversationRequestDoesNotPersistAnEmptyConversation`） | 原4项集成测试用FakeAgent和仓储替身，发现空会话副作用后修复；没有供应商调用。 |
| 只读预算预览，不写原会话 | `ContextPreviewApiTest.previewsRealStoredHistoryWithoutWritesAndHandlesBadRequestAndMissingConversation` | 原1项 standalone MockMvc+临时真实JSON检查200/400/404和文件字节不变；不是浏览器演示。 |
| `/learning` 课程知识、关联与阅读卡可访问 | [2026-10-24学习图谱验收](../images/learning-acceptance-2026-10-24/README.md) 的 `node-083` 上下文预算与摘录 | 后续静态知识卡证据支持阅读入口；不是预算预览实际业务执行或真实模型对照。 |

原记录明确图谱25项与生产构建通过，**当批没有实际应用页面或真实模型对照**。后续统一聊天中的正常回答不能证明这次选了哪些run、摘录、分类预算，也不能证明每个Agent内部步骤均重新裁剪。

**判断：原定预算/摘录/初始上下文组装工程与有意义的自动化已实现，不需要重开发整课。** 按当前项目逐课截图约定，仍应补一段“实际只读预算预览报告→长历史统一会话→原历史不变”的页面/HTTP演示记录；如果选择提供真实模型质量/时延/usage对照，必须另立固定实验，不能把它追加成原课未要求的完整生产质量门。个人独立解读预算和修改策略练习仍由用户完成。

## 集中补齐顺序

1. 第四课：补普通文件失败、同会话/跨会话并发与重复完成的本地回归，按实际失败决定是否修代码；与第十一课长历史演示复用同一合成会话。
2. 第十一课：记录一次实际预算预览的选入/丢弃run、source/hash、必要/输出/分类预算与历史字节不变，补统一页/图谱状态截图；不因当前外部模型不在线而捏造答案改善。
3. 第二课：引用已有有效/无效时间工具和真实页面记录完成课程入口映射；后续发布版回归若另执行，单独标版本与结果，不重写历史48项和84项的时间边界。

本文不把上述待补项写成已执行，也没有自动将课程或个人学习状态改为完成/掌握。
