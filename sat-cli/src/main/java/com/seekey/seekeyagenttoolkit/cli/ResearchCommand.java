package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.ResearchService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.List;
import java.util.concurrent.Callable;

@Command(name = "research", mixinStandardHelpOptions = true,
        description = "实证研究文档（docs/research/R-*.md）创建与审计。",
        subcommands = {ResearchCommand.New.class, ResearchCommand.Audit.class})
public final class ResearchCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "new", mixinStandardHelpOptions = true,
            description = "按模板新建 R 编号研究文档（草稿含占位符，填写后需通过 research audit）。")
    public static final class New implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Option(names = "--title", required = true, paramLabel = "TITLE", description = "研究标题。")
        String title;

        @Option(names = "--principle", paramLabel = "P_ID", description = "关联原则编号，可重复或逗号分隔。")
        List<String> principles;

        @Option(names = "--goal", paramLabel = "G_ID", description = "关联目标编号，可重复或逗号分隔。")
        List<String> goals;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            CliResult result = ResearchService.newResearch(ws, title, principles, goals, CliSupport.clock());
            return CliSupport.emit(root, result);
        }
    }

    @Command(name = "audit", mixinStandardHelpOptions = true,
            description = "审计全部研究文档：假设、可证伪预测、最低成本实验、指标、证据、真实 P/G 引用与四选一结论。")
    public static final class Audit implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            CliResult result = ResearchService.audit(ws, CliSupport.clock());
            return CliSupport.emit(root, result);
        }
    }
}
