package com.seekey.seekeyagenttoolkit.model;

import java.util.List;

/** 解析后的实证研究文档（R 编号）。 */
public record ResearchDocument(
        String id,
        String title,
        String file,
        String conclusion,
        String createdAt,
        String conclusionNote,
        String hypothesis,
        String prediction,
        String experiment,
        String metrics,
        List<String> principleRefs,
        List<String> goalRefs,
        List<ResearchEvidence> evidence
) {
}
