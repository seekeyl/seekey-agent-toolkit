---
name: seekey-agent-toolkit
description: Seekey Agent Toolkit（SAT）统一入口。根据当前任务按需加载 init / analyze / research / develop / review / learn 六个流程之一，协调 design-principles、project-goals、empirical-research 三个可独立使用的核心技能，用证据和小步计划驱动小模型完成可验证交付。
---

# Seekey Agent Toolkit（SAT）统一入口

面向只有小模型（例如 Qwen4-35B-A3B 级别）的环境：**一次只做一步、只加载需要的流程、先证据后完成、人工判断明确标出、全程离线**。无需 Astra、Spring、数据库、服务端、Python、Node 或模型 API。

## 核心约束（任何流程都适用）

1. **不编造**：未知基线写“待测”；不确定的结论用 `ask`；没有证据不写“通过”。
2. **一次一步**：`sat next` 只返回当前唯一步骤；执行后用 `sat step submit --file tmp/result.json` 提交，再取下一步。
3. **证据门禁**：证据必须落盘、非空、哈希匹配、未过期；缺失/失败/过期证据不会让步骤或任务完成。`sat` 从不执行 `command` 字段中的命令。
4. **人工判断显式化**：`mode=human` 的验收项只能由人工负责人通过 `humanDecisions` 明确 `approve`/`reject`；执行者不得代签。
5. **路径安全**：所有持久化路径为工作区内相对路径；拒绝 `..`、绝对路径、盘符和越界符号链接。
6. **不改全局配置**：只读写当前 SAT 工作区（`.sat/`、配置的 docs、tmp 目录）；不修改宿主或系统全局配置。
7. **只加载需要的流程**：先判断当前处于哪个流程，只读对应的 `references/<flow>.md` 与必要的核心技能，不要一次加载全部。

## 按需加载：六流程路由

| 触发信号 | 流程 | 按需读取 | 目标 |
| --- | --- | --- | --- |
| 新工作区、缺少 `.sat/` 或模板未填 | `init` | `references/init.md` | 初始化并让文档检查通过 |
| 需求不清、要定位现状/范围/风险 | `analyze` | `references/analyze.md` | 对齐目标与原则，判断级别，准备任务 |
| 关键假设未知、需要实验证据/结论 | `research` | `references/research.md` + `../empirical-research/SKILL.md` | 形成可审计研究与决策 |
| 有明确任务，开始实现与验证 | `develop` | `references/develop.md` | 按 L1-L5 计划逐步交付 |
| 需要验收、复核证据、准备交接 | `review` | `references/review.md` | 验收、人工决策、最终 verify |
| 需要沉淀原则/目标/研究/ADR 或跨会话恢复 | `learn` | `references/learn.md` | 更新长期资产并恢复状态 |

核心技能（独立可用，按需加载）：
- `../design-principles/SKILL.md`：维护 `docs/PRINCIPLES.md`（P 编号 + 取舍依据 + 代价）。
- `../project-goals/SKILL.md`：维护 `docs/GOALS.md`（G 编号 + 可量化指标/基线/目标/日期/护栏）。
- `../empirical-research/SKILL.md`：维护 `docs/research/R-*.md`（假设、可证伪实验、指标、证据、真实 P/G、四选一结论）。

## L1-L5 分级计划

| 级别 | 适用场景 | 步骤数 | 强制内容 |
| --- | --- | --- | --- |
| L1 | 单点微改、低风险 | 2 | 实施自检 → 验收 |
| L2 | 范围清晰的小改 | 3 | 定位分析 → 实施验证 → 验收 |
| L3 | 需要目标/原则对齐与取舍 | 5 | 分析 → 研究决策核对 → 实施 → 验证 → 验收 |
| L4 | 跨模块、需要实证取舍 | 7 | 基线 → 研究决策 → 设计评审 → 分阶段实施 → 集成验证 → 独立审查 → **人工验收** |
| L5 | 高风险、长期影响 | 9 | 护栏基线 → 最低成本实验 → ADR/评审 → 回滚可观测 → 小步实施 → 端到端验证 → 护栏失效验证 → 文档复盘 → **人工验收** |

级别阈值可配置：`rules.requireGoalFromLevel`（默认 L3 起必须 `--goal`）、`rules.humanAcceptanceFromLevel`（默认 L4 起自动加入人工验收项）。用户可用 `--human-accept` 追加人工项，用 `--accept` 追加自动项。

## 小模型标准循环（develop/review）

```sh
sat next --json                                  # 取唯一下一步；退出码 3 表示等待人工或阻塞
sat context --json                               # 取当前步骤精简上下文与结果模板（受 maxChars 限制）
# 按 context 执行当前步骤；真实运行命令/检查并把输出保存到 tmp/ 或直接写入 output
# 写 tmp/result.json（模板见 templates/result.template.json 或 context 输出）
sat step submit --file tmp/result.json --json    # 校验证据与验收项，成功才推进
sat next --json                                  # 重复，直到 state=completed
sat verify --json                                # 最终门禁
```

- 每次只处理 `next` 返回的步骤；**不要**提前实现后续步骤或伪造证据。
- `sat context --max-chars 2000` 可进一步压缩，但验收项、硬约束与结果模板会保留到预算上限。
- 只有人工负责人可以填写 `humanDecisions`；人工项待判断时 `step submit` 返回退出码 3，任务不会完成。

## 统一 JSON 信封与退出码

所有命令加 `--json` 时 stdout 为纯 JSON：

```json
{
  "ok": true,
  "command": "next",
  "exitCode": 0,
  "summary": "唯一下一步：S1 …",
  "data": {},
  "errors": [],
  "warnings": []
}
```

| 退出码 | 含义 |
| --- | --- |
| 0 | 成功 / 检查通过 / 步骤推进 |
| 1 | 校验或门禁失败（文档、引用、占位符、证据缺失/失败/过期、验收未通过） |
| 2 | 用法或配置错误（参数、YAML、非法路径配置） |
| 3 | 状态前置条件不满足或等待人工（未初始化、无活动任务、活动任务冲突、阻塞、待人工） |
| 4 | 内部错误 |

失败时先读 `errors[].code` 与 `hint`；不要通过删除检查、跳过人工步骤或伪造证据来“变绿”。

## 六流程速查

```sh
# init
sat init
sat project check --json

# analyze / 规划
sat project check --json
sat task create --title "..." --level L3 --goal G1 --accept "..." --json

# research
sat research new --title "..." --principle P1 --goal G1
sat research audit --json

# develop
sat next --json
sat context --json
sat step submit --file tmp/result.json --json

# review
sat acceptance check --json
sat verify --json

# learn / 恢复
sat resume --json
```

## 交接

- 单智能体：每个步骤完成后，下一位只需看 `sat resume` + `sat next` + `sat context`，不需要聊天历史。
- 多智能体：协调者负责 `task create`、人工决策与验收；执行者只拿到当前步骤上下文与结果文件契约；交接模板见 `templates/handoff-single.md`、`templates/handoff-multi.md`。
- 复制工作区到新路径后可直接 `sat resume`：持久化只含相对路径，索引可从 `.sat/tasks/` 重建。

## 模板、清单与实例

- 结果模板：`templates/result.template.json`
- 人工复核模板：`templates/human-review.template.json`
- 架构模板：`templates/ARCHITECTURE.template.md`
- ADR 模板：`templates/ADR.template.md`
- 单/多智能体交接：`templates/handoff-single.md`、`templates/handoff-multi.md`
- 清单：`checklists/CHECKLIST.md`
- 实例：`examples/small-model-run.md`
- 六流程细则：`references/init.md`、`analyze.md`、`research.md`、`develop.md`、`review.md`、`learn.md`
