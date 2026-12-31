# 流程 learn：沉淀长期资产与跨会话恢复

## 目标

把交付中获得的经验沉淀为可复用、可检查的长期资产（原则、目标、研究、ADR），并确保任何新会话/新路径都能仅凭磁盘状态恢复。

## 何时使用

- 任务完成或人工验收后，需要更新原则/目标/研究/ADR；
- 新会话开始、工作区被复制/移动、或索引与任务版本不一致；
- 任务失败后复盘，需要更新基线、护栏或研究结论。

## 沉淀路径

1. **恢复状态**：`sat resume --json`。它会从 `.sat/tasks/` 重建/校正 `.sat/index.json`，不依赖旧会话内存；复制工作区后直接在新路径运行即可。
2. **研究结论**：若任务中产生新事实或实验，按 `../empirical-research/SKILL.md` 更新或新建 `docs/research/R-*.md`，运行 `sat research audit --json`。
3. **长期原则**：若出现反复争论的取舍，按 `../design-principles/SKILL.md` 更新 `docs/PRINCIPLES.md`（废弃不删编号）。
4. **项目目标**：按 `../project-goals/SKILL.md` 更新 `docs/GOALS.md`：
   - 重新测量后刷新基线值与日期；
   - 仍未测量则保持“待测”，不得编造；
   - 达成则改为 `achieved`、退役改为 `retired`，或更新目标日期。
5. **决策记录**：长期架构/流程取舍写入 `docs/decisions/ADR-*.md`（模板 `templates/ADR.template.md`），并更新 `docs/ARCHITECTURE.md` 的“决策记录”。
6. **全量检查**：

```sh
sat project check --json
sat research audit --json
sat verify --json
```

## 跨会话 / 复制恢复

- 必须复制整个工作区目录（包含 `.sat/tasks/`、`.sat/evidence/`、`.sat/config.yaml` 与 docs）；状态只保存相对路径。
- 新位置运行：
  1. `sat resume --json`（必要时自动修复索引）；
  2. `sat acceptance check --json`（复验证据哈希、时间与人工项）；
  3. `sat next --json` 继续唯一下一步。
- 如果证据文件丢失或过期，`resume`/`acceptance check`/`next` 会报告失效状态，不能误判完成；需要重新取得证据或新建返工任务。
- 不要把 `.sat/evidence` 留在旧机器上再复制任务 JSON；不要手工写绝对路径。

## 交接时必须给出

- 工作区路径；
- `sat resume --json` 的当前任务、状态、当前步骤与下一步命令；
- `sat verify --json` 结果；
- 所有待人工项（`acceptanceId`、文本、责任人）与未决风险；
- 如需人工决策，给出 `tmp/human-review.json` 模板与提交命令。

## 不要

- 不把临时产物留在 `tmp/` 之外，不把构建缓存、密钥、个人环境配置写入工作区状态或提交；
- 不通过删除历史原则/目标/研究/ADR 来掩盖失败；用状态字段与替代编号保留可追溯性。
