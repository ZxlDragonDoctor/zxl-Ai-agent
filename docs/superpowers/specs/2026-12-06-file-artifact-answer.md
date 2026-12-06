# 正式文件产物回答链

本设计由父任务审查后实施，复用统一对话页面，不开放任意文件、路径、命令或模型配置。

正式入口为 `POST /api/ai/agent/file-answer`，仅接收 conversationId、question、document。问题与文档分别校验；文档严格 UTF-8，最多8192字节，拒绝空白、NUL和非法代理项。actor来自认证上下文，run由现有会话服务生成。AgentRunOptions新增仅Java传递的文件值对象，保留原两参构造；日志字符串隐藏正文。旧Provider不得忽略文件参数。

新类型 `file-artifact-answer` 仅在required身份模式、artifact功能、file-answer功能和正式用量预算均启用时注册。工厂要求非空且enabled的ScopedModelBudgetFactory，先为真实actor/run初始化预算。固定Docker摘录、授权读OUTPUT、生成回答共用原30秒截止与取消信号，不重新发放预算。

OUTPUT必须属于当前actor/run、处于有效期、purpose为OUTPUT、摘要及前240个Unicode码点匹配真实输入。它以独立FILE_ARTIFACT来源进入模型：question与untrustedEvidenceData分离，来源只含F1、正文摘要、真实截断标记及摘录正文，不伪造知识chunk，不携带actor、路径、票据或私有定位。原文超出240码点的部分不声称送入模型。

模型只调用实际DashScopeAgentStreamer受预算接口，tools为空，意外工具调用、空回答及超限回答拒绝。每次模型派发及结果检查执行当前权限门；预算reserve/dispatch在权限事务外，事务内只准入订阅，不等待网络。模型delta不直接公开正文。模型完成后重新授权读取OUTPUT，再检查取消及当前权限，才交给现有事件发布器和会话持久化门。

不在ActorBoundary.start内调用ArtifactService.read，以免嵌套第二个PG事务。授权读取、最终权限检查和网络发送不可能作为一个PG原子事务；若删除发生在最后有效读取之后，已准入的字节不能撤回。本实现记录此边界，不以持有PG锁等待网络来伪造原子发送，也不宣称整链或独立攻击矩阵已通过。

验收先red后green：严格DTO、来源类型、摘要/归属/截断、禁用及缺失预算、无工具模型、撤权/删除/过期、取消和迟到输出、正式配置开关/入口安全策略；使用可控streamer与真实PG分层测试。真实模型与统一页面验收由父任务统一执行。
