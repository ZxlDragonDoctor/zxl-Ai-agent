# 第18课：固定隔离worker的有界生命周期

更新：2026-12-04。本单元扩展现有Python/Docker摘录实验，不代表正式Java Agent已获得容器或文件工具，也不代表第18课完成。

## 概念先行

并发名额、业务终态、底层停止和资源回收是四个事实。调用超时不能证明容器停止；杀Docker客户端不能证明容器已删除；删除命令成功也不单独证明容器不在。必须保留对应运行身份，确认实际状态后才归还名额。

宿主控制器使用标准库SQLite保存无正文的运行记录。同一受信控制库的多个CLI/API进程共享最多2个ACTIVE、4个WAITING，FIFO领取。SQLite是本地实验的控制状态，不是企业知识库或向量库；正式知识仍使用PostgreSQL/pgvector。不同控制库是不同容量域，不宣称跨主机公平调度。

默认控制库在忽略的target/lesson18-runtime/control.sqlite3；受信部署可以配置LESSON18_RUNTIME_DB绝对路径。普通调用方只向原CLI标准输入提供有界UTF-8文本，不能选择DB路径、镜像、命令、挂载或地址。worker不持有宿主控制库或服务凭据。

## 代码阅读

- runtime_control.py：原子登记、FIFO准入、不可自动退款的ACTIVE/CLEANUP_REQUIRED、有界终态历史、维护重试。
- run_excerpt.py：输入验证后生成原10秒monotonic截止；image/create/inspect/attach/解析及发布前复用剩余时间。排队取消/过期零Docker启动。成功输出仍为excerpt/truncated。
- 维护阶段另有同一5秒预算，用于传输线程收尾、强制删除和精确名称查询确认不存在。它不延长业务输出期限，也不能冒称总墙钟永远只有10秒。各系统调用和调度可能有额外开销。

所有状态仅使用宿主生成UUID和固定容器名前缀。未确认清理时CLEANUP_REQUIRED继续占active名额、抑制结果；retry_cleanup只能处理已有受控记录。确认删除后仍保留原取消/超时/失败，不改成成功。硬杀控制进程不会自动释放ACTIVE；受信维护者可显式recover_interrupted，它可能中断仍存活的旧owner，旧owner随后不得发布成功。不是租户开放API。

独立审查补出两个竞态：恢复释放后旧owner仍可能create，死亡的队首等待者可能挡住已有活等待者。两者已实际复现后修复：每run使用Windows msvcrt/Linux flock跨进程操作锁，创建/启动与恢复共用；创建前持久化DISPATCHING意图，创建成功ACK后才回PENDING。claim事务也清理过期WAITING，不依赖新请求触发。OS锁不靠时间自动抢占，硬退出时由内核释放；这些是宿主控制记录，未挂载进worker。

创建命令抛异常或返回非零时均为UNCERTAIN，即使当前列表为空也不退款。可能存在迟到的daemon创建，普通retry_cleanup/recover_interrupted返回CREATE_UNCONFIRMED并保留名额；需要停服务/引擎后管理员核对。本批没有自动解决这种外部提交未知状态的恢复API，也不把清理一次空列表当成确定性证明。

worker镜像、入口、无挂载/无网络、只读根、非root及资源配额沿原实验不变。本单元没有worker输出文件，不能据此证明文件路径、兄弟运行产物或下载授权。

## 自动测试与边界

旧实现实际出现3项行为失败：各phase累计超过原期限仍成功、迟到输出仍成功、rm返回后未核对容器不存在。新增并发检查又发现未知清理ID泄露原始TypeError，补固定INVALID_RUN；显式中断恢复API也先写失败用例再实现。

首轮14项通过后，独立审查补出上述两竞态；新闩锁用例实际2失败，另一个测试未关闭SQLite连接导致清理error，修正测试连接释放。非零创建ACK误退款另先出现1项失败。当前18项单元/受控回归通过：原5项、3项生命周期及10项控制测试。六个独立spawn进程证明2active/4waiting共享和第7个拒绝；排队取消/超期证明零Docker调用；两个并发任务取消甲不影响乙；清理失败保留名额、重试后不改写原失败、恢复后旧owner不能创建、死队首清理与未知create不退款。Docker调用在这些单元测试中是替身，不能作真实隔离证明。

```sh
python -B -m unittest discover -s scripts/lesson18-runtime -v
docker build -t zxl-lesson18-excerpt:local scripts/lesson18-runtime
python -B scripts/lesson18-runtime/check_lifecycle.py
```

本地Linux Docker引擎可连接，但首次固定摘要镜像构建因Docker Hub匿名令牌端点网络连接超时失败，镜像不存在，不能称本地真实生命周期通过。实际CLI缺镜像负例拒绝输出、无宿主回退。Linux CI ca59ba4的18项测试、原网络/只读根/OOM检查及新check_lifecycle均已通过：保持固定worker等待stdin EOF，实际触发默认10秒超时（本次10.052秒包含收尾）；确认容器不存在，并以engine宿主/proc的PID及启动时间确认原worker进程集合退出。并发取消甲时乙原进程仍在，释放乙输入后正常完成；受控阻断rm派发确认真实容器留下、payload被抑制，重试后仍FAILED，随后正常任务通过。见[本批实际验收记录](../images/lesson18-lifecycle-2026-12-04/README.md)。

首个通用Java CI dda4a47在父POM解析时遭Maven Central HTTP429，未执行JUnit，保留失败。后续ca59ba4通用CI通过894项Java/真实PG、零跳过及前端/交付检查；这是新运行，不改写首败，也不把源码清单数当作运行数或称为供应商质量验收。本批165节点图谱另有本地QA与后续CI。

## 尚未覆盖与下一单元

生产Java入口、主体/运行归属的artifact ID、产物下载、路径/链接/并发替换矩阵、锁元数据回收/磁盘配额、54例独立注入评估，以及完整页面取消/迟到结果链尚未完成。死队首回归使用遗留WAITING记录夹具，不是完整控制进程硬杀恢复实测；CPU/进程数只核对配额，未触发耗尽。不要把固定文本工具实验写成任意代码沙箱，或把所有请求都拒绝当成攻击防御通过。

下一单元在[第18课完整任务](18-prompt-injection-and-runtime-isolation.md)中继续实现授权产物边界；[第19课](19-human-approval-and-ticket-write.md)解释业务写入为什么另需审批。参考：[Docker强制删除](https://docs.docker.com/reference/cli/docker/container/rm/)及[容器资源约束](https://docs.docker.com/engine/containers/resource_constraints/)，2026-12-04核对；具体控制仍以项目实测为准。
