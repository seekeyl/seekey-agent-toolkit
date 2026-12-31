package com.seekey.seekeyagenttoolkit;

import com.fasterxml.jackson.databind.JsonNode;
import com.seekey.seekeyagenttoolkit.core.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 通过真实 CommandLine 解析验证中文/JSON 输出、退出码 0-4 语义与全局选项继承。 */
class CliContractTest {
    @TempDir
    Path temp;

    private record Run(int exit, String out, String err) {
    }

    private static Run run(Path workspace, boolean json, String... args) {
        List<String> full = new ArrayList<>();
        if (workspace != null) {
            full.add("-C");
            full.add(workspace.toString());
        }
        if (json) {
            full.add("--json");
        }
        for (String a : args) {
            full.add(a);
        }
        return runRaw(full.toArray(new String[0]));
    }

    private static Run runRaw(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream oldOut = System.out;
        PrintStream oldErr = System.err;
        try {
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
            int code = SatCli.create().execute(args);
            return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
        } finally {
            System.setOut(oldOut);
            System.setErr(oldErr);
        }
    }

    private static JsonNode parse(Run run) throws Exception {
        return Json.json().readTree(run.out());
    }

    @Test
    void initTwiceIsIdempotentAndJsonIsPure() throws Exception {
        Path ws = temp.resolve("cli 中文 路径").resolve("工作 区");
        Run first = run(ws, true, "init", "--name", "CLI 示例");
        assertEquals(0, first.exit(), first.out() + first.err());
        JsonNode j1 = parse(first);
        assertTrue(j1.get("ok").asBoolean());
        assertEquals(0, j1.get("exitCode").asInt());
        assertEquals("init", j1.get("command").asText());
        assertFalse(j1.get("data").get("configExisted").asBoolean());
        Path principles = ws.resolve("docs/PRINCIPLES.md");
        Files.writeString(principles, "# 自定义\n\n保留内容。\n", StandardCharsets.UTF_8);

        Run second = run(ws, true, "init");
        assertEquals(0, second.exit());
        JsonNode j2 = parse(second);
        assertTrue(j2.get("summary").asText().contains("幂等"));
        assertTrue(j2.get("data").get("configExisted").asBoolean());
        assertEquals("# 自定义\n\n保留内容。\n", Files.readString(principles, StandardCharsets.UTF_8));
    }

    @Test
    void exitCodes0To4AndChineseTextOutput() throws Exception {
        Path ws = TestSupport.copyDemo(temp);
        // 0：检查通过
        Run check = run(ws, true, "project", "check");
        assertEquals(0, check.exit(), check.out() + check.err());
        assertTrue(parse(check).get("ok").asBoolean());
        Run verifyNoTasks = run(ws, true, "verify");
        assertEquals(0, verifyNoTasks.exit());
        assertTrue(parse(verifyNoTasks).get("data").get("checks").get("counts").get("errors").asInt() == 0);
        Run audit = run(ws, true, "research", "audit");
        assertEquals(0, audit.exit(), audit.out());

        // 全局选项放在子命令后也可用（INHERIT）
        Run inherited = runRaw("project", "check", "--json", "-C", ws.toString());
        assertEquals(0, inherited.exit(), inherited.out() + inherited.err());
        assertEquals("project check", parse(inherited).get("command").asText());

        // 中文文本输出
        Run text = run(ws, false, "project", "check");
        assertEquals(0, text.exit());
        assertTrue(text.out().contains("项目检查通过"), text.out());

        // 2：参数错误 / 配置错误
        Run usage = run(ws, true, "project", "no-such-command");
        assertEquals(2, usage.exit());
        JsonNode uj = parse(usage);
        assertFalse(uj.get("ok").asBoolean());
        assertEquals("USAGE", uj.get("errors").get(0).get("code").asText());

        Path wsBadConfig = TestSupport.copyDemo(Files.createDirectory(temp.resolve("badcfg")));
        Files.writeString(wsBadConfig.resolve(".sat/config.yaml"), "version: 1\nproject:\n  root: \"../escape\"\n", StandardCharsets.UTF_8);
        Run badConfig = run(wsBadConfig, true, "project", "check");
        assertEquals(2, badConfig.exit(), badConfig.out() + badConfig.err());
        JsonNode cj = parse(badConfig);
        assertFalse(cj.get("ok").asBoolean());
        assertEquals("PATH_UNSAFE", cj.get("errors").get(0).get("code").asText());

        // 3：未初始化 / 无活动任务
        Path empty = Files.createDirectory(temp.resolve("empty-ws"));
        Run noWs = run(empty, true, "project", "check");
        assertEquals(3, noWs.exit(), noWs.out() + noWs.err());
        assertEquals("NO_WORKSPACE", parse(noWs).get("errors").get(0).get("code").asText());
        Run noTask = run(ws, true, "acceptance", "check");
        assertEquals(3, noTask.exit(), noTask.out());
        assertEquals("NO_ACTIVE_TASK", parse(noTask).get("errors").get(0).get("code").asText());

        // 配置错误退出码 2（未知字段）
        Path wsUnknown = TestSupport.copyDemo(Files.createDirectory(temp.resolve("unknowncfg")));
        Files.writeString(wsUnknown.resolve(".sat/config.yaml"), "version: 1\nwhatIsThis: true\n", StandardCharsets.UTF_8);
        Run unknownCfg = run(wsUnknown, true, "project", "check");
        assertEquals(2, unknownCfg.exit(), unknownCfg.out());
        assertEquals("CONFIG_INVALID", parse(unknownCfg).get("errors").get(0).get("code").asText());
    }

    @Test
    void workflowExitCodesThroughCli() throws Exception {
        Path ws = TestSupport.copyDemo(temp);
        Run create = run(ws, true, "task", "create", "--title", "CLI 流程", "--level", "L2", "--goal", "G1");
        assertEquals(0, create.exit(), create.out() + create.err());
        JsonNode cj = parse(create);
        assertEquals("T-0001", cj.get("data").get("id").asText());
        assertEquals(3, cj.get("data").get("plan").get("steps").size());

        Run next = run(ws, true, "next");
        assertEquals(0, next.exit(), next.out());
        JsonNode nj = parse(next);
        assertEquals("ready", nj.get("data").get("state").asText());
        assertEquals("S1", nj.get("data").get("step").get("id").asText());
        assertTrue(nj.get("data").get("submit").get("command").asText().contains("step submit"));

        Run context = run(ws, true, "context", "--max-chars", "1800");
        assertEquals(0, context.exit(), context.out());
        JsonNode ctx = parse(context);
        assertTrue(ctx.get("data").get("charCount").asInt() <= 1800);
        assertTrue(ctx.get("data").get("context").asText().contains("S1-A1"));

        Run badStep = run(ws, true, "context", "--step", "S3");
        assertEquals(1, badStep.exit(), badStep.out());
        assertEquals("STEP_MISMATCH", parse(badStep).get("errors").get(0).get("code").asText());

        // 任务未完成时 acceptance/verify 退出码 1
        Run acc = run(ws, true, "acceptance", "check");
        assertEquals(1, acc.exit(), acc.out());
        JsonNode aj = parse(acc);
        assertEquals("not_met", aj.get("data").get("tasks").get(0).get("overallStatus").asText());
        Run verify = run(ws, true, "verify");
        assertEquals(1, verify.exit(), verify.out());

        // 无该步骤/任务 -> 3
        Run missingTask = run(ws, true, "next", "--task", "T-9999");
        assertEquals(3, missingTask.exit());
        assertEquals("TASK_NOT_FOUND", parse(missingTask).get("errors").get(0).get("code").asText());

        // 活动任务冲突 -> 3
        Run conflict = run(ws, true, "task", "create", "--title", "另一个", "--level", "L1");
        assertEquals(3, conflict.exit(), conflict.out());
        assertEquals("ACTIVE_TASK_EXISTS", parse(conflict).get("errors").get(0).get("code").asText());

        // 缺必需参数 -> 2 且 JSON 可解析
        Run missingArg = run(ws, true, "task", "create", "--level", "L1");
        assertEquals(2, missingArg.exit());
        assertEquals("USAGE", parse(missingArg).get("errors").get(0).get("code").asText());
    }

    @Test
    void versionAndHelpExitZero() throws Exception {
        Run ver = runRaw("--version");
        assertEquals(0, ver.exit());
        assertTrue(ver.out().contains("1.0.0"));
        Run help = runRaw("--help");
        assertEquals(0, help.exit());
        assertTrue(help.out().contains("step"));
        assertTrue(help.out().contains("verify"));
    }
}
