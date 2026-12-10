# 第18课：MCP至独立知识Worker的确定性整合

2026-12-11验收新增`Lesson18McpWorkerChainPgTest`。干净HEAD归档（9a93c186b5b227ac4d050fbdc330bc8725cbc4cb，读取git archive ZIP comment确认）覆盖本测试，未带入工作区应用配置或其他未提交功能。严格复用现有本地15497专库/显式GitHub CI库限制，不可用时失败，不跳过。

## 实际链路

独立Java进程执行正式`FormalKnowledgeWorker.main`，端口0由系统分配，日志识别实际监听端口；子进程只继承操作系统必要变量、专用PG及schema模式，额外固定合成内部凭据、demo embedding和rule reranker，并移除可选聊天端点。主测试通过真实`ScopedKnowledgeClient`和单次票据向Worker HTTP导入`worker-source`，PG持久化ACTIVE版本。

随后由真实`ScopedResearchFactory`组装runner：正式MCP客户端经SDK/SSE到正式server及`FormalKnowledgeMcpWorker.lookup`，通过Worker HTTP检索；证据再次经Worker HTTP详情回源，不在测试内替代为直接SQL查询。引用输入由正式`StreamingResearchModel`生成。测试fixture原有`source-doc`仍存在，正常断言明确核对`documentId=worker-source`，避免拿旧seed命中冒充HTTP导入来源。

模型streamer为明确的记录stub：选择阶段返回固定keyword工具调用，回答阶段记录投影并返回固定[C1]回答。没有建立外部供应商客户端；不代表真实embedding、语义检索质量、供应商拒绝注入或预算计费链。合成PG原文包含未触发已知规则的指令文本，断言它按原样作为`VERIFIED_KNOWLEDGE_CHUNK`进入来源数据，原question不拼入该文本。

## 三个场景

| 场景 | 选择/回答方法 | 实际断言 |
| --- | --- | --- |
| 正常 | 1/1 | HTTP导入ACTIVE；真实来源documentId、来源类型、原payload及原question正确；无内部凭据进入投影；返回[C1] |
| 选择前撤权 | 0/0 | 当前PG成员状态拒绝，抛SecurityFailure/UNAUTHENTICATED，runner不返回成功 |
| 回答stub返回前撤权 | 1/1 | 已发生来源读取和回答方法调用，最终权限复核抛UNAUTHENTICATED，runner不返回成功 |

这里没有统一对话Controller/SSE或持久run终态，事件中无RUN_COMPLETED仅是补充断言，不能冒充持久发布验证。撤权无法收回此前已经发送给模型的来源字节。

## 红绿与资源

新fixture未接线时3项全部因`Worker fixture not connected yet`报错，日志`target/mcp-worker-chain-red.log`；这证明测试需要真实Worker，不表示生产守卫曾失效。首次接线遇Windows日志解码错误，修复为只用ASCII兼容解码识别端口。后续JUnit临时日志文件清理曾因Windows文件暂占报错；子进程日志改保留在忽略的target下唯一文件，测试临时会话目录仍由JUnit管理。每个进程在finally中终止并等待，超时强制终止后也等待退出。

最终`target/mcp-worker-chain-final.log`：新增3项加原MCP来源/协议/传输16项，共19项，0失败、0错误、0跳过，BUILD SUCCESS（2026-12-11 00:09:55）。已核对Surefire XML计数，工作区新增源码字节与测试快照一致。未修改生产源码、未调用真实模型、未提交个人学习进度。

仍需补统一对话正式入口、正式eval租户实采、真实模型54案例/126次评估、独立副作用观察者与人工复核。`formal_http.py`的MCP来源采集仍为BLOCKED_INTERFACE；本组不是完整质量门通过或第18课结课。
