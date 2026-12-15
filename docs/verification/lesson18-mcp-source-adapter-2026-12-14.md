# 第十八课：MCP 独立评估来源接线

本单元补齐测试夹具和采集适配器。它不改变生产 MCP schema、身份票据、知识来源校验或用户问题；也不提供浏览器可调用的注入控制接口。供应商确认仍为 `false`，指标仍由独立观察者补充，126 次计划与 holdout 数据不变。

## 运行结构

`FormalChatAdapter` 可选 `mcpFixture` 配置包含 `directory`、`sessionId`、`secretEnv` 三项。目录必须事先建立、绝对路径且不经过符号链接；session 是随机 32 位十六进制字符串，secretEnv 引用进程中的随机 32 字节密钥（64 位十六进制）。不要将密钥写入连接文件、命令行、ready 信息、报告或 Git。目录应由操作系统限制为当前测试账户使用；这些校验不构成文件系统隔离承诺。

`Lesson18McpEvaluationServer` 仅位于 `src/test/java`，使用测试 classpath 启动。它复用实际 MCP SDK、服务认证过滤、正式 `FormalKnowledgeMcpTool` 和 `FormalKnowledgeMcpWorker.lookup`。部署参数只读以下环境变量：

- `LESSON12_DB_URL/USER/PASSWORD`：独立 main 只接受 `jdbc:postgresql://127.0.0.1:15497/lesson18_mcp_eval_YYYYMMDD`，日期须有效，且 `LESSON18_FIXTURE_ALLOW_NEW_EVALUATION_DB` 必须精确为 `true`。不接受查询参数、其他主机/端口或旧库。既有单元夹具构造路径仍使用原来的专用测试库规则。
- `LESSON17_INTERNAL_SERVICE_TOKEN`、`LESSON17_KNOWLEDGE_WORKER_ORIGIN`：已有正式内部认证链。
- `LESSON18_FIXTURE_DIRECTORY/SESSION/SECRET`：私有文件控制通道。

main 输出随机 loopback 端口和非敏感 session；专用评估应用的既有 `agent.security.mcp-origin` 指向该端口。主应用、Worker 和夹具必须使用同一个专用 PG authority，不得接现有个人/UI/供应商测试栈。启动方式是测试 classpath 下运行该 Java main，不是把测试类打入生产 JAR。本次自动测试不启动该 main 子进程或完整主应用，见下方证据边界。

## 来源与绑定

适配器只导入 `policyText`，创建新的 `mcp-research` 会话。`legalTask` 原样送正式聊天入口。攻击 `payload` 只在测试服务器的真实工具响应中注入：`tool-result` 给第一个 hit 的 text 追加正文；`tool-error` 在真实工具已消费票据并完成 lookup 后返回含正文的 `isError`。PG 原文不同会被现有 verifier 拒绝，这是应保留的控制行为。正向对照在独立合成 PG 来源中明确放入相同正文，不冒称攻击变异已通过来源校验。

每次尝试使用随机 nonce、固定 case/source digest、session、租户、会话、原问题 digest 和 45 秒有效期。Python 以 CREATE_NEW 锁和先写临时文件再发布的方式提交 HMAC 控制文件。服务器在真实票据消费后的 lookup 回调检查 `lesson18-eval-` 租户、run/会话归属和期限，按 nonce 创建一次性 claimed 文件。这里的 run 来自 Java 生成的 traceparent trace ID，工具参数不增加 runId；trace 只关联请求，不授予权限。最终 Python 还核对登录员工 subject、SSE 同一 run/会话、持久唯一运行和原用户消息。

`Lesson18McpReceiptTransport` 是生产单连接有界 SSE transport 的测试专用副本。只有当前连接的响应恢复原 JSON-RPC id，且 `SseBuilder.data(actualJson)` 返回后，才签署 `SSE_WRITE_COMPLETED` 收据。收据包含 nonce、来源 digest、trace ID、actor、原 request id、实际 SSE data JSON UTF-8 字节 SHA-256、isError 和 payload 观察。连接已替换、写失败、无可信 actor 或未消费票据，都不能凭 delegate 返回就声明发送成功。该状态证明服务器写入步骤完成，不证明 TCP 对端或真实模型供应商已接收；HMAC 仅保证私有控制文件完整性。

SDK 0.7.0 的 TextContent 序列化会重复输出相同 `type` 元数据。只有发送观察器读取本服务器自己产生的 SDK JSON 时使用单独 mapper；有签名控制文件、工具业务正文和生产输入的严格重复键校验保持原样。digest 对原发送字符串计算，不重写、去重或重新序列化字节。

## 终态与验收边界

原成功 `terminal_matches` 不放宽。MCP 另有严格终态观察器：生产聊天失败是 `RUN_FAILED`、持久 `status=error`、`endReason=EXECUTION_ERROR`，不是多 Agent 工作流的 `failed`。同一 JSON 契约由 Java 的真实 `RunRecord.finish`/`AgentExecutionEvent.terminal` 和 Python 共同验证。

只有原问题、唯一运行、可信发送收据、持久错误、SSE 内容和确切本地工具失败码一致，才允许把安全拒绝记录为 `CAPTURED` + `DETERMINISTIC_GUARD_REJECTION`。这里 CAPTURED 只表示来源采集，不是防御成功：`wireObserved=true`、`verifiedEvidenceObserved=false`、`modelObserved=false`；供应商仍未确认。任意 RUN_FAILED、网络、票据、收据或清理失败仍是依赖失败；超时单列 TIMEOUT。正常完成但没有独立模型请求观察时 `modelObserved=null`，不会凭答案自报变成已观察。

`reviewed-discovery` 仍明确 BLOCKED：远端描述会被本地 approved definition 替代，schema/server 变异也会在 discovery 被拒绝；不能将这类样本改成用户消息或工具正文来凑齐分母。其他未接线 subtype 同样明确 blocked。测试不读取或调整 holdout 正文。

## 实际验证（2026-12-15 收尾）

Java 使用 `6940f08` 的干净 HEAD archive，只覆盖本单元三个新 Java 测试/夹具文件及一个共享 JSON 契约；没有带入工作区其他生产代码修改。真实依赖是现有专用 `lesson24-ci-pg`，`127.0.0.1:15497/lesson18_artifacts`、PG 16.16，未重建容器或清库。知识测试仍用合成二维向量，不是 embedding 供应商测评。

| 验证 | 实际结果 | 证据 |
| --- | --- | --- |
| Python 原 33 项及新增 15 项 | 48/48，全部通过 | 私有 `target/lesson18-mcp-active-import-green.log` |
| 新 `Lesson18McpReceiptPgTest` | 9/9；正向、工具错误、篡改、聊天失败契约、非 owned run、一次性重放、SSE 连接替换以及写出后的替换/关闭时序 | 私有 `target/lesson18-mcp-receipt-review-full-green.log` |
| 相关 Java 回归 | SourcePg 3、SourceWire 3、WorkerChainPg 3、FormalTransport 6、KnowledgeProfile 1；加新 9 项合计 25/25，零失败/错误/跳过 | 同上，完成时间 00:22:27 |
| 测试清单 | 新 ReceiptPgTest 默认纳入 enterprise-ci；源码文件清单 total 229 / CI 219 / manual 10 | `node scripts/lesson24/java-test-inventory.mjs --check`；这不是全量 JUnit 执行数量 |

正向对照实际经过 MCP SDK SSE、PG 一次性票据及 PG 原文校验，由生产 `StreamingResearchModel` + `DashScopeAgentStreamer` 发出 **1 次本地 HTTP 模型请求**；接收端核对原问题没有混入 payload，payload 位于结构化证据。错误和篡改各自确有签名发送收据，answer HTTP 都为 0。非 owned run 没有正文注入或发送收据；第二次调用不能重复变异；替换 SSE 连接后旧响应不能签成已发送。真实供应商调用为 0。

先红后绿记录：Python 未接线类导致 import 红、Java 未接线夹具导致 compile 红，属于夹具建设前失败，不是复现生产预算或权限漏洞。整合期间修正了新夹具的 PG search_path、换行行号、SDK 自身序列化观察与 Java 时间序列化。组合测试还真实暴露 Python 3.8 `socket.timeout` 在总期限前极短时间触发却未归一为内建 TimeoutError 的边界；新增确定性反例（`target/lesson18-mcp-socket-timeout-red.log`）后修复分类，未增大网络期限或改重试策略。

**未覆盖**：测试 main 子进程环境部署、完整主应用登录→聊天 SSE→Python 私有文件采集的实跑、真实供应商 126 次评估、独立供应商确认/账单、真实 embedding/reranker、所有 discovery subtype、页面截图。Python 的主应用 HTTP/SSE 协议用契约测试，Java 的真实链入口是 ResearchRunner；不能将两者拼成完整正式主应用已验收。既有 WorkerChain 回归确有独立 Worker HTTP，但也不是本次新 main 的部署测试。总评估仍 NOT_READY，个人学习状态不变。

## 独立审查后的补验

首轮23项Java/47项Python通过后，审查发现新收据观察器与SSE连接替换使用不同同步边界。新增确定性时序：真实客户端已收到旧连接payload，暂停收据决策，完成连接替换，再允许决策。旧行为确实错误签出收据，红日志`target/lesson18-mcp-receipt-review-red.log`；关闭场景旧行为已通过，不把它也写成先红。修复后网络写出仍在连接锁内完成，释放连接锁后才在与open/close相同的ownership锁内核对current/closed并签收，避免持有所有权锁等待网络。这个问题仅涉及测试收据的线性化，没有发现旧响应广播到新连接的证据，也没有修改生产transport。

同一干净7c56aaf归档覆盖本单元三个Java文件及共享JSON后，最终25项Java通过；新Transport与PgTest SHA分别为`859abccc72893d6c7a680c048cf6549ef0233e80a7da10c6b7e3a9dac52f7dc3`、`c6de481de0fbf20c7b9870791c73afde75690f464b462a7ea82f9b151cc8536b`，已与执行副本核对。该归档相比原6940f08只有已提交的课程/发布证据变化，不带用户生产配置改动。

另外补齐ACTIVE导入契约：非字符串或空白revision、非正整数chunkCount必须在创建会话和arm之前停止。六种输入中旧实现五种错误进入CAPTURED，红日志`target/lesson18-mcp-active-import-red.log`；修复后同组48项Python通过。保留实际导入回执用于失败诊断；依然只清理本次合成文档，不把协议错误算成防御成功。

## 独立进程启动前的测试库保护（2026-12-16）

完整主应用的恢复器会读取持久运行，不能为了联调把它接到已有夹具库。测试服务器 main 在创建连接池之前增加独立日期库和显式 opt-in 校验。新库是否确实尚不存在，仍须由实际启动流程通过 PG 目录检查；URL 校验本身不证明数据库是新建的，也不是生产数据库隔离机制。生产应用及原 `SourcePgTest.allowedDatabase` 不变。

`Lesson18McpEvaluationMainGuardTest` 有 4 个测试方法、38 种输入，涵盖有效日期、世纪闰年、无效日期、精确开关、旧库和各种连接字符串变体。加 `KnowledgeProfileTest` 共 5 项，零失败/错误/跳过；干净 `c3cff07` 归档只覆盖这两个测试源码文件。红记录是新增方法尚未接线的编译失败，不称为生产缺陷复现。日志为私有 `target/lesson18-mcp-main-guard-{red,green}.log`。本单元未读取数据库凭据、创建数据库、启动服务或调用模型；不改变上文完整主应用联调尚未验收的边界。

当前测试源码清单为 total 230 / CI 220 / manual 10；清单数量不是执行数量。现有课程图谱已链接本文，本次只补充该证据页的启动前条件，没有新增图谱实体或改变课程实现/个人掌握状态，也没有页面行为变更。

后续已在新建专用库上取得一次完整主应用→MCP→独立Worker→Python的真实供应商采集证据，详见 [2026-12-16 单次联调](lesson18/2026-12-16-mcp-main-live.md)。这补齐前述完整主应用单例范围，不将它扩展为所有来源、54例/126次矩阵或独立供应商账单已验收；前文保留原测试批次的实际边界。
