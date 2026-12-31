package com.seekey.seekeyagenttoolkit.core;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** 校验或验收中的单条问题/提示。 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonPropertyOrder({"severity", "code", "path", "message", "hint"})
public final class CheckIssue {
    public String severity = "error";
    public String code;
    public String path;
    public String message;
    public String hint;

    public CheckIssue() {
    }

    public CheckIssue(String severity, String code, String path, String message, String hint) {
        this.severity = severity;
        this.code = code;
        this.path = path;
        this.message = message;
        this.hint = hint;
    }

    public static CheckIssue error(String code, String path, String message) {
        return new CheckIssue("error", code, path, message, null);
    }

    public static CheckIssue error(String code, String path, String message, String hint) {
        return new CheckIssue("error", code, path, message, hint);
    }

    public static CheckIssue warning(String code, String path, String message) {
        return new CheckIssue("warning", code, path, message, null);
    }

    public static CheckIssue warning(String code, String path, String message, String hint) {
        return new CheckIssue("warning", code, path, message, hint);
    }
}
