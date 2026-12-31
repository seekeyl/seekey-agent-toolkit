# 小模型完整流程示例（L2）

> 真实可运行脚本见仓库 `examples/run-example.sh` 与 `tests/e2e.sh`。以下展示执行者与工具的交互顺序。

## 1. 初始化与规划

```sh
sat init --json
# 填写 docs/PRINCIPLES.md、docs/GOALS.md、docs/ARCHITECTURE.md 后：
sat project check --json
sat task create --title "补充离线检查说明" --level L2 --goal G1 --json
```

## 2. 当前步骤

```sh
sat next --json
```

`data.state` 为 `ready`，`data.step.id` 为 `S1`。执行者只做 `S1 定位与影响分析`，不要提前改代码。

```sh
sat context --json --max-chars 2000
```

把 `data.context` 原文作为提示交给小模型；它包含当前步骤动作、验收项、硬约束和结果 JSON 模板。

## 3. 提交当前步骤

把分析记录保存到 `tmp/analysis.md`，然后写 `tmp/result.json`：

```json
{
  "taskId": "T-0001",
  "stepId": "S1",
  "status": "done",
  "summary": "已定位离线检查入口与文档位置。",
  "evidence": [
    {"id": "E1", "type": "file", "path": "tmp/analysis.md", "summary": "现状、影响范围与实施方案"}
  ],
  "acceptance": [
    {"acceptanceId": "S1-A1", "status": "pass", "evidenceIds": ["E1"], "note": "已记录现状、影响与步骤"},
    {"acceptanceId": "S1-A2", "status": "pass", "evidenceIds": ["E1"], "note": "方案对齐 G1"}
  ]
}
```

```sh
sat step submit --file tmp/result.json --json
sat next --json
```

## 4. 失败/缺失证据的处理

若 `result.json` 的 `evidence` 为空，或引用的文件不存在，或证据被标为 `exitCode: 1`，`step submit` 以退出码 1 拒绝，步骤保持 `pending`，不会推进。正确做法是重新取得真实证据并重新提交，而不是修改任务状态。

## 5. L4/L5 人工验收

默认 L4 起最后一步包含 `mode=human` 验收项。自动项与证据通过后，`step submit` 返回退出码 3 与 `data.pendingHuman`；此时任务未完成。人工负责人填写：

```json
{
  "taskId": "T-0001",
  "stepId": "S7",
  "status": "done",
  "summary": "人工验收通过",
  "humanDecisions": [
    {"acceptanceId": "AC-2", "decision": "approve", "reviewer": "验收人A", "note": "已核对证据与护栏"}
  ]
}
```

```sh
sat step submit --file tmp/human-review.json --json
sat verify --task T-0001 --json
```
