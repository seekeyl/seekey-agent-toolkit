package com.seekey.seekeyagenttoolkit.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Emitter;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.Json;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.StepSubmitService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(name = "step", mixinStandardHelpOptions = true, description = "步骤结果提交。",
        subcommands = {StepCommand.Submit.class})
public final class StepCommand implements Runnable {
    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(System.out);
    }

    @Command(name = "submit", mixinStandardHelpOptions = true,
            description = "提交当前步骤结果（默认 tmp/result.json）：校验证据、验收项与人工决策；错误/缺失/过期证据不会完成步骤。")
    public static final class Submit implements Callable<Integer> {
        @Spec
        CommandSpec spec;

        @Option(names = "--file", required = true, paramLabel = "FILE", description = "结果 JSON 文件（工作区内相对路径，如 tmp/result.json）。")
        String file;

        @Option(names = "--task", paramLabel = "TASK_ID", description = "指定任务；省略则使用当前活动任务。")
        String task;

        @Override
        public Integer call() {
            SatCommand root = CliSupport.root(spec);
            Workspace ws = CliSupport.workspace(root);
            Path resultFile = ws.resolveResultFile(file);
            long size;
            try {
                size = Files.size(resultFile);
            } catch (IOException e) {
                throw new SatException(ExitCode.USAGE_CONFIG, "RESULT_FILE", "无法读取结果文件：" + e.getMessage());
            }
            if (size > ws.config().rules.resultMaxBytes) {
                throw new SatException(ExitCode.CHECK_FAILED, "RESULT_TOO_LARGE",
                        "结果文件 " + size + " 字节超过上限 " + ws.config().rules.resultMaxBytes + " 字节");
            }
            String content;
            try {
                content = Files.readString(resultFile, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new SatException(ExitCode.USAGE_CONFIG, "RESULT_FILE", "无法读取结果文件（需 UTF-8 JSON）：" + e.getMessage());
            }
            if (content.isBlank()) {
                throw new SatException(ExitCode.CHECK_FAILED, "RESULT_JSON_INVALID", "结果文件为空：" + ws.stored(resultFile));
            }
            JsonNode node;
            try {
                node = Json.json().readTree(content);
            } catch (JsonProcessingException e) {
                throw new SatException(ExitCode.CHECK_FAILED, "RESULT_JSON_INVALID",
                        "结果文件不是合法 JSON：" + e.getOriginalMessage());
            }
            StepSubmitService.Outcome outcome = StepSubmitService.submit(ws, task, node, CliSupport.clock());
            CliResult result = CliResult.of("step submit", outcome.exitCode, outcome.exitCode == ExitCode.OK, outcome.summary)
                    .data(outcome.data)
                    .errors(outcome.errors)
                    .warnings(outcome.warnings)
                    .lines(outcome.lines.toArray(new String[0]));
            Emitter.emit(root.json(), result);
            return result.exitCode;
        }
    }
}
