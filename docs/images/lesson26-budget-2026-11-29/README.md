# 第26课预算进程故障与第27课入口

新增TokenBudgetProcessRecoveryPgTest使用专用真实PG及独立producer/consumer JVM：producer在reserve80、dispatch（另一场景UNKNOWN）实际PG提交后写ready，父仅强制结束测试自有进程；不同PID的consumer确认预留保留、旧/新运行超预算拒绝、UNKNOWN禁止退款/直接结算，DISPATCHED仅显式受控settle40并校验重放。40是夹具数值，不是供应商用量。五类真实PG回归17项通过，0失败/错误/跳过；首轮直接通过是补覆盖，不是生产bugfix。没有调用供应商或实施运维reconcile。

图谱37项回归与生产构建通过，保留大chunk警告。5212是工作区构建预览，连接真实授权后端；独立浏览器未改个人掌握/笔记，工作区已有其他未提交页面改动，不冒充干净云端版本。

| 操作 | 预期与实际 | 截图 |
| --- | --- | --- |
| 第26课阅读卡 | 中文范围、预算故障说明路径可读 | [中文](01-course-zh.png) |
| 切换英文 | 同课内容和边界保留 | [英文](02-course-en.png) |
| 切换2D | 阅读卡保留，可定位TokenBudgetProcessRecoveryPgTest | [2D](03-course-en-2d.png) |
| 打开第27课 | 仍为计划状态，完整双租户业务验收任务入口可见 | [下一课](04-next-lesson27.png) |

截图验证课程内容与入口，不是真实模型等待/PG在途事务故障或业务页面预算演练。第27课当前只有完整任务定义，没有宣称工程已完成。第26课剩余故障矩阵仍须逐项实施、独立记录版本和边界。
