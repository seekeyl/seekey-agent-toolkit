---
name: design-principles
description: 维护 docs/PRINCIPLES.md 中带取舍依据的长期设计原则（P1、P2……）。当需要新增、修改、废弃或检查设计原则时使用；可独立于其他 SAT 技能使用。
---

# Design Principles（SAT 核心技能）

## 目的

把“我们长期坚持什么、为什么、付出了什么代价、在哪里不适用”写成可检查的 `docs/PRINCIPLES.md`。原则必须能指导真实取舍，不是口号。

## 何时使用

- 新项目需要建立设计底线；
- 出现反复争论的取舍，需要沉淀为长期原则；
- 研究（`empirical-research`）或目标（`project-goals`）需要引用原则；
- 修改 `docs/PRINCIPLES.md` 前后需要校验。

## 输入与输出

- 输入：现有 `docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/ARCHITECTURE.md`、相关 `docs/research/*.md`、真实取舍案例。
- 输出：更新后的 `docs/PRINCIPLES.md`，并通过 `sat principles check`（或 `sat principles check --json`）。

## 工作流

1. 读取 `docs/PRINCIPLES.md` 与 `docs/GOALS.md`，确认现有 P/G 编号，禁止引用不存在的编号。
2. 判断是否真的需要一条长期原则：只对反复出现、影响结构的取舍立原则；一次性决定写入 ADR 即可。
3. 按模板追加或修改条目：`## P<编号> <标题>`，并写全六个字段：原则、取舍依据、代价、适用边界、状态、可选关联目标。
4. “取舍依据”说明长期收益与约束；“代价”必须写清牺牲了什么（复杂度、速度、自由度、成本等）。写不出代价通常说明还没有真正做取舍。
5. 废弃原则不要删除编号：把状态改为 `deprecated`，保留历史，并说明替代原则。
6. 校验：`sat principles check`；若在完整工作区，再运行 `sat project check` 检查跨文档引用与占位符。
7. 只在必要时更新关联目标；不得编造不存在的 G 编号。

## 格式规范（由校验器强制执行）

```markdown
# 设计原则

## P1 证据先于完成

- 原则: 没有可复验证据，不得把步骤或任务标记为完成。
- 取舍依据: 小模型容易把“看起来做完”当成“已经完成”；显式证据能阻止误判并支持交接。
- 代价: 需要保存输出、计算哈希并等待人工验收，交付速度会变慢。
- 适用边界: 适用于所有会改变代码、文档或配置的任务；纯阅读问答不强制。
- 状态: active
- 关联目标: G1
```

字段别名：原则/principle，取舍依据/rationale，代价/tradeoff，适用边界/scope，状态/status，关联目标/goals。建议统一使用中文主字段名。

状态允许：`active`（生效）、`draft`（草案）、`deprecated`（废弃），也接受中文别名。未知字段、重复字段、缺失必填字段、空内容、`{{...}}` 等占位符、无效 G 引用都会被校验器拒绝。

## 判断原则质量的问题

- 它是否能直接裁决两个具体方案的取舍？
- 依据是否指向真实风险或真实目标，而不是“最佳实践”四个字？
- 代价是否诚实、具体？如果任何情况下都无代价，重新审视。
- 适用边界是否明确？没有边界的原则会变成口号。
- 是否可被研究证据挑战或更新？若研究结论为 `adapt`/`reject`，是否更新原则？

## 常见错误

- 只写标题和口号，没有“取舍依据”或“代价”；
- 把一次性的技术选择写成原则（应写 ADR）；
- 引用未来才存在的 G 编号，或拼写 `P1`/`G1` 时写错；
- 废弃时直接删除条目，破坏历史引用；
- 保留 `{{...}}` 模板占位符却宣称已完成。

## 模板、清单与实例

- 模板：`templates/PRINCIPLES.template.md`
- 清单：`checklists/CHECKLIST.md`
- 正例：`examples/valid-PRINCIPLES.md`
- 反例：`examples/invalid-PRINCIPLES.md`

## 命令

```sh
sat principles check          # 中文可读输出，退出码 0 通过 / 1 失败
sat principles check --json   # 统一 JSON 信封，适合小模型和自动化
```

## 完成标准

`sat principles check --json` 退出码为 0，无错误；若与目标/研究/架构联动，则 `sat project check` 也通过。检查不通过时按错误码修复，不降低规则或删除校验来“通过”。
