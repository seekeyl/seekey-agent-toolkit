package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** .sat/index.json 中任务摘要。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class TaskSummary {
    public String id;
    public String title;
    public String level;
    public String status;
    public String file;
    public String updatedAt;
    public List<String> goals = new ArrayList<>();
}
