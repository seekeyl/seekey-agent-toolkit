# 流程 review：验收、复核与交接

## 目标

确认“完成”由真实有效证据支持；明确标出尚需人工判断的验收项；确保项目文档、引用、索引和任务状态一致。

## 步骤

1. 查看当前状态：

```sh
sat resume --json
sat acceptance check --json        # 当前活动任务；也可 --task T-0001 / --all
```

2. 解读 `acceptance check`：
   - 退出码 0：全部验收项与证据通过（或任务全部完成）；
   - 退出码 1：存在失败、未满足、缺失/过期/被篡改证据或缺少必要验收项；
   - 退出码 3：自动项均通过，只有人工验收项待判断，任务**尚未完成**。
3. 人工验收（`mode=human`）：
   - 由人工负责人审阅 `sat next --json` 或 `sat context --json` 中列出的 `pendingHuman` 与证据路径；
   - 填写 `tmp/human-review.json`（仅含 `taskId`、`stepId`、`status=done`、`summary`、`humanDecisions`）；
   - `decision` 只能 `approve` 或 `reject`；必须填写真实 `reviewer` 与 `note`；可选 `decidedAt`（缺省为提交时间）；
   - 运行 `sat step submit --file tmp/human-review.json --json`：
     - 批准且其余自动项有效 → 步骤与任务完成，退出码 0；
     - 拒绝 → 步骤退回 `pending`，任务回到 `in_progress`，需返工；退出码 1；
     - 仅部分批准 → 仍等待剩余人工项，退出码 3。
   - 执行者/模型不得代替人工填写 `humanDecisions`。
4. 全量门禁：

```sh
sat verify --json                  # 文档 + 项目规则 + 当前活动任务
sat verify --task T-0001 --json    # 指定任务
sat verify --all --json            # 所有任务都必须完成并通过
```

   - 退出码 0：所有检查与验收通过；
   - 退出码 1：文档/引用/占位符/Java 包名/索引/任务/证据或验收失败，或任务尚未完成；
   - 退出码 3：仅剩人工验收项待判断。
5. 复核重点（写入审查证据）：
   - 目标与护栏是否满足？是否有越过范围或未记录的风险？
   - 证据是否有效且没有被删除/篡改/过期？`verify` 会复验 SHA-256、大小与时间。
   - 研究结论是否为四选一、引用真实 P/G、证据有效？`sat research audit --json`。
   - 架构文档与 ADR 是否同步？`sat project check --json`。
6. 交接：输出 `sat resume --json`、`sat verify --json` 结果与未决人工项；确保他不依赖聊天记录即可恢复。

## 注意

- 等待人工不是通过；`acceptance check`/`verify` 会以退出码 3 明确标出。
- 已完成任务的证据若后来失效（删除、哈希变化、过期、`evidenceMaxAgeDays` 超期），`acceptance check` 与 `verify` 会立即失败；需重新取得证据并重新提交/返工。
- 不要手动修改 `.sat/tasks/*.json` 的 `status` 或伪造 `humanDecisions` 来通过门禁。
