package com.seekey.seekeyagenttoolkit;

import com.seekey.seekeyagenttoolkit.core.Emitter;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SatException;
import picocli.CommandLine;
import picocli.CommandLine.IParameterExceptionHandler;
import picocli.CommandLine.ParseResult;

import java.util.Arrays;
import java.util.List;

/** 构造带统一错误处理与退出码映射的 CommandLine。 */
public final class SatCli {
    private SatCli() {
    }

    public static CommandLine create() {
        SatCommand root = new SatCommand();
        CommandLine cmd = new CommandLine(root);
        cmd.setExecutionExceptionHandler((ex, commandLine, parseResult) -> {
            SatCommand r = rootOf(parseResult);
            boolean json = r != null && r.json;
            String name = commandName(commandLine, parseResult);
            if (ex instanceof SatException se) {
                Emitter.emitFatal(json, name, se.exitCode(), se.code(), se.getMessage(), se.hint());
                return se.exitCode();
            }
            String msg = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if ("1".equals(System.getenv("SAT_DEBUG"))) {
                ex.printStackTrace(System.err);
            }
            Emitter.emitFatal(json, name, ExitCode.INTERNAL, "INTERNAL", "内部错误：" + msg,
                    "设置环境变量 SAT_DEBUG=1 可查看堆栈");
            return ExitCode.INTERNAL;
        });
        IParameterExceptionHandler parameterHandler = (ex, args) -> {
            boolean json = Arrays.asList(args).contains("--json");
            String msg = ex.getMessage() == null ? "参数错误" : ex.getMessage();
            Emitter.emitFatal(json, "sat", ExitCode.USAGE_CONFIG, "USAGE", "命令行参数错误：" + msg,
                    "运行 sat --help 或 sat <command> --help 查看用法");
            return ExitCode.USAGE_CONFIG;
        };
        cmd.setParameterExceptionHandler(parameterHandler);
        cmd.setUsageHelpAutoWidth(true);
        return cmd;
    }

    private static SatCommand rootOf(ParseResult parseResult) {
        if (parseResult == null) {
            return null;
        }
        Object userObject = parseResult.commandSpec().root().userObject();
        return userObject instanceof SatCommand sat ? sat : null;
    }

    private static String commandName(CommandLine commandLine, ParseResult parseResult) {
        String qualified = commandLine == null ? "" : commandLine.getCommandSpec().qualifiedName();
        if (qualified.isBlank() || "sat".equals(qualified)) {
            if (parseResult != null) {
                ParseResult cursor = parseResult;
                while (cursor.subcommand() != null) {
                    cursor = cursor.subcommand();
                }
                qualified = cursor.commandSpec().qualifiedName();
            }
        }
        if (qualified == null || qualified.isBlank()) {
            return "sat";
        }
        List<String> names = new java.util.ArrayList<>(Arrays.asList(qualified.split(" ")));
        if (!names.isEmpty() && "sat".equals(names.get(0))) {
            names = names.subList(1, names.size());
        }
        return names.isEmpty() ? "sat" : String.join(" ", names);
    }
}
