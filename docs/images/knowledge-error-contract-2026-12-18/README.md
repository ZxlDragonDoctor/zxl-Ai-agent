# 双语错误合同与图谱证据卡验收

目录沿用12月18日批次，实际执行已跨入本地12月19日；UTC执行时间与源码摘要见[source-verification.json](source-verification.json)。干净 `48fef3f` 前端加本批四份错误展示源码和最终图谱目录覆盖，前端145项、图谱42项及生产构建通过，保留已有大分包警告。

错误合同使用真实 required 登录和实际受权原文；**仅检索响应由 Playwright 明确重放**，不是本次真实 Embedding 或业务成功证据，不覆盖原先甲向量首次503失败。

| 操作 | 实际结果 | 截图 |
| --- | --- | --- |
| 合同候选→打开来源 | 候选为合同响应，来源为真实当前账号可读原文 | [01](01-fixture-result-with-real-owned-source.png) |
| 重放实际503形状 | 中文固定提示，旧候选与来源已清空 | [02](02-service-unavailable-zh.png) |
| 失败后切换语言 | 同一错误即时显示英文，再切回中文 | [03](03-same-error-en.png)、[04](04-same-error-back-to-zh.png) |
| 未知code与敏感message | 固定兜底，DOM不出现原始敏感串 | [05](05-unknown-error-redacted.png) |

[合同断言](contract-observations.json)记录三次重放响应，真实供应商请求0；身份未模拟，浏览器为独立临时上下文。

图谱另验两个新增证据卡的中英文标题/摘要与文档路径、类型筛选、documented-by关系、二维/三维切换和完整学习备份导出→恢复→再导出深比较：[图谱断言](graph-observations.json)。类型限制为证据时，课程到证据关系因课程端点被过滤而为空，这是预期；随后恢复全部类型确认74条关系和真实连线，再返回3D。个人浏览器资料未被使用，隔离context原始进度已恢复。两组截图已人工查看；自有预览与浏览器已关闭，未停止正式服务。
