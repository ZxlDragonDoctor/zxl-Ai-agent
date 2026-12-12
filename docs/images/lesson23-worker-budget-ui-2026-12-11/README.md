# 第23课：真实页面与Worker预算验收

运行服务使用父助手干净打包的1ba9fb6。隔离PG、主服务、正式知识Worker与前端预览；模型是本机HTTPS固定fixture，非供应商。fixture的固定SUPPORTED和3+2=5 usage不代表语义质量或供应商账单。

| 操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| Maintainer导入Alpha原文 | 实际导入200，文档列表出现alpha-policy.md | 01 |
| 点击原文与分块→完整原文 | 真实授权原文为Alpha policy applies. | 02 |
| Employee新会话→展开记忆面板→real | 来源问题独立输入，不变更个人进度或记忆 | 03 |
| 点击试用此用户上下文 | 实际/answers为ANSWERED，有Alpha claim | 04 |
| 点击[E1]查看原文 | 当前授权读取成功，版本与文本核对通过 | 05 |
| 切英文 | Evidence-backed answer，不新增生成POST | 06 |
| 刷新记忆 | 读取记忆并清除临时预览，不重新生成 | 07 |
| 普通知识Agent发送Alpha policy | 实际父run完成并保存KNOWLEDGE_RESULT | 08 |
| 历史回答点击引用 | 当前原文与原引用一致 | 09 |
| 刷新历史 | 持久回答继续可读，不新增生成POST | 10 |
| 历史回答切英文 | 英文状态/引用可读，不重新生成 | 11 |

04/05/06处于记忆面板内部滚动区，当前截图裁掉了部分底部内容；API及DOM验证通过，不能把这些截图描述为已完整显示引用原文。09为父chat的完整来源展示；补聚焦截图另记录，不能覆盖此次限制。

父授权追加一次独立预览补拍12/13：没有重复生成父chat；明确新增一次/answers请求，预期新增generation和judge各一次。脚本滚动记忆面板内部区域至引用原文，并用元素与容器矩形断言原文段落完全可见。额外预览traceId为5b3b59b6-90f3-4966-937e-ecaf3f4a4d5d，开始时间2026-12-11T15:41:55.465Z；新增账户与HTTPS请求增量待父独立PG/模型日志核对。此补拍不覆盖04/05原记录。

普通chat最初脚本使用错误CSS `.msg.assistant`，等待超时；真实页面当时已成功。保留failure.json与私有DOM证据，修正为`.msg .knowledge-answer`后只读重开同会话继续08–11，没有重发生成。另一次持久run读取脚本未等待登录完成即GET得到401，增加明确登录完成等待后成功；均为测试同步/selector错误，没有改产品或fixture来凑通过。

会话ba2dec3e-927e-4618-8c77-5a65cb9834fc的唯一持久run与RUN_STARTED.runId均为eac14a98-ad75-48d4-81de-1e0c5590603f，completed/ANSWER_READY。父独立PG观察账户eac…为父chat、3cfa4678-655f-49d9-93e8-821aa762b999为独立预览；各accepted2/spent10/reserved0，共4次SETTLED actual5；模型私有日志也为generation2/judge2。页面自身没有证明账本，须与父独立证据一起阅读。

observations.json记录实际触发的两个业务POST及只读恢复零新增POST，不含凭据或Cookie。全部操作在合成验收账号与新浏览器上下文中完成，不触及用户个人笔记/掌握情况。配额拒绝阶段待父独占切策略后另记录。
