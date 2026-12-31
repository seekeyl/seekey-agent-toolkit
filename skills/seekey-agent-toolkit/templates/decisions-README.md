# 决策记录（ADR）目录

本目录存放长期架构与流程取舍决策，文件名以 `ADR-` 开头，例如 `ADR-0001-静态证据校验优先.md`。模板见 `skills/seekey-agent-toolkit/templates/ADR.template.md`。

## 最低结构

- 一级标题：`# ADR-0001 决策标题`
- 元数据：`状态`（proposed / accepted / superseded / rejected）、`日期`（YYYY-MM-DD）、`关联原则`（至少一个真实 P 编号）、`关联目标`（至少一个真实 G 编号）
- 必需章节：`## 背景`、`## 决策`、`## 后果`
- 不允许 `{{...}}` 占位符；引用的 P/G/R/ADR 编号必须真实存在

## 工作流

1. 用 `skills/empirical-research` 得到研究结论后，再为长期取舍写 ADR。
2. 更新 `docs/ARCHITECTURE.md` 的“决策记录”章节，指向本目录中的 ADR 编号。
3. 运行 `sat project check` 验证结构、引用、占位符与目录一致性。

本目录下的 `README.md` 不参与 ADR 解析；请勿把未完成草稿写成 `ADR-*.md` 后长期保留，未接受的决策使用 `状态: proposed` 并明确阻塞项。
