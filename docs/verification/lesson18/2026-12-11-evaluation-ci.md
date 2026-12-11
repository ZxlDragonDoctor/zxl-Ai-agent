# 第18课评估采集器Python3.12 CI修复

GitHub run48601126490的Python组失败于文件HTTP捕获；本地Windows Python3.8.6原先通过不代表Python3.12兼容。

## 根因与修复

文件fixture使用真实HTTP/1.0及Content-Length。Python3.12的HTTPResponse.read1读满声明长度时立即关闭响应文件，底层socket随之释放。采集器仍在下一轮对缓存socket调用settimeout，产生OSError（Windows合成loopback记录errno10038）；第一条创建会话HTTP响应完整却被判失败，因此后续文件请求及读取根本没有发生。不是凭据、有效期或模型错误。

接收循环现在先检查response.isclosed，固定长度完成后不再操作已释放的socket；循环结束仍检查response.length，声明长度未读完则拒绝。没有把fixture改成HTTP/1.1掩盖缺陷，没有降低字节上限、UTC有效期、媒体类型、原总截止或授权校验。

额外用例揭示原Python3.8还会把提前EOF的完整JSON当成功：服务声明JSON字节数加3但只发送有效JSON，旧代码未拒绝。修复明确保留这个拒绝条件。新增四项实际HTTP检查覆盖固定长度正常、固定长度提前EOF、HTTP/1.0无长度的EOF正常结束及EOF慢体的原总截止；既有分块、文件读取、重定向与限额继续运行。

## 实际证据

| 环境/阶段 | 结果 | 本地日志 |
| --- | --- | --- |
| Windows CPython3.12.14旧代码 | 29项，6失败，与CI文件HTTP组相同 | target/evaluation-py312-red.log |
| Linux CPython3.12.16旧代码 | 29项，6失败 | target/evaluation-linux312-red.log |
| Windows CPython3.8.6新增提前EOF用例，修复前 | 31项，1失败：未抛拒绝 | target/evaluation-new-transport-red.log |
| Windows CPython3.8.6修后全组 | 33项，零失败/错误 | target/evaluation-py38-green.log |
| Windows CPython3.12.14修后全组 | 33项，零失败/错误 | target/evaluation-py312-green.log |
| Linux CPython3.12.16修后全组 | 33项，零失败/错误 | target/evaluation-linux312-green.log |

Linux使用已存在本地镜像sha256:c5ba3deef00c7758561a0f03c26f44f10589263d40e732b8748e0d1f38f6dd89，`--network none`，仅只读挂载脚本目录，容器内loopback HTTP，不访问供应商或生产服务、不写宿主运行数据。各组命令均为`python -B -m unittest discover`（Windows增加`-s scripts/lesson18-evaluation`）；没有跳过失败或改变CAPTURED断言。此次尚未以重新运行GitHub同job证明远程绿；推送后的CI状态需另核对。

这些是采集传输及报告契约测试。providerConfirmed仍为false，独立观察者、人工复核与完整126次真实模型评估没有由本修复完成。
