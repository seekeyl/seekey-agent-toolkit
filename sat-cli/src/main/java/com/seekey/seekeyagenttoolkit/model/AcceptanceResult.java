package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/** 步骤结果中单个验收项的提交记录。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class AcceptanceResult {
    public String acceptanceId;
    public String status;
    public String note;
    public List<String> evidenceIds = new ArrayList<>();
}
