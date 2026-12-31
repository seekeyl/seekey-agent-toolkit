package com.seekey.seekeyagenttoolkit.core;

import com.fasterxml.jackson.core.JsonProcessingException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** 读取并校验 .sat/config.yaml。配置问题统一映射为退出码 2。 */
public final class ConfigLoader {
    private static final Set<String> JAVA_KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null", "var", "record", "sealed", "permits", "yield"
    );

    private ConfigLoader() {
    }

    public static Config load(Path configFile) {
        if (!Files.isRegularFile(configFile)) {
            throw new SatException(ExitCode.STATE, "NO_WORKSPACE",
                    "未找到 .sat/config.yaml，当前目录不是 SAT 工作区。", "先运行 sat init 初始化工作区。");
        }
        String text;
        try {
            text = Files.readString(configFile, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "CONFIG_READ", "无法读取配置 " + configFile + "：" + e.getMessage());
        }
        Config config;
        try {
            config = Json.yaml().readValue(text, Config.class);
        } catch (JsonProcessingException e) {
            throw new SatException(ExitCode.USAGE_CONFIG, "CONFIG_INVALID",
                    ".sat/config.yaml 不是合法 YAML 或包含未知字段：" + e.getOriginalMessage());
        }
        validate(config);
        return config;
    }

    public static void validate(Config c) {
        if (c == null) {
            throw configError("配置为空");
        }
        if (c.version == null || c.version != 1) {
            throw configError("version 必须为 1");
        }
        if (c.project == null) {
            throw configError("缺少 project 配置");
        }
        requireText(c.project.name, "project.name", 1, 100);
        requireText(c.project.root, "project.root", 1, 300);
        requireText(c.project.javaPackage, "project.javaPackage", 1, 200);
        requireText(c.project.sourceRoot, "project.sourceRoot", 1, 300);
        requireText(c.project.tempDir, "project.tempDir", 1, 300);
        validateJavaPackage(c.project.javaPackage);
        rejectControlChars(c.project.name, "project.name");
        if (".".equals(SafePaths.normalizeRelative(c.project.tempDir, "project.tempDir", true))) {
            throw configError("project.tempDir 不能指向项目根目录本身");
        }
        if (".".equals(SafePaths.normalizeRelative(c.project.sourceRoot, "project.sourceRoot", true))) {
            throw configError("project.sourceRoot 不能指向项目根目录本身");
        }

        if (c.docs == null) {
            throw configError("缺少 docs 配置");
        }
        requireText(c.docs.principles, "docs.principles", 1, 300);
        requireText(c.docs.goals, "docs.goals", 1, 300);
        requireText(c.docs.architecture, "docs.architecture", 1, 300);
        requireText(c.docs.researchDir, "docs.researchDir", 1, 300);
        requireText(c.docs.decisionsDir, "docs.decisionsDir", 1, 300);
        rejectControlChars(c.docs.principles + c.docs.goals + c.docs.architecture + c.docs.researchDir + c.docs.decisionsDir,
                "docs 路径");

        if (c.rules == null) {
            throw configError("缺少 rules 配置");
        }
        if (c.rules.placeholders == null || c.rules.placeholders.isEmpty()) {
            throw configError("rules.placeholders 不能为空；如不需要可配置一个不会命中的表达式");
        }
        for (String regex : c.rules.placeholders) {
            if (regex == null || regex.isEmpty()) {
                throw configError("rules.placeholders 不能包含空表达式");
            }
            try {
                Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            } catch (PatternSyntaxException e) {
                throw configError("rules.placeholders 含非法正则「" + regex + "」：" + e.getDescription());
            }
        }
        requirePositive(c.rules.baselineMaxAgeDays, "rules.baselineMaxAgeDays");
        requirePositive(c.rules.evidenceMaxAgeDays, "rules.evidenceMaxAgeDays");
        requirePositiveLong(c.rules.evidenceMaxBytes, "rules.evidenceMaxBytes", 104_857_600L);
        requirePositiveLong(c.rules.resultMaxBytes, "rules.resultMaxBytes", 52_428_800L);
        requirePositive(c.rules.researchMinEvidence, "rules.researchMinEvidence");
        if (c.rules.requireGuardrail == null) {
            throw configError("rules.requireGuardrail 不能为空");
        }
        if (c.rules.researchRequirePrincipleRef == null) {
            throw configError("rules.researchRequirePrincipleRef 不能为空");
        }
        if (c.rules.researchRequireGoalRef == null) {
            throw configError("rules.researchRequireGoalRef 不能为空");
        }
        parseLevelConfig(c.rules.requireGoalFromLevel, "rules.requireGoalFromLevel");
        parseLevelConfig(c.rules.humanAcceptanceFromLevel, "rules.humanAcceptanceFromLevel");

        if (c.context == null) {
            throw configError("缺少 context 配置");
        }
        requirePositive(c.context.maxChars, "context.maxChars");
        if (c.context.maxChars < 300) {
            throw configError("context.maxChars 至少为 300");
        }
        if (c.context.maxChars > 100_000) {
            throw configError("context.maxChars 不能超过 100000");
        }
    }

    private static Level parseLevelConfig(String raw, String field) {
        try {
            return Level.parse(raw);
        } catch (IllegalArgumentException e) {
            throw configError(field + " " + e.getMessage());
        }
    }

    public static void validateJavaPackage(String pkg) {
        if (pkg == null || pkg.isBlank()) {
            throw configError("project.javaPackage 不能为空");
        }
        if (pkg.startsWith(".") || pkg.endsWith(".") || pkg.contains("..")) {
            throw configError("project.javaPackage 不合法：「" + pkg + "」");
        }
        String[] segments = pkg.split("\\.", -1);
        for (String segment : segments) {
            if (!segment.matches("[A-Za-z_][A-Za-z0-9_]*") || JAVA_KEYWORDS.contains(segment)) {
                throw configError("project.javaPackage 不是合法 Java 包名：「" + pkg + "」");
            }
        }
    }

    private static void requireText(String value, String field, int min, int max) {
        if (value == null || value.isBlank()) {
            throw configError(field + " 不能为空");
        }
        if (value.trim().length() < min || value.trim().length() > max) {
            throw configError(field + " 长度需在 " + min + "-" + max + " 之间");
        }
        if (value.contains("{") && value.contains("}}")) {
            throw configError(field + " 不能包含模板占位符");
        }
    }

    private static void rejectControlChars(String value, String field) {
        if (value == null) {
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7f) {
                throw configError(field + " 不能包含控制字符");
            }
        }
    }

    private static void requirePositive(Integer value, String field) {
        if (value == null || value < 1) {
            throw configError(field + " 必须为正整数");
        }
    }

    private static void requirePositiveLong(Long value, String field, long max) {
        if (value == null || value < 1 || value > max) {
            throw configError(field + " 必须在 1-" + max + " 之间");
        }
    }

    private static SatException configError(String message) {
        return new SatException(ExitCode.USAGE_CONFIG, "CONFIG_INVALID", "配置错误：" + message);
    }
}
