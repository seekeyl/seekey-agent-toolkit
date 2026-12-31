package com.seekey.seekeyagenttoolkit.core;

import java.util.Locale;

/** 任务分级 L1-L5。 */
public enum Level {
    L1(1),
    L2(2),
    L3(3),
    L4(4),
    L5(5);

    private final int rank;

    Level(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    public boolean atLeast(Level other) {
        return this.rank >= other.rank;
    }

    public static Level parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("级别不能为空，应为 L1-L5");
        }
        try {
            return Level.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("非法级别「" + raw + "」，应为 L1-L5");
        }
    }
}
