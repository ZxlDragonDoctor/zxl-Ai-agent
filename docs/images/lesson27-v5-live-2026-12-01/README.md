# 第27课：v5真实模型与审批的分层实测

请求发生于2026-12-01，2026-12-02汇总。固定45a6f6a干净JAR/dist，本地三角色，原PG/资料/历史保留；仅核对身份后重启本批main，worker/MCP不动。将thinkingEnabled设false以对齐已发布环境，仍使用原30000ms Skill预算、同模型/权限/检索代码；新旧样本还存在源码与运行时差异，不能将耗时变化归因为单因素实验。线上未改变。

04-a模型选择和回答传输均完成，但VERIFY_ADVISE后FAILED/SKILL_EXECUTION_FAILED，未发布草稿。这个通用码无法证明具体引用错误，旧结果不回写；安全诊断版另做测试，不能反推本次根因。04-b v5成功并保存真实草稿，工具来自正式MCP、HTTP embedding和PG资料；不是lambda模型夹具。

05乙从保存历史读取草稿→06提交待审批→07甲审批员跨租户查看404→08独立乙审批员审阅→09批准→10执行→11同回执重放。每阶段独立psql按本次operationId查工单：草稿0、PENDING0、APPROVED0、执行1、重放1，见approval-b-observation.json。来源脚本复用了v4用例，记录标签已按持久snapshot.definition.version=v5核正，未更改服务端结果。页面顶部版本是下一请求选择值，实际执行版以已保存运行快照为准。

独立PG再次核对同ID资料原文hash不同、1024维向量，乙引用中的chunkId属于乙当前revision且文本与原文一致；不是仅检查回答未包含外租户标记。最初错误地把渲染来源里的chunkId当revisionId断言失败，核对ResearchRunner渲染契约后改为chunk→revision→原文关联检查，未改被测程序或删除失败运行。

失败的甲本次2个模型call均SETTLED，已知用量991、预留0；失败不退款。乙2个call也SETTLED。与旧观测逐个比较，所有旧账本账户完全一致，旧UNKNOWN预留保留。数字为供应商响应报告，不是独立账单。result-and-budget-check.json记录断言，independent-pg-observation.json含旧/新账户以保留历史，不能把不同源码的结果拼成一次全通过。

本目录只有乙v5闭环成功，甲失败原因尚未确认；不是完整双租户、质量留出集、线上供应商或全故障矩阵通过。无个人学习状态变更。
