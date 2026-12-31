# 示例与正反例

| 路径 | 类型 | 说明 |
| --- | --- | --- |
| `examples/demo-workspace/` | 正例工作区 | 完整的 SAT 项目文档：P1/P2 原则、G1/G2 目标、R-0001 研究（含真实证据文件）、ADR-0001、ARCHITECTURE、配置、示例脚本 `scripts/check.sh` 与一个包名合法的 Java 示例类；`sat project check`、`research audit`、`verify`（无任务时）均通过 |
| `examples/broken-workspace/` | 反例工作区 | 故意包含占位符、过期基线、缺护栏、编造待测日期、非法研究结论、缺失证据、缺失架构章节、非法 ADR 状态/缺章节；`sat project check` 退出码 1 |
| `examples/run-example.sh` | 可跑通示例 | 复制正例工作区到 `tmp/example-run/`，使用真实启动器完成 L2 任务的创建、next/context、缺失证据负例、三份 step result 提交、acceptance check、verify、复制到中文+空格路径并 resume/verify |
| `examples/demo-workspace/scripts/check.sh` | 最小脚本 | `check.sh <file>`：非空且不含禁用占位词时退出 0，否则退出 1；用于演示真实命令输出如何成为证据 |

## 运行

先构建交付物（见 `packaging/README.md`）：

```sh
bash packaging/build-dist.sh
bash examples/run-example.sh
```

正例工作区也可直接用启动器检查：

```sh
bin/sat -C examples/demo-workspace project check --json
bin/sat -C examples/broken-workspace project check --json   # 预期退出码 1
```

## 关于日期

示例中的实测日期（`2026-12-31`）与目标日期（`2028-12-31`）仅用于演示格式；示例配置的 `baselineMaxAgeDays` / `evidenceMaxAgeDays` 为 3650 天以保持离线样例可复现。真实项目请使用默认的 90/14 或按项目规则调整，并在基线过期前重新实测、更新证据。示例证据 `examples/demo-workspace/.sat/evidence/research/R-0001/experiment.log` 是对 `scripts/check.sh` 正反例的真实运行输出。
