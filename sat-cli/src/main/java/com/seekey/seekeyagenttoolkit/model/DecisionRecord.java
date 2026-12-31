package com.seekey.seekeyagenttoolkit.model;

import java.util.List;

/** 解析后的架构决策记录（ADR 编号）。 */
public record DecisionRecord(
        String id,
        String title,
        String file,
        String status,
        String date,
        List<String> principleRefs,
        List<String> goalRefs
) {
}
