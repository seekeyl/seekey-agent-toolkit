package com.seekey.seekeyagenttoolkit.cli;

import com.seekey.seekeyagenttoolkit.SatCommand;
import com.seekey.seekeyagenttoolkit.core.CliResult;
import com.seekey.seekeyagenttoolkit.core.Emitter;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.core.WorkspaceLocator;
import picocli.CommandLine.Model.CommandSpec;

import java.time.Clock;

/** 子命令共享工具：根选项、工作区加载、统一输出。 */
final class CliSupport {
    private CliSupport() {
    }

    static SatCommand root(CommandSpec spec) {
        return (SatCommand) spec.root().userObject();
    }

    static Workspace workspace(SatCommand root) {
        return WorkspaceLocator.loadWorkspace(root.startDir());
    }

    static Clock clock() {
        return Clock.systemDefaultZone();
    }

    static int emit(SatCommand root, CliResult result) {
        Emitter.emit(root.json(), result);
        return result.exitCode;
    }
}
