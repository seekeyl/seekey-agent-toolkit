# 流程 analyze：理解现状、对齐目标、选择级别

## 目标

在写代码或创建任务前，把需求对齐到真实目标（G）和原则（P），判断风险级别与需要的研究，形成可执行任务。

## 步骤

1. 读取项目状态：
   - `sat project check --json`（必须无错误；警告中的“基线待测”要如实记录）。
   - 查看 `docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/ARCHITECTURE.md`、`docs/decisions/`。
   - 若存在研究文档，加载 `../empirical-research/SKILL.md` 检查结论是否为 `adopt`/`adapt`/`reject`/`ask`。
2. 明确问题：
   - 要改变什么可观察行为？对应哪个真实 G 编号？
   - 哪些 P 原则与护栏约束方案？
   - 哪些关键假设未知，需要先做最低成本实验？
   - 如果有多个目标冲突，列出取舍并交给人工决策，不要自行编造优先级。
3. 选择级别（L1-L5）：
   - L1 单点微改；L2 范围清晰小改；L3 需要对齐/取舍；L4 跨模块或需实证决策（默认含人工验收）；L5 高风险/长期影响。
   - 原则：**选能覆盖风险的最低级别**；涉及跨模块、数据迁移、安全、不可逆操作时不要压到 L1/L2。
4. 查看已有任务：`sat task list --json`。若存在未完成的活动任务，先完成或用 `sat task activate` 明确切换。
5. 创建任务（若所选级别为 L3+，必须 `--goal`）：

```sh
sat task create --title "..." --level L3 --goal G1 \
  --accept "验收项文字" [--human-accept "人工验收项"] --json
```

6. 查看唯一下一步：`sat next --json`。若 state 为 `ready`，进入 `develop`；若需要先验证假设，转入 `research`（或在计划步骤 S2 中执行研究）。

## 产出

- 一个活动任务 JSON（`.sat/tasks/T-XXXX.json`）与 L1-L5 分级计划；
- 清楚的目标/原则引用、验收项、证据要求；
- 明确的级别理由与剩余未知项（写进 `--description` 或分析证据）。

## 避免

- 不引用不存在的 G/P/R 编号；
- 不在分析阶段提前修改实现（除非当前步骤就是分析并需要保存证据文件到 `tmp/`）；
- 不因“想快”把 L4 降为 L1 绕过人工验收。
