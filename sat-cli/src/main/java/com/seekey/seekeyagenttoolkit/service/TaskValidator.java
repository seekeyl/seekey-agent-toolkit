package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.check.PlaceholderScanner;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.Level;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.AcceptanceResult;
import com.seekey.seekeyagenttoolkit.model.Evidence;
import com.seekey.seekeyagenttoolkit.model.PlanStep;
import com.seekey.seekeyagenttoolkit.model.StepResult;
import com.seekey.seekeyagenttoolkit.model.Task;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 校验单个任务 JSON 的结构、计划、状态机与证据记录（不判断任务是否已完成）。 */
public final class TaskValidator {
    private static final Pattern STEP_ID = Pattern.compile("^S[1-9]\\d*$");
    private static final Set<String> TASK_STATUS = Set.of("in_progress", "awaiting_human", "blocked", "completed");
    private static final Set<String> STEP_STATUS = Set.of("pending", "awaiting_human", "blocked", "completed");

    private TaskValidator() {
    }

    public static void validate(Workspace ws, Clock clock, Task task, Set<String> knownGoals,
                                Set<String> knownPrinciples, Set<String> knownResearch, CheckReport report) {
        String base = ".sat/tasks/" + task.id + ".json";
        Config config = ws.config();
        try {
            if (task.schemaVersion != 1) {
                report.error("TASK_SCHEMA", base, "schemaVersion 必须为 1");
            }
            if (task.id == null || !IndexService.TASK_ID.matcher(task.id).matches()) {
                report.error("TASK_ID", base, "任务编号非法：" + task.id);
            }
            if (task.title == null || task.title.isBlank()) {
                report.error("TASK_TITLE", base, "任务标题为空");
            } else if (PlaceholderScanner.containsPlaceholder(task.title, config)) {
                report.error("PLACEHOLDER", base, "任务标题包含占位符");
            }
            if (task.description != null && PlaceholderScanner.containsPlaceholder(task.description, config)) {
                report.error("PLACEHOLDER", base + "#description", "任务描述包含占位符");
            }
            Level level = null;
            try {
                level = Level.parse(task.level);
            } catch (IllegalArgumentException e) {
                report.error("TASK_LEVEL", base, e.getMessage());
            }
            if (!TASK_STATUS.contains(task.status)) {
                report.error("TASK_STATUS", base, "任务状态非法：" + task.status);
            }
            if (task.createdAt == null || task.updatedAt == null) {
                report.error("TASK_TIMESTAMP", base, "任务缺少 createdAt/updatedAt");
            } else {
                try {
                    TimeUtil.parseInstant(task.createdAt, clock);
                    TimeUtil.parseInstant(task.updatedAt, clock);
                } catch (IllegalArgumentException e) {
                    report.error("TASK_TIMESTAMP", base, "时间字段非法：" + e.getMessage());
                }
            }
            checkRefs(report, base + "#goals", task.goals, knownGoals, "G");
            checkRefs(report, base + "#principles", task.principles, knownPrinciples, "P");
            checkRefs(report, base + "#research", task.research, knownResearch, "R");
            if (level != null && task.goals.isEmpty()
                    && level.atLeast(Level.parse(config.rules.requireGoalFromLevel))) {
                report.error("TASK_GOAL_REQUIRED", base,
                        level + " 任务必须引用至少一个真实目标编号（当前为空）");
            }

            if (task.plan == null || task.plan.steps == null || task.plan.steps.isEmpty()) {
                report.error("TASK_PLAN_MISSING", base, "任务缺少分级计划步骤");
                return;
            }
            if (task.plan.level == null || !task.plan.level.equals(task.level)) {
                report.error("TASK_PLAN_LEVEL", base, "plan.level 与 task.level 不一致");
            }
            if (task.plan.rubric == null || task.plan.rubric.isBlank()) {
                report.error("TASK_PLAN_RUBRIC", base, "计划缺少分级说明 rubric");
            }
            if (task.acceptance == null || task.acceptance.isEmpty()) {
                report.error("TASK_ACCEPTANCE_MISSING", base, "任务缺少验收项");
            }

            List<PlanStep> steps = task.plan.steps;
            Set<String> stepIds = new HashSet<>();
            boolean seenNonCompleted = false;
            for (int i = 0; i < steps.size(); i++) {
                PlanStep step = steps.get(i);
                String expectedId = "S" + (i + 1);
                String sp = base + "#" + (step.id == null ? expectedId : step.id);
                if (step.id == null || !STEP_ID.matcher(step.id).matches()) {
                    report.error("STEP_ID", sp, "步骤编号非法：" + step.id);
                } else if (!stepIds.add(step.id)) {
                    report.error("STEP_ID", sp, "步骤编号重复：" + step.id);
                }
                if (!expectedId.equals(step.id)) {
                    report.error("STEP_SEQUENCE", sp, "步骤应顺序编号：" + expectedId + "，实际 " + step.id);
                }
                if (step.title == null || step.title.isBlank() || step.objective == null || step.objective.isBlank()) {
                    report.error("STEP_FIELDS", sp, "步骤缺少 title 或 objective");
                }
                if (step.actions == null || step.actions.isEmpty() || step.acceptance == null || step.acceptance.isEmpty()) {
                    report.error("STEP_FIELDS", sp, "步骤必须包含 actions 与 acceptance");
                }
                if (!STEP_STATUS.contains(step.status)) {
                    report.error("STEP_STATUS", sp, "步骤状态非法：" + step.status);
                }
                boolean nonCompleted = !"completed".equals(step.status);
                if (nonCompleted) {
                    seenNonCompleted = true;
                } else if (seenNonCompleted) {
                    report.error("TASK_STEP_ORDER", sp, "在未完成步骤之后出现已完成步骤，步骤顺序/状态不一致");
                }
                Set<String> accIds = new HashSet<>();
                boolean anyHuman = false;
                if (step.acceptance != null) {
                    for (AcceptanceCriterion c : step.acceptance) {
                        if (c == null || c.id == null || c.id.isBlank()) {
                            report.error("ACCEPTANCE_ID", sp, "验收项缺少 id");
                            continue;
                        }
                        if (!accIds.add(c.id)) {
                            report.error("ACCEPTANCE_DUPLICATE", sp + "-" + c.id, "验收项 id 重复");
                        }
                        if (c.text == null || c.text.isBlank()) {
                            report.error("ACCEPTANCE_TEXT", sp + "-" + c.id, "验收项缺少 text");
                        } else if (PlaceholderScanner.containsPlaceholder(c.text, config)) {
                            report.error("PLACEHOLDER", sp + "-" + c.id, "验收项包含占位符");
                        }
                        if (!"auto".equals(c.mode) && !"human".equals(c.mode)) {
                            report.error("ACCEPTANCE_MODE", sp + "-" + c.id, "验收项 mode 只能是 auto 或 human");
                        }
                        if ("human".equals(c.mode)) {
                            anyHuman = true;
                        }
                    }
                }
                if (step.humanApproval != anyHuman) {
                    report.error("STEP_HUMAN_FLAG", sp, "humanApproval 与验收项 mode 不一致");
                }
                validateResult(ws, config, clock, step, sp, report);
            }

            // 任务级 acceptance 必须与最后一步验收项一致
            if (task.acceptance != null && !steps.isEmpty()) {
                List<AcceptanceCriterion> last = steps.get(steps.size() - 1).acceptance;
                if (last == null || task.acceptance.size() != last.size()) {
                    report.error("TASK_ACCEPTANCE_MISMATCH", base, "任务验收项数量与最后一步验收项不一致");
                } else {
                    for (int i = 0; i < last.size(); i++) {
                        AcceptanceCriterion a = task.acceptance.get(i);
                        AcceptanceCriterion b = last.get(i);
                        if (!a.id.equals(b.id) || !a.text.equals(b.text) || !a.mode.equals(b.mode)
                                || a.evidenceRequired != b.evidenceRequired) {
                            report.error("TASK_ACCEPTANCE_MISMATCH", base + "-" + a.id, "任务验收项与最后一步不一致");
                        }
                    }
                }
            }

            PlanStep current = task.currentStep();
            if ("completed".equals(task.status)) {
                if (current != null) {
                    report.error("TASK_STATUS", base, "任务状态为 completed，但仍有未完成步骤 " + current.id);
                }
            } else if ("awaiting_human".equals(task.status)) {
                if (current == null || !"awaiting_human".equals(current.status)) {
                    report.error("TASK_STATUS", base, "任务状态为 awaiting_human，但当前步骤不处于 awaiting_human");
                }
            } else if ("blocked".equals(task.status)) {
                if (current == null || !"blocked".equals(current.status)) {
                    report.error("TASK_STATUS", base, "任务状态为 blocked，但当前步骤不处于 blocked");
                }
            } else if ("in_progress".equals(task.status)) {
                if (current == null) {
                    report.error("TASK_STATUS", base, "任务状态为 in_progress，但所有步骤均已完成");
                } else if ("awaiting_human".equals(current.status) || "blocked".equals(current.status)) {
                    report.error("TASK_STATUS", base, "当前步骤状态为 " + current.status + "，与任务状态 in_progress 不一致");
                }
            }
        } catch (RuntimeException e) {
            report.error("TASK_INVALID", base, "任务校验异常：" + e.getMessage());
        }
    }

    private static void checkRefs(CheckReport report, String path, List<String> refs, Set<String> known, String prefix) {
        if (refs == null) {
            report.error("TASK_REF", path, "引用列表为 null");
            return;
        }
        Set<String> seen = new HashSet<>();
        for (String ref : refs) {
            if (ref == null || !seen.add(ref)) {
                continue;
            }
            if (!known.contains(ref)) {
                report.error("TASK_REF_UNKNOWN", path, "任务引用了不存在的编号 " + ref, "修正引用或先定义该编号");
            }
        }
    }

    private static void validateResult(Workspace ws, Config config, Clock clock, PlanStep step, String sp, CheckReport report) {
        StepResult result = step.result;
        if ("pending".equals(step.status) || "blocked".equals(step.status)) {
            if (result != null) {
                report.error("STEP_RESULT_UNEXPECTED", sp, "步骤状态为 " + step.status + " 时不应保留 result");
            }
            return;
        }
        if (result == null) {
            report.error("STEP_RESULT_MISSING", sp, "步骤状态为 " + step.status + " 但缺少 result");
            return;
        }
        String expectedResultStatus = "completed".equals(step.status) ? "completed" : "awaiting_human";
        if (!expectedResultStatus.equals(result.status)) {
            report.error("STEP_RESULT_STATUS", sp, "result.status 应为 " + expectedResultStatus + "，实际 " + result.status);
        }
        if (result.summary == null || result.summary.isBlank()) {
            report.error("STEP_RESULT_SUMMARY", sp, "result 缺少 summary");
        }
        if (result.evidence == null) {
            report.error("STEP_RESULT_EVIDENCE", sp, "result.evidence 不能为 null");
            return;
        }
        Set<String> evIds = new HashSet<>();
        for (int i = 0; i < result.evidence.size(); i++) {
            Evidence ev = result.evidence.get(i);
            String ep = sp + "#evidence[" + i + "]";
            if (ev == null || ev.id == null || !EvidenceService.EVIDENCE_ID.matcher(ev.id).matches()) {
                report.error("EVIDENCE_ID", ep, "证据 id 缺失或非法");
                continue;
            }
            if (!evIds.add(ev.id)) {
                report.error("EVIDENCE_ID", ep, "证据 id 重复：" + ev.id);
            }
            if (ev.type == null || !EvidenceService.TYPES.contains(ev.type)) {
                report.error("EVIDENCE_TYPE", ep, "证据类型非法：" + ev.type);
            }
            if (ev.path == null || ev.path.isBlank()) {
                report.error("EVIDENCE_PATH", ep, "证据缺少 path");
            } else {
                EvidenceService.EvidenceCheck check = EvidenceService.checkStored(ws, config, clock, ev);
                if (!check.usable()) {
                    report.error("EVIDENCE_" + check.state().toUpperCase(), ep + "(" + ev.id + ")",
                            "证据 " + ev.id + " 不可用（" + check.state() + "）：" + check.message(),
                            "重新取得有效证据并重新提交；缺失/失败/过期证据不得支撑完成状态");
                }
            }
        }
        if (result.acceptance == null) {
            report.error("STEP_RESULT_ACCEPTANCE", sp, "result.acceptance 不能为 null");
        } else {
            Set<String> seen = new HashSet<>();
            for (AcceptanceResult ar : result.acceptance) {
                if (ar == null || ar.acceptanceId == null) {
                    report.error("ACCEPTANCE_RESULT", sp + "#acceptance", "验收结果缺少 acceptanceId");
                    continue;
                }
                if (!seen.add(ar.acceptanceId)) {
                    report.error("ACCEPTANCE_RESULT", sp + "-" + ar.acceptanceId, "验收结果重复");
                }
                if (ar.status == null || ar.status.isBlank()) {
                    report.error("ACCEPTANCE_RESULT", sp + "-" + ar.acceptanceId, "验收结果缺少 status");
                }
            }
        }
    }
}
