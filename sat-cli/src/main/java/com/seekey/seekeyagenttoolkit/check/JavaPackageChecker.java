package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Workspace;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 校验 project.javaPackage 规则：sourceRoot 下（若存在）的 .java 文件
 * 必须声明配置的基础包或其子包，且目录结构与 package 声明一致。
 */
public final class JavaPackageChecker {
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*;");
    private static final Set<String> SKIP_DIRS = Set.of("target", ".git", "node_modules", ".idea", "build", "out");

    private JavaPackageChecker() {
    }

    public static CheckReport check(Workspace ws) {
        CheckReport report = new CheckReport();
        String basePackage = ws.config().project.javaPackage;
        Path sourceRoot = ws.sourceRoot();
        String sourceRel = ws.stored(sourceRoot);
        if (!Files.exists(sourceRoot)) {
            report.warning("JAVA_SOURCE_ROOT_MISSING", sourceRel,
                    "源码目录不存在，跳过 Java 包名校验（项目尚无可检查的 Java 源码）");
            return report;
        }
        if (!Files.isDirectory(sourceRoot)) {
            report.error("JAVA_SOURCE_ROOT_INVALID", sourceRel, "project.sourceRoot 不是目录：" + sourceRel);
            return report;
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(sourceRoot)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .filter(p -> {
                        Path rel = sourceRoot.relativize(p);
                        for (Path part : rel) {
                            if (SKIP_DIRS.contains(part.toString())) {
                                return false;
                            }
                        }
                        return true;
                    })
                    .sorted()
                    .forEach(files::add);
        } catch (IOException e) {
            report.error("JAVA_SCAN_FAILED", sourceRel, "扫描 Java 源码失败：" + e.getMessage());
            return report;
        }
        if (files.isEmpty()) {
            report.warning("JAVA_NO_FILES", sourceRel, "源码目录下没有 .java 文件，未执行包名校验");
            return report;
        }
        for (Path file : files) {
            String rel = ws.stored(file);
            String content;
            try {
                if (Files.size(file) > 2_097_152L) {
                    report.error("JAVA_FILE_TOO_LARGE", rel, "Java 源文件超过 2MB，跳过包名校验");
                    continue;
                }
                content = Files.readString(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                report.error("JAVA_READ_FAILED", rel, "读取 Java 源文件失败：" + e.getMessage());
                continue;
            }
            Matcher m = PACKAGE.matcher(content);
            if (!m.find()) {
                report.error("JAVA_PACKAGE_MISSING", rel, "Java 源文件缺少 package 声明",
                        "在文件首部声明 package " + basePackage + " 或其子包");
                continue;
            }
            String pkg = m.group(1);
            if (!pkg.equals(basePackage) && !pkg.startsWith(basePackage + ".")) {
                report.error("JAVA_PACKAGE_MISMATCH", rel,
                        "package「" + pkg + "」不在配置的基础包「" + basePackage + "」或其子包内",
                        "修改 package 声明，或调整 .sat/config.yaml 的 project.javaPackage");
                continue;
            }
            Path expectedDir = sourceRoot.resolve(pkg.replace('.', '/')).toAbsolutePath().normalize();
            Path actualDir = file.toAbsolutePath().normalize().getParent();
            if (!expectedDir.equals(actualDir)) {
                report.error("JAVA_PACKAGE_PATH_MISMATCH", rel,
                        "package「" + pkg + "」与文件目录不一致；期望位于 " + ws.stored(expectedDir) + " 下");
            }
        }
        return report;
    }
}
