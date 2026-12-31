package com.seekey.seekeyagenttoolkit.model;

/** 解析后的可量化目标（G 编号）。 */
public record Goal(
        String id,
        String title,
        String metric,
        String baseline,
        boolean baselineUnknown,
        String baselineDate,
        String target,
        String targetDate,
        String guardrail,
        String measurement,
        String status
) {
}
