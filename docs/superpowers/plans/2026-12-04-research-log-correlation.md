# 研究模型日志关联补齐计划

> **For agentic workers:** Use subagent-driven-development to implement the scoped changes and verify each boundary.

**Goal:** 正式 Research / Skill 的研究模型日志能够归属到可信运行，线程复用、失败与取消不会串用运行ID。

**Architecture:** `ScopedResearchFactory` 持有Java传入的runId，创建runner时绑定仅用于诊断的身份。`ResearchRunner` 在run作用域设置规范诊断键，在线程池提交边界捕获白名单，在工作线程退出时恢复原上下文。保留现有ModelGate、授权、预算、取消和发布顺序；MDC从不参与授权。多Agent已有ExecutionRuntime作用域继续有效。

**Tech Stack:** Java17、SLF4J/Logback、JUnit5、现有有界线程池。

## 根因与范围

正式会话把runId保存在BaseAgent字段，却没有在异步调用线程设置MDC；ResearchRunner又把模型提交到独立MODELS线程池。因此仅给线程池复制入口MDC仍可能复制空值。多Agent在ModelGate里的ExecutionRuntime已有单独临时MDC，不能以这条路径的通过代表普通Skill入口。

本批不修改用户脏文件，不修改BaseAgent/ExecutionRuntime的通用行为，不增加模型重试，不声称修复W3C trace或供应商网络根因。

## 任务

- [x] 子Agent先补能在旧代码下断言失败的日志测试；覆盖可信run覆盖伪造值、规范UUID、并发A/B、下一次空上下文、异常和取消的恢复。
- [x] 实现窄范围诊断作用域与提交边界传递，仅允许agentRunId/agentTaskId；不复制凭据、actor、问题或完整MDC到模型线程。
- [x] 默认文本日志没有MDC布局时，研究handoff、阶段失败及模型失败消息仍显式带规范run/task；检查formattedMessage，不只检查Logback事件MDC。
- [x] 用真正Logback事件观察模型线程，而非仅断言新辅助方法；父任务独立审查和相关回归。
- [x] 更新第21课、交付边界及双语知识图谱；实际操作阅读卡、筛选、关系、语言切换并截图。
- [x] 分别记录自动测试、受控HTTP、真实供应商和页面证据；没有执行的项明确标注，不重新分类旧失败。
- [x] 按职责细粒度提交并推送，核实远程检查；保留个人学习状态与用户其他工作区修改。

执行记录：后端13f2782；父任务143项（PG16）、图谱37项/构建和逐状态截图通过。一次真实新甲v5三调用日志关联及审批/1单/回执通过；原失败、22份旧会话及UNKNOWN保留。细节见docs/learning/21-research-log-correlation.md；提交推送由当前批次Git记录及远程检查补充。
