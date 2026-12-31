package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.check.GoalsChecker;
import com.seekey.seekeyagenttoolkit.check.ReferenceChecker;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Goal;
import com.seekey.seekeyagenttoolkit.service.DocsService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

@Command(name = "goals", mixinStandardHelpOptions = true, description = "可量化目标（docs/GOALS.md）维护与检查。",
        subcommands = {GoalsCommand.Check.class})
public final class GoalsCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "check", mixinStandardHelpOptions = true,
            description = "校验指标、基线（或明确“待测”）、日期、目标值、护栏、度量方式与真实引用。")
    public static final class Check implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            String rel = ws.stored(ws.goalsFile());
            CheckReport report = new CheckReport();
            String content = DocsService.readIfExists(ws.goalsFile(), report, rel, "GOALS_MISSING",
                    "运行 sat init 并填写 docs/GOALS.md");
            int count = 0;
            int pending = 0;
            if (content != null) {
                GoalsChecker.Result r = GoalsChecker.parse(content, rel, ws.config(), CliSupport.clock());
                report.merge(r.report());
                count = r.goals().size();
                for (Goal g : r.goals()) {
                    if (g.baselineUnknown()) {
                        pending++;
                    }
                }
                Set<String> gIds = new LinkedHashSet<>();
                for (Goal g : r.goals()) {
                    gIds.add(g.id());
                }
                ReferenceChecker.scan(report, rel, content,
                        DocsService.principleIdsLenient(ws), gIds,
                        DocsService.researchIdsLenient(ws), DocsService.adrIdsLenient(ws));
            }
            boolean ok = report.ok();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("goals", count);
            data.put("baselinePending", pending);
            data.put("counts", Map.of("goals", count, "baselinePending", pending,
                    "errors", report.errors().size(), "warnings", report.warnings().size()));
            String summary = ok
                    ? "目标检查通过：共 " + count + " 个 G 编号目标" + (pending > 0 ? "（其中 " + pending + " 个基线待测，不得宣称已验证）。" : "。")
                    : "目标检查未通过：" + report.errors().size() + " 个错误。";
            CliResult result = CliResult.of("goals check", ok ? ExitCode.OK : ExitCode.CHECK_FAILED, ok, summary)
                    .errors(report.errors()).warnings(report.warnings()).data(data);
            return CliSupport.emit(root, result);
        }
    }
}
