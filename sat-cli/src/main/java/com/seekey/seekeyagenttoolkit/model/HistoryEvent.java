package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 任务审计事件，按时间追加。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class HistoryEvent {
    public String at;
    public String type;
    public String stepId;
    public String summary;

    public HistoryEvent() {
    }

    public HistoryEvent(String at, String type, String stepId, String summary) {
        this.at = at;
        this.type = type;
        this.stepId = stepId;
        this.summary = summary;
    }
}
