# 第18课：授权摘录产物真实页面验收

2026-12-06，本地独立验收环境，主服务18661、前端18662、控制服务18664；独立PG容器`lesson18-artifact-acceptance`，端口15501。本次通过真实Docker固定摘录worker及PG执行，不调用模型，不连接旧课堂数据库。使用两个新建合成主体；凭据、Cookie和内部票据不作为证据提交。

## 发现的问题与修复后复验

1. 首读真实GET返回503，code为`AUTHORIZATION_INTEGRATION_PENDING`，见`read-failure.png`。正式MVC的精确handler清单遗漏ArtifactController。增加实际`FormalSecurityConfiguration.addInterceptors`注册的MVC回归，先观察预期204／实际503，再仅登记该controller。`target/lesson18-handler-red.log`和`target/lesson18-handler-green.log`保存红绿；修后12项通过并独立打包。
2. GET恢复200后，读取预览、编辑输入框可复现预览消失：历史投影在父组件重渲染时生成同值新metadata对象，触发按对象引用的watch。改为观察完整metadata值；绑定真的变化仍清除。`target/lesson18-artifact-actions-red.log`保存实际失败，修后同一操作通过，刷新和主体切换继续清预览。

页面脚本曾因恢复旧会话有多个卡片、以及新建会话响应尚未结束就发送而失败。已改成独立新会话、等待创建响应及loading结束后发送；这些脚本错误不计为产品安全验收成功。

## 实际按钮与结果

| 操作与预期 | 实际结果 | 截图 |
| --- | --- | --- |
| 选择统一页面中的隔离摘录Agent，发送合成文本，等待终态 | 固定工具完成，显示结果元数据和授权操作按钮 | [01](01-completed.png) |
| 读取摘录，应重新GET并显示临时预览 | GET200，正文符合合成输入；编辑输入框后预览仍保留 | [02](02-read.png) |
| 关闭预览，应移除正文 | 预览移除 | [03](03-close.png) |
| 下载，应重新GET，不复用预览缓存 | 新GET200，下载事件发生，脚本读取实际下载文件并与输入逐字比较一致 | [04](04-download.png) |
| 重新读取后刷新历史，应清正文而保留元数据 | 刷新后无pre预览 | [05](05-refresh.png) |
| 切英文，再读取 | 按钮及卡片显示英文，GET200，合成正文正常展示 | [06](06-english-read.png) |
| 删除，应当前授权DELETE并停止展示正文 | DELETE204，提示已读取／下载内容不会被收回 | [07](07-delete.png) |
| 刷新后尝试从旧元数据读取已删产物 | 新GET404，受控错误，无正文预览 | [08](08-deleted-read-denied.png) |
| 额外生成并读取一份未删除产物供重启验证 | GET200，保留output；此图本身不证明重启 | [09](09-retained-output.png) |
| 甲退出后乙登录，应清甲预览 | 乙工作空间无甲预览 | [10](10-actor-b.png) |
| 乙在浏览器请求甲保留产物的真实URL | HTTP404、NOT_FOUND，无产物正文；截图为真实API响应页 | [11](11-actor-b-denied.png) |
| 乙页面缩至390×844 | 保存移动视图；未在该视图执行完整产物按钮流程 | [12](12-mobile-b.png) |

脱敏结果为6组连续操作通过，8次产物HTTP请求：GET200×4、DELETE204、GET404、GET200、GET404。完整脚本为`target/lesson18-artifact-actions.cjs`，通过日志`target/lesson18-artifact-actions-green.log`，逐项结果`target/lesson18-artifact-actions-report.json`。target文件是本地运行证据，不要求提交私有文件。

本轮后端JAR SHA-256：`af017e78071da2fc3953600d337b854cac615b84c84c22d5fce4a6ec59b61942`；来自干净HEAD源码加本次精确handler登记及测试。前端使用干净源码归档加本批owned产物UI文件构建，修后日志`target/lesson18-artifact-preview-fix-build.log`，未把用户其他dirty前端混入验收。

## 边界

本轮未实际执行TTL到期、排队／执行取消、撤权时序、其他会话切换、刷新浏览器、worker故障或完整移动端产物流程。重新读取删除产物及跨主体404不替代这些时序。PG／服务重启验证由后续独立记录追加，不能从本页提前认定通过。仍非第18课整课完成；个人学习状态和笔记不变。

## 后续：停止接收不等于服务端取消

同日追加一次真实排队实验。受信验收脚本在同一独立runtime SQLite持有两个真实ACTIVE准入；这些holder没有启动Docker，不能描述成Docker繁忙。页面任务收到真实SSE `TOOL_QUEUED` 后点击原“停止接收”，随后释放holder。脚本finally将两个holder收尾为FAILED／VERIFIED，未删除其他运行或退款未知状态。

| 操作 | 实际观察 | 截图 |
| --- | --- | --- |
| 两个准入holder存在，发送新的合成摘录任务 | SSE依次收到RUN_STARTED、STEP_STARTED、TOOL_REQUESTED、TOOL_QUEUED | [13](13-real-queued-fixture.png) |
| 点击停止接收 | 客户端停止显示实时事件；不能据此声称后端停止 | [14](14-stop-receiving.png) |
| 释放holder，等待执行表变化并刷新历史 | OUTPUT为0，runtime admission ledger有1条；最终FAILED／WORKER_FAILED，cleanup UNCONFIRMED，非取消成功 | [15](15-after-stop-refresh.png) |

该运行`7038a667-2e4b-41b8-9d23-0408af4c07bf`的PG dispatch cleanup仍为UNKNOWN。对应Python业务运行是CLEANUP_REQUIRED／CANCELLED／UNCERTAIN，继续持有名额。实际Docker列表当时没有摘录容器，但空列表不作为确认未知create未发生的依据，未自动退款。两个验收holder已正常释放。

证据：`target/lesson18-artifact-stop.log`、`target/lesson18-artifact-stop-report.json`、私有`stop-runtime-rows.json`。源码核对：`ArtifactRuntimeAuthority.admit`即插入dispatch表，所以表中1条记录只证明准入登记，不能据此断言已发送GO或创建容器；Python UNCERTAIN也不证明create一定发生，只表示不能确认其未发生。结论是**原按钮仅停止接收，服务端取消仍未验收**；无迟到OUTPUT不能代替停止与清理证据。后续新增显式、当前授权的取消端点及前端“停止执行”操作，必须另做真实红绿验证，不能把上述失败改记成功。

## 显式取消首轮：清理对账仍有缺口

取消后端固定提交`4f9ef57`，干净归档独立package成功，仅替换专用主服务，保留PG、worker、旧UNKNOWN记录和原会话。前端加入“停止执行”，先调用当前授权POST取消接口，ACK后再关闭SSE；“停止接收”仍保留原语义。前端8项API测试与干净构建通过，不代表以下真实清理已通过。

由于旧UNKNOWN仍占一个名额，本轮只申请一个真实ACTIVE holder，同样不启动Docker。页面收到真实TOOL_QUEUED后点击“停止执行”，收到`requested=true`；保持holder直到PG出现终态，再释放holder。目标运行`7a1365bc-6ec8-4906-ac9c-1623e9dde89c`，见[16排队](16-explicit-real-queued.png)、[17请求](17-explicit-cancel-requested.png)、[18刷新](18-explicit-cancel-refreshed.png)。

- 页面无OUTPUT卡；PG OUTPUT计数0，execution为CANCELLED、failure CANCELLED。
- Python目标为CANCELLED／NONE，表示在等待阶段取消，没有创建容器；holder为FAILED／VERIFIED，旧UNKNOWN未被修改。
- **对账尚未通过**：PG execution.cleanup_status仍UNCONFIRMED，但runtime dispatch ledger.cleanup_status已经CONFIRMED。不能因为一个账本确认就把整个功能记为完整清理通过。

实际报告`target/lesson18-artifact-explicit-cancel-report.json`，日志`target/lesson18-artifact-explicit-cancel.log`，Python行快照仅存私有`explicit-cancel-runtime-rows.json`。本段保留首轮失败边界，后续对账修复和复验应独立追加。

## 后续独立重启复验（2026-12-06 11时）

上次保留产物已超15分钟有效期，恢复时读取404，没有计入持久化通过；随后新建合成产物并在有效期内完成基线读取、专用PG容器重启后读取、仅主服务重启后读取、独立worker重启后读取，四次均200且正文一致。账号每次重新登录，未复用浏览器预览。重启保留原PG与SQLite数据，未重跑初始化或改动旧课堂数据库。

脱敏逐阶段证据见 [restart-proof.json](restart-proof.json)。worker重启后还通过统一页面创建并读取一份新摘录，实际Docker执行成功；截图09现为这次新摘录。读取旧产物本身不证明新worker能够派发，因此分别记录两项结果。此验证不证明所有中途重启、故障恢复或自动重派行为；正在执行时重启和取消仍待专项验收。
