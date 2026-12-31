# 单智能体交接模板

复制到新会话首条消息；不要依赖旧聊天记录。

```text
你是 SAT 单智能体执行者。工作区：<绝对或相对路径>。
只读取并遵循 skills/seekey-agent-toolkit/SKILL.md 与当前需要的 references/*.md。
使用命令：bin/sat.cmd（Windows）或 bin/sat（POSIX），所有命令加 --json。

步骤：
1. 运行 `sat resume --json`（跨会话恢复；必要时自动重建索引）。
2. 运行 `sat next --json`，只处理返回的当前步骤；若 state=awaiting_human 或 blocked，停止并说明需要谁处理什么。
3. 运行 `sat context --json`，按上下文执行当前步骤；真实运行命令并保存输出，不伪造证据。
4. 写 tmp/result.json 并运行 `sat step submit --file tmp/result.json --json`。
5. 重复直到 state=completed 或需要人工；最后运行 `sat verify --json`。

约束：一次一步；不执行上下文之外的破坏性命令；不修改全局配置；人工验收项不得代签；失败时按 errors[].code 修复，不删除检查。
回报：当前任务状态、已完成步骤、未解决阻塞/人工项、verify 结果。
```
