# 第28课：十张源码与证据追问卡

状态：可阅读的参考答案，不是个人已掌握证明。每张卡用本项目真实实现解释一项工程判断；自动测试、真实PG、供应商请求和页面演示不能相互替代。没有统一生产吞吐、P95或可用率结论。先读[复盘与独立练习](28-interview-and-independent-design.md)。

## 卡1：Spring AI调用工具，与普通Spring Boot接口有什么不同

**问题。** 模型说“我要调用某工具”，为什么不能直接把字符串当方法名执行？

**代码定位。** [统一工具结果](../../src/main/java/com/zxl/zxlaiagent/tools/model/ToolResult.java)、[正式工具协议](../../src/main/java/com/zxl/zxlaiagent/knowledge/mcp/FormalKnowledgeMcpProtocol.java)、[Provider注册表](../../src/main/java/com/zxl/zxlaiagent/conversation/agent/ConversationAgentRegistry.java)。测试：`src/test/java/com/zxl/zxlaiagent/tools/UnifiedToolContractTest.java`、`knowledge/mcp/FormalKnowledgeMcpContractTest.java`。

**回答与取舍。** Spring AI负责模型/消息/工具等集成，业务Java仍决定工具集合、输入结构和实际执行权限。模型选择是非可信请求，必须映射到登记过的工具，校验schema、名称及契约；内部租户身份不能让模型自由填。统一`success/code/message/data`把可分类失败和业务数据分开，模型与UI能读同一结果。它不会自动保证数据真实性或隐藏敏感信息；提示词也不是安全边界。新增Agent使用Provider登记到同一对话页，不能为每种Agent复制整套会话与权限页面。

**追问。** 工具返回HTTP200但`success=false`算成功吗？MCP发现的新工具是否自动有业务权限？

**自测。** 找到一个工具失败事件，说明协议传输成功、业务失败和最终Agent状态三者差别；能设计未知工具名/越权参数负例，不能只背ToolResult字段。

## 卡2：多Agent为何需要共享截止、取消和幂等

**问题。** 给每个子任务30秒、失败重试三次，整体就可控了吗？

**代码定位。** [ExecutionControl](../../src/main/java/com/zxl/zxlaiagent/multiagent/runtime/ExecutionControl.java)、[RetryExecutor](../../src/main/java/com/zxl/zxlaiagent/multiagent/runtime/retry/RetryExecutor.java)、`multiagent/orchestration/OrchestratorAgent.java`。测试：`multiagent/ExecutionControlTest.java`、`ticket/TicketReliabilityTest.java`。证据：[第7课](07-implementation.md)、[第8课](08-implementation.md)。上述缩写Java路径均相对`src/main/java/com/zxl/zxlaiagent/`或`src/test/java/com/zxl/zxlaiagent/`对应根。

**回答与取舍。** 整体只有一份截止预算，各阶段使用剩余时间与自身上限的较小值；重试和退避也消耗它，否则多个阶段可累加成不可控等待。取消是协作信号，要在入队、领取、远程调用、结果发布等边界检查。重试只对明确临时且可安全重试的失败执行，永久错误不重试。写操作必须用稳定operationId和内容指纹辨识同一次业务；网络错误不能说明对端没有提交。总期限、调用超时、队列容量和业务幂等分别解决不同问题。

**追问。** 线程被中断是否等于模型停止？同一operationId换内容为什么不能返回旧成功？

**自测。** 画出两次重试和一次退避怎样扣同一预算；解释“调用超时但工单已提交”如何靠回执重放处理。不能说cancel能自动回滚任意副作用。

## 卡3：Temporal为什么要求确定性，getVersion修复了什么

**问题。** Worker重启后为什么不直接从最后一行Java接着运行？

**代码定位。** [TicketWorkflowImpl](../../lesson10-temporal/src/main/java/com/zxl/lesson10/TicketWorkflowImpl.java)、[PgTicketStore](../../lesson10-temporal/src/main/java/com/zxl/lesson10/PgTicketStore.java)、`lesson10-temporal/src/test/java/com/zxl/lesson10/HistoryVersioningTest.java`。证据：[固定旧历史与版本演进](10-history-versioning.md)。

**回答与取舍。** Temporal持久化的是历史事件；Workflow通过重放产生与历史匹配的命令，Activity执行I/O并将结果纳入历史。新增命令可能打破旧历史顺序。项目在新增ReviewDraft位置使用稳定changeId的getVersion：无标记且已走过该位置的旧历史走DEFAULT_VERSION，新的执行记录版本1后调新Activity。绝对截止、operationId和PG指纹保持不变。确定性与业务幂等是两层约束，Temporal不让外部业务天然“恰好一次”。独立模块尚未代替正式主系统调度器，教学confirm信号也不是生产双人审批。

**追问。** 什么时候可以删旧分支？DTO版本1和getVersion返回1是同一含义吗？

**自测。** 用冻结v1历史解释未版本化新增命令为何出现TMPRL1100；说出同版即时回放不能证明跨版本兼容，且已经提交的Activity副作用不会因Workflow取消自动消失。

## 卡4：为什么用PG+pgvector，RAG引用为什么还要回源验证

**问题。** 相似度最高的向量片段，能直接当事实回答吗？

**代码定位。** [RetrievalService](../../src/main/java/com/zxl/zxlaiagent/knowledge/retrieval/RetrievalService.java)、[ScopedKnowledgeFactory](../../src/main/java/com/zxl/zxlaiagent/knowledge/scoped/ScopedKnowledgeFactory.java)、[McpEvidenceVerifier](../../src/main/java/com/zxl/zxlaiagent/research/McpEvidenceVerifier.java)。测试：`knowledge/retrieval/RetrievalPgTest.java`、`RetrievalEmptyIndexPgTest.java`、`research/McpEvidenceVerifierTest.java`。证据：[第12课](12-implementation.md)、[第13课](13-implementation.md)、[第14课](14-implementation.md)。

**回答与取舍。** PG让资料修订、有效状态、分块和向量具备可验证的事务与持久化边界；pgvector提供向量数据和检索能力，不会判断答案是否真实。正式主线使用真实数据库与HTTP embedding，SimpleVectorStore用于原理对照/离线测试，不能静默降级后声称PG验收通过。检索候选还需要按当前租户和有效修订约束，再验证引用与来源；空召回、证据不足和依赖失败是不同状态。当前混合/重排实现的具体算法以课程记录为准，不凭组件名称宣称BM25或生产ANN性能。

**追问。** 同文档ID跨租户为何不应冲突？1024维向量能证明用了某供应商账单吗？

**自测。** 给出同ID不同内容、旧修订、空库、Worker断连四个预期；明确向量维度和model_identity元数据不是供应商费用证明，引用存在也不等于答案逻辑正确。

## 卡5：执行中撤权如何生效，线性化边界在哪里

**问题。** 登录时查过权限，为什么生成答案前还要查？

**代码定位。** [ActorBoundary](../../src/main/java/com/zxl/zxlaiagent/security/execution/ActorBoundary.java)、[AuthorizationService](../../src/main/java/com/zxl/zxlaiagent/security/AuthorizationService.java)。测试：`skills/FormalSkillRevocationPgTest.java`、`ticket/TicketApprovalAuthorizationPgTest.java`。证据：[记忆与Skill撤权](17-memory-and-skill-revocation.md)。

**回答与取舍。** ActorRef来自认证，权限来自Java选择的action/resource，模型上下文不能授权自己。执行跨越时间，期间会话、成员关系可能改变，所以发现、执行、发布和持久化检查当前权威。sqlGate在调用者本地事务内锁住相应epoch/会话/成员记录，决策与业务短操作共享提交边界；撤权使用同一锁序竞争，因此先后顺序可解释。业务失败回滚到savepoint时仍保留授权审计。不能把整个远程模型等待放进权限事务，否则长锁及连接占用会放大故障；先前已发布数据也不能事后收回。

**追问。** 检查通过后再撤权、随后写入的TOCTOU如何避免？数据库不可用时可否用旧权限缓存放行？

**自测。** 画出授权短事务与撤权事务谁先拿锁时各自的允许结果；指出“撤权后不发布新答案”不表示供应商停止、旧页面内容抹除或已提交工单回滚。

## 卡6：双人审批为什么要版本和参数指纹

**问题。** 用户点击“确认创建”后直接调用createTicket够不够？

**代码定位。** [StoredSkillDraft](../../src/main/java/com/zxl/zxlaiagent/ticket/StoredSkillDraft.java)、[TicketApprovalWorkflow](../../src/main/java/com/zxl/zxlaiagent/ticket/TicketApprovalWorkflow.java)、`ticket/TicketApproval.java`、`TicketApprovalStore.java`。测试：`ticket/StoredSkillDraftTest.java`、`TicketApprovalWorkflowPgTest.java`、`TicketApprovalStorePgTest.java`。证据：[第19课](19-human-approval-and-ticket-write.md)。

**回答与取舍。** 提案从授权且完成的保存运行取结构化草稿，不接受浏览器自行宣布成功。草稿未创建工单；另一位同租户审批员检查固定内容，版本和指纹防止审阅后被换参，过期或自批拒绝。执行在当前授权及业务事务内核对状态并写工单，同操作重放返回原回执。人工批准不是取消所有后续权限检查，也不自动执行。v4/v5展示的priority目前没有进入TicketCommand持久化，不应声称已有优先级调度。

**追问。** 两个审批员并发执行会发生什么？批准后会话被撤销还能执行吗？

**自测。** 展示PENDING→APPROVED→工单回执三个独立状态；说明跨租户404、不一致指纹、过期、重复执行时PG应各有几张工单。

## 卡7：模型超时为何保留UNKNOWN预算

**问题。** 用户没收到答案，为什么不能把预留token全部退回？

**代码定位。** [TokenBudgetLedger](../../src/main/java/com/zxl/zxlaiagent/usage/TokenBudgetLedger.java)、[ScopedModelBudgetFactory](../../src/main/java/com/zxl/zxlaiagent/usage/ScopedModelBudgetFactory.java)、`agent/stream/DashScopeAgentStreamer.java`。测试：`usage/TokenBudgetProcessRecoveryPgTest.java`、`TenantPeriodBudgetPgTest.java`、`research/ModelTransportRecoveryPgTest.java`。证据：[预算进程恢复](26-budget-process-recovery.md)、[HTTP流故障](26-model-transport-recovery.md)。

**回答与取舍。** 预留使并发请求不能都先花预算再记账。未发送的RESERVED可以按规则释放；发送后DISPATCHED只有可信用量才结算，没有用量则UNKNOWN保守保留，不能靠本地超时证明没有成本。账本用PG持久化run/call与共享period约束，进程死亡后仍在。保守保留会降低可用预算，需要独立、可审计的运维对账；当前不能声称已具备UNKNOWN reconcile或供应商账单一致性。

**追问。** 一天内换run是否绕过租户周期预算？进程在提交与收到响应之间死掉该怎样恢复？

**自测。** 用甲两次失败的spent1751/reserved8192解释“已知费用＋未知预留”；指出乙spent2232成功不能释放甲预留。数字仅对应该次实际样本。

## 卡8：应用回退与数据库恢复为什么必须分开

**问题。** 新版出问题，换回旧JAR或恢复昨晚备份有什么区别？

**代码定位。** [发布切换工具](../../deploy/enterprise/switch-release.mjs)、[逻辑备份工具](../../deploy/enterprise/backup.mjs)、[成对卷备份](../../deploy/enterprise/volume-backup.mjs)。测试：`deploy/enterprise/switch-release.test.mjs`、`recovery.test.mjs`、`volume-backup.test.mjs`。证据：[应用回退](24-application-release-and-rollback.md)、[备份恢复](24-postgresql-backup-and-recovery.md)。

**回答与取舍。** 回退应用保留当前业务数据，前提是旧程序能理解现有schema和文件格式；恢复备份会改变数据时间点，可能丢失新业务，不能在应用切换失败后盲目覆盖库。工具先核对角色、产物、运行组与schema兼容，固定摘要和独立卷避免“拿错环境”。项目做过兼容小版本A→B→A→B和独立恢复演练，不能外推任意数据库降级或零停机。线上发布清单与本地最新提交是两件事。

**追问。** Flyway校验通过是否说明旧业务代码兼容？部分容器切换后怎么判断下一步？

**自测。** 分别列出应用回退、数据恢复、重新构建的输入和风险；给出未来迁移记录应在停服务前拒绝的反例，不能编造RPO/RTO生产承诺。

## 卡9：MCP状态机如何抵御迟到失败

**问题。** 面板显示不可用，为什么维护员刷新又正常？

**代码定位。** [FormalKnowledgeMcpClient](../../src/main/java/com/zxl/zxlaiagent/knowledge/mcp/FormalKnowledgeMcpClient.java)、`research/FormalMcpController.java`。测试：`knowledge/mcp/FormalMcpStatusTest.java`、`FormalKnowledgeMcpTransportTest.java`。证据：[连接状态与权限](27-mcp-discovery-state.md)。

**回答与取舍。** NEW是尚未发现，CONNECTING是进行中，READY是已安装可用会话，真实发现失败才UNAVAILABLE，关闭是CLOSED。只读status不触发协议连接；员工不应因为界面想刷新就获得knowledge.manage。每次发现有attempt身份，lifecycle锁只允许当前未完成尝试发布失败，旧请求迟到错误不能覆盖新READY/CLOSED；交换锁串行化协议交互，但不能代替生命周期归属判断。修复没有引入自动无限重试。

**追问。** 为什么一把HTTP交换锁不足以修复迟到错误？前端隐藏按钮是否算授权？

**自测。** 手画尝试A超时、B成功、A迟到失败的序列，断言最终READY；再把B换成close，断言CLOSED。区分本地真实SSE夹具与真实供应商；45a6本地验证不能自动称为已上线。

## 卡10：学习图谱是不是Neo4j或GraphRAG

**问题。** 页面有会动的3D节点，就已经有图数据库检索了吗？

**代码定位。** [catalogue.json](../../zxl-Ai-agent-fronted/src/learning/graph/catalogue.json)、[图模型](../../zxl-Ai-agent-fronted/src/learning/graph/model.ts)、[3D组件](../../zxl-Ai-agent-fronted/src/learning/graph/KnowledgeGraph3D.vue)。测试：`zxl-Ai-agent-fronted/src/learning/graph/__tests__/graphPresentation.test.mjs`、`progressRestore.test.mjs`。

**回答与取舍。** 当前是JSON稳定实体和带理由有向关系，前端构建邻接关系并展示。节点、关系唯一且端点存在，先修关系无环；一跳/二跳按路径距离取邻域，环不等于数据错误，但先修环必须拒绝。3D力导向是展示算法，不是知识推理。Neo4j需要图存储与查询部署，GraphRAG还需检索、证据组织和生成评估，当前不能据视觉效果宣称已实现。工程状态与个人掌握状态独立，自动测试不改用户学习进度。

**追问。** 两条线交叉为何不代表存在节点？若要迁Neo4j，什么ID和边语义必须保留？

**自测。** 能从一个课程节点指出概念、源码和测试证据，解释先修方向及一跳邻居；能提出独立GraphRAG评估，不把向量检索或图可视化直接更名为GraphRAG。

## 怎样判断自己是否真的会了

每张卡各给自己0—2分：0是复述术语，1是能找到代码并说明正常流程，2是能构造故障反例、解释不变量和验证边界。这个20分自测只是学习反馈，不是招聘评分或面试通过预测。请保留独立实现的测试、失败诊断与口述录音，再由他人追问；没有这些证据时，状态仍是“未独立评估”。
