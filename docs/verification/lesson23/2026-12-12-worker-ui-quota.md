# Worker预算额度拒绝：页面与独立账本证据

隔离验收继续使用[正常阶段](2026-12-12-worker-ui-normal.md)的同一1ba9fb6 JAR与PG。主机重启后原进程均已不存在，保留原容器和全部数据，使用新日志/PID文件恢复模型、预览、主服务和Worker；没有依据旧PID杀进程。主服务与Worker部署策略同时将run-call-limit改为1，其他额度不变；未修改任何已存在账户的额度或结算。

对比正常阶段6次HTTPS固定模型请求，额度拒绝阶段两次业务请求只新增2次生成，judge仍为3次，总计8次（生成5、judge3）。两个新账户分别为3b0fce13-cf69-4441-b626-fb5af722f010和d02cd3f3-e005-4462-ab64-43cc02384d67，各call_limit=1、accepted_calls=1、spent_tokens=5、reserved_tokens=0；已有三账户仍各2次/10 tokens/预留0。全部8笔调用均SETTLED、actual=5。生成已完成的合成usage仍结算，裁判没有派发；拒绝不回退成无依据回答，也不退还已观察的费用。

页面证据见[逐状态记录](../../images/lesson23-worker-budget-ui-2026-12-11/README.md)。独立预览显示SERVICE_FAILURE且无claims；既有契约允许HTTP200承载该业务失败，不能把200当作模型回答成功。首预览脚本误预期503而提前退出，原JSON未保存，不能声称已核查该响应JSON；保留DOM/截图、网络状态和独立PG/模型观察。普通聊天的失败历史与语言/刷新复查另在页面记录中逐项说明。

本轮是正式Worker.main、认证网关、真实PG、专用TLS信任和本地HTTPS确定性模型的业务验收。usage=5来自明确固定夹具，不是供应商账单或语义判断质量。并发租户周期预算、供应商调用及账单对账、持久路由审计等仍未由本组完成，第23课保持进行中。
