package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.check.PrinciplesChecker;
import com.seekey.seekeyagenttoolkit.check.ReferenceChecker;
import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Principle;
import com.seekey.seekeyagenttoolkit.service.DocsService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

@Command(name = "principles", mixinStandardHelpOptions = true, description = "设计原则（docs/PRINCIPLES.md）维护与检查。",
        subcommands = {PrinciplesCommand.Check.class})
public final class PrinciplesCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "check", mixinStandardHelpOptions = true,
            description = "校验 P 编号、取舍依据、代价、边界、状态、占位符与真实引用。")
    public static final class Check implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            String rel = ws.stored(ws.principlesFile());
            CheckReport report = new CheckReport();
            String content = DocsService.readIfExists(ws.principlesFile(), report, rel, "PRINCIPLES_MISSING",
                    "运行 sat init 并填写 docs/PRINCIPLES.md");
            int count = 0;
            if (content != null) {
                PrinciplesChecker.Result r = PrinciplesChecker.parse(content, rel, ws.config());
                report.merge(r.report());
                count = r.principles().size();
                Set<String> pIds = new LinkedHashSet<>();
                for (Principle p : r.principles()) {
                    pIds.add(p.id());
                }
                ReferenceChecker.scan(report, rel, content, pIds,
                        DocsService.goalIdsLenient(ws, CliSupport.clock()),
                        DocsService.researchIdsLenient(ws), DocsService.adrIdsLenient(ws));
            }
            boolean ok = report.ok();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("principles", count);
            data.put("counts", Map.of("principles", count, "errors", report.errors().size(), "warnings", report.warnings().size()));
            String summary = ok ? "原则检查通过：共 " + count + " 条 P 编号原则。"
                    : "原则检查未通过：" + report.errors().size() + " 个错误。";
            CliResult result = CliResult.of("principles check", ok ? ExitCode.OK : ExitCode.CHECK_FAILED, ok, summary)
                    .errors(report.errors()).warnings(report.warnings()).data(data);
            return CliSupport.emit(root, result);
        }
    }
}
