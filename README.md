# Seekey Agent Toolkit (SAT)

面向小模型（如 Qwen4-35B-A3B 级别）的**证据驱动、单步可恢复、离线可移植**开发流程工具包。借鉴 [elemental-agent-skills](https://github.com/frankchu91/elemental-agent-skills) 的“技能、模板、清单、实例”理念，使用中文原创实现；不需要 Astra、Spring、数据库、服务端、Python、Node 或模型 API。

SAT 把长期设计原则（P）、可量化目标（G）、实证研究（R）、架构决策（ADR）与 L1-L5 分级任务计划串成一条静态可检查的链路：

- `sat next` 每次只给出**一个**当前步骤；
- `sat context` 在字符预算内给出小模型可直接使用的精简上下文与结果 JSON 模板；
- `sat step submit --file tmp/result.json` 只接受真实、未过期、哈希匹配的证据；缺失/失败/过期证据不会让步骤或任务被误判完成；
- 自动验收与人工验收严格分离，人工项必须由人工负责人显式 `approve` / `reject`；
- 所有状态以相对路径持久化在 `.sat/`，复制工作区到新路径（含中文与空格）后可 `sat resume` 继续；
- 工具只读取和校验文档/JSON/证据，**从不执行**配置、任务或证据中的 `command` 字段。

## AI 部署提示词（复制给智能体）

> **先读指南**：[AI 部署与使用指南（GitHub）](https://github.com/seekeyl/seekey-agent-toolkit/blob/main/docs/AI-DEPLOY.md) · [Raw 文本](https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/docs/AI-DEPLOY.md) · [README Raw](https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/README.md)
>
> 当前公开仓库已发布正式版本 **v1.0.0**（非预发布，最新）：[GitHub Release v1.0.0](https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0)。优先从该 Release 下载官方资产并用同页 `SHA256SUMS` 核对（见下方[下载与校验](#release-download)），也可从公开源码构建；无校验、来源不可信或校验失败时停止该分支。SAT 不会自动修改模型渠道、凭据或业务项目；所有示例只应在隔离目录或工作区 `tmp/` 中运行。
>
> **部署前先探测**：操作系统与版本、CPU 架构、当前权限（目标目录可写性/是否已提权）、已有工具及版本（`java`、`javac`、`jar`、`mvn`、`git`，缺失也记录）、网络或离线条件、可信本地包/内网源/Maven 缓存。Windows 用 PowerShell、Git Bash/Linux/macOS 用 POSIX，不要混用命令；复制命令见指南第 2.2 节。

**运行环境对照（按实际可用性从高到低匹配；只要求所选分支所需的依赖）**

| 优先级 | 部署分支 | 仅需依赖 | 适用条件与核验 |
| --- | --- | --- | --- |
| 1 | 官方发布或可信本地内置运行时免安装包（含 `runtime/` 的便携包，如 `seekey-agent-toolkit-1.0.0-windows-x64.zip`） | 无 Java、Maven、Git | 优先从 [v1.0.0 Release](https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0) 下载官方资产并用 `SHA256SUMS` 核对（或核验可信本地包）；核对 OS/CPU 架构、版本 `1.0.0`、`LICENSE`，在全新目录解压后运行 `bin\sat.cmd --version` 或 `bin/sat --version`。官方内置运行时仅提供 Windows x64；其他平台走分支 2/3。 |
| 2 | 官方发布或可信本地预编译 fat JAR + 兼容 Java 21 运行环境 | Java 21+（`java`）；无需 `javac`、`jar`、`mvn`、Git | 从 [v1.0.0 Release](https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0) 下载 `seekey-agent-toolkit-1.0.0.jar` 并用 `SHA256SUMS` 核对（或核验可信本地包），确认来源、版本与 SHA-256；用 `java -jar` 或配套启动器验证。仅 JAR 时，`sat init` 可用内置模板，但宿主按文件读取四个 `SKILL.md` 仍需另从便携 ZIP/源码取得 `skills/` 目录。 |
| 3 | JDK 21 + Maven 源码构建 | 完整 JDK 21+（`java`、`javac`、`jar`）+ Maven 3.9+；Git 可选 | 官方 Release/可信本地包不可用或架构不匹配时；Git 缺失时用公开源码归档（如 `https://github.com/seekeyl/seekey-agent-toolkit/archive/refs/tags/v1.0.0.zip`），离线时用可信本地源码归档/内网包。Windows 用 `packaging\build-dist.ps1`，POSIX 用 `packaging/build-dist.sh`（脚本在 `sat-cli/` 子目录运行测试与打包）；首次构建需网络或内网 Maven 缓存/镜像。 |

**项目事实核对**：当前版本 `1.0.0`（见 `sat-cli/pom.xml`、`bin/sat.cmd`、`bin/sat`，实际以 `--version` 为准）；启动方式为 `bin\sat.cmd`（Windows）、`bin/sat`（POSIX）或 `java -jar`。fat JAR 内置四个 Skill 资源供 `sat init` 离线读取模板，但宿主/模型按文件路径加载 `SKILL.md` 时仍需要独立的 `skills/` 目录（便携 ZIP 与源码包含；仅 JAR 分支须另行取得）。任何可信本地包都须核对来源、版本、LICENSE 与 SHA-256；校验失败立即停止该分支并回退下一分支或报告缺项。

> **选择建议**
>
> - **首次部署、不确定宿主能力、或使用小模型** → [① 通用完整版](#sat-prompt-general)：步骤最完整，先探测环境、再备份、按分支核验/构建与验收，高风险操作前确认。
> - **已有 Orca + Astra + OMP 环境** → [② Orca 专用版](#sat-prompt-orca)：按本机实际路径替换示例路径，优先核验可信本地 Windows 免安装包，增补 `SOUL.md` 并做交接恢复与 Astra 验收。
> - **宿主能力已验证**（能读文档、执行命令、读写文件）→ [③ 极简通用版](#sat-prompt-minimal)：最短提示词，仍要求探测/分支、备份、端到端验证和如实报告。
> - 不确定宿主是否支持原生技能自动加载时，统一使用显式绝对路径读取 `SKILL.md`；不要把“未实测的自动加载”写成已验证。当前实测范围见下文“本地实测与未实测项”与指南第 12 节：Windows PowerShell 主路径和 Windows Git Bash POSIX 路径已实测；原生 Linux/macOS、Orca/Astra/OMP 宿主自动加载、特定小模型未实测。

<a id="sat-prompt-general"></a>
### ① 通用完整版（首次部署 / 小模型）

<details>
<summary>展开复制完整提示词（版本一：通用完整版）</summary>

```text
你是负责部署 Seekey Agent Toolkit（SAT）的本地部署智能体。请严格按下面顺序执行，并把“实测结果”与“未实测/未确认项”分开记录；不要凭经验假设工具、路径或发行包存在。

【第一步：读取权威说明】
1. 先读取 AI 部署指南：https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/docs/AI-DEPLOY.md ，并读取 README：https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/README.md 。
2. 如果 raw 地址无法访问，改用 GitHub 页面 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/docs/AI-DEPLOY.md 与 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/README.md ；仍不可访问时，只在当前工作区 tmp 下的全新目录克隆 https://github.com/seekeyl/seekey-agent-toolkit.git （不覆盖已有目录、不绕过认证），再从本地读取 docs/AI-DEPLOY.md 与 README.md。
3. 指南是本次部署命令、退出码与安全边界的依据；如与经验冲突，以公开仓库实际文件和指南为准。公开仓库已发布正式版本 v1.0.0，先通过 Release 页面 https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0 核对实际资产与 SHA256SUMS（当前为 seekey-agent-toolkit-1.0.0.jar、seekey-agent-toolkit-1.0.0.zip、seekey-agent-toolkit-1.0.0-windows-x64.zip、SHA256SUMS），不要编造下载地址或假设未列出的资产存在。

【第二步：探测环境、核对事实并选择部署分支】
4. 先探测当前 OS、CPU 架构、当前用户权限（目标目录是否可写、是否已管理员/root）、已有工具及版本（java、javac、jar、mvn、git 分别实际运行 --version/-v 探测，缺失也记录）、网络或离线条件、可信本地包/内网源/Maven 缓存和当前工作区 tmp 可用性。Windows 使用指南的 PowerShell 主路径，Git Bash/Linux/macOS 使用 POSIX 路径，不要把两种命令混用。
5. 核对项目真实版本（当前为 1.0.0，以 sat-cli/pom.xml、启动器与 --version 实测为准）、启动方式（bin\sat.cmd、bin/sat 或 java -jar）与 Skill 资源：按实际可用性从高到低匹配，只要求所选分支所需依赖——优先级 1：官方 v1.0.0 Release 的 Windows 运行时包或可信本地内置运行时免安装包（含 runtime/、bin/、skills/，先按官方 SHA256SUMS 或可信清单核对，再核对 OS/CPU 架构、版本 1.0.0、LICENSE，在全新目录解压验证；官方内置运行时仅 Windows x64）；优先级 2：官方 Release 或可信本地预编译 fat JAR（seekey-agent-toolkit-1.0.0.jar）配兼容 Java 21+ 运行环境（官方 SHA256SUMS 或可信清单核对；只需 java，无需 javac/jar/mvn/Git；仅 JAR 分支若需宿主按文件读取四个 SKILL.md，须另从便携 ZIP/源码取得 skills/ 目录，不能假设 JAR 自动生成目录）；优先级 3：完整 JDK 21+（java/javac/jar）+ Maven 3.9+ 从源码构建（Windows 用 packaging\build-dist.ps1，POSIX 用 packaging/build-dist.sh；脚本在 sat-cli 子目录运行测试与打包；Git 不可用时用公开源码归档，离线时用可信本地源码归档/内网包）。不要因缺少 Maven/Git 就放弃可用分支。
6. 检查 GitHub Releases 实际资产与 SHA256SUMS（当前已发布 v1.0.0：https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0 ；部署前仍实际核对，不虚构下载地址）或可信本地包，并核对 SHA-256；无校验、来源不可信或校验失败不得直接使用，应记录原因并回退下一分支或停止。缺依赖只在当前会话使用隔离工具目录和变量（如 SAT_JAVA_HOME、SAT_MVN、临时 PATH），优先用户级独立依赖；不要覆盖现有环境、不擅改全局/用户级 PATH/JAVA_HOME/注册表/profile，不下载来源不明的二进制；需要提权或系统级安装前先向用户说明并取得确认。无法满足任何可用分支所需依赖时停止并如实报告，不要跳过验证。

【第三步：备份、隔离与安装】
7. 部署前备份任何已存在的 SAT 目录、宿主提示/技能接入文件和将要修改的用户级 PATH 值，记录备份路径与恢复方法。目标已存在时不要覆盖：备份后使用新的版本化目录，或先向用户说明并获得确认。删除、覆盖、提权、注册系统级组件等不可逆或高权限操作必须先向用户说明并取得确认。
8. 将工具安装到独立工具目录（优先使用环境变量 SAT_HOME 或明确占位符 <SAT_HOME>；未设置时自动检测用户目录下 seekey-tools/seekey-agent-toolkit 等安全新目录，不硬编码本机目录）；工具目录与业务项目 BIZ_PROJECT（占位符 <BIZ_PROJECT>）必须分离。不要对现有业务项目执行 init、不要修改其他项目、不要删除它们的 .sat 或 docs；示例和测试只使用全新的示例目录或当前工作区 tmp 下的隔离目录。
9. 安装统一入口 skills/seekey-agent-toolkit 与三个核心 Skill：skills/design-principles、skills/project-goals、skills/empirical-research；确认每个目录的 SKILL.md、templates/、checklists/、examples/ 等文件随安装保留且可读。优先使用宿主已验证支持的原生项目/会话级加载；若不能确认支持自动加载，就用显式绝对路径读取各 SKILL.md，不得声称已自动加载，也不要把技能复制到全局目录。
10. 如需让 sat 命令可直接调用，只允许修改当前用户级 PATH：先备份旧值、保留已有条目、不写系统级 PATH/注册表，并记录修改与恢复命令。能通过变量或绝对路径（bin\sat.cmd 或 bin/sat）调用时优先不改 PATH。不要修改模型、模型渠道、API 密钥、Codex 或其他程序配置；不要安装管理服务/守护进程；不要输出任何 token、密码或凭据。

【第四步：接入 SAT 能力】
11. 阅读统一入口 SKILL.md 与三个核心 SKILL.md，按指南接入：L1-L5 任务分级（sat task create --level ...）、原则/目标（sat principles check、sat goals check）、实证研究（sat research new/audit）、进度与恢复（sat resume、sat next、sat context）、证据提交与验收（sat step submit --file tmp/result.json、sat acceptance check、sat verify）。统一入口按需加载当前流程；人工验收项必须由人工负责人明确决定，执行智能体不得代签或伪造证据。

【第五步：隔离样例验收】
12. 在隔离的全新示例目录（优先工作区 tmp 下）按指南完成最小示例：验证启动器 --version/--help 与 CLI；逐个确认四个 Skill 的 SKILL.md 及模板/清单/示例可读；执行 sat init（含必要的 --java-package 等参数）；填写最小有效文档后运行 sat project check --json；创建 L2 任务并运行 next/context；真实运行检查并保存日志，写 tmp/result.json 提交证据；测试 sat resume（包括把示例工作区复制到另一个全新路径后 resume）；完成后续步骤并运行 sat acceptance check --json 与 sat verify --json，均须退出码 0。
13. 额外做错误证据反例：提交缺少证据文件或哈希/状态不匹配的 done 结果，确认 step submit/verify 以非 0 退出、errors[].code 指出问题且任务不被误判完成；不得修改任务 JSON 或证据文件绕过门禁。不要在真实业务项目上做反例。

【第六步：报告与收尾】
14. 完成后报告：实际部署分支与原因、项目实际版本（--version/pom）、启动方式、SAT_HOME/启动器绝对路径、可信本地包/GitHub Releases 核对结果与 SHA-256 校验、Skill 资源取得方式（内置或另行取得，以及原生加载或显式路径）；业务项目隔离情况；备份路径与恢复方法；实际修改项（PATH 或提示文件，若未改也说明）；已实测的命令、退出码与结果；错误证据拦截结果；未实测项与已知限制；升级、卸载、回滚方法。失败时报告失败步骤、退出码、错误码、已尝试分支和回滚状态；任何结果必须来自实际执行，不得虚构。
```

</details>

<a id="sat-prompt-orca"></a>
### ② Orca 专用版（已有 Astra + OMP 环境）

<details>
<summary>展开复制完整提示词（版本二：Orca 专用版）</summary>

```text
你是 Orca 中负责部署 SAT 的智能体，仅在已有 Astra + OMP 环境时使用本提示词；若当前不是 Orca 或缺少 Astra/OMP，停止并改用 README 的“通用完整版”。

【读取说明与示例路径】
1. 先读取 AI 部署指南：https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/docs/AI-DEPLOY.md 和 README：https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/README.md 。
2. 若 raw 无法访问，改用 GitHub 页面 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/docs/AI-DEPLOY.md 与 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/README.md ，或只在当前工作区 tmp 下的全新目录克隆 https://github.com/seekeyl/seekey-agent-toolkit.git 后读取本地 docs/AI-DEPLOY.md 与 README.md；不要绕过认证。
3. 本提示词不提供本机固定路径：优先从环境变量 SAT_SOURCE_DIR（已有本地源码时）和 SAT_HOME（部署目标）读取；未设置时按指南自动检测，或在当前工作区 tmp 下选择全新目录。也可把 <SAT_SOURCE_DIR>、<SAT_HOME> 作为明确占位符，替换为当前机器实际路径并先确认目录真实存在且属于用户授权范围；不要猜测 SOUL.md 的路径，也不要把任何示例路径当作事实。

【环境探测与分支选择】
4. 先探测 Windows 版本、PowerShell、CPU 架构、当前用户权限、已有 java/javac/jar/mvn/git 及版本、网络或离线条件、可信本地包/内网源/Maven 缓存和当前工作区 tmp；核对项目真实版本（当前 1.0.0，以 sat-cli/pom.xml、启动器与 --version 实测为准）、启动方式（bin\sat.cmd 或 java -jar）和 Skill 资源是否需另取。缺依赖只在当前会话用隔离变量/工具目录方案解决，不安装系统级软件；不要修改系统级 PATH/注册表/profile、模型或模型渠道（保留已有 DeepSeek 原厂 Flash 配置）、API 密钥、Codex HTTPS/代理设置、其他项目或其他程序；不要安装新的管理服务/守护进程；不要对真实业务项目运行 init，不输出任何凭据。
5. 按实际可用性从高到低匹配分支，只要求所选分支依赖（不要因缺少 Maven/Git 放弃可用分支）：① 优先核验并复用官方 v1.0.0 Release 或可信本地 Windows 内置运行时免安装包（https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0 ，或 SAT_SOURCE_DIR 构建出的 dist\seekey-agent-toolkit-1.0.0-windows-x64.zip），先用官方 SHA256SUMS 或可信清单核对，再核对 OS/CPU 架构、版本、LICENSE，在 tmp 全新目录解压运行 bin\sat.cmd --version 自检；② 其次官方 Release 或可信本地预编译 fat JAR（seekey-agent-toolkit-1.0.0.jar）+ 兼容 Java 21+ 运行环境，只需 java，用 java -jar 或配套启动器验证，仅 JAR 时若需宿主按文件读取四个 SKILL.md 须另从便携 ZIP/源码取得 skills/；③ 最后完整 JDK 21+ + Maven 3.9+ 从公开源码构建，Git 不可用时用源码归档，离线时用可信本地源码归档/内网包，部署到已确认目标（SAT_HOME 或 <SAT_HOME>）。检查 GitHub Releases 实际资产（v1.0.0 已发布但部署前仍实际核对，不虚构下载地址）与官方 SHA256SUMS，或可信本地包/清单；dist\SHA256SUMS 或其他可信清单缺失时如实记录并在全新目录实际运行验证，不编造哈希；来源不可信或校验失败立即回退下一分支或停止。

【备份与安装】
6. 部署前备份已有部署目录（SAT_HOME 指向的目录，存在时不要覆盖）、要修改的用户级 PATH 当前值和 SOUL.md，记录备份路径与恢复方法。覆盖、删除、提权或不可逆操作先说明并取得用户确认；存在旧目录时优先保留旧目录并使用新版本目录。
7. 安装 SAT CLI、LICENSE 与四个技能：统一入口 skills/seekey-agent-toolkit，以及 design-principles、project-goals、empirical-research；确保各技能的 SKILL.md、templates/、checklists/、examples/ 完整可读。若当前 Orca/Astra 版本明确支持项目/会话级原生技能加载，按该方式接入；否则用显式绝对路径读取各 SKILL.md。不得把未验证的原生自动加载写成已验证，不修改全局技能目录。
8. 如需要把 sat 加入 PATH，只改当前用户级 PATH：先备份旧值、保留其他条目、不写系统级 PATH/注册表，记录修改与恢复命令；否则用启动器绝对路径调用。不要改动已有 DeepSeek 原厂 Flash、Codex HTTPS/代理或其他模型配置。

【SOUL.md 与默认流程】
9. 先核实当前 Orca/Astra 实际使用的 SOUL.md 归属与路径，确认后备份原文件，再以增补方式加入 SAT 约定：SAT 工具目录与启动器路径、业务项目隔离与 -C 用法、默认采用 SAT 流程（resume → next → context → 只处理当前步骤 → 真实运行并保存证据 → step submit → acceptance check/verify）、四个 SKILL.md 的读取路径、人工验收不得代签、证据缺失/过期/失败时不得宣告完成。保留原有分工和已有段落，不改写或删除现有角色约定；若找不到 SOUL.md 或无权修改，跳过并在报告中明确说明，不猜测路径、不改全局配置。

【隔离测试、交接与 Astra 验收】
10. 在工作区 tmp 下新建隔离示例项目，按指南完成：init → 填写最小有效文档 → project check → L2 task create → next/context → 真实运行检查并保存日志 → step submit → resume（含把示例工作区复制到新路径后恢复）→ acceptance check 与 verify；确认四个技能可读/符合当前加载方式；再提交缺少或篡改证据的反例，确认被非 0 退出与 errors[].code 拦截；不得触碰真实业务项目或修改任务/证据来伪造通过。
11. 按 adapters/orca.md 与 adapters/prompts 验证单智能体或多智能体交接：交接只传 resume/next/context/step submit/verify 的 JSON 结果，不依赖聊天历史；保留现有 Astra、OMP、Codex 分工，不改变模型渠道或 Codex HTTPS 设置。
12. 把部署分支/原因、项目与启动器实际版本、安装路径、启动方式、可信本地包/Release 核对与 SHA-256 结果、Skill 资源取得方式、备份、PATH/SOUL 修改项、测试证据、未实测项与使用方法汇总给 Astra 验收；人工验收和最终判定不得由执行智能体代签或自批。报告升级、卸载、回滚方法；高权限、覆盖或不可逆操作先向用户确认，任何结论必须来自实际执行，不虚构结果。
```

</details>

<a id="sat-prompt-minimal"></a>
### ③ 极简通用版（已验证宿主）

```text
你是已验证宿主上的 SAT 部署智能体。先读取 https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/docs/AI-DEPLOY.md 与 https://raw.githubusercontent.com/seekeyl/seekey-agent-toolkit/main/README.md ；若 raw 不可达，改用 GitHub 页面 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/docs/AI-DEPLOY.md 与 https://github.com/seekeyl/seekey-agent-toolkit/blob/main/README.md ，或只在当前工作区 tmp 下的全新目录克隆 https://github.com/seekeyl/seekey-agent-toolkit.git 后读取本地 docs/AI-DEPLOY.md 与 README.md。核对项目真实版本、启动方式与 Skill 资源是否另需取得，并实际检查 GitHub Releases（v1.0.0 已发布：https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0 ；优先下载官方资产并用 SHA256SUMS 核对，不编造下载地址）。

先探测 OS、CPU 架构、权限、已有 java/javac/mvn/git 及版本（缺失也记录）和网络/离线条件，再按可用性匹配：优先官方 v1.0.0 Release（Windows 内置运行时包仅 Windows x64）或可信本地内置运行时免安装包，其次官方 Release 或可信本地预编译 fat JAR + 兼容 Java 21 运行环境，最后 JDK 21 + Maven 源码构建（Git 不可用用源码归档，离线用可信本地/内网包或 Maven 缓存/镜像）；只要求所选分支依赖，官方资产/可信本地包/内网包须核对来源、版本、LICENSE 与 SHA-256（官方用 Release 的 SHA256SUMS），校验失败回退下一分支或停止。路径自动检测或使用通用环境变量 SAT_HOME、BIZ_PROJECT 及明确占位符，不硬编码本机目录；部署前备份，工具目录与业务项目隔离，仅按需修改当前用户级 PATH 并先备份，不覆盖现有环境、不擅改全局 PATH/JAVA_HOME，不改模型/渠道等其他配置，不安装管理服务，不泄露凭据，保留 LICENSE；需提权或不可逆操作先确认。

在全新隔离示例项目端到端验证启动器与 CLI、四个技能可读、init、文档检查、任务创建、next、真实证据提交、resume、acceptance check、verify，以及缺少或错误证据被拒绝；不要把示例运行在真实业务项目中。完成后报告实际版本、部署分支与启动方式、可信包/Release/SHA-256 核对、Skill 资源取得方式、备份与恢复、实际修改项、实测命令与结果、未实测项、使用方法和升级/卸载/回滚方式；任何结果不得虚构。
```

<a id="release-download"></a>
## 下载与校验（GitHub Release v1.0.0）

正式版本 `v1.0.0`（非预发布，标记为 Latest）：<https://github.com/seekeyl/seekey-agent-toolkit/releases/tag/v1.0.0>

| Release 资产 | 用途 | 系统要求 | 下载 |
| --- | --- | --- | --- |
| `seekey-agent-toolkit-1.0.0-windows-x64.zip` | 推荐给 Windows x64：便携 ZIP + 内置 jlink 运行时，含完整四个 Skill、文档、启动器、`LICENSE` 与第三方声明 | Windows x64；无需系统 Java/Maven/Git | [下载](https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/seekey-agent-toolkit-1.0.0-windows-x64.zip) |
| `seekey-agent-toolkit-1.0.0.zip` | 便携 ZIP：`bin/`、`lib/`、`skills/`、`adapters/`、`examples/`、`docs/`、`LICENSE` 等；跨平台，需自备 Java 21+ | Java 21+（`java`）；无需 Maven/Git | [下载](https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/seekey-agent-toolkit-1.0.0.zip) |
| `seekey-agent-toolkit-1.0.0.jar` | 离线 fat JAR（Java 21 字节码，依赖与 Skill 模板内置）；宿主按文件读取四个 `SKILL.md` 时需另取 ZIP/源码中的 `skills/` | Java 21+（`java`） | [下载](https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/seekey-agent-toolkit-1.0.0.jar) |
| `SHA256SUMS` | 上述三个资产的 SHA-256 校验清单 | 任意 | [下载](https://github.com/seekeyl/seekey-agent-toolkit/releases/download/v1.0.0/SHA256SUMS) |

先下载资产与 `SHA256SUMS` 到空目录，再校验（PowerShell）：

```powershell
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

POSIX（Git Bash / Linux / macOS）：

```sh
sha256sum -c SHA256SUMS
# macOS 若没有 sha256sum：shasum -a 256 -c SHA256SUMS
```

校验不通过、清单缺失或来源不可信时不要解压/执行，重新下载；不要修改清单中的哈希。

## 交付物（离线可用）

| 交付物 | 路径 | 说明 |
| --- | --- | --- |
| Fat JAR | `dist/seekey-agent-toolkit-1.0.0.jar` | 离线可运行，Java 21 字节码；依赖与 Skill 资源内置（`sat init` 可读取模板）；宿主按文件路径加载四个 `SKILL.md` 仍需 `skills/` 目录（便携 ZIP/源码提供） |
| Windows 启动器 | `bin/sat.cmd` | 优先使用包内/仓库内置 jlink 运行时，其次 `SAT_JAVA_HOME`、`JAVA_HOME`、`PATH` |
| POSIX 启动器 | `bin/sat` | `sh` 启动器；Git Bash 已实测，Linux/macOS 未实测 |
| 便携 ZIP | `dist/seekey-agent-toolkit-1.0.0.zip` | 解压即用（需目标机 Java 21+）：`bin/`、`lib/`、`skills/`、`adapters/`、`examples/`、`docs/`、`.sat/`、`README.md`、`LICENSE`、`packaging/README.md` |
| Windows jlink 运行时 | `dist/win-runtime/` | 由 Microsoft Build of OpenJDK 21.0.13.1 的 `jlink` 生成（模块 `java.base java.logging java.xml`，附 `legal/` 许可声明；优先最新安全补丁） |
| Windows 运行时 ZIP | `dist/seekey-agent-toolkit-1.0.0-windows-x64.zip` | 便携 ZIP + `runtime/`，不依赖全局 Java；`bin\sat.cmd` 已实测在 `JAVA_HOME` 为空且 PATH 不含 java 时启动 |
| 校验值 | `dist/SHA256SUMS` | fat JAR、便携 ZIP、Windows 运行时 ZIP 的 SHA-256（与 Release 资产一致） |
| 打包说明 | `packaging/README.md` | 源码构建、jlink、跨平台注意事项、验收脚本说明 |

> 仓库根目录**仅 `README.md` 一个文件**；`pom.xml` 位于 `sat-cli/pom.xml`，临时产物统一写入 `tmp/`。构建脚本不发布任何内容；正式 Release 由维护者用 `gh` 创建并上传已校验资产。

> **许可证与第三方声明**：便携包和 Windows 包根目录保留仓库 `LICENSE`（Apache-2.0）；fat JAR 的 `META-INF/` 保留依赖的 `LICENSE`/`NOTICE` 等声明（Picocli、Jackson、SnakeYAML、CommonMark 等）；Windows 包同时包含 `runtime/legal/`（Microsoft Build of OpenJDK 21.0.13.1 的 GPLv2+CE 与第三方许可文件）。不可删除这些文件后再分发。

## 快速开始

### 方式 A：解压便携包运行（离线）

从 Release 下载或从 `dist/` 取包后：

```sh
unzip seekey-agent-toolkit-1.0.0.zip -d /tmp/sat-pkg
cd /tmp/sat-pkg/seekey-agent-toolkit-1.0.0
chmod +x bin/sat          # ZIP 可能不保留 Unix 执行位；Windows 直接用 bin\sat.cmd
./bin/sat --version
./bin/sat project check --json          # 便携包根目录自带 .sat 与文档，可直接自检
```

Windows 运行时包 `seekey-agent-toolkit-1.0.0-windows-x64.zip` 解压后无需安装 Java：

```bat
cd seekey-agent-toolkit-1.0.0-windows-x64
bin\sat.cmd --version
bin\sat.cmd -C examples\demo-workspace project check --json
```

### 方式 B：在项目工作区初始化

```sh
# Windows 用 bin\sat.cmd，Git Bash/Linux 用 bin/sat；也可 java -jar dist/seekey-agent-toolkit-1.0.0.jar
mkdir -p /tmp/my-project && cd /tmp/my-project
<SAT目录>/bin/sat init --json
# 按提示填写 docs/PRINCIPLES.md、docs/GOALS.md、docs/ARCHITECTURE.md（替换模板占位符）
<SAT目录>/bin/sat project check --json
```

### 小模型单步循环

```sh
sat task create --title "补充离线说明" --level L2 --goal G1 --accept "说明覆盖离线步骤" --json
sat next --json                         # 唯一下一步；只处理 data.step
sat context --json --max-chars 2000     # 当前步骤精简上下文 + 结果模板
# 执行当前步骤；真实运行命令并把输出保存到 tmp/ 或粘贴到 evidence.output
# 写 tmp/result.json，然后：
sat step submit --file tmp/result.json --json
sat next --json                         # 重复，直到 state=completed
sat acceptance check --json
sat verify --json
```

所有命令支持 `--json`（输出统一 JSON 信封到 stdout）与 `-C/--project <目录>`（全局选项可放在子命令前后）。默认输出为中文可读文本。

## 目录结构

```text
README.md                          # 根目录唯一文件
bin/
  sat                              # POSIX 启动器
  sat.cmd                          # Windows 启动器（ASCII + CRLF）
sat-cli/
  pom.xml                          # Maven（Java 21）
  src/main/java/com/seekey/seekeyagenttoolkit/...
  src/test/java/com/seekey/seekeyagenttoolkit/...  # JUnit 5
skills/
  design-principles/               # SKILL.md、templates/、checklists/、examples/
  project-goals/                   # SKILL.md、templates/、checklists/、examples/
  empirical-research/              # SKILL.md、templates/、checklists/、examples/
  seekey-agent-toolkit/            # 统一入口 SKILL.md、六流程 references/、templates/、checklists/、examples/
docs/                              # SAT 自身的设计原则、目标、架构、研究与 ADR（自举示例）
.sat/                              # SAT 自身工作区：config.yaml、index.json、evidence/research/...
adapters/                          # Orca、DSH、WorkBuddy、通用 CLI 接入说明与 prompts/ 交接示例
examples/
  demo-workspace/                  # 正例工作区（project check / verify 通过）
  broken-workspace/                # 反例工作区（project check 退出码 1）
  run-example.sh                   # 可跑通端到端示例
tests/e2e.sh                       # 完整端到端验收脚本（真实启动器/真实进程）
packaging/                         # 构建脚本、运行时脚本、打包与跨平台说明
dist/                              # 构建产物（fat JAR、便携 ZIP、jlink 运行时、校验值）
tmp/                               # 唯一临时目录（不提交；运行产物）
```

## 三个核心 Skill 与统一入口

四个技能均位于 `skills/`，均为中文、轻量、可独立加载；核心技能各有 `SKILL.md`、`templates/`、`checklists/`、`examples/`：

| Skill | 入口 | 维护对象 | 核心规则 |
| --- | --- | --- | --- |
| Design Principles | `skills/design-principles/SKILL.md` | `docs/PRINCIPLES.md` 的 `P1`… | 每条须有原则、取舍依据、代价、适用边界、状态；引用真实 G；废弃保留编号 |
| Project Goals | `skills/project-goals/SKILL.md` | `docs/GOALS.md` 的 `G1`… | 指标/基线/日期/目标值/护栏/度量方式；未知基线写“待测”且日期也写“待测”，不得编造；基线过期失败 |
| Empirical Research | `skills/empirical-research/SKILL.md` | `docs/research/R-*.md` | 假设、可证伪预测、最低成本实验、指标、真实证据、真实 P/G 引用；结论四选一 `adopt/adapt/reject/ask` |
| Unified Entry | `skills/seekey-agent-toolkit/SKILL.md` | 流程编排 | 按需加载 `init` / `analyze` / `research` / `develop` / `review` / `learn` 之一（`references/*.md`），协调三个核心技能 |

核心技能可单独使用，例如只做原则检查 `sat principles check`、只做研究审计 `sat research audit`；统一入口只在需要完整任务流时加载对应流程。技能内容与模板同时内置于 fat JAR，`sat init` 从 classpath 读取模板，可独立离线运行；宿主按文件路径加载四个 `SKILL.md` 时仍需 `skills/` 目录（便携 ZIP 与源码包含，见上方环境对照）。

## 命令参考

所有命令失败时输出 `errors[].code` 与 `errors[].hint`；下表退出码为统一约定。

| 命令 | 作用 | 典型退出码 |
| --- | --- | --- |
| `sat init [--name N] [--java-package PKG] [--temp-dir DIR]` | 幂等创建 `.sat/config.yaml`、索引、目录与模板；已存在文件绝不覆盖；已有配置时忽略新选项并提示 | 0；配置非法 2 |
| `sat project check` | 全项目静态校验：P/G/R/ADR/架构/占位符/真实引用/Java 包名/索引/任务/证据；已完成任务若验收失败报错 | 0 通过；1 失败 |
| `sat principles check` | 校验 `docs/PRINCIPLES.md`（结构、必填字段、状态、占位符、引用） | 0 / 1 |
| `sat goals check` | 校验 `docs/GOALS.md`（量化、基线待测/过期、日期、护栏、占位符、引用）；`BASELINE_PENDING` 仅提示 | 0 / 1 |
| `sat research new --title T [--principle P1] [--goal G1]` | 按模板新建 `R-####-*.md`；编号自动递增；验证引用真实；草稿含占位符，需填写后审计 | 0；未知引用 1 |
| `sat research audit` | 审计全部 `R-*.md`：六类章节、证据存在/非空/哈希/过期、真实 P/G、四选一结论 | 0 / 1（无文档仅提示） |
| `sat task create --title T [--level L1-L5] [--goal G] [--description D] [--accept X]... [--human-accept X]... [--no-activate]` | 创建任务并生成 L1-L5 分级计划；活动任务未完成时拒绝静默切换；`rules.requireGoalFromLevel`（默认 L3）起必须 `--goal` | 0；校验失败 1；活动冲突 3 |
| `sat task list` / `sat task show [ID]` / `sat task activate ID` | 查看摘要、详情、切换当前活动任务 | 0；无任务/不存在 3 |
| `sat next [--task ID]` | 只返回当前唯一步骤；不推进状态。`ready`→0；`completed`→0；`awaiting_human`/`blocked`→3；证据失效 `invalid`→1 | 0 / 1 / 3 |
| `sat context [--task ID] [--step S#] [--max-chars N]` | 生成小模型精简上下文（当前步骤、验收项、硬约束、结果/人工复核模板、相关目标/原则/研究/上一步摘要），严格受字符预算（300-100000，默认配置 3500） | 0；步骤不匹配/证据失效 1 |
| `sat step submit --file tmp/result.json [--task ID]` | 提交当前步骤：校验证据与验收项；`failed`→1；`blocked`→3；等待人工→3（已保存自动项）；人工拒绝→1；完成→0 | 0 / 1 / 2 / 3 |
| `sat resume` | 仅从磁盘恢复状态；必要时从 `.sat/tasks/` 重建 `.sat/index.json`；复制工作区后直接运行 | 0；证据失效 1 |
| `sat acceptance check [--task ID] [--all]` | 逐项复验验收项与持久化证据；全部通过 0；失败/未完成/无效证据 1；仅等待人工 3 | 0 / 1 / 3 |
| `sat verify [--task ID] [--all]` | 全量门禁：`project check` + 证据复验 + 所选任务（默认活动任务）验收；无任务时仅校验文档与规则 | 0；失败/未完成 1；仅等待人工 3 |

`--help`、`--version` 退出 0；未知命令/缺少必需参数退出 2。

### 退出码与 JSON 信封

| 退出码 | 含义 |
| --- | --- |
| 0 | 成功 / 检查通过 / 步骤推进 / 任务完成 |
| 1 | 校验或门禁失败（文档、引用、占位符、Java 包名、索引、证据缺失/失败/过期/篡改、验收未通过、步骤提交无效） |
| 2 | 用法或配置错误（参数、`.sat/config.yaml` 非法、路径配置危险、不存在的 `--file`/越界结果文件） |
| 3 | 状态前置条件不满足或等待人工（未初始化、无活动任务、活动任务冲突、步骤阻塞、等待人工判断、任务已完成无下一步提交） |
| 4 | 内部错误（意外 I/O、模板缺失等；设置 `SAT_DEBUG=1` 可看堆栈） |

`--json` 时 stdout 为纯 JSON（错误也如此）：

```json
{
  "ok": true,
  "command": "next",
  "exitCode": 0,
  "summary": "唯一下一步：S1 定位与影响分析（进度 0/3）",
  "data": {},
  "errors": [],
  "warnings": []
}
```

`ok` 等价于 `exitCode == 0`；`errors` / `warnings` 的元素结构为 `{severity, code, path, message, hint?}`。

## 配置（`.sat/config.yaml`）

默认配置由 `sat init` 生成；未知字段会被拒绝（退出 2），避免拼写错误被静默忽略。示例：

```yaml
version: 1
project:
  name: "我的项目"
  root: "."                  # 项目内容根目录（相对 .sat 所在目录），必须在工作区内
  javaPackage: "com.example.demo"
  sourceRoot: "src/main/java" # project check 校验其中 .java 的 package 与目录结构
  tempDir: "tmp"             # 唯一临时目录；不能是根目录本身
docs:
  principles: "docs/PRINCIPLES.md"
  goals: "docs/GOALS.md"
  architecture: "docs/ARCHITECTURE.md"
  researchDir: "docs/research"
  decisionsDir: "docs/decisions"
rules:
  placeholders: ["TODO", "TBD", "PLACEHOLDER", "待填", "待补充", "待定", "\\{\\{[^}]+\\}\\}"]
  baselineMaxAgeDays: 90     # 已实测基线超过该天数报 BASELINE_EXPIRED
  requireGuardrail: true
  evidenceMaxAgeDays: 14     # 证据 observedAt 超过该天数报 EVIDENCE_EXPIRED
  evidenceMaxBytes: 10485760
  resultMaxBytes: 2097152
  requireGoalFromLevel: "L3"
  humanAcceptanceFromLevel: "L4"
  researchRequirePrincipleRef: true
  researchRequireGoalRef: true
  researchMinEvidence: 1
context:
  maxChars: 3500
```

- 所有路径字段必须是项目内相对路径（允许 `/`，反斜杠会被规范化）；拒绝绝对路径、盘符/UNC、`..`、冒号与控制字符，并对符号链接/目录联接做真实路径复验。
- `project.check` 的 Java 包名规则：`sourceRoot` 存在时，其中每个 `.java` 必须声明 `project.javaPackage` 或其子包，且目录与包声明一致；目录不存在仅提示。
- 自举示例与示例工作区使用较长的 `baselineMaxAgeDays`/`evidenceMaxAgeDays`（3650）以保持离线样例可复现；真实项目建议使用 90/14 或更严格值。

## 持久化布局

| 路径 | 内容 |
| --- | --- |
| `.sat/config.yaml` | 项目规则与路径配置（相对路径） |
| `.sat/tasks/T-XXXX.json` | 任务 JSON：级别、目标/原则/研究引用、验收项、L1-L5 计划、每步状态与 `result`（证据元数据 + 验收结果 + 人工决策）、history |
| `.sat/index.json` | 任务摘要与 `activeTaskId`；可由 `.sat/tasks/` 无损重建（`sat resume`） |
| `.sat/evidence/<task>/<step>/` | 提交时落盘的持久证据；任务 JSON 中仅保存相对工作区的 POSIX 路径、SHA-256、大小、observedAt/expiresAt |
| `tmp/result.json` / `tmp/human-review.json` | 约定的结果文件与人工复核文件；临时写入（含原子替换临时文件）统一在 `tmp/` |
| `docs/PRINCIPLES.md` / `docs/GOALS.md` / `docs/research/R-*.md` / `docs/ARCHITECTURE.md` / `docs/decisions/ADR-*.md` | 长期文档资产 |

写入顺序：`step submit` 校验全部证据并落盘 → 更新任务 JSON → 更新索引；任务 JSON 是事实来源。工作区整体复制到新路径后所有引用仍有效，不保存绝对路径。

### 步骤结果 JSON（`tmp/result.json`）

```json
{
  "taskId": "T-0001",
  "stepId": "S2",
  "status": "done",
  "summary": "执行示例检查并保存真实日志。",
  "evidence": [
    {
      "id": "E1",
      "type": "command",
      "command": "sh scripts/check.sh tmp/clean.txt",
      "exitCode": 0,
      "summary": "示例检查通过",
      "path": "tmp/check.log"
    }
  ],
  "acceptance": [
    {"acceptanceId": "S2-A1", "status": "pass", "evidenceIds": ["E1"], "note": "范围受控"},
    {"acceptanceId": "S2-A2", "status": "pass", "evidenceIds": ["E1"], "note": "退出码 0 且日志已保存"}
  ]
}
```

- `taskId` 省略时取当前活动任务（若填写必须一致）；`stepId` 省略时取当前步骤（若填写必须匹配）；`status` 仅 `done` / `failed` / `blocked`。
- `evidence[].type`：`command` / `test`（必须 `command` + 整数 `exitCode` + `path` 或 `output`；`command` 仅元数据，**绝不执行**）、`file`（必须 `path`）、`note` / `review` / `measurement`（`content` 或 `path`）。`path` 必须是工作区内相对路径；来自 `tmp/` 等的文件会复制到 `.sat/evidence/<task>/<step>/`，已在 `.sat/evidence/` 内的直接引用。`output`/`content` 会写成持久文本证据。
- `observedAt` 缺省为提交时刻；不能晚于当前时间，且按 `evidenceMaxAgeDays` 判过期；可选 `expiresAt`；证据文件必须非空且不超过 `evidenceMaxBytes`；`sha256` 在落盘时计算并用于后续复验。
- `status=done` 只接受状态为 `pass` 的证据（`command`/`test` 退出码必须为 0）；失败结果用 `status=failed` 记录，不推进步骤。`acceptance` 必须逐项覆盖当前步骤验收项（含人工项）；自动项必须 `status=pass` 且引用真实证据；人工项即使自报 `pass` 也不生效，必须看 `humanDecisions`。
- `failed` 记录尝试并保持 `pending`（退出 1）；`blocked` 进入阻塞（退出 3）；解除后可重新提交完整 `done`。
- 结果文件大小受 `resultMaxBytes` 限制；未知字段、重复验收项、缺少验收项、占位符（`{{...}}`、TODO 等）都会被拒绝。

### 人工复核 JSON（`tmp/human-review.json`）

默认 L4/L5 的最后一步自动包含 `mode=human` 验收项；也可用 `--human-accept "..."` 追加。自动项通过后若人工项未决，`step submit` 返回退出 3 并保存待审结果，任务保持 `awaiting_human`。人工负责人单独审阅后提交：

```json
{
  "taskId": "T-0001",
  "stepId": "S7",
  "status": "done",
  "summary": "人工验收记录",
  "humanDecisions": [
    {
      "acceptanceId": "AC-2",
      "decision": "approve",
      "reviewer": "验收人甲",
      "note": "已核对证据与护栏，满足要求"
    }
  ]
}
```

- `decision` 只能 `approve` 或 `reject`；`reviewer` 与 `note` 必填且不得是占位符（执行者/模型不得代签）；`decidedAt` 可省略（默认提交时间）。
- 批准且自动项仍有效 → 步骤/任务完成；拒绝 → 步骤退回 `pending`、任务回到 `in_progress`（退出 1）；仅部分批准 → 继续等待（退出 3）。
- 等待期间若自动证据过期或被删除/篡改，批准时会复验失败并拒绝完成。

## L1-L5 分级计划

| 级别 | 适用场景 | 步骤数 | 计划内容 |
| --- | --- | --- | --- |
| L1 | 单点微改、低风险 | 2 | S1 实施并自检 → S2 验收与交付 |
| L2 | 范围清晰的小改 | 3 | S1 定位与影响分析 → S2 实施与验证 → S3 验收与交付 |
| L3 | 需对齐目标/原则与取舍（默认起需 `--goal`） | 5 | S1 分析目标与影响 → S2 研究与决策核对 → S3 实施变更 → S4 验证与回归 → S5 审查与验收 |
| L4 | 跨模块、需要实证决策（默认含人工验收） | 7 | S1 基线与目标确认 → S2 实证研究与决策 → S3 设计与方案评审 → S4 分阶段实施 → S5 集成验证 → S6 独立审查 → S7 验收与人工交接 |
| L5 | 高风险、长期影响（默认含人工验收） | 9 | S1 基线护栏范围 → S2 假设与最低成本实验 → S3 决策记录与方案评审 → S4 回滚与可观测设计 → S5 小步实施 → S6 端到端与回归验证 → S7 护栏与失效场景验证 → S8 文档更新与复盘 → S9 验收与人工交接 |

每一步包含 `objective`、`actions`、`inputs`、`deliverables`、`evidenceRequired` 与 `acceptance`；最终步的验收项与任务级 `acceptance` 一致。`task create --json` 返回完整计划摘要，`next` 只返回当前步骤，避免小模型提前执行后续步骤。

## 核心技能格式速览

### 设计原则 `docs/PRINCIPLES.md`

`## P1 标题` + `- 原则:`、`- 取舍依据:`、`- 代价:`、`- 适用边界:`、`- 状态:`（active/draft/deprecated）、可选 `- 关联目标: G1, G2`。未写代价或只写口号会被检查器拒绝。详见 `skills/design-principles/`。

### 项目目标 `docs/GOALS.md`

`## G1 标题` + `- 指标:`、`- 基线:`、`- 基线实测日期:`、`- 目标值:`、`- 目标日期:`、`- 护栏:`、`- 度量方式:`、`- 状态:`。已实测基线必须含数值且日期未过期；未知写 `待测` 且日期也写 `待测`（提示 `BASELINE_PENDING`，不编造）。详见 `skills/project-goals/`。

### 实证研究 `docs/research/R-*.md`

一级标题含 `R-####`；元数据含 `创建日期` 与 `结论`（严格 `adopt` / `adapt` / `reject` / `ask`）；章节：`关联原则`、`关联目标`、`假设`、`可证伪预测`、`最低成本实验`、`指标`、`证据`、`结论说明`。证据条目必须有 `id`、`path`、`observedAt`、`summary`（可选 `expiresAt`、`sha256`）；文件缺失、为空、哈希不符或过期均失败。详见 `skills/empirical-research/`。

### 架构与决策记录

- `docs/ARCHITECTURE.md` 必须含 `概览`、`组件`、`数据与持久化`、`决策记录` 章节。
- `docs/decisions/ADR-*.md`：一级标题 `# ADR-0001 标题`；元数据 `状态`（proposed/accepted/superseded/rejected）、`日期`、`关联原则`、`关联目标`；章节 `背景`、`决策`、`后果`。
- 所有文档禁止占位符；`P#`/`G#`/`R-####`/`ADR-####` 引用必须真实存在（`project check` 全局扫描；代码块内除外）。

## 宿主接入（Orca / DSH / WorkBuddy / 通用 CLI）

接入说明、提示词与单/多智能体交接模板位于 `adapters/`，**不修改全局配置**，不需要宿主 SDK：

- `adapters/orca.md`：Orca 单会话与多会话交接、协调者/执行者/人工负责人分工。
- `adapters/dsh.md`：DSH 项目级技能挂载与提示词接入说明（按本地 DSH 版本实际入口适配；不假设私有 API）。
- `adapters/workbuddy.md`：WorkBuddy 工作区级提示接入（UI 入口以本地版本为准）。
- `adapters/generic-cli.md`：通用 CLI + 任意模型/编排器的循环、退出码驱动与离线运行。
- `adapters/prompts/`：`single-agent.md`、`coordinator.md`、`worker.md`、`human-reviewer.md`。
- 单智能体交接：`skills/seekey-agent-toolkit/templates/handoff-single.md`；多智能体交接：`handoff-multi.md`。

### 本地实测与未实测项（截至 2026-12-31）

| 项目 | 状态 | 说明 |
| --- | --- | --- |
| fat JAR + 通用 CLI 全流程 | **已实测** | `tests/e2e.sh` 使用真实启动器/真实进程全部通过；JUnit 24 个测试通过 |
| `bin/sat.cmd`（Windows，含包内 jlink 运行时、无全局 Java） | **已实测** | 解压 `windows-x64.zip` 后，在 `JAVA_HOME` 为空且 PATH 不含 java 的环境启动并 `project check` 通过；中文/空格路径通过 |
| `bin/sat`（POSIX） | **Windows Git Bash 已实测** | 在同一环境完成全部端到端场景；Linux/macOS 未实测 |
| Windows jlink 运行时（Microsoft Build of OpenJDK 21.0.13.1，2026-11-17 LTS） | **已实测** | `dist/win-runtime/` 与 `windows-x64.zip` 内 `runtime/` 实际启动运行；运行时不依赖系统 Java |
| 便携 ZIP 解压离线运行 | **已实测** | 在 `tmp/` 隔离解压，取消代理环境变量，完成 L1 任务并 `verify`；解压根目录 `project check` 通过 |
| 复制到中文+空格路径后恢复 | **已实测** | 复制工作区后在新路径 `resume`、完成剩余步骤并 `verify`；删除证据后复验失败 |
| L4 人工验收 | **已实测** | 未决时退出 3，不完成；人工 `approve` 后完成；拒绝退回在 JUnit 中覆盖 |
| PowerShell 打包脚本 `build-dist.ps1` | **已实测** | 在 Windows PowerShell 中实际完成 Maven 测试打包，并生成便携 ZIP 与 Windows 运行时 ZIP；`build-runtime.ps1` 仅通过语法解析（实际运行时由 `build-runtime.sh` 在 Git Bash 用 JDK 21.0.13.1 生成） |
| Orca 宿主提示词/多 worker 适配 | **未实测（宿主端）** | 本次在 Orca 会话中开发并运行 CLI 测试，但未另起 Orca worker/小模型执行 `adapters/orca.md` 流程 |
| DSH 适配 | **未实测** | 当前环境未检测到 DSH 运行时 |
| WorkBuddy 适配 | **未实测** | 当前环境未检测到 WorkBuddy |
| Qwen4-35B-A3B 或其他小模型 | **未实测** | 本次按任务要求仅使用 DeepSeek 原厂 Flash 开发，不调用模型 API；单步上下文与预算由 CLI 测试验证，未做真实小模型推理评测 |
| Linux/macOS 运行时与打包 | **未实测** | 提供 POSIX 启动器、跨平台打包脚本与说明；需在对应系统复跑 `tests/e2e.sh` |

## 测试、示例与验收证据

```sh
# 单元/集成测试（JUnit 5）：24 个测试
cd sat-cli && mvn test && cd ..

# 构建交付物（含 Windows 运行时 ZIP，若已生成 dist/win-runtime）
bash packaging/build-runtime.sh      # 可选：当前平台 jlink 运行时
bash packaging/build-dist.sh         # 默认执行 mvn package

# 端到端（在 tmp/ 隔离执行，真实启动器/真实进程）
bash tests/e2e.sh
bash examples/run-example.sh
```

本次实际验证结果（可用上述命令复跑）：

- `mvn test`：**24 tests, 0 failures, 0 errors**（`CliContractTest` 4、`ConfigAndPathTest` 4、`DocsCheckTest` 9、`WorkflowTest` 7）。
- `tests/e2e.sh`：**E2E PASS**，覆盖正例/反例工作区、L2 全流程、缺失/失败/过期/删除/篡改证据、路径越界与 `command` 不执行、中文+空格路径复制恢复、L4 人工待审/批准、`research new` 草稿审计、便携 ZIP 解压离线运行、Windows jlink 运行时与 `sat.cmd`。摘要日志写入 `tmp/e2e-summary.log`，各命令 JSON 产物在 `tmp/e2e 工作 区/results/`。
- `examples/run-example.sh`：成功（输出见 `tmp/run-example.log`）。
- 自举工作区 `bin/sat project check --json`：通过（5 条原则、5 个目标、1 篇研究、1 条 ADR；3 条 `BASELINE_PENDING` 提示，无错误）。
- `v1.0.0` 发布物：从公开 `main` 的干净源码副本重新构建，使用 Windows x64 + Microsoft Build of OpenJDK 21.0.13.1 + Maven 3.9.16；两个 ZIP 解压后在中文+空格临时路径运行，Windows 包在清空 `JAVA_HOME` 且 PATH 不含 java 时由包内运行时启动，通用 ZIP 用系统 Java 21 运行；`SHA256SUMS` 与 Release 附件逐一核对一致。

## 已知限制

- **未做真实宿主/小模型端到端实测**：Orca 宿主端提示词流程、DSH、WorkBuddy、Qwen4-35B-A3B 等均未实测；仅提供文档、提示词与可机械验证的 CLI 契约。
- **不自动执行测试命令**：这是安全设计（P3/G5），SAT 只复验证据；执行者必须真实运行测试并保存输出。证据中的 `command` 与 `exitCode` 是执行者提交的元数据，SAT 能验证日志文件哈希/时限/状态，但无法独立证明命令与日志的因果关系——人工验收与代码审查仍需负责。
- **不提供认证机制**：人工决策依赖显式的 `reviewer`/`note` 声明，适合受信协作环境；SAT 不验证“reviewer 是否是真人”，需要宿主或组织流程约束。
- **单机单活**：没有数据库/服务端/锁机制；不要并发写同一工作区。多个任务可存在，但只有一个 `activeTaskId`；同一任务一次只能提交当前步骤，活动任务未完成时需 `--no-activate` 或先完成/切换。
- **Linux/macOS 未实测**：POSIX 启动器与脚本仅用通用 sh 能力，ZIP 可能不保留可执行位，需要 `chmod +x bin/sat` 或 `sh bin/sat`；请在目标系统复跑 `tests/e2e.sh`。
- **示例日期与长时限**：自举/示例配置用 3650 天窗口和 `2028-12-31` 目标日以保持离线样例可复现；复制到真实项目时应按实际周期调整，过期后重新测量基线并更新证据。
- **示例 Java 主类**：`examples/demo-workspace/src/main/java/com/example/demo/DemoApp.java` 仅用于演示包名/目录校验，不参与任务运行。
- **发布状态**：`v1.0.0` 已作为 GitHub 正式非预发布（Latest）Release 发布在公开仓库 `seekeyl/seekey-agent-toolkit`；未发布到任何包管理 registry 或市场。GitHub 自动生成源码归档，预编译资产由 Release 附件提供。

## 许可与致谢

理念参考 [frankchu91/elemental-agent-skills](https://github.com/frankchu91/elemental-agent-skills) 的技能/模板/清单/实例组织方式；本项目为原创中文实现，不复制其代码，也不依赖 Astra。
