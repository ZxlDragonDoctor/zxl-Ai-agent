# 第 23 课续：角色型 Agent 也必须经过预算准入

2026-12-03 核查正式部署发现：企业入口虽然已开启预算，注册表中的 `love-assistant` 仍调用只带授权边界的 streamer 重载，预算参数为 null。用户选择不同 Agent 类型就能绕开用量准入。旧 `LoveApp` 和 Manus Controller 不在 `EnterpriseAgentApplication` 的扫描范围内，本批修复的是实际可达的角色型 Provider。

## 从可信身份到一次发送

`LoveAssistantProvider` 通过 Spring 注入 `ScopedModelBudgetFactory`，在正式 `create(actor, options)` 中把可信 actor 和工厂绑定到 `ToolCallAgent`。身份不取自提示词、页面参数或模型输出。

协调器 `AgentConversationService` 为新运行生成 UUID，设置 agent 的 runId，注册该 actor 所有的 run 资源，再绑定含 conversation/run 所有权的 `ActorBoundary`。预算工厂不是资源授权器；调用方必须满足这些既有前置条件，不能把任意 UUID 当作已获授权的运行。

`think()` 在预算启用时要求 actor、合法 runId 和已绑定的正式授权边界，缺少上下文就在发送前失败。调用现有 `streamRouted` 时传入预算 Supplier，每次实际发送尝试才调用 `factory.call(actor, runId)`，懒初始化运行及其 UTC 日期周期账户，并建立新调用预留。构造 Provider 或 agent 不会提前消耗预算；备用尝试同样必须取得新的调用预算。

预留和 dispatch 仍使用现有 streamer/ledger 机制，在最终授权订阅 gate 外取数据库连接。最终 gate 只负责获准订阅，不在 ActorBoundary 的 SQL 回调中初始化账本或嵌套取连接，也不持有权限事务等待模型网络响应。取消、UNKNOWN、实际用量结算和有限降级规则沿用原实现。

## 配置与兼容

`application-enterprise.yml` 已将 `agent.usage.enabled` 设为 true；通用配置未显式启用时，工厂策略默认 false。两者不能混写成“正式企业部署默认关闭”。

工厂 disabled 时仍走原来的带授权 streamer；未绑定预算的课堂 `create()` 保留旧行为。绑定 enabled 工厂后缺少正式授权边界不能静默回退为不记账调用。保留角色类型本身，没有靠禁用它绕过预算要求。

## 已验证与尚未验证

- 新增 `LoveUsageWiringTest` 五项：可信 actor/run 的逐次预算、disabled 路径、缺 run、缺最终授权边界、真实 Spring 注入及发送前不预留。
- 五类相关隔离回归共 14 项通过；四类真实 PostgreSQL 回归共 13 项通过，无失败、错误或跳过。
- 父任务另在干净 `a0a97d7` 源码上只叠加本次两个生产类和新测试，独立复跑 Love 五项及 PG 十三项，共 18 项通过；不是全仓或完整供应商业务验收。
- CI 测试库存检查通过，新测试自动归入 CI 的 isolated 类别，没有列入 manual 排除项。

本批没有真实供应商调用、浏览器验收、运行中升级或服务重启；Love 的真实 HTTP 用量结算与页面证据待父任务补验。Worker 的独立 `HttpAnswerModel`（生成与判断）、HTTP embedding、HTTP reranker 仍未接入该预算机制，不得据此声称所有模型入口已覆盖。供应商账单核对、UNKNOWN 运维对账和持久路由审计仍是后续范围。

后续独立实测（2026-12-03）：父任务固定干净6d0b120（含04e62cd）升级本地服务，真实员工在统一页面选择love-assistant并发送介绍请求。真实供应商回复后，独立PG确认一次SETTLED、actual=spent=120、reserved=0，页面及账本见[真实链证据](../images/lesson23-love-budget-live-2026-12-03/README.md)。这更新上段当时待验状态，不覆盖该角色取消/备用路由、其他模型入口或供应商账单。升级前15份会话文件逐字节保留，线上未变化。

定向命令（PG 组需显式提供独立测试数据库环境变量）：

```sh
mvn -o -q '-Dtest=LoveUsageWiringTest,ScopedLoveProviderTest,StreamingResearchBudgetWiringTest,BoundedModelRouterTest,ResearchDispatchBoundaryTest' test
mvn -o -q '-Dtest=StreamBudgetPgTest,StreamBudgetPoolPgTest,RoutedStreamBudgetPgTest,FormalPooledAuthorityTest' test
node scripts/lesson24/java-test-inventory.mjs --check
```

[发送边界与连接池](23-usage-integration.md) · [周期预算及 2114 token 历史实测](23-tenant-period-budget.md) · [整体课程与边界](23-budget-routing-and-fallback.md)
