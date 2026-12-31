# 打包与运行时说明

SAT 交付物全部由本目录脚本生成，脚本本身**不联网上传、不发布**任何 registry 或市场；正式 `v1.0.0` Release 资产由维护者校验后通过 `gh` 上传（见根目录 README“下载与校验”）。

## 交付物

| 文件 | 说明 |
| --- | --- |
| `dist/seekey-agent-toolkit-1.0.0.jar` | 离线可运行 fat JAR（Java 21 字节码；Picocli/Jackson/CommonMark/技能模板全部内置） |
| `dist/seekey-agent-toolkit-1.0.0.zip` | 可移植便携 ZIP：`bin/sat`、`bin/sat.cmd`、`lib/*.jar`、`skills/`、`adapters/`、`examples/`、`docs/`、`README.md`、`LICENSE`、打包说明；需要目标机已安装 Java 21+ |
| `dist/win-runtime/` | Windows x64 jlink 最小运行时（可选，见下方说明；含 `legal/` 许可文件） |
| `dist/seekey-agent-toolkit-1.0.0-windows-x64.zip` | 便携 ZIP + `runtime/` 的 Windows 免安装 Java 版本；启动器优先使用包内运行时 |
| `dist/SHA256SUMS` | 构建脚本生成的校验值（若系统有 `sha256sum`） |

`bin/sat` / `bin/sat.cmd` 的查找顺序：`SAT_JAR`（仅 JAR）、`lib/`（便携包）、`dist/`（源码仓库）、`sat-cli/target/`；Java 查找顺序：包内 `runtime/`（`win-runtime/` 用于仓库内开发自测）、`SAT_JAVA_HOME`、`JAVA_HOME`、`PATH`。不会修改任何全局环境变量或配置。

## 前置依赖

- JDK 21 或更高版本（构建与运行；`pom.xml` 使用 `--release 21`，因此产物可在 Java 21+ 运行）；
- Maven 3.9+（`mvn` 或 `mvn.cmd` 在 `PATH`，或通过 `SAT_MVN` 指定）；
- `jar` 工具（来自 JDK）用于生成 ZIP；解压需要 `unzip` 或 `jar xf`。
- 端到端脚本 `tests/e2e.sh` 额外需要 `bash` 与 `jq`（仅测试脚本依赖，工具运行不需要）。

## 构建步骤

### POSIX / Git Bash on Windows

```sh
# 1) 可选：构建当前平台 jlink 运行时（Windows 默认 dist/win-runtime；Linux/macOS 输出对应目录）
JAVA_HOME=/path/to/jdk-21 bash packaging/build-runtime.sh

# 2) 构建 fat JAR、便携 ZIP；若 dist/win-runtime 存在则同时生成 windows-x64 ZIP
JAVA_HOME=/path/to/jdk-21 bash packaging/build-dist.sh

# 若已通过 mvn package 构建过且想跳过 Maven，可用：
# SAT_SKIP_BUILD=1 bash packaging/build-dist.sh
```

`build-dist.sh` 默认执行 `mvn -q package`（包含自动化测试）。在 Windows/Git Bash 下脚本会优先通过 PowerShell 调用 `mvn.cmd`，避免非 TTY 下 `mvn.cmd` 挂起（本环境已实测可直接完成构建）；若你的环境仍异常，可先用 `mvn package` 或 `packaging\build-dist.ps1` 构建，再用 `SAT_SKIP_BUILD=1 bash packaging/build-dist.sh` 仅打包。

### Windows PowerShell

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'   # 必须是完整 JDK（含 jlink.exe 与 jmods）
.\packaging\build-runtime.ps1            # 生成 dist\win-runtime
.\packaging\build-dist.ps1               # 生成 JAR、便携 ZIP、windows-x64 ZIP
```

若 PowerShell 执行策略限制脚本，可在当前进程临时使用 `powershell -ExecutionPolicy Bypass -File .\packaging\build-dist.ps1`（仅影响本次命令，不修改全局策略）。

### 手动等价命令（任意平台）

```sh
cd sat-cli && mvn package && cd ..
mkdir -p dist
cp sat-cli/target/seekey-agent-toolkit-1.0.0.jar dist/
# jlink（当前平台）：
jlink --add-modules java.base,java.logging,java.xml --strip-debug --no-header-files --no-man-pages --output dist/win-runtime
# 便携目录结构：
#   README.md  bin/sat  bin/sat.cmd  lib/seekey-agent-toolkit-1.0.0.jar
#   skills/  adapters/  examples/  docs/  packaging/README.md
# 然后用 zip 或 `jar --create --file dist/seekey-agent-toolkit-1.0.0.zip -C <stage> seekey-agent-toolkit-1.0.0`
```

## Windows jlink 运行时

- 运行时由完整 JDK 的 `jlink` 生成，只包含 `java.base`、`java.logging`、`java.xml`（SAT 及其依赖所需模块）。
- **jlink 只能生成当前操作系统与架构可用的运行时**，不能从 Linux 交叉生成 Windows 运行时；如需 Windows 运行时，请在 Windows + JDK 21 上运行 `packaging/build-runtime.ps1` 或 Git Bash 的 `build-runtime.sh`。
- `v1.0.0` 官方 Windows 运行时包内 `runtime/` 由 Microsoft Build of OpenJDK **21.0.13.1**（2026-11-17 LTS，下载校验与官方 `.sha256sum.txt` 一致）通过 `jlink` 生成，模块为 `java.base java.logging java.xml`；具体版本记录在 `dist/win-runtime/release`。该运行时适合无全局 Java 的 Windows x64 机器；包内 `runtime/legal/` 保留 JDK 许可与第三方声明。
- 启动器优先级：便携包根目录 `runtime/` → 仓库 `dist/win-runtime/` → `SAT_JAVA_HOME` → `JAVA_HOME` → `PATH` 中的 `java`。在 Windows 运行时包内，`bin\sat.cmd` 与 `bin\sat` 都会优先选中 `runtime\bin\java.exe`。

## 跨平台说明

- **Windows**：`bin\sat.cmd` 已实测；路径包含中文与空格时已实测；`chcp 65001` 只影响当前控制台进程。
- **Linux / macOS**：`bin/sat` 为标准 POSIX `sh`，仅使用 `dirname`、`cd`、`test` 等基础能力；在 Linux/macOS 上需确保 `bin/sat` 有执行权限（若 ZIP 解压后丢失执行位：`chmod +x bin/sat`）。Linux/macOS 未在本次环境实测，请运行 `SAT_BIN="$PWD/bin/sat" bash tests/e2e.sh` 复核。
- ZIP 由 JDK `jar --create` 生成，通常不保留 Unix 可执行位；可用 `chmod +x bin/sat` 或 `sh bin/sat` 启动。源码仓库中的 `bin/sat` 已设置可执行位。
- 所有脚本使用 UTF-8 文本；Windows 上请保持系统/终端支持 UTF-8 输出（启动器已设置 `-Dfile.encoding=UTF-8` 与 `stdout/stderr.encoding=UTF-8`）。

## 验收脚本

```sh
bash tests/e2e.sh
bash examples/run-example.sh
```

`tests/e2e.sh` 在 `tmp/e2e 工作 区/` 内隔离执行：正例/反例工作区、L2 全流程、证据缺失/路径越界/失败证据/删除证据复验、复制到中文+空格路径后跨会话恢复、L4 人工验收待定与批准、research 草稿审计、`command` 不执行、便携 ZIP 解压离线运行、Windows jlink 运行时与 `.cmd`（在 Windows/Git Bash 且存在运行时 ZIP 时）。脚本只读交付物并写 `tmp/`，不修改其他项目或全局配置。
