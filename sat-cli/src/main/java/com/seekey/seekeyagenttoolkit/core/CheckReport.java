package com.seekey.seekeyagenttoolkit.core;

import java.util.ArrayList;
import java.util.List;

/** 校验问题收集器。 */
public final class CheckReport {
    private final List<CheckIssue> errors = new ArrayList<>();
    private final List<CheckIssue> warnings = new ArrayList<>();

    public void error(String code, String path, String message) {
        errors.add(CheckIssue.error(code, path, message));
    }

    public void error(String code, String path, String message, String hint) {
        errors.add(CheckIssue.error(code, path, message, hint));
    }

    public void warning(String code, String path, String message) {
        warnings.add(CheckIssue.warning(code, path, message));
    }

    public void warning(String code, String path, String message, String hint) {
        warnings.add(CheckIssue.warning(code, path, message, hint));
    }

    public void add(CheckIssue issue) {
        if ("warning".equals(issue.severity)) {
            warnings.add(issue);
        } else {
            errors.add(issue);
        }
    }

    public void merge(CheckReport other) {
        errors.addAll(other.errors);
        warnings.addAll(other.warnings);
    }

    public boolean ok() {
        return errors.isEmpty();
    }

    public List<CheckIssue> errors() {
        return errors;
    }

    public List<CheckIssue> warnings() {
        return warnings;
    }
}
