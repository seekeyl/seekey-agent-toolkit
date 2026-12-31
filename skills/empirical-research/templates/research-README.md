# 研究文档目录

本目录存放 `empirical-research` 技能维护的实证研究文档，文件名必须为 `R-*.md`，编号形如 `R-0001`。

- 创建：`sat research new --title "研究标题" --principle P1 --goal G1`（编号与引用编号必须真实存在）。
- 审计：`sat research audit` 或 `sat research audit --json`。
- 结构：一级标题含 R 编号；元数据含创建日期与结论；正文包含“关联原则、关联目标、假设、可证伪预测、最低成本实验、指标、证据、结论说明”章节。
- 结论只能四选一：`adopt`、`adapt`、`reject`、`ask`。
- 证据必须指向工作区内真实、非空、未过期的文件，并写明 `observedAt`；可选 `expiresAt`、`sha256`。
- 关联原则与关联目标必须引用 `docs/PRINCIPLES.md`、`docs/GOALS.md` 中真实存在的编号。
- 草稿中的 `{{...}}` 占位符必须全部替换；审计通过前不得把结论当作已采纳决策。

审计不通过时按错误码修复；涉及人工取舍或结论为 `ask` 时，明确交给人工负责人决定，不自行假设。
