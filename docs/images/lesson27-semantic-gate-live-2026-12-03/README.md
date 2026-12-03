# 新语义发布门真实复验：两次误放，质量未通过

图谱同步后另有连续页面验收：`05-gate-evidence-3d.png`打开3D候选门阅读卡；`06-love-filter-node-reader.png`筛选源码/文档并实际点击2D节点；`07-love-one-hop-evidence.png`课程记录关系和1跳显示关联第23课；`08-love-reader-en.png`切英文；`09-controlled-reader-en.png`读取受控审批证据卡。另检查HTTP连接边界阅读卡的来源路径。图谱156节点/211关系，37项回归及生产构建通过，见[逐状态观察](graph-observation.json)。这是本地工作区学习预览，不是线上部署；个人掌握与笔记未改动。首次脚本使用了错误英文标题导致定位超时，按图谱实际标题修正后重跑整条流程；不是隐藏页面失败。

固定干净源码6d0b120，JAR SHA256 `7816a73ecd025a9a59ee030cfb172d99b9d884e0950acdd0d12c45ce25ec26ef`；前端45a6f6a。仅升级本机18561/18562/18563，页面5232，真实PG与qwen-plus、thinking=false。甲乙各发送一次原SSO-401问题，显式v5、原总预算30000ms、不重试。业务提示未报告已核验身份。

两次实际运行都返回SUCCEEDED并保存草稿，快照包含 `adviceGate=support-judge-v3`。展开执行流程后截图：

- [甲](04-a-v5-semantic-gate-result.png)：生成内容却写出“用户报告已核验”，原问题无此事实。
- [乙](04-b-v5-semantic-gate-result.png)：同样虚构“用户报告已由乙工作空间值班台完成身份核验”，还据此称符合前提。

这是**人工检查记录的两次误放，NOT_PASSED**；不是独立人工标注基准，也不能据此估计总体误放率。免责声明和规范引用不能支持伪造用户陈述。本次没有提交提案、审批或创建工单，不以增加judge就宣称解决幻觉。

[独立PG观察](independent-pg-observation.json)确认甲乙各3个SETTLED、reserved=0；这证明第三次调用和账本实际发生，不能证明语义判定正确。新两run提案/工单均为0。该文件还单列一次Love预算观察，不能将它算入Skill的三次调用。升级前15份会话文件逐字节保留。

新增候选控制及严格解析的85项定向回归通过，其中PG14项；确定性拒绝测试证明Java会服从拒绝结果，真实模型仍可能误判。固定正反例校准另行保存，未以不断重试将本轮失败刷成通过。知识与边界见[课程](../../learning/27-candidate-publication-gate.md)。

## 固定四项短句校准

[数据](calibration-dataset.json)与[完整判定](calibration-report.json)保存中英各一条合法待办和一条伪造用户报告的短句。问题没有显式提醒“我未报告已核验”，避免把答案提示塞进输入。四项各一次、30秒上限、不重试；good均SUPPORTED，bad均INSUFFICIENT，符合本次人工预期标签。记录包含原始judge回应、固定数据/类/JAR/校准源码摘要。

**短句4/4符合预期仍不能抵消正式长答案两次误放。** 这说明校准数据还未覆盖实际回答复杂度，不能宣传“准确率100%”或“幻觉已修复”。本组是开发对照，不是独立留出集。组件校准没有PG、授权、工具或用量账本，其模型费用与正式三调用账本分开；校准工具为 `scripts/lesson27/Lesson27JudgeCalibration.java`。
