package com.seekey.seekeyagenttoolkit.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.AcceptanceResult;
import com.seekey.seekeyagenttoolkit.model.Evidence;
import com.seekey.seekeyagenttoolkit.model.HumanDecision;
import com.seekey.seekeyagenttoolkit.model.PlanStep;
import com.seekey.seekeyagenttoolkit.model.StepResult;
import com.seekey.seekeyagenttoolkit.model.Task;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 任务/步骤验收求值。每次检查都会重新复验证据文件、哈希、状态与过期时间，
 * 因此已完成任务在证据丢失、被篡改或过期后会重新变为失败，不会被误判完成。
 */
public final class AcceptanceService {
    private AcceptanceService() {
    }

    public static TaskEvaluation evaluate(Workspace ws, Task task, Clock clock) {
        Config config = ws.config();
        TaskEvaluation te = new TaskEvaluation();
        te.taskId = task.id;
        te.title = task.title;
        te.level = task.level;
        te.reportedStatus = task.status;
        List<StepEvaluation> steps = new ArrayList<>();
        if (task.plan != null && task.plan.steps != null) {
            for (PlanStep step : task.plan.steps) {
                steps.add(evaluateStep(ws, config, clock, task, step));
            }
        }
        te.steps = steps;
        PlanStep finalStep = task.plan == null || task.plan.steps == null || task.plan.steps.isEmpty()
                ? null : task.plan.steps.get(task.plan.steps.size() - 1);
        StepEvaluation finalEval = steps.isEmpty() ? null : steps.get(steps.size() - 1);

        for (int i = 0; i < steps.size(); i++) {
            StepEvaluation se = steps.get(i);
            if (i == steps.size() - 1) {
                te.acceptance = se.criteria;
            }
            te.errors.addAll(se.errors);
            for (CriterionEvaluation ce : se.criteria) {
                if ("pending_human".equals(ce.status)) {
                    te.pendingHuman.add(ce);
                }
            }
        }

        boolean priorComplete = true;
        for (int i = 0; i < steps.size() - 1; i++) {
            StepEvaluation se = steps.get(i);
            boolean ok = "completed".equals(se.stepStatus) && se.criteria.stream().allMatch(c -> "pass".equals(c.status));
            if (!ok) {
                // 未完成属于正常进行中状态，由 overallStatus=not_met 表达；只有 completed 却无效/出错才进入 errors
                priorComplete = false;
            }
        }
        boolean finalStepCompleted = finalEval != null && "completed".equals(finalEval.stepStatus)
                && finalEval.criteria.stream().allMatch(c -> "pass".equals(c.status));
        boolean hasFail = steps.stream().flatMap(s -> s.criteria.stream()).anyMatch(c -> "fail".equals(c.status));

        if (!te.errors.isEmpty() || hasFail) {
            te.overallStatus = "failed";
        } else if (!te.pendingHuman.isEmpty() && priorComplete) {
            te.overallStatus = "pending_human";
        } else if (priorComplete && finalStepCompleted && finalStep != null) {
            te.overallStatus = "passed";
        } else {
            te.overallStatus = "not_met";
        }
        te.allPassed = "passed".equals(te.overallStatus);
        te.complete = te.allPassed;
        return te;
    }

    private static StepEvaluation evaluateStep(Workspace ws, Config config, Clock clock, Task task, PlanStep step) {
        StepEvaluation se = new StepEvaluation();
        se.stepId = step.id;
        se.title = step.title;
        se.stepStatus = step.status == null ? "pending" : step.status;
        String base = taskPath(task) + "#" + step.id;
        StepResult result = step.result;
        Map<String, Evidence> evidenceById = new LinkedHashMap<>();
        Map<String, AcceptanceResult> resultById = new LinkedHashMap<>();
        Map<String, HumanDecision> decisionById = new LinkedHashMap<>();
        if (result != null) {
            if (result.evidence != null) {
                for (Evidence ev : result.evidence) {
                    if (ev != null && ev.id != null) {
                        evidenceById.putIfAbsent(ev.id, ev);
                    }
                }
            }
            if (result.acceptance != null) {
                for (AcceptanceResult ar : result.acceptance) {
                    if (ar != null && ar.acceptanceId != null) {
                        resultById.put(ar.acceptanceId, ar);
                    }
                }
            }
            if (result.humanDecisions != null) {
                for (HumanDecision hd : result.humanDecisions) {
                    if (hd != null && hd.acceptanceId != null) {
                        decisionById.put(hd.acceptanceId, hd);
                    }
                }
            }
        }
        for (AcceptanceCriterion criterion : step.acceptance == null ? List.<AcceptanceCriterion>of() : step.acceptance) {
            CriterionEvaluation ce = new CriterionEvaluation();
            ce.acceptanceId = criterion.id;
            ce.text = criterion.text;
            ce.mode = criterion.mode;
            String cref = base + "-" + criterion.id;

            if (!"completed".equals(se.stepStatus) && !"awaiting_human".equals(se.stepStatus)) {
                ce.status = "not_met";
                ce.note = "步骤当前状态为 " + se.stepStatus + "，尚未提交可用结果";
                se.criteria.add(ce);
                continue;
            }
            if (result == null) {
                ce.status = "fail";
                String msg = "步骤标记为 " + se.stepStatus + " 但缺少结果记录";
                ce.note = msg;
                se.errors.add(CheckIssue.error("STEP_RESULT_MISSING", cref, msg));
                se.criteria.add(ce);
                continue;
            }
            if ("human".equals(criterion.mode)) {
                HumanDecision hd = decisionById.get(criterion.id);
                if (hd == null) {
                    ce.status = "pending_human";
                    ce.note = "等待人工负责人显式提交批准或拒绝";
                } else {
                    ce.humanDecision = hd;
                    String problem = validateDecision(hd, clock);
                    if (problem != null) {
                        ce.status = "fail";
                        ce.note = problem;
                        se.errors.add(CheckIssue.error("HUMAN_DECISION_INVALID", cref, problem));
                    } else if ("approve".equals(hd.decision)) {
                        ce.status = "pass";
                        ce.note = "人工批准（" + hd.reviewer + "）：" + hd.note;
                    } else {
                        ce.status = "fail";
                        ce.note = "人工拒绝（" + hd.reviewer + "）：" + hd.note;
                        se.errors.add(CheckIssue.error("HUMAN_REJECTED", cref,
                                "人工验收被拒绝：" + (hd.note == null ? "" : hd.note)));
                    }
                }
                se.criteria.add(ce);
                continue;
            }

            // auto
            AcceptanceResult ar = resultById.get(criterion.id);
            if (ar == null) {
                ce.status = "fail";
                ce.note = "提交结果缺少该验收项";
                se.errors.add(CheckIssue.error("ACCEPTANCE_MISSING", cref, "提交结果缺少验收项 " + criterion.id));
                se.criteria.add(ce);
                continue;
            }
            if (!"pass".equals(ar.status)) {
                ce.status = "fail";
                ce.note = "验收项状态为 " + ar.status + "，未通过";
                se.errors.add(CheckIssue.error("ACCEPTANCE_NOT_MET", cref,
                        "验收项 " + criterion.id + " 未通过：" + (ar.note == null ? "" : ar.note)));
                se.criteria.add(ce);
                continue;
            }
            List<String> ids = ar.evidenceIds == null ? List.of() : ar.evidenceIds;
            ce.evidenceIds = new ArrayList<>(ids);
            boolean ok = true;
            StringBuilder notes = new StringBuilder();
            if (criterion.evidenceRequired && ids.isEmpty()) {
                ok = false;
                String msg = "验收项 " + criterion.id + " 要求证据，但未引用任何证据编号";
                ce.note = msg;
                se.errors.add(CheckIssue.error("EVIDENCE_MISSING", cref, msg,
                        "在 acceptance[].evidenceIds 中引用真实有效的证据 id"));
            }
            for (String eid : ids) {
                Evidence ev = eid == null ? null : evidenceById.get(eid);
                if (ev == null) {
                    ok = false;
                    String msg = "验收项 " + criterion.id + " 引用了不存在的证据 id：" + eid;
                    se.errors.add(CheckIssue.error("EVIDENCE_MISSING", cref, msg));
                    notes.append(" 证据 ").append(eid).append(" 不存在。");
                    continue;
                }
                EvidenceService.EvidenceCheck check = EvidenceService.checkStored(ws, config, clock, ev);
                if (!check.usable()) {
                    ok = false;
                    String code = "EVIDENCE_" + check.state().toUpperCase();
                    String msg = "验收项 " + criterion.id + " 引用的证据 " + eid + " 不可用（" + check.state() + "）：" + check.message();
                    se.errors.add(CheckIssue.error(code, cref, msg,
                            "重新取得真实、有效、未过期的证据并重新提交，不得以缺失/失败/过期证据判定通过"));
                    notes.append(" 证据 ").append(eid).append(" 不可用（").append(check.state()).append("）。");
                }
            }
            if (ok) {
                ce.status = "pass";
                ce.note = ar.note == null || ar.note.isBlank() ? "证据校验通过" : ar.note;
            } else {
                ce.status = "fail";
                ce.note = (ar.note == null || ar.note.isBlank() ? "" : ar.note + "；") + notes.toString().trim();
            }
            se.criteria.add(ce);
        }
        boolean allDone = se.stepStatus.equals("completed") && !se.criteria.isEmpty()
                && se.criteria.stream().allMatch(c -> "pass".equals(c.status));
        if (se.stepStatus.equals("completed") && !allDone && se.errors.isEmpty()) {
            se.errors.add(CheckIssue.error("STEP_INVALID", base, "步骤标记为 completed 但验收项未全部通过"));
        }
        return se;
    }

    /** 校验人工决策字段；通过返回 null，否则返回问题说明。 */
    public static String validateDecision(HumanDecision hd, Clock clock) {
        if (hd == null) {
            return "缺少人工决策";
        }
        if (!"approve".equals(hd.decision) && !"reject".equals(hd.decision)) {
            return "人工决策只能是 approve 或 reject";
        }
        if (hd.reviewer == null || hd.reviewer.isBlank()) {
            return "人工决策缺少 reviewer（明确的责任人）";
        }
        if (hd.note == null || hd.note.isBlank()) {
            return "人工决策缺少 note（判断依据）";
        }
        if (hd.decidedAt == null || hd.decidedAt.isBlank()) {
            return "人工决策缺少 decidedAt";
        }
        try {
            TimeUtil.parseInstant(hd.decidedAt, clock);
        } catch (IllegalArgumentException e) {
            return "人工决策 decidedAt " + e.getMessage();
        }
        return null;
    }

    private static String taskPath(Task task) {
        return ".sat/tasks/" + task.id + ".json";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonPropertyOrder({"taskId", "title", "level", "reportedStatus", "overallStatus", "acceptance", "pendingHuman", "errors", "steps", "allPassed", "complete"})
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class TaskEvaluation {
        public String taskId;
        public String title;
        public String level;
        public String reportedStatus;
        public String overallStatus;
        public List<CriterionEvaluation> acceptance = new ArrayList<>();
        public List<CriterionEvaluation> pendingHuman = new ArrayList<>();
        public List<CheckIssue> errors = new ArrayList<>();
        public List<StepEvaluation> steps = new ArrayList<>();
        public boolean allPassed;
        public boolean complete;

        @JsonIgnore
        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonPropertyOrder({"stepId", "title", "stepStatus", "criteria", "errors"})
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class StepEvaluation {
        public String stepId;
        public String title;
        public String stepStatus;
        public List<CriterionEvaluation> criteria = new ArrayList<>();
        public List<CheckIssue> errors = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonPropertyOrder({"acceptanceId", "text", "mode", "status", "evidenceIds", "note", "humanDecision", "errors"})
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class CriterionEvaluation {
        public String acceptanceId;
        public String text;
        public String mode;
        public String status;
        public List<String> evidenceIds;
        public String note;
        public HumanDecision humanDecision;
        public List<CheckIssue> errors = new ArrayList<>();
    }
}
