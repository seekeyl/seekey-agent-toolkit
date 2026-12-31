package com.seekey.seekeyagenttoolkit.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 持久化到任务 JSON 的证据元数据；path 始终是相对工作区的 POSIX 路径。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public final class Evidence {
    public String id;
    public String type;
    public String command;
    public Integer exitCode;
    public String status;
    public String summary;
    public String path;
    public String sha256;
    public Long bytes;
    public String observedAt;
    public String expiresAt;
    public String recordedAt;
}
