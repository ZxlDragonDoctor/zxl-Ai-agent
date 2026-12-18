# 完整备份恢复与阅读位置回归

实际故障和原因见[实现说明](../../learning/graph-reader-progress-restore.md)。[修复前失败](../lesson17-auth-mode-2026-12-18/graph-ui-before-scroll-fix.json)保留了空备份恢复后多出滚动记录的深比较失败；不是据此推断笔记丢失。

| 操作 | 实际断言 | 截图 |
| --- | --- | --- |
| 导入含笔记、状态、位置240、固定时间戳和另一节点的完整备份 | 整个导出 JSON 与备份相等，阅读 DOM 位置240 | [24](24-rich-backup-restored.png) |
| 恢复后用鼠标滚轮滚动 | 新位置持久化，笔记/状态与另一节点不变 | [25](25-user-scroll-still-persists.png) |
| 切换节点、返回、再次恢复 | 节点位置独立；再次导出完整深比较相等 | [26](26-restore-after-node-switch.png) |
| 再恢复空备份 | records严格为空，阅读位置0 | [27](27-empty-backup-restored.png) |

[自动页面断言](reader-progress-observations.json)全部通过，页面脚本错误0。截图由真实生产构建页面取得并人工查看；阅读卡有意滚到备份位置，因此图24从卡片中部开始。测试使用独立浏览器上下文和合成笔记，不读取个人浏览器资料；没有真实模型或业务调用。本批源码摘要、构建与自动化范围见[固定版本](source-verification.json)。
