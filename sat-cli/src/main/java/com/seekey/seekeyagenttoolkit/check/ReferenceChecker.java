package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import org.commonmark.node.Document;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 扫描所有项目文档中的 P/G/R/ADR 编号引用，确保不存在悬空引用。 */
public final class ReferenceChecker {
    private static final Pattern PG = Pattern.compile("(?<![A-Za-z0-9_])([PG])(\\d+)(?![A-Za-z0-9_])");
    private static final Pattern RESEARCH = Pattern.compile("(?<![A-Za-z0-9_-])(R-\\d{4,})(?![A-Za-z0-9_-])");
    private static final Pattern ADR = Pattern.compile("(?<![A-Za-z0-9_-])(ADR-\\d{4,})(?![A-Za-z0-9_-])");

    private ReferenceChecker() {
    }

    public static void scan(CheckReport report, String relPath, String content,
                            Set<String> principles, Set<String> goals, Set<String> researches, Set<String> adrs) {
        scan(report, relPath, content, principles, goals, researches, adrs, true, true, true);
    }

    public static void scan(CheckReport report, String relPath, String content,
                            Set<String> principles, Set<String> goals, Set<String> researches, Set<String> adrs,
                            boolean checkPg, boolean checkResearch, boolean checkAdr) {
        Document doc = MarkdownUtil.parse(content);
        String text = MarkdownUtil.referenceText(doc);
        if (checkPg) {
            Matcher pg = PG.matcher(text);
            while (pg.find()) {
                String kind = pg.group(1);
                String id = pg.group();
                if ("P".equals(kind)) {
                    if (!principles.contains(id)) {
                        report.error("REF_UNKNOWN", relPath, "引用了不存在的原则编号 " + id + "（" + excerpt(text, pg.start()) + "）",
                                "检查编号拼写，或先在 docs/PRINCIPLES.md 定义 " + id);
                    }
                } else if (!goals.contains(id)) {
                    report.error("REF_UNKNOWN", relPath, "引用了不存在的目标编号 " + id + "（" + excerpt(text, pg.start()) + "）",
                            "检查编号拼写，或先在 docs/GOALS.md 定义 " + id);
                }
            }
        }
        if (checkResearch) {
            Matcher rm = RESEARCH.matcher(text);
            while (rm.find()) {
                String id = rm.group(1);
                if (!researches.contains(id)) {
                    report.error("REF_UNKNOWN", relPath, "引用了不存在的研究编号 " + id, "检查编号拼写或先创建对应研究文档");
                }
            }
        }
        if (checkAdr) {
            Matcher am = ADR.matcher(text);
            while (am.find()) {
                String id = am.group(1);
                if (!adrs.contains(id)) {
                    report.error("REF_UNKNOWN", relPath, "引用了不存在的决策记录 " + id,
                            "检查编号拼写或在 docs/decisions/ 下创建对应 ADR 文件");
                }
            }
        }
    }

    private static String excerpt(String text, int index) {
        int start = Math.max(0, index - 18);
        int end = Math.min(text.length(), index + 30);
        String s = text.substring(start, end).replace('\n', ' ').trim();
        return (start > 0 ? "…" : "") + s + (end < text.length() ? "…" : "");
    }

    public static CheckIssue unknownIssue(String path, String message) {
        return CheckIssue.error("REF_UNKNOWN", path, message);
    }
}
