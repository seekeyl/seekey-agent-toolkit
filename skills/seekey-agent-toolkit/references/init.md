# 流程 init：初始化与文档基线

## 目标

在当前项目建立可离线运行的 SAT 工作区，并让 `docs/PRINCIPLES.md`、`docs/GOALS.md`、`docs/ARCHITECTURE.md` 通过检查。已有内容绝不覆盖。

## 步骤

1. 确认目标目录。执行 `sat init --json`（默认当前目录，或 `sat -C <目录> init --json`）。
   - 首次生成 `.sat/config.yaml`、`.sat/index.json`、模板文档、`docs/research/README.md`、`docs/decisions/README.md` 与临时目录 `tmp/`。
   - 再次运行是幂等的：已存在的文件保持原样，只补缺失项；`--name/--java-package/--temp-dir` 不会覆盖已有配置。
2. 按需加载 `../design-principles/SKILL.md` 填写 `docs/PRINCIPLES.md`（至少一条真实 P 原则）。
3. 按需加载 `../project-goals/SKILL.md` 填写 `docs/GOALS.md`（至少一条真实 G 目标；未知基线写“待测”）。
4. 填写 `docs/ARCHITECTURE.md` 的四个必需章节：概览、组件、数据与持久化、决策记录。
5. 如需配置规则，编辑 `.sat/config.yaml`：`project.javaPackage`、`project.root`、`project.tempDir`、`docs.*`、`rules.*`、`context.maxChars`。只使用工作区内相对路径。
6. 校验：`sat principles check --json`、`sat goals check --json`、`sat research audit --json`、`sat project check --json`。

## 注意

- 模板含 `{{...}}` 占位符，未替换前检查会失败，这是预期行为；不要删除检查。
- `project.root` 必须是工作区内相对路径（默认 `.`）；`project.tempDir` 不能指向根目录本身，且必须位于项目内。
- 如果已有 `.sat/config.yaml`，`init` 只读取它并保持原样；配置非法会以退出码 2 失败且不写入。
- `init` 不会连接网络、不会修改全局配置、不会执行任意命令。

## 完成标准

`sat project check --json` 退出码为 0（允许“基线待测”等提示，但不允许错误）。此时可进入 `analyze` 或 `research`。
