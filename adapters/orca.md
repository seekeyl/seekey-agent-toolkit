# Orca 接入说明（不改全局配置）

## 接入方式

1. 在 Orca 中打开 SAT 工作区（或你的项目工作区，其中包含 `skills/` 与 `bin/`）。所有操作限制在该工作区内。
2. **不要**修改 Orca 的全局配置、全局提示或用户级设置；把提示词作为当前会话/任务首条消息发送。
3. Windows 使用 `bin\sat.cmd`，Git Bash/POSIX 使用 `bin/sat`；如果工作区是其他项目，用 `sat -C <SAT 仓库路径>` 运行工具，或把 `bin/sat*` 与 `skills/` 复制到项目内（不写全局 PATH）。
4. 单智能体：把 `adapters/prompts/single-agent.md` 填入工作区路径后发给一个执行会话。
5. 多智能体：
   - 协调者会话使用 `adapters/prompts/coordinator.md`；
   - 执行者会话（可并行/分派到其他 Orca worker，按你的本地权限）使用 `adapters/prompts/worker.md`；
   - 人工负责人按 `adapters/prompts/human-reviewer.md` 审阅并提交 `tmp/human-review.json`。
6. 交接时只传 `sat resume --json`、`sat next --json`、当前步骤 `sat context --json` 与 `sat verify --json` 结果；不要依赖聊天历史或绝对路径缓存。

## 适配示例：单会话执行（发送给 Orca 智能体）

```text
工作区：D:\work\my-project（其中可访问 SAT 的 bin\sat.cmd 与 skills\seekey-agent-toolkit\SKILL.md）。
你是 SAT 执行者。先读取 skills/seekey-agent-toolkit/SKILL.md，只按需加载当前流程的 references/<flow>.md。
运行 `sat resume --json`（使用 bin\sat.cmd，失败再尝试 java -jar 指向已构建 fat JAR）。
然后运行 `sat next --json`；若 state=ready，再运行 `sat context --json --max-chars 2500`，只完成返回的当前步骤。
真实运行命令并保存证据到工作区内 tmp/，写 tmp/result.json 后运行 `sat step submit --file tmp/result.json --json`。
若 state=awaiting_human 或退出码 3：停止，说明等待谁对哪些 acceptanceId 做决定；不得代签。
每步结束回报 step submit 的完整 JSON；最后运行 `sat verify --json`。
不修改 Orca 全局配置，不访问工作区外文件，不执行 context 之外的破坏性命令。
```

## 适配示例：Orca 多会话交接

```text
协调者：运行 `sat resume --json` 与 `sat next --json`，把以下内容交给执行者会话：
任务 ID、当前 stepId、`sat context --json` 的完整 data.context、结果提交命令。
执行者：只按 context 执行当前步骤，提交 tmp/result.json，并把 `step submit --json` 全文回报。
协调者：用 `sat acceptance check --json` 核对；需要人工时把 pendingHuman 与证据路径交给人工负责人；
收到 human-review 提交结果后再运行 `sat verify --json`。
```

## 本地实测范围

当前开发会话本身位于 Orca，但**未**另外启动 Orca worker 或使用小模型执行上述提示词；因此 Orca 提示词/交接流程标记为“未实测（宿主端）”。SAT CLI 本体已在 Orca 终端中运行测试脚本验证。若需验收，请在 Orca 中新建一个工作区会话，粘贴上面的单会话示例并运行 `tests/e2e.sh` 对照结果。
