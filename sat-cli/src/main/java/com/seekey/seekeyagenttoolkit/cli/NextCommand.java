package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.NavigationService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.concurrent.Callable;

@Command(name = "next", mixinStandardHelpOptions = true,
        description = "返回唯一下一步（不推进状态）；等待人工/阻塞退出码 3，证据或状态失效退出码 1。")
public final class NextCommand implements Callable<Integer> {
    @Spec
    CommandSpec spec;

    @Option(names = "--task", paramLabel = "TASK_ID", description = "指定任务；省略则使用当前活动任务。")
    String task;

    @Override
    public Integer call() {
        SatCommand root = CliSupport.root(spec);
        Workspace ws = CliSupport.workspace(root);
        CliResult result = NavigationService.next(ws, task, CliSupport.clock());
        return CliSupport.emit(root, result);
    }
}
