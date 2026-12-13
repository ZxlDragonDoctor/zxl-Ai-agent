# 第23课：知识Worker真实供应商正常单例

2026-12-14在隔离主服务18751、独立正式Worker18753完成一次正常`POST /answers`，没有业务重试或备用模型。实际使用官方HTTPS DashScope兼容接口，生成器和支持性检查均配置qwen-plus；该名称是供应商动态别名，不是固定权重版本。默认JDK信任，没有使用前期fixture的专用truststore、TLS放宽或模型固定响应。配置身份不是供应商独立身份证明。

运行干净源码提交1ba9fb6662a6872c0e046e66478b3a60df6591dc的JAR，SHA256为2aceeefb615354f7bd52729b9546e110dd3e937092d2834aa8655e7cfaed2a6b。复用指定隔离PG18745与既有合成Alpha资料、employee账号，当前授权读取ACTIVE资料后，由主服务创建拥有的会话，再进行唯一一次回答请求。API key仅从本地忽略配置读入私有环境/配置，不进入命令参数、输出或此记录。

请求问题为“What does the Alpha policy document state? Answer only the documented fact with its citation.”，mode=real、budgetMs=30000。实际HTTP200、ANSWERED，答案“Alpha policy applies. [E1]”，elapsedMs=5692。完整私有响应SHA和脱敏字段见[JSON记录](lesson23-worker-real-supplier-2026-12-14.json)。没有浏览器请求，也未更新线上部署。

主/Worker同一部署策略：每run最多4次、20000 tokens、每次估额4096，租户UTC日1000000 tokens/1000次。独立Worker本次只新建一个执行账户8cc77c4d-16d0-4751-81b3-8da279b4af9c。独立PG只读观察accepted_calls=2、spent_tokens=812、reserved_tokens=0；两条调用均SETTLED，actual分别514和298，总和812。正常流程为一次生成和一次judge；记录不擅自将随机callId对应到某个角色。

两个新进程由本脚本以隐藏方式启动并记录PID，结束后仅终止持有的这两个进程句柄并等待退出；18751/18753不再监听。只恢复既有lesson23-worker-budget-ui容器，保留PG、旧账本及合成数据。再次只读核对原normal三个账户仍为limit4/accepted2/spent10/reserved0，原quota两个账户仍为limit1/accepted1/spent5/reserved0。没有修改原quota服务配置、重启其它服务或接触专项15497库。

这是应用实际观察usage后结算的真实供应商单例，不是供应商账单对账、独立HTTP计费审计、完整攻击评估或整课结课证据。token预留及30秒期限不是供应商硬金额上限。Embedding仍用明确demo、reranker仍为rule，本次不证明其模型质量或费用边界，也不替代主服务SSE/页面与全部28课验收。
