# 第 27 课审批负例验收边界

使用固定 8fb95a7 的本机服务，预览 5232，业务服务 18561，Docker 专用数据库 lesson27_acceptance。脚本仅读取 target/lesson27-private 的账号配置，结果写入新 negative 时间戳目录。runtime-gate 在登录或模型调用前核实实际PID、启动类、classpath产物摘要和时间、代理配置及TCP/HTTP，不把runtime.json当运行证据。监听所有者能枚举时检查匹配；枚举缺失时单独报告未证明归属，不据此误报服务停止。角色身份或连接不符时立即停止。

运行 node scripts/lesson27/approval-negative.mjs。LESSON27_NEGATIVE_OUTPUT 可指定已有私有目录，已有 draft 文件的租户不会再调用模型。该恢复方式保留先前结果，尚不能恢复丢失的 HTTP 会话。

复验其他干净候选时，先在 `target/lesson27-private/` 下人工核对并保存只含 `sourceCommit`（完整40位）和 `jarSha256`（64位）的 JSON，再用 `LESSON27_EXPECTED_MANIFEST` 指向它。默认仍固定原8fb产物；显式候选也必须通过同样三角色、端口、PID、启动类、实际文件摘要及代理检查，不能只修改运行记录绕过身份核验。摘要绑定文件，不独立证明源码出处，干净源码构建记录应另存。测试 `candidate-manifest.test.mjs` 覆盖候选不符和角色缺失拒绝。

LESSON27_PROXY_CONFIG 可指定启动5232进程实际引用的独立代理配置，默认target/mcp-fix-preview.mjs，支持实际相对启动路径。配置必须明确指向http://127.0.0.1:18561并绑定回环。脚本不启动服务、不登录线上、不无限重试；每个租户每个独立输出目录最多发起一次模型请求，单次HTTP有95秒上限，模型定义仍固定v5/30000ms。新目录代表新请求，不能借此刷绿。覆盖缺失会写complete=false并非零退出。

撤销之前先把原 Cookie 与 CSRF 写入私有目录，logout 返回 204 后忽略删除 Cookie 的响应更新，再携带原 Cookie/CSRF 执行。每条 HTTP 请求先记 started，响应或网络失败立即落盘，后续断言失败也保留前面记录；日志只记路由、状态码和脱敏失败阶段。凭据仅留在 target 下，不提交。

`node --test scripts/lesson27/*.test.mjs` 覆盖受控本机 HTTP 协议：204 无响应体、撤销前保存原 Cookie/CSRF、删除 Cookie 后仍带同一凭据重放 401、断言及网络失败时记录保留、公网及协议相对地址拒绝，以及实际身份核验的纯断言。此协议测试没有调用真实业务审批，不能替代实际 HTTP 负例证据。

本次甲唯一一次真实 v5 请求失败，记录 RESEARCH_MODEL_NETWORK_UNAVAILABLE，产生一笔新的 UNKNOWN。原 UNKNOWN 全部保留，原成功工单未变。甲没有新提案，拒绝后执行未覆盖。

乙唯一一次真实 v5 请求成功。新提案 e1fe2748-6370-48f2-96d1-91d44083b18c 经未批准执行、错误 fingerprint 和错误 version 的 HTTP 断言后获准。脚本在 logout 响应 204 时因为原断言期待 200 而停止。代码现已修正。PG 复核新提案 APPROVED/version2、零工单、原 reviewer_session 已撤销。原 cookie 未被当次进程持久化，同 cookie 执行拒绝没有证据。本次不能声称该负例通过。

HTTP 步骤的先前断言没有逐步输出，现已补逐步保存。应将原终端日志与 PG 查询作为有限证据。不得据此宣称所有场景验收完成。过期边界只能引用现有可控 Clock 的真实 PG 测试，未做 HTTP 实际等待过期。

父任务在干净固定 8fb 源码、独立 lesson27_policy 数据库和 schema validate 下运行审批与授权相关 7 类 24 项测试，全部通过；私有日志 target/lesson27-approval-negative-parent.log。StorePg 在精确 expiresAt 处执行返回 APPROVAL_EXPIRED 且零写，已提交回执过期可重放。这是实际 PG 加传入固定时间的证据，并非正式 HTTP 等待到期。

## 修复后的实际复验（2026-12-02 23:13）

最终脚本增加完整三角色/PID/启动类/classpath产物摘要和时间、代理配置、TCP/HTTP探测检查。Windows监听枚举不可用，因此如实记录listenerOwnershipVerified=false；不把它当服务停止，也不虚报独立枚举已通过。默认代理配置为target/mcp-fix-preview.mjs，支持实际相对启动路径。6项协议与完整性测试通过，缺项不能判为complete。

同8fb产物上各一次新请求：甲再次网络失败且保留新UNKNOWN。乙完成未批准执行、错指纹、旧版本409拒绝，批准后退出204，携带事先保存的原Cookie/CSRF执行401；独立PG确认是批准绑定的原session且已revoked。新提案3468b982-d3be-459e-9283-c4d023ac3b82为APPROVED/version2、0工单；此前成功工单不变，旧3条UNKNOWN保留，新增1条。本轮complete=false且脚本非零退出，甲及拒绝后执行仍缺失。见[协议/PG/截图](../images/lesson27-approval-negative-2026-12-02/README.md)。这条后续记录更新上文当时状态，不删除首次脚本失败。
