# 第十课补充：固定旧历史与安全版本演进

日期：2026-11-29。模块：`lesson10-temporal`，Java 17、Temporal Java SDK/testing **1.31.0**。

## 为什么改一段 Java 也会影响旧流程

Workflow 恢复时会重新执行代码，并把代码产生的命令与已保存的事件历史对照。假设旧代码第一个命令是 `Draft`，直接在前面插入 `ReviewDraft`，历史中已经存在的 `Draft` 事件就无法匹配新的命令。这叫非确定性，不是重新请求一次模型能解决的问题。

业务 `operationId` 解决“一个业务操作是否写入过”的问题，Workflow 版本标记解决“恢复时应该生成哪组命令”的问题，两者职责不同。不能把 operationId 加版本后缀来规避历史冲突，那会把同一业务变成多个操作。

## 已实现的版本化变化

当前新执行在草稿生成后、等待用户确认前，增加一个受控 `ReviewDraft` Activity，检查说明非空。这个步骤不修改草稿、不调用模型，也不授予生产审批权限。说明为空属于永久 `INVALID_TICKET` 错误，不能进入确认和工单写入。

`TicketWorkflowImpl` 在新增命令的位置调用：

```java
int reviewVersion = Workflow.getVersion(
    "lesson10-draft-review", Workflow.DEFAULT_VERSION, 1);
if (reviewVersion >= 1) {
    // 保留原绝对截止，并调用 ReviewDraft Activity
}
```

- 回放已经经过该位置、但没有此标记的旧历史时，得到 `DEFAULT_VERSION`，保持旧的命令序列，跳过新增 Activity。
- 第一次实际执行到此版本点时得到 `1`，历史记录 `Version` 标记及稳定 changeId，随后调用新 Activity。
- 再次恢复有标记的历史时，读取已经记录的版本；不会按当前配置重新选择版本。
- `operationId`、原始 `deadlineAt`、指纹规则、工单事务和回执不因版本化而改变。新旧历史兼容和数据库幂等继续分别验收。

新 Worker 必须注册 `ControlledDraftReviewActivities`。本批更新独立 `DemoMain` 及测试 Worker 的注册代码，没有重新部署或停止既有运行服务。

## 固定旧样本，避免把同版即时回放当成兼容性

固定资源位于 `lesson10-temporal/src/test/resources/history/ticket-workflow-v1.json`，在修改 Workflow 前，从已提交基线 `b01ea0d` 的 SDK 原始历史导出中冻结。来源是受控测试环境，未使用真实业务/模型数据。全部 identity 已去敏，base64 payload 已解码审查，枚举保留 SDK 完整名称。

SHA256 为 `c233f00b8fb3f5903fba19d8562beb0e2c153404dc9ca0ae910249e360cc7fdb`。完整性测试确认摘要、无 Version 标记、无 ReviewDraft 命令；测试不会重新生成或替换资源。详细来源见资源旁的 README。

原有“运行完马上导出再用同一代码回放”的用例保留，它只检查同版回放。新的 `HistoryVersioningTest` 使用冻结的旧历史，覆盖另一个独立边界。

## 实际红灯和通过证据

首轮先写测试再改 Workflow，执行 `mvn -f lesson10-temporal/pom.xml -Dtest=HistoryVersioningTest test`：

1. 旧代码回放固定 v1 样本成功，确认样本可读。
2. 测试专用的未版本化插入产生实际失败：事件 5 的旧 `Draft` 与新 `ReviewDraft` 不匹配，SDK 报 `io.temporal.worker.NonDeterministicException` / `TMPRL1100`。
3. 新执行用例预期新 Activity 执行一次，旧实现实际为零，测试失败。

然后通过 getVersion 分支修复。未版本化失败现保留为严格负例：必须含 SDK 非确定性类型及命令匹配错误标识；不是接受任意异常。SDK 测试服务把远程异常序列化到回放错误消息，所以负例核对远程类型和 `TMPRL1100`，不假装 JVM cause 链保留了远程类型。

新增验证包括：固定 fixture 摘要、旧历史在新代码下回放、无版本化结构变化被拒绝、新执行只调用一次 ReviewDraft、历史中的 changeId 和版本恰为预期值、业务 operationId 和写入截止未改变、新版历史回放不再次调用 Activity，以及新说明为空时在写入前失败。

完整独立模块 `mvn -f lesson10-temporal/pom.xml verify` 使用合成教学库的环境变量，实测 **22 项通过 / 0 失败 / 0 错误 / 0 跳过**：`HistoryVersioningTest` 4 项、`TicketWorkflowTest` 11 项、`PgTicketStoreTest` 4 项、`PgWorkflowTest` 1 项，以及另批增加的 `PgCancellationRaceTest` 2 项。真实 PG 仍使用独立 `lesson10_temporal` 数据库，不删除既有演示工单。

不把编译或旧运行截图当作新版服务已部署的证明。日志位于模块 `target/versioning-red.log` 与 `target/versioning-final.log`，不提交本地构建产物。首轮红灯为 3 项中的 1 失败、1 错误、1 通过；修复后新增的 4 项版本演进用例全部通过。

## 升级规则和仍未验证的范围

changeId 是历史契约，应保持稳定；不要在还有旧历史需要恢复时删除 `DEFAULT_VERSION` 分支或提高最低版本。以后新增第三种命令序列，增加版本并保留仍需支持的分支和固定历史样本。DTO 中的 `version=1` 是输入结构版本，本次 getVersion 返回的 `1` 是流程命令版本，两者不能混为一谈。

本批证明固定受控旧历史与本次新增步骤的兼容性。父级后续已在真实持久服务完成旧Worker停止/新Worker启动的顺序版本升级，并核对旧/新流程及PG各1张工单，见[真实升级与页面](../images/lesson10-versioning-2026-11-29/README.md)。这不是多版本Worker同时领取、跨SDK升级或任意生产历史回放。正式上线还要验证部署版本路由、旧分支保留范围、回退限制和实际历史样本，不能仅靠本次单元测试宣称生产升级无风险。

官方固定版本依据：[Workflow.getVersion API 及示例](https://github.com/temporalio/sdk-java/blob/v1.31.0/temporal-sdk/src/main/java/io/temporal/workflow/Workflow.java#L839)、[无标记历史的 DEFAULT_VERSION 行为](https://github.com/temporalio/sdk-java/blob/v1.31.0/temporal-sdk/src/main/java/io/temporal/internal/statemachines/VersionStateMachine.java#L277)、[版本标记格式](https://github.com/temporalio/sdk-java/blob/v1.31.0/temporal-sdk/src/main/java/io/temporal/internal/history/VersionMarkerUtils.java#L17)。源码查阅日期 2026-11-29，测试没有依赖 internal API。

取消竞争另有2项真实PG测试：默认TRY_CANCEL下，流程先取消而Activity尚未返回时，已提交工单与原回执保持；写前零写来自明确标注的测试守卫，不是SDK自动取消任意I/O。父级再次独立verify共22项通过，日志target/lesson10-live/parent-versioning-verify.log。
