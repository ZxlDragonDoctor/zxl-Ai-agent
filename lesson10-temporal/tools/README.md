# 固定旧/新代码的部署版本实验入口

`VersionedLessonWorker.java` 是独立实验启动器，不属于主应用或生产审批入口。它只从**一个**选定业务 JAR 加载 Workflow/Activities，允许同一队列上同时运行不同代码；新的 `DemoMain worker` 仍是日常使用的模块入口。

固定实验代码：旧 `b01ea0dbb10d9d7ab96820ae365d78a3992245db` 不含 ReviewDraft，新 `90118b0bf26581632cc1a168572ebb1079888801` 含该步骤。两者均使用 SDK1.31.0。启动器的两种 build ID 有意固定为 `old-b01ea0d` 和 `new-review-v1`，防止把仅更换标签的同一代码当成升级证据。

先在分别导出的旧/新 checkout 中构建模块，记录源码提交和 JAR 摘要。然后在新 checkout 中准备仅 runtime 依赖并编译启动器，例如 Windows PowerShell：

```powershell
mvn -f lesson10-temporal/pom.xml -DskipTests package
mvn -f lesson10-temporal/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath '-DincludeScope=runtime' '-Dmdep.outputFile=target/runtime-classpath.txt'
$lesson10Dependencies = (Get-Content lesson10-temporal/target/runtime-classpath.txt -Raw).Trim()
New-Item -ItemType Directory -Force lesson10-temporal/target/live-tools | Out-Null
javac -encoding UTF-8 -cp $lesson10Dependencies -d lesson10-temporal/target/live-tools lesson10-temporal/tools/VersionedLessonWorker.java
```

两个终端分别提供以下部署环境变量，密码只放本地环境，不写命令行或仓库：

| 变量 | 设置要求 |
| --- | --- |
| `LESSON10_TEMPORAL_TARGET` / `LESSON10_TEMPORAL_NAMESPACE` | 新建专用服务及命名空间 |
| `LESSON10_TASK_QUEUE` / `LESSON10_DEPLOYMENT_NAME` | 两个版本使用同一组值 |
| `LESSON10_BUILD_ID` | 旧终端 `old-b01ea0d`，新终端 `new-review-v1` |
| `LESSON10_PG_URL/USER/PASSWORD` | 同一专用 `lesson10_temporal` 数据库，避免接入已有业务库 |

每个终端运行时的 classpath 仅包含 `target/live-tools`、对应版本的**一个**业务 JAR 和固定 runtime 依赖。禁止同时放两个业务 JAR，或额外加入当前 `target/classes` 去覆盖旧类。Windows 用分号分隔，Linux/macOS 用冒号。

新版本启动器反射调用实际 `WorkerDeploymentConfiguration.fromEnvironment`；旧 JAR 尚无这个类，由实验启动器提供相同 SDK PINNED 选项。两版业务 Workflow/Activity 均保持原样。启动器不会启动业务流程，后续由 Client/CLI 独立启动、确认和观察；确认 Signal 是教学控制，不代表生产鉴权审批。

固定 CLI1.5.1 的两个相关命令使用不同参数名：

```text
temporal worker deployment set-current-version --deployment-name <deployment> --build-id <build>
temporal worker deployment describe --name <deployment>
```

服务地址、namespace、配置文件关闭开关等由运行环境显式提供；先看该固定 CLI 的 `--help`。原始 Query payload 用[观测解析器](../../scripts/lesson10-temporal/README.md)解码。测试是否通过要核对原 run、operation、deadline、PINNED 版本、命令历史及真实 PG 回执，不能只凭 Worker ready 日志。

本文件的启动器已重新编译，并与实际混合路由实验使用的启动器逐字节比较 class 文件相同：SHA256 `284147281019fbebead54b560cbbae851aab04e39e14e576d7349201173f1d77`。编译不等于实跑结果；实际运行结果和未覆盖范围由课程验收文档单独记录。
