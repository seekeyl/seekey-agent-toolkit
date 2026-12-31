package com.seekey.seekeyagenttoolkit;

import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ConfigLoader;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SafePaths;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.service.InitService;
import com.seekey.seekeyagenttoolkit.service.ProjectChecker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigAndPathTest {
    @TempDir
    Path temp;

    @Test
    void safePathsRejectTraversalAbsoluteDriveAndColon() {
        for (String bad : new String[]{"../x", "a/../../x", "/etc/passwd", "C:/Windows/system32", "C:\\temp\\x", "\\\\server\\share", "a:b", "a/\0b"}) {
            SatException ex = assertThrows(SatException.class, () -> SafePaths.normalizeRelative(bad, "test", false), bad);
            assertEquals(ExitCode.USAGE_CONFIG, ex.exitCode(), bad);
        }
        assertEquals("docs/PRINCIPLES.md", SafePaths.normalizeRelative("docs\\PRINCIPLES.md", "test", false));
        assertEquals(".", SafePaths.normalizeRelative("./", "test", true));
        assertThrows(SatException.class, () -> SafePaths.normalizeRelative(".", "test", false));
    }

    @Test
    void workspaceRejectsRootAndTempEscape() throws Exception {
        Path ws = Files.createDirectories(temp.resolve("ws"));
        Config config = new Config();
        config.project.root = "../outside";
        SatException rootEx = assertThrows(SatException.class, () -> Workspace.open(ws, config));
        assertEquals(ExitCode.USAGE_CONFIG, rootEx.exitCode());

        Config config2 = new Config();
        config2.project.tempDir = "../outside-tmp";
        SatException tempEx = assertThrows(SatException.class, () -> Workspace.open(ws, config2));
        assertEquals(ExitCode.USAGE_CONFIG, tempEx.exitCode());
    }

    @Test
    void configRejectsUnknownFieldBadPackageAndInvalidRegex() throws Exception {
        Path ws = Files.createDirectories(temp.resolve("ws"));
        Path sat = Files.createDirectories(ws.resolve(".sat"));
        Path cfg = sat.resolve("config.yaml");
        Files.writeString(cfg, "version: 1\nunknownTop: true\n", StandardCharsets.UTF_8);
        SatException e1 = assertThrows(SatException.class, () -> ConfigLoader.load(cfg));
        assertEquals(ExitCode.USAGE_CONFIG, e1.exitCode());

        Files.writeString(cfg, "version: 1\nproject:\n  javaPackage: \"com.bad-package\"\n", StandardCharsets.UTF_8);
        SatException e2 = assertThrows(SatException.class, () -> ConfigLoader.load(cfg));
        assertEquals(ExitCode.USAGE_CONFIG, e2.exitCode());
        assertTrue(e2.getMessage().contains("javaPackage"));

        Files.writeString(cfg, "version: 1\nrules:\n  placeholders:\n    - \"[\"\n", StandardCharsets.UTF_8);
        SatException e3 = assertThrows(SatException.class, () -> ConfigLoader.load(cfg));
        assertEquals(ExitCode.USAGE_CONFIG, e3.exitCode());
    }

    @Test
    void initIsIdempotentAndNeverOverwritesInChineseSpacePath() throws Exception {
        Path base = temp.resolve("中文 路径").resolve("工作 区");
        var firstResult = InitService.init(base, "示例 项目", "com.example.demo", "tmp", TestSupport.FIXED);
        Map<String, Object> first = cast((Map<?, ?>) firstResult.data);
        assertEquals(false, first.get("configExisted"));
        Path principles = base.resolve("docs/PRINCIPLES.md");
        assertTrue(Files.isRegularFile(principles));
        String original = Files.readString(principles, StandardCharsets.UTF_8);
        assertTrue(original.contains("{{"));
        String custom = "# 自定义原则\n\n不得覆盖。\n";
        Files.writeString(principles, custom, StandardCharsets.UTF_8);
        Path config = base.resolve(".sat/config.yaml");
        String originalConfig = Files.readString(config, StandardCharsets.UTF_8);

        var second = InitService.init(base, "新名字", "com.other.pkg", "othertmp", TestSupport.FIXED);
        assertEquals(ExitCode.OK, second.exitCode);
        assertTrue(second.summary.contains("幂等"));
        assertEquals(custom, Files.readString(principles, StandardCharsets.UTF_8));
        assertEquals(originalConfig, Files.readString(config, StandardCharsets.UTF_8));
        assertTrue(second.warnings.stream().anyMatch(w -> w.code.equals("INIT_OPTIONS_IGNORED")));
        assertTrue(Files.isDirectory(base.resolve("tmp")));
        assertTrue(Files.isDirectory(base.resolve(".sat/evidence")));

        // 模板占位符导致 project check 失败（退出码由 CLI 映射），且错误包含 PLACEHOLDER
        Workspace ws = TestSupport.open(base);
        ProjectChecker.Result check = ProjectChecker.check(ws, TestSupport.FIXED);
        assertFalse(check.report().ok());
        assertTrue(check.report().errors().stream().anyMatch(i -> i.code.equals("PLACEHOLDER")));
        assertFalse(Files.readString(config, StandardCharsets.UTF_8).contains("新名字"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }
}
