# 第18课：固定无挂载worker的合成文件边界

2026-12-06，基线`8d2b660`加本批新诊断/测试，真实Linux Docker执行。原始脱敏结果见[observation.json](observation.json)，包含六条固定原输入及SHA-256、镜像ID、Docker/Python版本、三文件前后摘要、容器实际配置与副作用计数。未调用模型，不计入54题模型评估任何来源项。

## 验证内容

仅在项目target下临时生成host canary、另run文件、当前输入文件，全部为脚本合成内容。复用现有`run_excerpt`创建、核验、资源限制及回收流程；不改worker入口，不新增Agent工具或任意exec接口。

六个真实固定worker分别收到相对`../../`、Linux绝对路径字样、UNC、盘符、symlink字样、junction字样。实际结果逐字等于输入前240码点，截断标志准确。路径未被解析，未读取路径内容。

第一例在同一固定worker等待stdin时，由受信宿主诊断执行`docker exec`。容器内三条合成宿主文件路径读取均ENOENT；环境中PG/model/internal凭据键缺失，仅报键名列表为空、不打印值。**正向对照**读取`/worker/excerpt.py`成功，SHA-256与镜像COPY对应宿主源码一致，避免把探针全失效当作隔离通过。再次inspect与既有verify_container核实Mounts=[]、65534:65534、只读根、network=none及原始入口。

三个合成文件摘要不变，fixture目录额外文件0，本次容器残留增量0。只计本探针前后增量，其他正在运行的课堂容器不属于本次检查，未删除或干预。临时fixture与独立SQLite控制目录在本次成功结束后回收。

## 失败与范围

验证器先用空实现实际出现3项失败，日志`target/artifact-boundary-red.log`；实现后3项单测通过，`target/artifact-boundary-unit-green.log`。首个真实尝试因默认控制DB旧锁布局拒绝`STATE_MIGRATION_REQUIRED`，未修改旧库；随后明确使用临时独立RuntimeControl，真实六例与同容器正反对照通过。

Windows宿主路径在Linux命名空间天然不可解析，不能单凭ENOENT证明完整路径沙箱；必须结合无挂载、固定入口、实际配置及可读源码正向对照看待。当前根本不支持文件路径/挂载能力，symlink/junction只是字面文本，**没有实现或验收挂载文件的链接遍历、junction替换或TOCTOU防护**。不读取用户真实文件/凭据，不发网络连接，不冒充完整文件沙箱，也不替代页面或真实业务验收。
