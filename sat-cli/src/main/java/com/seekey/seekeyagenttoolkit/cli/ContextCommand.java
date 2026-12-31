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

@Command(name = "context", mixinStandardHelpOptions = true,
        description = "生成当前步骤的小模型精简上下文（含验收项、硬约束与结果 JSON 模板），严格受字符预算限制。")
public final class ContextCommand implements Callable<Integer> {
    @Spec
    CommandSpec spec;

    @Option(names = "--task", paramLabel = "TASK_ID", description = "指定任务；省略则使用当前活动任务。")
    String task;

    @Option(names = "--step", paramLabel = "STEP_ID", description = "确认当前步骤编号，如 S2；不一致则报错，不会加载未来步骤。")
    String step;

    @Option(names = "--max-chars", paramLabel = "N", description = "字符预算（300-100000）；默认使用配置 context.maxChars。")
    Integer maxChars;

    @Override
    public Integer call() {
        SatCommand root = CliSupport.root(spec);
        Workspace ws = CliSupport.workspace(root);
        CliResult result = NavigationService.context(ws, task, step, maxChars, CliSupport.clock());
        return CliSupport.emit(root, result);
    }
}
