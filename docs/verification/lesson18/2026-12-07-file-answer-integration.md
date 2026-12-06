# 文件产物回答链：真实Docker与本机模型传输集成

2026-12-07，在干净HEAD加本次测试文件的隔离归档中运行 `FileArtifactAnswerIntegrationPgTest`：4项通过，失败、错误、跳过均为0。未改生产类，未连接真实模型供应商，未部署线上。

## 实际调用范围

测试使用真实 `ArtifactCoordinator → ArtifactRuntimeClient → loopback ArtifactRuntimeWorker → Python bridge → 固定Docker摘录器`，产物写入原专用 `15497/lesson18_artifacts` PostgreSQL 16.16，再通过当前主体授权读取OUTPUT，交给实际 `DashScopeAgentStreamer`。每轮独立SQLite控制库位于本机忽略的 `target/lesson18-artifact-private/file-integration-final-*/`，不复用旧QA控制库。

模型HTTP端是明确受信、固定回复的本机SSE fixture，不是供应商。fixture用于检查实际请求形状、传输、取消与正式用量记账，不能证明模型语义正确或抗提示注入表现。

| 场景 | 实际断言 |
|---|---|
| 正常回答 | 真Docker处理241个表情码点，OUTPUT恰为前240个；入模question与FILE_ARTIFACT来源分离，truncated=true，没有tools或actor信息；当前授权PG读取正文一致 |
| 模型完整回复后撤权 | 真实stream调用返回后，受信测试钩子撤销成员资格；最终OUTPUT重读拒绝，调用方没有取得最终回答；产物事件不含正文 |
| 模型完整回复后取消 | 同一测试钩子发取消，迟到回答被抑制；不修改已经成功、已经清理的摘录执行事实 |
| 预算禁用或缺失 | 在派发前拒绝；该actor的artifact数、dispatch claim数及模型HTTP请求数均为0 |

每个实际调用模型fixture的场景均从真实PG核对：accepted_calls=1、spent_tokens=5、reserved_tokens=0，唯一call为SETTLED、actual=5。3/2/5来自固定fixture明确报告的usage，不是供应商回执，不据此声称真实token计费已验。

固定镜像ID为 `sha256:d03ff421e40c396998661cad2d0b3aa94ada8a2633617097a598f1447feaecde`。最终独立SQLite库有3条SUCCEEDED/VERIFIED记录；按各记录的实际容器名逐项查询Docker，均不存在残留容器。脱敏结构化记录见 [JSON证据](2026-12-07-file-answer-integration.json)。

## 可重复入口与红绿边界

必须显式设置 `LESSON18_REAL_DOCKER_TEST=true`、独立绝对路径 `LESSON18_RUNTIME_DB`、脚本目录 `LESSON18_RUNTIME_DIRECTORY`。本地数据库仅允许 `127.0.0.1:15497/lesson18_artifacts`；只有 `GITHUB_ACTIONS=true` 时额外允许既有enterprise-ci的 `127.0.0.1|localhost:5432/enterprise_ci`。缺环境、数据库或Docker均报错，不skip，不回退fixture Docker。

```text
mvn -o -f <clean-checkout>/pom.xml -Dtest=FileArtifactAnswerIntegrationPgTest test
```

首先未提供真实Dockeropt-in执行，4项均以明确环境错误拒绝，记录在 `target/lesson18-file-integration-environment-red.log`。这是环境失败关闭的红证据，不是生产功能缺陷红证据，也没有故意修改预期答案制造失败。随后显式注入三个LESSON12_DB_*白名单及独立运行配置，最终4项通过，日志 `target/lesson18-file-integration-final.log`。专用数据库凭据未写入文档或输出。

本测试调用正式factory而未穿过主应用file-answer控制器、统一页面和会话历史落盘；该层的撤权/取消断言不冒充完整浏览器端到端验收。也未执行真实供应商、54例独立攻击矩阵或数据库服务器重启。
