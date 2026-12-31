package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 人工决策记录；只能来自显式提交，SAT 不会自动推断或代签。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class HumanDecision {
    public String acceptanceId;
    public String decision;
    public String reviewer;
    public String note;
    public String decidedAt;
}
