package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.check.JavaPackageChecker;
import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Task;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/** 全项目静态检查：文档/引用/占位符/Java 包名/索引/任务状态与证据/已完成任务验收。不执行任何外部命令。 */
public final class ProjectChecker {
    private ProjectChecker() {
    }

    public static Result check(Workspace ws, Clock clock) {
        CheckReport report = new CheckReport();
        DocsService.DocsBundle docs = DocsService.loadAll(ws, clock);
        report.merge(docs.report);

        // 基础目录与临时目录
        if (!Files.isDirectory(ws.projectRoot())) {
            report.error("PROJECT_ROOT_MISSING", ws.stored(ws.projectRoot()), "项目根目录不存在：" + ws.stored(ws.projectRoot()));
        }
        if (!Files.isDirectory(ws.tasksDir())) {
            report.error("TASKS_DIR_MISSING", ".sat/tasks", "任务目录不存在：.sat/tasks", "运行 sat init");
        }
        if (!Files.isDirectory(ws.evidenceDir())) {
            report.error("EVIDENCE_DIR_MISSING", ".sat/evidence", "证据目录不存在：.sat/evidence", "运行 sat init");
        }
        if (!Files.isDirectory(ws.tempDir())) {
            report.warning("TEMP_DIR_MISSING", ws.stored(ws.tempDir()),
                    "临时目录尚不存在：" + ws.stored(ws.tempDir()) + "（提交/初始化等写入操作会自动创建）");
        }

        CheckReport javaReport = JavaPackageChecker.check(ws);
        report.merge(javaReport);

        List<Task> tasks = new ArrayList<>();
        List<AcceptanceService.TaskEvaluation> evaluations = new ArrayList<>();
        try {
            tasks = IndexService.loadTasks(ws);
        } catch (SatException e) {
            report.error(e.code(), ".sat/tasks", e.getMessage(),
                    "修复任务 JSON；如无法修复，将该任务文件移出 .sat/tasks 后运行 sat resume");
        }
        CheckReport indexReport = IndexService.validateIndex(ws, tasks);
        report.merge(indexReport);

        for (Task task : tasks) {
            CheckReport taskReport = new CheckReport();
            TaskValidator.validate(ws, clock, task, docs.goalIds, docs.principleIds, docs.researchIds, taskReport);
            report.merge(taskReport);
            AcceptanceService.TaskEvaluation eval = AcceptanceService.evaluate(ws, task, clock);
            evaluations.add(eval);
            for (CheckIssue issue : eval.errors) {
                // 验收结果可能引用缺失/失败/过期的证据或缺少人工决策，必须进入项目级校验结果
                report.add(issue);
            }
            if ("completed".equals(task.status) && !eval.allPassed) {
                report.error("TASK_FALSE_COMPLETION", ".sat/tasks/" + task.id + ".json",
                        "任务标记为 completed，但验收复验未通过（effective=" + eval.overallStatus + "）",
                        "补充或重新取得有效证据后重新提交；如证据已失效，不得继续宣称完成");
            }
        }

        return new Result(report, docs, tasks, evaluations, javaReport);
    }

    public record Result(CheckReport report, DocsService.DocsBundle docs, List<Task> tasks,
                         List<AcceptanceService.TaskEvaluation> evaluations, CheckReport javaReport) {
    }
}
