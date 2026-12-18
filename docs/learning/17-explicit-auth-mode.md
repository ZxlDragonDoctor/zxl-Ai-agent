# 第十七课补充：明确声明课堂模式

认证状态接口的 404 只表示路由不存在，连接失败只表示无法取得状态。两者都不能证明服务正在运行课堂模式。客户端必须先清空旧主体，阻止受保护页面，等服务端成功返回明确状态后再开放课堂入口。

`security/web/LegacyAuthStatusController.java` 只在 `agent.security.mode=legacy-demo`（含项目既有的缺省模式）注册。它提供 `GET /auth/status`，返回 `mode=legacy-demo`、`authenticated=false`、空主体和空 CSRF；使用 `no-store`，不建立会话，不提供登录或退出接口。即使全局 Jackson 配置忽略空值，这四个字段仍完整返回。

正式 `required` 模式继续由原 `AuthController` 负责，不注册课堂 Controller。拼错或不支持的模式仍由 `SecurityModeConfiguration` 拒绝启动。此改动没有把项目缺省配置改成正式部署配置，生产环境仍须显式配置 `required`。

## 分层验证

在干净 `c74504c` 上仅叠加该 Controller 与测试，执行 `LegacyAuthStatusControllerTest`（7）、`AuthControllerTest`（10）、`EndpointPolicyTest`（4），共 **21 项通过，零失败、错误、跳过**。测试覆盖缺省/显式课堂模式、正式模式互斥、非法模式、完整 JSON、缓存/Cookie 和不存在的登录退出路由。正式模式的认证服务是测试替身；这些测试不证明真实 PG 登录、MCP 或模型业务已经验收。

本地日志：`target/lesson17-legacy-auth-status-green.log`；隔离目录：`target/lesson17-legacy-auth-status-clean-c74504c`。这些本地文件不随仓库发布。页面真实 HTTP 检查另行记录，不能用 MockMvc 代替页面截图。

工作区曾有把 404/连接错误推断为课堂模式的未提交修改；此前已提交版本原本失败关闭。本批保留原修改备份并以明确状态接口满足课堂入口需求，不能把这个工作区问题描述为已经上线的漏洞。

第十七课仍在进行中；本补充不是双租户、撤权时序或整课验收结论。

前端新增明确的 `AUTH_STATUS_UNAVAILABLE` 中英文说明，404、401/403、500/503 和网络错误都清空旧主体并拒绝刷新；只有成功的明确课堂状态开放课堂。身份测试共 20 项通过。实际 HTTP 正反页面完成桌面/移动、语言与刷新共 10 状态截图，见[页面验收](../images/lesson17-auth-mode-2026-12-18/README.md)。负向实际 404 是预期测试结果，不写成“所有 HTTP 均成功”。
