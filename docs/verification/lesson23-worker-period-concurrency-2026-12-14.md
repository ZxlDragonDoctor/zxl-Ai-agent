# 第23课：跨运行的租户日调用额度并发验收

新增WorkerAnswerPeriodConcurrencyPgTest，仅增加测试和此证据，不改生产预算机制或既有测试。真实ScopedKnowledgeFactory、HttpAnswerModel、专用PostgreSQL账本参与执行；模型为loopback固定HTTP，不是供应商、语义裁判或账单证明。本组直接使用正式factory，不重复宣称Worker.main或Servlet环境启动验收。

账期策略时钟固定UTC 2026-12-14；execution权限和原deadline仍使用系统时钟。每运行100 tokens、4次调用、每次预留10 tokens，租户日1000 tokens；专项只把periodCalls设为1或2。每次受控HTTP响应usage=3+2=5，固定一个引用claim，所以正常回答需要generation和judge两次。

## 实际并发与账本

同租户两个不同且受当前主体拥有的execution，由两个caller线程通过start latch同时进入正式factory。HTTP server用独立线程池，模型响应被release latch扣留；等待和网络不持有PG权限门。所有latch在finally释放，future有界等待、取消并检查结束后才清理。HTTP handler的Throwable保存到AtomicReference，由测试线程重新抛出，不能在server线程静默丢失。

| 日调用限额及阶段 | 租户 | run账户数 | accepted_calls：run总和/日账本 | reserved tokens：run总和/日账本 | SETTLED / DISPATCHED | spent tokens：run总和/日账本 | 本场景累计HTTP |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1：winner HTTP扣留、loser已拒绝结束 | A | 2 | 1 / 1 | 10 / 10 | 0 / 1 | 0 / 0 | generation 1、judge 0 |
| 1：释放后 | A | 2 | 1 / 1 | 0 / 0 | 1 / 0 | 5 / 5 | generation 1、judge 0 |
| 2：两个generation HTTP均扣留 | A | 2 | 2 / 2 | 20 / 20 | 0 / 2 | 0 / 0 | generation 2、judge 0 |
| 2：释放后，两次judge均未派发 | A | 2 | 2 / 2 | 0 / 0 | 2 / 0 | 10 / 10 | generation 2、judge 0 |
| 2：另一租户完成正常回答 | B | 1 | 2 / 2 | 0 / 0 | 2 / 0 | 10 / 10 | 全场景累计generation 3、judge 1 |

限额1时，先观察到winner HTTP进入，再确认另一个future已经返回SERVICE_FAILURE，而winner仍被扣留；不是顺序运行冒充竞争。限额2时两个HTTP同时在途，future尚未完成，再查询在途PG状态。所有拒绝回答均无claims/evidence。另一租户B新增generation、judge各1并ANSWERED，A的原日账本逐字段不变。两个run账户均绑定同一固定UTC账期，不能通过新run逃避已耗尽的日额度。全部观察中的其他调用状态计数为0。

原始脱敏数值从通过测试的Surefire system-out提取为[观察记录](lesson23-worker-period-concurrency-2026-12-14.json)，不含主体、凭据或正文；HTTP计数为每场景累计，不能把B行的累计generation 3误说成B独自调用3次。

B租户是在A租户的两个运行都结束、账本已结算后顺序执行的。此组没有让A/B两租户同时在途，也没有对periodTokens=1000做压力或竞争验证；该值在这里仅是保持不成为限制因素的部署策略。不能将跨租户顺序隔离结果写成跨租户同时并发或token容量压力验收。

## 红绿与范围

未接线时startModel明确抛UnsupportedOperationException，2项报错，target/worker-period-red.log。这是新夹具接线前的失败，不是复现生产预算缺陷。真实接线后2项通过；随后补handler错误传播、future终止和脱敏在途观察，再组合回归：新并发2、WorkerAnswerBudgetPgTest 11、WorkerAnswerServletPgTest 8、TenantPeriodBudgetPgTest 3、ScopedModelBudgetFactoryPgTest 1，共25项，零失败/错误/跳过，BUILD SUCCESS，target/worker-period-final.log（2026-12-14 00:13:50 +08:00）。五份XML、当前新源码与测试快照的SHA256已核对；固定基线及摘要见JSON。

java-test-inventory --check通过：源文件库存228、CI默认收录218、既有manual10，不增加排除项。库存计数不等于执行了218个测试类。启动前发现Docker引擎不可用，仅Hidden恢复既有Desktop，并核实lesson24-ci-pg原绑定127.0.0.1:15497后启动原容器；PG就绪再测试。未重建或清库，未触碰18745页面/供应商试验库。

这里验证两个受控并发交错及跨租户调用额度，不是压力基线、长期公平性、UTC换日、供应商账单或全部模型成本覆盖；embedding/reranker仍为demo/rule。完整Enterprise CI结果由父任务单独核查，不能由本组25项替代。
