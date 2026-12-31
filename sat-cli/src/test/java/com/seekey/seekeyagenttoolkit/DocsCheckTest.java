package com.seekey.seekeyagenttoolkit;

import com.seekey.seekeyagenttoolkit.core.CheckIssue;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Level;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Task;
import com.seekey.seekeyagenttoolkit.service.IndexService;
import com.seekey.seekeyagenttoolkit.service.ProjectChecker;
import com.seekey.seekeyagenttoolkit.service.ResearchService;
import com.seekey.seekeyagenttoolkit.service.TaskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocsCheckTest {
    @TempDir
    Path temp;

    private Path demo() throws Exception {
        return TestSupport.copyDemo(temp);
    }

    private static boolean hasCode(List<CheckIssue> issues, String code) {
        return issues.stream().anyMatch(i -> i.code.equals(code));
    }

    @Test
    void demoWorkspacePassesProjectCheckWithOnlyHonestWarnings() throws Exception {
        Workspace ws = TestSupport.open(demo());
        ProjectChecker.Result result = ProjectChecker.check(ws, TestSupport.FIXED);
        assertTrue(result.report().ok(), () -> "错误：" + result.report().errors());
        assertTrue(hasCode(result.report().warnings(), "BASELINE_PENDING"));
        assertFalse(hasCode(result.report().errors(), "PLACEHOLDER"));
        assertEquals(2, result.docs().principles.size());
        assertEquals(2, result.docs().goals.size());
        assertEquals(1, result.docs().researches.size());
        assertEquals(1, result.docs().decisions.size());
    }

    @Test
    void principlesRejectMissingRationalePlaceholderBadStatusAndUnknownRef() throws Exception {
        Path wsDir = demo();
        String bad = """
                # 设计原则

                ## P1 只有口号

                - 原则: 先做再说
                - 状态: active

                ## P7 {{未替换标题}}

                - 原则: 必须可验证
                - 取舍依据: 防止误判
                - 代价: 需要保存证据
                - 适用边界: 所有交付任务
                - 状态: 进行中
                - 关联目标: G9
                """;
        Files.writeString(wsDir.resolve("docs/PRINCIPLES.md"), bad, StandardCharsets.UTF_8);
        ProjectChecker.Result result = ProjectChecker.check(TestSupport.open(wsDir), TestSupport.FIXED);
        assertFalse(result.report().ok());
        assertTrue(hasCode(result.report().errors(), "FIELD_MISSING"));
        assertTrue(hasCode(result.report().errors(), "PLACEHOLDER"));
        assertTrue(hasCode(result.report().errors(), "PRINCIPLE_STATUS"));
        assertTrue(hasCode(result.report().errors(), "REF_UNKNOWN"));
        // 研究 R-0001 引用的 P2 不再存在，也应触发悬空引用
        assertTrue(result.report().errors().stream().anyMatch(i -> i.code.equals("REF_UNKNOWN") && i.message.contains("P2")));
    }

    @Test
    void goalsRejectMissingGuardrailExpiredBaselineAndFabricatedPendingDate() throws Exception {
        Path wsDir = demo();
        TestSupport.replace(wsDir.resolve(".sat/config.yaml"), "baselineMaxAgeDays: 3650", "baselineMaxAgeDays: 30");
        String bad = """
                # 项目目标

                ## G1 缺护栏且基线过期

                - 指标: 示例通过率
                - 基线: 0 个通过用例
                - 基线实测日期: 2020-01-01
                - 目标值: 100% 示例通过
                - 目标日期: 2028-12-31
                - 度量方式: 运行示例脚本
                - 状态: active

                ## G2 待测却编造日期

                - 指标: 误报次数
                - 基线: 待测
                - 基线实测日期: 2026-12-31
                - 目标值: 0 次误报
                - 目标日期: 2028-12-31
                - 护栏: 不删除失败样例
                - 度量方式: 运行反例脚本统计
                - 状态: active
                """;
        Files.writeString(wsDir.resolve("docs/GOALS.md"), bad, StandardCharsets.UTF_8);
        ProjectChecker.Result result = ProjectChecker.check(TestSupport.open(wsDir), TestSupport.FIXED);
        assertFalse(result.report().ok());
        assertTrue(hasCode(result.report().errors(), "GOAL_GUARDRAIL_MISSING"));
        assertTrue(hasCode(result.report().errors(), "BASELINE_EXPIRED"));
        assertTrue(hasCode(result.report().errors(), "BASELINE_DATE_INVALID"));
        // 其他错误不应阻断 G2 的待测提示
        assertTrue(hasCode(result.report().warnings(), "BASELINE_PENDING"));
    }

    @Test
    void goalsRejectUnquantifiedTargetBadDatesAndOverdueActiveGoal() throws Exception {
        String bad = """
                # 项目目标

                ## G1 不可量化

                - 指标: 体验
                - 基线: 很快
                - 基线实测日期: 2026-12-31
                - 目标值: 明显更快
                - 目标日期: 2024-01-01
                - 护栏: 不变慢
                - 度量方式: 感觉
                - 状态: active
                """;
        Path wsDir = demo();
        Files.writeString(wsDir.resolve("docs/GOALS.md"), bad, StandardCharsets.UTF_8);
        ProjectChecker.Result result = ProjectChecker.check(TestSupport.open(wsDir), TestSupport.FIXED);
        assertTrue(hasCode(result.report().errors(), "BASELINE_NOT_QUANTIFIED"));
        assertTrue(hasCode(result.report().errors(), "TARGET_NOT_QUANTIFIABLE"));
        assertTrue(hasCode(result.report().errors(), "GOAL_OVERDUE"));
        // 研究/原则引用了 G2，应报悬空引用
        assertTrue(result.report().errors().stream().anyMatch(i -> i.code.equals("REF_UNKNOWN") && i.message.contains("G2")));
    }

    @Test
    void researchAuditDetectsBadConclusionUnknownRefsMissingEvidenceAndMissingSection() throws Exception {
        Path wsDir = demo();
        Path research = wsDir.resolve("docs/research/R-0001-最小失败样例先于实现.md");
        String content = Files.readString(research, StandardCharsets.UTF_8);
        content = content.replace("- 结论: adopt", "- 结论: maybe")
                .replace("- P1\n- P2", "- P99")
                .replace("## 可证伪预测", "## 其他预测")
                .replace("- path: .sat/evidence/research/R-0001/experiment.log", "- path: .sat/evidence/research/R-0001/missing.log");
        Files.writeString(research, content, StandardCharsets.UTF_8);
        Files.deleteIfExists(wsDir.resolve(".sat/evidence/research/R-0001/experiment.log"));
        Workspace ws = TestSupport.open(wsDir);
        CliResult audit = ResearchService.audit(ws, TestSupport.FIXED);
        assertEquals(ExitCode.CHECK_FAILED, audit.exitCode);
        assertTrue(hasCode(audit.errors, "RESEARCH_CONCLUSION"));
        assertTrue(hasCode(audit.errors, "REF_UNKNOWN"));
        assertTrue(hasCode(audit.errors, "RESEARCH_SECTION_MISSING"));
        assertTrue(hasCode(audit.errors, "EVIDENCE_MISSING"));
        ProjectChecker.Result project = ProjectChecker.check(ws, TestSupport.FIXED);
        assertTrue(hasCode(project.report().errors(), "RESEARCH_CONCLUSION"));
    }

    @Test
    void researchAuditDetectsExpiredAndTamperedEvidence() throws Exception {
        Path wsDir = demo();
        TestSupport.replace(wsDir.resolve(".sat/config.yaml"), "evidenceMaxAgeDays: 3650", "evidenceMaxAgeDays: 7");
        Path research = wsDir.resolve("docs/research/R-0001-最小失败样例先于实现.md");
        String content = Files.readString(research, StandardCharsets.UTF_8)
                .replace("- observedAt: 2026-12-31", "- observedAt: 2026-12-01")
                .replace("- expiresAt: 2036-12-31", "- expiresAt: 2026-12-15");
        Files.writeString(research, content, StandardCharsets.UTF_8);
        Workspace ws = TestSupport.open(wsDir);
        CliResult audit = ResearchService.audit(ws, TestSupport.FIXED);
        assertEquals(ExitCode.CHECK_FAILED, audit.exitCode);
        assertTrue(hasCode(audit.errors, "EVIDENCE_EXPIRED"), () -> audit.errors.toString());

        // 恢复日期但篡改文件内容：填写 sha256 后应报哈希不匹配
        Path wsDir2 = TestSupport.copyDemo(Files.createDirectory(temp.resolve("second")));
        Path research2 = wsDir2.resolve("docs/research/R-0001-最小失败样例先于实现.md");
        Path ev = wsDir2.resolve(".sat/evidence/research/R-0001/experiment.log");
        String sha = com.seekey.seekeyagenttoolkit.check.ResearchChecker.sha256(ev);
        String c2 = Files.readString(research2, StandardCharsets.UTF_8)
                .replace("- expiresAt: 2036-12-31", "- expiresAt: 2036-12-31\n  - sha256: " + sha);
        Files.writeString(research2, c2, StandardCharsets.UTF_8);
        assertTrue(ResearchService.audit(TestSupport.open(wsDir2), TestSupport.FIXED).ok);
        Files.writeString(ev, "tampered\n", StandardCharsets.UTF_8);
        CliResult tampered = ResearchService.audit(TestSupport.open(wsDir2), TestSupport.FIXED);
        assertTrue(hasCode(tampered.errors, "EVIDENCE_HASH_MISMATCH"), () -> tampered.errors.toString());
    }

    @Test
    void architectureAndDecisionRecordRules() throws Exception {
        Path wsDir = demo();
        Files.writeString(wsDir.resolve("docs/ARCHITECTURE.md"), "# 架构\n\n## 概览\n\n{{未填写内容}}\n", StandardCharsets.UTF_8);
        String badAdr = """
                # ADR-0001 错误决策

                - 状态: 进行中
                - 日期: 2026-12-31
                - 关联原则: P99
                - 关联目标: G1

                ## 背景

                背景说明。

                ## 决策

                决策说明。
                """;
        Files.writeString(wsDir.resolve("docs/decisions/ADR-0001-先写失败样例再实现.md"), badAdr, StandardCharsets.UTF_8);
        ProjectChecker.Result result = ProjectChecker.check(TestSupport.open(wsDir), TestSupport.FIXED);
        assertFalse(result.report().ok());
        assertTrue(hasCode(result.report().errors(), "ARCH_SECTION_MISSING"));
        assertTrue(hasCode(result.report().errors(), "PLACEHOLDER"));
        assertTrue(hasCode(result.report().errors(), "ADR_STATUS"));
        assertTrue(hasCode(result.report().errors(), "ADR_SECTION_MISSING"));
        assertTrue(result.report().errors().stream().anyMatch(i -> i.code.equals("REF_UNKNOWN") && i.message.contains("P99")));
    }

    @Test
    void javaPackageRuleChecksDeclaredPackageAndPath() throws Exception {
        Path wsDir = demo();
        Path src = wsDir.resolve("src/main/java");
        Path bad = src.resolve("com/example/demo/BadPkg.java");
        Files.writeString(bad, "package com.other.demo;\nclass BadPkg {}\n", StandardCharsets.UTF_8);
        Path misplaced = src.resolve("com/example/demo/sub/Misplaced.java");
        Files.createDirectories(misplaced.getParent());
        Files.writeString(misplaced, "package com.example.demo;\nclass Misplaced {}\n", StandardCharsets.UTF_8);
        Path noPkg = src.resolve("com/example/demo/NoPkg.java");
        Files.writeString(noPkg, "class NoPkg {}\n", StandardCharsets.UTF_8);
        ProjectChecker.Result result = ProjectChecker.check(TestSupport.open(wsDir), TestSupport.FIXED);
        assertTrue(hasCode(result.report().errors(), "JAVA_PACKAGE_MISMATCH"));
        assertTrue(hasCode(result.report().errors(), "JAVA_PACKAGE_PATH_MISMATCH"));
        assertTrue(hasCode(result.report().errors(), "JAVA_PACKAGE_MISSING"));
        // 原 DemoApp 仍有效：删除错误文件后不应再有 Java 包错误
        Files.deleteIfExists(bad);
        Files.deleteIfExists(misplaced);
        Files.deleteIfExists(noPkg);
        ProjectChecker.Result fixed = ProjectChecker.check(TestSupport.open(wsDir), TestSupport.FIXED);
        assertFalse(hasCode(fixed.report().errors(), "JAVA_PACKAGE_MISMATCH"));
    }

    @Test
    void indexIsValidatedAndRepairableFromDisk() throws Exception {
        Path wsDir = demo();
        Workspace ws = TestSupport.open(wsDir);
        Task task = TaskService.create(ws, Level.L2, "索引修复测试", "", List.of("G1"), List.of(), List.of(), List.of(), List.of(), false, TestSupport.FIXED);
        assertTrue(IndexService.validateIndex(ws, IndexService.loadTasks(ws)).ok());

        // 删除索引 -> 缺失错误；resume 的 ensureIndex 可无损重建
        Files.delete(wsDir.resolve(".sat/index.json"));
        ProjectChecker.Result missing = ProjectChecker.check(ws, TestSupport.FIXED);
        assertTrue(hasCode(missing.report().errors(), "INDEX_MISSING"));
        IndexService.EnsureResult repaired = IndexService.ensureIndex(ws, TestSupport.FIXED);
        assertTrue(repaired.repaired());
        // 新任务应包含修复后的索引
        assertTrue(repaired.index().tasks.stream().anyMatch(s -> s.id.equals(task.id)));
        ProjectChecker.Result after = ProjectChecker.check(ws, TestSupport.FIXED);
        assertFalse(hasCode(after.report().errors(), "INDEX_MISSING"));
        assertFalse(hasCode(after.report().errors(), "INDEX_OUTDATED"));

        // 手改 activeTaskId 指向不存在任务 -> INDEX_ACTIVE_INVALID
        Files.writeString(wsDir.resolve(".sat/index.json"),
                Files.readString(wsDir.resolve(".sat/index.json"), StandardCharsets.UTF_8).replace(task.id, "T-9999"),
                StandardCharsets.UTF_8);
        ProjectChecker.Result badActive = ProjectChecker.check(ws, TestSupport.FIXED);
        assertTrue(hasCode(badActive.report().errors(), "INDEX_ACTIVE_INVALID") || hasCode(badActive.report().errors(), "INDEX_OUTDATED"));
    }
}
