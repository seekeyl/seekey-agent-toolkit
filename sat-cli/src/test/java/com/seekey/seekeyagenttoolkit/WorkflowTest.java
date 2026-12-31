package com.seekey.seekeyagenttoolkit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Json;
import com.seekey.seekeyagenttoolkit.core.Level;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.PlanStep;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.service.AcceptanceService;
import com.seekey.seekeyagenttoolkit.service.IndexService;
import com.seekey.seekeyagenttoolkit.service.NavigationService;
import com.seekey.seekeyagenttoolkit.service.PlanFactory;
import com.seekey.seekeyagenttoolkit.service.ProjectChecker;
import com.seekey.seekeyagenttoolkit.service.StepSubmitService;
import com.seekey.seekeyagenttoolkit.service.TaskService;
import com.seekey.seekeyagenttoolkit.service.VerifyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowTest {
    @TempDir
    Path temp;

    private Path demo() throws Exception {
        return TestSupport.copyDemo(temp);
    }

    private static JsonNode json(String text) throws Exception {
        return Json.json().readTree(text);
    }

    private static ObjectNode result(String taskId, String stepId, String status, String summary) {
        ObjectNode root = Json.json().createObjectNode();
        root.put("taskId", taskId);
        root.put("stepId", stepId);
        root.put("status", status);
        root.put("summary", summary);
        root.putArray("evidence");
        root.putArray("acceptance");
        return root;
    }

    private static ObjectNode note(ObjectNode root, String id, String content) {
        ObjectNode ev = ((ArrayNode) root.get("evidence")).addObject();
        ev.put("id", id);
        ev.put("type", "note");
        ev.put("summary", "测试证据 " + id);
        ev.put("content", content);
        return root;
    }

    private static ObjectNode pass(ObjectNode root, String acceptanceId, String... evidenceIds) {
        ObjectNode ar = ((ArrayNode) root.get("acceptance")).addObject();
        ar.put("acceptanceId", acceptanceId);
        ar.put("status", "pass");
        ArrayNode ids = ar.putArray("evidenceIds");
        for (String id : evidenceIds) {
            ids.add(id);
        }
        ar.put("note", "测试通过说明");
        return root;
    }

    private static ObjectNode decision(ObjectNode root, String acceptanceId, String decision, String reviewer, String note) {
        ArrayNode arr = root.has("humanDecisions") ? (ArrayNode) root.get("humanDecisions") : root.putArray("humanDecisions");
        ObjectNode hd = arr.addObject();
        hd.put("acceptanceId", acceptanceId);
        hd.put("decision", decision);
        hd.put("reviewer", reviewer);
        hd.put("note", note);
        return root;
    }

    private static void submitDoneWithNote(Workspace ws, Task task, String stepId, Clock clock) {
        PlanStep step = stepById(task, stepId);
        ObjectNode r = result(task.id, stepId, "done", "完成 " + stepId);
        note(r, "E1", "步骤 " + stepId + " 的真实测试记录");
        for (AcceptanceCriterion c : step.acceptance) {
            pass(r, c.id, "E1");
        }
        StepSubmitService.Outcome out = StepSubmitService.submit(ws, null, r, clock);
        assertEquals(ExitCode.OK, out.exitCode, () -> "提交 " + stepId + " 失败：" + out.summary + " " + out.data);
    }

    private static PlanStep stepById(Task task, String stepId) {
        return task.plan.steps.stream().filter(s -> s.id.equals(stepId)).findFirst().orElseThrow();
    }

    @Test
    void l2FlowEnforcesEvidenceAndCompletes() throws Exception {
        Path wsDir = demo();
        Workspace ws = TestSupport.open(wsDir);
        Clock clock = TestSupport.FIXED;
        Task task = TaskService.create(ws, Level.L2, "L2 证据测试", "", List.of("G1"), List.of(), List.of(), List.of("追加验收项"), List.of(), false, clock);
        assertEquals("T-0001", task.id);
        assertEquals(3, task.plan.steps.size());

        CliResult next1 = NavigationService.next(ws, null, clock);
        assertEquals(ExitCode.OK, next1.exitCode);
        assertEquals("ready", ((Map<?, ?>) next1.data).get("state"));
        CliResult ctx = NavigationService.context(ws, null, "S1", 2000, clock);
        assertEquals(ExitCode.OK, ctx.exitCode);
        String context = String.valueOf(((Map<?, ?>) ctx.data).get("context"));
        assertTrue(context.contains("S1"));
        assertTrue(context.contains("S1-A1"));
        assertTrue(context.contains("result.json"));
        assertTrue(context.length() <= 2000);
        // 不出现未来步骤的验收项
        assertFalse(context.contains("S2-A1"));
        assertFalse(context.contains("S3"));

        // 缺少证据 -> 退出码 1，步骤不推进
        ObjectNode bad = result(task.id, "S1", "done", "没有证据");
        pass(bad, "S1-A1", "E1");
        pass(bad, "S1-A2", "E1");
        SatException missing = assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, bad, clock));
        assertEquals("EVIDENCE_MISSING", missing.code());
        assertEquals(ExitCode.CHECK_FAILED, missing.exitCode());
        assertEquals("S1", IndexService.loadTask(ws, task.id).currentStep().id);
        assertTrue(NavigationService.next(ws, null, clock).exitCode == ExitCode.OK);

        // 证据路径越界/绝对路径/不存在
        for (String badPath : new String[]{"../outside.log", "C:/Windows/win.ini", "/etc/passwd"}) {
            ObjectNode r = result(task.id, "S1", "done", "非法路径");
            ObjectNode ev = ((ArrayNode) r.get("evidence")).addObject();
            ev.put("id", "E1");
            ev.put("type", "file");
            ev.put("path", badPath);
            ev.put("summary", "非法文件");
            pass(r, "S1-A1", "E1");
            pass(r, "S1-A2", "E1");
            SatException ex = assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, r, clock), badPath);
            assertTrue(ex.code().equals("EVIDENCE_PATH_UNSAFE") || ex.code().equals("EVIDENCE_PATH"), badPath + " -> " + ex.code());
        }
        ObjectNode nonexistent = result(task.id, "S1", "done", "文件不存在");
        ObjectNode ev = ((ArrayNode) nonexistent.get("evidence")).addObject();
        ev.put("id", "E1");
        ev.put("type", "file");
        ev.put("path", "tmp/not-exists.log");
        ev.put("summary", "不存在的文件");
        pass(nonexistent, "S1-A1", "E1");
        pass(nonexistent, "S1-A2", "E1");
        SatException noFile = assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, nonexistent, clock));
        assertEquals("EVIDENCE_MISSING", noFile.code());

        // 失败证据不能用于 done
        ObjectNode failedEv = result(task.id, "S1", "done", "失败命令");
        ObjectNode cmd = ((ArrayNode) failedEv.get("evidence")).addObject();
        cmd.put("id", "E1");
        cmd.put("type", "command");
        cmd.put("command", "echo test");
        cmd.put("exitCode", 1);
        cmd.put("summary", "失败输出");
        cmd.put("output", "FAIL");
        pass(failedEv, "S1-A1", "E1");
        pass(failedEv, "S1-A2", "E1");
        assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, failedEv, clock));

        // 过期与未来观测时间
        ObjectNode expired = result(task.id, "S1", "done", "过期证据");
        ObjectNode old = ((ArrayNode) expired.get("evidence")).addObject();
        old.put("id", "E1");
        old.put("type", "note");
        old.put("summary", "过期记录");
        old.put("content", "旧内容");
        old.put("observedAt", "2010-01-01");
        pass(expired, "S1-A1", "E1");
        pass(expired, "S1-A2", "E1");
        SatException exExpired = assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, expired, clock));
        assertEquals("EVIDENCE_EXPIRED", exExpired.code());

        ObjectNode future = result(task.id, "S1", "done", "未来证据");
        ObjectNode fut = ((ArrayNode) future.get("evidence")).addObject();
        fut.put("id", "E1");
        fut.put("type", "note");
        fut.put("summary", "未来记录");
        fut.put("content", "未来内容");
        fut.put("observedAt", "2099-01-01T00:00:00Z");
        pass(future, "S1-A1", "E1");
        pass(future, "S1-A2", "E1");
        assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, future, clock));

        // 合法提交 S1（note/text 证据）
        ObjectNode s1 = result(task.id, "S1", "done", "完成 S1 分析");
        note(s1, "E1", "分析记录：影响范围与风险");
        pass(s1, "S1-A1", "E1");
        pass(s1, "S1-A2", "E1");
        StepSubmitService.Outcome out1 = StepSubmitService.submit(ws, null, s1, clock);
        assertEquals(ExitCode.OK, out1.exitCode);
        assertEquals("S2", IndexService.loadTask(ws, task.id).currentStep().id);

        // S2：command 证据 + output 落盘
        ObjectNode s2 = result(task.id, "S2", "done", "完成 S2 并验证");
        ObjectNode cmd2 = ((ArrayNode) s2.get("evidence")).addObject();
        cmd2.put("id", "E1");
        cmd2.put("type", "command");
        cmd2.put("command", "sh scripts/check.sh tmp/x.txt");
        cmd2.put("exitCode", 0);
        cmd2.put("summary", "示例检查通过");
        cmd2.put("output", "PASS: tmp/x.txt\nexit=0");
        pass(s2, "S2-A1", "E1");
        pass(s2, "S2-A2", "E1");
        StepSubmitService.Outcome out2 = StepSubmitService.submit(ws, null, s2, clock);
        assertEquals(ExitCode.OK, out2.exitCode);
        Path saved = wsDir.resolve(".sat/evidence/T-0001/S2/E1.log");
        assertTrue(Files.isRegularFile(saved));
        assertTrue(Files.readString(saved, StandardCharsets.UTF_8).contains("PASS: tmp/x.txt"));
        Task afterS2 = IndexService.loadTask(ws, task.id);
        assertNotNull(afterS2.plan.steps.get(1).result.evidence.get(0).sha256);
        assertEquals(".sat/evidence/T-0001/S2/E1.log", afterS2.plan.steps.get(1).result.evidence.get(0).path);
        // 持久化文件不得包含绝对路径
        assertFalse(Files.readString(wsDir.resolve(".sat/tasks/T-0001.json"), StandardCharsets.UTF_8).contains(wsDir.toString()));

        // S3 完成
        ObjectNode s3 = result(task.id, "S3", "done", "完成验收");
        note(s3, "E1", "最终验收摘要");
        pass(s3, "AC-1", "E1");
        pass(s3, "AC-2", "E1");
        StepSubmitService.Outcome out3 = StepSubmitService.submit(ws, null, s3, clock);
        assertEquals(ExitCode.OK, out3.exitCode);
        Task done = IndexService.loadTask(ws, task.id);
        assertEquals("completed", done.status);
        CliResult completedNext = NavigationService.next(ws, null, clock);
        assertEquals(ExitCode.OK, completedNext.exitCode);
        assertEquals("completed", ((Map<?, ?>) completedNext.data).get("state"));
        assertEquals(ExitCode.OK, VerifyService.acceptanceCheck(ws, null, false, clock).exitCode);
        assertEquals(ExitCode.OK, VerifyService.verify(ws, null, false, clock).exitCode);
        assertTrue(ProjectChecker.check(ws, clock).report().ok());

        // 复制到含中文与空格的新路径后恢复、完成并通过
        Path copy = temp.resolve("复制 后的 路径");
        TestSupport.copyTree(wsDir, copy);
        Workspace copied = TestSupport.open(copy);
        CliResult resume = NavigationService.resume(copied, clock);
        assertEquals(ExitCode.OK, resume.exitCode);
        assertEquals("completed", ((Map<?, ?>) resume.data).get("state"));
        assertEquals(ExitCode.OK, VerifyService.verify(copied, null, false, clock).exitCode);

        // 删除证据 -> 不再误判完成
        Files.delete(copy.resolve(".sat/evidence/T-0001/S2/E1.log"));
        assertFalse(Files.exists(copy.resolve(".sat/evidence/T-0001/S2/E1.log")));
        CliResult acc = VerifyService.acceptanceCheck(copied, null, false, clock);
        assertEquals(ExitCode.CHECK_FAILED, acc.exitCode);
        assertTrue(acc.errors.stream().anyMatch(i -> i.code.equals("EVIDENCE_MISSING")), () -> acc.errors.toString());
        assertEquals("failed", ((AcceptanceService.TaskEvaluation) ((List<?>) ((Map<?, ?>) acc.data).get("tasks")).get(0)).overallStatus);
        CliResult nextInvalid = NavigationService.next(copied, null, clock);
        assertEquals(ExitCode.CHECK_FAILED, nextInvalid.exitCode);
        assertEquals("invalid", ((Map<?, ?>) nextInvalid.data).get("state"));
        CliResult verifyInvalid = VerifyService.verify(copied, null, false, clock);
        assertEquals(ExitCode.CHECK_FAILED, verifyInvalid.exitCode);
        assertTrue(verifyInvalid.errors.stream().anyMatch(i -> i.code.equals("TASK_FALSE_COMPLETION")));

        // 篡改证据内容 -> 哈希不匹配
        Path wsDir3 = TestSupport.copyDemo(Files.createDirectory(temp.resolve("copy3")));
        Workspace ws3 = TestSupport.open(wsDir3);
        Task t3 = TaskService.create(ws3, Level.L1, "篡改测试", "", List.of(), List.of(), List.of(), List.of(), List.of(), false, clock);
        PlanStep s1Step = t3.plan.steps.get(0);
        ObjectNode r1 = result(t3.id, "S1", "done", "完成");
        note(r1, "E1", "原始证据");
        for (AcceptanceCriterion c : s1Step.acceptance) {
            pass(r1, c.id, "E1");
        }
        assertEquals(ExitCode.OK, StepSubmitService.submit(ws3, null, r1, clock).exitCode);
        Path ev3 = wsDir3.resolve(".sat/evidence/T-0001/S1/E1.md");
        assertTrue(Files.isRegularFile(ev3));
        Files.writeString(ev3, "被篡改后的内容", StandardCharsets.UTF_8);
        CliResult accTampered = VerifyService.acceptanceCheck(ws3, null, false, clock);
        assertEquals(ExitCode.CHECK_FAILED, accTampered.exitCode);
        assertTrue(accTampered.errors.stream().anyMatch(i -> i.code.equals("EVIDENCE_HASH_MISMATCH")), () -> accTampered.errors.toString());
    }

    @Test
    void failedAndBlockedSubmissionsDoNotCompleteSteps() throws Exception {
        Path wsDir = demo();
        Workspace ws = TestSupport.open(wsDir);
        Clock clock = TestSupport.FIXED;
        Task task = TaskService.create(ws, Level.L1, "失败与阻塞测试", "", List.of(), List.of(), List.of(), List.of(), List.of(), false, clock);
        ObjectNode failed = result(task.id, "S1", "failed", "测试失败，需要修复");
        StepSubmitService.Outcome f = StepSubmitService.submit(ws, null, failed, clock);
        assertEquals(ExitCode.CHECK_FAILED, f.exitCode);
        Task afterFail = IndexService.loadTask(ws, task.id);
        assertEquals("in_progress", afterFail.status);
        assertEquals("pending", afterFail.currentStep().status);
        assertEquals(1, afterFail.currentStep().attempts);
        assertEquals("ready", ((Map<?, ?>) NavigationService.next(ws, null, clock).data).get("state"));

        ObjectNode blocked = result(task.id, "S1", "blocked", "缺少外部依赖，需要人工解除");
        StepSubmitService.Outcome b = StepSubmitService.submit(ws, null, blocked, clock);
        assertEquals(ExitCode.STATE, b.exitCode);
        Task afterBlock = IndexService.loadTask(ws, task.id);
        assertEquals("blocked", afterBlock.status);
        assertEquals("blocked", afterBlock.currentStep().status);
        CliResult nextBlocked = NavigationService.next(ws, null, clock);
        assertEquals(ExitCode.STATE, nextBlocked.exitCode);
        assertEquals("blocked", ((Map<?, ?>) nextBlocked.data).get("state"));

        // 解除阻塞：完整 done 提交可继续
        ObjectNode done = result(task.id, "S1", "done", "阻塞已解除并完成");
        note(done, "E1", "解除阻塞的证据");
        pass(done, "S1-A1", "E1");
        pass(done, "S1-A2", "E1");
        assertEquals(ExitCode.OK, StepSubmitService.submit(ws, null, done, clock).exitCode);
        assertEquals("S2", IndexService.loadTask(ws, task.id).currentStep().id);
    }

    @Test
    void evidenceExpiresOverTimeAfterCompletion() throws Exception {
        Path wsDir = demo();
        TestSupport.replace(wsDir.resolve(".sat/config.yaml"), "evidenceMaxAgeDays: 3650", "evidenceMaxAgeDays: 7");
        Workspace ws = TestSupport.open(wsDir);
        TestSupport.MutableClock clock = new TestSupport.MutableClock(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.ofHours(8));
        Task task = TaskService.create(ws, Level.L1, "过期测试", "", List.of(), List.of(), List.of(), List.of(), List.of(), false, clock);
        submitDoneWithNote(ws, task, "S1", clock);
        Task reloaded = IndexService.loadTask(ws, task.id);
        submitDoneWithNote(ws, reloaded, "S2", clock);
        assertEquals(ExitCode.OK, VerifyService.acceptanceCheck(ws, null, false, clock).exitCode);
        assertEquals(ExitCode.OK, VerifyService.verify(ws, null, false, clock).exitCode);

        // 8 天后证据超过 evidenceMaxAgeDays=7：即使任务曾完成，也必须失败
        clock.set(Instant.parse("2027-01-08T10:00:01Z"));
        CliResult acc = VerifyService.acceptanceCheck(ws, null, false, clock);
        assertEquals(ExitCode.CHECK_FAILED, acc.exitCode);
        assertTrue(acc.errors.stream().anyMatch(i -> i.code.equals("EVIDENCE_EXPIRED")), () -> acc.errors.toString());
        AcceptanceService.TaskEvaluation eval = (AcceptanceService.TaskEvaluation) ((List<?>) ((Map<?, ?>) acc.data).get("tasks")).get(0);
        assertEquals("failed", eval.overallStatus);
        assertEquals("completed", eval.reportedStatus);
        CliResult verify = VerifyService.verify(ws, null, false, clock);
        assertEquals(ExitCode.CHECK_FAILED, verify.exitCode);
        assertEquals("invalid", ((Map<?, ?>) NavigationService.next(ws, null, clock).data).get("state"));
    }

    @Test
    void l4HumanGateRequiresExplicitApproveAndHandlesReject() throws Exception {
        Path wsDir = demo();
        Workspace ws = TestSupport.open(wsDir);
        Clock clock = TestSupport.FIXED;
        Task task = TaskService.create(ws, Level.L4, "L4 人工验收测试", "", List.of("G1"), List.of(), List.of(), List.of(), List.of(), false, clock);
        assertEquals(7, task.plan.steps.size());
        assertEquals("human", task.plan.steps.get(6).acceptance.get(1).mode);
        assertEquals("AC-2", task.plan.steps.get(6).acceptance.get(1).id);

        for (int i = 0; i < 6; i++) {
            PlanStep step = task.plan.steps.get(i);
            ObjectNode r = result(task.id, step.id, "done", "完成 " + step.id);
            note(r, "E1", "步骤 " + step.id + " 的真实记录");
            for (AcceptanceCriterion c : step.acceptance) {
                pass(r, c.id, "E1");
            }
            StepSubmitService.Outcome out = StepSubmitService.submit(ws, null, r, clock);
            assertEquals(ExitCode.OK, out.exitCode, () -> step.id + " 提交失败：" + out.summary);
        }
        Task beforeFinal = IndexService.loadTask(ws, task.id);
        assertEquals("S7", beforeFinal.currentStep().id);

        // 最终步：auto 项通过，但 human 项未决 -> 退出码 3，任务不完成
        ObjectNode finalPending = result(task.id, "S7", "done", "自动项完成，等待人工");
        note(finalPending, "E1", "最终验收证据");
        pass(finalPending, "AC-1", "E1");
        ObjectNode humanAcc = ((ArrayNode) finalPending.get("acceptance")).addObject();
        humanAcc.put("acceptanceId", "AC-2");
        humanAcc.put("status", "pass"); // 即使调用方自报 pass，也不能替代人工决策
        humanAcc.putArray("evidenceIds");
        StepSubmitService.Outcome pending = StepSubmitService.submit(ws, null, finalPending, clock);
        assertEquals(ExitCode.STATE, pending.exitCode);
        assertEquals("awaiting_human", ((Map<?, ?>) pending.data).get("state"));
        Task awaiting = IndexService.loadTask(ws, task.id);
        assertEquals("awaiting_human", awaiting.status);
        assertEquals("awaiting_human", awaiting.currentStep().status);
        assertEquals(ExitCode.STATE, VerifyService.acceptanceCheck(ws, null, false, clock).exitCode);
        assertEquals(ExitCode.STATE, VerifyService.verify(ws, null, false, clock).exitCode);

        CliResult nextAwaiting = NavigationService.next(ws, null, clock);
        assertEquals(ExitCode.STATE, nextAwaiting.exitCode);
        assertEquals("awaiting_human", ((Map<?, ?>) nextAwaiting.data).get("state"));
        Map<?, ?> humanReview = (Map<?, ?>) ((Map<?, ?>) nextAwaiting.data).get("humanReview");
        assertEquals(1, ((List<?>) humanReview.get("pending")).size());
        CliResult ctx = NavigationService.context(ws, null, null, null, clock);
        assertEquals(ExitCode.OK, ctx.exitCode);
        assertTrue(String.valueOf(((Map<?, ?>) ctx.data).get("context")).contains("humanDecisions"));

        // 占位符 reviewer 被拒绝
        ObjectNode placeholder = result(task.id, "S7", "done", "人工复核");
        decision(placeholder, "AC-2", "approve", "{{人工负责人标识}}", "看起来不错");
        SatException ph = assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, placeholder, clock));
        assertEquals("PLACEHOLDER", ph.code());

        // 人工拒绝 -> 步骤退回 pending，任务回到 in_progress
        ObjectNode reject = result(task.id, "S7", "done", "人工复核拒绝");
        decision(reject, "AC-2", "reject", "验收人甲", "护栏说明不充分，需要补充");
        StepSubmitService.Outcome rejected = StepSubmitService.submit(ws, null, reject, clock);
        assertEquals(ExitCode.CHECK_FAILED, rejected.exitCode);
        assertEquals("human_rejected", ((Map<?, ?>) rejected.data).get("state"));
        Task afterReject = IndexService.loadTask(ws, task.id);
        assertEquals("in_progress", afterReject.status);
        assertEquals("S7", afterReject.currentStep().id);
        assertEquals("pending", afterReject.currentStep().status);
        assertEquals(1, afterReject.currentStep().attempts);
        assertEquals("ready", ((Map<?, ?>) NavigationService.next(ws, null, clock).data).get("state"));
        assertEquals(ExitCode.CHECK_FAILED, VerifyService.acceptanceCheck(ws, null, false, clock).exitCode);

        // 返工后再次提交，自动项通过并重新等待人工
        ObjectNode rework = result(task.id, "S7", "done", "返工完成");
        note(rework, "E1", "返工后的最终验收证据");
        pass(rework, "AC-1", "E1");
        ObjectNode human2 = ((ArrayNode) rework.get("acceptance")).addObject();
        human2.put("acceptanceId", "AC-2");
        human2.putArray("evidenceIds");
        StepSubmitService.Outcome pending2 = StepSubmitService.submit(ws, null, rework, clock);
        assertEquals(ExitCode.STATE, pending2.exitCode);

        // 非法 reviewer 空值被拒绝
        ObjectNode emptyReviewer = result(task.id, "S7", "done", "人工复核");
        decision(emptyReviewer, "AC-2", "approve", "", "已核对");
        assertThrows(SatException.class, () -> StepSubmitService.submit(ws, null, emptyReviewer, clock));

        // 人工批准 -> 完成；验收与 verify 通过
        ObjectNode approve = result(task.id, "S7", "done", "人工验收通过");
        decision(approve, "AC-2", "approve", "验收人甲", "已核对证据与护栏，满足要求");
        StepSubmitService.Outcome approved = StepSubmitService.submit(ws, null, approve, clock);
        assertEquals(ExitCode.OK, approved.exitCode, () -> approved.summary + " " + approved.data);
        Task done = IndexService.loadTask(ws, task.id);
        assertEquals("completed", done.status);
        AcceptanceService.TaskEvaluation eval = AcceptanceService.evaluate(ws, done, clock);
        assertTrue(eval.allPassed);
        AcceptanceService.CriterionEvaluation humanEval = eval.acceptance.stream()
                .filter(c -> c.acceptanceId.equals("AC-2")).findFirst().orElseThrow();
        assertEquals("human", humanEval.mode);
        assertEquals("pass", humanEval.status);
        assertEquals("验收人甲", humanEval.humanDecision.reviewer);
        assertEquals(ExitCode.OK, VerifyService.acceptanceCheck(ws, null, false, clock).exitCode);
        assertEquals(ExitCode.OK, VerifyService.verify(ws, null, false, clock).exitCode);
        assertEquals("completed", ((Map<?, ?>) NavigationService.next(ws, null, clock).data).get("state"));
    }

    @Test
    void plansHaveDistinctLevelsAndHumanGateFromL4() throws Exception {
        Workspace ws = TestSupport.open(demo());
        var config = ws.config();
        for (Level level : Level.values()) {
            int expected = switch (level) {
                case L1 -> 2;
                case L2 -> 3;
                case L3 -> 5;
                case L4 -> 7;
                case L5 -> 9;
            };
            var plan = PlanFactory.create(config, level, "分级测试", List.of(), List.of());
            assertEquals(expected, plan.steps.size(), level.name());
            assertEquals(level.name(), plan.level);
            for (int i = 0; i < plan.steps.size(); i++) {
                PlanStep step = plan.steps.get(i);
                assertEquals("S" + (i + 1), step.id);
                assertFalse(step.acceptance.isEmpty());
                assertFalse(step.actions.isEmpty());
                assertFalse(step.evidenceRequired.isEmpty());
            }
            PlanStep last = plan.steps.get(plan.steps.size() - 1);
            boolean expectHuman = level.rank() >= 4;
            assertEquals(expectHuman, last.acceptance.stream().anyMatch(c -> c.mode.equals("human")), level.name());
            assertEquals(expectHuman, last.humanApproval, level.name());
        }
        var l3 = PlanFactory.create(config, Level.L3, "L3", List.of("追加自动验收"), List.of("追加人工验收"));
        assertTrue(l3.steps.get(4).acceptance.stream().anyMatch(c -> c.mode.equals("human") && c.text.contains("追加人工验收")));
        assertTrue(l3.steps.get(4).acceptance.stream().anyMatch(c -> c.mode.equals("auto") && c.text.contains("追加自动验收")));
    }

    @Test
    void taskCreationValidatesGoalsActiveConflictAndRefs() throws Exception {
        Path wsDir = demo();
        Workspace ws = TestSupport.open(wsDir);
        Clock clock = TestSupport.FIXED;
        SatException noGoal = assertThrows(SatException.class,
                () -> TaskService.create(ws, Level.L3, "缺目标", "", List.of(), List.of(), List.of(), List.of(), List.of(), false, clock));
        assertEquals("GOAL_REQUIRED", noGoal.code());
        assertEquals(ExitCode.CHECK_FAILED, noGoal.exitCode());

        SatException unknownGoal = assertThrows(SatException.class,
                () -> TaskService.create(ws, Level.L2, "未知目标", "", List.of("G99"), List.of(), List.of(), List.of(), List.of(), false, clock));
        assertEquals("REF_UNKNOWN", unknownGoal.code());

        Task first = TaskService.create(ws, Level.L2, "活动任务", "", List.of("G1"), List.of(), List.of(), List.of(), List.of(), false, clock);
        assertEquals("T-0001", first.id);
        SatException conflict = assertThrows(SatException.class,
                () -> TaskService.create(ws, Level.L1, "冲突任务", "", List.of(), List.of(), List.of(), List.of(), List.of(), false, clock));
        assertEquals(ExitCode.STATE, conflict.exitCode());
        assertEquals("ACTIVE_TASK_EXISTS", conflict.code());
        Task second = TaskService.create(ws, Level.L1, "后台任务", "", List.of(), List.of(), List.of(), List.of(), List.of(), true, clock);
        assertEquals("T-0002", second.id);
        assertEquals("T-0001", IndexService.ensureIndex(ws, clock).index().activeTaskId);
        // L1 不要求 goal，也没有人工验收
        assertFalse(second.plan.steps.get(1).acceptance.stream().anyMatch(c -> c.mode.equals("human")));
        // 切换活动任务
        assertEquals("T-0002", TaskService.activate(ws, "T-0002", clock));
        assertEquals("T-0002", IndexService.ensureIndex(ws, clock).index().activeTaskId);
        assertEquals("S1", IndexService.loadTask(ws, "T-0002").currentStep().id);
    }

    @Test
    void contextRespectsTightBudgetAndNeverLeaksFutureSteps() throws Exception {
        Workspace ws = TestSupport.open(demo());
        Task task = TaskService.create(ws, Level.L3, "上下文预算测试", "长描述".repeat(100), List.of("G1"), List.of(), List.of(), List.of(), List.of(), false, TestSupport.FIXED);
        assertEquals(5, task.plan.steps.size());
        CliResult ctx = NavigationService.context(ws, null, "S1", 1200, TestSupport.FIXED);
        assertEquals(ExitCode.OK, ctx.exitCode);
        Map<?, ?> data = (Map<?, ?>) ctx.data;
        String text = String.valueOf(data.get("context"));
        assertTrue(text.length() <= 1200, "chars=" + text.length());
        assertEquals(text.length(), ((Number) data.get("charCount")).intValue());
        assertTrue(String.valueOf(data.get("truncated")).equals("true") || (Boolean) data.get("truncated"));
        assertTrue(text.contains("S1") || ((Boolean) data.get("truncated") && text.length() == 1200));
        assertFalse(text.contains("S5-A1"));
        // 未指定当前步骤或步骤不一致 -> 报错，不加载未来步骤
        SatException mismatch = assertThrows(SatException.class,
                () -> NavigationService.context(ws, null, "S4", null, TestSupport.FIXED));
        assertEquals("STEP_MISMATCH", mismatch.code());
    }
}
