# SAT 本地部署与使用指南（面向大模型/智能体）

Seekey Agent Toolkit（SAT）是一个离线可运行的证据驱动开发流程工具包。本文件让智能体只阅读本页，就能在**隔离目录**获取公开源码、构建离线 fat JAR、免 PATH 调用启动器，并在全新示例项目中从 `init` 跑通到 `verify`。

> 固定链接（`main` 分支）
>
> - GitHub 页面：<https://github.com/seekeyl/seekey-agent-toolkit/blob/main/docs/AI-DEPLOY.md>
> - Raw 文本：<https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/docs/AI-DEPLOY.md>
> - 仓库首页：<https://github.com/seekeyl/seekey-agent-toolkit>
> - 正式发布：<https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0>
>
> 本文不要求已有 `dist/` 或开发机路径：可从 GitHub Release `v1.0.0` 下载官方预编译资产并核对 `SHA256SUMS`（第 2.4 节），也可按本文命令从公开源码生成全部构建产物；若已有可信本地免安装包或预编译 fat JAR，同样可按第 2.0/2.4 节核验复用。工具本身不访问网络、不调用模型 API、不执行证据中的 `command` 字段。

## 0. 给智能体的可复制指令

把下面整段作为当前会话的任务指令（按实际环境把 `<SAT_HOME>` 等占位替换为绝对路径）：

```text
请直接阅读并严格按以下文档执行 SAT 的本地部署与最小示例验证：
https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/docs/AI-DEPLOY.md
（raw 不可达时改用 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/docs/AI-DEPLOY.md ，或在当前工作区 tmp 下全新目录克隆公开仓库后读取本地 docs/AI-DEPLOY.md 与 README.md；不要绕过认证。）

执行约束：
1. 先探测当前操作系统与版本、CPU 架构、当前权限（目标目录是否可写、是否已管理员/root）、已有工具与版本（java、javac、jar、mvn、git 分别实际运行探测，缺失也记录）、网络或离线条件、可信本地包/内网源/Maven 缓存与工作区 tmp 可用性。Windows 使用“PowerShell 主路径”，Git Bash/Linux/macOS 使用“POSIX 路径”，不要把 PowerShell 与 sh 命令混用。
2. 核对项目真实版本（当前文档为 1.0.0，以 sat-cli/pom.xml、启动器与 --version 实测为准）、启动方式（bin\sat.cmd、bin/sat 或 java -jar）与 Skill 资源：按实际可用性从高到低匹配，只要求所选分支所需依赖——① 官方 v1.0.0 Release 的 Windows 运行时包或可信本地内置运行时免安装包（含 runtime/、bin/、skills/，先按官方 SHA256SUMS 或可信清单核对，再核对 OS/CPU 架构、版本、LICENSE；官方运行时仅 Windows x64）；② 官方 Release 或可信本地预编译 fat JAR + 兼容 Java 21+ 运行环境（只需 java；仅 JAR 分支若需宿主按文件读取四个 SKILL.md，须另取得 skills/ 目录）；③ 完整 JDK 21+ + Maven 3.9+ 从公开源码构建（Git 不可用时用源码归档，离线时用可信本地源码归档/内网包）。不要因缺少 Maven/Git 放弃可用分支。
3. 核对 GitHub Releases 实际资产与官方 SHA256SUMS（当前已发布正式版本 v1.0.0：https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0 ，资产为 seekey-agent-toolkit-1.0.0.jar、seekey-agent-toolkit-1.0.0.zip、seekey-agent-toolkit-1.0.0-windows-x64.zip、SHA256SUMS；部署前仍实际核对，不虚构下载地址）或可信本地包，并核对 SHA-256；无校验、来源不可信或校验失败必须停止该分支、记录原因并回退下一分支或报告缺项，不得继续使用或伪造结果。
4. 缺依赖时优先用户级独立依赖目录和当前会话变量（如 SAT_JAVA_HOME、SAT_MVN、临时 PATH），只在当前进程生效；不覆盖现有环境、不擅改全局/用户级 PATH/JAVA_HOME、shell profile、注册表或全局 Git/宿主配置；需要提权或系统级安装前先说明并取得用户确认。
5. 只在独立工具目录获取/部署，示例和测试只在全新项目目录或工作区 tmp 下的隔离目录运行；不得对真实业务项目执行 init、不得修改其他项目；不覆盖已存在目录/文档/.sat；保留仓库根目录 LICENSE，不删除或改写；不得在 SAT 源码目录执行 init。
6. 运行前核对启动器/JAR 实际版本与启动方式；每次命令后检查退出码：0 继续；1 读取 JSON errors[].code 并修复；2 修正用法/配置；3 表示状态前置条件或等待人工，停止并报告；4 检查环境/文件权限/启动器。
7. 不推送、不创建 Release、不发布包；不输出任何 token/密钥/密码；克隆若要求凭据则停止报告，不要绕过认证；不伪造命令输出或证据文件。
8. 完成后回报：OS/架构与工具版本、选中部署分支及原因、项目与启动器实际版本、可信包/Release/SHA-256 核对结果、Skill 资源取得方式、SAT 目录与启动方式、检测/构建命令及退出码、最小示例 project check/verify 的结果、未实测项与任何提示。
```

## 1. 实测范围、隔离目录与安全边界

本文针对当前公开 `main` 的仓库结构、启动器、打包脚本与 CLI 核实；当前构建版本为 `1.0.0`（见 `sat-cli/pom.xml` 与启动器）。

使用四个独立概念，禁止混用：

| 名称 | 含义 | 建议取值（不是开发机固定路径） |
| --- | --- | --- |
| `SAT_HOME` | SAT 工具目录：放公开源码与构建产物，只读工具与技能，不运行 `init` | PowerShell：`$env:USERPROFILE\seekey-tools\seekey-agent-toolkit`；POSIX：`$HOME/.local/share/seekey-tools/seekey-agent-toolkit` |
| `SAT` | 启动器路径，推荐用变量保存，不安装到 PATH | `$SAT_HOME\bin\sat.cmd`（Windows）或 `$SAT_HOME/bin/sat`（POSIX） |
| `BIZ_PROJECT` | 真实业务项目目录；所有 CLI 调用显式带 `-C "$BIZ_PROJECT"` | 由用户提供，必须与 `SAT_HOME` 不同 |
| `DEMO` | 最小示例项目，只能是全新目录；测试/CI 放在工作区 `tmp/` 下 | 示例默认 `$InstallRoot\sat-demo-project`；测试时改为 `tmp\ai-deploy-...` |

硬约束：

- **不改全局环境**：默认不修改系统/用户级环境变量、全局 `PATH`、`JAVA_HOME`、shell profile、注册表或全局 Git/宿主配置；需要临时变量时只用当前进程的 `$env:...` 或 `export`。如确需用户级 `PATH` 等变更，必须先向用户说明、备份旧值并记录恢复方法，提权前取得确认。
- **优先用户级独立依赖**：缺 JDK/Maven 时优先解压到用户级独立工具目录，只在当前会话设置 `SAT_JAVA_HOME`、`SAT_MVN` 或临时 `PATH`；不要覆盖已有 JDK/Maven、不要擅改全局 `PATH`/`JAVA_HOME`，不要安装系统级软件。
- **不覆盖项目**：`sat init` 幂等，不覆盖已有文件；仍然只在经确认的 `BIZ_PROJECT` 或全新 `DEMO` 上运行。不要为了升级删除业务项目的 `.sat/` 或 `docs/`。
- **保留 LICENSE**：克隆、下载归档或复制工具目录时必须保留仓库根目录 `LICENSE`（Apache-2.0）及其提交历史；不要删除或修改它。
- **不泄露凭据**：SAT 运行不需要令牌；调用 GitHub 只用公开 HTTPS。若 Git 输出凭据提示/令牌片段，停止并脱敏报告，不要写入文档、`.sat/`、日志或聊天。
- **证据真实**：SAT 只静态校验证据（存在、非空、哈希、时限、退出码元数据），不会执行 `command`；执行者必须真实运行命令并保存输出，不能伪造。

## 2. 前置环境与缺依赖处理

### 2.0 先探测环境与部署分支

部署前先探测并记录以下事实（第 2.2 节提供可复制命令）：

- 操作系统与版本、CPU 架构（如 x86_64、arm64）、当前用户/是否已管理员或 root、目标目录可写性；
- 已有工具及版本：`java`、`javac`、`jar`、`mvn`（或 `mvn.cmd`）、`git`；缺失也要记录；
- 网络或离线条件：GitHub/raw/API 是否可达、是否有可信内网包、本地 Maven 缓存或镜像、是否需要代理；
- 已有可信本地包（运行时免安装包、预编译 fat JAR、源码归档）的来源、版本、`LICENSE` 与 SHA-256；
- 当前工作区 `tmp`、备份位置和已有工具目录，避免覆盖已有部署。

常用通用变量（按需只在当前会话设置，不要硬编码本机路径）：`SAT_HOME`（工具目录）、`SAT_SOURCE_DIR`（本地源码目录）、`SAT_RUNTIME_PACKAGE`（可信本地运行时免安装包）、`SAT_PRECOMPILED_JAR`（可信本地预编译 fat JAR）、`SAT_SOURCE_ARCHIVE`（可信本地源码归档）、`SAT_JAVA_HOME`、`SAT_MVN`、`MAVEN_ARGS`、`BIZ_PROJECT`（业务项目）。

**按实际可用性从高到低匹配，只要求所选分支所需依赖：**

| 优先级 | 部署分支 | 所选分支仅需要的依赖 | 适用条件与核验 |
| --- | --- | --- | --- |
| 1 | 官方发布或可信本地内置运行时免安装包（含 `runtime/`、`bin/`、`skills/` 的便携包，如 `seekey-agent-toolkit-1.0.0-windows-x64.zip`） | 无 Java、Maven、Git | 优先从 [v1.0.0 Release](https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0) 下载官方资产并用 `SHA256SUMS` 核对（或核验可信本地包）；核对 OS/CPU 架构、版本 `1.0.0`、`LICENSE`，在全新目录解压后运行 `bin\sat.cmd --version` 或 `bin/sat --version`。官方运行时仅提供 Windows x64；Linux/macOS 运行时未实测，需走分支 2/3。 |
| 2 | 官方发布或可信本地预编译 fat JAR + 兼容 Java 21 运行环境 | 只需 `java` 21+（无需 `javac`、`jar`、`mvn`、Git） | 从 [v1.0.0 Release](https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0) 下载 `seekey-agent-toolkit-1.0.0.jar` 并用 `SHA256SUMS` 核对（或核验可信本地包）；确认来源、版本、SHA-256，用 `java -jar` 或配套启动器验证。需要宿主按文件路径读取四个 `SKILL.md` 时仍须另从便携 ZIP/源码取得 `skills/` 目录。 |
| 3 | JDK 21 + Maven 源码构建 | 完整 JDK 21+（`java`、`javac`、`jar`）+ Maven 3.9+；Git 可选 | 官方 Release 资产/可信本地包不可用或架构不匹配时；Windows 用 `packaging\build-dist.ps1`，POSIX 用 `packaging/build-dist.sh`（脚本在 `sat-cli/` 子目录运行测试与打包）。Git 不可用时下载公开源码归档（如 `v1.0.0` 标签归档）；离线时使用可信本地源码归档/内网包；首次解析 Maven 依赖需网络或内网缓存/镜像。 |

**项目事实核对（截至 2026-12-31）：**

- **真实版本**：`1.0.0`（`sat-cli/pom.xml`、`bin/sat.cmd`、`bin/sat` 及构建脚本；部署时仍须以 `--version`、`pom.xml` 和启动器实际内容核对，不凭文件名假设）。
- **启动方式**：Windows `bin\sat.cmd`，POSIX `bin/sat`，或 `java -jar <JAR>`。启动器依次查找包内/仓库 `runtime/`、`dist/win-runtime`，其次 `SAT_JAVA_HOME`、`JAVA_HOME`、`PATH` 的 `java`；仅 JAR 且无启动器时用 `java -jar`。
- **Skill 资源是否另需取得**：fat JAR 内置 `skills/` 资源（4 个 `SKILL.md` 及 `templates/`、`checklists/`、`examples/`），`sat init` 可从 classpath 读取模板离线运行；但宿主/模型按**文件路径**读取 `SKILL.md` 时需要独立的 `skills/` 目录，便携 ZIP 与源码已包含它，**仅预编译 fat JAR 分支必须另行取得 `skills/` 与 `LICENSE`**，不能假设 JAR 会自动生成目录。
- **Release 与本地包**：截至 2026-12-31，`seekeyl/seekey-agent-toolkit` 已发布正式非预发布（Latest）版本 `v1.0.0`（标签 `v1.0.0`，不是预发布）：<https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0>。四个资产为 `seekey-agent-toolkit-1.0.0.jar`、`seekey-agent-toolkit-1.0.0.zip`、`seekey-agent-toolkit-1.0.0-windows-x64.zip`、`SHA256SUMS`；部署前仍须实际检查页面/API 与当前版本，**不得虚构下载地址**。官方或可信本地包必须核对来源、版本、`LICENSE` 与 SHA-256；无法核验时按第 2.4 节停止或回退。

### 2.1 平台与依赖（按所选分支取用，不要全部强求）

| 项目 | 分支 1：运行时免安装包 | 分支 2：JAR + Java 21 | 分支 3：源码构建 | 本次实测状态 |
| --- | --- | --- | --- | --- |
| Windows PowerShell | 仅解压与 `.cmd` 验证；可不装 Java/Maven | 运行 `java -jar`/启动器；无需 PowerShell 打包 | 建议 Windows 10/11 + PowerShell 5.1+ | 已实测 Windows 11 + PowerShell 5.1 |
| Git Bash / POSIX shell | 仅解压与 `bin/sat` 验证 | 运行 `bin/sat` 或 `java -jar` | POSIX `sh`、常用 Unix 工具、解压工具 | Windows Git Bash 已实测；原生 Linux/macOS 未实测 |
| Java | 不需要 | **仅需** `java` 21+（JRE 即可，无需 `javac`/`jar`） | 完整 JDK 21+（`java`、`javac`、`jar`；`pom.xml` 使用 `--release 21`） | 已实测 OpenJDK 26.0.1 构建、运行 |
| Maven | 不需要 | 不需要 | 3.9+，`mvn` / `mvn.cmd`；在 `sat-cli/` 执行测试与打包 | 已实测 Maven 3.9.16 |
| Git | 不需要 | 不需要 | 可选；获取源码、升级、回滚；不可用时用源码归档 | 已实测 Git 2.56.1 |
| `jlink` | 不需要；包内 `runtime/` 已预先提供 | 不需要（使用已有 Java 21+） | 可选，仅完整 JDK（含 `jmods`）可生成当前平台运行时 | 可选步骤；Windows 运行时生成已实测，最小示例未启用 |
| 网络 | 不需要（使用可信本地包） | 不需要（使用可信本地 JAR/Java） | 首次获取源码与 Maven 依赖需要；可用内网源码归档/本地 Maven 缓存或镜像 | 运行 SAT 本身不需要网络 |

只需满足**所选分支**需要的依赖，不要把分支 3 的 JDK+Maven+Git 要求套到分支 1 或 2。无需 Python、Node、数据库、服务端或模型 API；Windows 主路径不需要 Git Bash，POSIX 路径在 Windows 上通过 Git Bash 运行，原生 Linux/macOS 需按第 12 节复核。

### 2.2 先做环境检查（可复制探测命令）

以下命令只做探测与报告（权限探测只在临时目录写一个探针文件并删除），不会安装软件或修改全局配置。Windows 使用 PowerShell，Git Bash/Linux/macOS 使用 POSIX 命令，不要混用。

**Windows PowerShell：**

```powershell
$ErrorActionPreference = 'Continue'
Write-Host ("OS: {0}" -f [System.Runtime.InteropServices.RuntimeInformation]::OSDescription)
Write-Host ("CPU: {0}" -f [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture)
Write-Host ("PowerShell: {0}" -f $PSVersionTable.PSVersion)
$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
Write-Host ("ElevatedAdmin: {0}" -f $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator))

$probe = Join-Path ([System.IO.Path]::GetTempPath()) ("sat-perm-" + [Guid]::NewGuid().ToString('N'))
try {
    [System.IO.File]::WriteAllText($probe, 'probe')
    Remove-Item -LiteralPath $probe -Force
    Write-Host 'TempWrite: OK'
} catch {
    Write-Host ("TempWrite: FAIL - {0}" -f $_.Exception.Message)
}

$toolPaths = @{}
foreach ($name in 'java.exe','javac.exe','jar.exe','mvn.cmd','git.exe') {
    $cmd = Get-Command $name -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd) {
        $toolPaths[$name] = $cmd.Source
        Write-Host ("{0}: {1}" -f $name, $cmd.Source)
    } else {
        Write-Host ("{0}: NOT FOUND" -f $name)
    }
}
if ($toolPaths.ContainsKey('java.exe')) { & $toolPaths['java.exe'] -version 2>&1 | Select-Object -First 3 }
if ($toolPaths.ContainsKey('javac.exe')) { & $toolPaths['javac.exe'] -version 2>&1 | Select-Object -First 2 }
if ($toolPaths.ContainsKey('jar.exe')) { & $toolPaths['jar.exe'] --version 2>&1 | Select-Object -First 2 }
if ($toolPaths.ContainsKey('mvn.cmd')) { & $toolPaths['mvn.cmd'] -v 2>&1 | Select-Object -First 4 }
if ($toolPaths.ContainsKey('git.exe')) { & $toolPaths['git.exe'] --version 2>&1 | Select-Object -First 2 }

Write-Host ("LocalPackageVars: SAT_RUNTIME_PACKAGE={0} SAT_PRECOMPILED_JAR={1} SAT_SOURCE_ARCHIVE={2}" -f [bool]$env:SAT_RUNTIME_PACKAGE, [bool]$env:SAT_PRECOMPILED_JAR, [bool]$env:SAT_SOURCE_ARCHIVE)
if ($env:SAT_RUNTIME_PACKAGE) {
    if (Test-Path -LiteralPath $env:SAT_RUNTIME_PACKAGE) {
        Get-FileHash -Algorithm SHA256 -LiteralPath $env:SAT_RUNTIME_PACKAGE | Select-Object Path, Hash
    } else {
        Write-Host 'SAT_RUNTIME_PACKAGE: NOT FOUND'
    }
}
if ($env:SAT_PRECOMPILED_JAR) {
    if (Test-Path -LiteralPath $env:SAT_PRECOMPILED_JAR) {
        Get-FileHash -Algorithm SHA256 -LiteralPath $env:SAT_PRECOMPILED_JAR | Select-Object Path, Hash
    } else {
        Write-Host 'SAT_PRECOMPILED_JAR: NOT FOUND'
    }
}

$candidate = if ($env:SAT_RUNTIME_PACKAGE -and (Test-Path -LiteralPath $env:SAT_RUNTIME_PACKAGE)) {
    '1-内置运行时免安装包（仍需核验架构/来源/SHA-256，并在全新目录实测）'
} elseif ($env:SAT_PRECOMPILED_JAR -and (Test-Path -LiteralPath $env:SAT_PRECOMPILED_JAR) -and $toolPaths.ContainsKey('java.exe')) {
    '2-预编译JAR+Java21运行环境（仍需核验版本/来源/SHA-256 与 Java 21+）'
} elseif ($toolPaths.ContainsKey('javac.exe') -and $toolPaths.ContainsKey('jar.exe') -and $toolPaths.ContainsKey('mvn.cmd')) {
    '3-JDK21+Maven源码构建'
} else {
    '依赖不足：见 2.3/2.4 补充用户级独立依赖或使用可信本地包/离线包'
}
Write-Host ("候选分支：{0}" -f $candidate)

try {
    $releaseResponse = Invoke-WebRequest -UseBasicParsing -Uri 'https://api.github.com/repos/seekeyl/seekey-agent-toolkit/releases' -Headers @{ 'User-Agent' = 'SAT-Deploy-Check' } -TimeoutSec 8
    $parsedReleases = $releaseResponse.Content | ConvertFrom-Json
    $releaseCount = if ($null -eq $parsedReleases) { 0 } else { @($parsedReleases).Count }
    Write-Host ("GitHub Releases 数量：{0}" -f $releaseCount)
} catch {
    Write-Host ("GitHub Releases 查询失败或离线：{0}（不能据此假定存在 Release）" -f $_.Exception.Message)
}
```

**POSIX（Git Bash / Linux / macOS）：**

```sh
set -u
printf 'OS: %s\n' "$(uname -s 2>/dev/null || echo unknown)"
printf 'Kernel: %s\n' "$(uname -r 2>/dev/null || echo unknown)"
printf 'CPU: %s\n' "$(uname -m 2>/dev/null || echo unknown)"
printf 'User: %s (uid=%s)\n' "$(id -un 2>/dev/null || echo unknown)" "$(id -u 2>/dev/null || echo unknown)"
if [ -w "${TMPDIR:-/tmp}" ] 2>/dev/null; then echo 'TempWrite: OK'; else echo 'TempWrite: FAIL'; fi

for tool in java javac jar mvn mvn.cmd git; do
  if command -v "$tool" >/dev/null 2>&1; then
    printf '%s: %s\n' "$tool" "$(command -v "$tool")"
  else
    printf '%s: NOT FOUND\n' "$tool"
  fi
done
command -v java >/dev/null 2>&1 && java -version 2>&1 | head -n 3
command -v javac >/dev/null 2>&1 && javac -version 2>&1 | head -n 2
command -v jar >/dev/null 2>&1 && jar --version 2>&1 | head -n 2
if command -v mvn.cmd >/dev/null 2>&1; then mvn.cmd -v 2>&1 | head -n 4; elif command -v mvn >/dev/null 2>&1; then mvn -v 2>&1 | head -n 4; fi
command -v git >/dev/null 2>&1 && git --version 2>&1 | head -n 2

printf 'LocalPackageVars: SAT_RUNTIME_PACKAGE=%s SAT_PRECOMPILED_JAR=%s SAT_SOURCE_ARCHIVE=%s\n' "${SAT_RUNTIME_PACKAGE:+set}" "${SAT_PRECOMPILED_JAR:+set}" "${SAT_SOURCE_ARCHIVE:+set}"
if [ -n "${SAT_RUNTIME_PACKAGE:-}" ]; then
  if [ -f "$SAT_RUNTIME_PACKAGE" ]; then
    if command -v sha256sum >/dev/null 2>&1; then sha256sum "$SAT_RUNTIME_PACKAGE"; elif command -v shasum >/dev/null 2>&1; then shasum -a 256 "$SAT_RUNTIME_PACKAGE"; else echo 'SAT_RUNTIME_PACKAGE: 无 sha256 工具'; fi
  else echo 'SAT_RUNTIME_PACKAGE: NOT FOUND'; fi
fi
if [ -n "${SAT_PRECOMPILED_JAR:-}" ]; then
  if [ -f "$SAT_PRECOMPILED_JAR" ]; then
    if command -v sha256sum >/dev/null 2>&1; then sha256sum "$SAT_PRECOMPILED_JAR"; elif command -v shasum >/dev/null 2>&1; then shasum -a 256 "$SAT_PRECOMPILED_JAR"; else echo 'SAT_PRECOMPILED_JAR: 无 sha256 工具'; fi
  else echo 'SAT_PRECOMPILED_JAR: NOT FOUND'; fi
fi

if [ -n "${SAT_RUNTIME_PACKAGE:-}" ] && [ -f "$SAT_RUNTIME_PACKAGE" ]; then
  BRANCH='1-内置运行时免安装包（仍需核验架构/来源/SHA-256，并在全新目录实测）'
elif [ -n "${SAT_PRECOMPILED_JAR:-}" ] && [ -f "$SAT_PRECOMPILED_JAR" ] && command -v java >/dev/null 2>&1; then
  BRANCH='2-预编译JAR+Java21运行环境（仍需核验版本/来源/SHA-256 与 Java 21+）'
elif command -v javac >/dev/null 2>&1 && command -v jar >/dev/null 2>&1 && { command -v mvn >/dev/null 2>&1 || command -v mvn.cmd >/dev/null 2>&1; }; then
  BRANCH='3-JDK21+Maven源码构建'
else
  BRANCH='依赖不足：见 2.3/2.4 补充用户级独立依赖或使用可信本地包/离线包'
fi
printf '候选分支：%s\n' "$BRANCH"

if command -v curl >/dev/null 2>&1; then
  releases_json=$(curl -fsSL --max-time 8 -H 'User-Agent: SAT-Deploy-Check' 'https://api.github.com/repos/seekeyl/seekey-agent-toolkit/releases' 2>/dev/null) || { releases_json=''; echo 'GitHub Releases 查询失败或离线（不能据此假定存在 Release）'; }
  if [ -n "$releases_json" ]; then printf 'GitHub Releases 数量：%s\n' "$(printf '%s' "$releases_json" | grep -c '"tag_name"' || true)"; fi
else
  echo 'GitHub Releases 查询跳过：没有 curl（不能据此假定存在 Release）'
fi
```

候选分支只是根据本机变量和工具存在性给出的提示：分支 1/2 仍需核验可信本地包/架构/版本/SHA-256 与 Java 版本（≥21），没有可信本地包时不能把分支 2 当作可用；最终分支和原因要写入报告。

### 2.3 缺少依赖时的处理（只影响当前会话，不改全局）

- **缺少 Java 21+ 或版本低于 21**：分支 1 不需要 Java；分支 2/3 才需要。优先将用户级独立 Java 解压到独立工具目录，不覆盖已有 JDK、不修改系统/用户级 `PATH` 或 `JAVA_HOME`，只在当前会话设置 `SAT_JAVA_HOME`/`JAVA_HOME` 并把其 `bin` 临时置于当前会话 `PATH` 前面；需要管理员权限安装前先向用户说明并取得确认。当前 PowerShell 会话示例（把 `<USER_LEVEL_JDK_DIR>` 换成实际用户级目录）：

  ```powershell
  $ToolRoot = Join-Path $env:USERPROFILE 'seekey-tools'
  $JdkHome = '<USER_LEVEL_JDK_DIR>'   # 例如 Join-Path $ToolRoot 'jdk-21'，必须是实际解压目录
  if (-not (Test-Path -LiteralPath (Join-Path $JdkHome 'bin\java.exe'))) { throw "Java 目录无效：$JdkHome" }
  $env:SAT_JAVA_HOME = $JdkHome
  $env:JAVA_HOME = $JdkHome
  $env:Path = "$JdkHome\bin;$env:Path"
  & (Join-Path $JdkHome 'bin\java.exe') -version
  # 仅分支 3 需要：& (Join-Path $JdkHome 'bin\javac.exe') -version
  ```

  POSIX 同理，仅当前 shell 生效：

  ```sh
  TOOL_ROOT="${XDG_DATA_HOME:-$HOME/.local/share}/seekey-tools"
  JDK_HOME="<USER_LEVEL_JDK_DIR>"   # 例如 $TOOL_ROOT/jdk-21，必须是实际解压目录
  export SAT_JAVA_HOME="$JDK_HOME"
  export JAVA_HOME="$JDK_HOME"
  export PATH="$JDK_HOME/bin:$PATH"
  java -version
  # 仅分支 3 需要：javac -version && jar --version
  ```

- **缺少 Maven（仅分支 3 需要）**：下载 Apache Maven 3.9+ 二进制包并解压到用户级独立目录；不需要写入 `PATH`，也不覆盖已有 Maven。`packaging/build-dist.ps1` 支持 `SAT_MVN` 指向 `mvn.cmd`，`packaging/build-dist.sh` 支持 `SAT_MVN` 指向 `mvn`：

  ```powershell
  $env:SAT_MVN = '<USER_LEVEL_MAVEN_DIR>\bin\mvn.cmd'   # 替换为用户级独立 Maven 的实际目录
  if (-not (Test-Path -LiteralPath $env:SAT_MVN)) { throw "SAT_MVN 不存在：$($env:SAT_MVN)" }
  & $env:SAT_MVN -v
  ```

  ```sh
  export SAT_MVN="<USER_LEVEL_MAVEN_DIR>/bin/mvn"
  "$SAT_MVN" -v
  ```

- **缺少 Git（分支 3 获取源码时）**：分支 1/2 不需要 Git。分支 3 可用第 3.1 节/第 4.1 节的公开源码归档下载（网络可用时）或可信本地/内网源码归档；归档不含 `.git`，无法用 git 回滚，但可正常构建与使用。需要升级/回滚时按第 11 节保留旧目录。离线且没有本地源码归档时停止并报告，不编造下载地址。
- **缺少 `jar` 工具**：分支 1/2 不需要；分支 3 的 `build-dist` 脚本需要完整 JDK 的 `jar` 生成 ZIP。`JAVA_HOME` 或临时 `PATH` 中的 `jar` 必须来自完整 JDK（不是只有 `java` 的 JRE）。
- **缺少 `jlink`**：跳过 jlink 步骤即可；分支 1 使用已有可信运行时包，分支 2/3 使用已有 Java 21+ 与 fat JAR。jlink 只能生成**当前操作系统与架构**的运行时，不能交叉生成其他平台运行时。
- **Maven 下载依赖失败或离线**：首次 `mvn package` 需要解析 Picocli、Jackson、CommonMark、JUnit 与 Maven 插件；见第 2.4 节的本地 Maven 缓存/内网镜像和离线处理。不要在错误信息或日志中保留代理密码/令牌；不要为了跳过失败而删除测试或伪造结果。无法解决时回退到可信本地免安装包/预编译 JAR，或停止报告缺失依赖。

### 2.4 部署分支、回退、离线包与 Maven 缓存/镜像

#### 官方 GitHub Release v1.0.0 资产（已发布，优先使用）

正式版本 `v1.0.0`（非预发布，Latest）：<https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0>

| 资产 | 适用平台/用途 | 直接下载 |
| --- | --- | --- |
| `seekey-agent-toolkit-1.0.0-windows-x64.zip` | Windows x64；便携 ZIP + 内置 Microsoft Build of OpenJDK 21.0.13.1 jlink 运行时，无需系统 Java | <https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/seekey-agent-toolkit-1.0.0-windows-x64.zip> |
| `seekey-agent-toolkit-1.0.0.zip` | 任意已安装 Java 21+ 的平台；便携 ZIP（含四个 Skill、文档、启动器、`LICENSE`） | <https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/seekey-agent-toolkit-1.0.0.zip> |
| `seekey-agent-toolkit-1.0.0.jar` | 只需 Java 21+ 的离线 fat JAR；仅 JAR 时按文件读取 Skill 需另取 `skills/` | <https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/seekey-agent-toolkit-1.0.0.jar> |
| `SHA256SUMS` | 上述三个资产的 SHA-256 清单 | <https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/SHA256SUMS> |

校验官方资产（先下载到空目录，不能只依赖文件名）：

```powershell
# PowerShell：在同一目录先下载四个资产，再逐个核对 SHA256SUMS
$Sum = Get-Content -LiteralPath .\SHA256SUMS
foreach ($line in $Sum) {
    if ($line -match '^([0-9a-fA-F]{64})\s+\*?(.+)$') {
        $expected = $Matches[1].ToLowerInvariant(); $name = $Matches[2].Trim()
        $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath (Join-Path $PWD $name)).Hash.ToLowerInvariant()
        if ($actual -ne $expected) { throw "SHA-256 不匹配：$name" }
        Write-Host "OK $name"
    }
}
```

```sh
# POSIX（Git Bash / Linux / macOS）：在同一目录下载四个资产后校验
sha256sum -c SHA256SUMS
# macOS 无 sha256sum 时：shasum -a 256 -c SHA256SUMS
```

任一资产缺失、下载失败或校验失败：不要解压/执行该资产，重新获取或回退分支 3/报告；不要修改 `SHA256SUMS`。官方包内根目录保留 `LICENSE`（Apache-2.0），fat JAR 的 `META-INF/` 保留依赖许可证/声明，Windows 包 `runtime/legal/` 保留 JDK 许可文件。

#### 分支 1：内置运行时免安装包（最优先）

1. 官方优先下载 Windows x64 运行时包并按上方 `SHA256SUMS` 校验；其他平台若没有官方运行时包，使用可信本地包（必须核对来源、版本 `1.0.0`、`LICENSE`、SHA-256）。官方运行时仅 Windows x64，其他 OS/架构不能使用该 ZIP 内的 `runtime/`。
2. 先核对 SHA-256（见下文“校验与失败处理”），再在全新目录解压，不覆盖已有安装目录。
3. 检查包内 `bin\sat.cmd` 或 `bin/sat`、`runtime/`、`skills/`、`LICENSE`，运行 `--version` 与 `project check` 自检；此分支不需要 Java、Maven、Git。
4. 包的运行时只支持其构建平台/架构；Linux/macOS 原生运行时未实测，官方不提供；这些平台使用分支 2/3。

#### 分支 2：预编译 fat JAR + 兼容 Java 21 运行环境

1. 从官方 Release 下载 `seekey-agent-toolkit-1.0.0.jar` 并按上方 `SHA256SUMS` 校验；或使用可信本地 JAR（核对来源/版本/SHA-256）。无校验或校验失败时本分支不可用，不得从陌生地址下载同名文件。
2. 运行 `java -version` 确认兼容 Java 21+（只需 `java`，不需要 `javac`/`jar`/`mvn`/Git）；最小启动验证：

   ```powershell
   # PowerShell：先激活当前会话的 Java 21+（如需要），再验证 JAR
   java -version
   java -jar '<PRECOMPILED_JAR>' --version
   ```

   ```sh
   # POSIX：同样只需 Java 21+
   java -version
   java -jar '<PRECOMPILED_JAR>' --version
   ```

3. 如 JAR 来自便携包并带有 `bin/sat.cmd`/`bin/sat`，也可用配套启动器验证；仅 JAR 时用 `java -jar`。
4. 需要宿主/模型按文件路径读取四个 `SKILL.md` 时，须另行从可信便携 ZIP 或源码归档取得 `skills/` 目录（并保留 `LICENSE`）；JAR 内置的 `skills/` 资源可供 `sat init` 模板使用，但不能假设 JAR 会自动把技能目录解压到文件系统。

#### 分支 3：JDK 21 + Maven 源码构建（最后回退）

1. 确认完整 JDK 21+（`java`、`javac`、`jar`）与 Maven 3.9+；Git 可选。
2. 获取公开源码：有 Git 用第 3.1/4.1 节命令；无 Git 时用公开源码归档 `https://github.com/seekeyl/seekey-agent-toolkit/archive/refs/heads/main.zip`（仅在网络可用时；离线/内网环境用可信本地源码归档或内网包）。归档不含 `.git`，升级/回滚见第 11 节。
3. 在 `sat-cli/` 子目录由脚本执行 Maven 测试与打包：Windows 用 `packaging\build-dist.ps1`，POSIX 用 `packaging/build-dist.sh`；不要直接跳过测试或根目录运行 `mvn package`。
4. 构建后核对 JAR/ZIP 路径、实际版本与 SHA-256，再运行启动器与最小示例验收。分支 3 才需要 Maven 依赖；首次构建需网络或第 2.4 节的 Maven 缓存/镜像。

#### 回退顺序与分支决策

- 固定顺序：先尝试**分支 1**（若存在可信匹配的运行时免安装包），失败/缺失/架构不符 → **分支 2**（若存在可信预编译 JAR 与 Java 21+），失败/缺失/Java 不兼容 → **分支 3**（完整 JDK 21+ + Maven 3.9+ 源码构建；Git 缺失用源码归档）。
- 缺少 Maven 或 Git 不是放弃分支 1/2 的理由；反之，只有 Java 而没有可信 JAR 也不能假装分支 2 可用。缺任何分支所需依赖时，优先补充用户级独立依赖或使用可信离线包；仍不满足则停止并如实报告缺失项。
- 不覆盖已有 JDK/Maven/工具环境，不擅改系统/用户级 `PATH`、`JAVA_HOME`、注册表或 shell profile；仅在当前会话设置 `SAT_JAVA_HOME`、`SAT_MVN`、`MAVEN_ARGS` 或临时 `PATH`。如需提权/系统级安装，先说明原因并取得用户确认。
- 选择结果与验证结果必须明确记录：OS/CPU 架构、工具及版本、选中的分支与原因、实际项目/启动器版本、可信包/Release 核对、SHA-256 结果、是否另行取得 `skills/`、实际退出码与未实测项。

#### 离线/内网包与校验失败处理

离线或内网部署时，先在联网/受控构建机（或管理员提供的内网发布系统）准备可信包：从公开源码构建并保留 `LICENSE`、`README.md`、`skills/`、`docs/`；如生成便携 ZIP/运行时 ZIP，保留完整产物和校验清单（POSIX `build-dist.sh` 在系统有 `sha256sum` 时会生成 `dist/SHA256SUMS`；PowerShell 下用 `Get-FileHash` 生成清单）。把可信包、校验清单和版本说明一起传入离线环境；**不要把 `tmp/` 作为唯一长期备份**，也不要把密钥/代理凭据写入包内。

校验示例（把尖括号占位符替换为实际可信包路径/可信清单中的 SHA-256；不要凭记忆填写）：

```powershell
$Actual = (Get-FileHash -Algorithm SHA256 -LiteralPath '<PACKAGE_FILE>').Hash.ToLowerInvariant()
$Expected = '<TRUSTED_SHA256_HEX>'
Write-Host ("Actual:   {0}" -f $Actual)
if ($Actual -ne $Expected.ToLowerInvariant()) { throw 'SHA-256 不匹配：停止，不要解压或执行该包' }
Write-Host 'SHA-256 校验通过'
```

```sh
if command -v sha256sum >/dev/null 2>&1; then ACTUAL=$(sha256sum '<PACKAGE_FILE>' | awk '{print $1}'); else ACTUAL=$(shasum -a 256 '<PACKAGE_FILE>' | awk '{print $1}'); fi
EXPECTED='<TRUSTED_SHA256_HEX>'
printf 'Actual: %s\n' "$ACTUAL"
[ "$ACTUAL" = "$EXPECTED" ] || { echo 'SHA-256 不匹配：停止，不要解压或执行该包' >&2; exit 1; }
echo 'SHA-256 校验通过'
```

- **校验失败**：立即停止该分支，不解压、不执行、不覆盖任何已有目录；记录期望/实际哈希（不要记录凭据）并重新获取可信包/清单，或回退下一分支。**无可信校验清单或无法核对来源**时，先记录“未验证”，向用户说明风险并取得同意后再决定是否仅在隔离目录做自检；不得把未校验包宣称为已验证。
- **内网离线包**：优先使用管理员发布的内网包/二进制仓库，记录来源与版本；可将官方 `v1.0.0` 四件套（三个二进制资产 + `SHA256SUMS`）连同来源说明同步到内网，离线部署仍须核对 SHA-256、版本与架构。不要编造 GitHub 资产名或下载地址；如未来发布新版本，按实际 Release 页面/API 核对资产名、版本与 SHA-256。
- **Maven 本地缓存**：在可联网机器上用隔离的本地仓库目录准备依赖缓存（不要覆盖已有 `~/.m2/repository`），例如当前会话设置 `MAVEN_ARGS` 后运行构建；把该目录只读复制到离线/内网机器，然后在当前会话使用 `MAVEN_ARGS` 指定本地仓库并加 `-o` 离线模式（Maven 3.9+ 脚本支持 `MAVEN_ARGS`，`packaging/build-dist.*` 会继承；若使用自定义包装器可设置 `SAT_MVN` 指向它）。示例（替换 `<MAVEN_REPO_DIR>`）：

  ```powershell
  $env:MAVEN_ARGS = '-o -Dmaven.repo.local=<MAVEN_REPO_DIR>'
  # 或指向内网镜像的 settings.xml：$env:MAVEN_ARGS = '-s <MAVEN_SETTINGS_XML>'
  ```

  ```sh
  export MAVEN_ARGS="-o -Dmaven.repo.local=<MAVEN_REPO_DIR>"
  # 或：export MAVEN_ARGS="-s <MAVEN_SETTINGS_XML>"
  ```

- **Maven 内网镜像**：在用户级独立 `settings.xml`（不要提交到仓库、不要写入明文凭据/代理密码）配置 `<localRepository>` 和 `<mirrors><mirror><mirrorOf>*</mirrorOf><url>https://maven.internal.example.invalid/repository/maven-public</url></mirror></mirrors>`（该 URL 只是 `.invalid` 占位，须替换为管理员提供的真实内网镜像地址），然后使用 `-s <MAVEN_SETTINGS_XML>`。如果缓存缺少依赖或镜像不可达，Maven 会失败；读取缺失的坐标/错误并报告，不删除测试、不跳过验证；必要时回退分支 1/2 或停止请求管理员补充离线缓存。
- **缺依赖/校验失败停止规则**：无法补齐所选分支必需的 JDK/Maven/Git/离线包且无可信替代分支时，停止并报告缺少的组件、已尝试分支、退出码/错误、是否需要提权；不要为了“跑通”修改全局环境、覆盖已有工具或降低验收标准。

## 3. Windows PowerShell 主路径（从公开源码构建）

> 本节是**分支 3**（完整 JDK 21+ + Maven 3.9+ 源码构建）的 Windows PowerShell 路径。已有可信本地运行时免安装包或预编译 fat JAR + Java 21+ 时，先按第 2.4 节分支 1/2 核验，不要重复构建；分支 3 才需要本节的 JDK 与 Maven。
>
> 以下所有命令都在 PowerShell 中执行；路径变量用引号/`-LiteralPath` 处理中文与空格。`$InstallRoot` 默认在用户目录下创建工具目录；**若只是验收/测试，请把它改为工作区 `tmp` 下的全新目录**，不要在本机真实部署。

### 3.1 设置变量并获取公开源码

```powershell
$ErrorActionPreference = 'Stop'

# 正式使用时保留默认值；测试/验收可在当前进程设置 $env:SAT_INSTALL_ROOT 指向工作区 tmp 下的全新目录
$InstallRoot = if ($env:SAT_INSTALL_ROOT) { $env:SAT_INSTALL_ROOT } else { Join-Path $env:USERPROFILE 'seekey-tools' }
$SatHome = Join-Path $InstallRoot 'seekey-agent-toolkit'
New-Item -ItemType Directory -Force -Path $InstallRoot | Out-Null

if (Test-Path -LiteralPath $SatHome) {
    throw "目标目录已存在：$SatHome。不要覆盖；升级或回滚见第 11 节，请换新目录。"
}

$git = Get-Command git.exe -ErrorAction SilentlyContinue
if ($git) {
    # Windows 若全局 core.autocrlf=true，普通 clone 会把测试/脚本检出为 CRLF，导致换行相关测试失败；
    # 这里只用命令级 -c 并在 SAT_HOME 仓库内设置本地 core.autocrlf=false，不修改全局 Git 配置。
    & $git.Source -c core.autocrlf=false clone https://github.com/seekeyl/seekey-agent-toolkit.git $SatHome
    if ($LASTEXITCODE -ne 0) { throw "git clone 失败，退出码 $LASTEXITCODE（不要绕过认证）" }
    & $git.Source -C $SatHome config core.autocrlf false
    if ($LASTEXITCODE -ne 0) { throw "设置 SAT_HOME 仓库本地 core.autocrlf 失败" }
} else {
    Write-Host '[sat] 未找到 git，使用公开归档下载 ...'
    $archiveZip = Join-Path $env:TEMP 'seekey-agent-toolkit-main.zip'
    $archiveTmp = Join-Path $env:TEMP ("sat-archive-" + [Guid]::NewGuid().ToString('N'))
    Invoke-WebRequest -Uri 'https://github.com/seekeyl/seekey-agent-toolkit/archive/refs/heads/main.zip' -OutFile $archiveZip
    New-Item -ItemType Directory -Force -Path $archiveTmp | Out-Null
    Expand-Archive -LiteralPath $archiveZip -DestinationPath $archiveTmp
    Move-Item -LiteralPath (Join-Path $archiveTmp 'seekey-agent-toolkit-main') -Destination $SatHome
    Remove-Item -LiteralPath $archiveTmp -Recurse -Force
    Remove-Item -LiteralPath $archiveZip -Force
}

if (-not (Test-Path -LiteralPath (Join-Path $SatHome 'LICENSE'))) { throw '源码缺少 LICENSE，停止' }
if (-not (Test-Path -LiteralPath (Join-Path $SatHome 'sat-cli\pom.xml'))) { throw '源码结构不符：缺少 sat-cli\pom.xml' }
Write-Host "SAT 源码已就绪：$SatHome"
```

### 3.2 构建 fat JAR 与便携 ZIP（正确子目录由脚本处理）

**不要**在仓库根目录直接运行 `mvn package`：根目录没有 `pom.xml`，`pom.xml` 在 `sat-cli/`，`packaging/build-dist.ps1` 会自动在 `sat-cli/` 执行 Maven 测试和打包。脚本只写 `$SatHome\dist\`、`$SatHome\tmp\dist-stage\`，不会写入业务项目或全局配置。

```powershell
# 若已在当前会话设置 SAT_MVN 则复用；否则使用 PATH 中的 mvn.cmd
if (-not $env:SAT_MVN) {
    $mvnCmd = Get-Command mvn.cmd -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $mvnCmd) { throw '未找到 mvn.cmd：按第 2.3 节设置 $env:SAT_MVN 后重试' }
    $env:SAT_MVN = $mvnCmd.Source
}
if (-not (Test-Path -LiteralPath $env:SAT_MVN)) { throw "SAT_MVN 无效：$($env:SAT_MVN)" }
& $env:SAT_MVN -v

$BuildScript = Join-Path $SatHome 'packaging\build-dist.ps1'
powershell -NoProfile -ExecutionPolicy Bypass -File $BuildScript
if ($LASTEXITCODE -ne 0) { throw "SAT 构建失败，退出码 $LASTEXITCODE" }

$Jar = Join-Path $SatHome 'dist\seekey-agent-toolkit-1.0.0.jar'
$Zip = Join-Path $SatHome 'dist\seekey-agent-toolkit-1.0.0.zip'
if (-not (Test-Path -LiteralPath $Jar)) { throw "未生成 fat JAR：$Jar" }
if (-not (Test-Path -LiteralPath $Zip)) { throw "未生成便携 ZIP：$Zip" }
Get-Item -LiteralPath $Jar, $Zip | Select-Object FullName, Length
Get-FileHash -Algorithm SHA256 -LiteralPath $Jar, $Zip | Select-Object Path, Hash
```

预期：命令最终退出码为 `0`；脚本输出包含 `[sat] running Maven tests and package ...`、`[sat] portable ZIP: ...`、`[sat] outputs: ...`。`mvn package` 会运行自动化测试（当前 24 个 JUnit 测试）并生成两个文件：

- `dist\seekey-agent-toolkit-1.0.0.jar`：离线可运行 fat JAR；
- `dist\seekey-agent-toolkit-1.0.0.zip`：便携 ZIP（包含 `bin/`、`lib/`、`skills/`、`adapters/`、`examples/`、`docs/`、`.sat/`、`README.md` 等）。

> `packaging/build-dist.ps1` 不生成 `dist\SHA256SUMS`（只有 POSIX 的 `build-dist.sh` 在系统有 `sha256sum` 时生成）；PowerShell 下请用上面的 `Get-FileHash` 记录校验值。

**手动 Maven 构建的正确子目录（仅在没有 PowerShell 打包脚本或需要单独测试时使用）：**

```powershell
$Mvn = if ($env:SAT_MVN) { $env:SAT_MVN } else { 'mvn.cmd' }
Push-Location (Join-Path $SatHome 'sat-cli')
try {
    & $Mvn -q package
    if ($LASTEXITCODE -ne 0) { throw "Maven 失败，退出码 $LASTEXITCODE" }
} finally {
    Pop-Location
}
# 此方式生成 sat-cli\target\seekey-agent-toolkit-1.0.0.jar；启动器也会查找它，
# 但不会生成 dist\ 下的便携 ZIP；完整交付仍建议使用 packaging\build-dist.ps1。
```

**可选的 Windows 最小运行时（需要完整 JDK 的 `jlink.exe`）：**

```powershell
$RuntimeScript = Join-Path $SatHome 'packaging\build-runtime.ps1'
powershell -NoProfile -ExecutionPolicy Bypass -File $RuntimeScript
if ($LASTEXITCODE -ne 0) { throw "jlink 运行时构建失败，退出码 $LASTEXITCODE" }
# 若打包需要包含 runtime\ 的 seekey-agent-toolkit-1.0.0-windows-x64.zip，再运行一次 build-dist.ps1
```

这会生成 `$SatHome\dist\win-runtime`（模块 `java.base,java.logging,java.xml`），随后重跑 `build-dist.ps1` 会额外生成 `dist\seekey-agent-toolkit-1.0.0-windows-x64.zip`。没有 `jlink` 时跳过本段，不影响 fat JAR 路径。

### 3.3 启动器：免 PATH 调用（不安装到 PATH）

```powershell
$Sat = Join-Path $SatHome 'bin\sat.cmd'
if (-not (Test-Path -LiteralPath $Sat)) { throw "启动器不存在：$Sat" }
& $Sat --version
& $Sat --help | Select-Object -First 12
```

- 当前仓库/便携目录中的启动器会优先使用包内 `runtime\bin\java.exe`（或 `dist\win-runtime\bin\java.exe`），其次 `SAT_JAVA_HOME`、`JAVA_HOME`、PATH 的 `java.exe`；不会修改环境变量。查找顺序见 `bin\sat.cmd`。
- 直接运行 fat JAR 的等效写法（不依赖启动器）：

  ```powershell
  & java -jar (Join-Path $SatHome 'dist\seekey-agent-toolkit-1.0.0.jar') --version
  ```

- 如果确实希望当前 PowerShell 会话简写为 `sat`，只定义会话级函数（关闭窗口即失效，不写入 profile）：

  ```powershell
  function sat { & (Join-Path $SatHome 'bin\sat.cmd') @args }
  # 之后可直接：sat -C $BizProject project check --json
  ```

- 在 `cmd.exe` 中调用（不要把目录写入系统 PATH）：

  ```bat
  set "SAT_HOME=C:\path\to\seekey-tools\seekey-agent-toolkit"
  "%SAT_HOME%\bin\sat.cmd" --version
  "%SAT_HOME%\bin\sat.cmd" -C "C:\path\to\my-project" project check --json
  ```

## 4. POSIX 路径（Git Bash / Linux / macOS）

> 本节是**分支 3**（完整 JDK 21+ + Maven 3.9+ 源码构建）的 POSIX 路径；已有可信本地运行时免安装包或预编译 fat JAR + Java 21+ 时，先按第 2.4 节分支 1/2 核验，不要重复构建。
>
> 本次已在 Windows Git Bash 实测 POSIX 路径；原生 Linux/macOS 尚未在本次验收中实测，命令只使用 POSIX `sh`、Git、`chmod` 等通用工具。

### 4.1 获取公开源码、构建与调用

```sh
set -eu

# 正式使用保留默认值；测试/验收可在当前 shell 设置 SAT_INSTALL_ROOT 指向工作区 tmp 下的全新目录
TOOLS_DIR="${SAT_INSTALL_ROOT:-${XDG_DATA_HOME:-$HOME/.local/share}/seekey-tools}"
SAT_HOME="$TOOLS_DIR/seekey-agent-toolkit"
mkdir -p "$TOOLS_DIR"

if [ -e "$SAT_HOME" ]; then
  echo "目标目录已存在：$SAT_HOME；不要覆盖，升级/回滚见第 11 节" >&2
  exit 1
fi

if command -v git >/dev/null 2>&1; then
  # 先进入工具根目录并用相对目标名 clone，避免 Git Bash 把 POSIX 绝对路径传给原生 git 时发生路径错位；
  # 命令级关闭 autocrlf，并在 SAT_HOME 仓库内设置本地配置（不修改全局 Git 配置）
  cd "$TOOLS_DIR"
  git -c core.autocrlf=false clone https://github.com/seekeyl/seekey-agent-toolkit.git seekey-agent-toolkit
  cd "$SAT_HOME"
  git config core.autocrlf false
else
  echo '[sat] 未找到 git，使用公开归档下载 ...'
  ARCHIVE="$TOOLS_DIR/seekey-agent-toolkit-main.zip"
  curl -fL -o "$ARCHIVE" https://github.com/seekeyl/seekey-agent-toolkit/archive/refs/heads/main.zip
  unzip -q "$ARCHIVE" -d "$TOOLS_DIR"
  mv "$TOOLS_DIR/seekey-agent-toolkit-main" "$SAT_HOME"
  rm -f "$ARCHIVE"
fi

[ -f "$SAT_HOME/LICENSE" ] || { echo '源码缺少 LICENSE，停止' >&2; exit 1; }
[ -f "$SAT_HOME/sat-cli/pom.xml" ] || { echo '源码结构不符：缺少 sat-cli/pom.xml' >&2; exit 1; }

chmod +x "$SAT_HOME/bin/sat" "$SAT_HOME/packaging/build-dist.sh" "$SAT_HOME/packaging/build-runtime.sh" 2>/dev/null || true
cd "$SAT_HOME"
SAT_MVN="${SAT_MVN:-mvn}" bash packaging/build-dist.sh
if [ ! -f "$SAT_HOME/dist/seekey-agent-toolkit-1.0.0.jar" ]; then
  echo '未生成 dist/seekey-agent-toolkit-1.0.0.jar' >&2
  exit 1
fi

SAT="$SAT_HOME/bin/sat"
# 在 Git Bash 下用 cygpath -m 将工作区路径转为 Windows 正斜杠形式，避免原生 Java 把 /d/... 误认成当前盘下的路径
satc() {
  ws="$1"; shift
  if command -v cygpath >/dev/null 2>&1; then ws="$(cygpath -m "$ws")"; fi
  "$SAT" -C "$ws" "$@"
}
"$SAT" --version
"$SAT" --help | sed -n '1,12p'
```

预期：`packaging/build-dist.sh` 退出码为 0，输出 `[sat] 已生成便携 ZIP：...` 等；首次 Maven 构建会运行测试并下载/解析依赖。没有 `mvn` 时按第 2.3 节设置 `SAT_MVN`（如 `SAT_MVN=/path/to/mvn bash packaging/build-dist.sh`）。**Windows 下如果跳过本文 clone 命令、直接用系统 Git 默认设置克隆，可能出现 CRLF 导致 Maven 测试换行断言失败**；本文的 clone 命令通过命令级 `core.autocrlf=false` 与 SAT_HOME 仓库本地配置避免该问题（只影响 `SAT_HOME/.git/config`，不改全局 Git 配置）。直接运行 fat JAR 的等效写法：

```sh
java -jar "$SAT_HOME/dist/seekey-agent-toolkit-1.0.0.jar" --version
```

POSIX 下 `bin/sat` 会按以下顺序找 Java：包内/源码 `runtime/bin/java`、`runtime/bin/java.exe`、`runtime/win-x64/bin/java.exe`、`dist/win-runtime/bin/java.exe`，其次 `SAT_JAVA_HOME`、`JAVA_HOME`、PATH 的 `java`。ZIP 解压后如果 `bin/sat` 没有执行位，使用 `chmod +x bin/sat` 或 `sh bin/sat`。

上面定义的 `satc` 是后续 POSIX 示例使用的调用函数：在 Git Bash 中它用 `cygpath -m` 把 `-C` 的工作区路径转成 `C:/...` 或 `D:/...` 形式，避免 Windows 原生 Java 把 `/d/...` 误读为当前盘根路径；在原生 Linux/macOS 上没有 `cygpath`，会直接透传 POSIX 路径。如果不用 `satc` 而手动执行 `bin/sat -C <路径>`，在 Git Bash 下请使用 `cygpath -m` 转换后的路径或相对路径。

**POSIX 可选运行时说明**：`packaging/build-runtime.sh` 会为当前系统生成最小运行时（Windows Git Bash 下是 `dist/win-runtime`，Linux/macOS 是对应的 `dist/runtime-<os>-<arch>`）；`build-dist.sh` 只会自动把 `dist/win-runtime` 打入 `windows-x64` ZIP。Linux/macOS 便携包默认仍依赖目标机 Java 21+，需要在目标系统另行复核运行时打包（本次未实测原生 Linux/macOS）。

## 5. 业务项目隔离与 `sat init`

### 5.1 选择并检查业务项目

`SAT_HOME` 只存放工具源码与构建产物；`BIZ_PROJECT` 是独立业务项目。调用 SAT 时始终显式传 `-C`，即使当前目录不是业务项目。

```powershell
# 示例：用户计划修改的业务项目；不要用 SAT_HOME，也不要用本仓库示例目录代替真实项目
$BizProject = 'C:\work\your-project'
if (-not (Test-Path -LiteralPath $BizProject -PathType Container)) { throw "业务项目不存在：$BizProject" }
if ((Resolve-Path -LiteralPath $BizProject).Path -eq (Resolve-Path -LiteralPath $SatHome).Path) {
    throw '不能把 SAT 源码/工具目录当作业务项目执行 init'
}
Get-ChildItem -LiteralPath $BizProject -Force | Select-Object Name, Mode
```

```sh
BIZ_PROJECT="/path/to/your-project"
[ -d "$BIZ_PROJECT" ] || { echo "业务项目不存在：$BIZ_PROJECT" >&2; exit 1; }
[ "$(cd "$BIZ_PROJECT" && pwd)" != "$(cd "$SAT_HOME" && pwd)" ] || { echo '不能把 SAT 工具目录当作业务项目执行 init' >&2; exit 1; }
```

如果业务项目已有 `.sat/config.yaml`、`docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/ARCHITECTURE.md` 等文件，**先阅读并确认**；不要手工覆盖。`sat init` 本身不覆盖，但初始化前的人工检查能避免误初始化不该改的目录。

### 5.2 幂等初始化

```powershell
& $Sat -C $BizProject init --name "我的项目" --java-package "com.example.demo" --json
if ($LASTEXITCODE -ne 0) { throw "init 失败，退出码 $LASTEXITCODE" }
```

```sh
# satc 由第 4.1 节定义（Git Bash 下自动转换 -C 路径）；单独的 shell 需先定义它
satc "$BIZ_PROJECT" init --name "我的项目" --java-package "com.example.demo" --json
```

`init` 只在目标目录新建缺失内容，**不覆盖已有文件**。首次初始化会创建 7 个文件与 7 个目录：

- 文件：`.sat/config.yaml`、`.sat/index.json`、`docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/ARCHITECTURE.md`、`docs/research/README.md`、`docs/decisions/README.md`；
- 目录：`.sat/`、`.sat/tasks/`、`.sat/evidence/`、`tmp/`、`docs/`、`docs/research/`、`docs/decisions/`。

预期摘要：`初始化完成：新建 7 个文件、7 个目录；已有内容未被覆盖。`；再次运行会保持原样并提示幂等。若目标已经有 `.sat/config.yaml`，新的 `--name`/`--java-package`/`--temp-dir` 不会写入旧配置，并会给出 `INIT_OPTIONS_IGNORED` 提示；要修改配置请人工确认后直接编辑 `.sat/config.yaml` 并重新运行 `project check`。

刚初始化的模板包含待填占位标记；**填写 `docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/ARCHITECTURE.md` 之前，`sat -C $BizProject project check --json` 退出码会是 1**（例如 `PLACEHOLDER`、`BASELINE_NOT_QUANTIFIED`），这是预期门禁，不是工具故障。按核心 Skill 完成文档后再检查。默认配置中基线超过 90 天会报错、证据超过 14 天会过期；未知基线写“待测”（日期也写“待测”），不要编造。

## 6. 三个核心 Skill 与统一入口接入

### 6.1 Skill 清单与独立命令

四个技能都是普通目录，每个包含 `SKILL.md`（YAML frontmatter：`name`/`description`）、模板、清单与实例；不需要任何宿主 SDK。

| Skill | 目录（相对 `SAT_HOME`） | 维护对象 | 可独立运行的检查命令 |
| --- | --- | --- | --- |
| `design-principles` | `skills/design-principles/SKILL.md` | `docs/PRINCIPLES.md`（`P1` 等原则、取舍依据、代价、边界） | `<SAT> -C <项目> principles check --json` |
| `project-goals` | `skills/project-goals/SKILL.md` | `docs/GOALS.md`（`G1` 等指标、基线/日期、目标值、护栏） | `<SAT> -C <项目> goals check --json` |
| `empirical-research` | `skills/empirical-research/SKILL.md` | `docs/research/R-*.md`（假设、可证伪实验、证据、结论四选一） | `<SAT> -C <项目> research new/audit --json` |
| `seekey-agent-toolkit`（统一入口） | `skills/seekey-agent-toolkit/SKILL.md` | 按需路由 `init`/`analyze`/`research`/`develop`/`review`/`learn` 六流程，协调以上三个核心技能 | 不新增命令；通过 `next/context/step submit/verify` 工作 |

在线位置（`main` 分支；raw 把 `blob/` 换为 `raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/`）：

- <https://github.com/seekeyl/seekey-agent-toolkit/blob/main/skills/design-principles/SKILL.md>
- <https://github.com/seekeyl/seekey-agent-toolkit/blob/main/skills/project-goals/SKILL.md>
- <https://github.com/seekeyl/seekey-agent-toolkit/blob/main/skills/empirical-research/SKILL.md>
- <https://github.com/seekeyl/seekey-agent-toolkit/blob/main/skills/seekey-agent-toolkit/SKILL.md>

使用顺序：需要完整开发流程时先读统一入口 `skills/seekey-agent-toolkit/SKILL.md`，只按当前触发信号读取一个 `references/<flow>.md`；只维护原则/目标/研究时可直接加载对应核心 Skill。不要一次加载全部流程。

### 6.2 Orca / Astra 接入（会话级，不改全局配置）

Orca/Astra 的 UI/技能自动发现入口随版本而异，本文**不假设**其私有 API，也不在本次验收中做宿主端实测。可靠做法是把 SAT 作为独立工具目录，通过当前会话/项目工作区的提示词或项目级技能路径让智能体读取：

1. 在 Orca/Astra 中打开业务项目会话（不要把 SAT 源码目录当作业务项目）。
2. 若宿主支持项目/会话级技能目录，只把 `<SAT_HOME>\skills`（或 `<SAT_HOME>/skills`）作为会话级来源；不要改用户全局技能目录或全局设置。
3. 若不支持自动发现，直接在当前会话首条消息粘贴下面的显式路径提示（把尖括号占位替换成真实绝对路径）：

```text
你正在使用 Seekey Agent Toolkit（SAT），工具目录为 <SAT_HOME>（只读工具和技能，不在此运行 init），业务项目为 <BIZ_PROJECT>（只读写该目录及其 .sat/、tmp/）。
先读取 <SAT_HOME>/skills/seekey-agent-toolkit/SKILL.md，只按需加载 references/ 中当前流程的一个文件，以及需要的核心技能（<SAT_HOME>/skills/design-principles/SKILL.md、<SAT_HOME>/skills/project-goals/SKILL.md、<SAT_HOME>/skills/empirical-research/SKILL.md）。
Windows PowerShell 启动器为 <SAT_HOME>\bin\sat.cmd，POSIX 为 <SAT_HOME>/bin/sat；所有命令都带 -C "<BIZ_PROJECT>"，不修改 PATH 或全局配置。
每一步只处理 sat next 返回的一个步骤：先 sat resume --json（已有任务）/ sat next --json / sat context --json，真实执行并保存证据到工作区 tmp/ 或 .sat/，写 tmp/result.json 后运行 sat step submit --file tmp/result.json --json；失败按退出码与 errors[].code 停止并报告。人工验收项必须由人工批准，不得代签；最后运行 sat verify --json。
```

多智能体时，协调者、执行者、人工负责人分别参考 `<SAT_HOME>/adapters/orca.md` 与 `adapters/prompts/`（`coordinator.md`、`worker.md`、`single-agent.md`、`human-reviewer.md`）；交接只传 `resume/next/context/verify` 的 JSON 结果，不依赖聊天历史。上述 Orca 提示词流程本次未在 Orca 宿主端单独实测；CLI 与文件读取已验证。

### 6.3 OMP 接入

- 如果当前 OMP 会话已经加载了 SAT 的 skills，可直接引用 `skill://seekey-agent-toolkit`、`skill://design-principles`、`skill://project-goals`、`skill://empirical-research`（按需读取对应目录下文件时使用 `skill://<name>/<path>`）。
- **不要假设技能已经加载**：未通过项目级配置或会话加载时 `skill://` 可能不可用；此时必须用显式绝对路径读取 `SKILL.md`（见 6.4）。不要修改 OMP 的用户级全局配置来注册这些技能；使用项目级配置或会话提示显式引用 `<SAT_HOME>/skills`。
- 一个可直接使用的 OMP 提示开头：

```text
请读取 <SAT_HOME>/skills/seekey-agent-toolkit/SKILL.md（若当前环境已加载，可用 skill://seekey-agent-toolkit；否则按此绝对路径读取），再按需读取 references/<flow>.md 和三个核心 SKILL.md。
业务项目：<BIZ_PROJECT>；启动器：<SAT_HOME>\bin\sat.cmd（PowerShell）或 <SAT_HOME>/bin/sat（POSIX）。所有 SAT 命令显式使用 -C，不修改全局配置，按退出码 0/1/2/3/4 决策；人工项不得代签。
```

### 6.4 通用显式路径方式（任何模型/宿主都可用）

不需要宿主支持技能发现：把 `SKILL.md` 的绝对路径交给模型读取即可。

```powershell
$SkillRoot = Join-Path $SatHome 'skills'
Get-ChildItem -LiteralPath $SkillRoot -Directory | Select-Object Name
# 例如让模型读取（而不是复制到全局）：$SkillRoot\design-principles\SKILL.md
```

```sh
SKILL_ROOT="$SAT_HOME/skills"
ls -1 "$SKILL_ROOT"
# 读取统一入口：sed -n '1,80p' "$SKILL_ROOT/seekey-agent-toolkit/SKILL.md"
```

独立使用三个核心技能的最小方式（不创建任务也能检查）：

```powershell
& $Sat -C $BizProject principles check --json
& $Sat -C $BizProject goals check --json
& $Sat -C $BizProject research audit --json
```

若某宿主强制要求把技能复制进项目目录，只在用户同意后复制四个技能目录到业务项目的**项目级**目录并保留原 LICENSE 与来源说明；不要覆盖项目已有文件，不要改动全局目录，也不要提交凭据。更推荐让宿主直接从 `SAT_HOME/skills` 显式路径读取。

## 7. 最小示例（Windows PowerShell 主路径）：从 init 到 verify

下面是一份完全可执行的示例：在隔离的全新示例项目中初始化，写入最小有效文档，创建 L2 任务，提交三步证据并验收。**不要对真实业务项目执行会覆盖文档的本段；只在全新 `DEMO` 目录或工作区 `tmp\ai-deploy-...` 测试目录中执行。**

前提：已按第 3 节完成构建，当前 PowerShell 中已有 `$SatHome` 与 `$Sat` 变量；若在新窗口执行，先重新定义：

```powershell
# 复用的工具根目录：优先当前会话变量，其次 SAT_INSTALL_ROOT，最后默认用户目录
if (-not $InstallRoot) {
    $InstallRoot = if ($env:SAT_INSTALL_ROOT) { $env:SAT_INSTALL_ROOT } else { Join-Path $env:USERPROFILE 'seekey-tools' }
}
$SatHome = Join-Path $InstallRoot 'seekey-agent-toolkit'
$Sat = Join-Path $SatHome 'bin\sat.cmd'
if (-not (Test-Path -LiteralPath $Sat)) { throw "未找到启动器：$Sat" }

# 正式示例路径：$InstallRoot\sat-demo-project；验收/测试时把 $InstallRoot 或 SAT_INSTALL_ROOT 指向工作区 tmp 下的全新目录
$Demo = Join-Path $InstallRoot 'sat-demo-project'
if (Test-Path -LiteralPath $Demo) { throw "示例目录已存在：$Demo；请换全新目录，不要覆盖" }
New-Item -ItemType Directory -Force -Path $Demo | Out-Null
```

### 7.1 `init` 并填写最小有效文档

```powershell
& $Sat -C $Demo init --name "SAT 最小示例" --java-package "com.example.demo" --json
if ($LASTEXITCODE -ne 0) { throw "init 失败，退出码 $LASTEXITCODE" }

$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
function Write-Utf8NoBom([string]$Path, [string]$Text) {
    [System.IO.File]::WriteAllText($Path, $Text, $Utf8NoBom)
}

Write-Utf8NoBom (Join-Path $Demo 'docs\PRINCIPLES.md') @'
# 设计原则

## P1 证据先于完成

- 原则: 没有可复验证据，不得把步骤或任务标记为完成。
- 取舍依据: 防止把小模型表面完成误判为真实完成（服务 G1）。
- 代价: 需要保存真实输出并等待验收，交付速度变慢。
- 适用边界: 适用于会改变代码、文档或配置的任务。
- 状态: active
- 关联目标: G1
'@

Write-Utf8NoBom (Join-Path $Demo 'docs\GOALS.md') @'
# 项目目标

## G1 最小示例可离线验证

- 指标: 隔离目录中的最小示例验收通过率
- 基线: 待测
- 基线实测日期: 待测
- 目标值: 100% 验收项通过
- 目标日期: 2035-12-31
- 护栏: 不删除失败样例；不修改业务项目外文件；不修改全局配置
- 度量方式: 运行 SAT 最小示例并保存命令输出与退出码
- 状态: active
'@

Write-Utf8NoBom (Join-Path $Demo 'docs\ARCHITECTURE.md') @'
# 最小示例架构说明

## 概览

最小示例项目只包含本地文档与 SAT 状态目录，用于验证从初始化到任务验收的完整流程。

## 组件

- docs 目录：保存设计原则、项目目标、架构说明与决策记录。
- .sat 目录：保存配置、任务、索引与持久证据。
- tmp 目录：保存临时结果与真实命令输出。

## 数据与持久化

所有状态使用工作区内相对路径，复制项目目录后可运行 sat resume 恢复。

## 决策记录

暂无独立 ADR；本示例遵循 P1 与 G1。
'@

& $Sat -C $Demo project check --json
if ($LASTEXITCODE -ne 0) { throw "project check 失败，退出码 $LASTEXITCODE" }
```

预期：`init` 成功创建 7 个文件和 7 个目录；替换文档后 `project check --json` 返回 `ok: true`、退出码 0。因为 G1 的基线写的是“待测”，可能看到 `BASELINE_PENDING` 提示；**提示不是错误**。如果出现 `PLACEHOLDER`、`REF_UNKNOWN` 或字段缺失错误，按错误路径修复文档，不要删除校验。

### 7.2 创建 L2 任务并取得唯一下一步

```powershell
& $Sat -C $Demo task create --title "验证最小示例链路" --level L2 --goal G1 --accept "示例说明已同步" --json
if ($LASTEXITCODE -ne 0) { throw "task create 失败，退出码 $LASTEXITCODE" }

& $Sat -C $Demo next --json
if ($LASTEXITCODE -ne 0) { throw "next 失败，退出码 $LASTEXITCODE" }

& $Sat -C $Demo context --json --max-chars 2000
if ($LASTEXITCODE -ne 0) { throw "context 失败，退出码 $LASTEXITCODE" }
```

预期：`task create` 的 `data.id` 为 `T-0001`，`data.plan.steps` 有 3 个步骤（`S1` 定位与影响分析、`S2` 实施与验证、`S3` 验收与交付）；`next` 的 `data.state` 为 `ready`、当前步骤为 `S1`；`context` 返回当前步骤、验收项、硬约束、结果 JSON 模板，且不超过 2000 字符预算。

### 7.3 提交 S1（分析步骤）与 S2（真实运行验证）

```powershell
Write-Utf8NoBom (Join-Path $Demo 'tmp\analysis.md') @'
# 影响分析

- 现状：示例项目只有文档与状态目录。
- 影响范围：仅新增最小说明，不改动业务代码。
- 实施步骤：初始化 -> 记录分析 -> 运行启动器版本验证 -> 验收。
- 风险与回退：不修改业务项目外文件；失败时停止并按退出码修复。
'@

Write-Utf8NoBom (Join-Path $Demo 'tmp\result.json') @'
{
  "taskId": "T-0001",
  "stepId": "S1",
  "status": "done",
  "summary": "完成现状、影响与风险分析。",
  "evidence": [
    {
      "id": "E1",
      "type": "file",
      "path": "tmp/analysis.md",
      "summary": "定位与影响分析记录"
    }
  ],
  "acceptance": [
    {"acceptanceId": "S1-A1", "status": "pass", "evidenceIds": ["E1"], "note": "包含现状、影响范围、实施步骤与风险"},
    {"acceptanceId": "S1-A2", "status": "pass", "evidenceIds": ["E1"], "note": "方案对齐 G1 与 P1"}
  ]
}
'@

& $Sat -C $Demo step submit --file tmp/result.json --json
if ($LASTEXITCODE -ne 0) { throw "S1 提交失败，退出码 $LASTEXITCODE" }
& $Sat -C $Demo next --json
if ($LASTEXITCODE -ne 0) { throw "next(S2) 失败，退出码 $LASTEXITCODE" }

# 真实运行启动器并把输出写入工作区日志（记录真实退出码）
$VersionOut = & $Sat --version 2>&1
$VersionExit = $LASTEXITCODE
if ($VersionExit -ne 0) { throw "sat --version 失败，退出码 $VersionExit" }
$LogText = "command: sat --version`nexit=$VersionExit`n$($VersionOut -join "`n")`n"
Write-Utf8NoBom (Join-Path $Demo 'tmp\check.log') $LogText

Write-Utf8NoBom (Join-Path $Demo 'tmp\result.json') @'
{
  "taskId": "T-0001",
  "stepId": "S2",
  "status": "done",
  "summary": "验证启动器可执行并保存真实版本输出。",
  "evidence": [
    {
      "id": "E1",
      "type": "command",
      "command": "sat --version",
      "exitCode": 0,
      "summary": "启动器版本命令实际通过",
      "path": "tmp/check.log"
    }
  ],
  "acceptance": [
    {"acceptanceId": "S2-A1", "status": "pass", "evidenceIds": ["E1"], "note": "仅验证启动器，不修改业务文件"},
    {"acceptanceId": "S2-A2", "status": "pass", "evidenceIds": ["E1"], "note": "命令退出码为 0 且日志已保存"}
  ]
}
'@

& $Sat -C $Demo step submit --file tmp/result.json --json
if ($LASTEXITCODE -ne 0) { throw "S2 提交失败，退出码 $LASTEXITCODE" }
```

预期：两次 `step submit` 均退出码 0；S1 的 `tmp/analysis.md` 被复制到 `.sat/evidence/T-0001/S1/`，S2 的 `tmp/check.log` 被复制到 `.sat/evidence/T-0001/S2/` 并写入 SHA-256 与时间元数据。若 `step submit` 退出码为 1，读取 JSON 的 `errors[].code`（如 `EVIDENCE_MISSING`、`ACCEPTANCE_MISSING`）并修正证据/验收映射，不要修改 `.sat/tasks/*.json` 绕过。

### 7.4 提交最终验收并运行 `acceptance check` / `verify`

```powershell
Write-Utf8NoBom (Join-Path $Demo 'tmp\result.json') @'
{
  "taskId": "T-0001",
  "stepId": "S3",
  "status": "done",
  "summary": "完成最小示例验收与交付说明。",
  "evidence": [
    {
      "id": "E1",
      "type": "note",
      "summary": "最小示例验收摘要",
      "content": "已完成 init、文档检查、L2 任务的 S1/S2 步骤提交与 S3 验收；证据与日志保存在工作区 .sat/evidence 与 tmp/。"
    }
  ],
  "acceptance": [
    {"acceptanceId": "AC-1", "status": "pass", "evidenceIds": ["E1"], "note": "交付内容符合任务描述"},
    {"acceptanceId": "AC-2", "status": "pass", "evidenceIds": ["E1"], "note": "示例说明已同步"}
  ]
}
'@

& $Sat -C $Demo step submit --file tmp/result.json --json
if ($LASTEXITCODE -ne 0) { throw "S3 提交失败，退出码 $LASTEXITCODE" }
& $Sat -C $Demo acceptance check --json
if ($LASTEXITCODE -ne 0) { throw "acceptance check 失败，退出码 $LASTEXITCODE" }
& $Sat -C $Demo verify --json
if ($LASTEXITCODE -ne 0) { throw "verify 失败，退出码 $LASTEXITCODE" }
```

预期：三次 `step submit` 与 `acceptance check`、`verify` 全部退出码 0；`verify` 的 JSON 顶层 `ok` 为 `true`，摘要表示项目检查、证据复验与任务验收全部通过（任务 `T-0001`）。`acceptance check`/`verify` 每次都会重新读取并校验持久化证据；之后即使删除或篡改 `.sat/evidence`、或让证据过期，再次 `verify` 也会失败（退出码 1，如 `EVIDENCE_MISSING`、`EVIDENCE_HASH_MISMATCH`、`EVIDENCE_EXPIRED`、`TASK_FALSE_COMPLETION`）。

## 8. 最小示例（POSIX 路径）

前提：已按第 4 节完成 POSIX 构建，且当前 shell 中 `SAT_HOME` 指向已构建目录；`INSTALL_ROOT` 建议设为工作区 `tmp` 下全新目录（不要把 `DEMO` 指向真实业务项目）。以下命令与第 7 节做同样的事。

```sh
set -eu
: "${SAT_HOME:?请先设置 SAT_HOME 指向已构建的 SAT 目录}"
SAT="$SAT_HOME/bin/sat"
[ -x "$SAT" ] || { echo "启动器不可执行：$SAT" >&2; exit 1; }
satc() {
  ws="$1"; shift
  if command -v cygpath >/dev/null 2>&1; then ws="$(cygpath -m "$ws")"; fi
  "$SAT" -C "$ws" "$@"
}

INSTALL_ROOT="${INSTALL_ROOT:-${SAT_INSTALL_ROOT:-${XDG_DATA_HOME:-$HOME/.local/share}/seekey-tools}}"
DEMO="$INSTALL_ROOT/sat-demo-project"
if [ -e "$DEMO" ]; then
  echo "示例目录已存在：$DEMO；请换全新目录，不要覆盖" >&2
  exit 1
fi
mkdir -p "$DEMO"

satc "$DEMO" init --name "SAT 最小示例" --java-package "com.example.demo" --json

cat > "$DEMO/docs/PRINCIPLES.md" <<'EOF'
# 设计原则

## P1 证据先于完成

- 原则: 没有可复验证据，不得把步骤或任务标记为完成。
- 取舍依据: 防止把小模型表面完成误判为真实完成（服务 G1）。
- 代价: 需要保存真实输出并等待验收，交付速度变慢。
- 适用边界: 适用于会改变代码、文档或配置的任务。
- 状态: active
- 关联目标: G1
EOF

cat > "$DEMO/docs/GOALS.md" <<'EOF'
# 项目目标

## G1 最小示例可离线验证

- 指标: 隔离目录中的最小示例验收通过率
- 基线: 待测
- 基线实测日期: 待测
- 目标值: 100% 验收项通过
- 目标日期: 2035-12-31
- 护栏: 不删除失败样例；不修改业务项目外文件；不修改全局配置
- 度量方式: 运行 SAT 最小示例并保存命令输出与退出码
- 状态: active
EOF

cat > "$DEMO/docs/ARCHITECTURE.md" <<'EOF'
# 最小示例架构说明

## 概览

最小示例项目只包含本地文档与 SAT 状态目录，用于验证从初始化到任务验收的完整流程。

## 组件

- docs 目录：保存设计原则、项目目标、架构说明与决策记录。
- .sat 目录：保存配置、任务、索引与持久证据。
- tmp 目录：保存临时结果与真实命令输出。

## 数据与持久化

所有状态使用工作区内相对路径，复制项目目录后可运行 sat resume 恢复。

## 决策记录

暂无独立 ADR；本示例遵循 P1 与 G1。
EOF

satc "$DEMO" project check --json

satc "$DEMO" task create --title "验证最小示例链路" --level L2 --goal G1 --accept "示例说明已同步" --json
satc "$DEMO" next --json
satc "$DEMO" context --json --max-chars 2000

cat > "$DEMO/tmp/analysis.md" <<'EOF'
# 影响分析

- 现状：示例项目只有文档与状态目录。
- 影响范围：仅新增最小说明，不改动业务代码。
- 实施步骤：初始化 -> 记录分析 -> 运行启动器版本验证 -> 验收。
- 风险与回退：不修改业务项目外文件；失败时停止并按退出码修复。
EOF

cat > "$DEMO/tmp/result.json" <<'EOF'
{
  "taskId": "T-0001",
  "stepId": "S1",
  "status": "done",
  "summary": "完成现状、影响与风险分析。",
  "evidence": [
    {
      "id": "E1",
      "type": "file",
      "path": "tmp/analysis.md",
      "summary": "定位与影响分析记录"
    }
  ],
  "acceptance": [
    {"acceptanceId": "S1-A1", "status": "pass", "evidenceIds": ["E1"], "note": "包含现状、影响范围、实施步骤与风险"},
    {"acceptanceId": "S1-A2", "status": "pass", "evidenceIds": ["E1"], "note": "方案对齐 G1 与 P1"}
  ]
}
EOF
satc "$DEMO" step submit --file tmp/result.json --json
satc "$DEMO" next --json

"$SAT" --version > "$DEMO/tmp/check.log" 2>&1
printf '\nexit=0\n' >> "$DEMO/tmp/check.log"

cat > "$DEMO/tmp/result.json" <<'EOF'
{
  "taskId": "T-0001",
  "stepId": "S2",
  "status": "done",
  "summary": "验证启动器可执行并保存真实版本输出。",
  "evidence": [
    {
      "id": "E1",
      "type": "command",
      "command": "sat --version",
      "exitCode": 0,
      "summary": "启动器版本命令实际通过",
      "path": "tmp/check.log"
    }
  ],
  "acceptance": [
    {"acceptanceId": "S2-A1", "status": "pass", "evidenceIds": ["E1"], "note": "仅验证启动器，不修改业务文件"},
    {"acceptanceId": "S2-A2", "status": "pass", "evidenceIds": ["E1"], "note": "命令退出码为 0 且日志已保存"}
  ]
}
EOF
satc "$DEMO" step submit --file tmp/result.json --json

cat > "$DEMO/tmp/result.json" <<'EOF'
{
  "taskId": "T-0001",
  "stepId": "S3",
  "status": "done",
  "summary": "完成最小示例验收与交付说明。",
  "evidence": [
    {
      "id": "E1",
      "type": "note",
      "summary": "最小示例验收摘要",
      "content": "已完成 init、文档检查、L2 任务的 S1/S2 步骤提交与 S3 验收；证据与日志保存在工作区 .sat/evidence 与 tmp/。"
    }
  ],
  "acceptance": [
    {"acceptanceId": "AC-1", "status": "pass", "evidenceIds": ["E1"], "note": "交付内容符合任务描述"},
    {"acceptanceId": "AC-2", "status": "pass", "evidenceIds": ["E1"], "note": "示例说明已同步"}
  ]
}
EOF
satc "$DEMO" step submit --file tmp/result.json --json
satc "$DEMO" acceptance check --json
satc "$DEMO" verify --json
```

预期与第 7 节相同：退出码均为 0；若脚本因 `set -e` 提前结束，查看最后一条 JSON 的 `errors[].code` 并修复，不要跳过命令。

## 9. 预期输出、退出码与失败处理

### 9.1 退出码

| 退出码 | 含义 | 智能体动作 |
| --- | --- | --- |
| 0 | 成功/检查通过/步骤推进/任务完成 | 继续下一步或回报 |
| 1 | 校验或门禁失败：文档错误、占位符、无效引用、索引/任务无效、证据缺失/失败/过期/篡改、验收未通过 | 读取 JSON `errors[].code` 与 `path`/`hint`，修正后重试；不要删校验或改状态文件 |
| 2 | 用法或配置错误：参数错误、`.sat/config.yaml` 非法、路径参数危险、`--file` 不存在或越界 | 修正命令行或配置；不要绕过路径校验 |
| 3 | 状态前置条件或等待人工：未初始化、无活动任务、活动任务冲突、步骤阻塞、等待人工批准、任务已完成无下一步 | 停止自动重试；转协调者或人工负责人处理 |
| 4 | 内部/启动器错误：缺 fat JAR（启动器退出 4）、磁盘/权限等意外错误 | 检查构建产物与文件权限；必要时设置 `SAT_DEBUG=1` 后重试并报告 |

所有命令支持 `--json`；`--json` 时 stdout 是纯 JSON 信封：`ok`、`command`、`exitCode`、`summary`、`data`、`errors`、`warnings`。错误元素含 `code`、`path`、`message`，常见还含 `hint`。

### 9.2 常见失败与处理

| 现象/错误 | 原因 | 处理 |
| --- | --- | --- |
| `未找到 seekey-agent-toolkit-1.0.0.jar` / `fat JAR not found` | 未构建或目录结构不对 | 回到第 3.2/4.1 节在源码中构建；确认 `dist\` 或 `sat-cli\target\` 下有 JAR；不要手建空 JAR |
| `未找到 mvn` / `jar tool not found` | 缺少 Maven/JDK 工具或未设置会话变量（仅分支 3 源码构建需要） | 按 2.3 仅设置当前会话 `SAT_MVN`/`SAT_JAVA_HOME`；不要修改全局 PATH；优先回退分支 1/2 |
| `java` 缺失或版本低于 21 | 分支 2/3 需要 Java 21+；分支 1 不需要 | 使用用户级独立 Java 并通过当前会话变量激活（见 2.3）；不要覆盖已有 JDK/修改全局 `PATH`/`JAVA_HOME`；无法补齐时使用可信运行时包或停止 |
| 可信本地包/内网包 SHA-256 不匹配或无法校验 | 下载/传输损坏、来源不可信、清单缺失 | 立即停止该分支，不解压/执行/覆盖；核对可信清单并重新获取正确包，或回退下一分支并报告 expected/actual 哈希（见 2.4） |
| 无法下载官方 Release 资产 / 资产缺失或校验失败 | 网络、代理、镜像或下载损坏；不得假定存在未列出的资产 | 核对 <https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0> 与 `SHA256SUMS`；失败时不要解压/执行，重新获取或回退分支 3（公开源码/内网源码归档构建）或报告 |
| 离线且无本地包或 Maven 缓存/镜像 | 无法解析依赖或获取源码 | 优先使用可信本地/内网免安装包或预编译 JAR；分支 3 使用本地源码归档与 `MAVEN_ARGS` 本地缓存/镜像；仍缺失则报告缺项并停止 |
| `git clone` 提示目录已存在 | 目标目录已存在 | 不要覆盖；用新目录，或按第 11 节升级/回滚 |
| Maven 构建失败（依赖下载/网络） | 首次需解析 Maven 依赖，网络或仓库不可用 | 检查网络/代理或准备本地 Maven 仓库；不要删除测试或伪造验证；记录失败退出码并报告 |
| `project check` 退出 1，错误 `PLACEHOLDER`/`FIELD_MISSING`/`REF_UNKNOWN` | 模板占位未填、字段缺失或引用不存在的 P/G/R/ADR | 按对应 Skill 填写并保持引用真实；不要保留未替换模板 |
| `BASELINE_PENDING` 提示 | 目标基线或日期写“待测” | 这是提示不是失败；实测后再更新基线与日期，不得编造 |
| `BASELINE_EXPIRED` 或证据 `EVIDENCE_EXPIRED` | 基线超过 `baselineMaxAgeDays`（默认 90 天）或证据超过 `evidenceMaxAgeDays`（默认 14 天） | 重新实测并更新日期；证据过期需重新运行真实命令并提交新的结果 |
| `step submit` 退出 1 且 `EVIDENCE_MISSING`/`ACCEPTANCE_MISSING`/`EVIDENCE_FAILED` | 证据文件不存在、为空、退出码非 0、引用 id 未提交或验收项未覆盖 | 真实运行命令保存输出，修正 `tmp/result.json` 的 evidence 与 acceptance 映射；不要手改 `.sat/tasks/` |
| `step submit` 退出 3 且任务 `awaiting_human` | L4/L5 或 `--human-accept` 的人工项尚未批准 | 停下来把 `pendingHuman` 与证据路径交给人工负责人；只有人工填写 `tmp/human-review.json` 并提交 `step submit --file tmp/human-review.json` 才能完成；执行者不得代签 |
| `ACTIVE_TASK_EXISTS`（退出 3） | 当前活动任务未完成，又创建了会激活的新任务 | 先完成/切换现有任务，或创建时加 `--no-activate`；不要手改 `index.json` 绕过 |
| `EVIDENCE_HASH_MISMATCH` | 持久证据文件被修改 | 重新真实运行并把新证据路径提交；不要回改哈希 |
| JSON 输出乱码 | 终端编码或 PowerShell 重定向未按 UTF-8 处理 | 交互查看；需要保存时用 `Out-File -Encoding utf8` 或在支持 UTF-8 的终端重跑；`--json` 字节本身为 UTF-8 |
| 路径包含中文/空格失败 | 未引用变量或使用 `cd` 后相对路径 | PowerShell 用变量与 `-LiteralPath`、`& $Sat`；POSIX 所有变量加双引号；始终用绝对 `-C` 路径 |

### 9.3 失败时的停止规则

- 退出码 1/2：读取错误码并修正输入或文档；同一错误连续两次未解决就停止并向人工报告命令、退出码与完整错误 JSON（脱敏后）。
- 退出码 3：不要盲目重试同一输入；确认是否等待人工批准或活动任务冲突，交给协调者/人工处理。
- 退出码 4：检查是否缺少构建产物、Java 未找到、磁盘权限或路径配置问题；保留 stderr 与 `errors`，不要删除证据目录后宣称完成。
- 任何情况下都不得输出 token/密码/凭据；若外部工具错误信息包含凭据，先脱敏再报告。

## 10. 最小示例的预期关键输出

只用于核对，不要把日志写死为唯一允许格式；以退出码与 `ok` 为准：

- `init --json`：`ok: true`、`exitCode: 0`，摘要类似 `初始化完成：新建 7 个文件、7 个目录；已有内容未被覆盖。`；`data.createdFiles` 列出上述 7 个文件。
- 第二次 `init --json`：`ok: true`，摘要提示文件已存在、保持原样（幂等），不覆盖已改文档。
- `project check --json`（填写文档后）：`ok: true`、`exitCode: 0`，`errors` 为空；可能出现 `BASELINE_PENDING`、源目录不存在等提示。
- `task create --json`：`data.id: "T-0001"`、`data.level: "L2"`，`data.plan.steps` 长度为 3。
- `next --json`：`data.state: "ready"`，第一次 `data.step.id: "S1"`。
- `step submit --json`：每次步骤提交 `ok: true`、`exitCode: 0`；最终 S3 提交后任务状态为 `completed`。
- `acceptance check --json`、`verify --json`：`ok: true`、`exitCode: 0`，`errors` 为空；`verify` 摘要表示项目检查、证据复验与任务验收全部通过。

## 11. 重复部署、升级与回滚

### 11.1 重复部署/幂等

- 再次运行 `sat -C $BizProject init` 是安全的：已有文件不覆盖，摘要会显示幂等；如果业务项目已填写文档，保持不变。
- 重复运行 `packaging/build-dist.ps1` 或 `packaging/build-dist.sh`：只重建 `SAT_HOME\dist\` 与 `SAT_HOME\tmp\dist-stage\` 中的构建产物；不会修改 `BIZ_PROJECT`，不会重置业务项目的 `.sat/` 或文档。构建脚本先跑 Maven 测试再打包。
- 如果只需要重新打包且 `sat-cli\target` 已有通过测试的 fat JAR，可仅在当前进程设置 `SAT_SKIP_BUILD=1` 复用（PowerShell：`$env:SAT_SKIP_BUILD='1'`；POSIX：`SAT_SKIP_BUILD=1`）；不要在没有有效 JAR 时使用跳过构建。

### 11.2 升级（保留旧版本，不覆盖源码）

升级前先确认：

```powershell
# 业务项目状态备份（只复制到确认的备份位置；不要放入版本库，也不要用 tmp 作为唯一长期备份）
$BackupRoot = Join-Path $env:USERPROFILE 'seekey-backups'
New-Item -ItemType Directory -Force -Path $BackupRoot | Out-Null
$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
Copy-Item -LiteralPath (Join-Path $BizProject '.sat') -Destination (Join-Path $BackupRoot "biz-sat-$Stamp") -Recurse -Force
```

推荐**并列目录升级**（最容易回滚，不接触旧目录）：

```powershell
$OldSatHome = $SatHome
$NewSatHome = Join-Path $InstallRoot ("seekey-agent-toolkit-" + (Get-Date -Format 'yyyyMMdd-HHmmss'))
# 用第 3.1 节方式把新版本克隆到 $NewSatHome（确保目录不存在），再用第 3.2 节构建
# 构建和最小示例验证成功后，把当前会话变量切换到新版本：
# $SatHome = $NewSatHome
# $Sat = Join-Path $SatHome 'bin\sat.cmd'
```

旧目录仍然存在；如果新版本验证失败，只需把 `$SatHome`/`$Sat` 切回 `$OldSatHome`（或重新打开旧版本目录），业务项目文件未被触碰。

如果是已有 Git 克隆的**原地升级**（仅当工作树干净、没有本地修改时）：

```powershell
Push-Location $SatHome
try {
    if ((git status --porcelain)) { throw 'SAT 工具目录有未提交修改：停止原地升级，改用并列目录' }
    $PrevCommit = git rev-parse HEAD
    git fetch origin main
    # 只允许快进；若历史分叉或需要合并，停止并改用并列目录，不要强推/强行重置
    git merge --ff-only origin/main
    # 记录 $PrevCommit 用于回滚；随后重新执行 packaging\build-dist.ps1 并运行第 7 节示例验证
} finally {
    Pop-Location
}
```

POSIX 原地升级同理使用 `git fetch origin main && git merge --ff-only origin/main`；若失败不要 `git reset --hard`，回到旧并列目录或按备份回滚。

无 Git 的归档部署升级：把旧 `seekey-agent-toolkit` 目录改名保留（如 `seekey-agent-toolkit-old-日期`），下载新 `main.zip` 解压到**全新**目录并构建、验证；回滚时把变量指回旧目录即可。不要删除旧目录直到新版本验收通过。

升级后验证清单：

1. 新目录 `bin\sat.cmd --version`（或 POSIX `bin/sat --version`）退出 0；
2. `packaging/build-dist` 退出 0；
3. 在新 `tmp` 示例目录重新跑第 7/8 节，`verify --json` 退出 0；
4. 对真实业务项目只运行只读检查：`& $Sat -C $BizProject project check --json`、`resume --json`、`verify --json`；不要自动改业务 `.sat/`；
5. 若 `.sat/config.yaml` 出现未知字段/版本问题，先停止并恢复备份，不要手工删改任务 JSON 来“修好”。

### 11.3 回滚

- **并列目录部署（推荐）**：停止使用新目录，把当前会话的 `$SatHome`/`$Sat`（POSIX 的 `SAT_HOME`/`SAT`）指回旧版本目录；业务项目 `.sat` 未改则无需恢复。
- **原地 Git 升级回滚**：在工作树干净的前提下切回升级前记录的 `$PrevCommit`（只影响工具源码仓库，不影响业务项目）：

  ```powershell
  Push-Location $SatHome
  try {
      if ((git status --porcelain)) { throw '工具目录不干净，先保存/清理自己的修改再回滚' }
      git switch --detach $PrevCommit
      # 重新执行 packaging\build-dist.ps1，再运行第 7 节示例验证
  } finally {
      Pop-Location
  }
  ```

- **业务项目 `.sat` 回滚**：如果升级过程中修改了业务项目的 `.sat` 且验证失败，先停止，确认来源后用上面的备份目录替换回原 `.sat`（替换前保留当前副本），再运行 `sat -C $BizProject resume --json` 与 `verify --json`；不要覆盖业务源代码或文档，除非用户明确要求。
- 回滚后仍要保留 `LICENSE`；不要用强推、`git push --force` 或删除远端历史的方式“回滚”；本部署流程本身不执行任何推送或发布。

## 12. 实测记录与未实测项

本次验收在隔离的 `tmp/` 目录中从**公开 GitHub 仓库的全新源码副本**按本文命令执行，未在本机真实业务项目部署、未修改全局配置或凭据：

- **实测通过**：Windows 11 x64 + Windows PowerShell 5.1 + OpenJDK 26.0.1 + Maven 3.9.16 + Git 2.56.1：
  - PowerShell 主路径：全新公开克隆 → `packaging\build-dist.ps1` 从 `sat-cli` 子目录完成 Maven 测试与打包 → 生成 fat JAR/便携 ZIP → 免 PATH 调用 `bin\sat.cmd`；
  - 最小示例：全新 `tmp` 项目 `init` → 填写文档 → `project check` 退出 0 → L2 任务 → S1/S2/S3 提交 → `acceptance check` 与 `verify` 退出 0；
  - 本轮两个测试目录使用隔离的普通 ASCII 路径；含中文/空格的路径请严格使用本文的变量加引号写法与 `satc`（仓库的 `tests/e2e.sh` 覆盖中文/空格与复制恢复，但本次文档部署验收未另外复跑该场景）。
- **部分实测**：POSIX 路径在 Windows Git Bash（同一环境的 POSIX shell）执行构建与最小示例，命令与原生 Linux/macOS 相同但原生 Linux/macOS 未实测；若目标机是 Linux/macOS，请按第 4.1/8 节复跑，并确认 ZIP 解压后的 `bin/sat` 执行位。
- **未实测**：Orca/Astra 宿主的自动技能发现/提示词工作流、OMP 的 `skill://` 自动加载与项目级技能配置（本文件仅验证显式路径读取与 CLI 契约）；Qwen4-35B-A3B 等具体小模型推理；DSH/WorkBuddy 宿主界面；Linux/macOS 原生打包与运行时。
- **v1.0.0 发布物实测（2026-12-31）**：在项目 `tmp` 隔离目录中从公开 `main` 的干净源码副本重新构建（`packaging/build-runtime.ps1` 用 Microsoft Build of OpenJDK 21.0.13.1、下载 ZIP 的 SHA-256 与官方 `.sha256sum.txt` 一致；`packaging/build-dist.ps1` 在 `sat-cli` 运行 Maven 测试与打包）；两个 ZIP 均含完整四个 Skill、`LICENSE`、文档与启动器，`runtime/legal/` 与 fat JAR 的 `META-INF/` 许可/声明保留；解压到含中文和空格的临时路径后，Windows 包在 `JAVA_HOME` 清空、`PATH` 不含 `java` 时由包内运行时启动，通用 ZIP 用系统 Java 21+ 启动；`tests/e2e.sh` 全流程通过；Release 四附件已上传草稿核验后再公开，并用重新下载的资产核对 `SHA256SUMS` 一致。未修改 `PATH`/`JAVA_HOME`/宿主配置，未在真实业务项目上部署。
- **已知限制**：SAT 不执行 `command` 字段，只静态复验证据与哈希/时限；证据中的命令与实际输出之间的因果关系由执行者与人工验收负责；无认证机制，人工项需在受信协作环境由人工显式批准；单工作区单活，不要并发写同一 `.sat/`；需要跨机器离线使用时请保留完整工作区与 `LICENSE`，不要只复制 `tmp/`。

## 13. 智能体完成前自查清单

- [ ] 已探测并记录 OS/CPU 架构、权限、`java`/`javac`/`jar`/`mvn`/`git` 版本（缺失也记录）、网络/离线条件与可信本地包/缓存；按分支 1（运行时免安装包）→ 2（预编译 JAR + Java 21+）→ 3（JDK 21 + Maven 源码构建）匹配，只要求所选分支依赖，未因缺少 Maven/Git 放弃可用分支。
- [ ] 已核对项目真实版本（当前 1.0.0，以 `pom.xml`/启动器/`--version` 为准）、启动方式与 Skill 资源是否需要另取；仅 JAR 分支已另行取得需要文件读取的 `skills/` 与 `LICENSE`，或明确标注限制。
- [ ] 已实际核对 GitHub Releases（当前正式非预发布最新 `v1.0.0`，标签 `v1.0.0`，四资产 + `SHA256SUMS`）、可信本地包与 SHA-256；未虚构下载地址；校验失败/无法校验时已停止该分支并回退或报告，未把未校验包称为已验证。
- [ ] 已获取公开源码/部署包到独立 `SAT_HOME`，未覆盖已存在目录；`LICENSE` 保留且未改动；分支 3 构建在 `sat-cli/` 子目录由打包脚本执行，能说明退出码与产物路径。
- [ ] 启动器/`java -jar` 验证成功；未修改系统/用户级 PATH、`JAVA_HOME`、profile、注册表、全局 Git/宿主配置或凭据；用户级独立依赖与临时变量使用正确；提权前已确认。
- [ ] 报告已包含实际部署分支与原因、版本、启动方式、SHA-256/Release 核对、Skill 资源取得方式、备份与恢复、修改项、验证结果与未实测项。
- [ ] `BIZ_PROJECT` 与 `SAT_HOME` 分离；`init` 只在确认的新/业务项目运行，未覆盖已有文档。
- [ ] 最小示例的 `project check`、`acceptance check`、`verify` 均退出码 0；未伪造证据，未手改任务 JSON 绕过门禁。
- [ ] 三个核心 Skill 与统一入口可用显式路径读取；宿主接入未实测项已如实标注。
- [ ] 未输出任何 token/密钥；失败时报告了完整错误码、退出码与修复建议。
- [ ] 未推送、未创建 Release、未发布包。
