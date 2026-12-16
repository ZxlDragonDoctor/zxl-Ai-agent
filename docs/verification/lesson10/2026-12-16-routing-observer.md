# 第十课混合路由实验：观测失败与接手记录

本记录不宣布混合版本路由通过。实际生产模块配置见 [Worker 部署版本知识](../../learning/10-worker-deployment-routing.md)。

## 已验证的准备和代码

- Java SDK 1.31.0。配置实现源码 `90118b0bf26581632cc1a168572ebb1079888801`，本地新专用 PG 上31项通过，固定源码远程 [CI 49591616881](https://github.com/ZxlDragonDoctor/zxl-ai-agent/actions/runs/49591616881) 同样31项零失败/错误/跳过。
- CLI 1.5.1 / Server 1.29.1，ZIP SHA256 `d3b7982a15f3e5716d55a304f18465f625c144f154e52ac45dcfe288eb642eb3`，EXE SHA256 `ab9d526f448955933cdf7e48a19a72c1a40c213a697a041834e61802b20622ca`。完整 SHA 与官方 Release asset 摘要核对；首次下载超时，保留部分文件。后续严格校验 Range 的807684字节尾段，组合新候选并核对完整 SHA，未执行不完整文件。冗余完整下载最终也超时，没有因它仍在等待而启动另一份服务。
- 两个独立 archive 的实际旧/新实现：旧 `b01ea0dbb10d9d7ab96820ae365d78a3992245db`，JAR `d5f1ad3451e140d0657ec3958b7ab80b44083130f9fae225dcc59732ab0ef0b8`；新 `90118b0`，JAR `f551f0485e74b595300560d7471dc6189396c60ea8194335ee05174eef160eb1`。旧代码无 ReviewDraft，新代码含该步骤，不能只换构建标签冒称代码升级。
- 新 Temporal19365及 SQLite 历史、新 UI19366、独立新 PG19497，仅本实验使用。旧17333、旧UI及共享CI PG未被重置。

## 实际中断点

本地 `target/lesson10-routing-live-47caaa0da65a4578/` 保留原始命令输出和 SQLite。已注册旧部署版本、设置 current，并启动：

- Workflow ID `lesson10-routing-old-47caaa0da65a4578`。
- Run ID `01a27a9e-0ea2-7896-8e6b-60adc6d93348`。
- 原业务 deadline `1797354108350`，没有延长或改写。

第13条 Query 返回的是原始 `payloads` envelope。私有观测脚本直接读取 `queryResult.state`，实际触发 `KeyError(state)`；流程当时响应解码后为 `DRAFTING`。这发生在启动新版本、发送确认或验证混合路由之前。失败清理记录显示本次 server 和 old Worker 已停止，UI stop 命令输出保留；不把它描述成运行中的等待，也不把它记为服务端业务拒绝或路由故障。

额度中断后于北京时间12月16日13:05接手时，原 deadline 已过去，原流程当前终态没有通过服务重新读取。不能将其标为成功恢复，不能静默新建另一流程冒充原流程继续；原历史、失败和实验请求均保留。

## 解析修复与真实验证边界

新增 [CLI JSON 解析器](../../../scripts/lesson10-temporal/README.md)，用保存的真实 Query 输出复现旧解析器的 `KeyError(state)`，修复后同一原始响应得到 `DRAFTING`。10 项 Python 测试通过，覆盖原始 payload、中文、完成结果、shorthand、重复键、编码/数量/大小等拒绝路径。缺类导入红属于新增功能未接线；真实 `KeyError` 的重现是另一次独立检查，两者不混称。

私有路由观测脚本已改用该解析器，默认 plan-only 检查通过；没有再次启动服务、发送确认或重建 Workflow。固定源码 CI 的31项 Java结果不包含此后新增的 Python解析器或工作流守卫变更。

## 当前外部依赖限制

接手时 Docker Desktop 进程和引擎命名管道存在，但 `docker ps` 未返回；对 `dockerDesktopLinuxEngine` 的只读 `/_ping` 使用连接及响应期限，响应在3秒内未返回。随后只结束本次挂住的只读 docker ps 客户端，没有停止或重启共享 Docker 引擎。未取得新的容器状态，不宣称 PG 或 UI 容器当前已停止，也不假定仍在正常服务。

因此，两版本同时领取、原版本停机时的绑定、恢复后的同 run 回执、独立 PG 停机恢复、最终 UI 截图仍未通过。恢复依赖后应先查看保留的原运行终态，再以明确的新实验标识重跑修复后的路由流程，并保留本次失败；不能把新的成功覆盖此记录。个人掌握状态和笔记不变。
