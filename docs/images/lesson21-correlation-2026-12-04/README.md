# 第21课：研究模型日志关联验收

日期：2026-12-04。本地后端 `13f2782`，JAR SHA-256 `633631fc652140e809725824b54bca435884e6921d668e377de57a3277c9c37b`。前端为干净 `91f4813` 加已提交图谱及本批拥有的内容变更；未包含用户其他前端工作区改动，未更新公网发布。

[角色进程、产物及HTTP检查](runtime-verification.json)记录main/worker/MCP的对应关系；它不单独证明每个端口的监听PID归属。

## 代码与自动验证

正式工厂绑定可信runId，ResearchRunner在run和模型线程池边界传递规范run/task白名单，finally恢复原MDC。阶段失败、handoff和模型失败的文本日志显式显示安全ID；授权、预算、总截止与模型调用次数不变。

先以旧代码实际复现3项行为断言失败，再复现1项格式化日志失败。新增5项通过；子任务6类40项通过。父任务独立隔离基线与5个精确拥有文件执行29类143项，其中真实PG16项，全部通过、无跳过；[逐类结果和源码哈希](automated-observation.json)。PG回归在独立lesson21_correlation数据库；HTTP模型为实际本地SSE夹具，不是供应商或正式MCP。抓取真实Logback事件证明：并发A/B分离、无上下文后续任务为空、成功三调用一致、取消和工作线程复用后恢复原上下文。

## 新产物的一次真实请求

为验证真实运行日志，甲租户在新产物上只发送一次v5/30秒请求，run `0c313cd1-d238-4a6a-9f07-3e4bd4abe8f0`。生成 `qwen3.7-plus-2026-05-26`，审核 `qwen3.8-max-0902`，thinking=false。这是新修复后的独立运行，不是重发旧run，也不替换旧FAILED。

[日志与独立PG](live-correlation-pg-observation.json)：三条模型传输日志及handoff均显示同一runId；taskId=null符合普通会话无多Agent任务的事实。三个调用全部SETTLED，554+810+677=2041 token，预留归零。助手逐条对照甲资料：核验后提交二线工单、错误码/时间/设备、09:00—12:00窗口及密码/自动解锁禁令均有依据，没有“已经核验”断言。属于助手核对的一例，不是独立真人标注或普遍质量证明。

| 页面操作 | 预期 | 实际 / 截图 |
| --- | --- | --- |
| 发送一次v5请求并展开流程 | 有来源的建议及待审批草稿 | [结果](06-a-v5-correlation-result.png)，SUCCEEDED |
| 查看草稿并提交审批 | PENDING，仍零工单 | [草稿](07-a-stored-real-draft.png)、[待审批](08-a-proposal-pending.png) |
| 乙审批账号查看甲提案 | 拒绝跨租户读取 | [结果](09-b-cannot-inspect-a-proposal.png)，404 APPROVAL_NOT_FOUND |
| 甲独立审批账号查看并批准 | 与申请账号不同，批准尚未写入 | [审核](10-a-independent-review.png)、[已批准](11-a-approved-before-write.png)，零工单 |
| 执行并再次核对回执 | 仅一条记录，重复返回原回执 | [建单](12-a-ticket-created.png)、[重放](13-a-receipt-replayed.png)，同一ID，PG计数0/0/0/1/1 |

[连续审批记录](approval-a-observation.json)。独立PG核对来源chunk、Java UTF-16参数指纹、不同申请/审批账号、一条工单；22份旧会话字节、先前账户/调用/审批及UNKNOWN均保留。这只是项目PG工单记录，没有实际核验身份、解锁账号或外部ITSM操作。

前一批乙成功属于 `91f43f4`，本批甲成功属于 `13f2782`，不能合并成同一版本的双租户验收。旧网络根因仍未知；没有新测供应商并发、持续可用率、全量质量集或完整W3C链路。

## 知识图谱连续操作

163节点、223边、28课的唯一ID、端点、路径和先修DAG校验通过；37项图谱测试和隔离生产构建通过，保留既有大分块提示。

[操作观测](graph-observation.json)：[3D概念卡](01-correlation-3d.png)→[2D筛选/实际节点点击](02-evidence-filter-node.png)→[关联第21课的一跳](03-one-hop-lesson21.png)→[英文证据卡](04-reader-en.png)→[英文概念卡](05-concept-en.png)。人工查看截图（由助手执行），证据路径与关系对应。没有修改个人进度、笔记；软件WebGL下的3D画面不代表所有设备的渲染或性能验收。

Windows日志含平台编码启动文字，证据提取只匹配ASCII诊断行并输出白名单数值，没有发布原始日志、凭据、Cookie或异常正文。[课程与下一课](../../learning/21-research-log-correlation.md)。
