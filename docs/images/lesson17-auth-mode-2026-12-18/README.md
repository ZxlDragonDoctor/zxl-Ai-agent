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
