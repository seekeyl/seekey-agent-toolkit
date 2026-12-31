package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.SafePaths;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.ResearchDocument;
import com.seekey.seekeyagenttoolkit.model.ResearchEvidence;
import org.commonmark.node.Document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析并审计 docs/research/R-*.md：
 * 假设、可证伪预测、最低成本实验、指标、证据、真实 P/G 引用、四选一结论。
 */
public final class ResearchChecker {
    public static final List<String> CONCLUSIONS = List.of("adopt", "adapt", "reject", "ask");
    private static final Pattern TITLE = Pattern.compile("^(R-\\d{4,})[\\s:：\\-]+(.+)$");
    private static final Pattern P_REF = Pattern.compile("(?<![A-Za-z0-9_])P[1-9]\\d*(?![A-Za-z0-9_])");
    private static final Pattern G_REF = Pattern.compile("(?<![A-Za-z0-9_])G[1-9]\\d*(?![A-Za-z0-9_])");
    private static final Pattern EVIDENCE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");
    private static final Set<String> META_KEYS = Set.of("结论", "创建日期", "状态", "conclusion", "created");
    private static final Set<String> EVIDENCE_KEYS = Set.of("id", "path", "observedat", "summary", "expiresat", "sha256");

    private ResearchChecker() {
    }

    /**
     * @param knownPrinciples 非 null 时校验 P 引用是否真实存在（独立 audit 使用）；null 时交给全局引用校验
     * @param knownGoals      同上
     */
    public static Result parseAndCheck(Workspace ws, String fileName, String relPath, String content,
                                       Config config, Clock clock, Set<String> knownPrinciples, Set<String> knownGoals) {
        CheckReport report = new CheckReport();
        PlaceholderScanner.scan(report, relPath, content, config);
        Document doc = MarkdownUtil.parse(content);
        String h1 = MarkdownUtil.title(doc);
        Matcher tm = TITLE.matcher(h1);
        String id = "";
        String title = h1;
        if (!tm.matches()) {
            report.error("RESEARCH_TITLE", relPath,
                    "一级标题必须为「# R-0001 研究标题」形式（R- 加至少四位数字）");
        } else {
            id = tm.group(1);
            title = tm.group(2).trim();
            if (!fileName.startsWith(id + "-") && !fileName.equals(id + ".md")) {
                report.error("RESEARCH_FILE_ID", relPath,
                        "文件名必须以标题中的编号开头：" + id + "-*.md");
            }
        }
        List<MarkdownUtil.Section> sections = MarkdownUtil.sections(doc);
        MarkdownUtil.Section meta = MarkdownUtil.findSection(sections, "");
        if (meta == null) {
            meta = sections.stream().filter(s -> s.heading.isBlank()).findFirst().orElse(null);
        }
        MarkdownUtil.KeyValues metaKv = meta == null
                ? new MarkdownUtil.KeyValues()
                : MarkdownUtil.keyValues(MarkdownUtil.bullets(meta));
        for (String dup : metaKv.duplicates) {
            report.error("FIELD_DUPLICATE", relPath, "元数据字段重复：" + dup);
        }
        for (String other : metaKv.other) {
            report.error("FIELD_FORMAT", relPath, "元数据条目应为「字段: 内容」，实际：" + shorten(other));
        }
        for (String key : metaKv.values.keySet()) {
            if (!META_KEYS.contains(key.trim().toLowerCase(Locale.ROOT))) {
                report.error("RESEARCH_META_UNKNOWN", relPath, "未知元数据字段「" + key + "」",
                        "只允许：结论、创建日期（可选 状态）");
            }
        }
        Map<String, String> metaLower = new LinkedHashMap<>();
        metaKv.values.forEach((k, v) -> metaLower.put(k.trim().toLowerCase(Locale.ROOT), v.trim()));

        String rawConclusion = metaLower.get("结论");
        if (rawConclusion == null) {
            rawConclusion = metaLower.get("conclusion");
        }
        String conclusion = "";
        if (rawConclusion == null || rawConclusion.isBlank()) {
            report.error("RESEARCH_CONCLUSION_MISSING", relPath, "缺少元数据「结论」，必须四选一：adopt/adapt/reject/ask");
        } else {
            String normalized = rawConclusion.toLowerCase(Locale.ROOT);
            if (!CONCLUSIONS.contains(normalized)) {
                report.error("RESEARCH_CONCLUSION", relPath,
                        "结论非法「" + rawConclusion + "」，必须四选一：adopt/adapt/reject/ask");
            } else {
                conclusion = normalized;
            }
        }
        String createdRaw = metaLower.get("创建日期");
        if (createdRaw == null) {
            createdRaw = metaLower.get("created");
        }
        if (createdRaw == null || createdRaw.isBlank()) {
            report.error("RESEARCH_FIELD_MISSING", relPath, "缺少元数据「创建日期」（YYYY-MM-DD）");
        } else {
            try {
                LocalDate created = TimeUtil.parseDate(createdRaw);
                if (created.isAfter(TimeUtil.today(clock))) {
                    report.error("RESEARCH_DATE_FUTURE", relPath, "创建日期 " + created + " 晚于今天");
                }
            } catch (IllegalArgumentException e) {
                report.error("RESEARCH_DATE_INVALID", relPath, e.getMessage());
            }
        }
        String rawState = metaLower.get("状态");
        if (rawState != null && !rawState.isBlank()) {
            String s = rawState.toLowerCase(Locale.ROOT);
            if (!Set.of("draft", "decided", "archived", "草案", "已决定", "归档").contains(s)) {
                report.error("RESEARCH_META_UNKNOWN", relPath, "可选状态非法「" + rawState + "」");
            }
        }

        MarkdownUtil.Section pSection = MarkdownUtil.findSection(sections, "关联原则", "相关原则", "Related Principles");
        MarkdownUtil.Section gSection = MarkdownUtil.findSection(sections, "关联目标", "相关目标", "Related Goals");
        List<String> pRefs = extractRefs(pSection, P_REF, "关联原则", "P", report, relPath,
                config.rules.researchRequirePrincipleRef, "RESEARCH_PRINCIPLE_REF_MISSING", knownPrinciples);
        List<String> gRefs = extractRefs(gSection, G_REF, "关联目标", "G", report, relPath,
                config.rules.researchRequireGoalRef, "RESEARCH_GOAL_REF_MISSING", knownGoals);

        String hypothesis = requireSection(sections, report, relPath, "假设", "Hypothesis");
        String prediction = requireSection(sections, report, relPath, "可证伪预测", "Falsifiable Prediction");
        String experiment = requireSection(sections, report, relPath, "最低成本实验", "Cheapest Experiment");
        String metrics = requireSection(sections, report, relPath, "指标", "Metrics");
        String conclusionNote = requireSection(sections, report, relPath, "结论说明", "Conclusion");
        if (metrics != null && !metrics.isBlank() && !metrics.matches("(?s).*\\d.*")) {
            report.warning("RESEARCH_METRICS_WEAK", relPath, "指标章节未出现数值，难以客观判定实验成败");
        }

        MarkdownUtil.Section evidenceSection = MarkdownUtil.findSection(sections, "证据", "Evidence");
        List<ResearchEvidence> evidence = new ArrayList<>();
        if (evidenceSection == null) {
            report.error("RESEARCH_SECTION_MISSING", relPath, "缺少章节「## 证据」");
        } else {
            List<MarkdownUtil.BulletNode> bullets = MarkdownUtil.bullets(evidenceSection);
            if (bullets.isEmpty()) {
                report.error("RESEARCH_EVIDENCE_MISSING", relPath, "「## 证据」下没有证据条目");
            }
            Set<String> seenIds = new LinkedHashSet<>();
            int index = 0;
            for (MarkdownUtil.BulletNode bullet : bullets) {
                index++;
                String evPath = relPath + "#证据[" + index + "]";
                Map<String, String> raw = new LinkedHashMap<>();
                List<String> dups = new ArrayList<>();
                for (String line : bullet.text.split("\\R")) {
                    String trimmedLine = line.trim();
                    if (trimmedLine.isEmpty()) {
                        continue;
                    }
                    String[] pair = MarkdownUtil.splitKeyValue(trimmedLine);
                    if (pair == null) {
                        report.error("FIELD_FORMAT", evPath, "证据条目应为「字段: 内容」，实际：" + shorten(trimmedLine));
                        continue;
                    }
                    String key = pair[0].trim().toLowerCase(Locale.ROOT);
                    if (raw.containsKey(key)) {
                        dups.add(pair[0]);
                    }
                    raw.put(key, pair[1].trim());
                }
                MarkdownUtil.KeyValues childKv = MarkdownUtil.keyValues(bullet.children);
                dups.addAll(childKv.duplicates);
                for (Map.Entry<String, String> e : childKv.values.entrySet()) {
                    String key = e.getKey().trim().toLowerCase(Locale.ROOT);
                    if (raw.containsKey(key)) {
                        dups.add(e.getKey());
                    }
                    raw.put(key, e.getValue().trim());
                }
                for (String text : childKv.other) {
                    report.error("FIELD_FORMAT", evPath, "证据条目应为「字段: 内容」，实际：" + shorten(text));
                }
                for (String dup : dups) {
                    report.error("FIELD_DUPLICATE", evPath, "证据字段重复：" + dup);
                }
                for (String key : raw.keySet()) {
                    if (!EVIDENCE_KEYS.contains(key)) {
                        report.error("RESEARCH_EVIDENCE_FIELD_UNKNOWN", evPath, "未知证据字段「" + key + "」",
                                "允许字段：id、path、observedAt、summary、expiresAt、sha256");
                    }
                }
                String eid = require(report, evPath, raw, "id");
                if (!eid.isBlank()) {
                    if (!EVIDENCE_ID.matcher(eid).matches()) {
                        report.error("RESEARCH_EVIDENCE_ID", evPath, "证据 id 非法：" + eid);
                    } else if (!seenIds.add(eid)) {
                        report.error("RESEARCH_EVIDENCE_ID", evPath, "证据 id 重复：" + eid);
                    }
                }
                String pathRaw = require(report, evPath, raw, "path");
                String observedRaw = require(report, evPath, raw, "observedat");
                String summary = require(report, evPath, raw, "summary");
                String expiresRaw = raw.get("expiresat");
                String sha = raw.get("sha256");
                Instant observed = null;
                if (!observedRaw.isBlank()) {
                    observed = checkObservedAt(report, evPath, observedRaw, config, clock);
                }
                checkExpires(report, evPath, observed, expiresRaw, clock);
                String actualSha = null;
                if (!pathRaw.isBlank()) {
                    actualSha = inspectEvidenceFile(ws, config, report, evPath, pathRaw, sha);
                }
                evidence.add(new ResearchEvidence(eid, pathRaw, observedRaw, summary,
                        expiresRaw == null ? "" : expiresRaw, sha == null ? "" : sha));
            }
            if (evidence.size() < config.rules.researchMinEvidence) {
                report.error("RESEARCH_EVIDENCE_MISSING", relPath,
                        "证据数量不足：至少需要 " + config.rules.researchMinEvidence + " 条，当前 " + evidence.size() + " 条");
            }
        }
        ResearchDocument document = new ResearchDocument(id, title, relPath, conclusion, createdRaw == null ? "" : createdRaw,
                conclusionNote == null ? "" : conclusionNote, hypothesis == null ? "" : hypothesis,
                prediction == null ? "" : prediction, experiment == null ? "" : experiment,
                metrics == null ? "" : metrics, List.copyOf(pRefs), List.copyOf(gRefs), List.copyOf(evidence));
        return new Result(document, report);
    }

    private static List<String> extractRefs(MarkdownUtil.Section section, Pattern pattern, String sectionName, String prefix,
                                            CheckReport report, String relPath, boolean required, String missingCode,
                                            Set<String> known) {
        LinkedHashSet<String> refs = new LinkedHashSet<>();
        if (section == null) {
            report.error("RESEARCH_SECTION_MISSING", relPath, "缺少章节「" + sectionName + "」");
            return new ArrayList<>();
        }
        String text = MarkdownUtil.sectionText(section);
        if (text.isBlank()) {
            report.error("RESEARCH_SECTION_EMPTY", relPath, "章节「" + sectionName + "」为空");
            return new ArrayList<>();
        }
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            refs.add(m.group());
        }
        if (refs.isEmpty()) {
            if (required) {
                report.error(missingCode, relPath, "「" + sectionName + "」必须引用真实 " + prefix + " 编号（如 " + prefix + "1）");
            } else {
                report.error("RESEARCH_REF_FORMAT", relPath,
                        "「" + sectionName + "」内容无法识别为 " + prefix + " 编号：" + shorten(text));
            }
        } else if (known != null) {
            for (String ref : refs) {
                if (!known.contains(ref)) {
                    report.error("REF_UNKNOWN", relPath, "引用了不存在的编号 " + ref + "（" + sectionName + "）",
                            "先在对应文档中定义该编号，或改成真实存在的编号");
                }
            }
        }
        return new ArrayList<>(refs);
    }

    private static String requireSection(List<MarkdownUtil.Section> sections, CheckReport report, String relPath, String... names) {
        MarkdownUtil.Section section = MarkdownUtil.findSection(sections, names);
        if (section == null) {
            report.error("RESEARCH_SECTION_MISSING", relPath, "缺少章节「## " + names[0] + "」");
            return null;
        }
        String text = MarkdownUtil.sectionText(section);
        if (text.isBlank()) {
            report.error("RESEARCH_SECTION_EMPTY", relPath, "章节「" + names[0] + "」为空");
        }
        return text;
    }

    private static Instant checkObservedAt(CheckReport report, String evPath, String raw, Config config, Clock clock) {
        Instant observed;
        try {
            observed = TimeUtil.parseInstant(raw, clock);
        } catch (IllegalArgumentException e) {
            report.error("RESEARCH_EVIDENCE_DATE", evPath, "observedAt " + e.getMessage());
            return null;
        }
        Instant now = clock.instant();
        if (observed.isAfter(now.plus(Duration.ofMinutes(5)))) {
            report.error("RESEARCH_EVIDENCE_DATE", evPath, "observedAt 晚于当前时间，不能作为已观察证据：" + raw);
        }
        if (observed.plus(Duration.ofDays(config.rules.evidenceMaxAgeDays)).isBefore(now)) {
            report.error("EVIDENCE_EXPIRED", evPath,
                    "证据已过期：observedAt " + raw + " 超过 evidenceMaxAgeDays=" + config.rules.evidenceMaxAgeDays + " 天",
                    "重新实验并更新证据与日期");
        }
        return observed;
    }

    private static void checkExpires(CheckReport report, String evPath, Instant observed, String expiresRaw, Clock clock) {
        if (expiresRaw == null || expiresRaw.isBlank()) {
            return;
        }
        Instant expires;
        try {
            expires = TimeUtil.parseInstant(expiresRaw, clock);
        } catch (IllegalArgumentException e) {
            report.error("RESEARCH_EVIDENCE_DATE", evPath, "expiresAt " + e.getMessage());
            return;
        }
        if (observed != null && !expires.isAfter(observed)) {
            report.error("RESEARCH_EVIDENCE_EXPIRY_ORDER", evPath, "expiresAt 必须晚于 observedAt");
        }
        if (expires.isBefore(clock.instant())) {
            report.error("EVIDENCE_EXPIRED", evPath, "证据已过期：expiresAt " + expiresRaw,
                    "重新实验并更新证据或有效期");
        }
    }

    private static String inspectEvidenceFile(Workspace ws, Config config, CheckReport report, String evPath,
                                              String pathRaw, String expectedSha) {
        Path real;
        try {
            real = ws.resolveEvidenceSource(pathRaw);
        } catch (SatException e) {
            report.error(e.code().equals("PATH_UNSAFE") ? "EVIDENCE_PATH_UNSAFE" : "EVIDENCE_MISSING", evPath, e.getMessage());
            return null;
        }
        try {
            long size = Files.size(real);
            if (size == 0) {
                report.error("EVIDENCE_EMPTY", evPath, "证据文件为空：" + pathRaw);
            }
            if (size > config.rules.evidenceMaxBytes) {
                report.error("EVIDENCE_TOO_LARGE", evPath,
                        "证据文件 " + size + " 字节超过上限 " + config.rules.evidenceMaxBytes + " 字节");
            }
            String actual = sha256(real);
            if (expectedSha != null && !expectedSha.isBlank()) {
                String normalized = expectedSha.trim().toLowerCase(Locale.ROOT);
                if (!normalized.matches("[0-9a-f]{64}")) {
                    report.error("RESEARCH_EVIDENCE_SHA", evPath, "sha256 必须为 64 位十六进制");
                } else if (!normalized.equals(actual)) {
                    report.error("EVIDENCE_HASH_MISMATCH", evPath,
                            "证据文件哈希不匹配，内容可能已被修改：" + pathRaw);
                }
            }
            return actual;
        } catch (IOException e) {
            report.error("EVIDENCE_MISSING", evPath, "无法读取证据文件 " + pathRaw + "：" + e.getMessage());
            return null;
        }
    }

    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            try (java.io.InputStream in = Files.newInputStream(file)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    digest.update(buf, 0, n);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String require(CheckReport report, String evPath, Map<String, String> raw, String key) {
        String value = raw.get(key);
        if (value == null || value.isBlank()) {
            report.error("RESEARCH_EVIDENCE_FIELD_MISSING", evPath, "证据缺少必填字段 " + key);
            return "";
        }
        return value;
    }

    private static String shorten(String text) {
        String s = text.replace('\n', ' ').trim();
        return s.length() <= 60 ? s : s.substring(0, 60) + "…";
    }

    public record Result(ResearchDocument document, CheckReport report) {
    }
}
