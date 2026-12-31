package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.core.AtomicFiles;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Json;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;
import com.seekey.seekeyagenttoolkit.model.TaskSummary;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 读取/重建 .sat/index.json；任务 JSON 是唯一事实来源，index 是可重建摘要。 */
public final class IndexService {
    public static final Pattern TASK_ID = Pattern.compile("^T-\\d{4,}$");

    private IndexService() {
    }

    public static List<Task> loadTasks(Workspace ws) {
        Path dir = ws.tasksDir();
        if (!Files.isDirectory(dir)) {
            return new ArrayList<>();
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "TASK_LIST_FAILED", "无法列出任务目录：" + e.getMessage());
        }
        List<Task> tasks = new ArrayList<>();
        for (Path file : files) {
            String name = file.getFileName().toString();
            if (!name.matches("^T-\\d{4,}\\.json$")) {
                continue;
            }
            tasks.add(readTaskFile(file, name));
        }
        tasks.sort(Comparator.comparing(t -> t.id));
        return tasks;
    }

    private static Task readTaskFile(Path file, String name) {
        String content;
        try {
            content = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SatException(ExitCode.CHECK_FAILED, "TASK_READ_FAILED", "无法读取任务文件 " + name + "：" + e.getMessage());
        }
        Task task;
        try {
            task = Json.json().readValue(content, Task.class);
        } catch (IOException e) {
            throw new SatException(ExitCode.CHECK_FAILED, "TASK_JSON_INVALID",
                    "任务文件 " + name + " 不是合法任务 JSON：" + e.getMessage());
        }
        if (task == null || task.id == null || task.plan == null || task.plan.steps == null) {
            throw new SatException(ExitCode.CHECK_FAILED, "TASK_JSON_INVALID", "任务文件 " + name + " 缺少必要字段");
        }
        String expected = name.substring(0, name.length() - ".json".length());
        if (!expected.equals(task.id)) {
            throw new SatException(ExitCode.CHECK_FAILED, "TASK_ID_MISMATCH",
                    "任务文件名 " + name + " 与内部 id " + task.id + " 不一致");
        }
        return task;
    }

    public static Task loadTask(Workspace ws, String id) {
        if (id == null || !TASK_ID.matcher(id).matches()) {
            throw new SatException(ExitCode.USAGE_CONFIG, "TASK_ID_INVALID", "任务编号非法：" + id + "（应形如 T-0001）");
        }
        Path file = ws.tasksDir().resolve(id + ".json").normalize();
        if (!file.startsWith(ws.tasksDir().normalize()) || !Files.isRegularFile(file)) {
            throw new SatException(ExitCode.STATE, "TASK_NOT_FOUND", "未找到任务 " + id, "运行 sat task list 查看已有任务");
        }
        return readTaskFile(file, id + ".json");
    }

    public static TaskSummary summarize(Workspace ws, Task task) {
        TaskSummary s = new TaskSummary();
        s.id = task.id;
        s.title = task.title;
        s.level = task.level;
        s.status = task.status;
        s.file = ".sat/tasks/" + task.id + ".json";
        s.updatedAt = task.updatedAt;
        s.goals = task.goals == null ? new ArrayList<>() : new ArrayList<>(task.goals);
        return s;
    }

    public static TaskIndex buildIndex(Workspace ws, List<Task> tasks, String activeTaskId, Clock clock) {
        TaskIndex index = new TaskIndex();
        index.version = 1;
        index.updatedAt = TimeUtil.nowIso(clock);
        List<TaskSummary> summaries = new ArrayList<>();
        for (Task task : tasks) {
            summaries.add(summarize(ws, task));
        }
        summaries.sort(Comparator.comparing(s -> s.id));
        index.tasks = summaries;
        Set<String> ids = new LinkedHashSet<>();
        for (TaskSummary s : summaries) {
            ids.add(s.id);
        }
        if (activeTaskId != null && ids.contains(activeTaskId)) {
            index.activeTaskId = activeTaskId;
        } else {
            index.activeTaskId = chooseActive(tasks);
        }
        return index;
    }

    private static String chooseActive(List<Task> tasks) {
        if (tasks.isEmpty()) {
            return null;
        }
        for (Task task : tasks) {
            if (!"completed".equals(task.status)) {
                return task.id;
            }
        }
        return tasks.get(tasks.size() - 1).id;
    }

    public static TaskIndex readIndex(Workspace ws) {
        Path file = ws.indexFile();
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return Json.json().readValue(Files.readString(file, StandardCharsets.UTF_8), TaskIndex.class);
        } catch (IOException e) {
            return null;
        }
    }

    public static void writeIndex(Workspace ws, TaskIndex index, Clock clock) {
        index.version = 1;
        index.updatedAt = TimeUtil.nowIso(clock);
        AtomicFiles.writeString(ws.tempDir(), ws.indexFile(), Json.pretty(index));
    }

    /**
     * 从任务文件重建索引；若已有索引与任务一致（忽略 updatedAt），不重写。
     * 复制工作区后无需旧会话状态即可恢复。
     */
    public static EnsureResult ensureIndex(Workspace ws, Clock clock) {
        List<Task> tasks = loadTasks(ws);
        TaskIndex existing = readIndex(ws);
        TaskIndex desired = buildIndex(ws, tasks, existing == null ? null : existing.activeTaskId, clock);
        if (existing != null && sameContent(existing, desired)) {
            return new EnsureResult(existing, false);
        }
        writeIndex(ws, desired, clock);
        return new EnsureResult(desired, true);
    }

    private static boolean sameContent(TaskIndex a, TaskIndex b) {
        if (a.version != b.version || !Objects.equals(a.activeTaskId, b.activeTaskId)) {
            return false;
        }
        if (a.tasks == null || b.tasks == null || a.tasks.size() != b.tasks.size()) {
            return false;
        }
        for (int i = 0; i < a.tasks.size(); i++) {
            TaskSummary x = a.tasks.get(i);
            TaskSummary y = b.tasks.get(i);
            if (!Objects.equals(x.id, y.id) || !Objects.equals(x.title, y.title)
                    || !Objects.equals(x.level, y.level) || !Objects.equals(x.status, y.status)
                    || !Objects.equals(x.file, y.file) || !Objects.equals(x.updatedAt, y.updatedAt)
                    || !Objects.equals(x.goals, y.goals)) {
                return false;
            }
        }
        return true;
    }

    /** 校验 index 与任务文件一致；供 project check 使用。 */
    public static CheckReport validateIndex(Workspace ws, List<Task> tasks) {
        CheckReport report = new CheckReport();
        Path file = ws.indexFile();
        String rel = ws.stored(file);
        if (!Files.isRegularFile(file)) {
            report.error("INDEX_MISSING", rel, "缺少索引文件 .sat/index.json", "运行 sat resume 重建索引");
            return report;
        }
        TaskIndex index;
        try {
            index = Json.json().readValue(Files.readString(file, StandardCharsets.UTF_8), TaskIndex.class);
        } catch (IOException e) {
            report.error("INDEX_INVALID", rel, "索引不是合法 JSON：" + e.getMessage(), "运行 sat resume 重建索引");
            return report;
        }
        if (index.version != 1) {
            report.error("INDEX_INVALID", rel, "index.version 必须为 1");
        }
        List<TaskSummary> expected = new ArrayList<>();
        for (Task task : tasks) {
            expected.add(summarize(ws, task));
        }
        expected.sort(Comparator.comparing(s -> s.id));
        List<TaskSummary> actual = index.tasks == null ? List.of() : index.tasks;
        Set<String> taskIds = new LinkedHashSet<>();
        for (Task t : tasks) {
            taskIds.add(t.id);
        }
        if (index.activeTaskId != null && !taskIds.contains(index.activeTaskId)) {
            report.error("INDEX_ACTIVE_INVALID", rel, "activeTaskId 指向不存在的任务：" + index.activeTaskId,
                    "运行 sat resume 重建索引");
        }
        if (actual.size() != expected.size()) {
            report.error("INDEX_OUTDATED", rel,
                    "索引任务数与 .sat/tasks 不一致（索引 " + actual.size() + "，实际 " + expected.size() + "）",
                    "运行 sat resume 重建索引");
            return report;
        }
        for (int i = 0; i < expected.size(); i++) {
            TaskSummary x = actual.get(i);
            TaskSummary y = expected.get(i);
            if (!Objects.equals(x.id, y.id)) {
                report.error("INDEX_OUTDATED", rel, "索引任务顺序/编号与任务文件不一致：" + x.id + " != " + y.id,
                        "运行 sat resume 重建索引");
                return report;
            }
            if (!Objects.equals(x.title, y.title) || !Objects.equals(x.level, y.level)
                    || !Objects.equals(x.status, y.status) || !Objects.equals(x.file, y.file)
                    || !Objects.equals(x.updatedAt, y.updatedAt) || !Objects.equals(x.goals, y.goals)) {
                report.error("INDEX_OUTDATED", rel + "#" + x.id,
                        "索引摘要与任务文件不一致：" + x.id, "运行 sat resume 重建索引");
            }
        }
        return report;
    }

    public record EnsureResult(TaskIndex index, boolean repaired) {
    }
}
