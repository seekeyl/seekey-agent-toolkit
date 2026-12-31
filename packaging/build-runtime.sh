#!/bin/sh
# 为当前操作系统构建 jlink 最小运行时。
# 用法：JAVA_HOME=/path/to/jdk-21 sh packaging/build-runtime.sh [输出目录]
# Windows (Git Bash) 默认输出 dist/win-runtime；Linux 默认 dist/runtime-linux-x64。
# 注意：jlink 只能生成当前操作系统/架构可用的运行时，不能跨平台交叉生成。
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
ROOT_DIR=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
VERSION="1.0.0"

OS_NAME=$(uname -s 2>/dev/null || echo unknown)
case "$OS_NAME" in
  MINGW*|MSYS*|CYGWIN*|Windows_NT|windows*) DEFAULT_OUT="$ROOT_DIR/dist/win-runtime" ;;
  Darwin) DEFAULT_OUT="$ROOT_DIR/dist/runtime-macos-$(uname -m)" ;;
  Linux) DEFAULT_OUT="$ROOT_DIR/dist/runtime-linux-$(uname -m)" ;;
  *) DEFAULT_OUT="$ROOT_DIR/dist/runtime" ;;
esac
OUT_DIR="${1:-$DEFAULT_OUT}"

JLINK=""
if [ -n "${SAT_JLINK_HOME:-}" ] && [ -x "$SAT_JLINK_HOME/bin/jlink" ]; then
  JLINK="$SAT_JLINK_HOME/bin/jlink"
elif [ -n "${SAT_JLINK_HOME:-}" ] && [ -x "$SAT_JLINK_HOME/bin/jlink.exe" ]; then
  JLINK="$SAT_JLINK_HOME/bin/jlink.exe"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/jlink" ]; then
  JLINK="$JAVA_HOME/bin/jlink"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/jlink.exe" ]; then
  JLINK="$JAVA_HOME/bin/jlink.exe"
elif command -v jlink >/dev/null 2>&1; then
  JLINK=$(command -v jlink)
else
  echo "[sat] 未找到 jlink；请设置 JAVA_HOME 指向完整 JDK（非 JRE）或 SAT_JLINK_HOME。" >&2
  exit 1
fi

if [ -e "$OUT_DIR" ]; then
  rm -rf "$OUT_DIR"
fi
mkdir -p "$(dirname -- "$OUT_DIR")"

echo "[sat] 使用 jlink: $JLINK"
"$JLINK" --version
"$JLINK" \
  --add-modules java.base,java.logging,java.xml \
  --strip-debug \
  --no-header-files \
  --no-man-pages \
  --output "$OUT_DIR"

echo "[sat] 运行时已生成：$OUT_DIR"
if [ -x "$OUT_DIR/bin/java.exe" ]; then
  "$OUT_DIR/bin/java.exe" -version
elif [ -x "$OUT_DIR/bin/java" ]; then
  "$OUT_DIR/bin/java" -version
fi
du -sh "$OUT_DIR" 2>/dev/null || true
