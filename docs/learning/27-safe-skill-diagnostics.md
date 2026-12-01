# 第27课：正式Skill只发布受审查的安全失败码

正式Skill此前把非取消、期限和容量的失败统一归为 `SKILL_EXECUTION_FAILED`，因此实际研究链路的引用或答案契约失败无法区分。本单元增加有限、固定的诊断标签，仍不发布失败中的原文、异常对象或cause。

## 变更边界

仅调整 `ScopedSkillRunner` 的FAILED码选择，沿用旧 `SkillRunner.safeCode` 的精确白名单原则，未改变旧演示执行器。Research允许内部固定的模型选择、引用、答案、证据和模型服务诊断码；MCP仅从正式/旧客户端的typed Failure取受审code，包含网络、协议、schema、响应格式、关闭、参数与授权错误。未知码、带前后缀文本、非typed MCP文本及包装cause均返回固定通用失败码，不做模糊匹配、正则提取或cause遍历。

取消、总期限、容量的原有SKILL映射不变；`SecurityFailure`仍直接抛出，授权或撤权失败不能被转换成一个成功的中性结果。`trace.failNeutral`与其重新授权发布路径未改：返回中性固定advice、null draft和当前步骤/终态固定code。不增加异常正文、堆栈、工具返回或服务端URI字段，也没有新增自动重试。

正常流程此前已合法发布的工具事件不由本修复追溯删除；新失败事件本身不会附带本次异常或cause里的工具/供应商正文。固定诊断标签不是根因证明、业务授权或模型效果判定。

## 失败优先验证

在 `FormalSkillTest` 新增四组：

- 逐项允许固定Research码，包含MISSING_CITATION、INVALID_CITATION、INVALID_ANSWER；失败code保留，advice/terminal均中性，draft为null。
- 正式和旧typed MCP的受审码可见；不接受任意MCP字符串。
- 未知异常、空message、带私有正文的前后缀、包装cause不能借用安全码或泄漏payload。
- 合法TOOL_COMPLETED事件后，在VERIFY_ADVISE抛引用契约错误，当前失败步骤与中性终态保留固定码，不发布草稿或私有异常内容。

首轮测试夹具曾误用ToolResult解析器读取SkillTerminal，修正为普通JSON读取后，干净红阶段20项中3项失败、错误0、跳过0：原实现把期望的Research/MCP码折为通用码。日志 `target/lesson27-safe-diagnostics-contract-red.log`。测试使用确定性Research夹具，不调用供应商，真实PG撤权回归另列。

## 真实验收边界

原先真实A请求在VERIFY_ADVISE之后失败、B成功的证据继续保留。本修复不能反推出A当时具体原因，也未把旧结果改写或重试。诊断版需要固定源码产物重新进行真实请求和页面验收，才可记录新请求的具体安全码；本地单测通过不等于供应商调用或线上发布成功。

2026-12-02父任务独立6类回归52项通过，0失败/错误/跳过（target/lesson27-safe-diagnostics-parent.log）；其中含真实PG的v4/v5撤权场景，Research回应仍为受控夹具。独立只读审查未发现泄漏或降权。诊断版尚未重新部署做真实供应商请求，不将原45a6实测移记为本修复通过。

后续同日补验：固定8fb95a7干净JAR已部署到本地三角色，甲乙各一次真实供应商请求均SUCCEEDED，随后独立审批各创建一张工单并重放同回执，见[新运行证据](../images/lesson27-diagnostics-live-2026-12-02/README.md)。新请求没有触发供应商失败路径，不能据此声称真实错误码分支已全部验证，也不能推断旧失败根因。线上同版本的实际部署与无模型页面验收另见[发布记录](../images/online-release-2026-12-02/README.md)。
