# 第10课：真实Temporal持久服务与Worker恢复

2026-11-29，独立Java17模块、SDK/testing1.31.0，CLI1.4.1（Server1.28.0/UI2.39.0）。官方Windows amd64 ZIP摘要已核对，见restart-observation.json。SQLite只保存本地开发Temporal历史，真实PostgreSQL lesson10_temporal/lesson10_demo保存工单及幂等操作。未改主应用调度器或历史库。

## 实际过程

1. 新流程recovery-20261129-01完成Draft Activity并进入WAITING_CONFIRMATION，绝对截止为启动后1800秒。
2. 核对本批Worker及服务PID/命令行/CLI摘要，停止Worker28948；此时通过真实Client发送confirm，服务持久记录信号。
3. 停止本批服务5560，使用原SQLite文件重启为14248，health返回SERVING。新Worker5392加载同版代码恢复历史。
4. Create Activity提交真实PG后注入RESPONSE_LOST，第二次尝试读取原回执，流程SUCCEEDED。独立psql查询：ticketCount=1、operationCount=1、receiptLinked=true。
5. CLI导出历史实际含22事件，Draft attempt1，Create attempt2，confirm信号1条及完成事件1条，见脱敏汇总JSON。原运行ID未变；未再次启动新Workflow来冒充恢复。

## 测试与页面

父级独立运行模块test：15项通过，失败/错误/跳过均0，包括10项Temporal测试环境、4项真实PG、1项两者集成；日志位于本地target/lesson10-live/parent-tests.log。测试环境不能替代上面的真实服务记录。

正常Chrome打开官方UI得到白屏：模块资源返回200，但动态import被HTML中的CSP script-src strict-dynamic阻止，01-normal-browser-csp-failure.png保留失败。仅为诊断，在独立本地浏览器context设置bypassCSP=true后查看运行列表、点击流程进入历史、等待真实结果及事件加载完成，02/03为该诊断截图。它们不证明普通浏览器成功、不证明生产安全头配置，未修改用户浏览器或系统策略。

## 未覆盖

不是生产Temporal集群、付费模型、生产鉴权审批或跨版本历史兼容；确认Signal仅为教学输入。没有在数据库提交精确瞬间杀Worker，也未验证该课的PG进程重启及取消提交竞态。内置旧UI失败记录保留（独立新版UI已另行通过），固定旧历史与版本演进仍待完成，第10课保持进行中，个人学习状态不变。

课程图谱页面另已实测：04中文阅读卡、05英文切换、06切2D保留源码入口、07第26课在途恢复入口。37项图谱回归通过，生产构建成功（仍有既有大分块警告）。该前端为工作区构建，不与官方Temporal开发UI的正常CSP失败混为一项。

## 正常浏览器修复复验

官方[问题4125](https://github.com/temporalio/ui/issues/4125)与[UI2.58.1发布记录](https://github.com/temporalio/ui/releases/tag/v2.58.1)确认修复Chrome158+的strict-dynamic白屏。使用已核验digest的官方UI镜像2.58.1（详见fixed-ui-observation.json），只绑定本地18433并连接原CLI/Server17333；原SQLite/Worker/运行ID保持不变。未替换或篡改旧CLI二进制。

普通Chrome160，无bypassCSP：08运行列表→点击原运行→09时间线（Create两次尝试与SUCCEEDED）→点击Event History→10事件列表→刷新→11仍显示同一结果。pageerror为0，流程退出0。修复复验的页面为独立UI2.58.1，原CLI内置18333仍是旧UI且保留失败，不能互相冒称。最初自动化使用旧版路径/链接角色等待超时，依据新版DOM调整为实际timeline与Event History入口后完整重跑成功；未把脚本等待超时误报为后端故障。

修复状态同步后的课程截图为12中文、13英文、14切2D、15第26课入口；37项图谱测试及生产构建再次通过。早期04–07保留当时状态，不替换历史截图。

云端分层验证：源码f6e7662的独立Temporal+PG流水线运行46274664090成功，模块报告门禁拒绝缺类/少于15项/失败/错误/跳过；同源码主项目流水线46274664054的Java及前端交付任务均成功。这不替代本地真实服务重启或普通UI实测。
