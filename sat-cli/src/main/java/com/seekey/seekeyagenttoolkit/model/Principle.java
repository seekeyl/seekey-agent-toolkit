package com.seekey.seekeyagenttoolkit.model;

import java.util.List;

/** 解析后的长期设计原则（P 编号）。 */
public record Principle(
        String id,
        String title,
        String statement,
        String rationale,
        String tradeoff,
        String scope,
        String status,
        List<String> goalRefs
) {
}
