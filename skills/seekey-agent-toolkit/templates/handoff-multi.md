# 多智能体交接模板（协调者 / 执行者 / 人工负责人）

## 角色边界

- **协调者**：创建任务与级别、选择目标、分派当前步骤、汇总证据、触发验收；不代替人工签批。
- **执行者**：只读取当前步骤上下文并提交结果；一次只做一个步骤；证据必须真实。
- **人工负责人**：对 `mode=human` 的验收项填写 `humanDecisions`（`reviewer`、`note`、`approve/reject`）。

## 协调者 → 执行者（派发）

```text
任务：<TASK_ID>（<L1-L5>）；当前步骤：以 `sat next --json` 输出为准。
工作区：<路径>。仅加载 skills/seekey-agent-toolkit/SKILL.md、references/develop.md 和任务引用的核心技能。
先运行：`sat context --json`。
只完成当前步骤，写 tmp/result.json 后运行 `sat step submit --file tmp/result.json --json`。
禁止：提前做后续步骤、伪造证据、代填 humanDecisions、修改任务/索引文件。
回报：step submit 的 JSON 结果（退出码、state、taskStatus、stepId、errors）。
```

## 执行者 → 协调者（完成回报）

```text
step submit --json 结果：<粘贴完整 JSON>
本次改动/产出：<摘要>
证据路径：<相对路径列表>
阻塞或人工项：<无 / 明确列出 acceptanceId 与需要谁决策>
建议下一步命令：sat next --json
```

## 协调者 → 人工负责人（验收请求）

```text
任务 <TASK_ID> 步骤 <STEP_ID> 的自动验收项与证据已通过，等待人工判断：
- <acceptanceId>：<text>
需要你：审阅证据后填写 tmp/human-review.json（只含 humanDecisions），运行
`sat step submit --file tmp/human-review.json --json`。
decision 仅 approve 或 reject；必须填写真实 reviewer 与 note。
```

## 跨会话/跨机器恢复

1. 复制整个工作区（保留 `.sat/` 相对结构；不要只复制任务 JSON 而丢掉 `.sat/evidence`）。
2. 在新位置运行 `sat resume --json`；如索引缺失或过期会自动重建。
3. 之后由协调者继续 `sat next`；执行者不共享内存或聊天历史。
