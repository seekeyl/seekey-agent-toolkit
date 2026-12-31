package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.VerifyService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.concurrent.Callable;

@Command(name = "project", mixinStandardHelpOptions = true, description = "项目级检查。",
        subcommands = {ProjectCommand.Check.class})
public final class ProjectCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "check", mixinStandardHelpOptions = true,
            description = "全项目静态检查：原则/目标/研究/架构/ADR、真实引用、占位符、Java 包名、索引、任务与证据。")
    public static final class Check implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            CliResult result = VerifyService.projectCheck(ws, CliSupport.clock());
            return CliSupport.emit(root, result);
        }
    }
}
