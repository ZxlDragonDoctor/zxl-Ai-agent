# 同页切换身份后的迟到完整响应

真实 required 主应用、PG身份、独立浏览器上下文。甲在统一对话页新建Skill会话，发送无产品/错误码的问题，实际CLARIFY返回NEEDS_INPUT。仅将真实POST SSE的完整响应暂缓交付，没有伪造业务事件、答案或身份；响应字节摘要见[操作断言](observations.json)。

| 操作 | 实际结果 | 截图 |
| --- | --- | --- |
| 甲新建并发送澄清问题 | 不进入工具/模型分支 | 01-a-clarification-ready.png |
| 暂缓真实响应 | 上游200，NEEDS_INPUT、工具事件0，完整字节保留 | 02-real-a-response-held.png |
| 甲退出 | 登录门出现，旧页面卸载 | 03-a-signed-out.png |
| 乙实际登录 | 服务端身份为乙 | 04-b-before-release.png |
| 释放甲原字节 | route.fulfill返回，乙DOM与服务端清单均没有甲唯一问题、会话ID | 05-b-after-release.png |
| 切英文与390px移动 | 乙页面保持，无甲内容 | 06-b-english.png、07-b-mobile.png |

[PG和历史复核](pg-and-history.json)按本次确切run核对模型预算行0、工单0；甲只读历史保留completed/ANSWER_READY（业务内容为需要补充信息），没有删除旧UNKNOWN或其他实验记录。

范围仅为**完整响应头及已缓冲body迟到**，不等同已打开reader后的在途分帧。fulfill返回不代表旧页面已消费字节；真正断言是身份代际变化后乙界面和历史没有应用甲数据。供应商及embedding调用0。个人浏览器资料未使用，自有预览和Chrome已关闭。

准备脚本首轮在创建会话尚未稳定时过早点击发送，dispatch计数0、无聊天claim；停止自有采集进程，改为等待真实创建201和就绪状态后才执行本次唯一聊天。没有重发已经派发的聊天或抹去业务失败。
