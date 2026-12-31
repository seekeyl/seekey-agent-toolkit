package com.seekey.seekeyagenttoolkit.core;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

/** ISO-8601 时间解析与格式化，便于测试注入固定时钟。 */
public final class TimeUtil {
    private TimeUtil() {
    }

    public static String nowIso(Clock clock) {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock);
    }

    /** 支持带偏移时间、本地日期时间（按系统/注入时区）与纯日期（当日 00:00）。 */
    public static Instant parseInstant(String raw, Clock clock) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("时间为空");
        }
        String value = raw.trim();
        try {
            return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant();
        } catch (DateTimeParseException ignored) {
            // try next
        }
        try {
            ZoneId zone = clock.getZone();
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME).atZone(zone).toInstant();
        } catch (DateTimeParseException ignored) {
            // try next
        }
        try {
            ZoneId zone = clock.getZone();
            return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay(zone).toInstant();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("时间格式非法（需 ISO-8601）：" + raw);
        }
    }

    public static LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("日期为空");
        }
        try {
            return LocalDate.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("日期格式非法（需 YYYY-MM-DD）：" + raw);
        }
    }

    public static String formatInstant(Instant instant, Clock clock) {
        return OffsetDateTime.ofInstant(instant, clock.getZone()).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public static boolean after(Instant a, Instant b) {
        return a.isAfter(b);
    }
}
