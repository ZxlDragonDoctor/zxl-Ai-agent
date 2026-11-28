# 第26课：真实Worker故障与页面恢复

2026-11-29恢复原Docker引擎与`lesson24-ci-pg`容器，保留lesson25_compensation库；pg_isready确认接受连接。按原固定版本启动应用组与5222前端，真实登录200。没有重建空库，没有删除11月26日失败证据或旧孤立预算账户。

应用源码0f25ac2c2ac1f5ca880e27a0599df9a3bc3304cd，独立干净JAR SHA256 `62164fe47885910422bf56ae265037cd17d2e87473c66d57f7fa75f0fa8d45ec`。main18461、Worker18462、MCP18463，真实PostgreSQL/pgvector，Worker配置HTTP embedding，页面显示1024维。使用独立课堂knowledge-maintainer，只写合成资料，不涉及个人学习进度或笔记。

| 实际操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| 登录并导入同ID/同原文基线 | 旧资料仍ACTIVE，重复导入成功去重；与原失败现场连续 | [基线](04-live-baseline.png) |
| 核对固定JAR/Worker身份，停止本批Worker，点击刷新 | 页面明确KNOWLEDGE_WORKER_UNAVAILABLE，不把失败显示成空库成功 | [停机](05-live-worker-unavailable.png) |
| 同JAR/同端口恢复，刷新并点击原文与分块、完整原文 | 旧资料RECOVERY-OLD标记及有效修订可读 | [原资料恢复](06-live-old-source-restored.png) |
| 导入新的lesson26-after | 新资料ACTIVE且有分块，未调用聊天模型 | [恢复后写入](07-live-new-write.png) |
| 切英文并刷新 | PostgreSQL+pgvector连接可用、两份资料仍ACTIVE | [英文刷新](08-live-english-refresh.png) |

`live-worker-observation.json`记录同版JAR、Worker前后PID23600→1824和页面实际知识接口的状态序列。只停止经命令行/JAR/角色校验的Worker；main/MCP及数据库未作为注入目标。PID变化是进程恢复证据，页面成功读写是业务恢复证据，两者不互相替代。

验收助手首次重跑再次在worker-restored超时，私有诊断确认`spawnSync pwsh.exe ETIMEDOUT`，当时Worker实际已启动。测试助手由捕获子进程输出改为忽略控制助手输出，保持精确身份/摘要/端口检查与全部页面断言，完整流程重跑通过；没有修改业务代码、延长业务截止或删除失败现场。前一失败记录见[11月26日记录](../lesson26-recovery-2026-11-26/README.md)。

真实HTTP embedding写入成功与服务端元数据不等于独立供应商账单审计。PG原文哈希、修订和向量维度的独立核对另行记录，不能仅凭截图宣称PG逐项已验证。本批没有新聊天模型调用，不覆盖模型等待故障、PG进程故障、审批重放、预算UNKNOWN、容器/跨主机故障或恢复时间SLA；第26课完整矩阵仍进行中。

## 独立PG核对

`live-worker-pg.json`是2026-11-29的REPEATABLE READ只读快照，查询knowledge_document/revision/chunk，不发新应用、embedding或模型请求。before/after两份文档及有效修订均ACTIVE，各1个有效分块；实际vector_dims与声明均1024。旧/新原文标记、标准UTF8 SHA256及应用长度前缀raw_hash均匹配实际浏览器合成输入，未把字面量转义序列误当作换行。

修订和分块模型元数据一致且为HTTP非demo。该元数据与页面写入证据互相补充，不是独立供应商执行/账单或质量证明。PID、源码/JAR血缘只从浏览器观察记录复制，此PG查询没有独立证明进程身份。库仍为原lesson25_compensation，未重建空库。以上补齐本节此前待核对项，不改写11月26日依赖失败事实；其他故障矩阵仍未覆盖。

## 课程同步

工作区图谱37项回归及生产构建通过，仍有既有大chunk警告。新5212预览连接真实授权后端（匿名读取课程），本轮未出现旧静态预览的REQUEST_FAILED；不把它当作固定0f25ac2业务前端版本。[中文阅读卡](09-course-live-zh.png)→[英文](10-course-live-en.png)→[2D及测试源码入口](11-course-live-2d.png)连续操作通过，实施状态和剩余故障边界可读；个人学习进度不变。图谱仍为149节点/202关系，JSON模型不是已部署Neo4j。
