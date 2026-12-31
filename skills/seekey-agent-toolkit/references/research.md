# 流程 research：以最低成本实验检验假设

## 目标

用真实、最小、可证伪的实验降低不确定性，并将结果固化为可审计研究文档与必要的 ADR。

## 按需加载

- `../empirical-research/SKILL.md`（必须）
- 涉及原则取舍时加载 `../design-principles/SKILL.md`；目标调整时加载 `../project-goals/SKILL.md`
- 统一上下文（步骤/模板）以 `sat context --json` 为准

## 步骤

1. 明确待验证的假设与最坏情况：如果假设错误，会浪费什么？
2. 查找可复用的真实编号：`sat project check --json` 的文档错误会提示不存在引用；也可直接读 `docs/PRINCIPLES.md` 与 `docs/GOALS.md`。
3. 创建草稿：

```sh
sat research new --title "研究标题" --principle P1 --goal G1 --json
```

4. 编辑生成的 `docs/research/R-XXXX-*.md`：
   - 写清 `假设`、`可证伪预测`、`最低成本实验`、`指标`；
   - 执行实验（命令、读取文件或最小复现），把真实输出/数据保存到 `.sat/evidence/research/<R 编号>/...` 或其他稳定相对路径；
   - 在 `证据` 中填写 `id`、`path`、`observedAt`、`summary`（可选 `expiresAt`、`sha256`）；
   - 从 `adopt` / `adapt` / `reject` / `ask` 中选唯一结论，并在 `结论说明` 解释；
   - 删除全部 `{{...}}` 占位符。
5. 审计：`sat research audit --json`。有错误按错误码修复；`EVIDENCE_EXPIRED` 需重新实验，`REF_UNKNOWN` 需修正编号，`RESEARCH_CONCLUSION` 需四选一。
6. 若研究结论影响长期结构、接口、数据或流程，按 `templates/ADR.template.md` 在 `docs/decisions/` 写 ADR，并更新 `docs/ARCHITECTURE.md` 的“决策记录”章节。运行 `sat project check --json`。
7. 如果当前任务步骤包含研究/决策，回到 `sat next` → `sat context`，按该步骤要求提交证据。

## 结论处理

- `adopt`：按假设实施，并在计划/ADR 中引用该 R 编号。
- `adapt`：写明调整后的范围与条件，再进入实施。
- `reject`：不要实施该方案；记录备选方向，必要时更新任务/目标。
- `ask`：明确写清需要谁回答什么问题；转人工决策，不把 `ask` 当作批准。

## 禁止

- 不伪造实验输出、不引用不存在的证据文件、不编造 P/G 编号；
- 不为了得到 `adopt` 而修改预测或隐藏失败结果；
- 不把结论写成四选一之外的值（如 `maybe`、`pending`）。
