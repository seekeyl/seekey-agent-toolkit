package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.model.Goal;
import org.commonmark.node.Document;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析并校验 docs/GOALS.md：G 编号、量化指标、基线/日期/目标值/护栏/度量方式。
 * 未知基线必须明确写“待测”且不得编造日期；已实测基线会按 baselineMaxAgeDays 检查是否过期。
 */
public final class GoalsChecker {
    private static final Pattern HEADING = Pattern.compile("^(G[1-9]\\d*)[\\s:：\\-]+(.+)$");
    private static final Set<String> KNOWN_KEYS = Set.of(
            "指标", "metric",
            "基线", "baseline",
            "基线实测日期", "基线日期", "baselinedate",
            "目标值", "target",
            "目标日期", "targetdate",
            "护栏", "guardrail",
            "度量方式", "measurement",
            "状态", "status"
    );

    private GoalsChecker() {
    }

    public static Result parse(String content, String relPath, Config config, Clock clock) {
        CheckReport report = new CheckReport();
        List<Goal> goals = new ArrayList<>();
        PlaceholderScanner.scan(report, relPath, content, config);
        Document doc = MarkdownUtil.parse(content);
        if (MarkdownUtil.title(doc).isBlank()) {
            report.error("GOALS_TITLE", relPath, "缺少一级标题（# 项目目标）");
        }
        LocalDate today = TimeUtil.today(clock);
        Set<String> seen = new LinkedHashSet<>();
        for (MarkdownUtil.Section section : MarkdownUtil.sections(doc)) {
            if (section.heading.isBlank()) {
                continue;
            }
            Matcher hm = HEADING.matcher(section.heading);
            if (!hm.matches()) {
                report.error("GOAL_HEADING", relPath + "#" + section.heading,
                        "二级标题必须以 G 编号开头，例如：## G1 离线可用", "修正标题格式或删除非目标章节");
                continue;
            }
            String id = hm.group(1);
            String title = hm.group(2).trim();
            String refPath = relPath + "#" + id;
            if (!seen.add(id)) {
                report.error("GOAL_DUPLICATE", refPath, "目标编号重复：" + id);
            }
            MarkdownUtil.KeyValues kv = MarkdownUtil.keyValues(MarkdownUtil.bullets(section));
            reportDuplicates(report, refPath, kv);
            reportUnknownFields(report, refPath, kv);
            Map<String, String> lower = lowerKeys(kv);

            String metric = required(report, refPath, lower, "指标", "metric");
            String baseline = required(report, refPath, lower, "基线", "baseline");
            String baselineDateRaw = required(report, refPath, lower, "基线实测日期", "基线日期", "baselineDate");
            String target = required(report, refPath, lower, "目标值", "target");
            String targetDateRaw = required(report, refPath, lower, "目标日期", "targetDate");
            String guardrail = pick(lower, "护栏", "guardrail");
            if (config.rules.requireGuardrail) {
                if (guardrail == null || guardrail.isBlank()) {
                    report.error("GOAL_GUARDRAIL_MISSING", refPath, "缺少护栏（guardrail）：必须说明该目标不能被牺牲的约束");
                }
            } else if (guardrail != null && guardrail.isBlank()) {
                report.error("FIELD_EMPTY", refPath, "护栏字段已填写但为空；如无需护栏请删除该行");
            }
            String measurement = required(report, refPath, lower, "度量方式", "measurement");
            String rawStatus = pick(lower, "状态", "status");
            String status = normalizeStatus(rawStatus);
            if (rawStatus != null && rawStatus.isBlank()) {
                report.error("FIELD_EMPTY", refPath, "状态字段已填写但为空");
            } else if (rawStatus != null && status == null) {
                report.error("GOAL_STATUS", refPath,
                        "状态非法「" + rawStatus + "」，允许：active/achieved/paused/retired（或 生效/达成/暂停/退役）");
            }
            if (status == null) {
                status = "active";
            }

            boolean unknownBaseline = baseline != null && baseline.trim().startsWith("待测");
            LocalDate baselineDate = null;
            if (baseline != null && !baseline.isBlank()) {
                if (unknownBaseline) {
                    if (baselineDateRaw != null && !baselineDateRaw.isBlank() && !baselineDateRaw.trim().startsWith("待测")) {
                        report.error("BASELINE_DATE_INVALID", refPath,
                                "基线标为「待测」时，基线实测日期也必须写「待测」，不能编造实测日期");
                    }
                    report.warning("BASELINE_PENDING", refPath,
                            "基线为「待测」（尚未实测）；目标校验通过，但在实测前不得宣称目标已达成");
                } else {
                    if (!baseline.matches(".*\\d.*")) {
                        report.error("BASELINE_NOT_QUANTIFIED", refPath,
                                "已实测基线应包含可量化数值；若尚未实测请明确写「待测」");
                    }
                    if (baselineDateRaw == null || baselineDateRaw.isBlank() || baselineDateRaw.trim().startsWith("待测")) {
                        report.error("BASELINE_DATE_MISSING", refPath,
                                "已给出实测基线时必须提供基线实测日期（YYYY-MM-DD）");
                    } else {
                        try {
                            baselineDate = TimeUtil.parseDate(baselineDateRaw);
                            if (baselineDate.isAfter(today)) {
                                report.error("BASELINE_DATE_FUTURE", refPath,
                                        "基线实测日期 " + baselineDate + " 晚于今天 " + today);
                            } else {
                                long age = ChronoUnit.DAYS.between(baselineDate, today);
                                if (age > config.rules.baselineMaxAgeDays) {
                                    report.error("BASELINE_EXPIRED", refPath,
                                            "基线已过期：实测日期 " + baselineDate + " 距今天 " + age + " 天，超过上限 "
                                                    + config.rules.baselineMaxAgeDays + " 天",
                                            "重新测量基线并更新日期与数值");
                                }
                            }
                        } catch (IllegalArgumentException e) {
                            report.error("BASELINE_DATE_INVALID", refPath, e.getMessage());
                        }
                    }
                }
            }

            LocalDate targetDate = null;
            if (targetDateRaw != null && !targetDateRaw.isBlank() && !targetDateRaw.trim().startsWith("待测")) {
                try {
                    targetDate = TimeUtil.parseDate(targetDateRaw);
                } catch (IllegalArgumentException e) {
                    report.error("TARGET_DATE_INVALID", refPath, e.getMessage());
                }
            } else if (targetDateRaw != null && targetDateRaw.trim().startsWith("待测")) {
                report.error("TARGET_DATE_MISSING", refPath, "目标日期必须为具体日期（YYYY-MM-DD），不能写待测");
            }
            if (target != null && !target.isBlank()) {
                if (target.trim().startsWith("待测")) {
                    report.error("TARGET_NOT_QUANTIFIABLE", refPath, "目标值不能写「待测」，必须给出可量化目标");
                } else if (!target.matches(".*\\d.*")) {
                    report.error("TARGET_NOT_QUANTIFIABLE", refPath,
                            "目标值必须可量化（至少包含一个数值），当前：" + target);
                }
            }
            if (targetDate != null) {
                if (baselineDate != null && targetDate.isBefore(baselineDate)) {
                    report.error("GOAL_DATE_ORDER", refPath,
                            "目标日期 " + targetDate + " 早于基线实测日期 " + baselineDate);
                }
                if (targetDate.isBefore(today) && "active".equals(status)) {
                    report.error("GOAL_OVERDUE", refPath,
                            "目标日期 " + targetDate + " 已过期，但状态仍为 active",
                            "更新目标日期/基线，或将状态改为 achieved/retired");
                }
            }
            goals.add(new Goal(id, title, blank(metric), blank(baseline), unknownBaseline, blank(baselineDateRaw),
                    blank(target), blank(targetDateRaw), blank(guardrail), blank(measurement), status));
        }
        if (goals.isEmpty() && seen.isEmpty()) {
            report.error("GOALS_EMPTY", relPath, "未找到任何 G 编号目标（## G1 ...）");
        }
        return new Result(List.copyOf(goals), report, content);
    }

    private static void reportDuplicates(CheckReport report, String refPath, MarkdownUtil.KeyValues kv) {
        for (String key : kv.duplicates) {
            report.error("FIELD_DUPLICATE", refPath, "字段重复：" + key);
        }
    }

    private static void reportUnknownFields(CheckReport report, String refPath, MarkdownUtil.KeyValues kv) {
        for (String text : kv.other) {
            report.error("FIELD_FORMAT", refPath,
                    "条目格式应为「字段: 内容」，实际：" + (text.length() > 60 ? text.substring(0, 60) + "…" : text));
        }
        for (String key : kv.values.keySet()) {
            if (!KNOWN_KEYS.contains(key.trim().toLowerCase(Locale.ROOT))) {
                report.error("GOAL_FIELD_UNKNOWN", refPath, "未知字段「" + key + "」", "对照模板检查字段名，字段名需完全一致");
            }
        }
    }

    private static Map<String, String> lowerKeys(MarkdownUtil.KeyValues kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : kv.values.entrySet()) {
            map.put(e.getKey().trim().toLowerCase(Locale.ROOT), e.getValue());
        }
        return map;
    }

    private static String pick(Map<String, String> lower, String... aliases) {
        for (String alias : aliases) {
            if (lower.containsKey(alias.toLowerCase(Locale.ROOT))) {
                return lower.get(alias.toLowerCase(Locale.ROOT));
            }
        }
        return null;
    }

    private static String required(CheckReport report, String refPath, Map<String, String> lower, String... aliases) {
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
            case "active", "生效", "有效", "进行中", "启用" -> "active";
            case "achieved", "达成", "已达成", "完成", "已完成" -> "achieved";
            case "paused", "暂停" -> "paused";
            case "retired", "退役", "废弃", "已废弃" -> "retired";
            default -> null;
        };
    }

    private static String blank(String value) {
        return value == null ? "" : value.trim();
    }

    public record Result(List<Goal> goals, CheckReport report, String raw) {
    }
}
