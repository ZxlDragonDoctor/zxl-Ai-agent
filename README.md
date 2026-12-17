# Zxl AI Agent

基于 **Java、Spring Boot 和 Spring AI Alibaba** 的 Agent 学习与开发项目，包含带会话记忆的聊天助手、可调用工具的单 Agent，以及多 Agent 任务编排。前端使用 Vue 3 + TypeScript，支持中文和英文即时切换。

学习主线：**模型调用 → 上下文与记忆 → 工具调用 → Agent 执行循环 → 多 Agent 编排 → 可靠性与评估**。

当前按 **28课企业知识库与工单助手路线**分批推进，工程实现与验收持续补齐。第23课已接入知识Worker逐次模型预算，并有真实PG并发及真实供应商单例证据，仍有账单对账等未覆盖项，详见[当前实现与边界](docs/learning/23-current-implementation.md)。全课程状态见[工程交付表](docs/learning/delivery-progress.md)，长期学习入口为 `/learning`；不把已有代码或界面截图等同于全部课程结课。

[页面预览](#页面预览) · [功能](#功能与实现范围) · [架构](#架构) · [快速开始](#快速开始) · [API](#主要-api) · [开发指南](#开发指南)

2026-12-15已将星绒主题前端手动发布到[线上站点](https://www.zxldragon.fun)，固定前端版本6940f08；公网截图、产物摘要及后端保持原版本的边界见[上线记录](docs/images/online-stellar-2026-12-15/README.md)。

## 页面预览

当前界面采用 **原创星绒兽 + 奶油色工作室**：统一首页、导航、登录、对话、协作、知识库和图谱控件。以下为同版隔离前端在真实浏览器中的截图；业务资料均为合成样例。逐状态操作、测试和边界见[本次验收记录](docs/images/plush-studio-2026-12-14/README.md)，主题变量和素材说明见[界面设计约定](docs/design/plush-studio.md)。

| 工作台 · 星绒与你一起收集灵感 | 统一对话 · 来源就在回答旁 |
| --- | --- |
| [![星绒工作台、四个功能入口与课程路线](docs/images/plush-studio-2026-12-14/105-home-zh.png)](docs/images/plush-studio-2026-12-14/105-home-zh.png) | [![统一对话的历史回答、引用原文与可见输入框](docs/images/plush-studio-2026-12-14/97-chat-history-citation.png)](docs/images/plush-studio-2026-12-14/97-chat-history-citation.png) |
| **企业知识库 · 原文与版本** | **学习图谱 · 关联阅读** |
| [![真实PG中的合成Alpha文档与知识导入区](docs/images/plush-studio-2026-12-14/112-knowledge-manager.png)](docs/images/plush-studio-2026-12-14/112-knowledge-manager.png) | [![星空图谱与可拖动知识阅读窗口](docs/images/plush-studio-2026-12-14/79-graph-return-3d.png)](docs/images/plush-studio-2026-12-14/79-graph-return-3d.png) |

顶部 `EN / 中文` 即时切换界面语言；用户消息、模型回复与后端事件保留原文。手机端适配、入口跳转、原文/分块、引用展开、事实面板、图谱筛选与3D/2D切换均分别留有操作截图。页面历史回答来自先前受控模型验收，本次主题测试没有新增生成调用；截图不能当成新一轮真实供应商质量评估，也不代表线上已自动部署。

早期工程效果仍保留：[第十五课真实MCP](docs/images/lesson15-acceptance-2026-10-25/README.md)、[第十六课Skill与待审批草稿](docs/images/lesson16-acceptance-2026-10-25/README.md)。课程学习入口始终为 `/learning`，工程实现与个人掌握状态分别记录。

## 功能与实现范围

| 模块 | 已有实现 | 当前使用边界 |
| --- | --- | --- |
| 统一 Agent 对话 | 新建、搜索、切换、恢复、删除会话；可选择 Agent 类型；JSON 持久化 | `/chat-room`；通用工具助手与恋爱助手共用页面，每个会话固定自己的类型 |
| 恋爱助手 | `LoveAssistantProvider` 提供角色型示例，使用统一历史与真实流式输出 | 新类型没有文件 / 命令工具；旧 `LoveApp` 接口、Kryo 记忆与 RAG 方法保留，旧数据未自动迁移 |
| 通用工具助手 `ZxlManus` | 模型选择工具、结果回填、预算、明确结束原因、实际执行卡片 | 每次创建新的 Agent，默认 20 步；恢复最近 8 轮完整上下文，完整历史另存 |
| 多 Agent 编排 | 严格计划、DAG、依赖快照、原子终态、共享截止、取消和有界容量；ResearchAgent接只读MCP | 工单草稿不等于业务写入；第九课持久化实验独立，原DAG尚未支持多进程恢复 |
| 工具集 | 文件读写、网页搜索与抓取、资源下载、终端操作、PDF 生成、图片分割、终止 | 执行能力由注册的 `ToolCallback` 提供；外部服务需要有效配置 |
| RAG与知识回答 | 真实PostgreSQL+pgvector接入、版本与原文定位、混合召回、重排、引用校验和受限确认事实 | `/knowledge`、统一会话企业知识类型；SimpleVectorStore仅原理/离线对照，质量与授权边界见各课记录 |
| MCP | 仓库自有只读知识服务、严格适配、有界客户端、单连接所有权及研究Provider | SDK0.7.0旧版SSE，固定本机演示身份；图片搜索子模块仍未补齐获取地址，未被用于本课验收 |
| 图片生成 | 文本生成图片、主题/环境/尺寸/风格参数接口 | 后端接口已提供，前端尚无专门页面 |
| 观察与基准 | Agent 状态、事件接口、执行报告、成功率与耗时分位数 | 前端每 5 秒刷新；基准成功率衡量执行是否报错，尚不评价答案质量 |
| 前端 | 首页、Agent 协作中心、统一对话空间、聊天组件、中英文切换 | `/super-agent` 与 `/love-master` 重定向到统一对话空间，新增类型不需要新增页面 |

多 Agent 实现定义了 **5 个角色**，它们可以使用同一个模型，通过不同提示词与任务输入分工。初始化修正已提交，当前配置显式注入消息总线并注册角色：

| 角色 | 职责 | 实现 |
| --- | --- | --- |
| Orchestrator | 创建计划、分派任务、协调执行与汇总 | [OrchestratorAgent](src/main/java/com/zxl/zxlaiagent/multiagent/orchestration/OrchestratorAgent.java) |
| Planner | 将目标转为 JSON 任务计划，声明依赖与所需能力 | [PlannerAgent](src/main/java/com/zxl/zxlaiagent/multiagent/agents/PlannerAgent.java) |
| Code | 生成代码、分析与实现建议 | [CodeAgent](src/main/java/com/zxl/zxlaiagent/multiagent/agents/CodeAgent.java) |
| Research | 生成研究与分析内容 | [ResearchAgent](src/main/java/com/zxl/zxlaiagent/multiagent/agents/ResearchAgent.java) |
| Supervisor | 审阅并汇总其他角色的输出 | [SupervisorAgent](src/main/java/com/zxl/zxlaiagent/multiagent/agents/SupervisorAgent.java) |

ResearchAgent 已通过真实 MCP 查询当前 PG 知识并复核来源；CodeAgent 仍生成建议，未执行代码或写入工单。角色提示中的能力描述不授予工具权限。统一对话的 MCP 研究类型复用同一执行器，已有通用工具助手的本地工具边界单独保留。

## 架构

```mermaid
flowchart TD
    UI[Vue 前端] --> API[Spring Boot HTTP / SSE 接口]
    API --> Chat[LoveApp 对话助手]
    API --> Sessions[统一会话 / Agent 类型注册表]
    Sessions --> Store[JSON 历史 / 完整 Run 窗口]
    Sessions --> Single[新的 ZxlManus 单 Agent 循环]
    Sessions --> Role[新的恋爱助手角色实例]
    API --> Multi[Orchestrator 多 Agent 编排]
    Chat --> Memory[文件会话记忆]
    Chat -. 独立 RAG 方法 .-> RAG[文档检索与向量库]
    Single --> Tools[本地工具 / MCP 工具]
    Multi --> Planner[Planner 任务规划]
    Multi --> Workers[Code / Research 执行]
    Multi --> Supervisor[Supervisor 汇总]
    Multi --> Bus[消息总线与事件观察]
    Chat --> Model[DashScope 模型服务]
    Single --> Model
    Role --> Model
    Workers --> Model
    Planner --> Model
    Supervisor --> Model
```

单 Agent 的核心循环是：准备上下文 → 请求模型 → 执行模型选择的工具 → 将工具结果加入上下文 → 继续或结束。模型提出工具名和参数，Java 应用负责执行工具。

多 Agent 的核心流程是：用户目标 → 任务计划 → 依赖就绪检查 → 角色执行 → 汇总结果。它与单 Agent 工具循环是两套独立实现。

## 技术栈

| 部分 | 技术 / 当前版本 |
| --- | --- |
| 主应用 | Java 17、Spring Boot 3.4.6 |
| AI 接入 | Spring AI Alibaba 1.0.0-M6.1、DashScope |
| MCP 客户端 / 服务端 | Spring AI MCP 1.0.0-M6、固定SDK0.7.0；本课单可信应用旧版SSE |
| 图片搜索 MCP 服务 | Java 21、Spring Boot 3.5.3 |
| 前端 | Vue 3.5、Vue Router 4、TypeScript 5.8、Vite 7 |
| 文档与工具 | Markdown Reader、Jsoup、Hutool、iText |
| 会话持久化 / API 文档 | JSON 文件、旧 LoveApp 的 Kryo / Springdoc、Knife4j |

本项目采用 Spring AI 的 M6 版本。学习或扩展时，应对照当前代码与依赖版本，官方最新文档中的部分 API 写法可能不同。

## 快速开始

### 1. 准备环境

- **JDK**：主应用需要 17+；图片搜索 MCP 服务需要 21+，可统一使用 JDK 21。
- **Node.js**：Vite 7 要求 `20.19+` 或 `22.12+`。
- **Maven**：可使用仓库自带的 Maven Wrapper 3.9.9。
- **模型服务**：准备可用的 DashScope API Key。

```bash
git clone https://github.com/ZxlDragonDoctor/zxl-Ai-agent.git
cd zxl-Ai-agent
```

### 2. 独立启动前端

在仓库根目录执行：

```bash
cd zxl-Ai-agent-fronted
npm ci
npm run dev
```

浏览器打开 **http://localhost:5173**。如果端口已占用，以终端打印的地址为准。前端可独立展示页面与语言切换，聊天和在线状态需要后端服务。

前端开发环境请求 `http://localhost:8123/api`。生产构建使用 `/api`，部署时需要由同域后端或反向代理提供该路径。

以下后端步骤需要模型配置与兼容的 MCP 服务；不使用 MCP 时需要按本机运行方式配置客户端。

### 3. 配置本地凭据

在 `src/main/resources/application-local.yml` 新建以下配置。该文件已被 `.gitignore` 忽略：

```yaml
spring:
  ai:
    dashscope:
      api-key: ${DASHSCOPE_API_KEY}
      chat:
        options:
          model: qwen-plus

search-api:
  api-key: ${SEARCH_API_KEY:}
```

在启动**主应用的终端**设置环境变量。Windows PowerShell：

```powershell
$env:DASHSCOPE_API_KEY = "你的 DashScope API Key"
$env:SEARCH_API_KEY = "你的 SearchAPI.io API Key"
```

macOS / Linux：

```bash
export DASHSCOPE_API_KEY="你的 DashScope API Key"
export SEARCH_API_KEY="你的 SearchAPI.io API Key"
```

`DASHSCOPE_API_KEY` 用于聊天和知识库初始化。`SEARCH_API_KEY` 用于网页搜索；仅体验普通聊天时可以留空。环境变量需要设置在实际启动应用的终端或 IDE 运行配置中。

### 4. 准备 MCP 服务

**第十五课正式教学服务**源码已在本仓库：配置第十二课真实 PG 与相同的 HTTP Embedding profile，运行 `scripts/lesson15/start-mcp.ps1`，默认 `127.0.0.1:18135`。知识原文服务 `18132` 同时用于独立来源复核；统一对话选择“MCP研究助手”，展开工具面板刷新发现，再发送问题。完整启动环境、测试与边界见[实现导读](docs/learning/15-implementation.md)和[服务说明](src/main/java/com/zxl/zxlaiagent/knowledge/mcp/README.md)。

它使用应用自有客户端，`LESSON15_MCP_ENDPOINT` 默认指向上述地址。不使用历史图片服务时，可用 `SPRING_AI_MCP_CLIENT_ENABLED=false` 停用 M6 自动客户端连接；不影响本课自有客户端。本批验证基于现有本地工作区/profile，不等于干净新环境部署已完成，第24课单独验收。

**历史图片服务（可选）**：旧默认配置通过 `spring.ai.mcp.client.sse.connections.server1.url` 连接 `http://localhost:8127`；STDIO / `mcp-servers.json` 配置当前被注释停用。

**模块获取限制**：`zxl-image-search-mcp` 当前是 Git 子模块指针，但仓库没有 `.gitmodules` 获取地址。普通克隆不会提供该模块源码，增加 `--recurse-submodules` 也无法补齐地址。完整联调需要先取得该模块源码，或准备兼容的 MCP SSE 服务。

仅当本地目录中已包含 `zxl-image-search-mcp/pom.xml` 时，可在独立终端执行以下命令，再启动主应用。

在仓库根目录执行，Windows PowerShell：

```powershell
.\mvnw.cmd -f .\zxl-image-search-mcp\pom.xml spring-boot:run
```

macOS / Linux：

```bash
sh ./mvnw -f zxl-image-search-mcp/pom.xml spring-boot:run
```

本地图片搜索服务默认使用 SSE 模式，端口为 **8127**。服务端工具还需要通过 `ToolCallbackProvider` 导出。本地副本的图片搜索工具调用 Pexels，凭据当前采用源码常量，未读取 `PEXELS_API_KEY` 环境变量；部署前应改为环境配置。

### 5. 启动主应用

**初始化说明**：`MultiAgentConfig` 已修正初始化次序，并显式注入工作 Agent 的消息总线与计划 / 输入组件。启动仍会加载知识文档与向量库，需要模型服务可达；本轮页面运行使用现有本地配置。

在已设置模型环境变量的终端，从仓库根目录执行：

```powershell
.\mvnw.cmd spring-boot:run
```

macOS / Linux 使用 `sh ./mvnw spring-boot:run`。根目录 Wrapper 当前没有 Unix 可执行文件位，使用 `sh` 可直接运行脚本。

主应用默认地址为 **http://localhost:8123/api**。启动会加载 Markdown 知识文档，并调用模型与 Embedding 服务初始化内存向量库，因此需要模型服务可达。

API 文档：[Knife4j](http://localhost:8123/api/doc.html) · [Swagger UI](http://localhost:8123/api/swagger-ui.html)。

### 6. 开始体验

聊天、工具执行与多 Agent 编排示例需要在上述后端联调前提满足后体验。

- **对话空间**：选择通用工具助手，告知一个演示昵称并查询上海时间；刷新或重启后继续追问昵称。新建另一会话观察上下文隔离。
- **恋爱助手类型**：在同一页面左侧选择该类型并新建会话，观察角色提示词与连续交流；无需单独的恋爱页面。
- **Agent 协作中心**：提交“为 Java 登录接口提供需求分析、实现示例和审查建议”，观察任务分工与最终输出。
- **中英文切换**：点击顶部按钮，再刷新页面，确认语言选择仍被保留。

聊天、Embedding、搜索、图片生成以及基准任务会调用外部服务，使用前请准备相应服务配置与额度。

## 主要 API

下表路径包含主应用的 `/api` 前缀：

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/api/ai/love_app/chat/sync` | 同步聊天；参数 `message`、`chatId` |
| GET | `/api/ai/love_app/chat/sse` | 恋爱助手流式聊天；参数 `message`、`chatId` |
| GET | `/api/agent-types` | 已注册 Agent 类型的目录与中英文说明 |
| POST / GET | `/api/conversations` | 创建（title、agentType）/ 列出会话 |
| GET / DELETE | `/api/conversations/{id}` | 恢复 / 删除会话，执行中拒绝删除 |
| POST | `/api/ai/agent/chat` | JSON：message、conversationId；SSE 携带 conversationId、runId |
| GET / POST | `/api/ai/manus/chat` | 兼容旧入口；未传 conversationId 时新建默认工具会话 |
| POST | `/api/ai/multiagent/orchestrate` | 编排目标；JSON 请求体 `{"goal":"目标描述","context":{"material":"业务材料"}}` |
| POST | `/api/ai/multiagent/orchestrate/stream` | 相同请求体；SSE 推送真实 report、complete、结构化 error |
| GET | `/api/ai/multiagent/orchestrate/stream` | 编排 SSE；参数 `goal` |
| GET | `/api/ai/multiagent/agents` | 注册 Agent 列表 |
| GET | `/api/ai/multiagent/status` | 系统与观察指标 |
| GET | `/api/ai/multiagent/events` | 最近事件；参数 `limit` |
| GET | `/api/ai/multiagent/harness/{agentId}` | 运行单个 Agent 基准任务；参数 `task` |
| GET | `/api/ai/multiagent/harness/benchmark` | 运行整组基准任务 |
| GET | `/api/image/multipleConditions` | 图片生成；参数 `subject`、`environment`、`height`、`width`、`style` |

多 Agent 的 HTTP 响应新增不可变 `outcome`，保留原 `success/result/code/path/error` 字段；终态 SSE 的 `report.outcome` 使用同一份业务结果。连接等待超时使用 `executionStatus=unknown`，不据此伪造后台失败。

`harness` 接口会实际执行 Agent 并调用模型，不是只读的历史报表查询。

## 项目结构

```text
zxl-Ai-agent/
├── src/main/java/com/zxl/zxlaiagent/
│   ├── agent/          # 单 Agent 生命周期、ReAct、工具执行、ZxlManus
│   ├── app/            # LoveApp 聊天、记忆、RAG 与工具调用方法
│   ├── advisor/        # 日志、记忆与检索相关增强
│   ├── chatmemory/     # 文件会话记忆
│   ├── controller/     # 聊天、编排与图片生成 HTTP 接口
│   ├── conversation/   # 类型注册、会话模型、仓储、窗口、管理与执行服务
│   ├── multiagent/     # 多 Agent 角色、计划、消息总线、观察与基准
│   ├── rag/            # 文档加载、转换、检索与向量库配置
│   └── tools/          # 本地工具与 ToolCallback 注册
├── src/main/resources/document/  # 恋爱知识库 Markdown 文档
├── zxl-Ai-agent-fronted/         # Vue 前端
│   └── src/i18n/                # 语言状态与中英文词典
├── zxl-image-search-mcp/         # MCP 子模块指针，获取地址尚待补齐
└── docs/images/                 # README 页面预览
```

统一会话保存在 `runtime-data/conversations`；旧 LoveApp 记忆保存在 `chat-memory`，工具输出默认保存在 `tmp`。这些目录已被 Git 忽略。可用 `agent.conversation.storage-dir` 指定会话目录、`agent.conversation.context-runs` 调整窗口（默认 8，范围 1–50）。

新增 Agent 类型：实现 `ConversationAgentProvider` 并注册为 Spring Bean，提供目录说明和创建新 Agent 的方法，前端会读取类型目录。详见[第四课实现记录](docs/learning/04-implementation.md)。

## 开发指南

### 新增工具

1. 在 `tools` 中定义 Java 方法，使用 `@Tool` 描述用途、`@ToolParam` 描述参数。
2. 在 [ToolRegistration](src/main/java/com/zxl/zxlaiagent/tools/ToolRegistration.java) 中将工具转为 `ToolCallback` 并注册。
3. 在 Agent 请求中提供工具定义，观察模型返回的工具名与参数，以及实际执行结果。

以上步骤对应主应用的本地工具。MCP 服务端还需把工具对象导出为 `ToolCallbackProvider`，客户端再通过 SSE 连接发现并合并工具。

仅增加角色提示词中的能力说明，不会自动注册工具。

### 理解与扩展 Agent

单 Agent 按以下顺序阅读：

1. [BaseAgent](src/main/java/com/zxl/zxlaiagent/agent/BaseAgent.java)：状态、消息列表、步骤循环与 SSE。
2. [ReActAgent](src/main/java/com/zxl/zxlaiagent/agent/ReActAgent.java)：每一步的 `think / act`。
3. [ToolCallAgent](src/main/java/com/zxl/zxlaiagent/agent/ToolCallAgent.java)：工具请求、执行、上下文回填。
4. [ZxlManus](src/main/java/com/zxl/zxlaiagent/agent/ZxlManus.java)：具体模型、提示词、工具与步数配置。

多 Agent 扩展：继承 [AbstractBaseAgent](src/main/java/com/zxl/zxlaiagent/multiagent/agents/AbstractBaseAgent.java)，实现 `processTask(Task)`，在 [MultiAgentConfig](src/main/java/com/zxl/zxlaiagent/multiagent/config/MultiAgentConfig.java) 中注册，并明确该角色接受的输入和输出。扩展编排时，同时考虑任务依赖、上游结果传递、失败传播、超时取消和并发限制。

### 构建

主应用打包，Windows PowerShell：

```powershell
.\mvnw.cmd package -DskipTests
```

前端类型检查与生产构建：

```bash
cd zxl-Ai-agent-fronted
npm run build
```

## 单 Agent 执行与工程课程

超级智能体已支持真实思考与回答流、工具执行卡片、步数预算和明确的结束原因。所有本地工具使用 `success / code / message / data` 契约，MCP 适配保留协议错误；参数等业务失败可回填模型继续解释，未处理执行异常按失败终止。

- [课程地图](docs/learning/README.md)、[28课最新交付与剩余验收](docs/learning/course-delivery-status.md) 与 [企业工程路线](docs/learning/enterprise-agent-roadmap.md)。
- [第三课实现与验收](docs/learning/03-acceptance.md)：48 个专项用例、前端构建与真实模型页面记录。
- [第四课：会话、历史存储与上下文恢复](docs/learning/04-conversations-and-memory.md)：6 项工程任务已实现；[实现记录与页面证据](docs/learning/04-implementation.md) 区分构建、实测与未覆盖范围。
- [第五课：Plan、Task 与依赖数据流](docs/learning/05-plans-tasks-and-dataflow.md)：六项任务已实现；[实现记录与页面证据](docs/learning/05-implementation.md) 包含真实三任务工单演示及未覆盖范围。
- [第六课：生命周期与失败传播](docs/learning/06-lifecycle-and-failure-propagation.md)：六项任务已完成；[48 个专项与相关回归、真实模型及故障页面证据](docs/learning/06-implementation.md)。
- [第七课：截止时间、取消与并发容量](docs/learning/07-deadlines-cancellation-and-capacity.md)：任务包已发布，覆盖统一预算、协作取消、资源清理和有界排队。
- [第十一课：上下文工程、裁剪与摘要](docs/learning/11-context-engineering.md)：统一会话初始预算、完整工具组与可追溯摘录已实现；[测试及边界](docs/learning/11-implementation.md)分别记录自动验收与未覆盖范围。
- [第十二课：知识接入与增量索引](docs/learning/12-knowledge-ingestion-and-indexing.md)：**PostgreSQL 16.15 + pgvector 0.8.6** 教学主线已实现，保留内存对照；文档版本、原文坐标、去重、并发条件发布、删除与精确检索见[实现与验收](docs/learning/12-implementation.md)。本课22项测试、相关后端共106项通过；真实DashScope 1024维最小链路已实测，真实PG进程重启与逐按钮截图已补录，详见实现记录。业务资料入口 `/knowledge`，课程入口 `/learning?node=lesson-12`。
- [第十三课：检索、混合召回与重排](docs/learning/13-retrieval-hybrid-and-reranking.md)：独立PG检索与固定22题评测已实现并通过本课集中验收；关键词子串、RRF、规则/HTTP重排与预算边界见[实现记录](docs/learning/13-implementation.md)。[第十课Temporal](docs/learning/10-implementation.md)已按原六单元完成独立对照验收，包含真实同队列版本路由和PG等待恢复。

- [第十四课：引用、拒答与长期记忆](docs/learning/14-citations-abstention-and-memory.md)：工程已实现；48项专项/186项后端回归、50项前端与真实页面已验证，原始judge门槛未过。分层验收见[实现记录](docs/learning/14-implementation.md)。
- [第十五课：MCP工具契约与适配](docs/learning/15-mcp-tool-contracts-and-adapters.md)：已实现，[47专项+194回归、真实模型/PG与逐状态截图](docs/learning/15-implementation.md)分层记录；SDK连接生命周期的真实故障与修复也保留。
- [第十六课：Skill与业务策略](docs/learning/16-skills-business-policies-and-controlled-tools.md)：可信版本、权限交集、快照、回滚与统一页面已实现，见[实现与分层验收](docs/learning/16-implementation.md)；正式身份和审批写入由第17、19课承接。

新版统一对话页可展开工具名称、调用参数和结构化结果。下图展示第十八课的知识来源复核拦截场景，运行及逐状态截图见[完整链路验收](docs/images/lesson18-full-chain-2026-12-16/README.md)。

![星绒新版统一对话：工具参数、来源复核结果与结束原因](docs/images/lesson18-full-chain-2026-12-16/04-tool-failure-detail.png)

## 当前边界与后续方向

- **部署**：固定构建、独立角色、PG迁移、备份/回退和CI已有实证；当前线上版本与源码交付分别记录，见[最新交付状态](docs/learning/course-delivery-status.md)。
- **MCP**：正式链路有可信身份、一次性票据与当前授权检查；课堂单可信SSE及图片搜索子模块的来源边界另列。完整权限与来源攻击矩阵仍按第17、18课补验。
- **上下文与知识**：初始预算、完整工具轮次裁剪、结构化来源和PG原文复核已接入；真实回答质量及误杀门不能仅靠契约测试证明。
- **可观察性**：真实执行报告、PG事件、游标SSE恢复及模型日志run关联已有分层证据；完整同版故障矩阵见第26、27课。
- **会话与记忆**：对话历史仍使用文件持久化，正式身份/资源归属和事实记忆使用PG；记忆提议、确认、更正与隔离已有实现。不要把早期`HierarchicalMemory`演示等同正式事实记忆，也不宣称全部历史已迁移数据库。
- **可靠性与质量**：截止、取消、重试、幂等和预算已有实现；第18课54例/126次发布门、独立质量校准以及第25–27课的原负载/故障/业务矩阵仍待完成，失败和未覆盖范围保留。

建议学习顺序：先完成一次普通模型调用和一个只读工具，再掌握 Agent 循环，随后进入多 Agent 编排与失败处理，最后接入 RAG、MCP 和质量评估。

## 常见问题

**前端没有回复或显示离线**：确认主应用运行在 8123，并能访问状态接口；检查终端中的模型调用异常。`Connection reset` 等错误需要先检查模型服务网络连通性，SSE 连接正常建立也不代表上游模型请求成功。

**MCP 连接失败**：本课知识服务检查18135与实际发现状态、PG/Embedding profile；历史图片自动客户端单独检查8127或明确停用。空工具、查询失败与成功无资料分别处理。

**启动时找不到模型或搜索凭据**：检查 `application-local.yml` 是否位于 `src/main/resources`，以及环境变量是否设置在实际启动应用的终端或 IDE 中。

**刷新后找不到原会话**：从对话空间左侧选择历史；确认仍连接同一个后端和存储目录。旧 LoveApp 的 Kryo 数据不会自动出现在新 JSON 会话列表中。

**终端与文件工具的运行范围**：这些工具会真实执行命令和读写文件。项目目前用于学习与开发实验，运行时应限定工具与工作目录，并在部署前完善权限和凭据配置。


实际API、配置与实施差异见[第十三课实现记录](docs/learning/13-implementation.md)，本课34项专项、真实PG、真实22题与主要页面流程已验收；总计138项后端、44项前端测试与生产构建通过，图谱筛选/关系/阅读卡/双语截图已归档。关键词采用词典/bigram参数化子串，rewrite只补词；尚无BM25、LLM改写、ANN、生产ACL或最终答案。
