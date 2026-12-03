# 第27课：受控模型审批实验页面验收

本组证据来自独立克隆PG与固定a0a97d7正式服务。模型建议、usage和向量使用本机fixture，不替代真实供应商或语义检索质量验收。

| 文件 | 操作与结果 |
| --- | --- |
| 01-pending-review.png | 甲审批员打开PENDING提案 |
| 02-rejected-no-execute-button.png | 点击驳回后REJECTED，页面无执行按钮 |
| 03-rejected-en.png | 驳回状态切换英文 |
| 04-b-pending.png | 乙审批员打开独立PENDING提案 |
| 05-b-approved-before-logout.png | 点击批准后APPROVED/version2 |
| 06-b-logout-requires-login.png | 点击退出204后回到受限登录界面 |

甲驳回后，同一浏览器会话协议execute返回409 APPROVAL_NOT_GRANTED。乙实际出站logout请求的原Cookie/CSRF被留存，再用该凭据协议重放execute返回401 UNAUTHENTICATED；不声称凭据已在服务端撤销前持久化。错误码见[甲HTTP回执](a-ui-observation.json)与[乙HTTP回执](b-ui-observation.json)，不由截图独自证明，也不声称页面按钮能发送任意协议参数。

[独立PG审计](pg-audit-sanitized.json)确认甲REJECTED、乙APPROVED/version2、两个新operation均0工单；乙原credential_hash对应的session正是审批reviewer_session且已撤销。克隆与源库旧工单快照均和实验前相同；不能据此证明源库每张表都从未变化。

[受控计数](fixture-counts-sanitized.json)为selection2、answer2、judge0、embedding2，后续关键词流程没有增加embedding次数；较早3次profile失败保留，不计入成功。judge0不能证明模型裁判已验收。

[双Shell只读核验](runtime-shells-sanitized.json)在Windows PowerShell 5与PowerShell 7均通过。时间戳修复处理JSON反序列化得到DateTime和ISO字符串两种情况，避免UTC信息被转换丢失。端口归属枚举不可用，不将进程/产物与TCP健康检查说成独立证明listener归属。

本轮业务动作由浏览器及其协议请求完成；finish-controlled-lab.mjs仅作语法检查，未执行，不能将实际结果归因于该CLI。公共JSON按字段白名单脱敏，原Cookie、CSRF、会话ID和运行配置仅留target。
