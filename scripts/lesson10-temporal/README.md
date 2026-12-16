# 第十课：CLI 观测结果解析

当 CLI 开启 `--no-json-shorthand-payloads` 时，`workflow query` 返回的 `queryResult` 是 `{payloads:[...]}`，不是直接带有 `state` 的业务对象。先读取 `state` 会中断观测，但这不能说明服务端流程失败，更不能据此重建流程。

`cli_json.py` 提供两个无网络、无数据库写入的函数：

- `decode_query_result(stdout)`：解析原始 Query envelope，或明确的单对象 shorthand，返回业务 JSON 对象。
- `decode_json_payload(payload)`：解析单个 `json/plain`、规范 base64、严格 UTF-8 的 JSON 对象，可供完成结果复核使用。

解析拒绝重复键、非有限数值、多 payload、未知编码、异常 envelope、非法或非规范 base64 及超出 2 MiB 的输入。错误使用固定代码，不回显原始正文。这是固定版本实验的观测协议，不授予业务权限，也不依据 `state` 字符串自行判定恢复成功；运行 ID、截止时间、部署版本、历史和 PG 回执仍须分别核对。

从仓库根目录运行：

```powershell
python -m unittest discover -s scripts/lesson10-temporal -p 'test_cli_json.py'
```

10 项无外部服务测试含实际失败响应形状，以及中文、原始完成结果、shorthand 和拒绝路径。对应 CI 会运行本套测试；Java 模块的 31 项与这里的 10 项分别统计，不把它们称为真实服务部署实验次数。

本次真实观测失败和未完成边界见 [2026-12-16 路由实验接手记录](../../docs/verification/lesson10/2026-12-16-routing-observer.md)。
