package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** 步骤提交结果：awaiting_human（等待人工）或 completed（已完成）。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class StepResult {
    public String status;
    public String summary;
    public String submittedAt;
    public String completedAt;
    public List<Evidence> evidence = new ArrayList<>();
    public List<AcceptanceResult> acceptance = new ArrayList<>();
    public List<HumanDecision> humanDecisions = new ArrayList<>();
}
