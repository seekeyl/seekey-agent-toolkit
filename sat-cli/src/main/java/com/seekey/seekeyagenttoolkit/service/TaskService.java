package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.check.GoalsChecker;
import com.seekey.seekeyagenttoolkit.check.PlaceholderScanner;
import com.seekey.seekeyagenttoolkit.check.PrinciplesChecker;
import com.seekey.seekeyagenttoolkit.core.AtomicFiles;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Json;
import com.seekey.seekeyagenttoolkit.core.Level;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.Goal;
import com.seekey.seekeyagenttoolkit.model.HistoryEvent;
import com.seekey.seekeyagenttoolkit.model.Principle;
import com.seekey.seekeyagenttoolkit.model.ResearchDocument;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 任务创建、激活与持久化。 */
public final class TaskService {
    private static final Pattern ID_REF_G = Pattern.compile("^G[1-9]\\d*$");
    private static final Pattern ID_REF_P = Pattern.compile("^P[1-9]\\d*$");
    private static final Pattern ID_REF_R = Pattern.compile("^R-\\d{4,}$");
    private static final Pattern TASK_NUM = Pattern.compile("^T-(\\d{4,})$");

    private TaskService() {
    }

    public static Task create(Workspace ws, Level level, String title, String description,
                              List<String> goalArgs, List<String> principleArgs, List<String> researchArgs,
                              List<String> acceptArgs, List<String> humanAcceptArgs,
                              boolean noActivate, Clock clock) {
        Config config = ws.config();
        String cleanTitle = requireText(title, "title", 1, 120, config);
        String cleanDesc = description == null ? "" : description.trim();
        if (cleanDesc.length() > 2000) {
            throw new SatException(ExitCode.CHECK_FAILED, "TASK_DESCRIPTION_TOO_LONG", "任务描述不能超过 2000 字符");
        }
        if (!cleanDesc.isEmpty() && PlaceholderScanner.containsPlaceholder(cleanDesc, config)) {
            throw new SatException(ExitCode.CHECK_FAILED, "PLACEHOLDER", "任务描述包含未替换的占位符");
        }
        List<String> extraAccept = new ArrayList<>();
        for (String raw : acceptArgs == null ? List.<String>of() : acceptArgs) {
            extraAccept.add(requireText(raw, "accept", 2, 300, config));
        }
        List<String> humanAccept = new ArrayList<>();
        for (String raw : humanAcceptArgs == null ? List.<String>of() : humanAcceptArgs) {
            humanAccept.add(requireText(raw, "human-accept", 2, 300, config));
        }

        // 原则与目标文档必须存在且结构有效，才能校验真实引用
        CheckReport docsReport = new CheckReport();
        String pContent = DocsService.readIfExists(ws.principlesFile(), docsReport,
                ws.stored(ws.principlesFile()), "PRINCIPLES_MISSING", "先运行 sat init 并填写 docs/PRINCIPLES.md");
        String gContent = DocsService.readIfExists(ws.goalsFile(), docsReport,
                ws.stored(ws.goalsFile()), "GOALS_MISSING", "先运行 sat init 并填写 docs/GOALS.md");
        if (pContent == null || gContent == null) {
            throw docsInvalid(docsReport);
        }
        PrinciplesChecker.Result pResult = PrinciplesChecker.parse(pContent, ws.stored(ws.principlesFile()), config);
        GoalsChecker.Result gResult = GoalsChecker.parse(gContent, ws.stored(ws.goalsFile()), config, clock);
        docsReport.merge(pResult.report());
        docsReport.merge(gResult.report());
        if (!docsReport.errors().isEmpty()) {
            throw docsInvalid(docsReport);
        }
        Set<String> goalIds = new LinkedHashSet<>();
        for (Goal g : gResult.goals()) {
            goalIds.add(g.id());
        }
        Set<String> principleIds = new LinkedHashSet<>();
        for (Principle p : pResult.principles()) {
            principleIds.add(p.id());
        }
        Set<String> researchIds = DocsService.researchIdsLenient(ws);

        List<String> goals = normalizeRefs(goalArgs, ID_REF_G, "goal", goalIds, "目标");
        List<String> principles = normalizeRefs(principleArgs, ID_REF_P, "principle", principleIds, "原则");
        List<String> research = normalizeRefs(researchArgs, ID_REF_R, "research", researchIds, "研究");

        if (goals.isEmpty() && level.atLeast(Level.parse(config.rules.requireGoalFromLevel))) {
            throw new SatException(ExitCode.CHECK_FAILED, "GOAL_REQUIRED",
                    level + " 任务必须通过 --goal 引用至少一个真实目标编号（至少 " + config.rules.requireGoalFromLevel + " 起要求）",
                    "先运行 sat goals check 查看可用目标，再添加 --goal G1");
        }

        // 自动补充相关原则/研究引用（仅使用真实存在的编号）
        if (principles.isEmpty()) {
            Set<String> linked = new LinkedHashSet<>();
            for (Principle p : pResult.principles()) {
                if (!"deprecated".equals(p.status()) && p.goalRefs().stream().anyMatch(goals::contains)) {
                    linked.add(p.id());
                }
            }
            if (linked.isEmpty()) {
                for (Principle p : pResult.principles()) {
                    if (!"deprecated".equals(p.status())) {
                        linked.add(p.id());
                    }
                }
            }
            principles.addAll(linked);
        }
        if (research.isEmpty() && !goals.isEmpty()) {
            for (ResearchDocument doc : loadResearchSummaries(ws, clock)) {
                if (doc.goalRefs().stream().anyMatch(goals::contains)) {
                    research.add(doc.id());
                }
            }
        }

        List<Task> existing = IndexService.loadTasks(ws);
        String newId = nextTaskId(existing);
        IndexService.EnsureResult ensured = IndexService.ensureIndex(ws, clock);
        if (!noActivate) {
            TaskIndex idx = ensured.index();
            if (idx.activeTaskId != null) {
                Task active = find(existing, idx.activeTaskId);
                if (active != null && !"completed".equals(active.status)) {
                    throw new SatException(ExitCode.STATE, "ACTIVE_TASK_EXISTS",
                            "存在未完成的当前任务 " + active.id + "（" + active.title + "），不能静默切换。",
                            "先完成/交接它；或用 --no-activate 仅创建；或稍后运行 sat task activate " + newId);
                }
            }
        }

        String now = TimeUtil.nowIso(clock);
        Task task = new Task();
        task.schemaVersion = 1;
        task.id = newId;
        task.title = cleanTitle;
        task.level = level.name();
        task.status = "in_progress";
        task.description = cleanDesc;
        task.createdAt = now;
        task.updatedAt = now;
        task.goals = goals;
        task.principles = new ArrayList<>(principles);
        task.research = new ArrayList<>(research);
        task.plan = PlanFactory.create(config, level, cleanTitle, extraAccept, humanAccept);
        task.acceptance = task.plan.steps.get(task.plan.steps.size() - 1).acceptance.stream()
                .map(AcceptanceCriterion::copy).toList();
        task.history.add(new HistoryEvent(now, "created", null,
                "创建 " + level + " 任务，共 " + task.plan.steps.size() + " 步；目标=" + (goals.isEmpty() ? "无" : String.join(",", goals))));

        saveTask(ws, task, clock);
        List<Task> all = IndexService.loadTasks(ws);
        String active = noActivate ? (ensured.index().activeTaskId == null ? null : ensured.index().activeTaskId) : newId;
        TaskIndex newIndex = IndexService.buildIndex(ws, all, active, clock);
        IndexService.writeIndex(ws, newIndex, clock);
        return task;
    }

    private static SatException docsInvalid(CheckReport report) {
        String first = report.errors().isEmpty() ? "文档缺失或无效" : report.errors().get(0).message;
        return new SatException(ExitCode.CHECK_FAILED, "DOCS_INVALID",
                "无法创建任务：原则/目标文档校验未通过（" + first + "）。",
                "先运行 sat project check 或 sat principles check / goals check 修复文档");
    }

    private static List<ResearchDocument> loadResearchSummaries(Workspace ws, Clock clock) {
        List<ResearchDocument> list = new ArrayList<>();
        for (Path file : DocsService.listMarkdown(ws.researchDir(), "R-")) {
            try {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                var r = com.seekey.seekeyagenttoolkit.check.ResearchChecker.parseAndCheck(ws,
                        file.getFileName().toString(), ws.stored(file), content, ws.config(), clock, null, null);
                list.add(r.document());
            } catch (IOException ignored) {
                // 自动补充研究引用时忽略不可读文件；project check 会报告
            }
        }
        return list;
    }

    private static List<String> normalizeRefs(List<String> rawArgs, Pattern pattern, String option,
                                             Set<String> known, String label) {
        List<String> result = new ArrayList<>();
        if (rawArgs == null) {
            return result;
        }
        for (String raw : rawArgs) {
            if (raw == null || raw.isBlank()) {
                throw new SatException(ExitCode.USAGE_CONFIG, "OPTION_INVALID", "--" + option + " 不能为空");
            }
            for (String piece : raw.split(",")) {
                String id = piece.trim();
                if (id.isEmpty()) {
                    continue;
                }
                if (!pattern.matcher(id).matches()) {
                    throw new SatException(ExitCode.CHECK_FAILED, "REF_INVALID",
                            "--" + option + " 值「" + id + "」不是合法" + label + "编号");
                }
                if (!known.contains(id)) {
                    throw new SatException(ExitCode.CHECK_FAILED, "REF_UNKNOWN",
                            "--" + option + " 引用了不存在的" + label + "编号 " + id,
                            "先在对应文档中定义该编号，或运行 sat project check 查看可用编号");
                }
                if (!result.contains(id)) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    private static String nextTaskId(List<Task> tasks) {
        long max = 0;
        for (Task t : tasks) {
            Matcher m = TASK_NUM.matcher(t.id);
            if (m.matches()) {
                max = Math.max(max, Long.parseLong(m.group(1)));
            }
        }
        return String.format("T-%04d", max + 1);
    }

    private static Task find(List<Task> tasks, String id) {
        for (Task t : tasks) {
            if (t.id.equals(id)) {
                return t;
            }
        }
        return null;
    }

    private static String requireText(String raw, String field, int min, int max, Config config) {
        if (raw == null || raw.isBlank()) {
            throw new SatException(ExitCode.CHECK_FAILED, "FIELD_MISSING", "--" + field + " 不能为空");
        }
        String value = raw.trim();
        if (value.length() < min || value.length() > max) {
            throw new SatException(ExitCode.CHECK_FAILED, "FIELD_LENGTH",
                    "--" + field + " 长度需在 " + min + "-" + max + " 之间");
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 && ch != '\n' && ch != '\t' || ch == 0x7f) {
                throw new SatException(ExitCode.CHECK_FAILED, "FIELD_INVALID", "--" + field + " 不能包含非法控制字符");
            }
        }
        if (PlaceholderScanner.containsPlaceholder(value, config)) {
            throw new SatException(ExitCode.CHECK_FAILED, "PLACEHOLDER", "--" + field + " 包含未替换的占位符");
        }
        return value;
    }

    public static void saveTask(Workspace ws, Task task, Clock clock) {
        task.updatedAt = TimeUtil.nowIso(clock);
        Path file = ws.tasksDir().resolve(task.id + ".json").normalize();
        if (!file.startsWith(ws.tasksDir().normalize())) {
            throw new SatException(ExitCode.USAGE_CONFIG, "PATH_UNSAFE", "任务路径越界");
        }
        AtomicFiles.writeString(ws.tempDir(), file, Json.pretty(task));
    }

    public static String activate(Workspace ws, String taskId, Clock clock) {
        Task task = IndexService.loadTask(ws, taskId);
        List<Task> tasks = IndexService.loadTasks(ws);
        TaskIndex index = IndexService.buildIndex(ws, tasks, task.id, clock);
        IndexService.writeIndex(ws, index, clock);
        return task.id;
    }
}
