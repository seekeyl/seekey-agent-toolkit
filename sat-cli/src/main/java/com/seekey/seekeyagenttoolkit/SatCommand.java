package com.seekey.seekeyagenttoolkit;

import com.seekey.seekeyagenttoolkit.cli.AcceptanceCommand;
import com.seekey.seekeyagenttoolkit.cli.ContextCommand;
import com.seekey.seekeyagenttoolkit.cli.GoalsCommand;
import com.seekey.seekeyagenttoolkit.cli.InitCommand;
import com.seekey.seekeyagenttoolkit.cli.NextCommand;
import com.seekey.seekeyagenttoolkit.cli.PrinciplesCommand;
import com.seekey.seekeyagenttoolkit.cli.ProjectCommand;
import com.seekey.seekeyagenttoolkit.cli.ResearchCommand;
import com.seekey.seekeyagenttoolkit.cli.ResumeCommand;
import com.seekey.seekeyagenttoolkit.cli.StepCommand;
import com.seekey.seekeyagenttoolkit.cli.TaskCommand;
import com.seekey.seekeyagenttoolkit.cli.VerifyCommand;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.nio.file.Path;

/** SAT 根命令。全局选项 --json 与 -C/--project 可放在任意子命令前后（INHERIT）。 */
@Command(
        name = "sat",
        mixinStandardHelpOptions = true,
        version = "Seekey Agent Toolkit (SAT) 1.0.0",
        description = "证据驱动、离线可移植、适合小模型的开发流程工具包。",
        subcommands = {
                InitCommand.class,
                ProjectCommand.class,
                PrinciplesCommand.class,
                GoalsCommand.class,
                ResearchCommand.class,
                TaskCommand.class,
                NextCommand.class,
                ContextCommand.class,
                StepCommand.class,
                ResumeCommand.class,
                AcceptanceCommand.class,
                VerifyCommand.class
        }
)
public final class SatCommand implements Runnable {
    @Option(names = "--json", description = "输出统一 JSON 信封到 stdout（适合自动化与小模型解析）。", scope = ScopeType.INHERIT)
    public boolean json;

    @Option(names = {"-C", "--project"}, paramLabel = "DIR",
            description = "项目目录或工作区内的起始目录；默认当前目录。init 时表示初始化目标目录。", scope = ScopeType.INHERIT)
    public String projectDir;

    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    public boolean json() {
        return json;
    }

    public Path startDir() {
        if (projectDir == null || projectDir.isBlank()) {
            return Path.of("").toAbsolutePath().normalize();
        }
        return Path.of(projectDir).toAbsolutePath().normalize();
    }

    public static void main(String[] args) {
        int exit = SatCli.create().execute(args);
        System.exit(exit);
    }
}
