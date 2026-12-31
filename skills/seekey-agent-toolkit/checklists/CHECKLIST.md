# seekey-agent-toolkit 统一入口检查清单

- [ ] 只加载了当前流程对应的 `references/<flow>.md` 与必要核心技能
- [ ] 未修改宿主或系统全局配置；只读写当前工作区
- [ ] 已确认 `.sat/config.yaml` 与文档检查状态（`sat project check`）
- [ ] 任务级别 L1-L5 与风险匹配；L3+ 引用了真实目标
- [ ] 当前步骤来自 `sat next`，没有提前处理后续步骤
- [ ] 执行前读取 `sat context`，未超出字符预算
- [ ] 证据来自真实文件/输出，路径为相对路径，未伪造或复用失败证据
- [ ] `step submit` 通过后才宣称步骤完成；退出码 3 表示仍待人工/阻塞，未当作完成
- [ ] 人工验收项由人工负责人填写 `humanDecisions`，执行者未代签
- [ ] 需要研究时结论为 adopt/adapt/reject/ask 之一，引用真实 P/G，证据有效
- [ ] 需要长期取舍时已写 ADR 并更新架构文档
- [ ] 最终运行 `sat verify --json`（或 `--task/--all`）退出码为 0
- [ ] 跨会话/复制路径后先运行 `sat resume`，不依赖旧会话内存
