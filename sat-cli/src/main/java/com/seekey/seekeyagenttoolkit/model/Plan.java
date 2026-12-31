package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** L1-L5 分级计划。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class Plan {
    public String level;
    public String rubric;
    public List<PlanStep> steps = new ArrayList<>();
}
