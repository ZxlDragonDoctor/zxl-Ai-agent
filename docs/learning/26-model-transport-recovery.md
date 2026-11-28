# 第26课：模型HTTP流挂起、取消、截断与预算恢复

超时返回不表示供应商动作已取消，部分文本不表示完整模型回答。缺乏可信用量的已发送调用应保留UNKNOWN预留，恢复后的新调用也不能消耗这部分预算。

## 工程路径

新增 `ModelTransportRecoveryPgTest` 使用生产 `ResearchRunner.authorized → StreamingResearchModel → DashScopeAgentStreamer`、真实本地HTTP/SSE及真实PostgreSQL预算工厂和账本。模型未用lambda或mock替代，选择工具和回答均通过HTTP帧解析。Gateway仅提供固定的只读工具发现与合成证据，Verifier使用固定夹具；身份边界是显式unrestricted，因此本单元不是MCP、租户授权或外部资料真实性演练。

已有 `StreamBudgetPgTest` 覆盖真实HTTP用量/取消结算，`DashScopeAuthorizationTest` 覆盖无帧等待取消，但未把生产Research模型链路、总期限、PG周期UNKNOWN和同对象恢复组合在一起。本次补验该完整组合，不预设生产bug。

## 三种真实协议故障

每例均以独立tenant/run建立运行100、共享周期100、调用估算20的PG预算。协议服务器实际接收请求并返回200响应头后，通过latch确认dispatch已发生。

1. **无帧挂起与总期限**：服务器保持响应不结束，Research总预算3秒后返回 `RESEARCH_DEADLINE`，底层等待被取消。
2. **无帧挂起与显式取消**：确认HTTP已接收后置取消标志，生产调用传播CancellationException。
3. **部分SSE截断**：服务器发送部分文本后结束HTTP，但不提供finish_reason或DONE；生产解析拒绝不完整结果，安全分类为 `RESEARCH_MODEL_FAILED`。这是应用协议截断，不冒称TCP reset或供应商网络中断。

故障后等待实际异步记账达到UNKNOWN，再核对原运行reserved20、spent0、calls1及周期reserved20。旧call不能release；额外估算81的调用在PG预留时拒绝，HTTP接收数仍1。释放故障handler并等待它结束，确认迟到帧不能触发工具成功或将失败变成回答。

随后切换到新run，但复用原runner/model/streamer及同HTTP服务器。健康选择和回答两次调用各携带受控usage5，得到带[C1]回答；两个call为SETTLED，新运行spent10、reserved0、calls2。共享周期保持原UNKNOWN预留20、spent10、calls3，原失败调用仍UNKNOWN，不能因新请求成功而退款。

## 执行记录

2026-11-29 独立数据库 `lesson26_model_recovery` 首轮新增3项全部通过，失败0、错误0、跳过0，Maven成功，日志 `target/lesson26-model-transport-first.log`。本次补验已有正确实现，没有为制造red而修改生产状态机。

```powershell
# 显式配置专用PG后运行；不要把凭据写进课程
.\mvnw.cmd -o -B -ntp -Dtest=ModelTransportRecoveryPgTest test
```

测试结束只停止自身HTTP服务器、线程并清理专用tenant。既有课堂应用、历史资料及UNKNOWN证据不变。

相关十类回归 `ModelTransportRecoveryPgTest,DashScopeAuthorizationTest,StreamBudgetPgTest,StreamBudgetPoolPgTest,RoutedStreamBudgetPgTest,StreamingResearchModelTest,StreamingResearchBudgetWiringTest,ResearchFailureClassificationTest,TokenBudgetLedgerPgTest,TenantPeriodBudgetPgTest` 共45项通过，失败0、错误0、跳过0，Maven成功，日志 `target/lesson26-model-transport-regression.log`。其中包含纯Java/mock布线和实际HTTP/PG用例，不能将45项统称为供应商模型调用。

## 边界

这里的HTTP、SSE及PG是真实执行，服务内容和usage数字是协议夹具。没有付费供应商、真实模型质量、外部账单或供应商取消证明；最终业务页面、跨进程崩溃、PG服务故障及运维reconcile另行验收。UNKNOWN仍保守保留，账本与本地handler结束也不证明真实供应商在途资源释放。
