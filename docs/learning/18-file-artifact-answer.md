# 第十八课：文件产物作为模型来源

文件内容与用户问题属于不同来源。本单元把固定Docker摘录生成的受权OUTPUT以 `FILE_ARTIFACT` 输入模型，不把它伪装成知识库chunk或用户指令。它没有任意文件路径、挂载、命令、URL或模型选择能力。

正式入口为 `POST /api/ai/agent/file-answer`，只接受conversationId、question、document。身份从当前认证取得，运行ID由Java创建。文档最多8192个UTF-8字节；拒绝空白、NUL、无效代理项、重复或未知字段。历史只保存问题；文件正文通过短期产物保存。日志中的文件值对象隐藏正文，旧Agent拒绝不兼容文件参数。

新类型 `file-artifact-answer` 复用统一对话，仅在required模式、artifact、file-answer及正式usage预算四个开关全部启用时注册。缺少或关闭预算时在Docker和模型开始前拒绝，模型预算返回null也不回退无预算调用。

Provider在预算初始化前固定原30秒截止。生成摘录、重新授权读取OUTPUT、模型等待及发布前复核均消费剩余时间。入模来源只含固定FILE_ARTIFACT、F1、正文摘要、真实截断标记和摘录文本，不暴露actor/run/private locator。模型最多看到原文前240个Unicode码点；不能声称后面的攻击内容已送达模型。

模型调用工具集合为空，拒绝额外工具调用、空/超长回答及未知引用。回答先缓存在服务器，完成后重新读取产物并检查当前权限、取消与有效期，再交给现有事件及持久化授权门。模型中的安全声明不是副作用或业务完成证明。

短准入顺序是local→PG，模型整个等待不持有local或PG锁；预算reserve也在授权事务之外。读取与网络发送不是同一个PG原子事务，删除不能撤回已准入或已发送的字节，本单元不声称可以撤回。

验证分层：2026-12-07干净HEAD加本次文件33项通过，其中真实PG2项使用真实产物、归属、预算事务和撤权，但Docker gateway及模型为fixture；另2项真实loopback模型SSE验证流协议和预算，不是真实供应商。其余验证DTO、来源、预算缺失、取消、工具调用拒绝、配置及旧入口。PG环境遗漏导致的3项初次失败和local/PG锁顺序实际失败均保留。最后调整Provider原期限后，17项相关检查再次通过并成功打包。日志为target/lesson18-file-answer-dec7-final.log及-final-package.log。

仍待统一页面文件输入、真实Docker→PG→模型整链、真实模型来源与用量证据、MCP来源接线及完整54例独立评估。本页记录实现，不宣称第十八课完成，不修改个人学习掌握状态。

后续实际factory整合已通过4项、零跳过：固定Docker→真实HTTP Worker/Client→PG产物→实际streamer调用受控本机SSE。核对独立FILE_ARTIFACT、真实240码点截断和空工具集合；PG预算清算为1次/5 tokens/零预留，其中usage来自明确的fixture，不是供应商账单。模型后撤权及取消均未返回最终回答；预算禁用或缺失时零派发。三次摘录执行清理已核实。详见[分层整合证据](../verification/lesson18/2026-12-07-file-answer-integration.md)。正式入口、统一页面与会话历史整链，以及真实供应商和54例评估仍待完成。

统一页面增量已实际操作：独立问题/文档提交、严格本地文件解码、无效UTF-8拒绝、清空禁发、中英文面板、F1回答、当前授权重读及切会话清草稿。正式conversation GET另核对历史只保存问题。使用独立PG、Docker及受控本机模型HTTP服务，未连接真实供应商；12项API测试、知识回归及生产构建通过。[逐状态截图](../images/lesson18-file-answer-2026-12-07/README.md)。这不代表真实模型语义、抗注入评估或浏览器中途撤权矩阵已经通过。
