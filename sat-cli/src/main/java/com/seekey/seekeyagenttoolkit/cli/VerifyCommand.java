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

@Command(name = "verify", mixinStandardHelpOptions = true,
        description = "全量门禁：项目检查 + 证据复验 + 所选任务验收（默认当前活动任务；无任务时仅校验文档与规则）。")
public final class VerifyCommand implements Callable<Integer> {
    @Spec
    CommandSpec spec;

    @Option(names = "--task", paramLabel = "TASK_ID", description = "只验收指定任务（仍会做全项目文档/索引/任务检查）。")
    String task;

    @Option(names = "--all", description = "要求全部任务都完成且验收通过。")
    boolean all;

    @Override
    public Integer call() {
        SatCommand root = CliSupport.root(spec);
        Workspace ws = CliSupport.workspace(root);
        CliResult result = VerifyService.verify(ws, task, all, CliSupport.clock());
        return CliSupport.emit(root, result);
    }
}
