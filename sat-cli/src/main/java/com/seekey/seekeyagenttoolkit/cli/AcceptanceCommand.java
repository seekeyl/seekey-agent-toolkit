package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.VerifyService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.concurrent.Callable;

@Command(name = "acceptance", mixinStandardHelpOptions = true, description = "验收检查。",
        subcommands = {AcceptanceCommand.Check.class})
public final class AcceptanceCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "check", mixinStandardHelpOptions = true,
            description = "逐项复验验收项与证据：全部通过退出 0；失败/未完成/无效证据退出 1；仅等待人工退出 3。")
    public static final class Check implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Option(names = "--task", paramLabel = "TASK_ID", description = "指定任务；省略则使用当前活动任务。")
        String task;

        @Option(names = "--all", description = "检查全部任务。")
        boolean all;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            CliResult result = VerifyService.acceptanceCheck(ws, task, all, CliSupport.clock());
            return CliSupport.emit(root, result);
        }
    }
}
