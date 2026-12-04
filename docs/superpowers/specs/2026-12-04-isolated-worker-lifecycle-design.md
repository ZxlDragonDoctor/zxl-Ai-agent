# 第18课固定摘录worker生命周期

沿用用户已授权的逐课工程实施。目标是补齐现有Docker摘录实验的准入、共享截止、取消、终态和清理，不把本单元等同于整课完成。

## 选择与边界

进程内Semaphore无法限制多个CLI；单独锁文件需要另行实现队列、故障记录和原子状态。选用标准库SQLite作为**受信宿主控制器**的本地状态，原子限制同一控制库内2个active、4个waiting，FIFO。默认位于忽略的target/lesson18-runtime；配置只能由宿主环境给出绝对路径。它不是知识库，不替代PostgreSQL/pgvector或正式Java授权，worker不接触SQLite、Docker socket或服务凭据。

run由宿主生成UUID，容器名为固定前缀加UUID。状态不含正文、凭据、任意路径或命令；保留有界终态历史。ACTIVE和CLEANUP_REQUIRED都占名额，不能因时间过去就自动释放可能仍在执行的容器。

## 期限与结果

输入验证后、登记排队前开始原10秒业务期限。image inspect、create、配置校验、attach、解析、成功发布都受同一monotonic截止约束。等待取消/超期不得启动Docker。执行取消/超期后，杀CLI本身不算容器停止：另用总5秒维护预算强制删除对应容器，并通过成功的精确名称列表查询确认不存在。

结果只在业务期限内、清理已确认且控制记录仍属于本运行时发布。迟到stdout不能成为成功。清理不确定时记录CLEANUP_REQUIRED及原业务原因、抑制payload、保留名额；受信维护API可重试清理，成功后也不能把旧失败改成成功。硬杀控制进程不自动推断容器停止，留下记录供显式恢复；本单元不宣称高可用调度器。

## 验收

旧实现先以累计phase耗时、迟到输出和清理未确认用例复现失败。再验证跨进程准入、FIFO、排队取消/超期零启动、执行取消隔离、清理失败/重试和后续正常工作。实际Linux Docker触发固定worker等待stdin EOF以制造阻塞，不修改worker能力或给用户开放sleep/任意命令；确认容器与进程消失、名额归还、没有迟到结果。现有无网络、只读根、非root、资源配额探针继续保留。

本批不实现授权产物下载、54例攻击矩阵或普通聊天的容器工具入口；这些仍是第18课后续明确缺口。真实模型不参与固定摘录实验，不能用实验成功证明模型注入鲁棒性。

参考（2026-12-04核对）：[Docker强制删除容器](https://docs.docker.com/reference/cli/docker/container/rm/)、[资源约束](https://docs.docker.com/engine/containers/resource_constraints/)。运行参数和实际停止仍需本项目实测。
