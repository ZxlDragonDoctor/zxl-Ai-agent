# 第十课：提交后中断的恢复页面验收

2026-12-02，普通 Chrome 连接固定独立 Temporal UI 2.58.1（本地 18433），未设置 bypassCSP。使用已有持久服务、原 Workflow run，不创建替代运行、不重启服务。

| 操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| 从列表点击原 postcommit Workflow，显式选择 Timeline | 原流程 SUCCEEDED，显示已有执行时间线 | [时间线](01-recovered-timeline.png) |
| 点击 Event History | 原流程历史事件表可见 | [事件历史](02-recovered-history.png) |
| 刷新页面 | 保持原流程和成功状态，历史仍可读取 | [刷新](03-recovered-refresh.png) |

页面异常数为 0，操作记录见 [ui-observation.json](ui-observation.json)。页面只验证浏览器可读取原流程状态和历史，不能独自证明业务去重；原 deadline、同一 Create 调度的 attempt2 和 replayed 回执、真实 PG 1 工单/1 幂等记录已独立核对，见[教学与完整证据](../../learning/10-postcommit-worker-recovery.md)。测试不触碰个人学习状态。

本地学习图谱另执行 37 项测试与生产构建；实际操作记录为 [graph-observation.json](graph-observation.json)：

| 图谱操作 | 实际结果 | 截图 |
| --- | --- | --- |
| 第十课 3D 选择阅读 | 新恢复证据入口及 26 项测试说明存在 | [中文阅读](04-learning-zh-3d.png) |
| 切换 2D，筛选课程及第三阶段 | 列表与图更新，原阅读卡保留 | [筛选](05-learning-filtered.png) |
| 恢复类型/阶段，选择先修关系和 2 跳 | 按关系与邻域显示图 | [关系](06-learning-relations.png) |
| 恢复全部关系，切换英文 | 英文恢复边界与来源入口可读 | [英文](07-learning-en-2d.png) |

图谱截图使用工作区构建的本地预览，仅支持本批图谱内容验收，不能外推其他未提交前端改动或线上已更新。模块源码已单独提交；真实实验 JAR 是此前工作区候选，二者证据身份不混淆。

提交 d0934e2 的[云端独立模块流水线](https://github.com/ZxlDragonDoctor/zxl-Ai-agent/actions/runs/46693545827)已完成 success；实际 job 日志确认 26 项、0 失败/错误/跳过，七类报告门禁通过，记录见 [ci-observation.json](ci-observation.json)。该云端检查不执行本地持久服务的杀进程和浏览器流程，两者证据分开。
