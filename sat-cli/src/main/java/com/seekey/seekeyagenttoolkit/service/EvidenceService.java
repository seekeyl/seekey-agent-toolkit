package com.seekey.seekeyagenttoolkit.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.seekey.seekeyagenttoolkit.check.PlaceholderScanner;
import com.seekey.seekeyagenttoolkit.check.ResearchChecker;
import com.seekey.seekeyagenttoolkit.core.AtomicFiles;
import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.ExitCode;
import com.seekey.seekeyagenttoolkit.core.SatException;
import com.seekey.seekeyagenttoolkit.core.SafePaths;
import com.seekey.seekeyagenttoolkit.core.TimeUtil;
import com.seekey.seekeyagenttoolkit.core.Workspace;
import com.seekey.seekeyagenttoolkit.model.Evidence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 证据的准备、落盘与复验。
 * 关键约束：命令字段只是元数据，SAT 从不执行其中的命令；证据必须落盘、非空、哈希匹配且未过期。
 */
public final class EvidenceService {
    public static final Pattern EVIDENCE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,31}$");
    public static final Set<String> TYPES = Set.of("command", "test", "file", "note", "measurement", "review");
    private static final Set<String> INPUT_FIELDS = Set.of(
            "id", "type", "command", "exitCode", "status", "summary", "path", "output", "content", "observedAt", "expiresAt"
    );

    private EvidenceService() {
    }

    /** 校验并准备一条证据（不写文件）。写入在全部步骤校验通过后由 commit 完成。 */
    public static PreparedEvidence prepare(Workspace ws, Config config, Clock clock, String taskId, String stepId,
                                           JsonNode node, int index, Set<String> seenIds) {
        String loc = "evidence[" + index + "]";
        if (node == null || !node.isObject()) {
            throw invalid("EVIDENCE_INVALID", loc + " 必须是 JSON 对象");
        }
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String field = names.next();
            if (!INPUT_FIELDS.contains(field)) {
                throw invalid("EVIDENCE_FIELD_UNKNOWN", loc + " 含未知字段「" + field + "」");
            }
        }
        String id = text(node, "id", loc, true);
        if (!EVIDENCE_ID.matcher(id).matches()) {
            throw invalid("EVIDENCE_ID", loc + " id 非法「" + id + "」，需匹配 " + EVIDENCE_ID.pattern());
        }
        if (!seenIds.add(id)) {
            throw invalid("EVIDENCE_ID", "证据 id 重复：" + id);
        }
        String type = text(node, "type", loc, true).toLowerCase(Locale.ROOT);
        if (!TYPES.contains(type)) {
            throw invalid("EVIDENCE_TYPE", loc + " type 非法「" + type + "」，允许：" + TYPES);
        }
        String summary = text(node, "summary", loc, true);
        if (summary.length() > 500) {
            throw invalid("EVIDENCE_SUMMARY", loc + " summary 不能超过 500 字符");
        }
        if (PlaceholderScanner.containsPlaceholder(summary, config)) {
            throw invalid("PLACEHOLDER", loc + " summary 含占位符");
        }

        boolean commandType = type.equals("command") || type.equals("test");
        String command = optionalText(node, "command", loc);
        Integer exitCode = null;
        boolean hasExit = node.hasNonNull("exitCode");
        if (hasExit) {
            JsonNode ec = node.get("exitCode");
            if (!ec.isIntegralNumber() || !ec.canConvertToInt()) {
                throw invalid("EVIDENCE_EXIT_CODE", loc + " exitCode 必须是整数");
            }
            exitCode = ec.asInt();
        }
        if (commandType) {
            if (command == null || command.isBlank()) {
                throw invalid("EVIDENCE_COMMAND", loc + " " + type + " 证据必须提供 command 字段（仅记录，SAT 不执行）");
            }
            if (command.length() > 500 || command.indexOf('\n') >= 0 || command.indexOf('\r') >= 0 || command.indexOf('\0') >= 0) {
                throw invalid("EVIDENCE_COMMAND", loc + " command 必须为不超过 500 字符的单行文本");
            }
            if (PlaceholderScanner.containsPlaceholder(command, config)) {
                throw invalid("PLACEHOLDER", loc + " command 包含未替换的占位符");
            }
            if (exitCode == null) {
                throw invalid("EVIDENCE_EXIT_CODE", loc + " " + type + " 证据必须提供整数 exitCode");
            }
        } else {
            if (command != null) {
                throw invalid("EVIDENCE_COMMAND", loc + " 仅 command/test 类型可填写 command");
            }
            if (hasExit) {
                throw invalid("EVIDENCE_EXIT_CODE", loc + " 仅 command/test 类型可填写 exitCode");
            }
        }

        String rawPath = optionalText(node, "path", loc);
        String output = optionalNonBlankText(node, "output", loc);
        String content = optionalNonBlankText(node, "content", loc);
        if (output != null && content != null) {
            throw invalid("EVIDENCE_SOURCE_AMBIGUOUS", loc + " output 与 content 只能填写一个");
        }
        String textSource = output != null ? output : content;
        if (rawPath != null && textSource != null) {
            throw invalid("EVIDENCE_SOURCE_AMBIGUOUS", loc + " path 与 output/content 只能填写一个来源");
        }
        if (rawPath == null && textSource == null) {
            throw invalid("EVIDENCE_SOURCE_MISSING", loc + " 缺少证据来源：必须提供 path 或 output/content（真实日志或文本）");
        }
        if (textSource != null) {
            String trimmed = textSource.trim();
            if (trimmed.startsWith("{{") && trimmed.endsWith("}}") && trimmed.indexOf("\n") < 0) {
                throw invalid("PLACEHOLDER", loc + " output/content 仍是未替换的占位符，请粘贴真实输出或文本");
            }
        }
        if ("file".equals(type) && rawPath == null) {
            throw invalid("EVIDENCE_SOURCE_MISSING", loc + " file 类型证据必须提供 path");
        }

        String rawStatus = optionalText(node, "status", loc);
        String derivedStatus = commandType ? (exitCode == 0 ? "pass" : "fail") : "pass";
        String status;
        if (rawStatus == null) {
            status = derivedStatus;
        } else {
            String s = rawStatus.toLowerCase(Locale.ROOT);
            if (!s.equals("pass") && !s.equals("fail")) {
                throw invalid("EVIDENCE_STATUS", loc + " status 只能是 pass 或 fail");
            }
            if (commandType && !s.equals(derivedStatus)) {
                throw invalid("EVIDENCE_STATUS", loc + " status=" + rawStatus + " 与 exitCode=" + exitCode + " 不一致");
            }
            status = s;
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        String observedRaw = optionalText(node, "observedAt", loc);
        Instant observed;
        if (observedRaw == null) {
            observed = now;
        } else {
            try {
                observed = TimeUtil.parseInstant(observedRaw, clock).truncatedTo(ChronoUnit.SECONDS);
            } catch (IllegalArgumentException e) {
                throw invalid("EVIDENCE_DATE", loc + " observedAt " + e.getMessage());
            }
            if (observed.isAfter(now.plus(Duration.ofMinutes(5)))) {
                throw invalid("EVIDENCE_DATE", loc + " observedAt 不能晚于当前时间");
            }
            if (observed.plus(Duration.ofDays(config.rules.evidenceMaxAgeDays)).isBefore(now)) {
                throw expired(loc + " 证据已过期：observedAt 超过 " + config.rules.evidenceMaxAgeDays + " 天");
            }
        }
        String expiresRaw = optionalText(node, "expiresAt", loc);
        Instant expires = null;
        if (expiresRaw != null) {
            try {
                expires = TimeUtil.parseInstant(expiresRaw, clock).truncatedTo(ChronoUnit.SECONDS);
            } catch (IllegalArgumentException e) {
                throw invalid("EVIDENCE_DATE", loc + " expiresAt " + e.getMessage());
            }
            if (!expires.isAfter(observed)) {
                throw invalid("EVIDENCE_EXPIRY_ORDER", loc + " expiresAt 必须晚于 observedAt");
            }
            if (expires.isBefore(now)) {
                throw expired(loc + " 证据已过期：expiresAt 早于当前时间");
            }
        }

        // 来源检查与内容读取
        PreparedEvidence prepared = new PreparedEvidence();
        prepared.evidence = new Evidence();
        prepared.evidence.id = id;
        prepared.evidence.type = type;
        prepared.evidence.command = command;
        prepared.evidence.exitCode = exitCode;
        prepared.evidence.status = status;
        prepared.evidence.summary = summary;
        prepared.evidence.observedAt = TimeUtil.formatInstant(observed, clock);
        prepared.evidence.expiresAt = expires == null ? null : TimeUtil.formatInstant(expires, clock);
        prepared.evidence.recordedAt = TimeUtil.nowIso(clock);

        Path evidenceDir = ws.evidenceDir();
        Path destDir = evidenceDir.resolve(taskId).resolve(stepId).normalize();
        if (!destDir.startsWith(evidenceDir.normalize())) {
            throw invalid("EVIDENCE_PATH", "证据目标目录越界");
        }
        if (rawPath != null) {
            Path real;
            try {
                real = ws.resolveEvidenceSource(rawPath);
            } catch (SatException e) {
                if ("PATH_UNSAFE".equals(e.code())) {
                    throw invalid("EVIDENCE_PATH_UNSAFE", loc + " 证据路径不安全或不合法：" + e.getMessage());
                }
                throw invalid("EVIDENCE_MISSING", loc + " 证据文件不存在或不可读：" + rawPath);
            }
            try {
                long size = Files.size(real);
                if (size <= 0) {
                    throw invalid("EVIDENCE_EMPTY", loc + " 证据文件为空：" + rawPath);
                }
                if (size > config.rules.evidenceMaxBytes) {
                    throw invalid("EVIDENCE_TOO_LARGE", loc + " 证据文件超过上限 " + config.rules.evidenceMaxBytes + " 字节");
                }
                prepared.evidence.bytes = size;
                prepared.evidence.sha256 = ResearchChecker.sha256(real);
            } catch (IOException e) {
                throw invalid("EVIDENCE_MISSING", loc + " 无法读取证据文件 " + rawPath + "：" + e.getMessage());
            }
            String normalized = SafePaths.normalizeRelative(rawPath, "evidence.path", false);
            // 已在持久证据目录内的文件直接引用；其余复制进 .sat/evidence/<task>/<step>/
            if (normalized.startsWith(".sat/evidence/")) {
                prepared.evidence.path = normalized;
                prepared.write = false;
            } else {
                String base = sanitizeFileName(real.getFileName().toString());
                Path dest = destDir.resolve(id + "-" + base).normalize();
                if (!dest.startsWith(evidenceDir.normalize())) {
                    throw invalid("EVIDENCE_PATH", "证据目标文件越界");
                }
                prepared.write = true;
                prepared.copySource = real;
                prepared.target = dest;
                prepared.evidence.path = ws.stored(dest);
            }
        } else {
            byte[] bytes = textSource.getBytes(StandardCharsets.UTF_8);
            if (bytes.length == 0) {
                throw invalid("EVIDENCE_EMPTY", loc + " 文本证据内容为空");
            }
            if (bytes.length > config.rules.evidenceMaxBytes) {
                throw invalid("EVIDENCE_TOO_LARGE", loc + " 文本证据超过上限 " + config.rules.evidenceMaxBytes + " 字节");
            }
            String ext = Set.of("note", "review", "measurement").contains(type) ? ".md" : ".log";
            Path dest = destDir.resolve(id + ext).normalize();
            if (!dest.startsWith(evidenceDir.normalize())) {
                throw invalid("EVIDENCE_PATH", "证据目标文件越界");
            }
            prepared.write = true;
            prepared.text = textSource;
            prepared.target = dest;
            prepared.evidence.path = ws.stored(dest);
            prepared.evidence.bytes = (long) bytes.length;
            prepared.evidence.sha256 = sha256Bytes(bytes);
        }
        return prepared;
    }

    public static void commit(Workspace ws, List<PreparedEvidence> prepared) {
        for (PreparedEvidence p : prepared) {
            if (!p.write) {
                continue;
            }
            if (p.copySource != null) {
                AtomicFiles.copyFile(ws.tempDir(), p.copySource, p.target);
            } else {
                AtomicFiles.writeString(ws.tempDir(), p.target, p.text);
            }
        }
    }

    /** 对持久化证据做完整复验：文件存在、非空、哈希一致、状态通过、未过期。 */
    public static EvidenceCheck checkStored(Workspace ws, Config config, Clock clock, Evidence ev) {
        if (ev == null || ev.id == null || ev.type == null || ev.status == null || ev.path == null) {
            return new EvidenceCheck(false, "invalid", "证据记录缺少必要字段");
        }
        if (!"pass".equals(ev.status)) {
            return new EvidenceCheck(false, "failed", "证据状态为 " + ev.status + "，不能作为通过依据");
        }
        if (("command".equals(ev.type) || "test".equals(ev.type))) {
            if (ev.exitCode == null || ev.exitCode != 0) {
                return new EvidenceCheck(false, "failed", "命令/测试证据退出码为 " + ev.exitCode + "，不能作为通过依据");
            }
        }
        if (ev.path.contains("\\")) {
            return new EvidenceCheck(false, "path_unsafe", "证据路径必须使用 / 分隔的相对路径：" + ev.path);
        }
        Path real;
        try {
            real = ws.resolveEvidenceSource(ev.path);
        } catch (SatException e) {
            String state = "PATH_UNSAFE".equals(e.code()) ? "path_unsafe" : "missing";
            return new EvidenceCheck(false, state, e.getMessage());
        }
        try {
            long size = Files.size(real);
            if (size <= 0) {
                return new EvidenceCheck(false, "empty", "证据文件为空：" + ev.path);
            }
            String actualSha = ResearchChecker.sha256(real);
            if (ev.sha256 == null || !ev.sha256.equalsIgnoreCase(actualSha)) {
                return new EvidenceCheck(false, "hash_mismatch", "证据文件内容与记录哈希不一致：" + ev.path);
            }
            if (ev.bytes != null && ev.bytes != size) {
                return new EvidenceCheck(false, "hash_mismatch", "证据文件大小与记录不一致：" + ev.path);
            }
        } catch (IOException e) {
            return new EvidenceCheck(false, "missing", "无法读取证据文件：" + e.getMessage());
        }
        Instant now = clock.instant();
        if (ev.observedAt == null || ev.observedAt.isBlank()) {
            return new EvidenceCheck(false, "invalid", "证据缺少 observedAt");
        }
        Instant observed;
        try {
            observed = TimeUtil.parseInstant(ev.observedAt, clock);
        } catch (IllegalArgumentException e) {
            return new EvidenceCheck(false, "invalid", "证据 observedAt 非法：" + e.getMessage());
        }
        if (observed.isAfter(now.plus(Duration.ofMinutes(5)))) {
            return new EvidenceCheck(false, "invalid", "证据 observedAt 晚于当前时间：" + ev.observedAt);
        }
        if (observed.plus(Duration.ofDays(config.rules.evidenceMaxAgeDays)).isBefore(now)) {
            return new EvidenceCheck(false, "expired",
                    "证据已过期：observedAt " + ev.observedAt + " 超过 evidenceMaxAgeDays=" + config.rules.evidenceMaxAgeDays + " 天");
        }
        if (ev.expiresAt != null && !ev.expiresAt.isBlank()) {
            Instant expires;
            try {
                expires = TimeUtil.parseInstant(ev.expiresAt, clock);
            } catch (IllegalArgumentException e) {
                return new EvidenceCheck(false, "invalid", "证据 expiresAt 非法：" + e.getMessage());
            }
            if (expires.isBefore(now)) {
                return new EvidenceCheck(false, "expired", "证据已过期：expiresAt " + ev.expiresAt);
            }
        }
        return new EvidenceCheck(true, "valid", "证据有效");
    }

    private static String text(JsonNode node, String field, String loc, boolean required) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            if (required) {
                throw invalid("EVIDENCE_FIELD_MISSING", loc + " 缺少必填字段 " + field);
            }
            return null;
        }
        if (!value.isTextual()) {
            throw invalid("EVIDENCE_FIELD_TYPE", loc + " 字段 " + field + " 必须是字符串");
        }
        String s = value.asText();
        if (required && s.isBlank()) {
            throw invalid("EVIDENCE_FIELD_MISSING", loc + " 字段 " + field + " 不能为空");
        }
        return s;
    }

    private static String optionalText(JsonNode node, String field, String loc) {
        String s = text(node, field, loc, false);
        return s == null || s.isBlank() ? null : s;
    }

    private static String optionalNonBlankText(JsonNode node, String field, String loc) {
        String s = text(node, field, loc, false);
        if (s == null) {
            return null;
        }
        if (s.isBlank()) {
            throw invalid("EVIDENCE_EMPTY", loc + " 字段 " + field + " 不能为空字符串");
        }
        return s;
    }

    private static String sanitizeFileName(String name) {
        String cleaned = name.replaceAll("[^\\p{L}\\p{N}._-]", "_");
        cleaned = cleaned.replaceAll("^[. ]+", "").replaceAll("[. ]+$", "");
        if (cleaned.isEmpty()) {
            cleaned = "evidence";
        }
        if (cleaned.length() > 48) {
            cleaned = cleaned.substring(0, 48);
        }
        return cleaned;
    }

    private static String sha256Bytes(byte[] bytes) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(digest.digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SatException invalid(String code, String message) {
        return new SatException(ExitCode.CHECK_FAILED, code, message);
    }

    private static SatException expired(String message) {
        return new SatException(ExitCode.CHECK_FAILED, "EVIDENCE_EXPIRED", message,
                "重新取得最新证据并在有效期内提交");
    }

    public static final class PreparedEvidence {
        public Evidence evidence;
        public boolean write;
        public Path copySource;
        public Path target;
        public String text;
    }

    public record EvidenceCheck(boolean usable, String state, String message) {
    }
}
