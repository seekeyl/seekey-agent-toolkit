# 流程 develop：一次一步地实施与提交

## 目标

严格按活动任务的 L1-L5 分级计划推进：每次只做 `sat next` 返回的当前步骤，用真实证据通过 `sat step submit`。

## 标准循环

1. `sat next --json`
   - 退出码 0 且 `data.state=ready`：继续。
   - 退出码 3 且 `state=awaiting_human`：停止实现，转 `review` 的人工流程。
   - 退出码 3 且 `state=blocked`：读 `data.blocking.reason`，解除阻塞后再提交 `done`。
   - 退出码 1 且 `state=invalid`：证据/状态复验失败；先运行 `sat acceptance check` 或 `sat resume` 查看错误并修复，不得继续推进。
2. `sat context --json`（可用 `--max-chars` 设置预算）。上下文包含当前步骤动作、验收项、硬约束与结果模板；只执行这些内容。
3. 执行当前步骤：
   - 需要修改文件时只改当前步骤范围；
   - 需要运行测试/检查时真实运行，将输出保存到 `tmp/` 或作为证据文本；
   - 不得修改 `.sat/tasks/*.json` 或 `.sat/index.json` 来“跳过”步骤。
4. 写 `tmp/result.json`（或 context 指定的文件名）：
   - `status` 为 `done` 时，`acceptance` 必须覆盖当前步骤所有验收项；
   - 自动项 `status` 必须为 `pass`，并用 `evidenceIds` 引用真实有效证据；
   - 证据类型：`command`/`test` 需 `command`（仅元数据，不会被执行）、`exitCode`、`path` 或 `output`；`file` 需 `path`；`note`/`review`/`measurement` 需 `content` 或 `path`；
   - `summary`、证据 `summary`、命令与人工决策不得保留 `{{...}}` 等占位符；
   - 实测失败时用 `status: failed` 记录失败（或修复后重新取得通过证据），不要用 `done` 提交失败证据。
5. `sat step submit --file tmp/result.json --json`。
   - 0：步骤完成；若任务未结束，回到第 1 步取下一步。
   - 1：证据缺失/失败/过期、验收项不满足或字段非法；修复后重新提交。
   - 3：等待人工判断（自动项已保存）或记录为阻塞；按输出处理。
6. 循环直到 `sat next --json` 返回 `state=completed`；进入 `review` 运行 `sat verify --json`。

## 提交示例（command 证据）

```json
{
  "taskId": "T-0001",
  "stepId": "S2",
  "status": "done",
  "summary": "实现离线检查并运行相关测试。",
  "evidence": [
    {
      "id": "E1",
      "type": "command",
      "command": "mvn -q test",
      "exitCode": 0,
      "summary": "相关单元测试通过",
      "path": "tmp/test-output.log"
    }
  ],
  "acceptance": [
    {"acceptanceId": "S2-A1", "status": "pass", "evidenceIds": ["E1"], "note": "变更说明见 summary"},
    {"acceptanceId": "S2-A2", "status": "pass", "evidenceIds": ["E1"], "note": "测试输出 exitCode=0"}
  ]
}
```

## 常见失败处理

| 错误码/状态 | 处理 |
| --- | --- |
| `EVIDENCE_MISSING` | 运行真实命令或保存真实文件到工作区；不要引用不存在的 id/path |
| `EVIDENCE_EXPIRED` | 重新取得最新证据（或更新未过期的观察/有效期） |
| `EVIDENCE_FAILED` | 修复实现后重跑；失败结果只能用于 `status: failed` |
| `ACCEPTANCE_MISSING` | 覆盖当前步骤全部验收项，包括 `mode=human`（其通过由人工决定） |
| `HUMAN_DECISION_REQUIRED` | 交由人工负责人；执行者不得伪造 reviewer/note |
| `TASK_COMPLETED` | 任务已完成；如需返工创建新任务 |
| `STEP_MISMATCH` | 你提交的不是当前步骤；重新运行 `sat next` |
