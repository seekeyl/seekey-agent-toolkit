package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.model.Principle;
import org.commonmark.node.Document;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析并校验 docs/PRINCIPLES.md：P 编号、原则、取舍依据、代价、边界、状态。 */
public final class PrinciplesChecker {
    private static final Pattern HEADING = Pattern.compile("^(P[1-9]\\d*)[\\s:：\\-]+(.+)$");
    private static final Pattern GOAL_REF = Pattern.compile("(?<![A-Za-z0-9_])G[1-9]\\d*(?![A-Za-z0-9_])");
    private static final Set<String> KNOWN_KEYS = Set.of(
            "原则", "原则内容", "principle",
            "取舍依据", "依据", "rationale",
            "代价", "取舍代价", "tradeoff",
            "适用边界", "边界", "scope",
            "状态", "status",
            "关联目标", "关联目标编号", "goals"
    );

    private PrinciplesChecker() {
    }

    public static Result parse(String content, String relPath, Config config) {
        CheckReport report = new CheckReport();
        List<Principle> principles = new ArrayList<>();
        PlaceholderScanner.scan(report, relPath, content, config);
        Document doc = MarkdownUtil.parse(content);
        if (MarkdownUtil.title(doc).isBlank()) {
            report.error("PRINCIPLES_TITLE", relPath, "缺少一级标题（# 设计原则）");
        }
        Set<String> seen = new LinkedHashSet<>();
        for (MarkdownUtil.Section section : MarkdownUtil.sections(doc)) {
            if (section.heading.isBlank()) {
                continue;
            }
            Matcher hm = HEADING.matcher(section.heading);
            if (!hm.matches()) {
                report.error("PRINCIPLE_HEADING", relPath + "#" + section.heading,
                        "二级标题必须以 P 编号开头，例如：## P1 证据先于完成", "修正标题格式或删除非原则章节");
                continue;
            }
            String id = hm.group(1);
            String title = hm.group(2).trim();
            String refPath = relPath + "#" + id;
            if (!seen.add(id)) {
                report.error("PRINCIPLE_DUPLICATE", refPath, "原则编号重复：" + id);
            }
            List<String> refs = new ArrayList<>();
            List<MarkdownUtil.BulletNode> bullets = MarkdownUtil.bullets(section);
            MarkdownUtil.KeyValues kv = MarkdownUtil.keyValues(bullets);
            reportDuplicates(report, refPath, kv);
            reportUnknownFields(report, refPath, kv, "PRINCIPLE_FIELD_UNKNOWN");
            Map<String, String> lower = lowerKeys(kv);

            String statement = required(report, refPath, lower, "原则", "原则内容", "principle");
            String rationale = required(report, refPath, lower, "取舍依据", "依据", "rationale");
            String tradeoff = required(report, refPath, lower, "代价", "取舍代价", "tradeoff");
            String scope = required(report, refPath, lower, "适用边界", "边界", "scope");
            String rawStatus = required(report, refPath, lower, "状态", "status");
            String status = normalizeStatus(rawStatus);
            if (rawStatus != null && !rawStatus.isBlank() && status == null) {
                report.error("PRINCIPLE_STATUS", refPath,
                        "状态非法「" + rawStatus + "」，允许：active/draft/deprecated（或 生效/草案/废弃）");
            }
            String rawGoals = lower.get("关联目标");
            if (rawGoals == null) {
                rawGoals = lower.get("关联目标编号");
            }
            if (rawGoals == null) {
                rawGoals = lower.get("goals");
            }
            if (rawGoals != null) {
                if (rawGoals.isBlank()) {
                    report.error("PRINCIPLE_FIELD_EMPTY", refPath, "关联目标已填写但为空；如无关联请删除该行");
                } else {
                    Matcher gm = GOAL_REF.matcher(rawGoals);
                    while (gm.find()) {
                        if (!refs.contains(gm.group())) {
                            refs.add(gm.group());
                        }
                    }
                    if (refs.isEmpty()) {
                        report.error("PRINCIPLE_GOAL_REF_FORMAT", refPath,
                                "关联目标必须使用真实 G 编号（如 G1、G2），当前值：" + rawGoals);
                    }
                }
            }
            principles.add(new Principle(id, title, blank(statement), blank(rationale), blank(tradeoff),
                    blank(scope), status == null ? blank(rawStatus) : status, List.copyOf(refs)));
        }
        if (principles.isEmpty() && seen.isEmpty()) {
            report.error("PRINCIPLES_EMPTY", relPath, "未找到任何 P 编号原则（## P1 ...）");
        }
        return new Result(List.copyOf(principles), report, content);
    }

    static void reportDuplicates(CheckReport report, String refPath, MarkdownUtil.KeyValues kv) {
        for (String key : kv.duplicates) {
            report.error("FIELD_DUPLICATE", refPath, "字段重复：" + key);
        }
    }

    static void reportUnknownFields(CheckReport report, String refPath, MarkdownUtil.KeyValues kv, String code) {
        for (String text : kv.other) {
            report.error("FIELD_FORMAT", refPath, "条目格式应为「字段: 内容」，实际：" + shorten(text));
        }
        for (String key : kv.values.keySet()) {
            if (!KNOWN_KEYS.contains(key.trim().toLowerCase(Locale.ROOT))) {
                report.error(code, refPath, "未知字段「" + key + "」", "对照模板检查字段名，字段名需完全一致");
            }
        }
    }

    static Map<String, String> lowerKeys(MarkdownUtil.KeyValues kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : kv.values.entrySet()) {
            map.put(e.getKey().trim().toLowerCase(Locale.ROOT), e.getValue());
        }
        return map;
    }

    static String pick(Map<String, String> lower, String... aliases) {
        for (String alias : aliases) {
            if (lower.containsKey(alias.toLowerCase(Locale.ROOT))) {
                return lower.get(alias.toLowerCase(Locale.ROOT));
            }
        }
        return null;
    }

    static String required(CheckReport report, String refPath, Map<String, String> lower, String... aliases) {
        String value = pick(lower, aliases);
        if (value == null || value.isBlank()) {
            report.error("FIELD_MISSING", refPath, "缺少必填字段「" + aliases[0] + "」或内容为空");
            return value == null ? "" : value;
        }
        return value;
    }

    private static String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "active", "生效", "有效", "启用" -> "active";
            case "draft", "草案", "草稿" -> "draft";
            case "deprecated", "废弃", "已废弃", "淘汰" -> "deprecated";
            default -> null;
        };
    }

    private static String shorten(String text) {
        String s = text.replace('\n', ' ').trim();
        return s.length() <= 60 ? s : s.substring(0, 60) + "…";
    }

    private static String blank(String value) {
        return value == null ? "" : value.trim();
    }

    public record Result(List<Principle> principles, CheckReport report, String raw) {
    }
}
