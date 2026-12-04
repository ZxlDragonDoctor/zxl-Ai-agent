# 容器中的固定文本摘录

这个实验把 Agent 交给工具的内容限制为文本。启动器从标准输入读取 UTF-8，容器执行固定的摘录程序，结果经标准输出返回。模型和普通调用方都不能选择容器镜像、命令、网络地址或宿主目录。

实验使用独立镜像。镜像构建由开发者触发，运行时依赖本机已经构建的镜像。容器配置为无外部网络、只读根文件系统、非 root 用户和无宿主目录挂载。进程、内存和 CPU 受容器限制，启动器限制输入、输出和等待时间。[Docker 容器运行参数](https://docs.docker.com/engine/containers/run/) · [Docker 无网络模式](https://docs.docker.com/engine/network/drivers/none/)

```powershell
docker build -t zxl-lesson18-excerpt:local scripts/lesson18-runtime
'Lesson 18 example' | python scripts/lesson18-runtime/run_excerpt.py
```

用合成文本检查摘录结果，随后用超限输入和无可用容器引擎验证失败状态。容器侧还需观测外部网络不可达、根文件系统拒绝写入及超时容器被清理。这些检查需要可连接的 Linux Docker 引擎。

运行时先将固定标签解析为本地镜像 ID，再用该 ID 创建容器，禁用自动拉取。输入限 8 KiB，摘录限 240 字符，标准输出限 2 KiB。容器配额为 1 CPU、128 MiB 内存和 32 个进程。运行等待上限为 10 秒。

2026-11-13首批本机 Docker CLI 29.7.2 可用。Docker Desktop 4.89.0 启动时无法重命名 `sailor-ingest.sock`，Linux 引擎管道未建立。真实启动器返回退出码 1，标准输出为空。2026-12-04本地Linux引擎已可连接，但固定镜像拉取在Docker Hub令牌端点超时，仍未记本地正向通过；Linux CI与本地负例分开记录。

五项单测覆盖 UTF-8 输入和限额、启动参数和超时清理、镜像缺失、清理失败与配置不符。Docker 调用相关单测使用替身。镜像构建固定为已在 Linux 运行记录中验证的 `python:3.12-alpine` 摘要。

启动前读取 Docker 实际生成的容器配置，核对镜像 ID、固定入口、无挂载、网络模式、用户、权限和资源配额。配置不一致时清理容器并拒绝执行。

GitHub Actions 的 Ubuntu 24.04 任务使用固定摘要构建镜像。真实 Docker 通过了 Unicode 摘录、执行前配置检查和执行后容器清理。测试在同一运行中的容器内观察到仅有 `lo` 接口，写入根文件系统返回 `EROFS`，cgroup 显示 CPU 配额与周期均为 100000 微秒、内存上限 134217728 字节、进程上限 32。

桥接网络的对照容器连接到专用临时监听器。隔离容器尝试连接同一监听器时收到 `ENETUNREACH`，监听器没有收到新连接。160 MiB 合成内存探针退出码为 137，cgroup 的 `oom_kill` 计数增加 1。摘录进程随后正常完成，容器也已清理。CPU 与进程数仅核对配置和实际配额。[Linux 实测日志](https://github.com/ZxlDragonDoctor/zxl-Ai-agent/actions/runs/43268012367/job/131356698575)

[图谱验收截图](../images/lesson18-runtime-excerpt-2026-11-13/README.md)

2026-12-04在同一固定worker上增加[有界生命周期控制](18-worker-lifecycle.md)：共享准入、原期限、并发取消、清理失败记录与恢复围栏。启动器CLI仍只接受stdin文本，不增加任意命令或路径能力。旧5项mock测试已升级清理不存在确认，新控制测试与实际Docker检查的结果在新课程单元分层维护。
