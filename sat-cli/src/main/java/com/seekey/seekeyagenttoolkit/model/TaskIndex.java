package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** .sat/index.json：任务摘要与当前活动任务；不保存任何绝对路径。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class TaskIndex {
    public int version = 1;
    public String updatedAt;
    public String activeTaskId;
    public List<TaskSummary> tasks = new ArrayList<>();

    public TaskSummary find(String id) {
        if (id == null) {
            return null;
        }
        for (TaskSummary summary : tasks) {
            if (id.equals(summary.id)) {
                return summary;
            }
        }
        return null;
    }
}
