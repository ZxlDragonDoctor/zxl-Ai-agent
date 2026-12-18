# 阅读位置与完整学习备份的恢复边界

2026-12-18 实际页面复现：空备份 `records={}` 恢复后，旧阅读卡片的滚动事件又生成 lesson-17 的 `notStarted` 记录，带旧位置 3895 和新时间戳。掌握与笔记没有改变，但完整 JSON 比较失败。此前只测试导入数据模型，没有覆盖 DOM 滚动与导入交错。

现在 `readerScrollSync.ts` 把滚动事件绑定到当前节点、实际阅读元素和同步代际。换节点、开关阅读卡、导入或卸载时，先使旧归属失效并清除旧保存定时器；恢复 DOM 后按备份位置同步，等滚动事件稳定再允许记录用户滚动。过时的帧回调不能修改后继阅读元素，初始零位置和未变化位置不新增个人记录。恢复没有关闭阅读卡，也没有缩小备份比较范围。

五项新自动化覆盖程序化滚动期间拒绝写入、后继节点/元素隔离、卸载、过时同步和零/同位置。图谱相关 **42 项通过**，前端完整 **141 项通过**，生产构建通过（保留既有大分包警告），这些测试范围重叠，不相加。

实际 Chrome 回归另验：带笔记、状态、非零位置和固定时间戳的备份完整恢复；之后真实鼠标滚动仍能保存；连续换节点不污染记录；再次恢复完整 JSON 相等；空备份精确回到空记录和零位置。使用新浏览器上下文与合成笔记，没有接触用户浏览器数据。[逐状态证据](../images/learning-progress-restore-2026-12-18/README.md)

复验脚本是 `scripts/learning/reader-progress-acceptance.cjs`，需要已启动的生产预览和 Chrome。PowerShell 中将 `PLAYWRIGHT_MODULE` 指向已安装的 `playwright-core`，`LEARNING_ORIGIN` 指向 loopback 预览，`LEARNING_EVIDENCE_DIR` 指定新证据目录，然后执行 `node scripts/learning/reader-progress-acceptance.cjs`。脚本新建隔离 context，不继承个人浏览器资料，不模拟业务接口。
