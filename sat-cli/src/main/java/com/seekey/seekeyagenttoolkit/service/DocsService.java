package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.check.ArchitectureChecker;
import com.seekey.seekeyagenttoolkit.check.DecisionChecker;
import com.seekey.seekeyagenttoolkit.check.GoalsChecker;
import com.seekey.seekeyagenttoolkit.check.MarkdownUtil;
import com.seekey.seekeyagenttoolkit.check.PrinciplesChecker;
import com.seekey.seekeyagenttoolkit.check.ReferenceChecker;
import com.seekey.seekeyagenttoolkit.check.ResearchChecker;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.DecisionRecord;
import com.seekey.seekeyagenttoolkit.model.Goal;
import com.seekey.seekeyagenttoolkit.model.Principle;
import com.seekey.seekeyagenttoolkit.model.ResearchDocument;
import org.commonmark.node.Document;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 一次性加载并交叉校验全部项目文档（原则、目标、研究、架构、ADR、引用）。 */
public final class DocsService {
    private static final Pattern R_FILE = Pattern.compile("^(R-\\d{4,})(?:-|\\.md$)");
    private static final Pattern ADR_FILE = Pattern.compile("^(ADR-\\d{4,})(?:-|\\.md$)");

    private DocsService() {
    }

    public static DocsBundle loadAll(Workspace ws, Clock clock) {
        DocsBundle b = new DocsBundle();
        CheckReport report = b.report;

        // 1) 原则与目标先解析，提供后续引用集合
        String principlesPath = ws.stored(ws.principlesFile());
        String principlesContent = readIfExists(ws.principlesFile(), report, principlesPath, "PRINCIPLES_MISSING", "先运行 sat init 并填写 docs/PRINCIPLES.md");
        if (principlesContent != null) {
            PrinciplesChecker.Result r = PrinciplesChecker.parse(principlesContent, principlesPath, ws.config());
            b.principlesResult = r;
            b.principles.addAll(r.principles());
            b.principleContents.put(principlesPath, principlesContent);
            for (Principle p : r.principles()) {
                b.principleIds.add(p.id());
            }
        }

        String goalsPath = ws.stored(ws.goalsFile());
        String goalsContent = readIfExists(ws.goalsFile(), report, goalsPath, "GOALS_MISSING", "先运行 sat init 并填写 docs/GOALS.md");
        if (goalsContent != null) {
            GoalsChecker.Result r = GoalsChecker.parse(goalsContent, goalsPath, ws.config(), clock);
            b.goalsResult = r;
            b.goals.addAll(r.goals());
            b.goalContents.put(goalsPath, goalsContent);
            for (Goal g : r.goals()) {
                b.goalIds.add(g.id());
            }
        }

        // 2) 架构文档
        String archPath = ws.stored(ws.architectureFile());
        String archContent = readIfExists(ws.architectureFile(), report, archPath, "ARCH_MISSING", "先运行 sat init 并填写 docs/ARCHITECTURE.md");
        if (archContent != null) {
            CheckReport archReport = ArchitectureChecker.check(archPath, archContent, ws.config());
            b.architectureReport = archReport;
            b.archContent = archContent;
        }

        // 3) 研究文档：独立 audit 与全量检查共用 ResearchChecker；存在性引用在此校验
        Path researchDir = ws.researchDir();
        String researchDirRel = ws.stored(researchDir);
        List<Path> researchFiles = new ArrayList<>();
        if (!Files.isDirectory(researchDir)) {
            report.error("RESEARCH_DIR_MISSING", researchDirRel, "研究目录不存在：" + researchDirRel, "运行 sat init 创建目录");
        } else {
            researchFiles = listMarkdown(researchDir, "R-");
        }
        for (Path file : researchFiles) {
            String fileName = file.getFileName().toString();
            String rel = ws.stored(file);
            String content = readIfExists(file, report, rel, "RESEARCH_READ", null);
            if (content == null) {
                continue;
            }
            ResearchChecker.Result r = ResearchChecker.parseAndCheck(ws, fileName, rel, content, ws.config(), clock,
                    b.principleIds, b.goalIds);
            b.researchResults.add(r);
            b.researches.add(r.document());
            b.researchContents.put(rel, content);
            if (!r.document().id().isBlank()) {
                b.researchIds.add(r.document().id());
            }
            String fileId = fileId(fileName, R_FILE);
            if (fileId != null) {
                b.researchIds.add(fileId);
            }
        }

        // 4) 决策记录
        Path decisionsDir = ws.decisionsDir();
        String decisionsDirRel = ws.stored(decisionsDir);
        List<Path> decisionFiles = new ArrayList<>();
        if (!Files.isDirectory(decisionsDir)) {
            report.error("DECISIONS_DIR_MISSING", decisionsDirRel, "决策记录目录不存在：" + decisionsDirRel, "运行 sat init 创建目录");
        } else {
            decisionFiles = listMarkdown(decisionsDir, "ADR-");
        }
        for (Path file : decisionFiles) {
            String fileName = file.getFileName().toString();
            String rel = ws.stored(file);
            String content = readIfExists(file, report, rel, "ADR_READ", null);
            if (content == null) {
                continue;
            }
            DecisionChecker.Result r = DecisionChecker.parseAndCheck(fileName, rel, content, ws.config(), clock);
            b.decisionResults.add(r);
            b.decisions.add(r.record());
            b.decisionContents.put(rel, content);
            if (!r.record().id().isBlank()) {
                b.adrIds.add(r.record().id());
            }
            String fileId = fileId(fileName, ADR_FILE);
            if (fileId != null) {
                b.adrIds.add(fileId);
            }
        }

        // 重名检查
        reportDuplicates(report, b.researchResults.stream().map(x -> x.document().id()).toList(), researchDirRel, "RESEARCH_DUPLICATE");
        reportDuplicates(report, b.decisionResults.stream().map(x -> x.record().id()).toList(), decisionsDirRel, "ADR_DUPLICATE");

        // 5) 合并文档本地校验报告
        if (b.principlesResult != null) {
            report.merge(b.principlesResult.report());
        }
        if (b.goalsResult != null) {
            report.merge(b.goalsResult.report());
        }
        if (b.architectureReport != null) {
            report.merge(b.architectureReport);
        }
        for (ResearchChecker.Result r : b.researchResults) {
            report.merge(r.report());
        }
        for (DecisionChecker.Result r : b.decisionResults) {
            report.merge(r.report());
        }

        // 6) 全局引用检查：研究文档的 P/G 已由 ResearchChecker 校验，避免重复报错
        for (var e : b.principleContents.entrySet()) {
            ReferenceChecker.scan(report, e.getKey(), e.getValue(), b.principleIds, b.goalIds, b.researchIds, b.adrIds);
        }
        for (var e : b.goalContents.entrySet()) {
            ReferenceChecker.scan(report, e.getKey(), e.getValue(), b.principleIds, b.goalIds, b.researchIds, b.adrIds);
        }
        if (b.archContent != null) {
            ReferenceChecker.scan(report, archPath, b.archContent, b.principleIds, b.goalIds, b.researchIds, b.adrIds);
        }
        for (var e : b.researchContents.entrySet()) {
            ReferenceChecker.scan(report, e.getKey(), e.getValue(), b.principleIds, b.goalIds, b.researchIds, b.adrIds,
                    false, true, true);
        }
        for (var e : b.decisionContents.entrySet()) {
            ReferenceChecker.scan(report, e.getKey(), e.getValue(), b.principleIds, b.goalIds, b.researchIds, b.adrIds);
        }
        return b;
    }

    private static void reportDuplicates(CheckReport report, List<String> ids, String path, String code) {
        Set<String> seen = new LinkedHashSet<>();
        for (String id : ids) {
            if (id != null && !id.isBlank() && !seen.add(id)) {
                report.error(code, path, "编号重复：" + id);
            }
        }
    }

    public static String readIfExists(Path file, CheckReport report, String relPath, String missingCode, String hint) {
        if (!Files.isRegularFile(file)) {
            report.error(missingCode, relPath, "必需文件不存在：" + relPath, hint);
            return null;
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            report.error("FILE_READ", relPath, "无法读取文件：" + e.getMessage());
            return null;
        }
    }

    public static List<Path> listMarkdown(Path dir, String prefix) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.startsWith(prefix) && name.endsWith(".md");
                    })
                    .sorted((a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new SatException(com.seekey.seekeyagenttoolkit.core.ExitCode.INTERNAL, "LIST_FAILED",
                    "无法列出目录 " + dir + "：" + e.getMessage());
        }
    }

    private static String fileId(String fileName, Pattern pattern) {
        Matcher m = pattern.matcher(fileName);
        return m.find() ? m.group(1) : null;
    }

    /** 读取仅用于引用/模板的 P/G 编号；文件缺失或格式错误时返回已解析出的编号，不抛异常。 */
    public static Set<String> principleIdsLenient(Workspace ws) {
        Set<String> ids = new LinkedHashSet<>();
        Path file = ws.principlesFile();
        if (!Files.isRegularFile(file)) {
            return ids;
        }
        try {
            PrinciplesChecker.Result r = PrinciplesChecker.parse(Files.readString(file, StandardCharsets.UTF_8),
                    ws.stored(file), ws.config());
            for (Principle p : r.principles()) {
                ids.add(p.id());
            }
        } catch (IOException ignored) {
            // 独立命令会自行报告不可读
        }
        return ids;
    }

    public static Set<String> goalIdsLenient(Workspace ws, Clock clock) {
        Set<String> ids = new LinkedHashSet<>();
        Path file = ws.goalsFile();
        if (!Files.isRegularFile(file)) {
            return ids;
        }
        try {
            GoalsChecker.Result r = GoalsChecker.parse(Files.readString(file, StandardCharsets.UTF_8),
                    ws.stored(file), ws.config(), clock);
            for (Goal g : r.goals()) {
                ids.add(g.id());
            }
        } catch (IOException ignored) {
            // 忽略
        }
        return ids;
    }

    public static Set<String> researchIdsLenient(Workspace ws) {
        Set<String> ids = new LinkedHashSet<>();
        for (Path file : listMarkdown(ws.researchDir(), "R-")) {
            String name = file.getFileName().toString();
            String fileId = fileId(name, R_FILE);
            if (fileId != null) {
                ids.add(fileId);
            }
            try {
                Document doc = MarkdownUtil.parse(Files.readString(file, StandardCharsets.UTF_8));
                String h1 = MarkdownUtil.title(doc);
                Matcher m = Pattern.compile("^(R-\\d{4,})[\\s:：\\-]+").matcher(h1);
                if (m.find()) {
                    ids.add(m.group(1));
                }
            } catch (IOException ignored) {
                // 忽略
            }
        }
        return ids;
    }

    public static Set<String> adrIdsLenient(Workspace ws) {
        Set<String> ids = new LinkedHashSet<>();
        for (Path file : listMarkdown(ws.decisionsDir(), "ADR-")) {
            String fileId = fileId(file.getFileName().toString(), ADR_FILE);
            if (fileId != null) {
                ids.add(fileId);
            }
            try {
                Document doc = MarkdownUtil.parse(Files.readString(file, StandardCharsets.UTF_8));
                String h1 = MarkdownUtil.title(doc);
                Matcher m = Pattern.compile("^(ADR-\\d{4,})[\\s:：\\-]+").matcher(h1);
                if (m.find()) {
                    ids.add(m.group(1));
                }
            } catch (IOException ignored) {
                // 忽略
            }
        }
        return ids;
    }

    public static final class DocsBundle {
        public final CheckReport report = new CheckReport();
        public PrinciplesChecker.Result principlesResult;
        public GoalsChecker.Result goalsResult;
        public CheckReport architectureReport;
        public final List<ResearchChecker.Result> researchResults = new ArrayList<>();
        public final List<DecisionChecker.Result> decisionResults = new ArrayList<>();
        public final List<Principle> principles = new ArrayList<>();
        public final List<Goal> goals = new ArrayList<>();
        public final List<ResearchDocument> researches = new ArrayList<>();
        public final List<DecisionRecord> decisions = new ArrayList<>();
        public final Set<String> principleIds = new LinkedHashSet<>();
        public final Set<String> goalIds = new LinkedHashSet<>();
        public final Set<String> researchIds = new LinkedHashSet<>();
        public final Set<String> adrIds = new LinkedHashSet<>();
        public final java.util.Map<String, String> principleContents = new java.util.LinkedHashMap<>();
        public final java.util.Map<String, String> goalContents = new java.util.LinkedHashMap<>();
        public final java.util.Map<String, String> researchContents = new java.util.LinkedHashMap<>();
        public final java.util.Map<String, String> decisionContents = new java.util.LinkedHashMap<>();
        public String archContent;
    }
}
