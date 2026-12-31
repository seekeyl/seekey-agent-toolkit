package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 验收项：auto 由证据与提交结果校验；human 只能由显式人工决策通过。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class AcceptanceCriterion {
    public String id;
    public String text;
    public String mode = "auto";
    public boolean evidenceRequired = true;

    public AcceptanceCriterion() {
    }

    public AcceptanceCriterion(String id, String text, String mode, boolean evidenceRequired) {
        this.id = id;
        this.text = text;
        this.mode = mode;
        this.evidenceRequired = evidenceRequired;
    }

    public AcceptanceCriterion copy() {
        return new AcceptanceCriterion(id, text, mode, evidenceRequired);
    }
}
