# 固定的第十课旧历史

`ticket-workflow-v1.json` 是 **版本标记引入前** 的 `TicketWorkflowImpl` 完成历史。来源为已提交基线 `b01ea0dbb10d9d7ab96820ae365d78a3992245db` 下运行 `TicketWorkflowTest.completedHistoryReplaysWithoutExecutingActivities` 产生的受控 `TestWorkflowEnvironment` 历史，SDK 为固定 **1.31.0**，随后复制到测试资源并冻结。不是从生产、真实模型或真实业务库导出，也不是测试运行时自动刷新。

导出使用 SDK `WorkflowClient.fetchHistory(...).toJson(true)`：保留完整 `EVENT_TYPE_*` 枚举及原始 base64 Payload；不使用 CLI 展示模式的简称或已解码 payload 替代 SDK 原始格式。

冻结前仅将所有 `identity` 字段替换为 `lesson10-synthetic-worker`，避免泄漏本机主机名/PID。未更改事件顺序、Activity 名称、操作 ID、绝对截止或业务回执。全部 payload 已解码检查，只含合成 `operation-1` / `ticket-1`、受控示例标题和描述，没有连接地址、凭据或个人数据。

- 文件 SHA256：`c233f00b8fb3f5903fba19d8562beb0e2c153404dc9ca0ae910249e360cc7fdb`。
- fixture 不包含 `Version` 标记，也不包含 `ReviewDraft` Activity。
- `.gitattributes` 固定该 JSON 为 LF；完整性测试校验原始文件摘要，防止 Windows checkout 换行或意外覆盖导致“旧历史”被新执行替换。
- UUID、时间戳和 operationId 保留合成历史的原值；它们是历史一致性的一部分，不依据测试当天时间重写。

需要新的历史样本时，增加另一个文件并注明来源，不覆盖这个旧样本。此 fixture 证明本次确定的结构变化能兼容旧历史，不能证明任意未来改动、任意历史或生产升级都兼容。
