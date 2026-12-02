# 第27课：审批负例与原会话撤销

后端固定8fb95a7，JAR `d7cfcc0c29c6d387e47f3bfe00fb7e435c43ee34a003d810128ca5a78777a219`，本地干净前端45a6f6a。沿用真实PG资料，每租户一次新请求；复验在修复验收脚本的204处理、会话持久化和失败记录之后执行。

## 实际协议与业务状态

乙的新提案为 `3468b982-d3be-459e-9283-c4d023ac3b82`。真实HTTP结果：

| 操作 | 预期与实际 |
| --- | --- |
| PENDING时执行 | 409 APPROVAL_NOT_GRANTED，无工单 |
| 审批时错参数摘要 | 409 APPROVAL_BINDING_MISMATCH，无工单 |
| 审批时旧版本 | 409 APPROVAL_BINDING_MISMATCH，无工单 |
| 正常批准 | APPROVED/version2，仍无工单 |
| 退出批准所用原会话 | 204；原Cookie/CSRF已事先私有保存 |
| 用原Cookie/CSRF再执行 | 401 UNAUTHENTICATED，无工单 |

[独立结果](observations.json)与[逐请求步骤](http-steps.json)只含路由、状态和固定码，不含凭据。独立PG按原凭据摘要确认会话等于提案绑定的reviewer_session，且revoked_at已设置，新提案0工单；此前成功工单不变。旧UNKNOWN全部保留，复验前3条、后4条。

甲本次在模型选择阶段返回RESEARCH_MODEL_NETWORK_UNAVAILABLE，未生成新提案；没有重复请求来隐藏失败。拒绝后执行等甲场景未覆盖。整体complete=false，脚本非零退出；这是保留缺口的部分验收。此前脚本把204误当200并丢失原会话证据的失败另记在[教学记录](../../learning/27-approval-negative-gate.md)，不能移记为本次成功。

## 页面截图

| 操作 | 实际页面与边界 | 截图 |
| --- | --- | --- |
| 浏览器携带被撤销的原Cookie访问对话 | 需要重新登录；HTTP执行401另由协议步骤证明 | [登录要求](01-revoked-session-requires-login.png) |
| 新审批会话只读查看乙提案 | 已批准，尚无工单；未在新会话执行 | [提案](02-approved-proposal-no-ticket.png) |
| 员工读回甲失败历史并展开流程 | 网络失败保留，未伪装成草稿成功 | [失败历史](03-a-retained-model-network-failure.png) |

脚本的6项本地协议/完整性测试通过；干净固定8fb的7类24项审批/认证回归在独立lesson27_policy真实PG通过。其中过期边界使用固定Instant传入真实PG Store，不是正式HTTP等待过期。监听枚举未能取得所有者，但已实际核验PID/启动类、classpath摘要与产物时间、代理配置及TCP/HTTP；不宣称枚举已成功。未改动线上服务、个人掌握或笔记。

## 学习图谱验收

新增“规范、用户自述与执行事实”概念及两个独立证据节点，共152节点/207关系。页面加载时执行ID、端点和先修无环校验；37项图谱测试、生产构建通过（原大分块提示仍存在）。[操作记录](graph-observation.json)及截图覆盖：[课程3D与证据入口](04-course-quality-boundary.png) → [2D筛选并点击新概念](05-concept-filter-and-reader.png) → [资料关系与1跳](06-concept-evidence-relationship.png) → [英文阅读](07-concept-en.png)。来自本地预览，不代表线上已更新；未自动标记已掌握。
