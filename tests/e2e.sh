#!/usr/bin/env bash
# Seekey Agent Toolkit 端到端验收脚本（真实启动器/真实进程，全部在 tmp/ 隔离目录）。
# 前置：已运行 packaging/build-dist.sh（生成 dist/ 下 fat JAR、便携 ZIP；如有 Windows jlink 运行时则会测试）。
# 依赖（仅测试脚本）：bash、jq、unzip/cp 等常见命令；工具运行本身只需要 Java。
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
VERSION="1.0.0"
NAME="seekey-agent-toolkit-$VERSION"
DIST_JAR="$ROOT/dist/$NAME.jar"
DIST_ZIP="$ROOT/dist/$NAME.zip"
WIN_ZIP="$ROOT/dist/$NAME-windows-x64.zip"
WORK="$ROOT/tmp/e2e 工作 区"
RUN_DIR="$WORK/results"
LOG="$ROOT/tmp/e2e-summary.log"

if [ ! -f "$DIST_JAR" ] || [ ! -f "$DIST_ZIP" ]; then
  echo "E2E 需要先构建交付物：bash packaging/build-dist.sh" >&2
  exit 1
fi
if ! command -v jq >/dev/null 2>&1; then
  echo "E2E 需要 jq 解析 JSON 断言（仅测试脚本依赖）；请安装 jq 后重试。" >&2
  exit 1
fi

rm -rf "$WORK"
mkdir -p "$RUN_DIR"
: > "$LOG"

say() { echo "$@" | tee -a "$LOG"; }
fail() { say "E2E FAIL: $*"; exit 1; }
assert_jq() {
  local file="$1" expr="$2" msg="$3"
  if ! jq -e "$expr" "$file" >/dev/null 2>&1; then
    fail "$msg :: jq=$expr :: $(head -c 1200 "$file")"
  fi
}
SAT="${SAT_BIN:-$ROOT/bin/sat}"
sat_cap() {
  local exp="$1" out="$2"
  shift 2
  set +e
  "$SAT" "$@" > "$out" 2> "$out.err"
  local rc=$?
  set -e
  if [ "$rc" -ne "$exp" ]; then
    fail "期望退出码 $exp，实际 $rc：$SAT $* :: stdout=$(head -c 900 "$out") stderr=$(head -c 500 "$out.err")"
  fi
  say "OK exit=$exp :: $*"
}
mk_result_head() {
  # 仅用于可读性说明：结果 JSON 在各段落内联生成
  :
}

say "=== 1. 正例工作区与项目检查（bash 启动器 bin/sat，真实 Java 进程） ==="
WS="$WORK/示例 项目 初始"
cp -R "$ROOT/examples/demo-workspace" "$WS"
mkdir -p "$WS/tmp"
sat_cap 0 "$RUN_DIR/01-project.json" -C "$WS" project check --json
assert_jq "$RUN_DIR/01-project.json" '.ok == true and (.errors|length) == 0' "demo project check 应通过"
sat_cap 0 "$RUN_DIR/01-principles.json" -C "$WS" principles check --json
sat_cap 0 "$RUN_DIR/01-goals.json" -C "$WS" goals check --json
assert_jq "$RUN_DIR/01-goals.json" '.ok == true and (.warnings|map(.code)|index("BASELINE_PENDING")) != null' "基线待测应作为提示"
sat_cap 0 "$RUN_DIR/01-research.json" -C "$WS" research audit --json
sat_cap 0 "$RUN_DIR/01-verify-empty.json" -C "$WS" verify --json
assert_jq "$RUN_DIR/01-verify-empty.json" '.data.selectedTaskIds|length == 0' "无任务时 verify 仅检查文档"

say "=== 2. 反例工作区：多类问题应退出码 1 ==="
sat_cap 1 "$RUN_DIR/02-broken.json" -C "$ROOT/examples/broken-workspace" project check --json
for code in PLACEHOLDER BASELINE_EXPIRED GOAL_GUARDRAIL_MISSING BASELINE_DATE_INVALID RESEARCH_CONCLUSION EVIDENCE_MISSING ARCH_SECTION_MISSING ADR_STATUS ADR_SECTION_MISSING; do
  if ! jq -e --arg c "$code" '[.errors[].code] | index($c) != null' "$RUN_DIR/02-broken.json" >/dev/null; then
    fail "反例 project check 应包含错误码 $code :: $(head -c 1600 "$RUN_DIR/02-broken.json")"
  fi
done
say "OK 反例错误码覆盖：PLACEHOLDER/BASELINE_EXPIRED/GOAL_GUARDRAIL_MISSING/RESEARCH_CONCLUSION/EVIDENCE_MISSING/ARCH_SECTION_MISSING/ADR_*"

say "=== 3. L2 全流程：next 单步、context 预算、证据门禁、step submit、verify ==="
sat_cap 0 "$RUN_DIR/03-create.json" -C "$WS" task create --title "端到端 离线说明" --level L2 --goal G1 --accept "说明覆盖离线步骤" --json
TASK=$(jq -r '.data.id' "$RUN_DIR/03-create.json")
[ "$TASK" = "T-0001" ] || fail "任务编号应为 T-0001，实际 $TASK"
assert_jq "$RUN_DIR/03-create.json" '.data.plan.steps|length == 3' "L2 应有 3 步"
sat_cap 0 "$RUN_DIR/03-next-s1.json" -C "$WS" next --json
assert_jq "$RUN_DIR/03-next-s1.json" '.data.state == "ready" and .data.step.id == "S1"' "next 应返回 S1"
assert_jq "$RUN_DIR/03-next-s1.json" '(.data.step.acceptance|map(.id)|sort) == ["S1-A1","S1-A2"]' "next 只含当前步骤验收项"
sat_cap 0 "$RUN_DIR/03-context-2000.json" -C "$WS" context --json --max-chars 2000
assert_jq "$RUN_DIR/03-context-2000.json" '.data.charCount <= 2000 and (.data.context|contains("S1-A1")) and (.data.context|contains("result.json"))' "context 预算 2000 且含当前契约"
assert_jq "$RUN_DIR/03-context-2000.json" '(.data.context|contains("S2-A1"))|not' "context 不应泄露未来步骤"
say "OK context charCount=$(jq -r '.data.charCount' "$RUN_DIR/03-context-2000.json") <= 2000"

# 负例：缺少证据
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"没有证据的提交","evidence":[],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"x"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"x"}]}
EOF
sat_cap 1 "$RUN_DIR/03-missing.json" -C "$WS" step submit --file tmp/result.json --json
assert_jq "$RUN_DIR/03-missing.json" '[.errors[].code] | index("EVIDENCE_MISSING") != null' "缺少证据应报 EVIDENCE_MISSING"
sat_cap 0 "$RUN_DIR/03-next-still-s1.json" -C "$WS" next --json
assert_jq "$RUN_DIR/03-next-still-s1.json" '.data.state == "ready" and .data.step.id == "S1"' "缺少证据后步骤不推进"

# 负例：证据路径越界
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"越界路径","evidence":[{"id":"E1","type":"file","path":"../outside.log","summary":"越界文件"}],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"x"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"x"}]}
EOF
sat_cap 1 "$RUN_DIR/03-traversal.json" -C "$WS" step submit --file tmp/result.json --json
assert_jq "$RUN_DIR/03-traversal.json" '[.errors[].code] | index("EVIDENCE_PATH_UNSAFE") != null' "越界路径应报 EVIDENCE_PATH_UNSAFE"
[ ! -e "$WORK/outside.log" ] || fail "越界路径不应被写入"

# 负例：失败命令证据不能用于 done
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"失败证据","evidence":[{"id":"E1","type":"command","command":"false","exitCode":1,"summary":"模拟失败","output":"FAIL"}],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"x"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"x"}]}
EOF
sat_cap 1 "$RUN_DIR/03-failed-evidence.json" -C "$WS" step submit --file tmp/result.json --json
assert_jq "$RUN_DIR/03-failed-evidence.json" '[.errors[].code] | index("EVIDENCE_FAILED") != null' "失败证据应报 EVIDENCE_FAILED"

# S1 合法提交：file 证据复制进 .sat/evidence
cat > "$WS/tmp/analysis.md" <<'EOF'
# 影响分析
现状：示例脚本位于 scripts/check.sh。影响范围：仅新增说明与证据。风险：越界与过期，通过相对路径与真实输出规避。
EOF
cat > "$WS/tmp/result.json" <<'EOF'
{
  "taskId": "T-0001",
  "stepId": "S1",
  "status": "done",
  "summary": "完成定位与影响分析，方案对齐 G1。",
  "evidence": [{"id": "E1", "type": "file", "path": "tmp/analysis.md", "summary": "现状、影响范围、实施步骤与风险"}],
  "acceptance": [
    {"acceptanceId": "S1-A1", "status": "pass", "evidenceIds": ["E1"], "note": "分析要素完整"},
    {"acceptanceId": "S1-A2", "status": "pass", "evidenceIds": ["E1"], "note": "方案对齐目标与原则"}
  ]
}
EOF
sat_cap 0 "$RUN_DIR/03-submit-s1.json" -C "$WS" step submit --file tmp/result.json --json
assert_jq "$RUN_DIR/03-submit-s1.json" '.data.stepStatus == "completed" and .data.progress.completed == 1' "S1 应完成"
[ -f "$WS/.sat/evidence/$TASK/S1/E1-analysis.md" ] || fail "file 证据应复制进 .sat/evidence"
sat_cap 0 "$RUN_DIR/03-next-s2.json" -C "$WS" next --json
assert_jq "$RUN_DIR/03-next-s2.json" '.data.step.id == "S2"' "下一步应为 S2"

# S2：实际运行示例脚本并保存日志作为 command 证据
printf 'clean sample\n' > "$WS/tmp/clean.txt"
set +e
sh "$WS/scripts/check.sh" "$WS/tmp/clean.txt" > "$WS/tmp/check.log" 2>&1
real_rc=$?
set -e
echo "exit=$real_rc" >> "$WS/tmp/check.log"
[ "$real_rc" -eq 0 ] || fail "示例脚本正例应返回 0"
cat > "$WS/tmp/result.json" <<'EOF'
{
  "taskId": "T-0001",
  "stepId": "S2",
  "status": "done",
  "summary": "执行示例脚本正例检查并保存日志。",
  "evidence": [{"id": "E1", "type": "command", "command": "sh scripts/check.sh tmp/clean.txt", "exitCode": 0, "summary": "正例检查通过", "path": "tmp/check.log"}],
  "acceptance": [
    {"acceptanceId": "S2-A1", "status": "pass", "evidenceIds": ["E1"], "note": "范围受控"},
    {"acceptanceId": "S2-A2", "status": "pass", "evidenceIds": ["E1"], "note": "退出码 0 且日志已保存"}
  ]
}
EOF
sat_cap 0 "$RUN_DIR/03-submit-s2.json" -C "$WS" step submit --file tmp/result.json --json
[ -f "$WS/.sat/evidence/$TASK/S2/E1-check.log" ] || fail "command 日志应复制为持久证据"
grep -q "PASS" "$WS/.sat/evidence/$TASK/S2/E1-check.log" || fail "持久证据应包含真实输出"
sat_cap 0 "$RUN_DIR/03-next-s3.json" -C "$WS" next --json
assert_jq "$RUN_DIR/03-next-s3.json" '.data.step.id == "S3"' "下一步应为 S3"

cat > "$WS/tmp/final.md" <<'EOF'
# 验收摘要
已完成离线说明 L2 任务；正例脚本真实运行通过，证据已保存。
EOF
cat > "$WS/tmp/result.json" <<'EOF'
{
  "taskId": "T-0001",
  "stepId": "S3",
  "status": "done",
  "summary": "逐项核对验收项，无遗留风险。",
  "evidence": [{"id": "E1", "type": "note", "summary": "最终验收摘要", "content": "AC-1/AC-2 均已核对，离线说明覆盖运行步骤。"}],
  "acceptance": [
    {"acceptanceId": "AC-1", "status": "pass", "evidenceIds": ["E1"], "note": "交付物符合任务描述"},
    {"acceptanceId": "AC-2", "status": "pass", "evidenceIds": ["E1"], "note": "说明覆盖离线运行步骤"}
  ]
}
EOF
sat_cap 0 "$RUN_DIR/03-submit-s3.json" -C "$WS" step submit --file tmp/result.json --json
assert_jq "$RUN_DIR/03-submit-s3.json" '.data.state == "task_completed" and .data.taskStatus == "completed"' "任务应完成"
sat_cap 0 "$RUN_DIR/03-next-completed.json" -C "$WS" next --json
assert_jq "$RUN_DIR/03-next-completed.json" '.data.state == "completed"' "next 应报告 completed"
sat_cap 0 "$RUN_DIR/03-acceptance.json" -C "$WS" acceptance check --json
sat_cap 0 "$RUN_DIR/03-verify.json" -C "$WS" verify --json
assert_jq "$RUN_DIR/03-verify.json" '.ok == true and .data.tasks[0].overallStatus == "passed"' "verify 应通过"

say "=== 4. 复制到中文+空格新路径后跨会话恢复，并验证证据缺失不得误判完成 ==="
WS2="$WORK/复制 前 路径/项目 甲"
mkdir -p "$(dirname "$WS2")"
cp -R "$ROOT/examples/demo-workspace" "$WS2"
mkdir -p "$WS2/tmp"
sat_cap 0 "$RUN_DIR/04-create.json" -C "$WS2" task create --title "跨路径恢复测试" --level L2 --goal G1 --accept "复制后可恢复并完成" --json
TASK2=$(jq -r '.data.id' "$RUN_DIR/04-create.json")
cat > "$WS2/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"完成 S1 分析","evidence":[{"id":"E1","type":"note","summary":"分析记录","content":"跨路径恢复前的 S1 真实记录"}],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"分析完整"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"对齐目标"}]}
EOF
sat_cap 0 "$RUN_DIR/04-submit-s1.json" -C "$WS2" step submit --file tmp/result.json --json
sat_cap 0 "$RUN_DIR/04-next-s2.json" -C "$WS2" next --json
assert_jq "$RUN_DIR/04-next-s2.json" '.data.step.id == "S2"' "复制前当前步骤应为 S2"

mkdir -p "$WORK/复制 后 路径"
WS3="$WORK/复制 后 路径/中文 空格 项目"
cp -R "$WS2" "$WS3"
mkdir -p "$WS3/tmp"
sat_cap 0 "$RUN_DIR/04-resume.json" -C "$WS3" resume --json
assert_jq "$RUN_DIR/04-resume.json" '.data.state == "ready" and .data.currentStepId == "S2" and .data.activeTaskId == "T-0001"' "复制后 resume 应恢复 S2"
assert_jq "$RUN_DIR/04-resume.json" '.data.indexRepaired == false' "正常复制不应需要修复索引"
sat_cap 0 "$RUN_DIR/04-context.json" -C "$WS3" context --json
assert_jq "$RUN_DIR/04-context.json" '.data.stepId == "S2"' "复制后 context 应指向 S2"
printf 'clean\n' > "$WS3/tmp/clean3.txt"
{ echo '$ sh scripts/check.sh tmp/clean3.txt'; sh "$WS3/scripts/check.sh" "$WS3/tmp/clean3.txt" 2>&1; echo "exit=$?"; } > "$WS3/tmp/check3.log"
cat > "$WS3/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S2","status":"done","summary":"在新路径完成 S2 验证","evidence":[{"id":"E1","type":"command","command":"sh scripts/check.sh tmp/clean3.txt","exitCode":0,"summary":"正例检查通过","path":"tmp/check3.log"}],"acceptance":[{"acceptanceId":"S2-A1","status":"pass","evidenceIds":["E1"],"note":"范围受控"},{"acceptanceId":"S2-A2","status":"pass","evidenceIds":["E1"],"note":"退出码 0"}]}
EOF
sat_cap 0 "$RUN_DIR/04-submit-s2.json" -C "$WS3" step submit --file tmp/result.json --json
cat > "$WS3/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S3","status":"done","summary":"跨路径任务验收完成","evidence":[{"id":"E1","type":"note","summary":"最终验收摘要","content":"复制到中文空格路径后恢复并完成，全部验收项通过。"}],"acceptance":[{"acceptanceId":"AC-1","status":"pass","evidenceIds":["E1"],"note":"交付物符合描述"},{"acceptanceId":"AC-2","status":"pass","evidenceIds":["E1"],"note":"复制后可恢复并完成"}]}
EOF
sat_cap 0 "$RUN_DIR/04-submit-s3.json" -C "$WS3" step submit --file tmp/result.json --json
sat_cap 0 "$RUN_DIR/04-verify.json" -C "$WS3" verify --json
sat_cap 0 "$RUN_DIR/04-resume-completed.json" -C "$WS3" resume --json
assert_jq "$RUN_DIR/04-resume-completed.json" '.data.state == "completed"' "新路径最终应为 completed"
# 负例：删除已完成步骤的证据，不允许再误判完成
rm -f "$WS3/.sat/evidence/$TASK2/S2/E1-check3.log"
sat_cap 1 "$RUN_DIR/04-acceptance-deleted.json" -C "$WS3" acceptance check --json
assert_jq "$RUN_DIR/04-acceptance-deleted.json" '[.errors[].code] | index("EVIDENCE_MISSING") != null' "删除证据应报 EVIDENCE_MISSING"
assert_jq "$RUN_DIR/04-acceptance-deleted.json" '.data.tasks[0].overallStatus == "failed" and .data.tasks[0].reportedStatus == "completed"' "已完成后证据失效应重新 failed"
sat_cap 1 "$RUN_DIR/04-verify-deleted.json" -C "$WS3" verify --json
assert_jq "$RUN_DIR/04-verify-deleted.json" '[.errors[].code] | index("TASK_FALSE_COMPLETION") != null' "verify 应报 TASK_FALSE_COMPLETION"
sat_cap 1 "$RUN_DIR/04-next-invalid.json" -C "$WS3" next --json
assert_jq "$RUN_DIR/04-next-invalid.json" '.data.state == "invalid"' "证据失效后 next 应报告 invalid"

say "=== 5. L4 人工验收：未显式批准不得完成；拒绝退回；批准后完成 ==="
WS4="$WORK/L4 人工验收 项目"
cp -R "$ROOT/examples/demo-workspace" "$WS4"
mkdir -p "$WS4/tmp"
sat_cap 0 "$RUN_DIR/05-create-l4.json" -C "$WS4" task create --title "L4 人工验收端到端" --level L4 --goal G1 --json
TASK4=$(jq -r '.data.id' "$RUN_DIR/05-create-l4.json")
assert_jq "$RUN_DIR/05-create-l4.json" '(.data.plan.steps|length) == 7' "L4 应有 7 步"
for i in 1 2 3 4 5 6; do
  sat_cap 0 "$RUN_DIR/05-next-$i.json" -C "$WS4" next --json
  STEP=$(jq -r '.data.step.id' "$RUN_DIR/05-next-$i.json")
  [ "$STEP" = "S$i" ] || fail "L4 第 $i 步应为 S$i，实际 $STEP"
  ACC=$(jq '[.data.step.acceptance[] | {acceptanceId: .id, status: "pass", evidenceIds: ["E1"], note: "E2E 真实步骤记录"}]' "$RUN_DIR/05-next-$i.json")
  jq -n --arg task "$TASK4" --arg step "$STEP" --argjson acc "$ACC" \
    '{taskId:$task, stepId:$step, status:"done", summary:("完成 "+$step+" 的真实 E2E 步骤"), evidence:[{id:"E1",type:"note",summary:"E2E 步骤记录",content:("真实执行记录 "+$step)}], acceptance:$acc}' \
    > "$WS4/tmp/result.json"
  sat_cap 0 "$RUN_DIR/05-submit-$i.json" -C "$WS4" step submit --file tmp/result.json --json
done
sat_cap 0 "$RUN_DIR/05-next-s7.json" -C "$WS4" next --json
assert_jq "$RUN_DIR/05-next-s7.json" '.data.step.id == "S7" and ([.data.step.acceptance[]|select(.mode=="human")]|length) == 1' "L4 最后一步应含 1 个人工验收项"
ACC=$(jq '[.data.step.acceptance[] | if .mode == "auto" then {acceptanceId: .id, status: "pass", evidenceIds: ["E1"], note: "自动项证据有效"} else {acceptanceId: .id, evidenceIds: []} end]' "$RUN_DIR/05-next-s7.json")
jq -n --arg task "$TASK4" --arg step "S7" --argjson acc "$ACC" \
  '{taskId:$task, stepId:"S7", status:"done", summary:"自动项完成，等待人工判断；不得代签", evidence:[{id:"E1",type:"note",summary:"最终验收证据",content:"自动项证据齐全，人工验收待负责人确认。"}], acceptance:$acc}' \
  > "$WS4/tmp/result.json"
sat_cap 3 "$RUN_DIR/05-awaiting.json" -C "$WS4" step submit --file tmp/result.json --json
assert_jq "$RUN_DIR/05-awaiting.json" '.data.state == "awaiting_human" and .data.taskStatus == "awaiting_human"' "缺少人工决策应等待人工"
sat_cap 3 "$RUN_DIR/05-next-awaiting.json" -C "$WS4" next --json
assert_jq "$RUN_DIR/05-next-awaiting.json" '.data.state == "awaiting_human" and (.data.humanReview.pending|length) == 1' "next 应明确标出待人工项"
sat_cap 3 "$RUN_DIR/05-acceptance-pending.json" -C "$WS4" acceptance check --json
sat_cap 3 "$RUN_DIR/05-verify-pending.json" -C "$WS4" verify --json
sat_cap 0 "$RUN_DIR/05-context-awaiting.json" -C "$WS4" context --json
assert_jq "$RUN_DIR/05-context-awaiting.json" '(.data.context|contains("humanDecisions")) and (.data.context|contains("人工负责人"))' "等待人工的上下文应给出人工复核模板"
PENDING_ID=$(jq -r '.data.pendingHuman[0].acceptanceId' "$RUN_DIR/05-next-awaiting.json")
jq -n --arg task "$TASK4" --arg aid "$PENDING_ID" \
  '{taskId:$task, stepId:"S7", status:"done", summary:"人工验收通过", humanDecisions:[{acceptanceId:$aid, decision:"approve", reviewer:"E2E 验收人", note:"已核对证据与护栏，满足要求"}]}' \
  > "$WS4/tmp/human-review.json"
sat_cap 0 "$RUN_DIR/05-human-approve.json" -C "$WS4" step submit --file tmp/human-review.json --json
assert_jq "$RUN_DIR/05-human-approve.json" '.data.state == "task_completed" and .data.taskStatus == "completed"' "人工批准后任务应完成"
sat_cap 0 "$RUN_DIR/05-acceptance.json" -C "$WS4" acceptance check --json
sat_cap 0 "$RUN_DIR/05-verify.json" -C "$WS4" verify --json
assert_jq "$RUN_DIR/05-verify.json" '.data.tasks[0].acceptance[] | select(.mode == "human") | .status == "pass"' "verify 应记录人工项已通过"

say "=== 6. research new 草稿需审计；未知引用被拒绝 ==="
WS5="$WORK/研究 草稿 项目"
cp -R "$ROOT/examples/demo-workspace" "$WS5"
mkdir -p "$WS5/tmp"
sat_cap 0 "$RUN_DIR/06-research-new.json" -C "$WS5" research new --title "E2E 新研究 验证" --principle P1 --goal G1 --json
assert_jq "$RUN_DIR/06-research-new.json" '.data.id == "R-0002" and (.data.path|startswith("docs/research/R-0002-"))' "新研究应分配 R-0002"
sat_cap 1 "$RUN_DIR/06-research-audit-draft.json" -C "$WS5" research audit --json
assert_jq "$RUN_DIR/06-research-audit-draft.json" '[.errors[].code] | index("PLACEHOLDER") != null' "草稿含占位符应审计失败"
sat_cap 1 "$RUN_DIR/06-research-badref.json" -C "$WS5" research new --title "坏引用" --principle P99 --goal G1 --json
assert_jq "$RUN_DIR/06-research-badref.json" '.errors[0].code == "REF_UNKNOWN"' "未知 P 引用应被拒绝"

say "=== 7. 安全：command 元数据不执行；结果文件不得越界 ==="
WS6="$WORK/安全 验证 项目"
cp -R "$ROOT/examples/demo-workspace" "$WS6"
mkdir -p "$WS6/tmp"
sat_cap 0 "$RUN_DIR/07-create.json" -C "$WS6" task create --title "安全边界验证" --level L1 --json
cat > "$WS6/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"提交含危险 command 元数据的证据（SAT 不应执行）","evidence":[{"id":"E1","type":"command","command":"echo PWNED > tmp/pwned-by-command.txt","exitCode":0,"summary":"命令元数据不会被 SAT 执行","output":"not executed by SAT"}],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"证据已落盘且命令仅作元数据"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"范围与任务一致"}]}
EOF
sat_cap 0 "$RUN_DIR/07-submit.json" -C "$WS6" step submit --file tmp/result.json --json
[ ! -e "$WS6/tmp/pwned-by-command.txt" ] || fail "SAT 不得执行 evidence.command 中的命令"
say "OK 未发现 tmp/pwned-by-command.txt（command 字段未被执行）"
echo '{}' > "$WORK/outside-result.json"
set +e
"$SAT" -C "$WS6" --json step submit --file "../outside-result.json" > "$RUN_DIR/07-file-traversal.json" 2> "$RUN_DIR/07-file-traversal.json.err"
rc=$?
set -e
[ "$rc" -eq 2 ] || fail "越界结果文件应退出码 2，实际 $rc :: $(head -c 800 "$RUN_DIR/07-file-traversal.json")"
assert_jq "$RUN_DIR/07-file-traversal.json" '.errors[0].code == "PATH_UNSAFE"' "越界结果文件应报 PATH_UNSAFE"
say "OK exit=2 :: --file ../outside-result.json 被 PATH_UNSAFE 拒绝"

say "=== 8. 便携 ZIP 解压后离线运行（真实启动器，取消代理环境变量，不访问网络） ==="
ZIP_PARENT="$WORK/解压 目录"
mkdir -p "$ZIP_PARENT"
if command -v unzip >/dev/null 2>&1; then
  unzip -q "$DIST_ZIP" -d "$ZIP_PARENT"
else
  (cd "$ZIP_PARENT" && jar xf "$DIST_ZIP")
fi
ZIP_DIR="$ZIP_PARENT/$NAME"
[ -f "$ZIP_DIR/lib/$NAME.jar" ] || fail "ZIP 应包含 lib/$NAME.jar"
if [ ! -x "$ZIP_DIR/bin/sat" ]; then chmod +x "$ZIP_DIR/bin/sat" 2>/dev/null || true; fi
unset http_proxy https_proxy HTTP_PROXY HTTPS_PROXY ALL_PROXY all_proxy || true
 SAT_ORIG="$SAT"
 SAT="$ZIP_DIR/bin/sat"
# 便携包自带 .sat 配置、索引、文档与研究证据，根目录可直接自检
sat_cap 0 "$RUN_DIR/08-zip-self-check.json" -C "$ZIP_DIR" project check --json
assert_jq "$RUN_DIR/08-zip-self-check.json" '.ok == true and (.errors|length) == 0' "ZIP 解压根目录 project check 应通过"
WS7="$WORK/ZIP 项目"
cp -R "$ROOT/examples/demo-workspace" "$WS7"
mkdir -p "$WS7/tmp"
sat_cap 0 "$RUN_DIR/08-zip-project.json" -C "$WS7" project check --json
sat_cap 0 "$RUN_DIR/08-zip-create.json" -C "$WS7" task create --title "ZIP 解压离线运行" --level L1 --json
sat_cap 0 "$RUN_DIR/08-zip-next.json" -C "$WS7" next --json
assert_jq "$RUN_DIR/08-zip-next.json" '.data.step.id == "S1" and .data.state == "ready"' "ZIP 内 next 正常"
cat > "$WS7/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"ZIP 解压后的项目内完成实施自检","evidence":[{"id":"E1","type":"note","summary":"ZIP 离线自检记录","content":"在解压后的便携包启动器中完成 S1 自检，未访问网络。"}],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"变更与自检证据有效"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"范围与任务一致"}]}
EOF
sat_cap 0 "$RUN_DIR/08-zip-submit-s1.json" -C "$WS7" step submit --file tmp/result.json --json
cat > "$WS7/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S2","status":"done","summary":"ZIP 离线任务验收完成","evidence":[{"id":"E1","type":"note","summary":"最终验收记录","content":"L1 两步任务完成；离线启动器可执行 step submit 与 verify。"}],"acceptance":[{"acceptanceId":"AC-1","status":"pass","evidenceIds":["E1"],"note":"交付物符合任务描述"}]}
EOF
sat_cap 0 "$RUN_DIR/08-zip-submit-s2.json" -C "$WS7" step submit --file tmp/result.json --json
sat_cap 0 "$RUN_DIR/08-zip-verify.json" -C "$WS7" verify --json
assert_jq "$RUN_DIR/08-zip-verify.json" '.ok == true and .data.tasks[0].overallStatus == "passed"' "ZIP 解压运行 verify 应通过"
say "OK 便携 ZIP 解压后离线完成 L1 任务并 verify 通过"
SAT="$SAT_ORIG"

if [ -f "$WIN_ZIP" ]; then
  say "=== 9. Windows jlink 运行时 ZIP 解压运行（不依赖全局 Java） ==="
  WIN_PARENT="$WORK/运行时 解压 目录"
  mkdir -p "$WIN_PARENT"
  if command -v unzip >/dev/null 2>&1; then
    unzip -q "$WIN_ZIP" -d "$WIN_PARENT"
  else
    (cd "$WIN_PARENT" && jar xf "$WIN_ZIP")
  fi
  WIN_DIR="$WIN_PARENT/$NAME-windows-x64"
  [ -x "$WIN_DIR/runtime/bin/java.exe" ] || fail "Windows 运行时 ZIP 应包含 runtime/bin/java.exe"
  "$WIN_DIR/runtime/bin/java.exe" -version > "$RUN_DIR/09-runtime-version.txt" 2>&1
  cat "$RUN_DIR/09-runtime-version.txt" | tee -a "$LOG"
  if [ ! -x "$WIN_DIR/bin/sat" ]; then chmod +x "$WIN_DIR/bin/sat" 2>/dev/null || true; fi
  chmod +x "$WIN_DIR/bin/sat.cmd" 2>/dev/null || true
  SAT="$WIN_DIR/bin/sat"
  WS8="$WORK/运行时 项目"
  cp -R "$ROOT/examples/demo-workspace" "$WS8"
  mkdir -p "$WS8/tmp"
  sat_cap 0 "$RUN_DIR/09-runtime-check.json" -C "$WS8" project check --json
  assert_jq "$RUN_DIR/09-runtime-check.json" '.ok == true' "使用包内 jlink 运行时 project check 应通过"
  # 在 Windows/Git Bash 下额外用真实 .cmd 启动器验证（PATH 不含 java、JAVA_HOME 清空，必须由包内 runtime 启动）
  case "$(uname -s 2>/dev/null || echo unknown)" in
    MINGW*|MSYS*|CYGWIN*|Windows_NT|windows*)
      set +e
      (cd "$WIN_DIR" && PATH="/usr/bin:/c/Windows/System32:/c/Windows" JAVA_HOME="" SAT_JAVA_HOME="" ./bin/sat.cmd -C "$WS8" project check --json > "$RUN_DIR/09-cmd-check.json" 2> "$RUN_DIR/09-cmd-check.json.err")
      cmd_rc=$?
      set -e
      if [ "$cmd_rc" -eq 0 ] && grep -q '"ok" *: *true' "$RUN_DIR/09-cmd-check.json"; then
        say "OK sat.cmd（清空 JAVA_HOME，PATH 不含 java，使用包内 runtime）exit=0"
      else
        fail "sat.cmd 包内运行时测试失败 rc=$cmd_rc out=$(head -c 800 "$RUN_DIR/09-cmd-check.json") err=$(head -c 500 "$RUN_DIR/09-cmd-check.json.err")"
      fi
      ;;
    *)
      say "SKIP sat.cmd 运行时测试（当前不是 Windows/Git Bash 环境）"
      ;;
  esac
  SAT="$SAT_ORIG"
else
  say "=== 9. 未找到 $WIN_ZIP，跳过 Windows jlink 运行时 ZIP（Linux/macOS 属正常） ==="
fi

say ""
say "E2E PASS：全部场景通过。工作区保留在：$WORK"
say "摘要日志：$LOG"
