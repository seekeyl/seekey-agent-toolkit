package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** 分级计划中的单步。status: pending / awaiting_human / blocked / completed。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class PlanStep {
    public String id;
    public String title;
    public String objective;
    public List<String> actions = new ArrayList<>();
    public List<String> inputs = new ArrayList<>();
    public List<String> deliverables = new ArrayList<>();
    public List<String> evidenceRequired = new ArrayList<>();
    public List<AcceptanceCriterion> acceptance = new ArrayList<>();
    public boolean humanApproval;
    public String status = "pending";
    public int attempts;
    public String blockedReason;
    public StepResult result;
}
