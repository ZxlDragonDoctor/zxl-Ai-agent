# 第23课：执行绑定与签票的拒绝审计

本单元修复底层`ServiceCallAuthorizer`的两个预期拒绝路径，不修改Worker过滤器、客户端、模型预算或公共DTO。

真实PG用例先将当前主体拥有的run资源设为非ACTIVE，再分别调用`bindOwnedExecution`和`issueForExecution`。两者原本都会返回403，但事务内`requireAllowed`/context.require抛异常，导致刚写入的run.readOwn拒绝审计回滚。新增测试先复现两项失败：审计计数预期增加1，实际仍为0，日志`target/execution-issue-audit-red.log`。

修复将绑定结果与签票结果显式携带Decision/Validation带出授权事务，提交后再抛预期拒绝。绑定被拒绝时不创建context；签票被拒绝时不生成或插入票据。原消费路径的单次消费及拒绝后不可重放逻辑保持不变。SQL、连接、事务提交等基础设施异常没有被捕获转成预期拒绝，仍遵循数据库事务回滚。没有增加网络操作，也没有改变原授权锁顺序。

测试使用HEAD `3299ba2e7f0a1da359abe488791de13891b82171` ZIP归档加本批两份源码，未带入其他工作区改动。专用PG只接受本地15497/lesson18_artifacts或显式GitHub CI专库，不使用内存替代，不跳过。

修后组合48项全部通过，0失败/错误/跳过，日志`target/execution-issue-audit-green.log`（2026-12-11 23:12:19，BUILD SUCCESS）。包括新增2项、原执行context/消费拒绝/并发及授权/MCP协议传输相关回归；六份Surefire XML合计48项，工作区两份源码与测试快照摘要一致。新增断言分别确认403、run.readOwn拒绝审计增加1，且不新建context/不发出票据。

本单元不证明真实模型计费、Worker装配全链或页面业务验收，也不修改个人学习掌握状态。
