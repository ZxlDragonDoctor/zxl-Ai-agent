# 第26课：进程故障后预算预留不能自动退款

客户端等待结束、应用进程结束和供应商请求结束是三个事实。若应用已dispatch但还未得到可信用量，重启后不能把原预留当作空闲预算，否则可能重复请求和超支。

## 现有语义与新增覆盖

`TokenBudgetLedger` 以真实PG保存账户与调用状态，同时更新运行账户和创建日绑定的租户周期账户。`DISPATCHED` 保留预留；`UNKNOWN` 是保守终态，仍保留预留。只有未发送的 `RESERVED` 可以release；`DISPATCHED` 可以用显式可信用量settle。`UNKNOWN` 不能直接settle、release或重新dispatch，独立运维reconciliation流程尚未实现，本课不擅自放开状态机。

此前测试验证同一JVM内新建数据库对象重读及周期状态；本次新增 `TokenBudgetProcessRecoveryPgTest`，验证真实子JVM被结束后由另一个新JVM恢复读取。它补验现有实现，不预设一定存在生产bug。

## 两个实际进程实验

父测试创建专用tenant。producer JVM使用生产预算工厂绑定固定创建日，预留80，dispatch；第二场景再记录UNKNOWN。每个操作均真实PG提交，确认持久状态后才写ready文件。父看到ready后，只强制结束它自己创建的producer并等待退出，再启动PID不同的consumer JVM。

consumer重建生产工厂/账本，确认原运行和原周期仍reserved80、spent0、acceptedCalls1。旧运行或同周期新运行尝试新增21均被拒绝，且拒绝不改变原账本、不占新运行调用次数。该例首先触发共享周期门槛，未将它误称为单独运行额度错误。

- DISPATCHED场景：同一call再次dispatch返回false；明确受控用量40执行settle，同值重放不重复扣账，改值重放拒绝。运行与周期释放预留并记录spent40，此后新运行才能预留剩余60；未dispatch的新预留可正常release。
- UNKNOWN场景：release、settle和重新dispatch均拒绝；运行与周期的80预留、0支出、1调用保持不变。

每个测试有独立随机tenant及临时marker，结束等待并清理自有子进程和测试数据库夹具。旧真实运行组、供应商请求与前课账本不动。测试不发送模型、embedding或其他供应商请求，40 token是受控夹具数字，不是真实供应商用量或账单调账。

## 运行方式与证据边界

显式配置专用PostgreSQL后执行：

```powershell
.\mvnw.cmd -o -B -ntp -Dtest=TokenBudgetProcessRecoveryPgTest test
```

本地专用库 `lesson26_budget_recovery`，PG/pgvector沿固定教学镜像。首轮及相关回归日志在忽略目录 `target/lesson26-budget-process-*.log`，producer/consumer输出分别保存，不输出供应商凭据或业务正文。

2026-11-29 首轮新增两项直接通过，失败0、错误0、跳过0，属于补验已有正确行为，没有为伪造失败修改状态机。五类真实PG相关回归 `TokenBudgetProcessRecoveryPgTest,TokenBudgetLedgerPgTest,TenantPeriodBudgetPgTest,ScopedModelBudgetFactoryPgTest,RejectedRunBudgetCleanupPgTest` 共17项全部通过，失败0、错误0、跳过0，Maven成功；最终日志 `target/lesson26-budget-process-regression.log`。这些组件/进程测试不等于正式页面或真实模型恢复验收。

这验证的是已提交预留跨应用进程死亡仍保留，不是PG服务器故障、数据库备份恢复或供应商取消验证。ready在commit后，未覆盖在commit返回前发生的网络不确定窗口；UNKNOWN运维reconcile、外部账单核对、崩溃自动分类与审计审批仍为待实现边界。账本预留归零也不证明线程、socket或供应商工作已全部归零。
