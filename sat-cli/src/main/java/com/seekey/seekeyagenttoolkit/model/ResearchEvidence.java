package com.seekey.seekeyagenttoolkit.model;

/** 研究文档中引用的证据条目。 */
public record ResearchEvidence(
        String id,
        String path,
        String observedAt,
        String summary,
        String expiresAt,
        String sha256
) {
}
