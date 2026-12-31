package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Level;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.PlanStep;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;
import com.seekey.seekeyagenttoolkit.model.TaskSummary;
import com.seekey.seekeyagenttoolkit.service.IndexService;
import com.seekey.seekeyagenttoolkit.service.TaskService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

@Command(name = "task", mixinStandardHelpOptions = true, description = "任务创建、列表、查看与切换。",
        subcommands = {TaskCommand.Create.class, TaskCommand.ListCmd.class, TaskCommand.Show.class, TaskCommand.Activate.class})
public final class TaskCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "create", mixinStandardHelpOptions = true,
            description = "创建任务并按 L1-L5 生成分级计划；当前活动任务未完成时拒绝静默切换。")
    public static final class Create implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Option(names = "--title", required = true, paramLabel = "TITLE", description = "任务标题。")
        String title;

        @Option(names = "--level", defaultValue = "L3", paramLabel = "L1-L5", description = "任务级别，默认 L3。")
        String level;

        @Option(names = "--description", defaultValue = "", paramLabel = "TEXT", description = "任务描述。")
        String description;

        @Option(names = "--goal", paramLabel = "G_ID", description = "关联目标编号，可重复或逗号分隔；L3 起必填。")
        List<String> goals;

        @Option(names = "--principle", paramLabel = "P_ID", description = "关联原则编号（可省略，自动按目标/生效原则选择）。")
        List<String> principles;

        @Option(names = "--research", paramLabel = "R_ID", description = "关联研究编号（可省略，自动按目标匹配）。")
        List<String> research;

        @Option(names = "--accept", paramLabel = "TEXT", description = "追加自动验收项（需有效证据支持），可重复。")
        List<String> accepts;

        @Option(names = "--human-accept", paramLabel = "TEXT", description = "追加人工验收项，必须显式人工决策，可重复。")
        List<String> humanAccepts;

        @Option(names = "--no-activate", description = "只创建任务，不切换当前活动任务。")
        boolean noActivate;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            Level lv;
            try {
                lv = Level.parse(level);
            } catch (IllegalArgumentException e) {
                throw new SatException(ExitCode.USAGE_CONFIG, "LEVEL_INVALID", e.getMessage(), "使用 --level L1、L2、L3、L4 或 L5");
            }
            Task task = TaskService.create(ws, lv, title, description, goals, principles, research,
                    accepts, humanAccepts, noActivate, CliSupport.clock());
            Map<String, Object> data = taskData(task);
            data.put("file", ".sat/tasks/" + task.id + ".json");
            data.put("nextCommand", "sat next");
            List<String> lines = new ArrayList<>();
            lines.add("计划（" + task.level + "：" + task.plan.rubric + "）");
            for (PlanStep step : task.plan.steps) {
                lines.add("  " + step.id + " " + step.title + "（验收 " + step.acceptance.size() + " 项"
                        + (step.humanApproval ? "，含人工验收" : "") + "）");
            }
            lines.add("下一步：sat next → sat context → 执行当前步骤 → sat step submit --file tmp/result.json");
            CliResult result = CliResult.of("task create", ExitCode.OK, true,
                            "已创建任务 " + task.id + "（" + task.level + "，共 " + task.plan.steps.size() + " 步）：" + task.title)
                    .data(data).lines(lines.toArray(new String[0]));
            return CliSupport.emit(root, result);
        }
    }

    @Command(name = "list", mixinStandardHelpOptions = true, description = "列出所有任务摘要。")
    public static final class ListCmd implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            TaskIndex index = IndexService.ensureIndex(ws, CliSupport.clock()).index();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("activeTaskId", index.activeTaskId);
            data.put("tasks", index.tasks);
            List<String> lines = new ArrayList<>();
            for (TaskSummary s : index.tasks) {
                lines.add((s.id.equals(index.activeTaskId) ? "* " : "  ") + s.id + " [" + s.level + "] " + s.status + " " + s.title);
            }
            if (lines.isEmpty()) {
                lines.add("暂无任务。运行 sat task create --title \"...\" --level L2 创建。");
            }
            CliResult result = CliResult.of("task list", ExitCode.OK, true,
                    "共 " + index.tasks.size() + " 个任务" + (index.activeTaskId == null ? "。" : "，当前活动任务：" + index.activeTaskId + "。"))
                    .data(data).lines(lines.toArray(new String[0]));
            return CliSupport.emit(root, result);
        }
    }

    @Command(name = "show", mixinStandardHelpOptions = true, description = "查看任务详情与计划（默认当前活动任务）。")
    public static final class Show implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Parameters(index = "0", arity = "0..1", paramLabel = "TASK_ID", description = "任务编号，如 T-0001；省略则使用当前活动任务。")
        String taskId;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            TaskIndex index = IndexService.ensureIndex(ws, CliSupport.clock()).index();
            String id = taskId != null ? taskId : index.activeTaskId;
            if (id == null) {
                throw new SatException(ExitCode.STATE, "NO_ACTIVE_TASK", "当前没有活动任务。", "用 sat task list 查看任务，或用 sat task create 创建");
            }
            Task task = IndexService.loadTask(ws, id);
            List<String> lines = new ArrayList<>();
            lines.add(task.id + " [" + task.level + "] " + task.status + " " + task.title);
            for (PlanStep step : task.plan.steps) {
                lines.add("  " + step.id + " " + step.status + " " + step.title + "（attempts=" + step.attempts + "）");
            }
            CliResult result = CliResult.of("task show", ExitCode.OK, true, "任务 " + task.id + "：" + task.title)
                    .data(taskData(task)).lines(lines.toArray(new String[0]));
            return CliSupport.emit(root, result);
        }
    }

    @Command(name = "activate", mixinStandardHelpOptions = true, description = "切换当前活动任务（不修改任务内容）。")
    public static final class Activate implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Parameters(index = "0", paramLabel = "TASK_ID", description = "要激活的任务编号，如 T-0002。")
        String taskId;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            String id = TaskService.activate(ws, taskId, CliSupport.clock());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("activeTaskId", id);
            data.put("nextCommand", "sat next");
            return CliSupport.emit(root, CliResult.of("task activate", ExitCode.OK, true, "当前活动任务已切换为 " + id + "。").data(data));
        }
    }

    static Map<String, Object> taskData(Task task) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", task.id);
        data.put("title", task.title);
        data.put("level", task.level);
        data.put("status", task.status);
        data.put("description", task.description);
        data.put("goals", task.goals);
        data.put("principles", task.principles);
        data.put("research", task.research);
        data.put("acceptance", task.acceptance);
        data.put("progress", Map.of("completed", task.completedSteps(), "total", task.plan.steps.size()));
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("level", task.plan.level);
        plan.put("rubric", task.plan.rubric);
        List<Map<String, Object>> steps = new ArrayList<>();
        for (PlanStep step : task.plan.steps) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("id", step.id);
            sm.put("title", step.title);
            sm.put("objective", step.objective);
            sm.put("status", step.status);
            sm.put("attempts", step.attempts);
            sm.put("evidenceRequired", step.evidenceRequired);
            List<Map<String, Object>> acc = new ArrayList<>();
            for (AcceptanceCriterion c : step.acceptance) {
                Map<String, Object> cm = new LinkedHashMap<>();
                cm.put("id", c.id);
                cm.put("text", c.text);
                cm.put("mode", c.mode);
                cm.put("evidenceRequired", c.evidenceRequired);
                acc.add(cm);
            }
            sm.put("acceptance", acc);
            steps.add(sm);
        }
        plan.put("steps", steps);
        data.put("plan", plan);
        return data;
    }
}
