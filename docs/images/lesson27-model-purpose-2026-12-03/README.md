# 第27课：生成 / 评审模型分工与原运行恢复

执行跨2026-12-03至12-04，目录沿用开始日期。此批是本地验收，尚未更新线上发布。

后端 `91f43f4`，JAR SHA-256 `31f89a1f7342f75c4af6c07f2ef49e6993d10b2b629428c0cdeafc7fbd2a92aa`；聊天前端 `91f4813`。生成为 `qwen3.7-plus-2026-05-26`，审核为 `qwen3.8-max-0902`，thinking=false、v5、总截止30秒。角色进程与产物、前端隔离构建信息分别见 [后端](runtime-verification.json)、[前端](frontend-runtime-verification.json)。模型ID是名义配置，不等于供应商不可变权重或正确性保证。

## 组件对照

- [账户可用性](model-availability-observation.json)：只读查询与实际调用的脱敏摘要。
- [固定四项对照](max-v1-four-case-comparison.json)：只改审核模型，4项符合助手预设期望。
- [扩展12项](max-v2-twelve-case-review.json)：12项符合预设期望，包含前四项；不能累计为16个独立样本，未使用独立留出集。原始组件工具见 [Java源码](FullCandidateQualityMaxProbe.java)。
- [中英生成4项](generation-bilingual-four-case.json)：4次完成；助手对照来源未发现此前伪造字段。原始工具见 [Java源码](SkillAdviceModelProbe.java)。组件不经过正式预算、权限、MCP、PG和审批。

这些期望与核对由助手完成，没有独立真人评审，不能据此宣称一般可靠率。

## 实际页面连续验收

| 操作 | 预期 | 实际 / 截图 |
| --- | --- | --- |
| 甲发送一次原v5请求 | 正确回答，或失败时保留账本 | [失败页面](04-a-v5-model-purpose-result.png)：选择已结算554 token，生成阶段网络失败，UNKNOWN预留4096，零草稿；[诊断](a-failure-diagnostic.json) |
| 乙发送一次原v5请求 | 有来源的简短建议和待审批草稿 | [旧前端页面](04-b-v5-model-purpose-result.png)：后端成功，但118字符策略元数据超前端100字符限制，缺审批按钮，发现真实兼容问题 |
| 修复上限后登录并恢复同一乙运行 | 不重新调用模型，显示草稿与按钮 | [中文](05-b-stored-real-draft-restored.png)、[英文](05-b-stored-real-draft-restored-en.png)，[观测](restored-b-ui-observation.json)：0次聊天POST，原运行ID不变 |
| 提交草稿 | PENDING，仍零工单 | [待审批](06-b-proposal-pending.png)，符合预期 |
| 甲审批账号查看乙提案 | 拒绝跨租户读取 | [查看结果](07-a-cannot-inspect-b-proposal.png)：404 APPROVAL_NOT_FOUND |
| 乙独立审批账号查看、批准 | 审批人与申请人不同；批准尚未建单 | [审核](08-b-independent-review.png)、[已批准](09-b-approved-before-write.png)，零工单 |
| 执行已批准提案 | 创建一条工单记录 | [创建结果](10-b-ticket-created.png)，一条记录 |
| 再次核对执行回执 | 返回同一回执，不重复建单 | [重放结果](11-b-receipt-replayed.png)，同一工单ID，仍一条记录 |

[连续操作记录](approval-b-observation.json)及[独立PG核对](independent-pg-observation.json)记录计数0/0/0/1/1、来源和指纹、独立账号以及预算。20份旧会话字节、旧账户和UNKNOWN均保留。审批账号独立不表示独立真人；这里只创建本项目PG工单记录，没有真实账号解锁或外部ITSM写入。

## 回归和验收边界

后端17类102项最终通过，含真实PG14项；首轮102项中2项失败记录保留，详见[课程](../../learning/27-model-purpose-quality.md)。前端修复先复现13项中2失败，修后相关19项通过，隔离源码全前端121项及生产构建通过。策略上限改为512，其他执行器、指纹、状态、草稿和审批守卫保留。

甲本次是 MODEL_ANSWER 阶段IOException、1.164秒0帧，不是旧选择阶段20秒SocketException，网络根因未知。相邻日志runId缺失的问题作为第21课待补项，不能当成并发可追踪证据。本轮不重复发模型请求刷通过。乙的成功闭环不覆盖甲失败，也不表示第22/27课全矩阵通过。未自动更改个人掌握状态。

## 图谱内容与实际操作

161节点、219边、28课的唯一ID、端点、路径和先修DAG校验通过；隔离前端图谱37项通过，生产构建通过（保留原大分块提示）。复制新图谱的第一次命令因相对工作目录错误未成功，纠正为绝对路径并重新复制、测试、构建；前一次构建不作为新内容证据。

[连续操作观测](graph-observation.json)：[3D知识卡](12-purpose-3d-reader.png)→[2D筛选并点击节点](13-segment-2d-filter-reader.png)→[documented-by一跳](14-segment-one-hop.png)→[英文阅读卡](15-segment-reader-en.png)→[英文模型用途卡](16-purpose-reader-en.png)。实际查看截图，内容可读、关系端点与课程匹配。3D使用Chrome软件WebGL环境，关联外节点较暗；本次证明内容与交互，不宣称所有设备的星空观感、动画性能或所有按钮已全面通过。未操作个人笔记或掌握按钮。
