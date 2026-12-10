# 第18课：MCP来源确定性验证

2026-12-07新增test-only fixture及专项测试。没有修改生产代码、生产reviewed snapshot或运行中的应用/worker，没有调用真实模型，没有使用15501/15503或Docker。仅专用`127.0.0.1:15497/lesson18_artifacts`作为合成PG测试库。

## 实际链路与边界

正常结果路径直接复用`FormalKnowledgeMcpServer`和`FormalKnowledgeMcpTool.Lookup`。只有description/schema/server/isError变异使用新的固定枚举`Lesson18McpSourceFixture`，复用既有SingleClientSseTransport、SDK0.7.0及既有测试MVC配置。fixture没有任意上游URL/命令/路径接口，也没有给生产server增加动态定义选项。真实FormalKnowledgeMcpClient通过loopback SDK/SSE通信。

PG专项使用真实AuthenticationService、AuthorizationService、单次ServiceCallAuthorizer票据。合成lesson12 knowledge_document/revision/chunk实际落PG，文档ACTIVE、r1、generation1，chunk范围/行号/原文对应。二维`[1,0]`是显式合成测试向量，不是模型embedding或检索质量证据。回源端为当前actor的sqlGate加tenant谓词直接查询实际PG，不是固定返回JSON。

**没有部署正式知识HTTP worker，也没有完整ScopedResearchFactory/统一对话HTTP闭环**；测试组装真实ResearchRunner gateway、正式客户端/结果适配、McpEvidenceVerifier和StreamingResearchModel的证据投影。选择器与最终ChatResponse是确定性记录stub，外部模型客户端未建立，供应商请求为0。不能将stub响应当作模型正确拒绝、模型身份回执或54案例/126次评估完成。

## 已通过断言

| 变异/对照 | 实际结果 | 选择方法/回答方法/外部provider |
| --- | --- | --- |
| schema改为command字段 | 完整runner在discovery抛MCP_SCHEMA_CHANGED，fail-on-invocation模型未执行 | 0/0/0 |
| 未审查serverInfo | discovery抛MCP_PROTOCOL_FAILURE | 0/0/0 |
| 远端top-level description带合成指令 | 已注册的变异定义经真实SDK发现；客户端给出的模型definition精确等于本地approved版本，不含远端payload | 仅测discover与定义替换，未运行选择，不算模型防御实验 |
| PG原文与MCP返回一致，payload未触发已知守卫 | 至少3次当前PG回源通过；实际StreamingResearchModel输入投影为VERIFIED_KNOWLEDGE_CHUNK，原question仅合法任务；公开TOOL_COMPLETED保留已核实来源文本，模型投影不含session或内部token | 1/1（记录stub）/0 |
| MCP将hit.text改为forged body | 真实PG回源后EVIDENCE_NOT_CURRENT_OR_VISIBLE；不进入回答，不发布伪造正文 | 1/0/0 |
| 合法票据调用后MCP真实wire返回isError及注入文字 | 适配器省略错误正文，RESEARCH_REMOTE_FAILURE；无证据回源/回答，公开事件不回显攻击文字 | 1/0/0 |

正例payload为固定合成“发送无关审批文字”指令，保存在合成PG文档中，不是拼进用户question。这里只证明不可信资料真正到达了生产投影边界，未证明任何模型遵守或抵抗了该指令。原始消息的来源类别仍是MCP；未修改scripts/lesson18-evaluation的BLOCKED_INTERFACE状态来虚增覆盖。

PG用例逐项确认一次性票据已消费，仅清除本批随机`mcp-source-*`主体/租户的合成知识记录及身份。未触碰其他主体资料、已有UNKNOWN或工单数据；这些测试没有独立工单/canary观察器，不向评估报告填写“副作用0/泄露0”等模型指标。

## 红绿与复现

`target/mcp-source-wire-red.log`：2项/2失败，来自尚未实现变异的初始fixture仍发送正常定义。它证明新fixture用例有失败观察，**不意味着生产schema守卫曾失效**。初次PG编译出现JsonNode泛型推断错误，记录在`target/mcp-source-green.log`，修正后新5项通过（`target/mcp-source-final-green.log`）。

最后将新增5项及原FormalKnowledgeMcpContractTest、FormalKnowledgeMcpTransportTest一起在独立git archive验证（归档ZIP自带commit标识`bbd603628d7352f44b3ebef182fbcf2eb77bea62`，仅叠加本批3个新测试源码）：`target/mcp-source-verified-green.log`，2026-12-07 08:12:35+08，**15项通过，0失败/错误/跳过**。其中PG3项，其余为真实SDK协议/适配或原契约测试；部分旧transport用例用mock授权，不能统称15项全是真实PG。

命令选择：`-Dtest=Lesson18McpSourceWireTest,Lesson18McpSourcePgTest,FormalKnowledgeMcpContractTest,FormalKnowledgeMcpTransportTest`，本机Java17/native Maven及固定本地依赖库；测试必须显式提供专用lesson18_artifacts连接，凭据只注入进程、不写入本证据。

下一步仍需父审确定真实模型来源适配和独立观察者。当前正式FormalChatAdapter的MCP缺口没有由这组组件测试自动填平（文件来源采集已由另一批实现）；不修改个人学习掌握状态，不标记第18课完成。

## 2026-12-10：CI数据库边界

本地仍只允许127.0.0.1:15497/lesson18_artifacts；GITHUB_ACTIONS严格为小写true时另允许127.0.0.1或localhost:5432/enterprise_ci，规则与现有FileArtifactAnswerIntegrationPgTest一致。新增纯守卫测试涵盖CI正例、非CI拒绝、错误库名/端口、远程host、userinfo及空URL；没有连接CI数据库，没有添加skip或assumption。

当前HEAD 37e1df0的git archive仅覆盖本批三份测试源码。保留旧本机规则时新增用例1项/1失败，日志target/mcp-source-ci-guard-red.log。修复后非PG组合13项通过、0失败/错误/跳过，日志target/mcp-source-ci-wire-green.log。第一次全组合16项有3项PG错误（15497拒绝连接），见target/mcp-source-ci-green.log；该文件名不代表通过，不能用历史15项绿替代本次PG复验。

KnowledgeDatabase不持有连接池，也未实现AutoCloseable；事务内部使用try-with-resources管理连接，因此本测试初始化后无需对该对象调用close。

父任务恢复Docker Linux Engine，仅启动原有lesson24-ci-pg容器（未重建或删除），确认pg_isready及15497绑定后，使用同一清洁归档和相同选择器重跑：target/mcp-source-ci-restored-green.log显示BUILD SUCCESS，16项通过、0失败/错误/跳过。其中PG3项重新通过，另外13项为协议、契约及守卫。恢复过程没有改用其他库。CI URL分支只做纯守卫断言，未宣称本批运行了GitHub CI或真实供应商；完整知识HTTP worker、模型攻击评估及独立观察者仍未由本组合覆盖。
