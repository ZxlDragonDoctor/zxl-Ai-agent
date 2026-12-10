# 第18课：文件来源、运行产物与学习图谱

文件问答把“用户要问什么”和“这次提供什么来源”分开。统一对话中的question/document独立传输；历史用户消息只保存问题，不能用把正文拼进question来冒充文件来源能力。具体工程与边界见[正式接线](18-file-artifact-answer.md)。

固定worker从有界UTF-8文本产生受当前actor/run授权的PG OUTPUT。模型来源标记为FILE_ARTIFACT/F1，不冒充pgvector知识库chunk；只有真实前240个Unicode码点进入模型，摘要及truncated随行，不能说后半文档的攻击内容已经接受模型审查。文件名、宿主路径、主体和私有定位信息不进入模型来源。

原30秒共享期限涵盖摘录、PG复读、模型排队和发布前的权限、取消及有效期复核。预算缺失在Docker/模型派发前拒绝；模型工具集合为空，模型输出不能扩大权限。读取与网络发送不是同一原子事务，删除或取消不能收回已经发送的字节。取消请求、业务终态和资源清理须分别证明。

[分层整合记录](../verification/lesson18/2026-12-07-file-answer-integration.json)有4项真实Docker/HTTP/PG整合：240码点截断、固定来源、空工具、模型后取消/撤权和预算边界。[统一页面八状态](../images/lesson18-file-answer-2026-12-07/README.md)另核对文档与问题分开、本地严格解码、F1、受权读取及切会话清草稿。模型HTTP是明确的本机固定SSE服务，usage是fixture数值，不是真实供应商语义、账单或抗注入质量证明。

`/learning`中的JSON/Markdown图谱描述课程、概念、源码与证据关系；运行PG artifact表保存实际受权内容、TTL和执行结果；PGvector知识检索处理知识文档chunk。三者不是同一数据结构，不能说已经部署Neo4j或GraphRAG。

稳定概念`concept-file-artifact-source`关联第18课、工具契约及显式取消概念，证据节点指向上述实际文件。第18课仍in-progress：真实供应商单例已通过[单例记录](../verification/lesson18/2026-12-07-file-answer-live.md)验收；54例独立攻击、MCP来源接线和运行中容器取消等边界未补齐，不自动修改个人掌握与笔记。
