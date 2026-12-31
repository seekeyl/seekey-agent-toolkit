package com.seekey.seekeyagenttoolkit.core;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 每个命令的统一输出信封（JSON 模式）与文本行（中文模式）。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"ok", "command", "exitCode", "summary", "data", "errors", "warnings"})
public final class CliResult {
    public boolean ok;
    public String command;
    public int exitCode;
    public String summary;
    public Object data;
    public List<CheckIssue> errors = new ArrayList<>();
    public List<CheckIssue> warnings = new ArrayList<>();

    @JsonIgnore
    public List<String> lines = new ArrayList<>();

    public static CliResult of(String command, int exitCode, boolean ok, String summary) {
        CliResult r = new CliResult();
        r.command = command;
        r.exitCode = exitCode;
        r.ok = ok;
        r.summary = summary;
        return r;
    }

    public CliResult data(Object value) {
        this.data = value;
        return this;
    }

    public CliResult lines(String... values) {
        this.lines.addAll(Arrays.asList(values));
        return this;
    }

    public CliResult errors(List<CheckIssue> values) {
        if (values != null) {
            this.errors.addAll(values);
        }
        return this;
    }

    public CliResult warnings(List<CheckIssue> values) {
        if (values != null) {
            this.warnings.addAll(values);
        }
        return this;
    }

    public CliResult error(CheckIssue issue) {
        this.errors.add(issue);
        return this;
    }

    public CliResult warning(CheckIssue issue) {
        this.warnings.add(issue);
        return this;
    }
}
