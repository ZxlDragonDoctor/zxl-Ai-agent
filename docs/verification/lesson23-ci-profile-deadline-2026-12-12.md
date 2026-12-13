# 第23课：CI测试配置隔离与期限断言修复

对应[Enterprise CI运行48813884706](https://github.com/ZxlDragonDoctor/zxl-Ai-agent/actions/runs/48813884706)中Java作业150084448669的两项失败。本单元只修改测试，不放宽生产期限，也不涉及其他Provider失败或前端改动。

## 默认扫描为什么错误加载MVC

WorkerAnswerServletPgTest内的静态Mvc测试配置带@Configuration及@EnableWebMvc，却没有profile限制。KnowledgeProfileTest真实扫描knowledge包时也发现该配置，引入DelegatingWebMvcConfiguration；普通非Web容器没有ServletContext，因此resourceHandlerMapping创建失败。

为该配置添加专属profile `lesson23-worker-answer-servlet-test`，只在Servlet夹具中与 `lesson17-worker` 一起显式启用。原KnowledgeProfileTest的真实默认扫描及“无KnowledgeDatabase/教学Controller”断言保持不变；原Servlet的8项真实HTTP测试继续运行，未用禁用测试或移除扫描掩盖问题。

## 过期期限不能返回业务结果

生产AnswerService此前已加强发布前原deadline检查。旧modelIgnoringBudgetCannotHoldCallerForever仍要求超时后返回SERVICE_FAILURE DTO；超期后允许发布任何DTO与新的严格期限契约冲突，实际抛出DEADLINE_EXCEEDED是预期拒绝行为。

保留原600ms执行期限和调用方小于1500ms的界限，改为断言准确的DEADLINE_EXCEEDED异常。用8秒latch替代固定短sleep，确认实际进入generation，而不是检索超时导致假通过；另检查待执行模型收到中断并在1秒内退出，释放有界executor。2秒外层测试期限和finally释放latch防止失败时残留测试任务。未改生产deadline或降低原时间要求。

## 实际证据与复核

干净基线为05ac06663082712d4d6050a0a4eb696a5fff686f，git archive展开到target/lesson23-ci-profile-clean，仅覆盖上述两份测试。

| 阶段 | 实际结果 | 本地日志 |
| --- | --- | --- |
| 原组合 | profile真实失败No ServletContext；Answer测试同时被已停止的15497专用PG拒绝连接阻断，该项不计契约复现 | target/lesson23-ci-profile-red.log |
| 恢复原PG后单独重跑旧Answer用例 | 1项错误，准确DEADLINE_EXCEEDED | target/lesson23-ci-answer-red.log |
| 修复后组合 | KnowledgeProfileTest 1、完整AnswerPgTest 18、WorkerAnswerServletPgTest 8，共27项，零失败/错误/跳过，BUILD SUCCESS | target/lesson23-ci-profile-green.log |

最终组合完成时间为2026-12-12 13:36:24 +08:00。2026-12-13恢复任务后重新检查终态日志、三份Surefire XML，以及当前两份源码与通过快照的SHA256一致性；本次复核没有重新运行测试，不把历史完成时间改写为今天的新测试。

| 当前源码 | SHA256 |
| --- | --- |
| src/test/java/com/zxl/zxlaiagent/knowledge/answer/AnswerPgTest.java | 5e886a0e2430cda686f1d6027f6f3594c26023cb0afda1bca5afe93914d70dfc |
| src/test/java/com/zxl/zxlaiagent/knowledge/answer/WorkerAnswerServletPgTest.java | 9c6615804c98fe8cded8d6491e58c82460d547dce3868153e2fa2d49a134a5b2 |

仅启动了原有lesson24-ci-pg测试容器，未重建、清除数据库，也未操作18745页面验收库。Servlet模型为loopback固定响应，不是供应商调用。本组27项不代表整个Enterprise CI已通过；其他失败与最新提交仍须完整CI单独确认。未改个人笔记、掌握状态或UI文档。
