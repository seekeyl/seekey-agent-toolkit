package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.model.DecisionRecord;
import org.commonmark.node.Document;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析并校验 docs/decisions/ADR-*.md 决策记录。 */
public final class DecisionChecker {
    private static final Pattern TITLE = Pattern.compile("^(ADR-\\d{4,})[\\s:：\\-]+(.+)$");
    private static final Pattern P_REF = Pattern.compile("(?<![A-Za-z0-9_])P[1-9]\\d*(?![A-Za-z0-9_])");
    private static final Pattern G_REF = Pattern.compile("(?<![A-Za-z0-9_])G[1-9]\\d*(?![A-Za-z0-9_])");
    private static final Set<String> META_KEYS = Set.of("状态", "日期", "关联原则", "关联目标");

    private DecisionChecker() {
    }

    public static Result parseAndCheck(String fileName, String relPath, String content, Config config, Clock clock) {
        CheckReport report = new CheckReport();
        PlaceholderScanner.scan(report, relPath, content, config);
        Document doc = MarkdownUtil.parse(content);
        String h1 = MarkdownUtil.title(doc);
        Matcher tm = TITLE.matcher(h1);
        String id = "";
        String title = h1;
        if (!tm.matches()) {
            report.error("ADR_TITLE", relPath, "一级标题必须为「# ADR-0001 标题」形式");
        } else {
            id = tm.group(1);
            title = tm.group(2).trim();
            if (!fileName.startsWith(id + "-") && !fileName.equals(id + ".md")) {
                report.error("ADR_FILE_ID", relPath, "文件名必须以标题中的编号开头：" + id + "-*.md");
            }
        }
        List<MarkdownUtil.Section> sections = MarkdownUtil.sections(doc);
        MarkdownUtil.Section meta = sections.stream().filter(s -> s.heading.isBlank()).findFirst().orElse(null);
        MarkdownUtil.KeyValues kv = meta == null ? new MarkdownUtil.KeyValues() : MarkdownUtil.keyValues(MarkdownUtil.bullets(meta));
        for (String dup : kv.duplicates) {
            report.error("FIELD_DUPLICATE", relPath, "决策元数据字段重复：" + dup);
        }
        for (String other : kv.other) {
            report.error("FIELD_FORMAT", relPath, "决策元数据条目应为「字段: 内容」，实际：" + shorten(other));
        }
        for (String key : kv.values.keySet()) {
            if (!META_KEYS.contains(key.trim())) {
                report.error("ADR_FIELD_UNKNOWN", relPath, "未知决策元数据字段「" + key + "」",
                        "允许：状态、日期、关联原则、关联目标");
            }
        }
        Map<String, String> values = new LinkedHashMap<>();
        kv.values.forEach((k, v) -> values.put(k.trim(), v.trim()));

        String rawStatus = values.get("状态");
        String status = normalizeStatus(rawStatus);
        if (rawStatus == null || rawStatus.isBlank()) {
            report.error("ADR_FIELD_MISSING", relPath, "缺少元数据「状态」（proposed/accepted/superseded/rejected）");
        } else if (status == null) {
            report.error("ADR_STATUS", relPath,
                    "状态非法「" + rawStatus + "」，允许：proposed/accepted/superseded/rejected（或 提议/已接受/已替代/已拒绝）");
        }
        String dateRaw = values.get("日期");
        if (dateRaw == null || dateRaw.isBlank()) {
            report.error("ADR_FIELD_MISSING", relPath, "缺少元数据「日期」（YYYY-MM-DD）");
        } else {
            try {
                LocalDate date = TimeUtil.parseDate(dateRaw);
                if (date.isAfter(TimeUtil.today(clock))) {
                    report.error("ADR_DATE_FUTURE", relPath, "决策日期 " + date + " 晚于今天");
                }
            } catch (IllegalArgumentException e) {
                report.error("ADR_DATE_INVALID", relPath, e.getMessage());
            }
        }
        List<String> pRefs = extractRefs(values.get("关联原则"), P_REF, "关联原则", "P", "P", report, relPath);
        List<String> gRefs = extractRefs(values.get("关联目标"), G_REF, "关联目标", "G", "G", report, relPath);

        for (String[] required : List.of(new String[]{"背景"}, new String[]{"决策"}, new String[]{"后果"})) {
            MarkdownUtil.Section section = MarkdownUtil.findSection(sections, required[0]);
            if (section == null) {
                report.error("ADR_SECTION_MISSING", relPath, "缺少必需章节「## " + required[0] + "」");
            } else if (MarkdownUtil.sectionText(section).isBlank()) {
                report.error("ADR_SECTION_EMPTY", relPath, "章节「## " + required[0] + "」内容为空");
            }
        }
        DecisionRecord record = new DecisionRecord(id, title, relPath, status == null ? "" : status,
                dateRaw == null ? "" : dateRaw, List.copyOf(pRefs), List.copyOf(gRefs));
        return new Result(record, report);
    }

    private static List<String> extractRefs(String raw, Pattern pattern, String field, String prefix, String label,
                                            CheckReport report, String relPath) {
        LinkedHashSet<String> refs = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) {
            report.error("ADR_REF_MISSING", relPath, "缺少元数据「" + field + "」，至少引用一个真实 " + prefix + " 编号");
            return new ArrayList<>();
        }
        Matcher m = pattern.matcher(raw);
        while (m.find()) {
            refs.add(m.group());
        }
        if (refs.isEmpty()) {
            report.error("ADR_REF_FORMAT", relPath, "「" + field + "」必须包含真实 " + prefix + " 编号，当前：" + raw);
        }
        return new ArrayList<>(refs);
    }

    private static String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "proposed", "提议", "草案", "待定" -> "proposed";
            case "accepted", "已接受", "通过", "采纳" -> "accepted";
            case "superseded", "已替代", "被替代" -> "superseded";
            case "rejected", "已拒绝", "拒绝" -> "rejected";
            default -> null;
        };
    }

    private static String shorten(String text) {
        String s = text.replace('\n', ' ').trim();
        return s.length() <= 60 ? s : s.substring(0, 60) + "…";
    }

    public record Result(DecisionRecord record, CheckReport report) {
    }
}
