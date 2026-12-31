package com.seekey.seekeyagenttoolkit.core;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * .sat/config.yaml 的结构。未知字段会被 Jackson 拒绝，避免拼写错误被静默忽略。
 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class Config {
    public Integer version = 1;
    public Project project = new Project();
    public Docs docs = new Docs();
    public Rules rules = new Rules();
    public ContextRules context = new ContextRules();

    public static final List<String> DEFAULT_PLACEHOLDERS = List.of(
            "TODO", "TBD", "PLACEHOLDER", "待填", "待补充", "待定", "\\{\\{[^}]+\\}\\}"
    );

    @JsonIgnoreProperties(ignoreUnknown = false)
    public static final class Project {
        public String name = "我的项目";
        public String root = ".";
        public String javaPackage = "com.example.demo";
        public String sourceRoot = "src/main/java";
        public String tempDir = "tmp";
    }

    @JsonIgnoreProperties(ignoreUnknown = false)
    public static final class Docs {
        public String principles = "docs/PRINCIPLES.md";
        public String goals = "docs/GOALS.md";
        public String architecture = "docs/ARCHITECTURE.md";
        public String researchDir = "docs/research";
        public String decisionsDir = "docs/decisions";
    }

    @JsonIgnoreProperties(ignoreUnknown = false)
    public static final class Rules {
        public List<String> placeholders = new ArrayList<>(DEFAULT_PLACEHOLDERS);
        public Integer baselineMaxAgeDays = 90;
        public Boolean requireGuardrail = true;
        public Integer evidenceMaxAgeDays = 14;
        public Long evidenceMaxBytes = 10_485_760L;
        public Long resultMaxBytes = 2_097_152L;
        public String requireGoalFromLevel = "L3";
        public String humanAcceptanceFromLevel = "L4";
        public Boolean researchRequirePrincipleRef = true;
        public Boolean researchRequireGoalRef = true;
        public Integer researchMinEvidence = 1;
    }

    @JsonIgnoreProperties(ignoreUnknown = false)
    public static final class ContextRules {
        public Integer maxChars = 3500;
    }
}
