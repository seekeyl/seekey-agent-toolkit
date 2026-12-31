package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.core.AtomicFiles;
import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ConfigLoader;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Json;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.core.WorkspaceLocator;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** sat init：幂等生成配置、目录、模板；任何已存在文件都不会被覆盖。 */
public final class InitService {
    private static final String TPL_PRINCIPLES = "/skills/design-principles/templates/PRINCIPLES.template.md";
    private static final String TPL_GOALS = "/skills/project-goals/templates/GOALS.template.md";
    private static final String TPL_ARCH = "/skills/seekey-agent-toolkit/templates/ARCHITECTURE.template.md";
    private static final String TPL_RESEARCH_README = "/skills/empirical-research/templates/research-README.md";
    private static final String TPL_DECISIONS_README = "/skills/seekey-agent-toolkit/templates/decisions-README.md";

    private InitService() {
    }

    public static CliResult init(Path start, String nameOption, String javaPackageOption, String tempDirOption, Clock clock) {
        Path wsDir = WorkspaceLocator.initTarget(start);
        boolean configExisted = Files.isRegularFile(wsDir.resolve(".sat").resolve("config.yaml"));
        Config config;
        boolean optionsIgnored = false;
        if (configExisted) {
            config = ConfigLoader.load(wsDir.resolve(".sat").resolve("config.yaml"));
            optionsIgnored = nameOption != null || javaPackageOption != null || tempDirOption != null;
        } else {
            try {
                Files.createDirectories(wsDir);
            } catch (IOException e) {
                throw new SatException(ExitCode.INTERNAL, "INIT_DIR", "无法创建初始化目录：" + e.getMessage());
            }
            config = new Config();
            String dirName = wsDir.getFileName() == null ? "" : wsDir.getFileName().toString();
            config.project.name = nameOption != null ? nameOption.trim() : (dirName.isBlank() ? "我的项目" : dirName);
            if (javaPackageOption != null) {
                config.project.javaPackage = javaPackageOption.trim();
            }
            if (tempDirOption != null) {
                config.project.tempDir = tempDirOption.trim();
            }
            ConfigLoader.validate(config);
        }
        Workspace ws = Workspace.open(wsDir, config);

        List<String> createdDirs = new ArrayList<>();
        ensureDir(ws.workspace(), createdDirs);
        ensureDir(ws.stateDir(), createdDirs);
        ensureDir(ws.tasksDir(), createdDirs);
        ensureDir(ws.evidenceDir(), createdDirs);
        ensureDir(ws.projectRoot(), createdDirs);
        ensureDir(ws.tempDir(), createdDirs);
        ensureDir(ws.principlesFile().getParent(), createdDirs);
        ensureDir(ws.goalsFile().getParent(), createdDirs);
        ensureDir(ws.architectureFile().getParent(), createdDirs);
        ensureDir(ws.researchDir(), createdDirs);
        ensureDir(ws.decisionsDir(), createdDirs);

        List<String> createdFiles = new ArrayList<>();
        List<String> skippedFiles = new ArrayList<>();
        putIfAbsent(ws, ws.configFile(), renderConfig(config), createdFiles, skippedFiles);
        TaskIndex emptyIndex = IndexService.buildIndex(ws, List.of(), null, clock);
        putIfAbsent(ws, ws.indexFile(), Json.pretty(emptyIndex), createdFiles, skippedFiles);
        putIfAbsent(ws, ws.principlesFile(), resource(TPL_PRINCIPLES), createdFiles, skippedFiles);
        putIfAbsent(ws, ws.goalsFile(), resource(TPL_GOALS), createdFiles, skippedFiles);
        putIfAbsent(ws, ws.architectureFile(), resource(TPL_ARCH), createdFiles, skippedFiles);
        putIfAbsent(ws, ws.researchDir().resolve("README.md"), resource(TPL_RESEARCH_README), createdFiles, skippedFiles);
        putIfAbsent(ws, ws.decisionsDir().resolve("README.md"), resource(TPL_DECISIONS_README), createdFiles, skippedFiles);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("workspace", ws.workspace().toString().replace('\\', '/'));
        data.put("projectRoot", ws.projectRoot().toString().replace('\\', '/'));
        data.put("tempDir", ws.stored(ws.tempDir()));
        data.put("configExisted", configExisted);
        data.put("createdDirs", createdDirs);
        data.put("createdFiles", createdFiles);
        data.put("skippedFiles", skippedFiles);

        boolean nothingNew = createdFiles.isEmpty() && createdDirs.isEmpty();
        String summary = nothingNew
                ? "工作区已初始化，所有文件均已存在；保持原样（幂等）。"
                : "初始化完成：新建 " + createdFiles.size() + " 个文件、" + createdDirs.size() + " 个目录；已有内容未被覆盖。";
        CliResult result = CliResult.of("init", ExitCode.OK, true, summary).data(data);
        if (optionsIgnored) {
            result.warning(CheckIssue.warning("INIT_OPTIONS_IGNORED", ".sat/config.yaml",
                    "配置已存在，本次 --name/--java-package/--temp-dir 未生效（不覆盖已有配置）"));
        }
        if (!skippedFiles.isEmpty()) {
            result.lines.add("保留已有文件：" + String.join("、", skippedFiles));
        }
        if (!createdFiles.isEmpty()) {
            result.lines.add("新建文件：" + String.join("、", createdFiles));
        }
        if (!configExisted) {
            result.lines.add("下一步：填写 docs/PRINCIPLES.md 与 docs/GOALS.md（替换全部 {{...}} 占位符），再运行 sat project check。");
        } else {
            result.lines.add("可运行 sat project check 查看当前文档状态。");
        }
        return result;
    }

    private static void ensureDir(Path dir, List<String> createdDirs) {
        if (dir == null) {
            return;
        }
        if (!Files.isDirectory(dir)) {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new SatException(ExitCode.INTERNAL, "INIT_DIR", "无法创建目录 " + dir + "：" + e.getMessage());
            }
            createdDirs.add(dir.toString().replace('\\', '/'));
        }
    }

    private static void putIfAbsent(Workspace ws, Path target, String content, List<String> created, List<String> skipped) {
        String rel = ws.stored(target);
        if (AtomicFiles.writeStringIfAbsent(ws.tempDir(), target, content)) {
            created.add(rel);
        } else {
            skipped.add(rel);
        }
    }

    private static String resource(String path) {
        try (InputStream in = InitService.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new SatException(ExitCode.INTERNAL, "TEMPLATE_MISSING", "内置模板缺失：" + path,
                        "确认使用完整分发包或重新构建 fat JAR");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "TEMPLATE_READ", "读取内置模板失败：" + e.getMessage());
        }
    }

    private static String renderConfig(Config c) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Seekey Agent Toolkit (SAT) 工作区配置\n");
        sb.append("# 所有路径字段必须是项目内相对路径，使用 / 分隔；禁止绝对路径与 ..。\n");
        sb.append("version: 1\n");
        sb.append("project:\n");
        sb.append("  name: ").append(Json.quoteYaml(c.project.name)).append('\n');
        sb.append("  root: ").append(Json.quoteYaml(".")).append("            # 项目内容根目录（相对 .sat 所在目录），必须在工作区内\n");
        sb.append("  javaPackage: ").append(Json.quoteYaml(c.project.javaPackage)).append('\n');
        sb.append("  sourceRoot: ").append(Json.quoteYaml(c.project.sourceRoot)).append('\n');
        sb.append("  tempDir: ").append(Json.quoteYaml(c.project.tempDir)).append("                 # 所有临时产物统一写入该目录\n");
        sb.append("docs:\n");
        sb.append("  principles: ").append(Json.quoteYaml(c.docs.principles)).append('\n');
        sb.append("  goals: ").append(Json.quoteYaml(c.docs.goals)).append('\n');
        sb.append("  architecture: ").append(Json.quoteYaml(c.docs.architecture)).append('\n');
        sb.append("  researchDir: ").append(Json.quoteYaml(c.docs.researchDir)).append('\n');
        sb.append("  decisionsDir: ").append(Json.quoteYaml(c.docs.decisionsDir)).append('\n');
        sb.append("rules:\n");
        sb.append("  placeholders:\n");
        for (String pattern : c.rules.placeholders) {
            sb.append("    - ").append(Json.quoteYaml(pattern)).append('\n');
        }
        sb.append("  baselineMaxAgeDays: ").append(c.rules.baselineMaxAgeDays).append('\n');
        sb.append("  requireGuardrail: ").append(c.rules.requireGuardrail).append('\n');
        sb.append("  evidenceMaxAgeDays: ").append(c.rules.evidenceMaxAgeDays).append('\n');
        sb.append("  evidenceMaxBytes: ").append(c.rules.evidenceMaxBytes).append('\n');
        sb.append("  resultMaxBytes: ").append(c.rules.resultMaxBytes).append('\n');
        sb.append("  requireGoalFromLevel: ").append(Json.quoteYaml(c.rules.requireGoalFromLevel)).append('\n');
        sb.append("  humanAcceptanceFromLevel: ").append(Json.quoteYaml(c.rules.humanAcceptanceFromLevel)).append('\n');
        sb.append("  researchRequirePrincipleRef: ").append(c.rules.researchRequirePrincipleRef).append('\n');
        sb.append("  researchRequireGoalRef: ").append(c.rules.researchRequireGoalRef).append('\n');
        sb.append("  researchMinEvidence: ").append(c.rules.researchMinEvidence).append('\n');
        sb.append("context:\n");
        sb.append("  maxChars: ").append(c.context.maxChars).append('\n');
        return sb.toString();
    }
}
