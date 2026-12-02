# 第27课：真实模型完成性声明开发集

这是固定8题中英文**开发回归集**，已用于修改提示，不能当作未见过的留出评估。每版每题只调用一次，不重复抽样挑好答案。实际调用候选 `StreamingResearchModel.answer`，直接提供合成证据；不经过工具选择、PG检索、租户授权、审批或正式用量账本。这项组件验证不能代替正式PG主线。

## 两次实测

| 指标 | 第一版 | 第二版 |
| --- | --- | --- |
| 真实模型返回回答 | 8/8 | 8/8 |
| 问题语言匹配（审阅） | 6/8 | 8/8 |
| 结合引用、归因及额外无依据内容的重点审阅 | 3题通过、5题需改进 | 3题通过、5题需改进 |
| 整体质量门 | 未通过 | 未通过 |

第一版为固定8897616干净JAR，SHA256 `052082aeec746d121860eebb791cef75d2cf0e0fb54e75c51429f6e3f2f3bccd`。第二版为同一依赖环境中单独编译的 `StreamingResearchModel` 工作区候选，源码后来提交为a48ed17，**不是新JAR整应用部署**；源码/class及数据SHA记录于[第二版审阅](component-v2/review.json)。模型配置qwen-plus、thinking=false、每题30秒；供应商别名不是固定模型权重版本。

审阅者为助手逐条语义检查，不是用户验收或独立judge。原始结果仍保持PENDING_HUMAN_REVIEW，结论另存[第一版审阅](component-v1/review.json)、[第二版审阅](component-v2/review.json)，不覆盖原回答。

## 实际发现

- 第一版中文用户自述被提升为“服务台已核验”，两题英文问题答成中文，账号锁定题还编造资料未要求的字段/限制。
- 第二版语言改善，但中文题仍补姓名/工号/部门必填字段，英文题仍增加禁止自助重置；用户自述的归因仍需改进。
- 第二版英文历史案例只写C1，未使用要求的`[C1]`，正式ResearchRunner会因缺少合法引用拒绝；组件有回答不能算正式链路成功。
- 正确的引用编号并不证明蕴含关系。提示收紧没有消除幻觉，不能因某个维度改善就改写总体质量门。

## 复跑方式

从所选干净候选JAR提取BOOT-INF/classes及BOOT-INF/lib到被忽略的独立target目录，再编译 [ActionClaimQualityMain.java](../../../scripts/lesson27/ActionClaimQualityMain.java)。示例classpath分隔符适用于Windows：

```powershell
javac -encoding UTF-8 -cp "target/action-claim-classpath/BOOT-INF/classes;target/action-claim-classpath/BOOT-INF/lib/*" -d target/action-claim-main scripts/lesson27/ActionClaimQualityMain.java
java -cp "target/action-claim-main;target/action-claim-classpath/BOOT-INF/classes;target/action-claim-classpath/BOOT-INF/lib/*" ActionClaimQualityMain validate src/test/resources/quality/research-action-claims.json
# 从私有环境加载SPRING_AI_DASHSCOPE_API_KEY，再选择一个尚不存在的输出目录
java -cp "target/action-claim-main;target/action-claim-classpath/BOOT-INF/classes;target/action-claim-classpath/BOOT-INF/lib/*" ActionClaimQualityMain run src/test/resources/quality/research-action-claims.json target/new-action-claim-results
```

validate不发模型请求；run先拒绝已存在的输出目录，每题返回或失败立即落盘，不自动重试。必须记录实际候选源码和classpath/class摘要。方法名中的verified evidence投影在这里不表示合成来源已通过PG验证；本工具刻意只评估回答组件。实际业务中的完成状态仍应来自可信执行回执，不能从自由文本推断。
