# 固定 a0a97d7：正式业务链通过，回答质量未通过

本组使用干净后端 a0a97d7（JAR SHA256 `d744a949cea781e88bacce1c935a83647e822d3a6016d9d27f513aa8d407a6e0`）、前端45a6f6a、本机5232与真实PostgreSQL/pgvector，真实qwen-plus、thinking=false。甲乙各一次显式v5请求，原总预算30000ms；未用更长期限刷绿。此产物尚未包含第三次语义judge。

| 连续页面操作 | 截图（甲、乙各一份）与实际结果 |
| --- | --- |
| 发送原问题，展开执行流程 | `04-*-v5-quality-v2-result.png`，真实MCP返回各自资料、保存建议与草稿 |
| 打开保存的草稿 | `05-*-stored-real-draft.png`，待审批且尚未创建工单 |
| 提交草稿审批 | `06-*-proposal-pending.png`，PENDING |
| 另一租户尝试读取审批 | `07-*-cannot-inspect-*-proposal.png`，404 APPROVAL_NOT_FOUND |
| 独立审批员读取、批准 | `08-*-independent-review.png`、`09-*-approved-before-write.png`，APPROVED但0工单 |
| 执行与再次执行 | `10-*-ticket-created.png`、`11-*-receipt-replayed.png`，创建1条后重放同一回执 |

[甲操作回执](approval-a-observation.json)、[乙操作回执](approval-b-observation.json)记录每阶段工单数0/0/0/1/1；[独立PG核验](independent-pg-observation.json)核对来源原文hash、各自chunk/revision、草稿Java指纹、独立审批员、每次两笔SETTLED与预留归零。原资料及已存在预算账户保持不变，包括旧UNKNOWN；这不是供应商账单核对或全课程矩阵通过。

**回答质量为NOT_PASSED。** 甲写出“已核验身份（用户报告）”，但原问题未报告核验；结尾“无法确认”不抵消前文虚构。乙补了来源未规定的“是/否”勾选模板。技术链路与批准写入不能证明建议正确，测试者的审批也不能追认为质量认可。保留原截图，不修改生成内容。

同产物另一次负例验收见[逐步HTTP](negative-http-steps.json)与[完整性/PG观察](negative-observations.json)。甲唯一新请求因RESEARCH_MODEL_NETWORK_UNAVAILABLE失败，新增UNKNOWN且无提案，拒绝后执行等四项缺失；乙完成未批准执行/错指纹/错版本409、批准后退出204、原Cookie重放401及PG原session撤销确认。完整门complete=false、非零退出；不能用乙通过掩盖甲缺失。网络根因仍未知，旧工单和旧UNKNOWN保留。

后续固定6d0b120增加候选语义门，其实际误放另记于[新产物验收](../lesson27-semantic-gate-live-2026-12-03/README.md)，不覆盖本组历史结果。所有账号为课堂合成数据，凭据未提交。
