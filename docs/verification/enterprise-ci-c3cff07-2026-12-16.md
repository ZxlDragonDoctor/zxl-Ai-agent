# MCP 来源采集提交的 CI 执行证据

被测源码：`c3cff07aaafee33711086e9d4d158c0ad43ddd6b`。

[Actions 运行 49582284101](https://github.com/ZxlDragonDoctor/zxl-ai-agent/actions/runs/49582284101) 的任务状态和实际步骤结果须分别阅读：Java job 最终为 `cancelled`，不能称该提交全流程 CI 绿。读取 jobs API 时，Java 测试、打包、计数及产物上传步骤均为 success，取消发生在收尾阶段；具体取消原因未证实。

| 范围 | 从对应任务日志核对的结果 |
| --- | --- |
| Java，job 152676697802 | 1113 项，失败 0、错误 0、跳过 0；`BUILD SUCCESS`，2026-12-15 16:04:46 UTC（北京时间 12 月 16 日 00:04:46） |
| Python 评估契约，同一 Java job | 48 项，`OK`，8.405 秒 |
| 交付工具，job 152676698630 | 163 项通过，失败/跳过 0 |
| 前端，同一 frontend job | 133 项通过，失败/跳过 0；生产构建通过，4.37 秒；job success |

工作流使用真实 PostgreSQL 和构建的摘录容器；不包含真实供应商评估或完整主应用→测试 MCP main→Worker→Python 的单次采集。日志中的若干权限、约束及合成清理失败是测试执行输出，不能只搜索 ERROR 就归类为整个任务失败；本表以 Surefire 汇总及步骤终态为准。

后续 `11a1a5b` 新增的独立 main 日期库保护不在该 SHA 的 1113 项内。它另有本地干净归档 Guard 4 项加 Profile 1 项复测记录，见 [MCP 来源接线验收](lesson18-mcp-source-adapter-2026-12-14.md)。不把两版结果拼成同版全量验收。线上仍是已记录的 `6940f08` 前端发布，此处 CI 不表示自动部署。
