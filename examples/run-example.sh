#!/usr/bin/env bash
# 可跑通示例：复制 examples/demo-workspace 到 tmp/ 隔离路径，使用真实启动器完成一个 L2 任务。
# 前置：先运行 packaging/build-dist.sh（或 mvn package 使 bin/sat 找到 fat JAR）。
# 用法：bash examples/run-example.sh          # 可选 SAT_BIN 指定启动器路径
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
SAT="${SAT_BIN:-$ROOT/bin/sat}"
WORK="$ROOT/tmp/example-run"
WS="$WORK/示例 项目"

if [ ! -x "$SAT" ] && [ ! -f "$SAT" ]; then
  echo "未找到 SAT 启动器：$SAT（请先运行 packaging/build-dist.sh）" >&2
  exit 1
fi
if [ ! -f "$ROOT/dist/seekey-agent-toolkit-1.0.0.jar" ] && [ ! -f "$ROOT/sat-cli/target/seekey-agent-toolkit-1.0.0.jar" ]; then
  echo "未找到 fat JAR；请先运行 packaging/build-dist.sh 或在 sat-cli 下执行 mvn package。" >&2
  exit 1
fi

rm -rf "$WORK"
mkdir -p "$WORK"
cp -R "$ROOT/examples/demo-workspace" "$WS"
mkdir -p "$WS/tmp"

run_ok() {
  if ! "$SAT" -C "$WS" "$@" > "$WORK/last.json"; then
    echo "命令失败：$SAT -C $WS $*" >&2
    cat "$WORK/last.json" >&2
    exit 1
  fi
}
run_expect_fail() {
  local expected="$1"
  shift
  set +e
  "$SAT" -C "$WS" "$@" > "$WORK/last.json" 2>&1
  local rc=$?
  set -e
  if [ "$rc" -ne "$expected" ]; then
    echo "期望退出码 $expected，实际 $rc：$SAT -C $WS $*" >&2
    cat "$WORK/last.json" >&2
    exit 1
  fi
}

echo "[1/6] 项目检查"
run_ok project check --json
run_ok research audit --json

echo "[2/6] 创建 L2 任务并获取唯一下一步"
run_ok task create --title "为示例脚本补充离线说明" --level L2 --goal G1 --accept "示例说明已同步" --json
run_ok next --json
run_ok context --json --max-chars 2000

echo "[3/6] 负例：缺少证据应退出码 1，步骤不得推进"
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"没有证据的提交","evidence":[],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"]},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"]}]}
EOF
run_expect_fail 1 step submit --file tmp/result.json --json

echo "[4/6] 完成 S1（分析证据）与 S2（真实运行脚本并提交日志）"
cat > "$WS/tmp/analysis.md" <<'EOF'
# 影响分析
现状与影响：仅新增离线说明与证据，不改变 scripts/check.sh 行为。风险：证据过期或路径越界，通过相对路径与真实输出规避。
EOF
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S1","status":"done","summary":"完成定位与影响分析。","evidence":[{"id":"E1","type":"file","path":"tmp/analysis.md","summary":"分析记录"}],"acceptance":[{"acceptanceId":"S1-A1","status":"pass","evidenceIds":["E1"],"note":"包含现状、影响、步骤与风险"},{"acceptanceId":"S1-A2","status":"pass","evidenceIds":["E1"],"note":"方案对齐 G1 与 P2"}]}
EOF
run_ok step submit --file tmp/result.json --json

printf 'clean sample\n' > "$WS/tmp/clean.txt"
{ echo '$ sh scripts/check.sh tmp/clean.txt'; sh "$WS/scripts/check.sh" "$WS/tmp/clean.txt" 2>&1; echo "exit=$?"; } > "$WS/tmp/check.log"
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S2","status":"done","summary":"执行示例脚本并保存真实日志。","evidence":[{"id":"E1","type":"command","command":"sh scripts/check.sh tmp/clean.txt","exitCode":0,"summary":"正例检查通过","path":"tmp/check.log"}],"acceptance":[{"acceptanceId":"S2-A1","status":"pass","evidenceIds":["E1"],"note":"范围受控"},{"acceptanceId":"S2-A2","status":"pass","evidenceIds":["E1"],"note":"退出码 0"}]}
EOF
run_ok step submit --file tmp/result.json --json

echo "[5/6] 完成最终验收并运行 verify"
cat > "$WS/tmp/result.json" <<'EOF'
{"taskId":"T-0001","stepId":"S3","status":"done","summary":"全部验收项核对完成。","evidence":[{"id":"E1","type":"note","summary":"最终验收摘要","content":"L2 三步任务完成；离线说明包含运行步骤与回退方式。"}],"acceptance":[{"acceptanceId":"AC-1","status":"pass","evidenceIds":["E1"],"note":"交付物符合任务描述"},{"acceptanceId":"AC-2","status":"pass","evidenceIds":["E1"],"note":"示例说明已同步"}]}
EOF
run_ok step submit --file tmp/result.json --json
run_ok acceptance check --json
run_ok verify --json

echo "[6/6] 复制到中文+空格新路径并用 resume 恢复"
COPY="$WORK/复制 后 的 路径/示例 项目 副本"
mkdir -p "$(dirname "$COPY")"
cp -R "$WS" "$COPY"
CP_OUT="$WORK/copy-verify.json"
if ! "$SAT" -C "$COPY" resume --json > "$WORK/resume.json"; then cat "$WORK/resume.json" >&2; exit 1; fi
if ! "$SAT" -C "$COPY" verify --json > "$CP_OUT"; then cat "$CP_OUT" >&2; exit 1; fi

echo "示例运行成功。"
echo "工作区：$WS"
echo "复制后工作区：$COPY"
echo "resume 摘要：$(grep -m1 '"summary"' "$WORK/resume.json" | sed 's/^ *//')"
echo "verify 摘要：$(grep -m1 '"summary"' "$CP_OUT" | sed 's/^ *//')"
