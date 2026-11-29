# 第27课：版本化工单输入完整性策略

输入完整性是进入检索前的确定性业务规则，不应让模型自行决定是否绕过。第27课增加显式审核的 `it-ticket-analysis v5`：软件问题需要产品、错误码和可识别故障现象；原 `v3/v4` 的产品加错误码规则不变。硬件仍要求设备和具体故障。它不是模型生成的策略或任意脚本加载器。

## 代码与契约

- `skills/SkillVersions.java` 明确列出 v1—v5 的正式/课堂工具归属、草稿schema和软件现象要求。未知版本拒绝，不因为符合版本字符串格式就允许执行。
- `SkillDefinition` 从该表选择受审工具，并核对版本schema；工具摘要和定义SHA校验继续执行。`FormalSkillController`、`ItTicketSkillProvider`、`StoredSkillDraft` 复用同一版本信息，避免各自维护v3/v4列表。
- `SkillCatalogue.formalBuiltIns()` 仅登记v5为可选。`SkillConfiguration` 原缺省v3及部署显式v4配置不变，没有自动激活v5。需要时显式选择v5，或由管理员在部署配置中切换默认；HTTP目录仍不能发布或修改策略。
- `SkillInput.ready(question, version)` 在v5额外识别失败、无法登录、锁定、拒绝、超时，以及英文failed/blocked/locked/cannot connect等有限现象表达。缺字段返回NEEDS_INPUT，不调用Research，也没有草稿。关键词规则不是对自然语言事实的可靠诊断；未识别表达会要求补充说明。
- `ScopedSkillRunner` 仍使用当前身份、会话/运行权限和逐阶段授权；v5仅改变输入门槛，没有新增写工具或豁免权限。

示例：`SSO-401 如何处理`在v3/v4仍满足原最低输入要求，在v5要求补现象；`SSO-401 无法登录`或`SSO-401 login failed`可继续检索。`键盘损坏`保留硬件处理方式。后续是否有证据、是否允许发布仍由原研究链与当前权限决定。

v5继续输出 `ticket-draft-v2`，`created=false`、`requiresApproval=true`。提案仍从已保存、授权且完成的SKILL_TERMINAL解析，并经独立审批后写入。草稿priority只用于展示：当前 `StoredSkillDraft` / `TicketCommand` 没有将priority写入工单，本次没有改变这一边界。

## 兼容与回退

默认指针切换只影响新创建请求；Provider创建时捕获不可变定义。测试先创建v4 Provider，再将默认切到v5并回退v4，确认已捕获请求仍执行v4。原v3/v4历史schema继续能解析；v5使用v2解析，未知版本或版本/schema不匹配拒绝。停用与回退的现有语义不改变，不能把默认指针回退声称为分布式发布或历史重写。

## 验证边界

新增失败优先用例首轮18项中3项按预期报错：v5尚未登记导致两项SKILL_VERSION_NOT_FOUND，v5历史不能解析导致一项TICKET_DRAFT_UNAVAILABLE，日志 `target/lesson27-v5-red.log`。实现后进行相关回归，最终数量与命令由下文执行记录补充。开发期间出现过本地编码及增量旧class编译错误，已修复后重新编译；这些不是业务通过证据。

真实PG授权测试只使用独立 `lesson27_policy` 数据库和测试自身随机身份，不更改课堂业务库。Research回答为受控夹具；PG当前权限、会话撤销与实际Provider发布门控是真实执行，不能写成真实模型或完整页面验收。真实供应商v5调用、双租户页面、截图和固定产物部署由父任务另行验收。

## 最终执行记录

2026-11-29最终相关14类回归65项全部通过，失败0、错误0、跳过0，Maven BUILD SUCCESS，日志 `target/lesson27-v5-delivery.log`。其中 `FormalSkillRevocationPgTest` 对v4/v5分别执行会话撤销及草稿构造后成员关系撤销，共4次真实PG授权场景；另包含审批工作流和审批授权真实PG，以及纯Java/MockMvc/受控Research测试，不把65项统称真实模型调用。

```powershell
# 显式设置独立专库LESSON12_DB_URL/USER/PASSWORD与migrate模式，凭据不要写入文档
.\mvnw.cmd -o -B -ntp '-Dtest=FormalSkillTest,StoredSkillDraftTest,SkillInputTest,SkillDefinitionTest,FormalSkillProviderTest,FormalSkillControllerTest,FormalSkillConfigurationTest,SkillPolicyTest,FormalSkillRevocationPgTest,TicketApprovalWorkflowPgTest,TicketApprovalAuthorizationPgTest,SkillRunnerTest,SkillProviderIntegrationTest,SkillApiTest' test
```

中间回归47项曾有1个新增负例期望错误：`401 login failed`中的login本来属于支持的产品词，不能称为“没有产品”。已将缺产品负例改为`401 failed`，未删除login支持或修改旧规则；重新执行47项及上述最终65项均通过。失败日志保留，不以首次失败推断生产缺陷。独立策略的真实页面和供应商验证仍由固定提交部署后另验。

## 复核修正：澄清文本必须匹配策略

独立复核发现v5缺现象时原英文澄清只要求产品和错误码，无法指导用户补充新字段。先新增advice包含`concrete symptom`断言：单项测试实际失败，失败1、错误0，日志 `target/lesson27-v5-clarification-red.log`。随后增加 `SkillInput.clarification(version)`：按Provider捕获的版本选择文案；v5中英文明确具体故障现象，v3/v4保留旧原文。缺字段仍为NEEDS_INPUT，测试核对没有Research工厂或runner调用，也没有草稿。

修正后的最终14类回归66项全部通过，失败0、错误0、跳过0，Maven BUILD SUCCESS，日志 target/lesson27-v5-clarification-regression.log。使用同一独立lesson27_policy真实PG，命令沿用上文14类列表。本记录替代65项作为当前最后版本的测试数量；原65项为上一文案版本的证据。
