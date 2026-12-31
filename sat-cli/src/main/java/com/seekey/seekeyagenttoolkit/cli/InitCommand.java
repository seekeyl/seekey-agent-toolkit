package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.service.InitService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.util.concurrent.Callable;

@Command(name = "init", mixinStandardHelpOptions = true,
        description = "幂等初始化 SAT 工作区：.sat/config.yaml、模板文档、任务/证据/临时目录；不覆盖已有内容。")
public final class InitCommand implements Callable<Integer> {
    @Spec
    CommandSpec spec;

    @Option(names = "--name", paramLabel = "NAME", description = "项目名称（仅首次生成配置时生效）。")
    String name;

    @Option(names = "--java-package", paramLabel = "PKG", description = "配置的 Java 基础包名（仅首次生成配置时生效）。")
    String javaPackage;

    @Option(names = "--temp-dir", paramLabel = "DIR", description = "项目内临时目录，默认 tmp（仅首次生成配置时生效）。")
    String tempDir;

    @Override
    public Integer call() {
        SatCommand root = CliSupport.root(spec);
        CliResult result = InitService.init(root.startDir(), name, javaPackage, tempDir, CliSupport.clock());
        return CliSupport.emit(root, result);
    }
}
