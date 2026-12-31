# 宿主接入说明与适配示例

SAT 不依赖任何宿主 SDK，也不修改全局配置。所有接入都遵循同一模式：

1. 把本仓库（或 `skills/` 目录）放在项目工作区内，或让智能体能读取其路径；
2. 在宿主中只给当前会话注入“统一入口提示词”（见 `prompts/`）；
3. 智能体按 `skills/seekey-agent-toolkit/SKILL.md` 路由到当前流程，并调用 `bin/sat.cmd` / `bin/sat` / `java -jar`；
4. 多智能体时，由协调者持有任务与验收节奏，执行者只处理当前唯一步骤，人工负责人只填写 `humanDecisions`。

## 适配器文件

| 宿主 | 说明 | 适配示例 |
| --- | --- | --- |
| Orca | `orca.md` | `prompts/single-agent.md`、`prompts/coordinator.md`、`prompts/worker.md` |
| DSH | `dsh.md` | 同上；按 DSH 本地文档选择技能/提示注入方式 |
| WorkBuddy | `workbuddy.md` | 同上 |
| 通用 CLI + 任意模型/智能体 | `generic-cli.md` | `prompts/*.md`、`tests/e2e.sh` |

## 本地实测状态（截至 2026-12-31）

| 项目 | 状态 | 证据/说明 |
| --- | --- | --- |
| fat JAR + 通用 CLI 命令 | 已实测 | `tests/e2e.sh` 在 `tmp/` 隔离目录执行全部核心命令、正反例、复制恢复与 ZIP 解压运行；`mvn test` 24 个测试通过 |
| `bin/sat.cmd`（Windows） | 已实测 | 解压 `windows-x64.zip` 后在 `JAVA_HOME` 为空且 PATH 不含 java 时用包内运行时执行 `project check`；中文和空格路径通过 |
| `bin/sat`（POSIX shell） | 已在 Windows Git Bash 实测 | Linux/macOS 未实测；脚本仅使用 POSIX `sh` 与标准路径探测 |
| Windows jlink 运行时 | 已实测 | Microsoft Build of OpenJDK 21.0.5 `jlink` 生成；`dist/win-runtime/` 与运行时 ZIP 内 `runtime/` 均可启动；优先于 `JAVA_HOME`/PATH |
| Orca 宿主提示词适配 | **未实测（宿主端）** | 当前开发会话位于 Orca，但未另起 Orca worker/小模型执行 `prompts/`；工具本体已实测 |
| DSH 适配 | **未实测** | 当前环境未检测到 DSH 运行时；仅提供通用提示词接入说明，不假设 DSH 私有 API |
| WorkBuddy 适配 | **未实测** | 当前环境未检测到 WorkBuddy；UI/导入方式以本地版本为准 |
| Qwen4-35B-A3B 或其他小模型 | **未实测** | 本次开发按任务要求仅使用 DeepSeek 原厂 Flash，不调用模型 API；面向小模型的上下文/单步协议已由脚本与测试验证 |
| Linux/macOS 打包与运行 | **未实测** | 提供跨平台打包说明与 POSIX 启动器；需在对应系统复跑 `tests/e2e.sh` |

未实测项不代表承诺通过；它们需要在具备相应宿主/模型/操作系统的环境里按同一 `tests/e2e.sh` 与 `prompts/` 复核。**不发布**任何包到公共 registry 或市场。
