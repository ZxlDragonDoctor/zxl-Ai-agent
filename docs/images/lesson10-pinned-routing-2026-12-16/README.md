# 第十课混合版本与 PG 等待恢复：最终页面验收

真实实验发生于2026-12-16，最终只读对账与清理完成于12月17日。固定官方原生 Windows UI Server2.58.1、Temporal Server1.29.1、CLI1.5.1、Java SDK1.31.0。Chrome正常运行，`bypassCSP=false`，没有 API mock、截图造数或新模型调用。

[工程实跑记录](../../verification/lesson10/2026-12-16-pinned-routing.md) · [原观测失败](../../verification/lesson10/2026-12-16-routing-observer.md) · [ADR](../../architecture/adr-0001-workflow-authority.md)

| 实际操作 | 预期与结果 | 截图 |
| --- | --- | --- |
| 打开专用 namespace 的运行列表 | 两个版本及 PG 等待恢复的真实运行可读，通过 | 01 |
| 打开旧流程 Timeline、Event History、刷新 | 原 run、PINNED old build、Draft/Create历史、成功结果保持，通过 | 02–04 |
| 打开新流程 Timeline、Event History、刷新 | 原 run、PINNED new build、ReviewDraft/Version事件可见，通过 | 05–07 |
| 打开 PG 等待恢复流程 | 原 run、成功结果和同 build 可见，通过 | 08、09 |
| 阅读 Signal 和 Completed 事件、刷新 | 确认已入持久历史，完成结果及原 run 保持，通过 | 10–12 |
| 检查导航并进入 Workers | 主导航无 Deployment直链，经 Workers 可继续；该 SDK 显示 Heartbeats Disabled，按实际记录 | 13、14 |
| 点击 Deployments tab、进入部署 | 两个真实 build：new CURRENT、old DRAINED，通过 | 15、16 |

16张最终截图。主流程及追加操作见 `ui-observations.json`、`deployment-two-versions.json`，page/console错误和禁止写请求均为0；网络业务读取仅GET，未使用 signal、reset、terminate、create 或其他写控件。菜单观察不等于部署能力缺失，14–16证明了真实可达路径。

另有7张 `graph-01` 至 `graph-07` 的最新学习图谱截图：中英完成状态、源码证据、课程/关系筛选、2D/3D恢复。图谱37项测试与生产构建通过；工程状态显示完成，个人学习仍未开始且原进度存储已恢复。独立源码基线和唯一catalogue覆盖摘要见 `graph-observations.json`。此图谱页面仅匿名读取既有主应用auth/status，不冒充Temporal业务验证；临时19354预览亦已按归属停止。总计23张成功操作状态图，Temporal与图谱范围分别记录。

`ui-version-evidence.json` 记录官方 archive摘要 `e8c8a1200f6a9f141cd6c815278e9c4a4b2bf957800d45bcd995dd1422c46ef1`、EXE摘要、实际侧栏版本和两个真实GET200的入口JS摘要。UI直接从Windows回环19369访问同一19365服务。

先前 Docker UI端口转发拒绝、容器内API503，以及嵌入UI2.42.1的Chrome CSP白屏，均保留在本地单独失败目录；它们未计为本表通过，也未通过CSP绕过掩盖。修复连接和 UI版本后，读取的仍是同一namespace和三条原run，没有重跑业务来制造成功。

`routing-summary.json`、`pg-waiting-summary.json` 和 `pg-downtime-verification.json` 分别记录两版本路由、PG等待恢复、真实停机窗口；截图不能代替这些服务/PG证据。最终页面之后再次按精确run读取原输入/截止/Outcome，PG仍只有三条匹配的单工单回执，见 `final-three-receipts.json`。

`closeout.json` 确认本次Temporal、原生UI、专用poller及Docker孤儿UI均已按归属停止；专用PG及其volume保留running，其他课程PG未成为停止目标。没有修改个人学习状态或笔记。历史1.28等待服务恢复与本批1.29版本路由分别报告，不声称生产集群或所有版本故障组合已验收。
