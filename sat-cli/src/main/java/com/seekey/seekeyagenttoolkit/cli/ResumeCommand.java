package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.NavigationService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.concurrent.Callable;

@Command(name = "resume", mixinStandardHelpOptions = true,
        description = "仅从磁盘恢复任务状态与当前步骤（必要时重建 index）；可在复制后的新路径/新会话直接运行。")
public final class ResumeCommand implements Callable<Integer> {
    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        SatCommand root = CliSupport.root(spec);
        Workspace ws = CliSupport.workspace(root);
        CliResult result = NavigationService.resume(ws, CliSupport.clock());
        return CliSupport.emit(root, result);
    }
}
