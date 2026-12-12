# Worker预算正常页面及重启后账本核验

实际运行源码固定为1ba9fb6662a6872c0e046e66478b3a60df6591dc；隔离HEAD归档构建JAR SHA256为2aceeefb615354f7bd52729b9546e110dd3e937092d2834aa8655e7cfaed2a6b。主服务、独立FormalKnowledgeWorker.main、真实PG与专用TLS truststore连接本地HTTPS固定模型；没有调用供应商。Embedding/reranker为显式demo/rule，不证明语义检索质量。

正常流程包含导入ACTIVE文档、预览回答及引用、语言切换、记忆刷新、普通聊天、来源展开和历史刷新。最初11状态后，因内部滚动区截掉部分引用，另发一次独立预览补拍12/13，保留原截图及限制，不冒充零新增调用。[操作与截图](../../images/lesson23-worker-budget-ui-2026-12-11/README.md)。

独立PG核验三账户均accepted_calls=2、spent_tokens=10、reserved_tokens=0：

- 3cfa4678-655f-49d9-93e8-821aa762b999：首次独立预览。
- eac14a98-ad75-48d4-81de-1e0c5590603f：普通聊天父run；与授权读取会话ba2dec3e-927e-4618-8c77-5a65cb9834fc的唯一持久run及RUN_STARTED一致，completed/ANSWER_READY。
- a255de11-6a07-47a2-b1a4-d4be29d653fa：补拍独立预览。

HTTPS夹具日志共6次请求，生成3次、judge3次；每次固定usage=5，6笔均SETTLED。这些是合成响应的计账验证，不是供应商实际账单。只读恢复、刷新与语言操作未重发生成。

2026-12-12继续时原应用进程与Docker引擎已停止。恢复原命名PG容器后，上述三账户及结算原样存在，未重建数据库或修改额度行；未依据旧PID停止任何进程。之后以同JAR在独立验收端口恢复主服务/Worker，run-call-limit同时设1，准备另做额度拒绝验收。正常与拒绝阶段不混算；此记录不代表第23课结课。
