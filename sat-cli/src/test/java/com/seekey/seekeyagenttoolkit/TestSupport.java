package com.seekey.seekeyagenttoolkit;

import com.seekey.seekeyagenttoolkit.core.Workspace;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.stream.Stream;

/** 测试共享工具：定位仓库、复制示例工作区、可变时钟。 */
public final class TestSupport {
    private TestSupport() {
    }

    public static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        for (int i = 0; i < 6 && current != null; i++) {
            if (Files.isRegularFile(current.resolve("README.md"))
                    && Files.isDirectory(current.resolve("examples").resolve("demo-workspace"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("无法定位仓库根目录（需要 README.md 与 examples/demo-workspace）");
    }

    public static Path demoWorkspace() {
        return repoRoot().resolve("examples").resolve("demo-workspace");
    }

    public static Path copyDemo(Path tempDir) throws IOException {
        Path target = tempDir.resolve("demo");
        copyTree(demoWorkspace(), target);
        return target;
    }

    public static Path copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path path : stream.sorted(Comparator.naturalOrder()).toList()) {
                Path dest = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(path, dest);
                }
            }
        }
        return target;
    }

    public static void deleteTree(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    public static Workspace open(Path workspace) {
        return com.seekey.seekeyagenttoolkit.core.WorkspaceLocator.loadWorkspace(workspace);
    }

    public static void replace(Path file, String from, String to) throws IOException {
        String original = Files.readString(file, StandardCharsets.UTF_8);
        if (!original.contains(from)) {
            throw new IllegalArgumentException("未找到待替换文本：" + from + " in " + file);
        }
        Files.writeString(file, original.replace(from, to), StandardCharsets.UTF_8);
    }

    public static final Clock FIXED = Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.ofHours(8));

    public static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        public MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        public void set(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
