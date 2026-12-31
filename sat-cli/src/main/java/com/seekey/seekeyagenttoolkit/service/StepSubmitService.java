package com.seekey.seekeyagenttoolkit.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.AcceptanceResult;
import com.seekey.seekeyagenttoolkit.model.Evidence;
import com.seekey.seekeyagenttoolkit.model.HistoryEvent;
import com.seekey.seekeyagenttoolkit.model.HumanDecision;
import com.seekey.seekeyagenttoolkit.model.PlanStep;
import com.seekey.seekeyagenttoolkit.model.StepResult;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.model.TaskIndex;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * step submit 的核心状态机：
 * - done：校验证据与验收项；自动项必须真实通过；人工项缺失时转入 awaiting_human；
 * - failed/blocked：记录尝试与原因，不产生完成声明；
 * - awaiting_human 的后续提交：只接受 humanDecisions，人工明确批准后才完成。
 */
public final class StepSubmitService {
    private static final Set<String> ROOT_FIELDS = Set.of(
            "taskId", "stepId", "status", "summary", "evidence", "acceptance", "humanDecisions");
    private static final Set<String> ACCEPTANCE_FIELDS = Set.of("acceptanceId", "status", "note", "evidenceIds");
    private static final Set<String> DECISION_FIELDS = Set.of("acceptanceId", "decision", "reviewer", "note", "decidedAt");

    private StepSubmitService() {
    }

    public static Outcome submit(Workspace ws, String taskOption, JsonNode root, Clock clock) {
        if (root == null || !root.isObject()) {
            throw invalid("RESULT_INVALID", "结果文件顶层必须是 JSON 对象");
        }
        Iterator<String> rootNames = root.fieldNames();
        while (rootNames.hasNext()) {
            String f = rootNames.next();
            if (!ROOT_FIELDS.contains(f)) {
                throw invalid("RESULT_FIELD_UNKNOWN", "结果文件含未知字段「" + f + "」，允许：" + ROOT_FIELDS);
            }
        }
        TaskIndex index = IndexService.ensureIndex(ws, clock).index();
        String fileTaskId = optionalText(root, "taskId");
        Task task;
        if (taskOption != null) {
            task = IndexService.loadTask(ws, taskOption);
            if (fileTaskId != null && !fileTaskId.equals(task.id)) {
                throw invalid("TASK_MISMATCH", "结果文件 taskId=" + fileTaskId + " 与 --task " + taskOption + " 不一致");
            }
        } else if (index.activeTaskId != null) {
            task = IndexService.loadTask(ws, index.activeTaskId);
            if (fileTaskId != null && !fileTaskId.equals(task.id)) {
                throw invalid("TASK_MISMATCH", "结果文件 taskId=" + fileTaskId + " 与当前活动任务 " + task.id + " 不一致",
                        "先运行 sat task activate " + fileTaskId + "，或从结果文件中移除 taskId");
            }
        } else if (fileTaskId != null) {
            task = IndexService.loadTask(ws, fileTaskId);
        } else {
            throw new SatException(ExitCode.STATE, "NO_ACTIVE_TASK", "当前没有可提交的活动任务。",
                    "运行 sat task create 创建任务，或用 --task 指定任务");
        }

        PlanStep current = task.currentStep();
        if (current == null) {
            throw new SatException(ExitCode.STATE, "TASK_COMPLETED", "任务 " + task.id + " 已完成，没有待提交的步骤。",
                    "如需返工，请创建新任务，或使用 sat verify 复核证据");
        }
        String fileStepId = optionalText(root, "stepId");
        if (fileStepId != null && !fileStepId.equals(current.id)) {
            throw invalid("STEP_MISMATCH", "结果文件 stepId=" + fileStepId + " 与当前步骤 " + current.id + " 不一致",
                    "每一步只能提交当前步骤；运行 sat next 查看当前步骤");
        }
        String statusRaw = requiredText(root, "status", "结果文件缺少 status（done/failed/blocked）");
        String status = statusRaw.toLowerCase(Locale.ROOT);
        if (!Set.of("done", "failed", "blocked").contains(status)) {
            throw invalid("RESULT_STATUS", "status 非法「" + statusRaw + "」，允许：done、failed、blocked");
        }
        String summary = requiredText(root, "summary", "结果文件缺少 summary");
        if (summary.length() > 2000) {
            throw invalid("RESULT_SUMMARY", "summary 不能超过 2000 字符");
        }
        if (com.seekey.seekeyagenttoolkit.check.PlaceholderScanner.containsPlaceholder(summary, ws.config())) {
            throw invalid("PLACEHOLDER", "summary 包含未替换的占位符，请填写真实结果摘要");
        }
        JsonNode evidenceNode = root.get("evidence");
        if (evidenceNode != null && !evidenceNode.isNull() && !evidenceNode.isArray()) {
            throw invalid("RESULT_EVIDENCE", "evidence 必须是数组");
        }
        List<JsonNode> evidenceNodes = new ArrayList<>();
        if (evidenceNode != null && evidenceNode.isArray()) {
            evidenceNode.forEach(evidenceNodes::add);
        }
        JsonNode acceptanceNode = root.get("acceptance");
        if (acceptanceNode != null && !acceptanceNode.isNull() && !acceptanceNode.isArray()) {
            throw invalid("RESULT_ACCEPTANCE", "acceptance 必须是数组");
        }
        List<JsonNode> acceptanceNodes = new ArrayList<>();
        if (acceptanceNode != null && acceptanceNode.isArray()) {
            acceptanceNode.forEach(acceptanceNodes::add);
        }
        JsonNode decisionsNode = root.get("humanDecisions");
        if (decisionsNode != null && !decisionsNode.isNull() && !decisionsNode.isArray()) {
            throw invalid("RESULT_HUMAN_DECISIONS", "humanDecisions 必须是数组");
        }
        List<JsonNode> decisionNodes = new ArrayList<>();
        if (decisionsNode != null && decisionsNode.isArray()) {
            decisionsNode.forEach(decisionNodes::add);
        }

        if (!"done".equals(status)) {
            if (!acceptanceNodes.isEmpty() || !decisionNodes.isEmpty()) {
                throw invalid("RESULT_FIELD_UNEXPECTED",
                        "status=" + status + " 时不能提交 acceptance 或 humanDecisions，只记录失败/阻塞与可选证据");
            }
            return recordFailureOrBlocked(ws, task, current, status, summary, evidenceNodes, clock);
        }

        boolean approvalOnly = "awaiting_human".equals(current.status) && current.result != null && acceptanceNodes.isEmpty();
        if (approvalOnly) {
            if (!evidenceNodes.isEmpty()) {
                throw invalid("RESULT_FIELD_UNEXPECTED",
                        "当前步骤正在等待人工判断，提交只需 humanDecisions，不要重复 evidence 或 acceptance");
            }
            return continueHumanReview(ws, task, current, summary, decisionNodes, clock);
        }
        if (acceptanceNodes.isEmpty()) {
            throw invalid("ACCEPTANCE_MISSING",
                    "status=done 时必须提交非空 acceptance 数组，覆盖当前步骤全部验收项");
        }
        return submitDoneFull(ws, task, current, summary, evidenceNodes, acceptanceNodes, decisionNodes, clock);
    }

    private static Outcome submitDoneFull(Workspace ws, Task task, PlanStep step, String summary,
                                          List<JsonNode> evidenceNodes, List<JsonNode> acceptanceNodes,
                                          List<JsonNode> decisionNodes, Clock clock) {
        // 1) 证据准备（不落盘）
        List<EvidenceService.PreparedEvidence> prepared = prepareAll(ws, task, step, evidenceNodes, clock);
        Map<String, Evidence> evidenceById = new LinkedHashMap<>();
        for (EvidenceService.PreparedEvidence p : prepared) {
            Evidence ev = p.evidence;
            if (!"pass".equals(ev.status) || (("command".equals(ev.type) || "test".equals(ev.type)) && (ev.exitCode == null || ev.exitCode != 0))) {
                throw invalid("EVIDENCE_FAILED",
                        "status=done 只能提交通过的有效证据；证据 " + ev.id + " 的状态为 " + ev.status
                                + (ev.exitCode == null ? "" : "，exitCode=" + ev.exitCode));
            }
            evidenceById.put(ev.id, ev);
        }

        // 2) 验收项覆盖与引用检查
        Map<String, AcceptanceCriterion> criteria = new LinkedHashMap<>();
        for (AcceptanceCriterion c : step.acceptance) {
            criteria.put(c.id, c);
        }
        Map<String, AcceptanceResult> parsedAcceptance = new LinkedHashMap<>();
        for (int i = 0; i < acceptanceNodes.size(); i++) {
            JsonNode node = acceptanceNodes.get(i);
            String loc = "acceptance[" + i + "]";
            if (!node.isObject()) {
                throw invalid("ACCEPTANCE_INVALID", loc + " 必须是对象");
            }
            checkFields(node, ACCEPTANCE_FIELDS, loc);
            String aid = requiredText(node, "acceptanceId", loc + " 缺少 acceptanceId");
            AcceptanceCriterion criterion = criteria.get(aid);
            if (criterion == null) {
                throw invalid("ACCEPTANCE_UNKNOWN", loc + " 引用了当前步骤不存在的验收项 " + aid);
            }
            if (parsedAcceptance.containsKey(aid)) {
                throw invalid("ACCEPTANCE_DUPLICATE", "验收项重复提交：" + aid);
            }
            String astatus = optionalText(node, "status");
            String note = optionalText(node, "note");
            List<String> ids = stringArray(node, "evidenceIds", loc);
            AcceptanceResult ar = new AcceptanceResult();
            ar.acceptanceId = aid;
            ar.note = note;
            ar.evidenceIds = new ArrayList<>(ids);
            if ("auto".equals(criterion.mode)) {
                if (astatus == null || !"pass".equalsIgnoreCase(astatus)) {
                    throw invalid("ACCEPTANCE_NOT_MET", "验收项 " + aid + " 为自动证据项，status=done 时必须为 pass");
                }
                if (criterion.evidenceRequired && ids.isEmpty()) {
                    throw invalid("EVIDENCE_MISSING", "验收项 " + aid + " 要求证据，但 evidenceIds 为空");
                }
                for (String eid : ids) {
                    if (!evidenceById.containsKey(eid)) {
                        throw invalid("EVIDENCE_MISSING", "验收项 " + aid + " 引用了未提交的证据 id：" + eid);
                    }
                }
                ar.status = "pass";
            } else {
                // 人工项：不接受调用方自报 pass 作为通过依据，必须看 humanDecisions
                ar.status = "pending_human";
            }
            parsedAcceptance.put(aid, ar);
        }
        for (AcceptanceCriterion c : step.acceptance) {
            if (!parsedAcceptance.containsKey(c.id)) {
                throw invalid("ACCEPTANCE_MISSING", "acceptance 缺少当前步骤的验收项 " + c.id + "（" + c.text + "）");
            }
        }

        // 3) 人工决策解析（只针对 human 项）
        Map<String, HumanDecision> decisions = parseDecisions(decisionNodes, criteria, ws.config(), clock);
        List<CriterionEvaluationHolder> pendingHuman = new ArrayList<>();
        List<HumanDecision> rejections = new ArrayList<>();
        List<HumanDecision> approvals = new ArrayList<>();
        for (AcceptanceCriterion c : step.acceptance) {
            if (!"human".equals(c.mode)) {
                continue;
            }
            HumanDecision hd = decisions.get(c.id);
            AcceptanceResult ar = parsedAcceptance.get(c.id);
            if (hd == null) {
                pendingHuman.add(new CriterionEvaluationHolder(c.id, c.text));
                ar.status = "pending_human";
            } else if ("approve".equals(hd.decision)) {
                approvals.add(hd);
                ar.status = "approved";
                ar.note = "人工批准（" + hd.reviewer + "）：" + hd.note;
            } else {
                rejections.add(hd);
                ar.status = "rejected";
                ar.note = "人工拒绝（" + hd.reviewer + "）：" + hd.note;
            }
        }

        String now = TimeUtil.nowIso(clock);
        // 4) 人工拒绝：记录失败尝试，不完成步骤
        if (!rejections.isEmpty()) {
            HumanDecision first = rejections.get(0);
            step.attempts++;
            step.status = "pending";
            step.blockedReason = null;
            step.result = null;
            task.status = "in_progress";
            task.history.add(new HistoryEvent(now, "human_rejected", step.id,
                    "人工拒绝验收项 " + first.acceptanceId + "（" + first.reviewer + "）：" + first.note));
            EvidenceService.commit(ws, prepared);
            TaskService.saveTask(ws, task, clock);
            IndexService.ensureIndex(ws, clock);
            Map<String, Object> data = baseData(task, step, "human_rejected");
            data.put("rejected", rejections.stream().map(d -> Map.of(
                    "acceptanceId", d.acceptanceId, "reviewer", d.reviewer, "note", d.note)).toList());
            Outcome outcome = new Outcome(ExitCode.CHECK_FAILED, "人工验收被拒绝，步骤退回待返工。", data);
            outcome.lines.add("步骤 " + step.id + " 被人工拒绝，已退回 pending；修复后重新提交 done。");
            return outcome;
        }

        // 5) 组装 StepResult 并落盘证据
        StepResult result = new StepResult();
        result.submittedAt = now;
        result.summary = summary;
        result.evidence = new ArrayList<>(evidenceById.values());
        result.acceptance = new ArrayList<>(parsedAcceptance.values());
        result.humanDecisions = new ArrayList<>(approvals);
        EvidenceService.commit(ws, prepared);

        if (!pendingHuman.isEmpty()) {
            // 自动项已通过但人工项待判断：保存待审结果，等待人工
            result.status = "awaiting_human";
            step.attempts++;
            step.status = "awaiting_human";
            step.blockedReason = null;
            step.result = result;
            task.status = "awaiting_human";
            task.history.add(new HistoryEvent(now, "awaiting_human", step.id,
                    "自动项已通过，等待人工判断：" + String.join(",", pendingHuman.stream().map(p -> p.id).toList())));
            TaskService.saveTask(ws, task, clock);
            IndexService.ensureIndex(ws, clock);
            Map<String, Object> data = baseData(task, step, "awaiting_human");
            data.put("pendingHuman", pendingHuman.stream().map(p -> Map.of("acceptanceId", p.id, "text", p.text)).toList());
            data.put("next", "由人工负责人审阅后提交 tmp/human-review.json（仅含 taskId、stepId、status=done、summary、humanDecisions）");
            Outcome outcome = new Outcome(ExitCode.STATE,
                    "步骤 " + step.id + " 的自动验收项与证据已保存，仍需人工判断；未完成任务。", data);
            outcome.warnings.add(CheckIssue.warning("HUMAN_DECISION_REQUIRED", ".sat/tasks/" + task.id + ".json#" + step.id,
                    "人工验收项必须由人工负责人显式提交 approving/rejecting 决策，SAT 不会自动推断"));
            outcome.lines.add("等待人工决策：" + String.join("、", pendingHuman.stream().map(p -> p.id + " " + p.text).toList()));
            outcome.lines.add("人工复核模板见 tmp/human-review.json（由人工负责人填写 reviewer、note、decision）。");
            return outcome;
        }

        // 6) 全部通过：完成步骤并复验
        result.status = "completed";
        result.completedAt = now;
        step.attempts++;
        step.status = "completed";
        step.blockedReason = null;
        step.result = result;
        finalizeStepAndTask(task);
        verifyStepAcceptance(ws, task, step, clock);
        TaskService.saveTask(ws, task, clock);
        IndexService.ensureIndex(ws, clock);
        return completedOutcome(task, step, "步骤与证据校验通过，已推进。");
    }

    private static Outcome continueHumanReview(Workspace ws, Task task, PlanStep step, String summary,
                                               List<JsonNode> decisionNodes, Clock clock) {
        if (decisionNodes.isEmpty()) {
            throw invalid("HUMAN_DECISION_REQUIRED", "当前步骤等待人工判断，humanDecisions 不能为空");
        }
        Map<String, AcceptanceCriterion> criteria = new LinkedHashMap<>();
        for (AcceptanceCriterion c : step.acceptance) {
            criteria.put(c.id, c);
        }
        Map<String, HumanDecision> submitted = parseDecisions(decisionNodes, criteria, ws.config(), clock);
        Map<String, HumanDecision> merged = new LinkedHashMap<>();
        for (HumanDecision old : step.result.humanDecisions == null ? List.<HumanDecision>of() : step.result.humanDecisions) {
            if (old != null && old.acceptanceId != null && "approve".equals(old.decision)) {
                merged.put(old.acceptanceId, old);
            }
        }
        merged.putAll(submitted);

        List<CriterionEvaluationHolder> pendingHuman = new ArrayList<>();
        List<HumanDecision> rejections = new ArrayList<>();
        List<HumanDecision> approvals = new ArrayList<>();
        for (AcceptanceCriterion c : step.acceptance) {
            if (!"human".equals(c.mode)) {
                continue;
            }
            HumanDecision hd = merged.get(c.id);
            if (hd == null) {
                pendingHuman.add(new CriterionEvaluationHolder(c.id, c.text));
            } else if ("approve".equals(hd.decision)) {
                approvals.add(hd);
            } else {
                rejections.add(hd);
            }
        }
        String now = TimeUtil.nowIso(clock);
        if (!rejections.isEmpty()) {
            HumanDecision first = rejections.get(0);
            step.status = "pending";
            step.blockedReason = null;
            step.result = null;
            task.status = "in_progress";
            task.history.add(new HistoryEvent(now, "human_rejected", step.id,
                    "人工拒绝验收项 " + first.acceptanceId + "（" + first.reviewer + "）：" + first.note));
            TaskService.saveTask(ws, task, clock);
            IndexService.ensureIndex(ws, clock);
            Map<String, Object> data = baseData(task, step, "human_rejected");
            data.put("rejected", rejections.stream().map(d -> Map.of(
                    "acceptanceId", d.acceptanceId, "reviewer", d.reviewer, "note", d.note)).toList());
            return new Outcome(ExitCode.CHECK_FAILED, "人工验收被拒绝，步骤退回待返工。", data);
        }

        StepResult result = step.result;
        result.humanDecisions = new ArrayList<>(approvals);
        for (AcceptanceResult ar : result.acceptance) {
            if ("human".equals(criteria.get(ar.acceptanceId).mode)) {
                HumanDecision hd = merged.get(ar.acceptanceId);
                if (hd == null) {
                    ar.status = "pending_human";
                } else {
                    ar.status = "approved";
                    ar.note = "人工批准（" + hd.reviewer + "）：" + hd.note;
                }
            }
        }
        if (!pendingHuman.isEmpty()) {
            task.history.add(new HistoryEvent(now, "human_partial", step.id,
                    "已收到部分人工批准，仍待：" + String.join(",", pendingHuman.stream().map(p -> p.id).toList())));
            TaskService.saveTask(ws, task, clock);
            IndexService.ensureIndex(ws, clock);
            Map<String, Object> data = baseData(task, step, "awaiting_human");
            data.put("pendingHuman", pendingHuman.stream().map(p -> Map.of("acceptanceId", p.id, "text", p.text)).toList());
            data.put("next", "继续由人工负责人提交剩余 humanDecisions");
            return new Outcome(ExitCode.STATE, "已记录部分人工决策，仍有验收项等待人工判断。", data);
        }

        result.status = "completed";
        result.completedAt = now;
        result.summary = summary;
        step.status = "completed";
        step.blockedReason = null;
        step.result = result;
        finalizeStepAndTask(task);
        // 关键：等待期间若自动证据已过期/被删，这里会拒绝完成（不保存）
        verifyStepAcceptance(ws, task, step, clock);
        task.history.add(new HistoryEvent(now, "human_approved", step.id,
                "人工批准：" + String.join(",", approvals.stream().map(d -> d.acceptanceId + "@" + d.reviewer).toList())));
        TaskService.saveTask(ws, task, clock);
        IndexService.ensureIndex(ws, clock);
        return completedOutcome(task, step, "人工验收已批准，步骤与任务验收通过。");
    }

    private static Outcome recordFailureOrBlocked(Workspace ws, Task task, PlanStep step, String status, String summary,
                                                  List<JsonNode> evidenceNodes, Clock clock) {
        List<EvidenceService.PreparedEvidence> prepared = prepareAll(ws, task, step, evidenceNodes, clock);
        EvidenceService.commit(ws, prepared);
        String now = TimeUtil.nowIso(clock);
        step.attempts++;
        step.result = null;
        if ("failed".equals(status)) {
            step.status = "pending";
            step.blockedReason = null;
            task.status = "in_progress";
            task.history.add(new HistoryEvent(now, "step_failed", step.id, summary));
        } else {
            step.status = "blocked";
            step.blockedReason = summary;
            task.status = "blocked";
            task.history.add(new HistoryEvent(now, "step_blocked", step.id, summary));
        }
        TaskService.saveTask(ws, task, clock);
        IndexService.ensureIndex(ws, clock);
        Map<String, Object> data = baseData(task, step, "failed".equals(status) ? "failed" : "blocked");
        data.put("summary", summary);
        int exit = "failed".equals(status) ? ExitCode.CHECK_FAILED : ExitCode.STATE;
        String msg = "failed".equals(status)
                ? "步骤 " + step.id + " 已记录为失败（attempts=" + step.attempts + "），需修复后重新提交 done。"
                : "步骤 " + step.id + " 已记录为阻塞（attempts=" + step.attempts + "），需解除阻塞后重新提交 done。";
        return new Outcome(exit, msg, data);
    }

    private static void finalizeStepAndTask(Task task) {
        boolean allDone = task.plan.steps.stream().allMatch(s -> "completed".equals(s.status));
        task.status = allDone ? "completed" : "in_progress";
    }

    private static void verifyStepAcceptance(Workspace ws, Task task, PlanStep step, Clock clock) {
        AcceptanceService.TaskEvaluation eval = AcceptanceService.evaluate(ws, task, clock);
        AcceptanceService.StepEvaluation se = eval.steps.stream()
                .filter(s -> s.stepId.equals(step.id)).findFirst().orElse(null);
        boolean stepOk = se != null && "completed".equals(se.stepStatus)
                && se.criteria.stream().allMatch(c -> "pass".equals(c.status));
        if (!stepOk || !eval.errors.isEmpty()) {
            String detail = eval.errors.isEmpty()
                    ? (se == null ? "无法定位步骤" : se.criteria.stream().filter(c -> !"pass".equals(c.status))
                    .map(c -> c.acceptanceId + "=" + c.status + (c.note == null ? "" : "：" + c.note))
                    .findFirst().orElse("验收项未全部通过"))
                    : eval.errors.get(0).message;
            throw new SatException(ExitCode.CHECK_FAILED, "ACCEPTANCE_FAILED",
                    "复验未通过，拒绝将步骤标记为完成：" + detail,
                    "检查证据是否在等待期间过期/被删，或验收项是否真实满足；修复后重新提交");
        }
    }

    private static Outcome completedOutcome(Task task, PlanStep step, String message) {
        String state = "completed".equals(task.status) ? "task_completed" : "step_completed";
        Map<String, Object> data = baseData(task, step, state);
        boolean taskDone = "completed".equals(task.status);
        String summary = taskDone
                ? "任务 " + task.id + " 全部步骤通过，验收完成。"
                : "步骤 " + step.id + " 完成，任务进度 " + task.completedSteps() + "/" + task.plan.steps.size() + "。";
        Outcome outcome = new Outcome(ExitCode.OK, summary, data);
        outcome.lines.add(message);
        if (!taskDone) {
            outcome.lines.add("下一步：运行 sat next 获取唯一下一步，再运行 sat context --step 生成精简上下文。");
        } else {
            outcome.lines.add("建议运行 sat verify --task " + task.id + " 做最终复核。");
        }
        return outcome;
    }

    private static Map<String, Object> baseData(Task task, PlanStep step, String state) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("state", state);
        data.put("taskId", task.id);
        data.put("taskStatus", task.status);
        data.put("stepId", step.id);
        data.put("stepStatus", step.status);
        data.put("attempts", step.attempts);
        data.put("progress", Map.of("completed", task.completedSteps(), "total", task.plan.steps.size()));
        return data;
    }

    private static List<EvidenceService.PreparedEvidence> prepareAll(Workspace ws, Task task, PlanStep step,
                                                                     List<JsonNode> evidenceNodes, Clock clock) {
        List<EvidenceService.PreparedEvidence> prepared = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < evidenceNodes.size(); i++) {
            prepared.add(EvidenceService.prepare(ws, ws.config(), clock, task.id, step.id, evidenceNodes.get(i), i, seen));
        }
        return prepared;
    }

    private static Map<String, HumanDecision> parseDecisions(List<JsonNode> nodes, Map<String, AcceptanceCriterion> criteria,
                                                             Config config, Clock clock) {
        Map<String, HumanDecision> decisions = new LinkedHashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            JsonNode node = nodes.get(i);
            String loc = "humanDecisions[" + i + "]";
            if (!node.isObject()) {
                throw invalid("HUMAN_DECISION_INVALID", loc + " 必须是对象");
            }
            checkFields(node, DECISION_FIELDS, loc);
            String aid = requiredText(node, "acceptanceId", loc + " 缺少 acceptanceId");
            AcceptanceCriterion criterion = criteria.get(aid);
            if (criterion == null) {
                throw invalid("HUMAN_DECISION_INVALID", loc + " 引用了不存在的验收项 " + aid);
            }
            if (!"human".equals(criterion.mode)) {
                throw invalid("HUMAN_DECISION_INVALID", loc + " 验收项 " + aid + " 是 auto 模式，不能提交人工决策");
            }
            if (decisions.containsKey(aid)) {
                throw invalid("HUMAN_DECISION_INVALID", "同一验收项提交了多个人工决策：" + aid);
            }
            HumanDecision hd = new HumanDecision();
            hd.acceptanceId = aid;
            String decision = requiredText(node, "decision", loc + " 缺少 decision").toLowerCase(Locale.ROOT);
            if (!"approve".equals(decision) && !"reject".equals(decision)) {
                throw invalid("HUMAN_DECISION_INVALID", loc + " decision 只能是 approve 或 reject");
            }
            hd.decision = decision;
            hd.reviewer = requiredText(node, "reviewer", loc + " 缺少 reviewer（人工负责人标识）");
            hd.note = requiredText(node, "note", loc + " 缺少 note（人工判断依据）");
            if (com.seekey.seekeyagenttoolkit.check.PlaceholderScanner.containsPlaceholder(hd.reviewer, config)) {
                throw invalid("PLACEHOLDER", loc + " reviewer 包含未替换的占位符");
            }
            if (com.seekey.seekeyagenttoolkit.check.PlaceholderScanner.containsPlaceholder(hd.note, config)) {
                throw invalid("PLACEHOLDER", loc + " note 包含未替换的占位符");
            }
            hd.decidedAt = optionalText(node, "decidedAt");
            if (hd.decidedAt == null) {
                hd.decidedAt = TimeUtil.nowIso(clock);
            }
            String problem = AcceptanceService.validateDecision(hd, clock);
            if (problem != null) {
                throw invalid("HUMAN_DECISION_INVALID", loc + " " + problem);
            }
            decisions.put(aid, hd);
        }
        return decisions;
    }

    private static void checkFields(JsonNode node, Set<String> allowed, String loc) {
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String f = names.next();
            if (!allowed.contains(f)) {
                throw invalid("RESULT_FIELD_UNKNOWN", loc + " 含未知字段「" + f + "」，允许：" + allowed);
            }
        }
    }

    private static List<String> stringArray(JsonNode node, String field, String loc) {
        JsonNode arr = node.get(field);
        List<String> result = new ArrayList<>();
        if (arr == null || arr.isNull()) {
            return result;
        }
        if (!arr.isArray()) {
            throw invalid("ACCEPTANCE_INVALID", loc + " 字段 " + field + " 必须是字符串数组");
        }
        for (JsonNode item : arr) {
            if (!item.isTextual() || item.asText().isBlank()) {
                throw invalid("ACCEPTANCE_INVALID", loc + " 字段 " + field + " 只能包含非空字符串");
            }
            result.add(item.asText());
        }
        return result;
    }

    private static String optionalText(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isTextual()) {
            throw invalid("RESULT_FIELD_TYPE", "字段 " + field + " 必须是字符串");
        }
        String s = v.asText();
        return s.isBlank() ? null : s;
    }

    private static String requiredText(JsonNode node, String field, String message) {
        String s = optionalText(node, field);
        if (s == null) {
            throw invalid("RESULT_FIELD_MISSING", message);
        }
        return s.trim();
    }

    private static SatException invalid(String code, String message) {
        return invalid(code, message, null);
    }

    private static SatException invalid(String code, String message, String hint) {
        return new SatException(ExitCode.CHECK_FAILED, code, message, hint);
    }

    private record CriterionEvaluationHolder(String id, String text) {
    }

    public static final class Outcome {
        public final int exitCode;
        public final String summary;
        public final Map<String, Object> data;
        public final List<CheckIssue> errors = new ArrayList<>();
        public final List<CheckIssue> warnings = new ArrayList<>();
        public final List<String> lines = new ArrayList<>();

        public Outcome(int exitCode, String summary, Map<String, Object> data) {
            this.exitCode = exitCode;
            this.summary = summary;
            this.data = data;
        }
    }
}
