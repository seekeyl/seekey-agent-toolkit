package com.seekey.seekeyagenttoolkit.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** 所有临时写入统一落在配置的 tmp 目录，再原子替换为目标文件。 */
public final class AtomicFiles {
    private AtomicFiles() {
    }

    public static void writeString(Path tempDir, Path target, String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        Path tmp = null;
        try {
            Files.createDirectories(tempDir);
            Files.createDirectories(target.getParent());
            tmp = Files.createTempFile(tempDir, ".sat-", ".tmp");
            Files.write(tmp, bytes);
            moveReplace(tmp, target);
            tmp = null;
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "WRITE_FAILED", "写入失败 " + target + "：" + e.getMessage());
        } finally {
            deleteQuietly(tmp);
        }
    }

    /** 不覆盖目标：目标已存在时返回 false。用于 init 幂等初始化。 */
    public static boolean writeStringIfAbsent(Path tempDir, Path target, String content) {
        if (Files.exists(target)) {
            return false;
        }
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        Path tmp = null;
        try {
            Files.createDirectories(tempDir);
            Files.createDirectories(target.getParent());
            tmp = Files.createTempFile(tempDir, ".sat-", ".tmp");
            Files.write(tmp, bytes);
            try {
                Files.move(tmp, target);
                tmp = null;
                return true;
            } catch (FileAlreadyExistsException e) {
                return false;
            }
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "WRITE_FAILED", "写入失败 " + target + "：" + e.getMessage());
        } finally {
            deleteQuietly(tmp);
        }
    }

    public static void copyFile(Path tempDir, Path source, Path target) {
        Path tmp = null;
        try {
            Files.createDirectories(tempDir);
            Files.createDirectories(target.getParent());
            tmp = Files.createTempFile(tempDir, ".sat-", ".tmp");
            try (InputStream in = Files.newInputStream(source)) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            moveReplace(tmp, target);
            tmp = null;
        } catch (IOException e) {
            throw new SatException(ExitCode.INTERNAL, "WRITE_FAILED", "复制证据失败 " + target + "：" + e.getMessage());
        } finally {
            deleteQuietly(tmp);
        }
    }

    private static void moveReplace(Path tmp, Path target) throws IOException {
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 临时文件清理失败不掩盖主流程错误
        }
    }
}
