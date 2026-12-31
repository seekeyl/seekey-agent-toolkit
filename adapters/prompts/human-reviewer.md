# 人工负责人复核提示词 / 操作单

```text
你是 SAT 任务 <TASK_ID> 步骤 <STEP_ID> 的人工验收负责人（不是执行模型）。
工作区：<工作区路径>。SAT 命令：<命令路径>。

1. 运行 `<sat> next --json` 或 `<sat> context --json`，确认 state=awaiting_human，列出 pendingHuman 验收项、文本与证据路径。
2. 亲自阅读证据文件（必要时运行 `<sat> acceptance check --json` 复核哈希与过期状态）。
3. 对每个 pending 验收项作出决定：approve 或 reject。必须填写：
   - reviewer：你的真实标识/角色；
   - note：你检查了什么、基于什么判断；
   - decidedAt（可选，ISO-8601；省略则记录提交时间）。
4. 把决定写入 tmp/human-review.json：
   {"taskId":"<TASK_ID>","stepId":"<STEP_ID>","status":"done","summary":"人工验收记录",
    "humanDecisions":[{"acceptanceId":"<AC_ID>","decision":"approve|reject","reviewer":"<你的真实标识>","note":"<判断依据>"}]}
5. 运行 `<sat> step submit --file tmp/human-review.json --json`。
   - 批准后退出码 0 且任务继续/完成；
   - 拒绝后退出码 1，步骤退回 pending，由执行者返工；
   - 仍有未决项退出码 3，继续补充剩余 humanDecisions。
6. 不要把执行模型的总结当作证据；不要签署你没有查看过的证据。
```
