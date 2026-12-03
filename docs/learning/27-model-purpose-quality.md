# 第27课续：按用途选择模型与质量证据

更新：2026-12-04。证据目录保留本批开始日期2026-12-03。

后续增量：日志修复版13f2782已有一次新甲请求的三调用关联、2041 token结算与独立审批/1单/回执证据，见[第21课补齐](21-research-log-correlation.md)。下文91f43f4的原甲FAILED保持原状，不能拿新运行替换旧失败，也不能与旧乙合并成固定新版本双租户验收。

## 概念：配置身份、任务表现与事实真值

同一个模型能生成文字，不代表它适合审核另一段文字。生成任务要正确引用、保留业务条件并控制长度；审核任务要识别否定、历史、问句和伪造事实，并按合同返回完整结果。将两种用途分别配置，可以固定问题、候选和证据，只改变审核模型做对照，不必同时改动生成策略。

配置身份说明服务端打算调用哪个模型，不是供应商回执，更不是事实正确证明。日期模型 ID 便于明确本批选择，但不保证供应商权重永不变化。账户 `/models` 已只读确认本批两个 ID 可用，且均有实际成功调用；这不能保证以后始终可用。

## 先保留旧失败，再看本批对照

`d967cfa` 的逐段 v1 正式甲运行 `40ff…` 因 `RESEARCH_MISSING_CITATION` 在审核前拒绝，只有2笔 SETTLED、没有草稿。乙运行 `2af3…` 虽为 SUCCEEDED、3笔 SETTLED，却新增无依据的“停止重登”、工号部门字段和再次模板，**语义质量 FAILED**。独立 PG 核对零提案、零工单；18份旧会话字节和3个旧预算账户保持不变。控制拒绝、成功终态和回答质量必须分别记录。[独立 PG 观测](../images/lesson27-segment-review-2026-12-03/independent-pg-observation.json)

原 v1 加 qwen-plus 的四项组件有3项符合期望，原乙候选被误放。固定同一 v1 协议和四项数据，仅把评审模型由原路由换成 `qwen3.8-max-0902`，四项均符合助手预设期望，耗时约7、6、1.5、1.8秒。扩展12项包含3份原失败候选（含新乙回答）、4项正对照和5项负对照，覆盖问句、否定、历史、与当前问题无关的“已重启”及中英文；本批也全部符合助手期望。私有原始报告分别位于 `target/lesson27-max-model-probe-20261203-225821-287331f2/report.json` 与 `target/lesson27-max-expanded-probe-20261203-231110-102208b8/report.json`。

另用固定生成模型 `qwen3.7-plus-2026-05-26`，在 `d967cfa` 的 `forSkillAdvice` 上执行4条中英文组件请求，均 ANSWERED，约2.6—4.4秒。助手逐条对照原文，未发现此前的伪造字段。报告在 `target/lesson27-skill-advice-model-probe-private-20261203-231223-09b1269a/report.json`。这仍是组件观察，不是新正式双租户 MCP/PG/页面闭环。

以上输入、正负期望和核对均由助手构造或完成；没有用户、第三方或独立真人标注。旧数据里的 `manual-positive-control` 和旧 v1 provenance 中 `Human-selected` 是历史命名，不能解释为独立真人标注。本说明纠正证据归属，不改写旧原始数据。四项及扩展12项也不是独立留出集，不能用4/4或12/12宣称一般可靠率、无缺陷或供应商内部根因已确定。

## 项目配置与执行边界

企业 profile 的生成默认为 `qwen3.7-plus-2026-05-26`，可由 `AGENT_MODEL` 覆盖；正式 Skill 的审核默认为 `qwen3.8-max-0902`，可由 `AGENT_SKILLS_FORMAL_REVIEW_MODEL` 独立覆盖，对应服务端属性 `agent.skills.formal.review-model`。没有给浏览器或模型增加可选审核模型参数。

`ScopedResearchFactory.withCandidateReviewModel` 为正式 Skill 创建独立审核路由；前两次仍走生成路由，第三次审核使用 `BoundedModelRouter(review,null)`，审核失败不自动回退旧 plus。普通 Research 沿原两调用路由。未配置该属性的工厂保留继承生成路由的原行为；配置非法时立即拒绝，不在运行时偷偷换模型。没有预算工厂或预算关闭时仍能选指定审核模型；预算启用时三次调用逐次取得可信 actor/run 的预算，不允许绕过记账。

选择、生成、审核仍共原三次调用和原30秒总截止，复用同 streamer、权限边界、取消与预算控制。预算获取不包进 `ActorBoundary` 的授权事务。快照追加 `reviewModel` 只是名义配置；旧执行器和测试 mock 的空身份使用 `inherited-generation-route`，不把读取这一无 I/O getter 描述成发起研究或调用模型。

## 自动化与待验收范围

独立路由4项及真实 PG3项已通过，分别证明前两生成/第三审核、关闭预算仍按配置、503不 fallback，以及三次 SETTLED、截断后的 UNKNOWN 预留和额度2阻止第三次发送。首次新增 API 的测试先实际编译失败，再实现通过。企业默认生成配置测试先出现5项中1失败，修改默认后再验证。

父任务首轮102项有2项失败，原因是两个澄清用例原先禁止工厂任何交互，而新快照读取了只读身份 getter。修正断言仅允许一次该 getter，然后 `verifyNoMoreInteractions(factory)`，研究对象仍 `verifyNoInteractions`，保留“不查询、不模型、不预算”的原意。首轮日志 `target/lesson27-model-purpose-parent-green.log` 保留；完整重跑102项（含PG14项）最终全部通过，2026-12-03 23:22:39+08，日志 `target/lesson27-model-purpose-parent-final.log`。这证明控制回归，不能替代模型质量判断。

## 固定新产物的正式甲乙与页面

后端 `d179518` 为独立评审路由，`91f43f4` 为日期生成默认；实测包 SHA-256 为 `31f89a1f7342f75c4af6c07f2ef49e6993d10b2b629428c0cdeafc7fbd2a92aa`。甲乙各一次原 v5/30秒请求，未靠重复生成刷成功。

甲 `a9a070af-66d4-470e-a8c4-4d0c96bcd0d6` 在 **MODEL_ANSWER** 生成阶段发生网络失败：选择已 SETTLED554 token，生成传输1.164秒、0帧、发起前剩余19.095秒，异常类型链含 IOException；accepted2，UNKNOWN保留4096 token，无草稿或提案。它不是选择阶段失败，也不能合并成此前20秒/SocketException事件；网络根因仍未知。[甲失败诊断](../images/lesson27-model-purpose-2026-12-03/a-failure-diagnostic.json)

相邻时序日志的 MDC runId 为 null，本次只凭串行运行相邻日志和 PG 辅助关联，不能当作并发下可靠归属。这是第21课研究模型排队/执行日志关联的待补缺口，不足以断言整个 W3C trace 都损坏；不改变第21课个人状态。

乙 `b3f30d62-69be-4e28-a223-a93714264eb5` 为 SUCCEEDED、3笔 SETTLED，助手对照来源未见旧虚构身份、字段问题。但原前端 `45a6` 将 policy 长度限制为100，新快照长度118，导致缺提交按钮。`91f4813` 将该一行有界上限改为512，其他守卫保留；真实 fixture 测试先13项中2失败，再四套19项通过，父任务隔离全前端121项及生产构建通过。

干净 `91f4813` 恢复**原乙 run** 的中英文提交按钮并截图，没有重发模型。随后同 run 在页面完成提案 PENDING、跨租户甲查看404、独立审批账号批准、执行创建1单及同回执重放。PG计数依次0/0/0/1/1，独立核对指纹、自己的来源、不同 requester/reviewer 及3次模型调用。20份旧会话字节、所有先前账户和 UNKNOWN 保留。[独立 PG](../images/lesson27-model-purpose-2026-12-03/independent-pg-observation.json) · [乙审批与回执](../images/lesson27-model-purpose-2026-12-03/approval-b-observation.json)

这是乙的一个成功小样本，不是第27课或第22课整套通过。甲正常模型/审批闭环仍未验收，网络根因及第21课日志关联待补；原始 FAILED 保留，相关进行中课程及个人掌握状态不自动改变。后续以具体缺口继续补验，不用乙成功或组件对照覆盖甲失败。

本批[页面与截图索引](../images/lesson27-model-purpose-2026-12-03/README.md)同时记录图谱161节点/219边校验、37项图谱测试、隔离生产构建，以及3D知识卡→2D筛选/节点点击→关系一跳→中英阅读卡的实际操作。它是内容和交互验收，不是全设备渲染性能证明。

## 外部参考

[阿里云 Model Studio 模型选择文档](https://www.alibabacloud.com/help/en/model-studio/text-generation-model)，2026-12-03访问，页面标注2026-11-16更新。本次页面将高推理/理解质量用途指向 Max 家族的当前推荐 `qwen4-max`，并将 `qwen3.8-max` 列入旧模型；这些产品定位只提供选择线索，不能直接证明所选 `qwen3.8-max-0902` 在本项目的质量，也不代替账户可用性与实测。不要把网页当前推荐和本批已验证账户中的固定 ID 混为一谈。
