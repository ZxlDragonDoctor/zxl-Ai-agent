# 第18课下一单元：授权文本产物边界（实施前盘点）

状态：设计与源码盘点，不是已实现功能。延续用户完成剩余课程的授权；本单元的测试、真实依赖、页面和图谱须在工程落地后分别验收。

## 为什么下一步需要Java业务边界

固定Docker摘录实验已能限制进程和资源，但它没有企业主体、产物归属或授权下载。普通调用方也不能因此得到Docker控制能力。主应用保持无Docker socket，独立受信控制服务负责调用固定launcher；无凭据的容器worker只收文本、返回有界JSON。

首版建议把小文本作为PG bytea产物保存：Java产生artifact UUID，绑定tenant/owner/run、用途、摘要、字节数、状态和有效期。先实现小文本闭环，不增加宿主任意路径、镜像、命令、挂载或外发地址。没有路径入口不等于已经证明未来文件挂载的symlink/junction/TOCTOU安全。

## 已读源码的复用点与前置条件

- security/AuthorizationService.java已有当前会话/成员/撤销、审计及resource_owner归属检查。当前未知动作已拒绝。未来新增artifact.readOwn时必须扩展显式动作到资源类型映射：现有Own分支仅区分conversation与run，不能只把新动作加白名单。此为扩展前置条件，不是当前已存在artifact越权入口。
- artifact内容与归属必须同一PG事务提交，失败回滚后不能留下“有内容无owner”或反向残留。授权决策、配额和持久化需设计同连接事务边界，不能机械套用gateAll回调后再开启重复授权事务。
- security/ServiceCallAuthorizer.java的audience/action/请求摘要/短期单次票据及消费时重新授权可复用；knowledge/gateway/ScopedKnowledgeClient.java和knowledge/scoped/WorkerRequestContract.java可参考固定目标和有界协议，不复用knowledge权限名充当artifact授权。
- tools/model/ToolData.FileArtifact(path,sizeBytes)只是旧宿主路径结果，运行报告存储也不是授权产物仓库。未知EndpointPolicy路径目前默认阻断，新入口应显式审查。
- resource_owner的ACTIVE描述归属，不应擅自当作业务run仍在执行。发布前必须使用实际执行控制权威复核取消/终态。

## 完整功能单元的闭环

1. 当前认证actor在实际受控运行上下文内创建输入产物；正文固定UTF-8、最多8KiB，元数据与owner/run归属原子保存。
2. 提供input artifact ID申请摘录。Java复核同主体、同租户、同run、用途、摘要、状态和有效期；“同一人拥有两个run”也不能跨run投递。
3. 服务端创建内部执行ID与绑定输入摘要的票据，独立控制服务验证、领取有限名额；worker不接收PG、会话或内部票据凭据。
4. 返回内容经长度、类型、执行ID/摘要复核，在当前授权与运行状态通过后原子保存结果artifact；清理未确认、撤权、取消、超时和迟到回调不能生成可读结果。
5. 读取时重新授权artifact和所属run，只返回受控文本/下载名，不暴露宿主路径、票据或原始异常。统一对话入口展示输入、排队、完成、取消、授权读取，不新建每类Agent独立页面。

## 必须验证的边界

- 真实PG：内容/owner/run关联原子性、回滚、重启、有效期/删除状态；重复完成只产生一个结果。
- 主体与运行：同租户他人、跨租户、伪造run、他人artifact、同主体另run均在投递前拒绝，实际worker启动计数为零。
- 撤权时序：排队后撤权不启动；完成但保存前撤权不发布；保存后撤权不能读取。
- 并发/迟到：双运行结果不串，取消甲不影响乙；旧回调、重复/过期票据、未确认清理不能发布成功。
- 输入与路径：空/非法UTF-8/超限/假MIME及路径类字段不能进入宿主文件API；首版不接受路径。完整文件替换/canary矩阵仍需后续独立实测。
- 实际隔离：经独立控制服务跑真实Linux Docker，检查无凭据/挂载/网络、原worker停止与回收；服务/引擎不可用失败关闭，无宿主摘录回退。
- 资源前置：先补runtime锁元数据GC/磁盘配额；PG产物也需单条、主体/租户总量及保留期限，单输入8KiB不等于总磁盘受限。create ACK未知保持隔离，不以空列表自动退款。
- 页面逐状态截图覆盖主体/会话切换、取消和迟到结果，保留用户个人笔记/掌握状态。

本设计尚未固定URL、迁移版本或新增Provider名；实施时从当前源码和实际执行生命周期确定，不在设计里伪造已存在API或验收记录。
