package com.seekey.seekeyagenttoolkit.core;

import java.util.List;

/** 输出统一信封：JSON 到 stdout（纯 JSON），或中文可读文本。 */
public final class Emitter {
    private Emitter() {
    }

    public static void emit(boolean json, CliResult result) {
        result.ok = result.exitCode == ExitCode.OK;
        if (result.errors == null) {
            result.errors = new java.util.ArrayList<>();
        }
        if (result.warnings == null) {
            result.warnings = new java.util.ArrayList<>();
        }
        if (json) {
            System.out.print(Json.pretty(result));
            System.out.flush();
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (result.summary != null && !result.summary.isBlank()) {
            sb.append(result.summary).append('\n');
        }
        if (result.lines != null) {
            for (String line : result.lines) {
                sb.append(line).append('\n');
            }
        }
        appendIssues(sb, "提示", result.warnings);
        appendIssues(sb, "错误", result.errors);
        System.out.print(sb);
        System.out.flush();
    }

    private static void appendIssues(StringBuilder sb, String label, List<CheckIssue> issues) {
        for (CheckIssue issue : issues) {
            sb.append('[').append(label).append("] ").append(issue.code == null ? "" : issue.code).append(' ');
            if (issue.path != null && !issue.path.isBlank()) {
                sb.append('(').append(issue.path).append(") ");
            }
            sb.append(issue.message == null ? "" : issue.message);
            if (issue.hint != null && !issue.hint.isBlank()) {
                sb.append("；建议：").append(issue.hint);
            }
            sb.append('\n');
        }
    }

    /** 输出致命错误（命令行解析失败、未捕获异常等），保证 JSON 模式下 stdout 仍是合法 JSON。 */
    public static void emitFatal(boolean json, String command, int exitCode, String code, String message, String hint) {
        CliResult r = CliResult.of(command, exitCode, false, message);
        r.error(CheckIssue.error(code, null, message, hint));
        if (json) {
            System.out.print(Json.pretty(r));
            System.out.flush();
        } else {
            String line = "错误 [" + code + "] " + message + (hint != null && !hint.isBlank() ? "；建议：" + hint : "") + "\n";
            System.err.print(line);
            System.err.flush();
        }
    }
}
