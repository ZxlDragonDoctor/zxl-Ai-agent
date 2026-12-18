# 身份状态与课堂模式页面验收

本批使用干净 `c74504c` 前端，仅叠加 `auth.ts`、`AuthGate.vue`、`package.json` 和新 `authMode.test.mjs`；准确 SHA、构建结果见 [版本记录](auth-source-build.json)。离线安装、20 项身份测试、生产构建通过；保留既有大分包警告。

后端是两个最小真实 Tomcat/Spring MVC 实验进程：正向注册实际 `LegacyAuthStatusController` 与模式校验配置；负向不注册状态 Controller，实际返回 404。没有模拟 fetch、虚构业务接口或绕过 CSP。它们没有 PG、AuthService、MCP 或业务模型，因此本批只证明状态接口到页面的行为，不证明整套正式登录或企业业务通过。

| 操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| 打开受保护对话页 | 真实 404 显示中文说明；保留登录门，不出现对话页或课堂身份 | [01](01-missing-status-zh.png) |
| 切英文 | 同一失败状态显示英文 | [02](02-missing-status-en.png) |
| 点击刷新身份状态 | 再次请求实际 404，仍阻止业务入口 | [03](03-missing-status-retry.png) |
| 390px 移动页面，中英切换 | 提示、表单清晰，登录禁用；无横向溢出 | [04](04-missing-status-mobile-zh.png)、[05](05-missing-status-mobile-focus.png)、[06](06-missing-status-mobile-en.png) |
| 正向课堂主页，中英切换 | 实际 200 明确声明 legacy-demo，显示未建立正式身份/租户隔离的横幅 | [07](07-explicit-legacy-home-zh.png)、[08](08-explicit-legacy-home-en.png) |
| 移动表单与刷新 | 初始取景未覆盖底部按钮，补拍完整表单和实际英文刷新操作 | [09](09-missing-status-mobile-controls.png)、[10](10-missing-status-mobile-retry-en.png) |

[逐状态断言](ui-observations.json)记录 10 个状态。5 次预期的身份接口 404 单独列出；其他页面/控制台/HTTP 错误均为 0，写请求 0，API 请求仅为 `/auth/status`。没有输入账号或密码，没有读写用户个人进度。人工复查桌面提示、课堂横幅与移动控件清晰；本目录不包含后续知识图谱版本。

## 知识图谱补充验收（独立版本）

后续生产构建叠加了两份图谱证据卡和阅读位置修复，与前述身份页面构建分开记录。[版本摘要](graph-after-scroll-fix.json)包含各源码 SHA；[实际操作断言](graph-ui-observations.json)涵盖以下13张图，并通过初始空备份的完整导出/恢复/再次导出深比较。用户个人浏览器资料未被使用。

| 操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| 第十七课打开所选知识 | 保持进行中，显示两份新增证据关系 | [11](11-lesson17-new-evidence-relations.png) |
| 课堂状态证据卡 | 中英标题/正文与真实目录匹配，显示文档路径 | [12](12-evidence-17-explicit-auth-mode-zh.png)、[13](13-evidence-17-explicit-auth-mode-path.png)、[14](14-evidence-17-explicit-auth-mode-en.png) |
| 排队撤权证据卡 | 中英显示实际调用计数与本机 HTTP 模型边界 | [15](15-evidence-17-queued-revocation-zh.png)、[16](16-evidence-17-queued-revocation-path.png)、[17](17-evidence-17-queued-revocation-en.png) |
| 类型与关系筛选 | 证据类型及 documented-by 关系仍可阅读，二维端点存在 | [18](18-evidence-kind-filter.png)、[19](19-documented-by-2d.png) |
| 一跳、二跳、恢复全图与3D | 关联关系及阅读卡保留 | [20](20-one-hop-evidence.png)、[21](21-two-hop-evidence.png)、[22](22-restored-filters-3d.png) |
| 完整备份恢复 | 空记录全 JSON 相等，个人掌握/笔记保持不变 | [23](23-progress-backup-restored.png) |

首轮脚本等待 networkidle 超时、随后漏点“所选知识”入口，属于取证条件问题；保留[前置失败](graph-preflight-timeout.json)和 `graph-failure.png`。之后实际导入发现旧滚动记录写回的产品问题，保留[修复前失败](graph-ui-before-scroll-fix.json)与时间戳失败截图。修复后原13图流程通过；另对非零位置、笔记、状态、时间戳、节点切换及真实新滚动做[完整回归](../learning-progress-restore-2026-12-18/README.md)。没有将失败改写为首次通过。
