# 第18课固定worker生命周期验收

日期：2026-12-04。核心控制 `48d90e5`，恢复围栏与未知创建修复 `3c88877`，独立进程集合检查 `ca59ba4`。本批没有发布公网，也没有为普通聊天开放容器、任意命令或任意文件工具。

## 实际Linux Docker

[精确源码CI](https://github.com/ZxlDragonDoctor/zxl-Ai-agent/actions/runs/47273505836)与[提取的白名单报告](docker-ci-observation.json)对应ca59ba4。真实Linux引擎执行18项测试、既有网络/只读根/配额/OOM探针及新的生命周期流程，均通过。

| 操作 / 故障 | 预期 | 实际 |
| --- | --- | --- |
| 固定worker等待stdin EOF超过原10秒 | TIMED_OUT、抑制摘录、停止并回收 | 本次10.052秒（含收尾），cleanup VERIFIED，容器不存在；以宿主/proc的PID及启动时间确认原worker进程退出 |
| 甲乙同时等待输入，取消甲 | 甲取消不影响乙 | 甲CANCELLED，原进程集合退出；乙同一原进程仍存活，释放乙输入后SUCCEEDED，最终两容器和进程集合均消失 |
| 受控阻断rm派发 | 不发布成功，保留清理失败和名额 | 真实退出容器仍存在，payload被抑制，CLEANUP_REQUIRED；恢复派发并重试后容器消失，终态仍FAILED |
| 恢复后新正常任务 | 名额归还、无串用 | SUCCEEDED，active/waiting/cleanupRequired均0 |
| 原隔离检查 | 无外网、只读根、固定资源限额 | 仅lo、根写EROFS、内存128MiB、pids32、CPU配额/周期100000；桥接对照能到达监听器，隔离worker不能；160MiB内存探针exit137且oom_kill增加1 |

stdin停滞与rm派发失败由受信宿主测试fixture制造；实际运行的是原固定worker和正式attach轮询，没有增加worker命令或生产接口。PID启动时间避免把复用PID误判为原进程。CPU和进程数只核对配额，未触发耗尽；不以容器不存在单独代替原进程检查。

## 控制回归与首败

旧实现3项行为red后修复；未知清理ID的原始TypeError、新恢复API缺失也先出现失败。首轮14项通过后，独立审查发现“恢复后旧owner仍可create”和“死亡等待队首挡住活任务”，闩锁用例实际2失败；另有一个测试忘记关闭SQLite连接的清理error，修正测试。非零create ACK误退款再实际1失败后修复。

最终18项本地回归及Linux CI18项通过。六个独立spawn进程验证同库2active/4waiting和第7个拒绝；排队取消/超期零Docker调用、取消兄弟隔离、清理失败占名额、重试保持失败、恢复后旧owner不得创建、遗留WAITING头清扫、异常或非零create ACK保持UNCERTAIN均有控制用例。死亡队首使用遗留记录夹具，不是完整控制进程硬杀演练。磁盘配额、锁元数据回收和不确定create的管理员恢复仍未完成。

[本地负例](local-engine-negative.json)：实际Linux daemon可连接，固定镜像拉取因Docker Hub令牌端点网络超时失败；无镜像时真实CLI退出1、stdout为空，没有宿主回退。这不能算本地正向Docker通过。

[首个通用Java CI失败](earlier-ci-failure.json)为Maven Central HTTP429，发生于父POM解析、JUnit之前，不当作业务测试失败或通过。后续ca59ba4的[通用CI](general-ci-observation.json)通过894项Java/真实PG（零跳过）及前端/交付检查；显式人工测试边界保留，不把它当真实供应商调用。该CI的图谱仍为当时已提交内容，本批165节点另有本地QA及后续CI，不能混同。

最终165节点整合提交ee99f07的[Java与前端/交付两个job](final-integration-ci.json)均已成功。连接器中断后改从公开job页面逐项读取终态；页面不提供详细JUnit计数，未据此猜测次数。其后设计盘点和证据记录仅改docs，不改变已测运行时/前端源码。下一单元设计见docs/superpowers/specs/2026-12-04-authorized-excerpt-artifact-boundary.md，仍未实施。

## 页面连续操作

干净前端91f4813加已提交图谱和本批拥有的内容覆盖，165节点、227关系、28课；JSON/端点/路径/先修DAG校验、37项图谱测试及生产构建通过，保留既有大分块提示。

[操作观测](graph-observation.json)：[3D概念卡](01-lifecycle-3d.png)→[2D筛选并点击证据节点](02-evidence-filter-node.png)→[documented-by一跳关联第18课](03-one-hop-lesson18.png)→[英文证据卡](04-reader-en.png)→[英文概念卡](05-concept-en.png)。助手实际操作并查看截图，没有修改个人掌握或笔记；只证明这些内容和交互，不是全设备渲染性能或正式运行产物页面验收。

本单元未调用真实模型、未修改PG业务数据，没有完成授权artifact ID/下载、文件路径矩阵、54例独立攻击或第18课完整业务页面。[课程与边界](../../learning/18-worker-lifecycle.md)。
