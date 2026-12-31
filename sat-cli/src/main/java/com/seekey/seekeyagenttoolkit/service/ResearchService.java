package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.check.PlaceholderScanner;
import com.seekey.seekeyagenttoolkit.check.ReferenceChecker;
import com.seekey.seekeyagenttoolkit.check.ResearchChecker;
import com.seekey.seekeyagenttoolkit.core.AtomicFiles;
import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** sat research new / audit。 */
public final class ResearchService {
    private static final String TEMPLATE = "/skills/empirical-research/templates/RESEARCH.template.md";
    private static final Pattern P_ID = Pattern.compile("^P[1-9]\\d*$");
    private static final Pattern G_ID = Pattern.compile("^G[1-9]\\d*$");
    private static final Pattern R_NUM = Pattern.compile("^R-(\\d{4,})$");

    private ResearchService() {
    }

    public static CliResult newResearch(Workspace ws, String title, List<String> principleArgs, List<String> goalArgs, Clock clock) {
        Config config = ws.config();
        if (title == null || title.isBlank()) {
            throw new SatException(ExitCode.CHECK_FAILED, "FIELD_MISSING", "--title 不能为空");
        }
        String cleanTitle = title.trim();
        if (cleanTitle.length() > 120) {
            throw new SatException(ExitCode.CHECK_FAILED, "FIELD_LENGTH", "--title 不能超过 120 字符");
        }
        for (int i = 0; i < cleanTitle.length(); i++) {
            char ch = cleanTitle.charAt(i);
            if (ch < 0x20 || ch == 0x7f) {
                throw new SatException(ExitCode.CHECK_FAILED, "FIELD_INVALID", "--title 不能包含控制字符");
            }
        }
        if (PlaceholderScanner.containsPlaceholder(cleanTitle, config)) {
            throw new SatException(ExitCode.CHECK_FAILED, "PLACEHOLDER", "--title 不能包含占位符");
        }
        Set<String> knownP = DocsService.principleIdsLenient(ws);
        Set<String> knownG = DocsService.goalIdsLenient(ws, clock);
        List<String> principles = validateRefs(principleArgs, P_ID, "--principle", "原则", knownP);
        List<String> goals = validateRefs(goalArgs, G_ID, "--goal", "目标", knownG);

        Path dir = ws.researchDir();
        if (!Files.isDirectory(dir)) {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new SatException(ExitCode.INTERNAL, "RESEARCH_DIR", "无法创建研究目录：" + e.getMessage());
            }
        }
        Set<String> existingIds = DocsService.researchIdsLenient(ws);
        long max = 0;
        for (String id : existingIds) {
            Matcher m = R_NUM.matcher(id);
            if (m.matches()) {
                max = Math.max(max, Long.parseLong(m.group(1)));
            }
        }
        String id = String.format("R-%04d", max + 1);
        String slug = slug(cleanTitle);
        String fileName = id + "-" + slug + ".md";
        Path target = dir.resolve(fileName).normalize();
        if (!target.startsWith(dir.normalize())) {
            throw new SatException(ExitCode.USAGE_CONFIG, "PATH_UNSAFE", "研究文档路径越界");
        }
        if (Files.exists(target)) {
            throw new SatException(ExitCode.STATE, "RESEARCH_EXISTS", "研究文档已存在：" + ws.stored(target));
        }
        LocalDate today = TimeUtil.today(clock);
        String content = resource(TEMPLATE)
                .replace("{{ID}}", id)
                .replace("{{TITLE}}", cleanTitle)
                .replace("{{DATE}}", today.toString())
                .replace("{{PRINCIPLES}}", refsBlock(principles, "P", "原则"))
                .replace("{{GOALS}}", refsBlock(goals, "G", "目标"));
        if (!AtomicFiles.writeStringIfAbsent(ws.tempDir(), target, content)) {
            throw new SatException(ExitCode.STATE, "RESEARCH_EXISTS", "研究文档已存在：" + ws.stored(target));
        }
        String rel = ws.stored(target);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("path", rel);
        data.put("createdDate", today.toString());
        data.put("templateFilled", false);
        data.put("nextCommand", "sat research audit");
        CliResult result = CliResult.of("research new", ExitCode.OK, true, "已创建研究文档模板：" + rel).data(data);
        result.lines.add("文档仍含 {{...}} 占位符，属于草稿；填写假设、实验、指标、证据、结论与结论说明后运行 sat research audit。");
        result.lines.add("结论必须四选一：adopt / adapt / reject / ask；必须引用真实 P/G 编号并附有效证据。");
        return result;
    }

    public static CliResult audit(Workspace ws, Clock clock) {
        CheckReport report = new CheckReport();
        Set<String> knownP = DocsService.principleIdsLenient(ws);
        Set<String> knownG = DocsService.goalIdsLenient(ws, clock);
        Set<String> knownR = DocsService.researchIdsLenient(ws);
        Set<String> knownAdr = DocsService.adrIdsLenient(ws);
        Path dir = ws.researchDir();
        List<Map<String, Object>> docs = new ArrayList<>();
        int count = 0;
        if (!Files.isDirectory(dir)) {
            report.error("RESEARCH_DIR_MISSING", ws.stored(dir), "研究目录不存在：" + ws.stored(dir), "运行 sat init");
        } else {
            for (Path file : DocsService.listMarkdown(dir, "R-")) {
                String fileName = file.getFileName().toString();
                String rel = ws.stored(file);
                String content;
                try {
                    content = Files.readString(file, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    report.error("FILE_READ", rel, "无法读取研究文档：" + e.getMessage());
                    continue;
                }
                count++;
                ResearchChecker.Result r = ResearchChecker.parseAndCheck(ws, fileName, rel, content, ws.config(), clock, knownP, knownG);
                CheckReport one = reportCopy(r.report());
                ReferenceChecker.scan(one, rel, content, knownP, knownG, knownR, knownAdr, false, true, true);
                report.merge(one);
                Map<String, Object> dm = new LinkedHashMap<>();
                dm.put("id", r.document().id());
                dm.put("file", rel);
                dm.put("title", r.document().title());
                dm.put("conclusion", r.document().conclusion().isBlank() ? null : r.document().conclusion());
                dm.put("ok", one.ok());
                dm.put("errors", one.errors());
                docs.add(dm);
            }
            if (count == 0) {
                report.warning("RESEARCH_EMPTY", ws.stored(dir), "研究目录下没有 R-*.md 文档；如需实证研究请运行 sat research new");
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("documents", docs);
        data.put("count", count);
        data.put("counts", Map.of("errors", report.errors().size(), "warnings", report.warnings().size()));
        int exit = report.ok() ? ExitCode.OK : ExitCode.CHECK_FAILED;
        String summary = report.ok()
                ? "研究审计通过：共 " + count + " 篇文档" + (report.warnings().isEmpty() ? "。" : "（含 " + report.warnings().size() + " 条提示）。")
                : "研究审计未通过：" + report.errors().size() + " 个错误，共 " + count + " 篇文档。";
        CliResult result = CliResult.of("research audit", exit, report.ok(), summary)
                .errors(report.errors()).warnings(report.warnings()).data(data);
        return result;
    }

    private static CheckReport reportCopy(CheckReport source) {
        CheckReport copy = new CheckReport();
        copy.merge(source);
        return copy;
    }

    private static List<String> validateRefs(List<String> rawArgs, Pattern pattern, String option, String label, Set<String> known) {
        List<String> result = new ArrayList<>();
        if (rawArgs == null) {
            return result;
        }
        for (String raw : rawArgs) {
            if (raw == null || raw.isBlank()) {
                throw new SatException(ExitCode.USAGE_CONFIG, "OPTION_INVALID", option + " 不能为空");
            }
            for (String piece : raw.split(",")) {
                String id = piece.trim();
                if (id.isEmpty()) {
                    continue;
                }
                if (!pattern.matcher(id).matches()) {
                    throw new SatException(ExitCode.CHECK_FAILED, "REF_INVALID", option + " 值「" + id + "」不是合法" + label + "编号");
                }
                if (!known.contains(id)) {
                    throw new SatException(ExitCode.CHECK_FAILED, "REF_UNKNOWN",
                            option + " 引用了不存在的" + label + "编号 " + id,
                            "先定义 " + id + "，或运行 sat project check 查看现有编号");
                }
                if (!result.contains(id)) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    private static String refsBlock(List<String> refs, String prefix, String label) {
        if (refs.isEmpty()) {
            return "- {{在此填写真实 " + prefix + " 编号（可多个条目）}}";
        }
        StringBuilder sb = new StringBuilder();
        for (String ref : refs) {
            sb.append("- ").append(ref).append('\n');
        }
        return sb.toString().trim();
    }

    private static String slug(String title) {
        StringBuilder sb = new StringBuilder();
        boolean lastDash = false;
        for (int i = 0; i < title.length(); i++) {
            char ch = title.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                sb.append(ch);
                lastDash = false;
            } else if (!lastDash && sb.length() > 0) {
                sb.append('-');
                lastDash = true;
            }
        }
        String s = sb.toString().replaceAll("-+$", "");
        if (s.isEmpty()) {
            s = "research";
        }
        if (s.length() > 36) {
            s = s.substring(0, 36).replaceAll("-+$", "");
                if (s.isEmpty()) {
                    s = "research";
                }
        }
        return s;
    }

    private static String resource(String path) {
        try (InputStream in = ResearchService.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new SatException(ExitCode.INTERNAL, "TEMPLATE_MISSING", "内置研究模板缺失：" + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "TEMPLATE_READ", "读取研究模板失败：" + e.getMessage());
        }
    }
}
