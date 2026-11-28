# 第26课：在途PG连接故障、事务回滚与同池恢复

第17课已实际通过专用转发模拟提交前的数据库断连并验证页面拒绝；其文档明确未覆盖在途事务。本单元补充真实PG连接被终止后，生产连接池能否拒绝失败、保留旧数据并继续处理新账本写入。

## 实际测试路径

新增 `SecurityDatabaseConnectionRecoveryPgTest` 使用生产 `SecurityDatabase.pooled(..., maximum=1, acquireTimeoutMs=1000)` 和同一个 `TokenBudgetLedger` 对象。测试数据库为独立 `lesson26_connection_recovery`，每次生成专属tenant及唯一会话标记。

1. 建立已提交旧账户，额度100，预留/支出/调用数均0。
2. 在池内事务设置唯一application_name并读取backend PID，未提交地将旧额度改为1、再插入partial账户；latch在两项SQL实际执行后暂停。
3. 独立管理员连接只匹配该精确PID、当前数据库、唯一会话标记及 `idle in transaction` 状态，执行 `pg_terminate_backend`。不按数据库批量结束连接，不停止共享容器，不杀任意闲置池连接。
4. 释放事务继续执行真实SQL，确认返回 `AUTHORITY_UNAVAILABLE` / 503，业务回调仅执行一次。失败不能被自动重试成成功。
5. 独立物理连接核对PG旧额度仍100，无partial账户，计数全0，说明未提交修改已由服务器回滚。
6. 复用原SecurityDatabase池和原ledger，确认新backend PID，读回旧记录并完成新reserve20、dispatch、受控settle7；独立连接核对SETTLED与actual7。

这里终止的是仍有未提交业务修改的数据库session，不是杀idle连接后依靠池透明替换来冒称请求失败。测试证明失败连接没有继续完成原业务，同池之后使用新backend；与已有回滚失败必须淘汰且不得autoCommit的单元测试相互补充，不把它描述为独立统计了驱动内部的淘汰方法调用次数。新连接不重试原失败事务，也不修改已提交历史审计。7 token是受控记账夹具，不是供应商真实账单。

## 执行记录

显式配置专用PG后运行：

```powershell
.\mvnw.cmd -o -B -ntp -Dtest=SecurityDatabaseConnectionRecoveryPgTest test
```

2026-11-29首轮1项通过，失败0、错误0、跳过0，Maven成功，日志 `target/lesson26-pg-connection-first.log`。已有生产实现直接通过，因此本次新增恢复覆盖，没有虚构bug或改动数据库池的生产语义。测试结束只清理自有tenant、线程及连接，保留旧课堂运行组、库和故障证据。

相关六类回归 `SecurityDatabaseConnectionRecoveryPgTest,SecurityDatabasePoolPgTest,TokenBudgetLedgerPgTest,TenantPeriodBudgetPgTest,ScopedModelBudgetFactoryPgTest,RejectedRunBudgetCleanupPgTest` 共21项通过，失败0、错误0、跳过0，Maven成功，日志 `target/lesson26-pg-connection-regression.log`。其中池内回滚失败方法级断言仍是mock夹具，不能把21项全部当作真实故障注入次数。

## 边界

这是数据库连接故障，不是PG服务器停机、网络分区、崩溃恢复或主备切换。生产池、SQL事务及账本确实参与，但未经过完整HTTP主服务/Worker请求，不以池级证据替代页面演练。本单元没有模型/embedding请求，不证明供应商取消或线程/socket全归零；已提交但客户端未收到确认的commit不确定窗口仍需独立验证。
