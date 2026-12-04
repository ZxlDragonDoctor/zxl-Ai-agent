# 隔离摘录生命周期实施计划

> Use subagent-driven development where available; the parent continues if delegation is interrupted.

**Goal:** 同一受信控制库下多个CLI共享有界准入，取消/超时后验证真实容器回收，失败保留受控记录。

**Architecture:** 新runtime_control.py管理SQLite原子状态和monotonic期限；run_excerpt.py仍固定stdin→固定镜像→有界JSON。测试与真实Docker检查分开。

**Tech Stack:** Python3.8+标准库、SQLite、Linux Docker、现有Vue学习图谱。

- [x] 现有API行为red：累计期限、迟到输出、清理未确认不能成功。
- [x] 实现跨进程2active/4waiting、FIFO、终态、清理失败/重试及有界历史；补并发和恢复测试。
- [x] 接入剩余期限、取消、输出限额和容器删除确认；保留CLI原输入输出契约与隔离参数。
- [x] 扩展真实Docker生命周期检查，保留既有隔离检查并在Linux CI运行；实际确认终态、停止、资源回收。
- [x] 同步课程、明确尚未覆盖边界、双语图谱和页面逐状态截图。
- [x] 独立审查、选择性细粒度提交及push，核对远程检查，不混入用户其他改动。

执行证据：48d90e5核心、3c88877围栏/未知create、ca59ba4独立进程检查；18项最终控制回归、Linux Docker真实超时/取消/回收及37项图谱/生产构建通过。Java首轮Maven429发生在JUnit前，保留首败并单列后续检查。本单元不等于整课完成；授权产物、磁盘/锁元数据配额、未知create的管理员恢复与54例攻击继续留在总目标。
