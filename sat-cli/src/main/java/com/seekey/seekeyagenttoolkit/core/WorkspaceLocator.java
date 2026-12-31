package com.seekey.seekeyagenttoolkit.core;

import java.nio.file.Files;
import java.nio.file.Path;

/** 从 cwd 或 -C/--project 目录向上查找包含 .sat/config.yaml 的工作区。 */
public final class WorkspaceLocator {
    private WorkspaceLocator() {
    }

    public static Path locateWorkspace(Path start) {
        Path current = start.toAbsolutePath().normalize();
        if (Files.isRegularFile(current)) {
            current = current.getParent();
        }
        while (current != null) {
            if (Files.isRegularFile(current.resolve(".sat").resolve("config.yaml"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new SatException(ExitCode.STATE, "NO_WORKSPACE",
                "未找到 SAT 工作区（.sat/config.yaml）。", "在项目根目录运行 sat init，或用 -C 指定项目目录。");
    }

    public static Workspace loadWorkspace(Path start) {
        Path wsDir = locateWorkspace(start);
        Config config = ConfigLoader.load(wsDir.resolve(".sat").resolve("config.yaml"));
        return Workspace.open(wsDir, config);
    }

    /** init 的目标目录：不向上查找，直接初始化 -C 指定目录或当前目录。 */
    public static Path initTarget(Path start) {
        Path target = start.toAbsolutePath().normalize();
        if (Files.exists(target) && !Files.isDirectory(target)) {
            throw new SatException(ExitCode.USAGE_CONFIG, "INIT_TARGET", "初始化目标不是目录：" + target);
        }
        return target;
    }
}
