package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** 持久化在 .sat/tasks/T-XXXX.json 的任务。status: in_progress / awaiting_human / blocked / completed。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class Task {
    public int schemaVersion = 1;
    public String id;
    public String title;
    public String level;
    public String status = "in_progress";
    public String description = "";
    public String createdAt;
    public String updatedAt;
    public List<String> goals = new ArrayList<>();
    public List<String> principles = new ArrayList<>();
    public List<String> research = new ArrayList<>();
    public List<AcceptanceCriterion> acceptance = new ArrayList<>();
    public Plan plan = new Plan();
    public List<HistoryEvent> history = new ArrayList<>();

    public PlanStep currentStep() {
        if (plan == null || plan.steps == null) {
            return null;
        }
        for (PlanStep step : plan.steps) {
            if (!"completed".equals(step.status)) {
                return step;
            }
        }
        return null;
    }

    public int completedSteps() {
        int count = 0;
        if (plan != null && plan.steps != null) {
            for (PlanStep step : plan.steps) {
                if ("completed".equals(step.status)) {
                    count++;
                }
            }
        }
        return count;
    }

    public PlanStep lastCompletedStep() {
        PlanStep last = null;
        if (plan != null && plan.steps != null) {
            for (PlanStep step : plan.steps) {
                if ("completed".equals(step.status)) {
                    last = step;
                }
            }
        }
        return last;
    }
}
