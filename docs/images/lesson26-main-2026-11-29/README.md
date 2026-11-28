# 第26课：主应用重启后的终态历史恢复

2026-11-29，固定源码0f25ac2及同一干净JAR（SHA256 62164fe47885910422bf56ae265037cd17d2e87473c66d57f7fa75f0fa8d45ec）。本批只停止核对过身份、端口和JAR摘要的主应用，旧PID6720，新PID19492；Worker、MCP与PG保持运行。记录来自当时控制过程，terminal-observation.json不独立证明进程身份。

## 操作与实际结果

1. A登录后用已提交的recovery-snapshot工具保存既有completed运行的终态、序号及结果SHA256；没有创建新模型请求。
2. 停止本批主进程，认证详情请求实际返回RECOVERY_HTTP_FAILED。
3. 同JAR、原数据库及会话存储重启，原会话直接读回同一run。序号7未倒退，结果摘要和completed终态均保持；见terminal-observation.json。
4. 用两个全新浏览器上下文分别登录A/B，各自运行列表恰有自己的既有运行，互不可见；点击运行显示最终回答，截图28-compensation-a/b-own-completed.png。
5. 两账号分别点击刷新运行、切英文，最终回答仍显示，截图29-compensation-a/b-english-refresh.png。浏览器流程退出码0。

## 范围

页面明确提示当前仅为已保存快照、本进程没有该运行任务；这符合预期。以上验证旧终态持久化及租户历史可见性，没有证明在途任务续跑、供应商取消、新请求模型质量、全部故障恢复或生产SLA。没有重建数据库、改预算或修改个人学习进度。独立PG核对另行记录，不能把API摘要当独立数据库证明。

独立只读PG核对见 terminal-pg-observation.json：latest pointer、事件序号、快照序号和最大事件序号均7，7条持久事件，completed及结果摘要与重启前后API一致。摘要遵循UTF8(JSON.stringify(result或null))契约，并非裸正文SHA。该核对没有输出正文或修改数据。

课程同步验收：01/02分别为中文与英文第26课阅读卡，03切换2D后源码入口仍存在，04打开第27课完整任务入口。图谱37项测试通过、生产构建成功（既有大分块警告仍存在）；页面预览使用工作区构建，不冒充固定0f25ac2正式业务产物。

