# 2026-12-02 线上更新与验收

公开地址：https://www.zxldragon.fun 。本次为用户明确要求后的手动发布，Git push 本身不等于自动部署。

## 实际版本

- 后端：固定提交 `8fb95a7` 的独立干净源码打包，未包含工作区其他修改。包含 MCP NEW/发现状态修复与 Skill 安全错误码。
- 前端与课程资料：固定提交 `5788c23` 独立归档构建，包含第 28 课完整材料与面试证据卡、第 27 课最新验收边界、MCP 员工只读与维护员发现操作。
- JAR SHA256：`d7cfcc0c29c6d387e47f3bfe00fb7e435c43ee34a003d810128ca5a78777a219`。
- 前端 index SHA256：`d6f93e9165fcf4aca8727edd24152da899249028bfe021e8eabf4e342c60a6ce`。
- 三角色服务使用新发布目录中的同一 JAR；远端实际挂载、哈希、运行状态及 HTTPS 已重新核验，见 [release-verification.json](release-verification.json)。

## 数据与回滚

先停止已核实的上一版三角色服务，再备份现有 enterprise 数据库与 conversations，避免两个主服务同时写同一目录。新版本复用原数据库、对话目录与账号配置，数据库启动使用 validate，本批无新迁移。原容器、前端目录及 Nginx 配置保留；激活脚本发生异常会恢复原服务和路由。备份、环境变量和登录密码均保留在私有位置，未加入 Git。

## 实际检查

- 干净后端源码的 Skill、Research 错误分类和 MCP 契约/传输/状态/控制器测试：69 项，失败 0、错误 0、跳过 0。
- 干净前端知识交互测试与图谱测试通过；图谱 37 项通过。生产构建通过，仍有已有的大于 500 KB 分块提示。
- 公网真实账号登录成功；知识状态与文档列表经主服务转发至独立 Worker，HTTP 200，存储 PostgreSQL + pgvector、1024 维，见 [worker-verification.json](worker-verification.json)。该检查是实际 PG 读取，不是 embedding 或模型生成。
- 员工在 Skill、MCP 两个面板均可刷新状态，不能看到重新发现工具按钮；维护员可重新发现并获得 READY、1 个工具。首次员工只读状态为 NEW，随后维护员发现后为 READY，详见 [observations.json](observations.json)。
- 第 28 课中文 3D 阅读卡、英文 2D、第 27 课安全错误码资料入口均实际打开。截图在图谱加载完成、状态请求结束后重拍，未把加载中画面当作最终验收。

最初通用检查误要求独立 Worker 也打印 Spring Boot 的 `Started` 日志；这两个入口是编程启动服务，不具备该日志契约。改以真实经过网关的 PG 读取和 MCP 工具发现验证，未修改产品代码来迎合检查。

## 页面截图

| 操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| 打开第 28 课，点击所选知识 | 3D 渲染完成，课程阅读卡可见 | [中文 3D](01-lesson28-zh-3d.png) |
| 切换英文，再切换 2D | 英文课程卡及 2D 图可见 | [英文 2D](02-lesson28-en-2d.png) |
| 打开第 27 课 | 安全诊断资料入口存在 | [第 27 课](03-lesson27-diagnostics.png) |
| 员工打开 Skill 面板、刷新连接状态、切换语言 | 只读状态，无重新发现按钮 | [中文](employee-it-ticket-skill-zh.png)、[英文](employee-it-ticket-skill-en.png) |
| 员工打开 MCP 面板、刷新连接状态、切换语言 | 同样按员工权限限制操作 | [中文](employee-mcp-research-zh.png)、[英文](employee-mcp-research-en.png) |
| 维护员在 Skill 面板重新发现、切换语言 | READY，发现工具 1 个 | [中文](knowledge-maintainer-it-ticket-skill-zh.png)、[英文](knowledge-maintainer-it-ticket-skill-en.png) |
| 维护员在 MCP 面板重新发现、切换语言 | READY，发现工具 1 个 | [中文](knowledge-maintainer-mcp-research-zh.png)、[英文](knowledge-maintainer-mcp-research-en.png) |

## 验收边界

本次没有调用真实模型生成，没有导入业务资料或创建工单；不能替代第 27 课尚未完成的双租户模型成功闭环，也不能追溯解释旧运行的通用错误。未改变个人学习状态或笔记。第 28 课资料可阅读不代表全部工程课程验收完成。线上访问仍须登录才能使用业务功能；学习图谱可直接阅读。
