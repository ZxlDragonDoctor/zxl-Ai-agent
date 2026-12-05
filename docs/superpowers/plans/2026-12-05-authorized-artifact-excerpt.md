# 第18课授权摘录产物实施计划

> Use subagent-driven development for the independent storage, runtime and UI responsibilities; keep one integrated acceptance boundary.

**Goal:** 在统一对话中，以真实actor/run创建受控输入，经独立隔离控制服务生成结果产物，每次读取重新授权；取消、撤权、重复或迟到不能发布新结果。

**Architecture:** PG小文本产物与owner/配额/执行同事务；独立Java runtime控制服务持单次调用票据和Docker控制能力，无凭据容器只收文本。受信Python桥在实际排队后发阶段事件、派发前等待Java当前授权GO。主应用不持Docker socket。SSE和历史只保留结果元数据，正文由当前授权GET读取。

**Tech Stack:** Java17/Spring Boot、PostgreSQL16、现有ServiceCallAuthorizer、固定Docker/Python摘录器、Vue统一AgentChat。

## 已授权设计的具体化

- 仓储：artifact/ControlledArtifactService及repo/domain，V10显式迁移，subject/tenant字节和条数配额、TTL/删除/过期受控回收、一次execution及输出幂等。沿已有AuthorizationService.sqlGate同连接事务，不重复PG门。
- 权限：artifact.create及显式artifact Own映射，新增读取/删除入口。不能把当前未知动作默认拒绝错误描述成已有artifact越权。
- 执行：独立artifact/runtime/ArtifactRuntimeWorker和进程监督；V11持久dispatch claim禁止重启后用新票据二次派发。初始ticket绑定请求，排队结束READY时再次授权，GO短管道写不持PG锁等远端。
- 协议：内部POST /internal/artifact-executions，固定execution/run/input/SHA/cancelSecret/budget字段；NDJSON QUEUED/DISPATCHED/RESULT/FAILED。清理capability只能停止匹配任务，撤权后仍可清理，不能读结果。
- 桥：artifact_bridge.py仅host INIT/GO/CANCEL/EOF与固定launcher相接；worker无会话、PG、票据或模型凭据。原run_excerpt CLI契约保持。
- 运行取消：BaseAgent本地signal gate与关闭信号同锁；持久化local gate包完整SQL事务/commit，定义先准入者先完成，避免PG锁后等待本地锁。取消先准入则不保存，已完成再取消不伪称回滚。
- 页面：新Provider类型isolated-excerpt复用统一页；工具artifact__excerpt_v1只返回元数据，当前授权读取/下载/删除在同一工具结果卡内完成，不修改个人学习状态。
- 资源前置：固定锁条带与受控SQLite文件空间包络、策略持久校验，未知/活跃记录不可GC；旧锁布局明确离线迁移边界。不把逻辑字节包络当操作系统总盘硬配额。

## 执行与证据

- [ ] 前置quota/GC先行为red，再保留原生命周期回归和跨进程/SQLite FULL/未知记录测试。
- [ ] 仓储合同先red；真实PG同事务回滚、权限/跨run、撤权、并发幂等、配额、有效期/删除/回收；新专用测试库，不迁移旧demo。
- [ ] 独立worker/桥和client分别验证票据、请求绑定、排队撤权、取消、EOF、重复claim、清理未确认、迟到拒绝；模型调用为零。
- [ ] Provider/Controller/本地取消门与统一页先补必要回归，隔离干净源码构建，保护所有用户dirty文件。
- [ ] 启动独立acceptance PG、main和runtime控制服务，实际Docker、PG迁移/事务/并发/服务重启分项证据；无引擎/无服务必须失败关闭，无宿主摘录fallback。
- [ ] 逐按钮/状态截图：排队、完成、当前读取、删除、会话/主体切换、取消及迟到；图谱双语内容/节点关系/阅读卡/语言切换，保留笔记和掌握状态。
- [ ] 按权限存储、运行控制、适配入口、前端、课程证据分别提交及push，检查远程CI。

该单元不替代第18课全部文件挂载/链接/canary和54例独立注入矩阵，也不把隔离实验称为任意代码沙箱。生产容器交付继续由第24课覆盖，实际本批部署版本/限制如实记录。

2026-12-05本地取消门增量：BaseAgent.localExecutionBoundary与所有输出关闭信号共用本地monitor，不把ActorBoundary传进仓储。新增3用例先因缺API实际编译失败；隔离基线加入精确BaseAgent/新测试后，4类37项（含原发布和PreparedStream回归）全部通过，日志target/lesson18-local-gate-green.log。它证明本地短操作的先准入者先完成，不代表产物整链或任意取消时刻均能回滚已提交事务。
