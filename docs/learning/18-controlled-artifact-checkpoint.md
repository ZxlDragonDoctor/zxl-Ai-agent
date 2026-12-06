# 第十八课：受控摘录产物集成进度

## 2026-12-07固定版补验：请求、终态与清理分别证明

`a5933df`干净打包，两端同版本的真实排队取消经统一页面验证：请求ACK为true、业务CANCELLED、execution及runtime ledger清理均CONFIRMED、OUTPUT0；Python等待阶段CANCELLED/NONE。旧UNKNOWN逐字段未变且仍占名额。fixture仅持有一个准入位，不代表Docker繁忙。[操作与截图](../images/lesson18-artifacts-2026-12-06/README.md)和[固定脱敏结果](../images/lesson18-artifacts-2026-12-06/cleanup-fixed-2026-12-07.json)保留首轮503、预览错误及清理不一致的失败记录。本段更新下文历史“尚未页面复验”的状态，不改写历史证据。

正式取消先核当前run.writeOwn及CSRF；本地取消与PG保存遵循local→PG锁序。worker对账锁execution再锁dispatch，只推进清理确认，不改业务结果/失败原因；迟到失败不反降CONFIRMED。停止接收不是服务端取消，ACK不是清理确认，取消不能收回已提交的内容。

特别注意：runtime dispatch行在admit即创建，不能凭行数证明GO或容器已创建。旧UNKNOWN也不能由空容器列表推定已清理。运行中容器取消、文件来源真实模型、54例独立攻击等仍未验，第18课保持进行中。

本页记录工程进度，不代表整课验收完成，也不改变个人掌握状态。

截至2026-12-07：当前授权产物读取/下载/删除、换主体拒绝、重启持久读取和**等待阶段显式取消**已分别实测。取消后两处PG清理均确认、无OUTPUT，旧未知清理记录保留；详见[最新取消截图与分层证据](../images/lesson18-artifacts-2026-12-06/README.md)。运行中容器取消、文件来源模型回答、完整独立模型评估等仍未完成。下文保留各批次当时的失败与验证边界。

## 产物为什么需要归属

同一账号可以运行多次任务。产物必须同时绑定租户、主体和服务器创建的运行 ID；账号相同不代表允许把一次运行的产物投递到另一次运行。

`ControlledArtifactService` 通过当前授权和同连接事务完成输入登记、执行准入及结果保存。V10 保存小文本、摘要、有效期、执行状态和配额；本地取消门包住完整短事务，先准入者先完成。取消先准入则拒绝新写入，不能声称取消会回滚已经提交的结果。

重复完成只能返回相同结果。失败或清理未确认不能发布结果；撤权后仅允许凭实际捕获的首次准入做中性失败收尾，不授予读取或发布能力。

配额统计保留条数和正文数据。过期不自动退还配额，回收需实际删除且保护活执行、未知清理及仍被引用的记录。PG 死元组、WAL 和 VACUUM 属于数据库维护，逻辑删除不代表磁盘文件立即缩小。

## 已验证证据

2026-12-05 专用 PostgreSQL 16.16 数据库 `lesson18_artifacts`：16 项真实 PG 测试及4项离线校验通过，零失败、错误和跳过。2026-12-06 核对当前7个仓储/授权/迁移/测试文件与该干净验收源码逐文件摘要一致。日志为本机忽略目录中的 `target/artifact-neutral-final-green.log`。

覆盖同事务回滚、归属与跨运行拒绝、并发配额、幂等完成、撤权、未知清理拒绝结果、中性失败及受保护回收。重新连接读取已验证；此证据不等同于数据库服务器重启验收。

## 尚未完成的整链验收

2026-12-06 独立控制服务增量：内部请求只携带执行/运行/输入标识、摘要、预算和清理 capability，不携带用户正文、路径、命令或身份。单次票据绑定请求；V11 持久化 dispatch claim，重建控制服务或换票据不能二次派发。实际排队后才发送 QUEUED；READY 时当前授权通过才 GO。撤权后清理 capability 只允许停止匹配执行，不允许读取结果。

本轮干净源码验证：协议2项、进程监督7项、本机 HTTP 3项、真实 PG 授权与一次派发5项通过。日志分别为 `target/lesson18-runtime-resume-green.log`（其中另含客户端4项）、`target/lesson18-worker-http-resume.log` 和 `target/lesson18-authority-resume-pg-green.log`。首次 PG 重跑因本地数据库容器停止而连接拒绝，保留失败日志；恢复原专用测试容器后5项通过，没有退回内存。Python组合33项通过，并修正子进程测试的启动目录依赖。这些进程/HTTP测试使用固定 Python fixture，不代表真实 Docker 摘录已经通过。

后续远程Linux CI已确认：精确提交 `f0fe11b` 的964项Java测试全部通过、零跳过，其中实际Docker/HTTP/PG摘录2项、产物授权PG5项通过。前端与交付两组Node检查及生产构建通过。详见 [CI证据](../verification/lesson18/2026-12-06-enterprise-ci.json)。该证据不覆盖后续尚未提交或未验收的显式取消功能，也不代表54例真实模型评估已执行。

客户端另有4项实际 loopback 测试：严格匹配执行标识及输入摘要，按 QUEUED→DISPATCHED→RESULT 消费有界 NDJSON，等 EOF 后才接受结果；拒绝 RESULT 后附加数据；取消后仅向同执行发送清理 capability 请求且不重试。HTTP 202 只表示接受停止请求，不能证明容器已清理。客户端总预算最长30秒，worker业务预算最多10秒；短调用预算耗尽时取消并保留未确认清理，不伪造已成功。结果文本还必须与输入前240个 Unicode 码点完全一致。日志 `target/lesson18-client-budget-green.log`。

客户端容量回归补充：无效执行标识原本会在获取共享名额后构造请求失败，连续请求最终占满名额。新增用例实际复现后，将标识验证提前到准入之前，连续无效请求后合法请求仍成功。完整客户端5项通过，失败与通过日志分别为 `target/lesson18-client-capacity-red.log`、`target/lesson18-client-capacity-green.log`。

2026-12-06 运行元数据前置：固定16条 OS 锁条带，受控 SQLite 页数/日志包络，持久化配额策略及保活记录回收保护。旧版每运行锁布局明确拒绝并要求离线迁移，不自动删除旧锁冒充兼容。该包络不等于整个操作系统磁盘硬配额。单独 `python -m unittest test_control` 的19项测试通过；当前桥接组合回归33项也通过，但桥接服务尚未完成整链交付。

独立执行控制服务、客户端、统一对话 Provider 和页面正在集成。仍需接通实际 Docker 执行、当前授权读取/删除、取消、服务及数据库重启，再逐状态操作页面并保存截图。仅有源码和单元测试不能把这些项标为通过。

结果事件和历史计划只保存产物元数据；用户原始输入仍遵循现有对话历史机制。产物 TTL 不会删除已经发送的用户消息或浏览器已接收的内容。本单元也不替代整课的文件挂载、链接、canary 和独立攻击矩阵。

## 真实容器增量（2026-12-06）

固定无挂载worker的六条路径字样、同容器合成文件不可读与固定源码可读正向对照已实测，详见 [文件边界探针](../images/lesson18-artifact-file-boundary-2026-12-06/README.md)。本次再次执行六例，合成文件修改、额外文件及本次残留容器均为0；Python全部36项通过。已将真实探针接入独立Linux容器CI，远程结果另核实。路径字样不被解析，不表示已经实现挂载文件的链接或TOCTOU保护。

Docker Desktop Linux 引擎恢复后，按仓库 Dockerfile 的固定 Python 基础镜像摘要实际构建摘录器，运行包含中文和241个表情的文本。断言前240个 Unicode 码点完全相同且截断标记为 true；控制库最终为 SUCCEEDED / VERIFIED，实际 inspect 对应容器得到不存在。脱敏证据见 `docs/verification/lesson18/2026-12-06-fixed-worker.json`。

这次证明的是固定摘录器和清理行为，尚不证明主应用 HTTP→控制服务→PG结果→页面按钮整链，也没有执行完整攻击矩阵或模型调用。

## 统一对话接线

真实整链增量发现：容器已清理但发布时撤权，worker 的失败帧曾丢失清理事实。现仅在 `authority.confirmCleanup` 成功后记录局部确认标志，并在拒绝发布的失败帧中传递；清理确认写入失败仍为 false。专用 HTTP 回归先失败后通过，且没有恢复正文或绕过发布授权；相关真实 Docker/PG/HTTP 共13项通过，详见 `docs/images/lesson18-artifact-integration-2026-12-06/README.md`。

`IsolatedExcerptProvider` 通过现有类型注册表进入统一对话，不新建页面；仅接受当前认证身份和服务器运行上下文，不接受 Skill 配置。`ArtifactCoordinator` 在保存结果后才发 TOOL_COMPLETED，七字段元数据使用 `artifact-excerpt-v1`，助手回复只提示授权读取。排队和开始事件来自真实 runtime callback，无模型调用。协调器及 Provider 的6项离线测试通过，日志 `target/artifact-provider-green.log`；页面尚待实际联调截图。

正式入口仅在 `agent.security.mode=required` 且 `agent.artifact.enabled=true` 注册，必须显式配置 `agent.artifact.worker-origin=http://127.0.0.1:端口`。主应用支持专用 artifact 凭据，也兼容现有内部凭据；独立 `ArtifactRuntimeWorker` 当前从 `LESSON17_INTERNAL_SERVICE_TOKEN` 读取凭据，部署必须确保两端实际值一致，不把密钥写入仓库。worker使用 `AGENT_ARTIFACT_WORKER_PORT`、`AGENT_ARTIFACT_RUNTIME_DIR`、`AGENT_ARTIFACT_PYTHON` 和独立 `LESSON18_RUNTIME_DB`；其 PG 启动只 VALIDATE，需提前显式应用 V10/V11。

GET／DELETE `/api/ai/learning/artifacts/{artifactId}?runId={runId}` 每次检查当前身份和同运行归属，DELETE 额外检查 CSRF。读取响应为有界 UTF-8，附 no-store/nosniff，不接受客户端路径。配置、控制器和安全过滤回归共19项通过（`target/lesson18-controller-clean-green.log`），路由开放前的两项行为失败保留于 `target/lesson18-controller-policy-red.log`。该验证不等于线上部署已更新。

## 显式取消后端增量

原“停止接收”只关闭页面连接，实测排队后仍曾出现派发记录，不能用它声称服务器已取消。现新增 POST `/api/ai/agent/runs/{runId}/cancel`：当前run.writeOwn及CSRF通过后，才向服务器登记的同主体运行发本地停止信号；请求体必须为空。64容量注册表在完成、PreparedStream放弃及启动失败时释放精确lease，不由模型提供运行身份。

授权短事务结束后才获取本地取消锁，避免与现有“本地准入→PG保存”反向互锁。完成与取消采用同一终态边界：完成先落定时取消不改变成功；取消先准入时后续不能记为正常完成。ACK只返回runId/requested，不证明容器已清理，也不能撤回已经提交的产物。

新增及既有生命周期、发布、Provider与Controller等85项回归通过，零失败和跳过（`target/agent-cancel-lifecycle-green.log`）。此前新MVC测试把未知大写路径错误预期成403，实际正确拒绝为404；按原接口约定修正测试并保留失败日志。此处尚未通过新入口的真实页面取消验收；未知清理记录继续占名额，不因空容器列表退款。

真实页面取消又暴露清理对账不一致：worker派发表已确认，业务执行表仍未确认。修复将受信worker的清理事实在同一事务中单向推进两表；先锁execution，再锁匹配tenant/subject/run/input/SHA的dispatch，防止身份错配和与回收逆序互锁。不读取正文，不改变成功/失败、结果或失败原因；后到的失败消息也不能把CONFIRMED降回UNCONFIRMED。

2026-12-06真实专用PG先复现9项中3项失败，修后相关40项通过、零失败/错误/跳过（`target/artifact-reconcile-{red,green}.log`）。2026-12-07恢复任务后，逐文件摘要核实这3个源码/测试文件与通过测试的干净归档一致。本轮Docker引擎尚未恢复时未重新宣称真实页面通过；后续需用同版主服务及worker复验取消。旧UNKNOWN记录不由本修复自动推定清理。

当前页面交付与重启增量见 [逐按钮验收记录](../images/lesson18-artifacts-2026-12-06/README.md)：读取、关闭、下载、刷新清预览、中英切换、删除及旧链接拒绝、换主体拒绝已实际操作并截图。修复了同值metadata对象重建导致编辑输入框时预览消失的问题。独立PG、主服务及worker重启后原授权产物读取通过，worker重启后新Docker摘录也通过。前端API4项及干净构建通过。课程仍进行中；排队/执行取消页面流程、完整文件挂载边界与54例模型评估未由此证明。

## 为什么接口测试通过，页面读取仍会被拒绝

2026-12-06 页面真实读取返回 `AUTHORIZATION_INTEGRATION_PENDING`（503）。本项目有三道不同检查：路由层确认当前身份和动作权限；MVC 拦截器只允许已经审查的控制器；业务服务再确认产物和运行归属。此前只补了第一道与第三道，遗漏了正式 MVC 注册名单。直接调用控制器的测试不能证明它通过实际应用的拦截器。

补充用真实 `FormalSecurityConfiguration.addInterceptors` 注册的 MVC 回归，先复现预期204实际503，再只将 `ArtifactController` 加入精确名单，保持其他控制器默认拒绝。控制器8项和拦截器4项共12项通过，并独立打包成功，日志为 `target/lesson18-handler-red.log`、`target/lesson18-handler-green.log`。页面连续操作仍需单独验收，不能由这些测试替代。
