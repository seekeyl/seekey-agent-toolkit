# 通用 CLI + 提示词接入（已实测）

不绑定任何宿主或模型 API：只要能运行 shell 命令并把 prompt 发给模型，就能使用 SAT。适合本地小模型、编辑器终端、CI runner 或自建编排器。

## 前提

- 已构建离线 fat JAR：`dist/seekey-agent-toolkit-1.0.0.jar`（或执行 `packaging/build-dist.sh` / `packaging/build-dist.ps1` 重新生成）；
- Java 21+（或使用打包的 Windows jlink 运行时）；
- 工作区在当前目录，或通过 `-C/--project` 指定。

## 启动方式

```sh
# Windows
bin\sat.cmd --help

# Git Bash / Linux / macOS（首次可能需要 chmod +x bin/sat）
bin/sat --help

# 直接运行 fat JAR（任意平台）
java -jar dist/seekey-agent-toolkit-1.0.0.jar --help
```

启动器会优先使用同目录包内/仓库内的运行时（`runtime/` 或 `dist/win-runtime/`），其次 `SAT_JAVA_HOME`、`JAVA_HOME`，最后 `PATH` 中的 `java`；不修改全局环境。

## 单智能体循环

```sh
export SAT="bin/sat"              # Windows 用 bin\sat.cmd
$SAT init --json
# 填写文档后
$SAT project check --json
$SAT task create --title "..." --level L2 --goal G1 --json
$SAT next --json
$SAT context --json --max-chars 2000
# 把 data.context 发给模型；模型执行当前步骤并输出 tmp/result.json
$SAT step submit --file tmp/result.json --json
$SAT resume --json
$SAT verify --json
```

把 `adapters/prompts/single-agent.md` 作为系统/任务提示；模型只需要返回证据与 `tmp/result.json`。由外部脚本（而不是模型）运行 `sat step submit` 时，证据必须由模型实际生成在 `tmp/` 或工作区文件中，不能伪造。

## 多智能体交接

- 协调者：`adapters/prompts/coordinator.md`。负责创建任务、读取 `next`、分派当前步骤、运行 `acceptance check`/`verify`、汇总。
- 执行者：`adapters/prompts/worker.md`。只接收 `context` 文本与结果模板，返回 `tmp/result.json` 与提交结果。
- 人工负责人：`adapters/prompts/human-reviewer.md`。只填写 `tmp/human-review.json` 的 `humanDecisions`。
- 所有角色通过工作区 `.sat/` 文件交接；复制整个工作区到新路径后运行 `sat resume --json` 即可恢复。

## 退出码驱动的编排

| 退出码 | 编排动作 |
| --- | --- |
| 0 | 继续：`next` 或下一步 |
| 1 | 失败：读 `errors[].code` 与 `hint`，让模型修复或人工处理；不要推进 |
| 2 | 参数/配置错误：修正命令或 `.sat/config.yaml` |
| 3 | 等待人工或阻塞：不要重试同一输入；转人工/协调者 |
| 4 | 内部错误：检查文件权限与磁盘，必要时设置 `SAT_DEBUG=1` |

## 离线运行

SAT 自身不访问网络、不调用模型 API、不执行外部命令。将 `dist/seekey-agent-toolkit-1.0.0.zip` 解压到隔离目录后，直接运行 `bin/sat` 或 `bin/sat.cmd` 即可；具体实测命令见 `tests/e2e.sh` 与 README。
