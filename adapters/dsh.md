# DSH 接入说明（不改全局配置）

> 本地环境未检测到 DSH 运行时，本节为**未实测**的通用适配说明；不假设 DSH 的私有命令或 API。若你的 DSH 版本支持 skills/角色提示/工作区指令，请按本地文档选择等价方式。

## 接入方式

- **只读挂载技能**：把 `skills/` 放在工作区内，让 DSH 会话能读取 `skills/seekey-agent-toolkit/SKILL.md`；如果 DSH 支持技能目录扫描，只把 `skills/` 作为项目级技能源，不修改用户级/全局技能目录。
- **提示入口**：把 `adapters/prompts/single-agent.md` 内容作为当前会话的首条任务提示；单/多智能体分别使用 `single-agent.md` 或 `coordinator.md` + `worker.md`。
- **工具调用**：DSH 执行环境若能运行 shell，使用 `bin/sat.cmd`（Windows）或 `bin/sat`（POSIX）；否则用 `java -jar <路径>/seekey-agent-toolkit-1.0.0.jar`。所有命令加 `--json`。
- **状态与交接**：不使用 DSH 的隐式会话变量；全部状态从 `.sat/` 读取。交接材料固定为 `sat resume --json`、`sat next --json`、`sat context --json` 与 `sat verify --json` 输出。
- **权限边界**：执行者只读写当前工作区；人工负责人是独立角色，不把其审批写成执行者的提示。

## 适配示例（DSH 提示片段）

```text
本会话只处理 SAT 当前步骤。先读 skills/seekey-agent-toolkit/SKILL.md，并只加载当前流程对应的 references/<flow>.md。
运行 `sat resume --json`；若返回 no_task 或需要新建，再运行 `sat next --json` / `sat task list --json`。
不要依赖上一轮对话或 DSH 内存：需要上下文时运行 `sat context --json`。
执行当前步骤后写 tmp/result.json 并运行 `sat step submit --file tmp/result.json --json`。
若 DSH 将任务分派给子智能体：把 worker 提示词与当前步骤 context 交给子智能体，只接收其 step submit JSON 摘要；
由协调者用 `sat acceptance check --json` 复核。人工验收由人工负责人单独填写 humanDecisions。
不修改 DSH 或系统全局配置。
```

## 验证建议（待有 DSH 环境时）

1. 在 DSH 中以项目级方式加载 `skills/`（非全局）；
2. 运行 `tests/e2e.sh` 确认 CLI 基线；
3. 用单个 L2 任务走完 `resume → next → context → step submit → verify`；
4. 用 L4 任务确认 `awaiting_human` 退出码 3、人工 `human-review.json` 提交后完成；
5. 将结果补充到 `adapters/README.md` 的实测状态表，未复测前保持“未实测”。
