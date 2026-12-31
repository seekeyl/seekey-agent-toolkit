package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import org.commonmark.node.Document;

import java.util.List;

/** 校验 docs/ARCHITECTURE.md：一级标题与关键章节（含决策记录入口），不允许占位符。 */
public final class ArchitectureChecker {
    private static final List<String[]> REQUIRED = List.of(
            new String[]{"概览", "概述", "Overview"},
            new String[]{"组件", "Components"},
            new String[]{"数据与持久化", "数据持久化", "Data & Persistence", "Persistence"},
            new String[]{"决策记录", "Decisions"}
    );

    private ArchitectureChecker() {
    }

    public static CheckReport check(String relPath, String content, Config config) {
        CheckReport report = new CheckReport();
        PlaceholderScanner.scan(report, relPath, content, config);
        Document doc = MarkdownUtil.parse(content);
        if (MarkdownUtil.title(doc).isBlank()) {
            report.error("ARCH_TITLE", relPath, "缺少一级标题（# 架构说明）");
        }
        List<MarkdownUtil.Section> sections = MarkdownUtil.sections(doc);
        for (String[] names : REQUIRED) {
            MarkdownUtil.Section section = MarkdownUtil.findSection(sections, names);
            if (section == null) {
                report.error("ARCH_SECTION_MISSING", relPath, "缺少必需章节「## " + names[0] + "」");
            } else if (MarkdownUtil.sectionText(section).isBlank()) {
                report.error("ARCH_SECTION_EMPTY", relPath, "章节「## " + names[0] + "」内容为空");
            }
        }
        return report;
    }
}
