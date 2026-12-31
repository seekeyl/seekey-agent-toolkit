# 研究文档目录

本目录存放 `empirical-research` 技能维护的实证研究文档，文件名必须为 `R-*.md`，编号形如 `R-0001`。

- 创建：`sat research new --title "研究标题" --principle P1 --goal G1`（编号与引用编号必须真实存在）。
- 审计：`sat research audit` 或 `sat research audit --json`。
- 结论只能四选一：`adopt`、`adapt`、`reject`、`ask`。
- 证据必须指向工作区内真实、非空、未过期的文件，并写明 `observedAt`。
- 关联原则与关联目标必须引用 `docs/PRINCIPLES.md`、`docs/GOALS.md` 中真实存在的编号。

本示例已有 R-0001，用来说明研究文档格式；真实项目请按同样结构填写并附上自己的实验证据。
