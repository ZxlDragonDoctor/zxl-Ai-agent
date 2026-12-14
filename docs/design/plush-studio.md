# Zxl AI 毛绒工作室界面

本次把首页、导航、身份入口及业务组件统一为「奶油色工作室」。原创毛绒角色「星绒」是品牌伙伴；工程信息仍通过标题、执行状态、引用、工具记录与表单分区表达。页面装饰不代表 Agent 正在执行，只有真实事件和服务端状态表达运行进度。

## 页面与组件

| 页面 | 视觉与操作 |
| --- | --- |
| `/` 工作台 | 星绒主视觉、薄荷色行动按钮；四张入口卡分别进入对话、协作、知识库和学习图谱 |
| 公共导航 | 星绒品牌标识、圆角导航、当前页面状态、中英切换、键盘跳过导航链接 |
| 身份入口 | 奶油登录卡、独立输入区域、清晰焦点与禁用状态；工作空间和登录错误照常展示 |
| `/chat-room` | 软卡片会话列表、星绒空态与 AI 头像、薄荷色用户气泡、可展开的真实工具记录及引用 |
| `/multi-agent` | 正式协作工作区、目标输入和历史列表、清晰分离的计划/任务/最终结果 |
| `/knowledge` | 笔记本式导入区、缝线步骤、文档选中态、原文/分块切换、检索来源与实验区 |
| `/learning` | 统一的筛选和阅读卡；保留高对比度星空画布、3D/2D 切换、关系范围和可拖动详情 |

事实记忆、MCP 工具、Skill、引用、工单审批、文件输入、制品与运行事件等组件使用同一套表面、边框和文字色。成功、警告、错误与 UNKNOWN 的业务含义保留；主题不改变权限、请求、执行控制或个人课程掌握状态。

## 设计约定

- 背景 `#f7f2e9`，纸张 `#fffdf8`，可可正文 `#453a34`，次要文字 `#786b5d`，薄荷主色 `#427467`。桃色、雾蓝、黄油色只用于入口分类和少量装饰。
- `src/style.css` 定义共享 `--color-*`、圆角及 `--plush-*` 变量；业务组件使用这些变量。避免在日志和密集表格中增加妨碍阅读的纹理。
- 圆角卡片、轻微棉质阴影、分区虚线表达柔软感；输入、状态与真实内容保持清楚边界。不要对整个页面或文字使用模糊滤镜。
- 字体为 Nunito 与本地中文字体回退。外部字体不可用时仍可阅读，不阻塞登录和业务功能。
- 移动端导航可横向滚动，内容区按视口收排；保留焦点轮廓、原生标签、禁用状态和减少动态偏好。
- 星绒只出现在品牌、欢迎和空态等位置，不覆盖知识正文或图谱节点。星空画布不改成浅色，以保证细线与节点对比度。

## 品牌素材

用户反馈普通泰迪熊辨识度不足后，采用不对称星形触角、薄荷绒毛、知识卡片口袋与刺绣星座作为角色特征。初版泰迪熊未进入发布素材；导航、欢迎、头像、空态及浏览器图标同时使用新形象。

生产文件：[星绒 PNG](../../zxl-Ai-agent-fronted/public/brand/stellar-plush.png)；[浏览器图标 SVG](../../zxl-Ai-agent-fronted/public/favicon.svg)。PNG 为本次内置图像生成工具生成的原创透明背景素材，已复制到仓库；SVG 是配套的小尺寸可缩放星绒图标。没有新增第三方图片运行时依赖。

生成提示词：

> Design an ORIGINAL distinctive plush creature mascot for a sophisticated AI knowledge studio. One mascot only, isolated fully on transparent background, no typography, no watermark, no other objects outside the mascot. Avoid a generic teddy bear, rabbit, cat or recognizable existing character. Memorable sculptural silhouette: a chubby pear shaped moss-mint fuzzy creature, large rounded head blending into compact soft body, with one short rounded petal tuft on the left and ONE long soft floppy antenna on the right ending in a chunky rounded five-point cream star, bending to the side like a tiny reading light. Fine tactile seafoam/sage wool fur, ivory oval face area, tiny glossy dark espresso bead eyes set wide apart, minimal embroidered small smile, subtle peach felt cheeks, no animal snout. Short rounded mitten arms and oversize little cream feet, seated leaning slightly inquisitively. Unique signature details: a warm cream felt belly patch pocket with clearly visible saddle stitching holding two tiny thick fabric knowledge cards, one peach one mint, neither with text. A little embroidered three-dot constellation on the side of the pocket. Calm mischievous intelligent personality, asymmetric and lovable, like an artisan collectible plush toy. High-end macro product photography, lifelike fiber detail, gentle warm studio light, clean strong silhouette readable as a small web app logo, simple appealing eyes. Body facing front, head very slightly tilted. Mint dominates; warm cream and tiny apricot accents. Full antenna and all limbs inside square composition with 8% transparent margins. No pedestal, no background glow, no star particles, no outline.

生成与外部网站部署是不同操作。本次页面验证记录、实际截图及限制见[逐状态验收](../images/plush-studio-2026-12-14/README.md)。
