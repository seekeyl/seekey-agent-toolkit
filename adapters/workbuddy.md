# WorkBuddy 接入说明（不改全局配置）

> 本地环境未检测到 WorkBuddy，本节为**未实测**接入示例；请以你本地 WorkBuddy 版本的“工作区/项目提示、附件、技能或任务”实际入口为准，不要修改全局设置。

## 接入方式

1. 打开你的项目工作区（或把 SAT 仓库放在工作区内）；确认智能体可访问 `bin/sat.cmd`（Windows）或 `bin/sat`、`skills/seekey-agent-toolkit/SKILL.md`。
2. 在**当前工作区/当前会话**中添加上下文或首条提示：使用 `adapters/prompts/single-agent.md`。若 WorkBuddy 支持项目级规则/技能，只添加本项目，不写入账号级/全局配置。
3. 小模型（如 Qwen4-35B-A3B 级别）建议：
   - 每次只粘贴 `sat context --json --max-chars 2000` 的 `data.context`；
   - 只要求它输出 `tmp/result.json`，不要让它自己规划多步；
   - 每步后由宿主/编排者运行 `sat step submit` 并回传 JSON。
4. 多智能体：协调者与执行者分别使用 `coordinator.md`、`worker.md`；人工验收由人工负责人填写 `human-review.json`，不要交给执行模型代签。
5. 任务交付前运行 `sat verify --json`；结果与 `sat resume --json` 一起作为交接物。

## 适配示例（WorkBuddy 会话首条提示）

```text
你的角色是 SAT 单步执行者。工作区：<你的项目路径>。
先读 skills/seekey-agent-toolkit/SKILL.md（只按需读一个 references/<flow>.md）。
运行 `sat resume --json` 与 `sat next --json`。
如果 state=ready：运行 `sat context --json --max-chars 2000`，严格按其中“当前步骤”与“硬性约束”执行。
把证据保存到工作区内 tmp/，按 context 的结果模板写 tmp/result.json，运行 `sat step submit --file tmp/result.json --json`。
不要提前做后续步骤，不要伪造 evidence，不要替人工填写 humanDecisions，不要修改全局配置。
把 step submit 输出原样贴回给我；如果等待人工/阻塞，请停下并列出待办。
```

## 验证建议（待有 WorkBuddy 环境时）

1. 在项目级（非全局）加载提示与技能；
2. 确认 `sat init` 与 `tests/e2e.sh` 可在其终端执行；
3. 用 L2 任务完成全流程，再用 L4 任务验证人工等待与批准；
4. 将宿主端结果记录到 `adapters/README.md`；当前状态为“未实测”。
