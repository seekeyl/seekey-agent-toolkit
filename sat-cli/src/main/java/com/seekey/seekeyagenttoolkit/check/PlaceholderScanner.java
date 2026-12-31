package com.seekey.seekeyagenttoolkit.check;

import com.seekey.seekeyagenttoolkit.core.CheckReport;
import com.seekey.seekeyagenttoolkit.core.Config;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 按配置的占位符正则扫描文档，命中即报错（避免把未完成模板当作有效文档）。 */
public final class PlaceholderScanner {
    private PlaceholderScanner() {
    }

    public static boolean containsPlaceholder(String text, Config config) {
        if (text == null) {
            return false;
        }
        for (String regex : config.rules.placeholders) {
            if (Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    public static void scan(CheckReport report, String path, String content, Config config) {
        if (content == null) {
            return;
        }
        List<String> patterns = config.rules.placeholders;
        for (String regex : patterns) {
            Pattern pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            Matcher matcher = pattern.matcher(content);
            Set<String> seen = new LinkedHashSet<>();
            int count = 0;
            while (matcher.find() && count < 20) {
                String hit = matcher.group();
                int line = lineOf(content, matcher.start());
                String key = line + ":" + hit;
                if (seen.add(key)) {
                    report.error("PLACEHOLDER", path + ":" + line,
                            "发现未替换的占位符「" + hit + "」（匹配规则 " + regex + "）",
                            "按模板填写真实内容后重新运行检查");
                    count++;
                }
            }
        }
    }

    private static int lineOf(String content, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }
}
