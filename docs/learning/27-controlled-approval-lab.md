# 第27课：隔离审批控制实验

本实验用于重复验证正式HTTP审批与前端状态，不验证供应商、语义向量质量或模型判断。模型选择、建议和usage来自明确标记的本机fixture；MCP、关键词检索、资料来源复核、草稿、审批与数据库仍走正式代码。

运行 `powershell -NoProfile -File scripts/lesson27/start-controlled-lab.ps1`，脚本为固定 a0a97d7 JAR 创建日期唯一的 `lesson27_negative_fixture_*` 数据库及 target 私有目录；从 lesson27_acceptance 只读 dump 恢复。已有目录、数据库或占用端口时拒绝重置。正式服务19661、知识worker19662、MCP19663、受控模型19664、页面5362。manifest保留PID、创建时间、准确JAR路径与SHA256。账号从已有私有文件读取，API key覆盖为 controlled-fixture-only，不发送供应商密钥。

运行 `node scripts/lesson27/controlled-lab.mjs <私有manifest绝对路径>`：维护员先通过正式导入接口发布新的 controlled-policy 文档，受控embedding返回固定1024维单位向量。模拟向量只能用于流程验证，不代表语义质量。随后员工通过v5进行真实只读MCP keyword检索，生成带[C1]建议并保存待审批提案。fixture计数区分导入期与检索期：本次seed embedding为2次，后续两次keyword执行后仍为2。

提案初始均保留PENDING。浏览器以甲审批员登录5362，展开甲提案，点击拒绝并截图；随后对该提案执行正式HTTP execute，预期409 APPROVAL_NOT_GRANTED且新增工单为零。乙另一个提案由审批员批准，撤销前保存原Cookie/CSRF，logout204后仍携原凭据重放，预期401 UNAUTHENTICATED；在新库按credential_hash确认原session已撤销。Cookie与请求事件仅保留私有目录，不提交。

本次实际验收：甲在页面点击驳回，正式execute回放返回409 APPROVAL_NOT_GRANTED；乙在页面点击批准、退出204，从实际出站logout请求中留存原Cookie/CSRF，再用该凭据回放execute返回401 UNAUTHENTICATED；不声称原凭据已在服务端撤销前持久化。独立PG审计确认甲REJECTED、乙APPROVED/version2，两个新operation均0工单；乙原credential_hash对应审批reviewer_session且revoked。克隆旧工单和源库工单当前快照均与实验前逐值相同。该票表对比不代表独立证明源库所有表从未发生变化；工具实施期间对源库仅执行dump与只读查询。

页面截图与公共操作回执位于 `docs/images/lesson27-controlled-approval-2026-12-03/`，覆盖甲审阅/驳回与中英文、乙批准/退出。协议篡改/重放通过HTTP证据证明；不声称页面按钮能够提交任意参数。浏览器原Cookie/CSRF只留在target私有目录。

fixture v2计数：selection2、answer2、judge0、embeddingAttempts2。前两次embedding用于维护员导入，后续两次keyword未增加embedding次数。judge0表示v5本轮未调用该fixture judge分支，不可声称模型裁判已经验收。旧fixture阶段selection3对应保留的profile失败，未算成功。受控模型的usage写入仅在新实验数据库，不能混入原真实预算账本。原真实模型双租户成功/负例B属于另一层证据，本实验不替代它们。

复跑CLI顺序：先启动新隔离lab，再运行controlled-lab生成PENDING，手动截图甲点击驳回后，可运行 `node scripts/lesson27/finish-controlled-lab.mjs <manifest>` 完成甲拒绝执行及乙协议批准/退出回放；如果像本次一样由浏览器完成乙批准/退出，勿再运行finish切换审批会话。本轮从实际logout请求留存并私有保存b-approved-browser-context.json，再用 `node scripts/lesson27/audit-controlled-lab.mjs <manifest>` 独立PG核验。`verify-controlled-lab.ps1 -Manifest <manifest>` 核实际进程创建时间、JAR路径及SHA、TCP可达与health/live200；端口归属枚举不可用会明确标记，不虚称完全独立证实listener归属。

本轮保留的失败：初次新endpoint导致embedding profile不一致，MCP返回远程失败；曾在clone尝试重标旧identity，随后依据原库只读identity恢复，未作为有效证据。正式修正通过新文档导入生成自洽新revision。其间preview的Windows ESM导入路径已修复。所有失败仅发生在隔离库；原库未修改。

可选构建清单：`powershell -NoProfile -File scripts/lesson27/start-controlled-lab.ps1 -ReviewedArtifact <私有构建清单绝对路径>`。默认固定本次产物；参数允许使用另一个经过审查的干净a0a97d7构建。清单包含sourceCommit、jarPath、jarSha256，源码必须固定完整a0a97d754d3f90d9f0029c8d78a98c3c7d7c2e07，磁盘JAR必须匹配清单SHA256。参数校验不独立证明构建清洁性，不能将任意JSON当作来源证明；本轮页面证据仍只对应默认产物。

本轮未执行finish-controlled-lab.mjs，仅检查其语法。实际409/401来自浏览器操作和原凭据协议回放；不可声称通用finish CLI已端到端通过。Windows PowerShell 5与PowerShell 7已分别对同一现有manifest执行只读verify并通过，修复覆盖DateTime对象与ISO字符串解析、保持UTC时间语义；不涉及服务重启或模型请求。公共脱敏PG审计、计数、双Shell回执及截图说明见[页面验收说明](../images/lesson27-controlled-approval-2026-12-03/README.md)。
