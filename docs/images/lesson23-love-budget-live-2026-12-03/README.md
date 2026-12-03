# 第23课：正式角色型Agent真实用量接线

固定干净6d0b120后端（包含04e62cd预算修复），JAR SHA256 `7816a73ecd025a9a59ee030cfb172d99b9d884e0950acdd0d12c45ce25ec26ef`；前端45a6f6a，本机5232。已认证甲员工在统一对话页面新建会话、选择love-assistant，发送一句介绍请求，不请求工具。实际供应商qwen-plus回复，运行completed，见[页面](01-love-result.png)与[浏览器观察](browser-observation.json)。

[独立真实PG检查](independent-pg-observation.json)确认同run的一次模型调用SETTLED、actual与spent一致、reserved=0。它证明正式Provider实际使用预算准入，不代表所有模型入口均覆盖，也没有验证本角色取消、备用路由、供应商账单或工具副作用。

本地升级前检查两租户均无活动run，备份后仅替换核实身份的三个本地进程；升级前15份会话文件逐字节不变，新增测试另建会话。线上部署未变化，个人学习进度未修改。此前18项定向测试与本次真实链分开记录，见[课程](../../learning/23-love-budget-boundary.md)。
