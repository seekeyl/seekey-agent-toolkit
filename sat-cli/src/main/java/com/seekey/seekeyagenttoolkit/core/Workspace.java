package com.seekey.seekeyagenttoolkit.core;

import java.nio.file.Files;
import java.nio.file.Path;

/** 已解析并校验路径的 SAT 工作区。workspace 为 .sat 所在目录；projectRoot 由 project.root 指定。 */
public final class Workspace {
    private final Path workspace;
    private final Config config;
    private final Path stateDir;
    private final Path projectRoot;
    private final String rootRel;

    private Workspace(Path workspace, Config config) {
        this.workspace = workspace.toAbsolutePath().normalize();
        this.config = config;
        this.stateDir = this.workspace.resolve(".sat").normalize();
        String normalizedRoot = SafePaths.normalizeRelative(config.project.root, "project.root", true);
        // 先确认 root 不越出 workspace（含符号链接/联接检查）
        SafePaths.resolveInside(this.workspace, normalizedRoot, "project.root", true);
        this.rootRel = normalizedRoot;
        this.projectRoot = ".".equals(normalizedRoot) ? this.workspace : this.workspace.resolve(normalizedRoot).normalize();
        // 提前校验所有配置路径字段，确保非法路径在读取前即失败
        validateConfiguredPaths();
    }

    public static Workspace open(Path workspaceDir, Config config) {
        return new Workspace(workspaceDir, config);
    }

    private void validateConfiguredPaths() {
        projectPath(config.project.sourceRoot, "project.sourceRoot", false);
        projectPath(config.project.tempDir, "project.tempDir", false);
        projectPath(config.docs.principles, "docs.principles", false);
        projectPath(config.docs.goals, "docs.goals", false);
        projectPath(config.docs.architecture, "docs.architecture", false);
        projectPath(config.docs.researchDir, "docs.researchDir", true);
        projectPath(config.docs.decisionsDir, "docs.decisionsDir", true);
    }

    /**
     * 解析相对于 projectRoot 的路径：把 root 与 rel 组合后以 workspace 为安全边界校验。
     */
    public Path projectPath(String relative, String field, boolean allowDot) {
        String rel = SafePaths.normalizeRelative(relative, field, allowDot);
        String combined;
        String effectiveRel;
        if (".".equals(rootRel)) {
            combined = rel;
            effectiveRel = rel;
        } else if (".".equals(rel)) {
            combined = rootRel;
            effectiveRel = ".";
        } else {
            combined = rootRel + "/" + rel;
            effectiveRel = rel;
        }
        Path resolved = SafePaths.resolveInside(workspace, combined, field, true);
        return ".".equals(effectiveRel) ? projectRoot : resolved;
    }

    public Path workspace() {
        return workspace;
    }

    public Config config() {
        return config;
    }

    public Path stateDir() {
        return stateDir;
    }

    public Path configFile() {
        return stateDir.resolve("config.yaml");
    }

    public Path indexFile() {
        return stateDir.resolve("index.json");
    }

    public Path tasksDir() {
        return stateDir.resolve("tasks");
    }

    public Path evidenceDir() {
        return stateDir.resolve("evidence");
    }

    public Path projectRoot() {
        return projectRoot;
    }

    public Path tempDir() {
        return projectPath(config.project.tempDir, "project.tempDir", false);
    }

    public Path sourceRoot() {
        return projectPath(config.project.sourceRoot, "project.sourceRoot", false);
    }

    public Path principlesFile() {
        return projectPath(config.docs.principles, "docs.principles", false);
    }

    public Path goalsFile() {
        return projectPath(config.docs.goals, "docs.goals", false);
    }

    public Path architectureFile() {
        return projectPath(config.docs.architecture, "docs.architecture", false);
    }

    public Path researchDir() {
        return projectPath(config.docs.researchDir, "docs.researchDir", true);
    }

    public Path decisionsDir() {
        return projectPath(config.docs.decisionsDir, "docs.decisionsDir", true);
    }

    public String stored(Path path) {
        return SafePaths.toStoredRelative(workspace, path);
    }

    /** 结果文件 --file：相对于 workspace 解析（绝对路径也必须在 workspace 内）。 */
    public Path resolveResultFile(String raw) {
        return SafePaths.resolveInputFile(workspace, raw, "file");
    }

    /** 证据来源路径：要求相对 workspace、非绝对、无 ..，且真实路径不越界。 */
    public Path resolveEvidenceSource(String raw) {
        String rel;
        try {
            rel = SafePaths.normalizeRelative(raw, "evidence.path", false);
        } catch (SatException e) {
            throw SafePaths.evidencePathError(e.getMessage());
        }
        Path candidate = workspace.resolve(rel).normalize();
        if (!candidate.startsWith(workspace)) {
            throw SafePaths.evidencePathError("越出工作区：" + raw);
        }
        if (!Files.exists(candidate)) {
            throw new SatException(com.seekey.seekeyagenttoolkit.core.ExitCode.CHECK_FAILED,
                    "EVIDENCE_MISSING", "证据文件不存在：" + raw);
        }
        try {
            Path real = candidate.toRealPath();
            if (!real.startsWith(workspace.toRealPath())) {
                throw SafePaths.evidencePathError("通过符号链接/联接越出工作区：" + raw);
            }
            if (!Files.isRegularFile(real)) {
                throw SafePaths.evidencePathError("不是常规文件：" + raw);
            }
            return real;
        } catch (java.io.IOException e) {
            throw new SatException(com.seekey.seekeyagenttoolkit.core.ExitCode.CHECK_FAILED,
                    "EVIDENCE_MISSING", "证据文件不存在或不可访问：" + raw);
        }
    }
}
