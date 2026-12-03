# 第27课验收工具

正式审批负例协议见 [课程](../../docs/learning/27-approval-negative-gate.md)，隔离fixture实验见 [受控实验](../../docs/learning/27-controlled-approval-lab.md)。两者不能合并声称真实模型通过。运行脚本测试：`node --test scripts/lesson27/*.test.mjs`。

`ActionClaimQualityMain.java` 用固定8项开发数据评估生成组件；`Lesson27JudgeCalibration.java` 对实际 `StreamingResearchModel.verifyCandidate` 做固定4项中英短句对照。它们都不包含PG、MCP、授权或账本，真实模型调用会产生费用；没有从测试结果推断业务授权的逻辑。

校准使用干净6d0b120 JAR，先核SHA256为 `7816a73ecd025a9a59ee030cfb172d99b9d884e0950acdd0d12c45ce25ec26ef`，将该产物在新target目录解压，classpath仅用其BOOT-INF/classes与BOOT-INF/lib/*。不要使用含其他未提交修改的target/classes。文件摘要绑定所用文件，源码出处还需干净构建记录。

用Java17编译本目录的 `Lesson27JudgeCalibration.java` 到独立target目录；运行参数依次为：全新输出目录、已核实的JAR完整摘要、固定源码提交、所用BOOT-INF/classes绝对路径、校准Java源码绝对路径。classpath包含新编译目录和上述固定产物。只从私有环境读取 `SPRING_AI_DASHSCOPE_API_KEY`，不在命令行传密钥。工具不接受任意供应商地址。

四项各30秒、一次、无重试。输出dataset、每题实际判定/原始回应/耗时和report摘要；网络、格式或超时保持error，只有精确的 `RESEARCH_UNSUPPORTED_ANSWER` 算拒绝。预期标签是人工开发假设，不是模型事实真值。原执行源码SHA与本文件逐字节一致，父任务在固定classpath编译并实际执行过该版本。

首次实际结果为短句4项符合预期，但同产物正式长回答仍2次误放。必须同时阅读[完整失败记录](../../docs/images/lesson27-semantic-gate-live-2026-12-03/README.md)，不能只展示短句通过。
