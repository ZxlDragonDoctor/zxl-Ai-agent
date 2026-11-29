# 第10课：真实Worker版本升级与旧历史兼容

2026-11-29，原持久CLI1.4.1/Server1.28.0、SDK1.31.0及同PG库保持运行。旧Worker来自b01ea0d首次课堂进程，新的命令实现为c443a27；实现版本变化不改变输入DTO的version=1。

1. 旧Worker5392创建upgrade-old流程并进入WAITING_CONFIRMATION，CLI独立导出此时11事件，仅有Draft，无Version。
2. 核对PID/命令行后只停止自有旧Worker，新Worker12456注册ReviewDraft。服务14248及持久文件不变，未清库或重启整个环境。
3. 首个立即Query返回FAILED_PRECONDITION/no recent poller：进程ready日志不等于服务已见poller。保留失败，新Worker一直存活；稍后重读成功，没有因观察失败再重启进程或重建流程。
4. 原等待流程在新Worker下仍WAITING_CONFIRMATION；发送confirm后SUCCEEDED，22事件仍只有Draft/Create，没有ReviewDraft/Version标记。
5. 新建upgrade-new流程，在确认前多执行ReviewDraft，历史29事件含固定Version marker=lesson10-draft-review/1；confirm后SUCCEEDED。两次创建均注入提交后响应丢失，幂等重试不另建单。
6. 独立psql分别核对旧/新operation各1条ticket。worker-upgrade-observation.json保存脱敏命令序列与版本标记；没有保存凭据或主机名。

普通Chrome使用固定UI2.58.1，无bypassCSP：分别点击旧/新运行，显式切Timeline，再切Event History、刷新，01/02/03为各阶段截图，pageerror为0。初次脚本假定点击新运行总进入timeline，但UI会保留上次history标签；改成显式点击Timeline后完整重跑成功，未误报产品故障。新历史截图滚动到Version事件。

固定合成旧历史的自动化与此次真实服务分别记录。独立模块verify22项通过，0失败/错误/跳过，包括真实PG取消竞争；不是22次真实服务升级。这个单元只证明该特定命令变化的顺序Worker升级，不是多版本混合领取、任意旧历史、SDK升级、生产集群或供应商取消。精确PG提交后杀Worker的窗口仍待补。
