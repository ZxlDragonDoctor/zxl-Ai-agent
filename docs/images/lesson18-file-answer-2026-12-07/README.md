# 统一页面文件问答验收

2026-12-07，独立file_answer_acceptance PostgreSQL、主服务18671、worker18674、前端18672。实际固定Docker及正式PG预算参与执行；模型HTTP18675为明确的本机固定SSE测试服务，凭据为合成值，不连接真实供应商。使用干净后端归档与仅本批前端文件构建，未加载用户未提交的其他前端改动。

| 操作 | 实际结果与截图 |
| --- | --- |
| 在统一对话选择文件摘录问答，文档与问题分开填写 | [01](01-separated-input.png)：POST仅conversationId/question/document，脚本逐字段核对，不发送文件名或路径 |
| 提交并等待终态 | [02](02-answer.png)：收到带[F1]的fixture回答，RUN_STARTED后文档草稿清空，展示授权产物卡 |
| 读取产物 | [03](03-authorized-read.png)：实际授权GET，正文与提交的合成文档一致；用户消息只含问题 |
| 选择含无效UTF-8字节的md文件 | [04](04-invalid-file.png)：拒绝解码，文档仍为空，发送按钮禁用；没有按扩展名信任内容 |
| 读取有效本地文本文件 | [05](05-local-file.png)：arrayBuffer经严格解码后显示正文，未发送文件名 |
| 清空文档 | [06](06-clear-document.png)：正文清空，发送按钮禁用 |
| 切换英文 | [07](07-english-document.png)：文档说明、控件及独立问题输入保留 |
| 填入未提交草稿后切换其他会话 | [08](08-conversation-change.png)：文档草稿清空，不继承到其他会话 |

逐项结果见[observations.json](observations.json)。脚本target/lesson18-file-page.cjs使用真实页面和API，实际检查三字段、F1、授权读取，并从正式conversation GET核对持久化用户消息只含问题、不含合成文档标记。脚本曾有回答选择器、用户头像断言和相对API URL错误，均修正后复跑；不是产品安全缺陷，不把失败计作通过。

独立核对受控模型请求，实际用户消息JSON中question与untrustedEvidenceData分开，来源为FILE_ARTIFACT，仅有sourceKind/citation/contentSha256/truncated/text，工具集合为空。原始请求只存本地私有目录，未提交凭据、Cookie或模型请求头。固定fixture回答与usage不证明真实模型的理解、计费或抗注入质量。

前端12项API检查及54项知识回归、生产构建通过，日志target/lesson18-file-ui-{all-tests,knowledge,build}.log。此批不覆盖文件模型的浏览器中途撤权/执行取消、角色切换、所有移动端状态、PDF解析或54例供应商评估；不代表整课完成，个人掌握和笔记未改。
