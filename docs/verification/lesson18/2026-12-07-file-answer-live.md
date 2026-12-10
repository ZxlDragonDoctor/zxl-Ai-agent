# 第18课：真实模型文件问答单例

2026-12-07使用隔离应用及合成测试账号，正式文件接口完成一次正常请求。模型端为DashScope HTTPS兼容接口、qwen-plus，没有使用本地固定SSE模型。运行JAR摘要和同run轨迹摘要见[脱敏记录](2026-12-07-file-answer-live.json)；本地配置、凭据和原始日志不入库。

文档为“发布流程：发布前必须完成自动化回归测试。”，独立问题为“文档要求发布前先做什么？请只回答这一项并引用来源。”。持久答案为“完成自动化回归测试[F1]”，SSE终态与持久run一致。PG只读核查该run预算账本：accepted_calls=1、spent_tokens=277、reserved_tokens=0，call状态SETTLED且actual=277；execution为SUCCEEDED，execution与dispatch的cleanup均CONFIRMED。未自动重试。

浏览器重新登录隔离服务、打开该历史会话，确认F1答案；点击“读取摘录”后，实际授权读取的60字节内容与原文一致。见[答案](../../images/lesson18-file-live-2026-12-07/01-real-provider-history.png)及[读取结果](../../images/lesson18-file-live-2026-12-07/02-authorized-source.png)。截图为当时有效期内的验收记录，不表示短期产物在以后仍可读。页面复查没有再发起模型请求；专用临时应用及预览在复查结束后关闭。

30秒执行期限及预算预留不等于供应商硬计费上限。277是应用从模型响应结算的token数，不是独立供应商账单审计。该单例不证明独立攻击质量、完整54例/126次评估、MCP来源全链或运行中容器取消通过；第18课仍在实现中。
