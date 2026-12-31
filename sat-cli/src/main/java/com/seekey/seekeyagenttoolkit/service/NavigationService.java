package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.check.GoalsChecker;
import com.seekey.seekeyagenttoolkit.check.PrinciplesChecker;
import com.seekey.seekeyagenttoolkit.check.ResearchChecker;
import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.Evidence;
import com.seekey.seekeyagenttoolkit.model.Goal;
import com.seekey.seekeyagenttoolkit.model.PlanStep;
import com.seekey.seekeyagenttoolkit.model.Principle;
import com.seekey.seekeyagenttoolkit.model.ResearchDocument;
import com.seekey.seekeyagenttoolkit.model.StepResult;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** next / context / resume 的共享状态推导：始终从磁盘任务与证据重新求值，不依赖会话内存。 */
public final class NavigationService {
    private NavigationService() {
    }

    public static final class State {
        public Task task;
        public AcceptanceService.TaskEvaluation eval;
        public PlanStep current;
        public String state;
        public int exitCode;
    }

    public static Task selectTask(Workspace ws, String taskOption, Clock clock) {
        TaskIndex index = IndexService.ensureIndex(ws, clock).index();
        if (taskOption != null) {
            return IndexService.loadTask(ws, taskOption);
        }
        if (index.activeTaskId == null) {
            throw new SatException(ExitCode.STATE, "NO_ACTIVE_TASK", "当前没有活动任务。",
                    "运行 sat task create 创建任务，或 sat task list 查看已有任务后 sat task activate <id>");
        }
        return IndexService.loadTask(ws, index.activeTaskId);
    }

    public static State analyze(Workspace ws, Task task, Clock clock) {
        State s = new State();
        s.task = task;
        s.eval = AcceptanceService.evaluate(ws, task, clock);
        s.current = task.currentStep();
        if (!s.eval.errors.isEmpty()) {
            s.state = "invalid";
            s.exitCode = ExitCode.CHECK_FAILED;
        } else if (s.current == null) {
            if (s.eval.allPassed && "completed".equals(task.status)) {
                s.state = "completed";
                s.exitCode = ExitCode.OK;
            } else {
                s.state = "invalid";
                s.exitCode = ExitCode.CHECK_FAILED;
                s.eval.errors.add(CheckIssue.error("TASK_STATE_INCONSISTENT", ".sat/tasks/" + task.id + ".json",
                        "任务没有当前步骤，但状态为 " + task.status + " 且验收未通过（effective=" + s.eval.overallStatus + "）",
                        "运行 sat resume 查看状态，必要时新建任务重做"));
            }
        } else if ("awaiting_human".equals(s.current.status)) {
            s.state = "awaiting_human";
            s.exitCode = ExitCode.STATE;
        } else if ("blocked".equals(s.current.status)) {
            s.state = "blocked";
            s.exitCode = ExitCode.STATE;
        } else {
            s.state = "ready";
            s.exitCode = ExitCode.OK;
        }
        return s;
    }

    public static CliResult next(Workspace ws, String taskOption, Clock clock) {
        Task task = selectTask(ws, taskOption, clock);
        State s = analyze(ws, task, clock);
        Map<String, Object> data = taskMap(task);
        data.put("state", s.state);
        CliResult result;
        if ("invalid".equals(s.state)) {
            result = CliResult.of("next", ExitCode.CHECK_FAILED, false,
                    "无法继续：任务 " + task.id + " 的状态或证据复验失败。")
                    .errors(s.eval.errors)
                    .lines("请先修复以下问题（缺失/失败/过期证据不能推进步骤）：");
            data.put("currentStepId", s.current == null ? null : s.current.id);
        } else if ("completed".equals(s.state)) {
            result = CliResult.of("next", ExitCode.OK, true, "任务 " + task.id + " 已完成，没有下一步。");
            result.lines.add("运行 sat verify --task " + task.id + " 复核全部文档与证据。");
        } else if ("awaiting_human".equals(s.state)) {
            List<Map<String, Object>> pending = pendingHumanMaps(s);
            data.put("step", stepMap(s.current));
            data.put("pendingHuman", pending);
            data.put("humanReview", humanReview(s, pending));
            data.put("submit", Map.of(
                    "file", "tmp/human-review.json",
                    "command", "sat step submit --file tmp/human-review.json",
                    "note", "只有人工负责人可以填写并提交 humanDecisions；执行者不得代签"));
            result = CliResult.of("next", ExitCode.STATE, false,
                    "步骤 " + s.current.id + " 等待人工判断（" + pending.size() + " 项）；任务尚未完成。");
            result.warning(CheckIssue.warning("HUMAN_DECISION_REQUIRED", ".sat/tasks/" + task.id + ".json#" + s.current.id,
                    "人工验收项必须显式批准或拒绝，不能由自动检查代替"));
            result.lines.add("等待人工验收项：" + pending.stream().map(p -> p.get("acceptanceId") + " " + p.get("text")).toList());
        } else if ("blocked".equals(s.state)) {
            data.put("step", stepMap(s.current));
            data.put("blocking", Map.of("reason", s.current.blockedReason == null ? "" : s.current.blockedReason,
                    "attempts", s.current.attempts));
            data.put("submit", Map.of("file", "tmp/result.json", "command", "sat step submit --file tmp/result.json",
                    "note", "解除阻塞后提交 status=done 的结果以继续"));
            result = CliResult.of("next", ExitCode.STATE, false,
                    "步骤 " + s.current.id + " 处于阻塞状态：" + (s.current.blockedReason == null ? "" : s.current.blockedReason));
            result.lines.add("解除阻塞后，提交完整的 done 结果重新进入该步骤。");
        } else {
            data.put("step", stepMap(s.current));
            PlanStep prev = s.task.lastCompletedStep();
            if (prev != null) {
                data.put("previous", previousMap(prev));
            }
            data.put("submit", Map.of(
                    "file", "tmp/result.json",
                    "command", "sat step submit --file tmp/result.json",
                    "note", "运行 sat context --step " + s.current.id + " 获取当前步骤的精简上下文与结果模板"));
            result = CliResult.of("next", ExitCode.OK, true,
                    "唯一下一步：" + s.current.id + " " + s.current.title + "（进度 "
                            + task.completedSteps() + "/" + task.plan.steps.size() + "）");
            result.lines.add("目标：" + s.current.objective);
            result.lines.add("完成后运行 sat step submit --file tmp/result.json；每次只推进一个步骤。");
        }
        return result.data(data);
    }

    public static CliResult context(Workspace ws, String taskOption, String stepOption, Integer maxCharsOption, Clock clock) {
        Task task = selectTask(ws, taskOption, clock);
        State s = analyze(ws, task, clock);
        if (stepOption != null && (s.current == null || !stepOption.equals(s.current.id))) {
            throw new SatException(ExitCode.CHECK_FAILED, "STEP_MISMATCH",
                    "指定步骤 " + stepOption + " 不是当前步骤" + (s.current == null ? "（任务没有当前步骤）" : "（当前为 " + s.current.id + "）"),
                    "运行 sat next 查看唯一下一步");
        }
        int budget = maxCharsOption == null ? ws.config().context.maxChars : maxCharsOption;
        if (budget < 300 || budget > 100_000) {
            throw new SatException(ExitCode.USAGE_CONFIG, "OPTION_INVALID", "--max-chars 需在 300-100000 之间");
        }
        Map<String, Object> data = taskMap(task);
        data.put("state", s.state);
        data.put("maxChars", budget);
        if ("invalid".equals(s.state)) {
            return CliResult.of("context", ExitCode.CHECK_FAILED, false,
                            "无法生成下一步上下文：任务证据/状态复验失败。")
                    .errors(s.eval.errors)
                    .data(data)
                    .lines("先运行 sat resume 或 sat acceptance check 查看失败原因。");
        }
        String context;
        if ("completed".equals(s.state)) {
            context = "# SAT 上下文\n任务 " + task.id + "（" + task.title + "）已完成，全部验收项通过。\n"
                    + "如需复核请运行 sat verify --task " + task.id + "。\n";
            data.put("context", truncate(context, budget));
            data.put("charCount", Math.min(context.length(), budget));
            data.put("truncated", context.length() > budget);
            data.put("nextCommand", "sat verify --task " + task.id);
            return CliResult.of("context", ExitCode.OK, true, "任务已完成，无需继续执行步骤。").data(data);
        }
        ContextBuilt built = buildContext(ws, task, s, budget, clock);
        data.put("context", built.text);
        data.put("charCount", built.charCount);
        data.put("truncated", built.truncated);
        data.put("stepId", s.current.id);
        data.put("nextCommand", "sat step submit --file " + ("awaiting_human".equals(s.state) ? "tmp/human-review.json" : "tmp/result.json"));
        CliResult result = CliResult.of("context", ExitCode.OK, true,
                "已生成当前步骤精简上下文（" + built.charCount + "/" + budget + " 字符"
                        + (built.truncated ? "，已截断" : "") + "）。");
        result.lines.add(built.text);
        return result.data(data);
    }

    public static CliResult resume(Workspace ws, Clock clock) {
        IndexService.EnsureResult ensured = IndexService.ensureIndex(ws, clock);
        TaskIndex index = ensured.index();
        List<Task> tasks = IndexService.loadTasks(ws);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("workspace", ws.workspace().toString().replace('\\', '/'));
        data.put("project", ws.config().project.name);
        data.put("indexRepaired", ensured.repaired());
        data.put("taskCount", tasks.size());
        data.put("activeTaskId", index.activeTaskId);
        CliResult result;
        if (index.activeTaskId == null) {
            data.put("state", "no_task");
            data.put("nextCommand", "sat task create --title \"任务标题\" --level L2");
            result = CliResult.of("resume", ExitCode.OK, true, "工作区已就绪，当前没有任务。");
            result.lines.add("下一步：sat task create --title \"...\" --level L2 [--goal G1]");
        } else {
            Task task = IndexService.loadTask(ws, index.activeTaskId);
            State s = analyze(ws, task, clock);
            data.put("state", s.state);
            data.put("task", taskMap(task));
            data.put("completedSteps", task.plan.steps.stream().filter(st -> "completed".equals(st.status))
                    .map(st -> st.id).toList());
            data.put("currentStepId", s.current == null ? null : s.current.id);
            data.put("currentStepTitle", s.current == null ? null : s.current.title);
            List<Map<String, Object>> pending = pendingHumanMaps(s);
            if (!pending.isEmpty()) {
                data.put("pendingHuman", pending);
            }
            if ("invalid".equals(s.state)) {
                data.put("errors", s.eval.errors);
                data.put("nextCommand", "sat acceptance check --task " + task.id);
                result = CliResult.of("resume", ExitCode.CHECK_FAILED, false,
                                "已恢复任务 " + task.id + "，但证据/状态复验失败，不能继续推进。")
                        .errors(s.eval.errors);
            } else if ("completed".equals(s.state)) {
                data.put("nextCommand", "sat verify --task " + task.id);
                result = CliResult.of("resume", ExitCode.OK, true,
                        "已恢复任务 " + task.id + "：全部步骤完成，验收通过。");
                result.lines.add("复核：sat verify --task " + task.id);
            } else if ("awaiting_human".equals(s.state)) {
                data.put("nextCommand", "sat step submit --file tmp/human-review.json");
                result = CliResult.of("resume", ExitCode.OK, true,
                        "已恢复任务 " + task.id + "：步骤 " + s.current.id + " 等待人工判断。");
                result.lines.add("人工负责人填写 tmp/human-review.json 后运行 sat step submit --file tmp/human-review.json");
            } else if ("blocked".equals(s.state)) {
                data.put("nextCommand", "sat context --step " + s.current.id);
                data.put("blockedReason", s.current.blockedReason);
                result = CliResult.of("resume", ExitCode.OK, true,
                        "已恢复任务 " + task.id + "：步骤 " + s.current.id + " 处于阻塞状态。");
                result.lines.add("阻塞原因：" + (s.current.blockedReason == null ? "" : s.current.blockedReason));
                result.lines.add("解除后重新提交 status=done 的结果。");
            } else {
                data.put("nextCommand", "sat next");
                result = CliResult.of("resume", ExitCode.OK, true,
                        "已恢复任务 " + task.id + "（" + task.level + "）：进度 "
                                + task.completedSteps() + "/" + task.plan.steps.size()
                                + "，当前步骤 " + s.current.id + " " + s.current.title + "。");
                result.lines.add("下一步：sat next（获取唯一下一步）→ sat context（精简上下文）→ 执行 → sat step submit --file tmp/result.json");
            }
        }
        if (ensured.repaired()) {
            result.lines.add("索引已从 .sat/tasks 重建，所有状态均来自磁盘相对路径，可在复制后的会话继续。");
        }
        return result.data(data);
    }

    private static ContextBuilt buildContext(Workspace ws, Task task, State s, int budget, Clock clock) {
        PlanStep step = s.current;
        Config config = ws.config();
        StringBuilder core = new StringBuilder();
        core.append("# SAT 单步上下文\n");
        core.append("任务: ").append(task.id).append(" | 级别: ").append(task.level).append(" | 状态: ").append(s.state)
                .append(" | 进度: ").append(task.completedSteps()).append("/").append(task.plan.steps.size()).append('\n');
        core.append("标题: ").append(task.title).append('\n');
        if (!task.goals.isEmpty()) {
            core.append("目标引用: ").append(String.join(", ", task.goals)).append('\n');
        }
        if (!task.principles.isEmpty()) {
            core.append("原则引用: ").append(String.join(", ", task.principles)).append('\n');
        }
        if (!task.research.isEmpty()) {
            core.append("研究引用: ").append(String.join(", ", task.research)).append('\n');
        }
        core.append("\n## 当前步骤 ").append(step.id).append(' ').append(step.title).append('\n');
        core.append("目标: ").append(step.objective).append('\n');
        if ("blocked".equals(s.state)) {
            core.append("阻塞原因: ").append(step.blockedReason == null ? "" : step.blockedReason).append('\n');
        }
        if (step.attempts > 0) {
            core.append("已尝试次数: ").append(step.attempts).append('\n');
        }
        core.append("动作:\n");
        for (String a : step.actions) {
            core.append("- ").append(a).append('\n');
        }
        if (step.inputs != null && !step.inputs.isEmpty()) {
            core.append("输入文档: ").append(String.join(", ", step.inputs)).append('\n');
        }
        if (step.deliverables != null && !step.deliverables.isEmpty()) {
            core.append("交付物: ").append(String.join("；", step.deliverables)).append('\n');
        }
        if (step.evidenceRequired != null && !step.evidenceRequired.isEmpty()) {
            core.append("必须证据: ").append(String.join("；", step.evidenceRequired)).append('\n');
        }
        core.append("\n## 验收项（提交时逐项覆盖）\n");
        for (AcceptanceCriterion c : step.acceptance) {
            core.append("- [").append(c.mode).append("] ").append(c.id).append(' ').append(c.text)
                    .append("（需要证据: ").append(c.evidenceRequired ? "是" : "否").append("）\n");
        }
        core.append("\n## 硬性约束\n");
        core.append("- 只执行当前步骤；不要提前实现后续步骤。\n");
        core.append("- 证据必须是真实文件、命令输出或人工记录；缺失/失败/过期证据不能判通过。\n");
        core.append("- SAT 不执行 command 字段中的命令；它只是证据元数据，命令需由你实际运行并保存输出。\n");
        core.append("- 人工验收项（mode=human）必须由人工负责人提交 humanDecisions，执行者不得代签。\n");
        core.append("- 所有路径使用工作区内相对路径；禁止 ..、绝对路径或越界符号链接。\n");

        core.append("\n## 结果提交\n");
        boolean awaiting = "awaiting_human".equals(s.state);
        core.append("写入 tmp/").append(awaiting ? "human-review.json" : "result.json")
                .append(" 后运行 sat step submit --file tmp/")
                .append(awaiting ? "human-review.json" : "result.json").append('\n');
        if (awaiting) {
            core.append(humanTemplate(task, step)).append('\n');
            core.append("仅人工负责人可填写 reviewer 与 note；批准 fill approve，拒绝 fill reject。执行者应等待人工输入。\n");
        } else {
            core.append(resultTemplate(task, step)).append('\n');
            core.append("证据类型: command/test 需 command+exitCode+path或output；file 需 path；note/review/measurement 需 content。人工项仍需 humanDecisions（由人工负责人提供）。\n");
        }

        StringBuilder optional = new StringBuilder();
        // 可选上下文按重要性：目标 → 原则 → 上一步 → 研究
        String goalSection = goalSection(ws, task, clock);
        String principleSection = principleSection(ws, task);
        PlanStep prev = task.lastCompletedStep();
        String prevSection = "";
        if (prev != null && prev.result != null) {
            prevSection = "\n## 上一步摘要 " + prev.id + "\n" + prev.result.summary + "\n";
        }
        String researchSection = researchSection(ws, task, clock);

        boolean truncated = false;
        int used = core.length();
        String[] options = {goalSection, principleSection, prevSection, researchSection};
        for (String section : options) {
            if (section == null || section.isBlank()) {
                continue;
            }
            if (used + section.length() <= budget) {
                optional.append(section);
                used += section.length();
            } else {
                truncated = true;
            }
        }
        String full = core.toString() + optional;
        if (full.length() > budget) {
            truncated = true;
            String marker = "\n…（上下文已按 --max-chars 截断）";
            int limit = Math.max(0, budget - marker.length());
            full = safeSubstring(full, limit) + marker;
            if (full.length() > budget) {
                full = safeSubstring(full, budget);
            }
        }
        return new ContextBuilt(full, full.length(), truncated);
    }

    private static String resultTemplate(Task task, PlanStep step) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"taskId\":\"").append(task.id).append("\",\"stepId\":\"").append(step.id)
                .append("\",\"status\":\"done\",\"summary\":\"{{本步结果摘要}}\",\"evidence\":[");
        List<AcceptanceCriterion> auto = step.acceptance.stream().filter(c -> "auto".equals(c.mode)).toList();
        boolean needEvidence = auto.stream().anyMatch(c -> c.evidenceRequired) || task.acceptance.stream().anyMatch(c -> "auto".equals(c.mode) && c.evidenceRequired);
        if (needEvidence) {
            sb.append("{\"id\":\"E1\",\"type\":\"command\",\"command\":\"{{实际执行的命令}}\",\"exitCode\":0,")
                    .append("\"summary\":\"{{证据说明}}\",\"output\":\"{{真实输出}}\"}");
        }
        sb.append("],\"acceptance\":[");
        for (int i = 0; i < step.acceptance.size(); i++) {
            AcceptanceCriterion c = step.acceptance.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"acceptanceId\":\"").append(c.id).append("\"");
            if ("auto".equals(c.mode)) {
                sb.append(",\"status\":\"pass\",\"evidenceIds\":[").append(needEvidence && c.evidenceRequired ? "\"E1\"" : "").append("],\"note\":\"{{说明}}\"");
            } else {
                sb.append(",\"evidenceIds\":[]");
            }
            sb.append('}');
        }
        sb.append("]");
        boolean anyHuman = step.acceptance.stream().anyMatch(c -> "human".equals(c.mode));
        if (anyHuman) {
            sb.append(",\"humanDecisions\":[/* 仅人工负责人填写，见 sat next 的人工复核模板 */]");
        }
        sb.append('}');
        return sb.toString();
    }

    private static String humanTemplate(Task task, PlanStep step) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"taskId\":\"").append(task.id).append("\",\"stepId\":\"").append(step.id)
                .append("\",\"status\":\"done\",\"summary\":\"人工验收\",\"humanDecisions\":[");
        boolean first = true;
        for (AcceptanceCriterion c : step.acceptance) {
            if (!"human".equals(c.mode)) {
                continue;
            }
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append("{\"acceptanceId\":\"").append(c.id)
                    .append("\",\"decision\":\"approve|reject\",\"reviewer\":\"{{人工负责人标识}}\",")
                    .append("\"note\":\"{{人工判断依据}}\"}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String goalSection(Workspace ws, Task task, Clock clock) {
        if (task.goals == null || task.goals.isEmpty()) {
            return "";
        }
        try {
            Path file = ws.goalsFile();
            if (!Files.isRegularFile(file)) {
                return "";
            }
            GoalsChecker.Result r = GoalsChecker.parse(Files.readString(file, StandardCharsets.UTF_8), ws.stored(file), ws.config(), clock);
            StringBuilder sb = new StringBuilder("\n## 相关目标\n");
            int count = 0;
            for (Goal g : r.goals()) {
                if (!task.goals.contains(g.id())) {
                    continue;
                }
                count++;
                sb.append("- ").append(g.id()).append(' ').append(g.title()).append("：指标=").append(g.metric())
                        .append("；基线=").append(g.baseline()).append("；目标=").append(g.target())
                        .append("；护栏=").append(g.guardrail()).append('\n');
            }
            return count == 0 ? "" : sb.toString();
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static String principleSection(Workspace ws, Task task) {
        if (task.principles == null || task.principles.isEmpty()) {
            return "";
        }
        try {
            Path file = ws.principlesFile();
            if (!Files.isRegularFile(file)) {
                return "";
            }
            PrinciplesChecker.Result r = PrinciplesChecker.parse(Files.readString(file, StandardCharsets.UTF_8), ws.stored(file), ws.config());
            StringBuilder sb = new StringBuilder("\n## 相关原则\n");
            int count = 0;
            for (Principle p : r.principles()) {
                if (!task.principles.contains(p.id())) {
                    continue;
                }
                count++;
                sb.append("- ").append(p.id()).append(' ').append(p.title()).append("：").append(p.statement())
                        .append("（取舍：").append(p.tradeoff()).append("）\n");
            }
            return count == 0 ? "" : sb.toString();
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static String researchSection(Workspace ws, Task task, Clock clock) {
        if (task.research == null || task.research.isEmpty()) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        for (Path file : DocsService.listMarkdown(ws.researchDir(), "R-")) {
            try {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                ResearchChecker.Result r = ResearchChecker.parseAndCheck(ws, file.getFileName().toString(),
                        ws.stored(file), content, ws.config(), clock, null, null);
                ResearchDocument d = r.document();
                if (task.research.contains(d.id())) {
                    lines.add("- " + d.id() + " " + d.title() + "：结论=" + (d.conclusion().isBlank() ? "未定" : d.conclusion()));
                }
            } catch (IOException | RuntimeException ignored) {
                // 忽略不可读研究文档；project check 会报告
            }
        }
        if (lines.isEmpty()) {
            return "";
        }
        return "\n## 相关研究\n" + String.join("\n", lines) + "\n";
    }

    private static Map<String, Object> taskMap(Task task) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", task.id);
        map.put("title", task.title);
        map.put("level", task.level);
        map.put("status", task.status);
        if (task.description != null && !task.description.isBlank()) {
            map.put("description", task.description);
        }
        map.put("goals", task.goals);
        map.put("principles", task.principles);
        map.put("research", task.research);
        map.put("progress", Map.of("completed", task.completedSteps(), "total", task.plan.steps.size()));
        return map;
    }

    private static Map<String, Object> stepMap(PlanStep step) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", step.id);
        map.put("title", step.title);
        map.put("objective", step.objective);
        map.put("status", step.status);
        map.put("attempts", step.attempts);
        map.put("actions", step.actions);
        map.put("inputs", step.inputs);
        map.put("deliverables", step.deliverables);
        map.put("evidenceRequired", step.evidenceRequired);
        List<Map<String, Object>> criteria = new ArrayList<>();
        for (AcceptanceCriterion c : step.acceptance) {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("id", c.id);
            cm.put("text", c.text);
            cm.put("mode", c.mode);
            cm.put("evidenceRequired", c.evidenceRequired);
            criteria.add(cm);
        }
        map.put("acceptance", criteria);
        map.put("humanApproval", step.humanApproval);
        return map;
    }

    private static Map<String, Object> previousMap(PlanStep step) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("stepId", step.id);
        map.put("title", step.title);
        if (step.result != null) {
            map.put("summary", step.result.summary);
            List<Map<String, Object>> ev = new ArrayList<>();
            if (step.result.evidence != null) {
                for (Evidence e : step.result.evidence) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", e.id);
                    m.put("type", e.type);
                    m.put("status", e.status);
                    m.put("summary", e.summary);
                    m.put("path", e.path);
                    ev.add(m);
                }
            }
            map.put("evidence", ev);
        }
        return map;
    }

    private static List<Map<String, Object>> pendingHumanMaps(State s) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (s.current == null) {
            return list;
        }
        List<AcceptanceService.CriterionEvaluation> criteria = s.eval.steps.stream()
                .filter(st -> st.stepId.equals(s.current.id)).findFirst()
                .map(st -> st.criteria).orElse(List.of());
        for (AcceptanceService.CriterionEvaluation c : criteria) {
            if ("pending_human".equals(c.status)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("acceptanceId", c.acceptanceId);
                m.put("text", c.text);
                list.add(m);
            }
        }
        return list;
    }

    private static Map<String, Object> humanReview(State s, List<Map<String, Object>> pending) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("pending", pending);
        map.put("file", "tmp/human-review.json");
        map.put("template", humanTemplate(s.task, s.current));
        map.put("instructions", "由人工负责人将 decision 填为 approve 或 reject，填写真实 reviewer 与 note 后提交；执行者不得代签。");
        return map;
    }

    private static String truncate(String text, int budget) {
        if (text.length() <= budget) {
            return text;
        }
        return safeSubstring(text, budget);
    }

    private static String safeSubstring(String text, int maxChars) {
        if (text.length() <= maxChars) {
            return text;
        }
        int end = maxChars;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, Math.max(0, end));
    }

    private record ContextBuilt(String text, int charCount, boolean truncated) {
    }
}
