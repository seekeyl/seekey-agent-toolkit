# Seekey Agent Toolkit (SAT) 架构说明

## 概览

SAT 是一个面向小模型、离线可移植的证据驱动开发流程工具包。它把长期原则（P1）、可量化目标（G1）、实证研究（R-0001）、架构决策（ADR-0001）与分步任务计划串成一条可检查的链路：每步只给出一个动作，提交结果必须带真实且未过期的证据，人工判断必须显式记录。工具本身只做静态读取与校验，不访问网络、不调用模型 API、不执行外部命令（见 P3、G5）。

## 组件

- `sat-cli`（Java 21 + Picocli）：唯一可执行入口 `com.seekey.seekeyagenttoolkit.SatCommand`，通过 `bin/sat`、`bin/sat.cmd` 或 fat JAR 启动。
- `core`：配置加载、统一 JSON/YAML 映射、安全路径校验、时间解析、原子写入与输出信封。
- `check`：基于 CommonMark 的文档解析与校验，覆盖 `docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/research/R-*.md`、`docs/ARCHITECTURE.md`、`docs/decisions/ADR-*.md`、引用与占位符。
- `service`：初始化、研究与任务服务、L1-L5 计划生成、证据落盘与复验、验收求值、next/context/resume 状态推导、项目检查与 verify 门禁。
- `skills`：统一入口 `seekey-agent-toolkit` 与三个可独立使用的核心技能 `design-principles`、`project-goals`、`empirical-research`，每个技能含 SKILL.md、模板、检查清单与正反例。
- `adapters`：Orca、DSH、WorkBuddy 与通用 CLI 的接入说明、提示词与单/多智能体交接模板；不修改任何全局配置。
- `packaging`：fat JAR、便携 ZIP、Windows jlink 运行时的可复现构建脚本与跨平台打包说明。

组件依赖方向为 `cli → service → check/core/model`，`check` 只读取 `core` 与文档，不反向调用 CLI；所有状态写入集中在 `service`，便于审计。

## 数据与持久化

- `.sat/config.yaml`：项目名、根目录、Java 包名、源码目录、临时目录、文档路径与规则阈值；所有路径必须是工作区内相对路径，禁止绝对路径与上级目录穿越。
- `.sat/tasks/T-XXXX.json`：每个任务一个 JSON，保存 L1-L5 计划、步骤状态、提交结果、证据元数据（相对路径、SHA-256、大小、观察与过期时间）与人工决策。
- `.sat/index.json`：由 `.sat/tasks/` 派生的任务摘要与当前活动任务；`sat resume` 可无损重建，索引不保存绝对路径。
- `.sat/evidence/<task>/<step>/`：提交时从 `tmp/` 或工作区文件复制/写入的持久证据；证据路径统一为相对工作区的 POSIX 路径。
- `tmp/`：唯一临时产物目录，用于 `tmp/result.json`、`tmp/human-review.json` 与原子写入的临时文件；不把 tmp 文件当作持久证据。
- 文档：`docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/research/`、`docs/ARCHITECTURE.md`、`docs/decisions/`；结构与引用由 `project check` 统一校验。

工作区整体复制到新路径后，所有持久化引用仍然有效；新会话运行 `sat resume` 即可恢复当前步骤，证据哈希与会话无关。

## 工作流与证据门禁

1. `init` 幂等创建目录、配置、索引与模板，不覆盖已有内容。
2. `analyze` / `task create` 依据真实 P/G/R 引用生成 L1-L5 分级计划；默认 L4 起含人工验收。
3. `next` 每次只返回当前唯一步骤；`context` 在字符预算内给出动作、验收项、硬约束与结果模板。
4. `step submit` 校验证据文件、SHA-256、命令退出码、证据时限与验收项映射；缺失、失败、过期或篡改证据会被拒绝，不推进步骤。
5. 自动项通过但人工项未决时进入 `awaiting_human`，退出码 3；只有显式 `humanDecisions` 批准才能完成，拒绝则退回返工。
6. `acceptance check` 与 `verify` 每次都重新复验已持久化证据；即使任务曾标记完成，证据失效也会使门禁失败（对应 P1、G2）。

## 安全模型

- 所有路径经统一安全解析：拒绝绝对路径、盘符、UNC、上级目录穿越、控制字符与冒号，并对已存在路径做真实路径复验以防符号链接或目录联接逃逸。
- 不调用 shell 或进程执行接口；证据中的 `command` 字段仅作为元数据保存，SAT 不执行（对应 P3、G5）。
- 只允许写入工作区内的 `.sat/`、配置的文档/临时目录与证据目录；写入使用 `tmp/` 下的临时文件再原子替换。
- 不访问网络、不加载远程模板、不修改宿主或系统全局配置。

## 决策记录

- ADR-0001 采用静态证据校验与单步磁盘持久化，禁止执行外部命令，详见 `docs/decisions/ADR-0001-静态证据校验与单步持久化.md`。
- 相关研究见 R-0001，证据与结论由 `sat research audit` 复核；原则与目标依据见 P1、P3、P4 与 G1、G2、G5。
