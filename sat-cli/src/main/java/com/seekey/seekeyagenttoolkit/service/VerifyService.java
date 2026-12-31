package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** sat verify 与 sat acceptance check 的门禁判定。 */
public final class VerifyService {
    private VerifyService() {
    }

    public static CliResult projectCheck(Workspace ws, Clock clock) {
        ProjectChecker.Result check = ProjectChecker.check(ws, clock);
        Map<String, Object> data = projectData(ws, check);
        boolean ok = check.report().ok();
        String summary = ok
                ? "项目检查通过：原则 " + check.docs().principles.size() + " 条、目标 " + check.docs().goals.size()
                + " 条、研究 " + check.docs().researches.size() + " 篇、ADR " + check.docs().decisions.size()
                + " 条、任务 " + check.tasks().size() + " 个" + (check.report().warnings().isEmpty() ? "。" : "（含 " + check.report().warnings().size() + " 条提示）。")
                : "项目检查未通过：" + check.report().errors().size() + " 个错误、" + check.report().warnings().size() + " 条提示。";
        return CliResult.of("project check", ok ? ExitCode.OK : ExitCode.CHECK_FAILED, ok, summary)
                .errors(check.report().errors()).warnings(check.report().warnings()).data(data);
    }

    private static Map<String, Object> projectData(Workspace ws, ProjectChecker.Result check) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("counts", Map.of(
                "errors", check.report().errors().size(),
                "warnings", check.report().warnings().size(),
                "principles", check.docs().principles.size(),
                "goals", check.docs().goals.size(),
                "research", check.docs().researches.size(),
                "decisions", check.docs().decisions.size(),
                "tasks", check.tasks().size()));
        Map<String, Object> java = new LinkedHashMap<>();
        java.put("configured", ws.config().project.javaPackage);
        java.put("sourceRoot", ws.config().project.sourceRoot);
        java.put("errors", check.javaReport().errors().size());
        java.put("warnings", check.javaReport().warnings().size());
        data.put("javaPackage", java);
        return data;
    }

    public static CliResult acceptanceCheck(Workspace ws, String taskOption, boolean all, Clock clock) {
        TaskIndex index = IndexService.ensureIndex(ws, clock).index();
        List<Task> targets = new ArrayList<>();
        if (all) {
            targets = IndexService.loadTasks(ws);
            if (targets.isEmpty()) {
                throw new SatException(ExitCode.STATE, "NO_TASK", "当前工作区没有任务可验收。", "先运行 sat task create 创建任务");
            }
        } else if (taskOption != null) {
            targets.add(IndexService.loadTask(ws, taskOption));
        } else if (index.activeTaskId != null) {
            targets.add(IndexService.loadTask(ws, index.activeTaskId));
        } else {
            throw new SatException(ExitCode.STATE, "NO_ACTIVE_TASK", "当前没有活动任务可验收。",
                    "用 --task <id> 指定任务，或用 --all 检查全部任务");
        }
        List<AcceptanceService.TaskEvaluation> evals = new ArrayList<>();
        List<CheckIssue> errors = new ArrayList<>();
        List<CheckIssue> warnings = new ArrayList<>();
        boolean anyFailedOrNotMet = false;
        boolean anyPendingHuman = false;
        for (Task task : targets) {
            AcceptanceService.TaskEvaluation eval = AcceptanceService.evaluate(ws, task, clock);
            evals.add(eval);
            errors.addAll(eval.errors);
            if (!eval.pendingHuman.isEmpty() && !"failed".equals(eval.overallStatus)) {
                anyPendingHuman = true;
            }
            if ("failed".equals(eval.overallStatus) || "not_met".equals(eval.overallStatus)) {
                anyFailedOrNotMet = true;
            }
        }
        int exit;
        String summary;
        if (!errors.isEmpty() || anyFailedOrNotMet) {
            exit = ExitCode.CHECK_FAILED;
            summary = "验收检查未通过：存在失败、未满足或无效证据的验收项。";
        } else if (anyPendingHuman) {
            exit = ExitCode.STATE;
            summary = "验收检查未完成：仍有验收项等待人工判断。";
            warnings.add(CheckIssue.warning("HUMAN_DECISION_REQUIRED", null,
                    "人工验收项必须由人工负责人显式批准或拒绝；SAT 不会将等待人工视为通过"));
        } else {
            exit = ExitCode.OK;
            summary = "验收检查通过：共 " + evals.size() + " 个任务，全部验收项通过。";
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tasks", evals);
        data.put("count", evals.size());
        data.put("counts", Map.of(
                "applicable", evals.size(),
                "pendingHuman", evals.stream().mapToInt(e -> e.pendingHuman.size()).sum(),
                "errors", errors.size()));
        CliResult result = CliResult.of("acceptance check", exit, exit == ExitCode.OK, summary)
                .errors(errors).warnings(warnings).data(data);
        return result;
    }

    public static CliResult verify(Workspace ws, String taskOption, boolean all, Clock clock) {
        ProjectChecker.Result check = ProjectChecker.check(ws, clock);
        List<CheckIssue> errors = new ArrayList<>(check.report().errors());
        List<CheckIssue> warnings = new ArrayList<>(check.report().warnings());
        TaskIndex index = IndexService.readIndex(ws);
        List<AcceptanceService.TaskEvaluation> selected = new ArrayList<>();
        List<String> selectedIds = new ArrayList<>();
        if (all) {
            selected.addAll(check.evaluations());
            for (AcceptanceService.TaskEvaluation e : selected) {
                selectedIds.add(e.taskId);
            }
        } else if (taskOption != null) {
            boolean found = false;
            for (AcceptanceService.TaskEvaluation e : check.evaluations()) {
                if (e.taskId.equals(taskOption)) {
                    selected.add(e);
                    selectedIds.add(e.taskId);
                    found = true;
                }
            }
            if (!found && check.report().errors().stream().noneMatch(i -> i.code.startsWith("TASK_"))) {
                // 任务文件存在但无法解析时已由 project check 报错；这里再确认是否真的不存在
                throw new SatException(ExitCode.STATE, "TASK_NOT_FOUND", "未找到任务 " + taskOption);
            }
        } else if (index != null && index.activeTaskId != null) {
            for (AcceptanceService.TaskEvaluation e : check.evaluations()) {
                if (e.taskId.equals(index.activeTaskId)) {
                    selected.add(e);
                    selectedIds.add(e.taskId);
                }
            }
        }
        if (all && check.evaluations().isEmpty() && errors.isEmpty()) {
            warnings.add(CheckIssue.warning("NO_TASKS", ".sat/tasks", "工作区暂无任务，本次仅完成文档与项目规则校验"));
        }
        if (!all && selected.isEmpty() && taskOption == null && errors.isEmpty()) {
            warnings.add(CheckIssue.warning("NO_TASKS", ".sat/tasks", "工作区暂无活动任务，本次仅完成文档与项目规则校验"));
        }

        boolean failed = !errors.isEmpty();
        boolean pendingHuman = false;
        boolean incomplete = false;
        for (AcceptanceService.TaskEvaluation e : selected) {
            if ("failed".equals(e.overallStatus)) {
                failed = true;
            } else if ("pending_human".equals(e.overallStatus)) {
                pendingHuman = true;
            } else if (!"passed".equals(e.overallStatus)) {
                incomplete = true;
            }
        }
        int exit;
        String summary;
        if (failed) {
            exit = ExitCode.CHECK_FAILED;
            summary = "verify 未通过：存在校验错误、失效证据或不一致状态。";
        } else if (incomplete) {
            exit = ExitCode.CHECK_FAILED;
            summary = "verify 未通过：所选任务尚未全部完成或验收项未满足。";
        } else if (pendingHuman) {
            exit = ExitCode.STATE;
            summary = "verify 等待人工：项目检查通过，但仍有验收项等待人工判断。";
            warnings.add(CheckIssue.warning("HUMAN_DECISION_REQUIRED", null, "人工验收项尚未完成；不视为通过"));
        } else {
            exit = ExitCode.OK;
            summary = selected.isEmpty()
                    ? "verify 通过：文档与项目规则校验通过，当前没有任务需要验收。"
                    : "verify 通过：文档、项目规则与 " + selected.size() + " 个任务的验收全部通过。";
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("checks", projectData(ws, check));
        data.put("selectedTaskIds", selectedIds);
        data.put("tasks", selected);
        data.put("activeTaskId", index == null ? null : index.activeTaskId);
        data.put("all", all);
        return CliResult.of("verify", exit, exit == ExitCode.OK, summary)
                .errors(errors).warnings(warnings).data(data);
    }
}
