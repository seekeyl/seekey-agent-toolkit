#!/bin/sh
# 构建离线 fat JAR、便携 ZIP 与（若已存在）Windows jlink 运行时 ZIP。
# 依赖：JDK 21+、Maven、jar 工具（均来自 JAVA_HOME / PATH）。不联网上传、不发布。
# 可选环境变量：
#   SAT_SKIP_BUILD=1     跳过 mvn package（复用 sat-cli/target 下的 fat JAR）
#   SAT_VERSION=x.y.z    覆盖版本（默认 1.0.0，必须与 pom.xml 一致才可跳过构建）
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
ROOT_DIR=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
VERSION="${SAT_VERSION:-1.0.0}"
NAME="seekey-agent-toolkit-$VERSION"
DIST_DIR="$ROOT_DIR/dist"
TARGET_JAR="$ROOT_DIR/sat-cli/target/$NAME.jar"
FAT_JAR="$DIST_DIR/$NAME.jar"
STAGE_ROOT="$ROOT_DIR/tmp/dist-stage"
STAGE="$STAGE_ROOT/$NAME"

JAR_TOOL=""
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/jar" ]; then
  JAR_TOOL="$JAVA_HOME/bin/jar"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/jar.exe" ]; then
  JAR_TOOL="$JAVA_HOME/bin/jar.exe"
elif command -v jar >/dev/null 2>&1; then
  JAR_TOOL=$(command -v jar)
else
  echo "[sat] 未找到 jar 工具；请设置 JAVA_HOME 或 PATH。" >&2
  exit 1
fi

if [ "${SAT_SKIP_BUILD:-0}" != "1" ]; then
  echo "[sat] 执行 Maven 测试与打包 ..."
  MVN="${SAT_MVN:-}"
  if [ -z "$MVN" ]; then
    if command -v mvn >/dev/null 2>&1; then
      MVN="mvn"
    elif command -v mvn.cmd >/dev/null 2>&1; then
      MVN="mvn.cmd"
    else
      echo "[sat] 未找到 mvn；请安装 Maven 并加入 PATH，或设置 SAT_MVN，或设置 SAT_SKIP_BUILD=1 复用已构建 JAR。" >&2
      exit 1
    fi
  fi
  if [ ! -x "$ROOT_DIR/sat-cli/mvnw" ] && [ ! -f "$ROOT_DIR/sat-cli/mvnw" ]; then
    case "$(uname -s 2>/dev/null || echo unknown)" in
      MINGW*|MSYS*|CYGWIN*|Windows_NT|windows*)
        # Windows Git Bash 非 TTY 下直接调用 mvn.cmd 可能挂起；优先通过 PowerShell 调用 Maven。
        if command -v powershell >/dev/null 2>&1; then
          SAT_CLI_WIN=$(cygpath -w "$ROOT_DIR/sat-cli" 2>/dev/null || printf '%s' "$ROOT_DIR/sat-cli")
          MVN_WIN="${SAT_MVN:-mvn.cmd}"
          powershell -NoProfile -ExecutionPolicy Bypass -Command "Set-Location -LiteralPath '$SAT_CLI_WIN'; & '$MVN_WIN' -q package"
        else
          (cd "$ROOT_DIR/sat-cli" && "$MVN" -q package)
        fi
        ;;
      *)
        (cd "$ROOT_DIR/sat-cli" && "$MVN" -q package)
        ;;
    esac
  else
    (cd "$ROOT_DIR/sat-cli" && ./mvnw -q package)
  fi
fi

if [ ! -f "$TARGET_JAR" ]; then
  echo "[sat] fat JAR 不存在：$TARGET_JAR（先执行 mvn package 或设置 SAT_SKIP_BUILD=0）" >&2
  exit 1
fi

rm -rf "$STAGE_ROOT"
mkdir -p "$STAGE_ROOT" "$DIST_DIR"
mkdir -p "$STAGE/lib" "$STAGE/bin" "$STAGE/packaging"
cp "$TARGET_JAR" "$FAT_JAR"
cp "$TARGET_JAR" "$STAGE/lib/$NAME.jar"
cp "$ROOT_DIR/README.md" "$STAGE/README.md"
cp "$ROOT_DIR/LICENSE" "$STAGE/LICENSE"
cp "$ROOT_DIR/bin/sat" "$STAGE/bin/sat"
cp "$ROOT_DIR/bin/sat.cmd" "$STAGE/bin/sat.cmd"
chmod +x "$STAGE/bin/sat"
cp -R "$ROOT_DIR/skills" "$STAGE/skills"
cp -R "$ROOT_DIR/adapters" "$STAGE/adapters"
 cp -R "$ROOT_DIR/examples" "$STAGE/examples"
 cp -R "$ROOT_DIR/docs" "$STAGE/docs"
 # 打包 SAT 自身的 .sat 配置/索引/研究证据，使解压后的便携包根目录可直接 project check；
 # 不携带任何临时任务文件
 cp -R "$ROOT_DIR/.sat" "$STAGE/.sat"
 find "$STAGE/.sat/tasks" -type f -name 'T-*.json' -delete 2>/dev/null || true
 find "$STAGE/.sat/evidence" -mindepth 1 -maxdepth 1 -type d -name 'T-*' -exec rm -rf {} + 2>/dev/null || true
 cp "$ROOT_DIR/packaging/README.md" "$STAGE/packaging/README.md"
cp "$ROOT_DIR/packaging/build-dist.sh" "$STAGE/packaging/build-dist.sh"
cp "$ROOT_DIR/packaging/build-dist.ps1" "$STAGE/packaging/build-dist.ps1"
cp "$ROOT_DIR/packaging/build-runtime.sh" "$STAGE/packaging/build-runtime.sh"
cp "$ROOT_DIR/packaging/build-runtime.ps1" "$STAGE/packaging/build-runtime.ps1"
# 清理示例/复制中不应进入分发包的临时产物
find "$STAGE" -type d -name "tmp" -prune -exec rm -rf {} + 2>/dev/null || true
find "$STAGE" -type d -name ".git" -prune -exec rm -rf {} + 2>/dev/null || true
find "$STAGE" -type f -name ".gitignore" -delete 2>/dev/null || true

PORTABLE_ZIP="$DIST_DIR/$NAME.zip"
rm -f "$PORTABLE_ZIP"
(cd "$STAGE_ROOT" && "$JAR_TOOL" --create --file "$PORTABLE_ZIP" "$NAME")
echo "[sat] 已生成便携 ZIP：$PORTABLE_ZIP"

# 可选：若已构建 Windows jlink 运行时，则打包含运行时的 Windows 包
if [ -x "$DIST_DIR/win-runtime/bin/java.exe" ]; then
  WIN_NAME="$NAME-windows-x64"
  WIN_STAGE="$STAGE_ROOT/$WIN_NAME"
  cp -R "$STAGE" "$WIN_STAGE"
  cp -R "$DIST_DIR/win-runtime" "$WIN_STAGE/runtime"
  rm -f "$DIST_DIR/$WIN_NAME.zip"
  (cd "$STAGE_ROOT" && "$JAR_TOOL" --create --file "$DIST_DIR/$WIN_NAME.zip" "$WIN_NAME")
  echo "[sat] 已生成 Windows jlink 运行时 ZIP：$DIST_DIR/$WIN_NAME.zip"
else
  echo "[sat] 未发现 dist/win-runtime，跳过 Windows 运行时 ZIP（可先运行 packaging/build-runtime.sh）。"
fi

if command -v sha256sum >/dev/null 2>&1; then
  (cd "$DIST_DIR" && sha256sum "$NAME.jar" "$NAME.zip" > SHA256SUMS)
  if [ -f "$DIST_DIR/$NAME-windows-x64.zip" ]; then
    (cd "$DIST_DIR" && sha256sum "$NAME-windows-x64.zip" >> SHA256SUMS)
  fi
  echo "[sat] 已生成校验文件：$DIST_DIR/SHA256SUMS"
fi

echo "[sat] 交付物："
ls -lh "$FAT_JAR" "$PORTABLE_ZIP" "$DIST_DIR"/*windows-x64.zip 2>/dev/null || true
