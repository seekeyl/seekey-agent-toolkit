package com.seekey.seekeyagenttoolkit.core;

/** 可预期的 SAT 错误，携带稳定错误码、退出码与修复提示。 */
public class SatException extends RuntimeException {
    private final int exitCode;
    private final String code;
    private final String hint;

    public SatException(int exitCode, String code, String message) {
        this(exitCode, code, message, null);
    }

    public SatException(int exitCode, String code, String message, String hint) {
        super(message);
        this.exitCode = exitCode;
        this.code = code;
        this.hint = hint;
    }

    public int exitCode() {
        return exitCode;
    }

    public String code() {
        return code;
    }

    public String hint() {
        return hint;
    }
}
