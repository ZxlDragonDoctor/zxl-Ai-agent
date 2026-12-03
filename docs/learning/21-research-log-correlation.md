# 第21课补齐：跨线程日志如何找到自己的运行

更新：2026-12-04。本批实现与验证记录在下方独立维护；不改变个人学习掌握状态。

## 从Spring Boot接口理解这个问题

你给一次运行分配了runId，也把它保存在Java对象里，这不代表每条日志都能读到它。SLF4J的MDC是当前线程上的诊断字段；把工作提交到线程池后，工作线程不会自动拿到调用线程的字段。工作线程又会被复用，忘记清理就可能把甲的ID带到乙的日志里。

Spring Boot接口收到请求、创建Agent运行、模型排队、发起HTTP、发布结果是不同边界。这里要解决的是“这条模型计时属于哪个运行”，不是让MDC授予租户权限。权限仍由可信ActorRef、OperationBoundary和数据库当前状态决定。

## 本项目的两处断点

正式会话Provider读取BaseAgent的runId字段，传给ScopedResearchFactory。工厂知道可信运行是谁，却没有给研究日志绑定诊断身份；普通Research和Skill也不经过多Agent的ExecutionRuntime.modelCall。即使只在MODELS提交时复制MDC，仍可能复制空值。

第二处是ResearchRunner.bounded把模型提交到独立有界线程池。模型选择、生成和审核都经过这里。上下文需要在提交时捕获，在执行时设置，并在finally中恢复工作线程原来的值；退出当前run也必须恢复调用线程原来的上下文。

多Agent的ExecutionRuntime已有自己的run/task诊断作用域，本次应保留它。W3C Trace的远程传播是另一套机制，不能用MDC修复声称已验证所有Trace。

## 实现必须满足的约束

1. 从Java工厂的可信runId绑定诊断身份，覆盖外层遗留或伪造的runId；不得从用户问题、历史回复或模型参数取ID。
2. 模型线程只携带agentRunId、agentTaskId白名单，不复制整份MDC或凭据。日志ID使用规范UUID，非法值只记录固定non-uuid；无任务时保留无任务。
3. 提交后调用线程改变自己的上下文，不得改变已排队任务的捕获值。并发任务的模型线程必须分别记录自己的身份。
4. 成功、异常、取消均恢复原值；下一次没有诊断身份的工作不得继承旧ID。恢复整份原上下文，与只跨线程传播白名单是两项不同要求。
5. 日志身份从不改变授权、预算、截止、模型路由、工具参数或用户可见终态。

## 如何验收

测试应观察真实Logback事件及模型线程，覆盖普通Research和Skill创建路径、并发A/B、任务复用、异常和取消；只测试新辅助类不足以证明正式接线。受控HTTP模型证明传输边界，真实供应商调用则另行记录，不能混用。页面应能从知识图谱找到这份说明及源码证据，并保留原有运行和个人进度。

实现落点为ResearchDiagnosticContext、ResearchRunner、ScopedResearchFactory及StreamingResearchModel。工厂绑定仅诊断runId；run作用域和MODELS提交边界使用不可变白名单快照，在finally恢复原完整MDC。研究阶段失败、生成handoff、模型失败三处文本也显式追加规范run/task，默认日志布局没有MDC字段时仍可查找。没有新增模型调用或改变授权、预算和截止。

旧源码先实际出现3项行为断言失败（并发HTTP日志ID为空、伪造入口ID未覆盖、取消工作线程关联缺失），再出现1项格式化消息断言失败。新增5项最终通过；子任务6类40项通过。父任务从已提交基线独立隔离源码，加入精确5个拥有文件，执行29类143项回归，其中真实PG16项，0失败/错误/跳过，2026-12-04 00:54:09+08，日志target/lesson21-correlation-parent.log。所有拥有文件与父任务测试源码逐文件哈希一致。

HTTP测试实际启动本地SSE服务，观察真正DashScopeAgentStreamer的Logback事件：两个caller重叠请求、随后无上下文调用、成功选择/生成/审核三次调用，以及取消与两个工作线程原MDC恢复。工具结果、审核和身份均为夹具；这不是正式MCP、供应商或生产负载证明。真实PG回归使用独立lesson21_correlation数据库，不操作已有演示数据。测试清单192类、CI182类、人工10类只是源码清单，不等于192类均已执行。

集中阅读顺序：先看ResearchModelCorrelationTest的两个重叠HTTP请求，再看ScopedResearchFactory绑定run、ResearchRunner.run作用域和bounded提交包装，最后解释ResearchDiagnosticContext.call为什么保存完整原MDC，却只向新工作传递两项诊断键。使用Java17和项目Maven依赖，可单独复跑无需供应商密钥的控制用例：

```sh
mvn -Dtest=ResearchModelCorrelationTest,ResearchDiagnosticsTest,ExecutionRuntimeIntegrationTest test
```

PG用例还需要按第12课准备真实数据库和LESSON12_DB_URL/USER/PASSWORD，不能把上述无PG命令的通过当作PG验证。

本批图谱163节点、223边、28课的唯一性、端点、路径和先修DAG校验通过；37项图谱测试及隔离前端生产构建通过。实际查看3D知识卡→2D筛选/节点点击→documented-by一跳→中英阅读卡截图，未修改个人笔记或掌握状态。页面验收不代表新后端已部署或所有设备动画性能通过。

新产物13f2782已做一次甲租户真实v5请求：三次模型日志与生成handoff均带同一runId，普通会话taskId为null，3次SETTLED共2041 token、预留归零；原run完成草稿→跨租户404→独立账号批准→1条工单→同回执。助手逐条对照来源未发现旧虚构核验表述。22份旧会话字节、旧账户/调用/审批及UNKNOWN保留，见[实际页面、日志与PG证据](../images/lesson21-correlation-2026-12-04/README.md)。

甲的新成功是本批单例，乙前一成功属于旧91f43f4，不能合并成固定新版本的双租户验收。没有新测真实供应商并发/一般可用率/全量质量集或整套W3C Trace；日志关联控制的并发证明来自本地HTTP测试。旧甲MODEL_ANSWER网络失败及UNKNOWN预留现场保留，修复不能倒推旧日志已有可靠关联或确定旧网络根因。

## 下一课：用关联证据做评估

继续[第22课：Agent评估与持续改进](22-agent-evaluation.md)。先选一个已固定的开发集案例，记录问题与资料版本、模型配置、runId、引用、工具、写入次数、用量和终态；遇到失败沿runId查看选择、生成和审核的时序。将规则通过、语义复核和供应商网络失败分别列出。重复用原失败案例做回归时，保留首败和每次运行，不把开发集重复观察当成独立保留集，也不把终态成功当成答案正确。
