package com.seekey.seekeyagenttoolkit.core;

/**
 * SAT 统一退出码。
 *
 * <p>0 成功/通过；1 校验或门禁未通过；2 用法或配置错误；3 状态前置条件不满足或等待人工；4 内部错误。
 */
public final class ExitCode {
    public static final int OK = 0;
    public static final int CHECK_FAILED = 1;
    public static final int USAGE_CONFIG = 2;
    public static final int STATE = 3;
    public static final int INTERNAL = 4;

    private ExitCode() {
    }
}
