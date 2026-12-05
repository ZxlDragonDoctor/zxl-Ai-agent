# 第18课：真实Docker、HTTP Worker与授权产物集成

更新：2026-12-06。自动化集成证据，尚不代表页面验收或整课通过。

## 实际环境与范围

- 从干净 `9b6e7f4` 的 Git archive 创建独立验证目录，仅叠加新增集成测试及授权测试DB guard增量。
- 专用 PostgreSQL 16.16：`127.0.0.1:15497/lesson18_artifacts`；测试仅注入白名单三个DB环境变量，凭据不输出。随机 `excerpt-it-*` 主体/租户/run，收尾按execution→tenant→subject清除本次fixture。
- 使用实际Linux Docker固定镜像 `zxl-lesson18-excerpt:local`，真实 `ArtifactProcessSupervisor` 启动Python桥接及Docker。没有mock Docker、没有宿主摘录回退、没有模型调用。
- 本批镜像实际ID：`sha256:d03ff421e40c396998661cad2d0b3aa94ada8a2633617097a598f1447feaecde`。
- 同JVM内启动真实 `ArtifactRuntimeAuthority`、loopback HTTP Worker、`ArtifactRuntimeClient`、`ControlledArtifactService` 和 `ArtifactCoordinator`。不启动或重启当前主应用Java服务。
- SQLite隔离路径为工作区 `target/lesson18-real-integration/control.sqlite3`。Python桥接子环境不包含PG密码。

## 已观察结果

`ArtifactExcerptIntegrationPgTest.realDockerExcerptIsSavedReadDeletedAndRevocationStillDeniesRead` 已两次实际通过：中文/emoji原文经真实容器返回前240码点；INPUT/OUTPUT写PG；正常授权读取与原文前缀相符；事件顺序REQUESTED→QUEUED→STARTED→COMPLETED，工具事件仅元数据；执行表及worker派发表清理均为CONFIRMED；删除INPUT后不可读，撤销原会话后OUTPUT不可读。数据库与内容断言在清除fixture之前执行，未保留正文。

第二项在真实DISPATCHED回调撤销membership。受控FAILED、无TOOL_COMPLETED、PG零OUTPUT已成立；修复前主执行表cleanup_status为UNCONFIRMED，未达到确认要求。根因是worker确认清理后发布授权失败，外层FAILED帧仍硬编码cleanupConfirmed=false，主端因此保守保留UNCONFIRMED。

首轮 `target/artifact-real-integration.log`：2项/1失败，失败先来自测试过窄地预期SecurityFailure；实际Gateway以受控FAILED返回。修正为符合接口的FAILED断言后，`target/artifact-real-integration-final.log`：8项/1失败/0错误/0跳过（2026-12-06 02:57:47），准确暴露上述cleanup差异。其中真实Docker成功链通过、授权PG5项通过、精确CI DB guard离线1项通过；不记整个批次全绿。

## 修复与最终复验

父任务授权后，为worker增加仅局部保存的清理事实：只有实际outcome确认且`authority.confirmCleanup`成功后才置true；后续发布授权拒绝时FAILED帧带该事实。未改`checkPublish`，未恢复RESULT或正文；确认写入本身失败仍返回false。

专用loopback回归先实际失败：`target/artifact-cleanup-fact-red.log`，5项中1失败。修复后干净archive加本次拥有文件重跑真实集成及相关HTTP/授权专项：`target/artifact-cleanup-fact-green.log`，2026-12-06 03:02:11+08，**13项全部通过，0失败/错误/跳过**。其中真实Docker集成2项、真实PG授权5项、loopback/Python协议worker5项、CI DB guard1项。只有前两项属于真实Docker，不能把其他fixture测试也标成真实Docker。

真实撤权失败链最终确认两张执行/派发表cleanup均为CONFIRMED、零OUTPUT，且没有完成工具事件；已清理不等于取得读取或发布授权。测试结束后额外执行Docker容器列表检查，固定`zxl-lesson18-excerpt-`前缀无残留。fixture按自有ID收尾，未触碰旧demo数据。

## 启用与边界

真实Docker类必须显式设置 `LESSON18_REAL_DOCKER_TEST=true`，并提供受信的runtime目录、绝对SQLite路径及专用DB。本次已移除条件跳过：缺少明确启用开关时直接失败。enterprise-ci负责构建固定Docker镜像并注入隔离控制库和runtime目录，完整测试默认包含本类，不添加manual排除。普通授权PG测试允许本地专用lesson18_artifacts；仅 `GITHUB_ACTIONS=true` 才允许精确loopback:5432/enterprise_ci，禁止泛放任意生产DB。

这里的metadata-only指工具输出及assistant；既有原始用户消息仍按统一会话设计保存，产物TTL不覆盖该消息。未执行当前页面按钮/会话切换截图、生产独立worker部署、真实模型、文件挂载或任意命令能力验收。原失败日志保留，最终通过不覆盖先前失败。

CI强制执行模式本地复验：target/artifact-ci-required-green.log，2026-12-06 03:05:17，13项全通过、零跳过；清单检查206类，CI196类、原有manual10类不变。这只是本地实跑与清单证据，远程Linux工作流结果需另行检查。
