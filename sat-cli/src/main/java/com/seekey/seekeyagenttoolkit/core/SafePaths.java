package com.seekey.seekeyagenttoolkit.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 防止路径越界的统一入口：拒绝绝对路径、盘符、UNC、..、冒号与控制字符，
 * 并对已存在路径做真实路径（符号链接/联接）复检。
 */
public final class SafePaths {
    private SafePaths() {
    }

    /**
     * 把用户/配置中的相对路径规范化为 POSIX 形式。
     *
     * @param allowDot 是否允许最终结果为 "."
     */
    public static String normalizeRelative(String raw, String field, boolean allowDot) {
        if (raw == null) {
            throw pathError(field, "不能为空");
        }
        String value = raw.trim().replace('\\', '/');
        if (value.isEmpty()) {
            throw pathError(field, "不能为空");
        }
        if (value.indexOf('\0') >= 0) {
            throw pathError(field, "包含非法字符");
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7f) {
                throw pathError(field, "不能包含控制字符");
            }
        }
        if (value.startsWith("/") || value.matches("^[A-Za-z]:.*") || value.contains(":")) {
            throw pathError(field, "必须是项目内相对路径，不能是绝对路径或包含盘符/冒号：" + raw);
        }
        List<String> parts = new ArrayList<>();
        for (String part : value.split("/")) {
            if (part.isEmpty() || part.equals(".")) {
                continue;
            }
            if (part.equals("..")) {
                throw pathError(field, "不能包含 ..：" + raw);
            }
            parts.add(part);
        }
        if (parts.isEmpty()) {
            if (allowDot) {
                return ".";
            }
            throw pathError(field, "不能指向项目根目录本身");
        }
        return String.join("/", parts);
    }

    /** 解析配置或持久化字段中的相对路径，并确认不越出 base（含符号链接检查）。 */
    public static Path resolveInside(Path base, String raw, String field, boolean allowDot) {
        String rel = normalizeRelative(raw, field, allowDot);
        Path baseAbs = base.toAbsolutePath().normalize();
        Path resolved = "." .equals(rel) ? baseAbs : baseAbs.resolve(rel).normalize();
        if (!resolved.startsWith(baseAbs)) {
            throw pathError(field, "越出项目目录：" + raw);
        }
        ensureRealPathInside(baseAbs, resolved, field);
        return resolved;
    }

    /** 解析项目内已存在文件（相对 base 或绝对路径），拒绝越界与符号链接逃逸。 */
    public static Path resolveInputFile(Path base, String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw pathError(field, "不能为空");
        }
        Path input;
        try {
            input = Path.of(raw.trim());
        } catch (Exception e) {
            throw pathError(field, "不是合法路径：" + raw);
        }
        Path baseAbs = base.toAbsolutePath().normalize();
        Path resolved = (input.isAbsolute() ? input : baseAbs.resolve(input)).toAbsolutePath().normalize();
        if (!resolved.startsWith(baseAbs)) {
            throw pathError(field, "必须是项目目录内的路径：" + raw);
        }
        Path real = ensureExistingInside(baseAbs, resolved, field);
        return real;
    }

    /** 将绝对路径转换为相对 workspace 的 POSIX 路径；不在 workspace 内则报错。 */
    public static String toStoredRelative(Path workspace, Path target) {
        Path baseAbs = workspace.toAbsolutePath().normalize();
        Path targetAbs = target.toAbsolutePath().normalize();
        if (!targetAbs.startsWith(baseAbs)) {
            throw pathError("路径", "不在工作区内：" + target);
        }
        String rel = baseAbs.relativize(targetAbs).toString().replace('\\', '/');
        if (rel.isEmpty() || rel.equals(".")) {
            return ".";
        }
        return rel;
    }

    /** 强制已存在且为常规文件，并确认真实路径不越界。 */
    public static Path requireRegularFileInside(Path base, Path target, String field) {
        Path baseAbs = base.toAbsolutePath().normalize();
        Path normalized = target.toAbsolutePath().normalize();
        if (!normalized.startsWith(baseAbs)) {
            throw pathError(field, "越出工作区");
        }
        Path real = ensureExistingInside(baseAbs, normalized, field);
        if (!Files.isRegularFile(real)) {
            throw pathError(field, "不是常规文件");
        }
        return real;
    }

    public static void ensureRealPathInside(Path baseAbs, Path candidate, String field) {
        try {
            Path baseReal = baseAbs.toRealPath();
            if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                Path real = candidate.toRealPath();
                if (!real.startsWith(baseReal)) {
                    throw pathError(field, "通过符号链接/联接越出项目目录");
                }
                return;
            }
            Path ancestor = candidate.getParent();
            while (ancestor != null && !Files.exists(ancestor, LinkOption.NOFOLLOW_LINKS)) {
                ancestor = ancestor.getParent();
            }
            if (ancestor == null) {
                throw pathError(field, "路径不存在可用父目录");
            }
            Path ancestorReal = ancestor.toRealPath();
            if (!ancestorReal.startsWith(baseReal)) {
                throw pathError(field, "父目录通过符号链接/联接越出项目目录");
            }
        } catch (IOException e) {
            throw pathError(field, "无法校验路径安全：" + e.getMessage());
        }
    }

    private static Path ensureExistingInside(Path baseAbs, Path resolved, String field) {
        try {
            Path baseReal = baseAbs.toRealPath();
            if (!Files.exists(resolved)) {
                throw pathError(field, "文件不存在：" + baseAbs.relativize(resolved).toString().replace('\\', '/'));
            }
            Path real = resolved.toRealPath();
            if (!real.startsWith(baseReal)) {
                throw pathError(field, "通过符号链接/联接越出项目目录");
            }
            return real;
        } catch (IOException e) {
            throw pathError(field, "无法访问路径：" + e.getMessage());
        }
    }

    private static SatException pathError(String field, String detail) {
        return new SatException(ExitCode.USAGE_CONFIG, "PATH_UNSAFE", "路径校验失败 [" + field + "]：" + detail);
    }

    /** 对输入证据路径的专用错误：越界按校验失败处理（退出码 1），避免被当作普通配置错误。 */
    public static SatException evidencePathError(String detail) {
        return new SatException(ExitCode.CHECK_FAILED, "PATH_UNSAFE", "证据路径不安全：" + detail);
    }
}
