package com.seekey.seekeyagenttoolkit.check;

import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Document;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.ListBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 基于 CommonMark AST 的轻量 Markdown 结构读取工具。 */
public final class MarkdownUtil {
    private static final Parser PARSER = Parser.builder().build();

    private MarkdownUtil() {
    }

    public static Document parse(String markdown) {
        org.commonmark.node.Node parsed = PARSER.parse(markdown == null ? "" : markdown);
        if (parsed instanceof Document doc) {
            return doc;
        }
        Document empty = new Document();
        if (parsed != null) {
            for (Node child = parsed.getFirstChild(); child != null; ) {
                Node next = child.getNext();
                empty.appendChild(child);
                child = next;
            }
        }
        return empty;
    }

    public static String plainText(Node node) {
        if (node == null) {
            return "";
        }
        if (node instanceof Text text) {
            return text.getLiteral();
        }
        if (node instanceof Code code) {
            return code.getLiteral();
        }
        if (node instanceof SoftLineBreak) {
            return " ";
        }
        if (node instanceof HardLineBreak) {
            return "\n";
        }
        if (node instanceof FencedCodeBlock fenced) {
            return fenced.getLiteral() == null ? "" : fenced.getLiteral();
        }
        if (node instanceof IndentedCodeBlock indented) {
            return indented.getLiteral() == null ? "" : indented.getLiteral();
        }
        StringBuilder sb = new StringBuilder();
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            sb.append(plainText(child));
        }
        return sb.toString();
    }

    /** 用于引用校验的文本：忽略围栏/缩进代码块与 HTML 块，保留标题、段落、列表与行内代码。 */
    public static String referenceText(Node node) {
        if (node == null) {
            return "";
        }
        if (node instanceof FencedCodeBlock || node instanceof IndentedCodeBlock || node instanceof HtmlBlock) {
            return "";
        }
        if (node instanceof Text text) {
            return text.getLiteral();
        }
        if (node instanceof Code code) {
            return code.getLiteral();
        }
        if (node instanceof SoftLineBreak) {
            return " ";
        }
        if (node instanceof HardLineBreak) {
            return "\n";
        }
        StringBuilder sb = new StringBuilder();
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            String part = referenceText(child);
            if (!part.isEmpty()) {
                if (sb.length() > 0 && !part.startsWith("\n") && sb.charAt(sb.length() - 1) != '\n'
                        && sb.charAt(sb.length() - 1) != ' ') {
                    sb.append(' ');
                }
                sb.append(part);
            }
        }
        return sb.toString();
    }

    public static String rawBlock(Node node) {
        if (node instanceof FencedCodeBlock fenced) {
            return fenced.getLiteral() == null ? "" : fenced.getLiteral();
        }
        if (node instanceof IndentedCodeBlock indented) {
            return indented.getLiteral() == null ? "" : indented.getLiteral();
        }
        return plainText(node);
    }

    public static String title(Document doc) {
        for (Node child = doc.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Heading heading && heading.getLevel() == 1) {
                return plainText(heading).trim();
            }
        }
        return "";
    }

    /** 按顶层一、二级标题切分。前置元数据归入 heading="" 的 Section；三级及以下标题保留在所属节内。 */
    public static List<Section> sections(Document doc) {
        List<Section> sections = new ArrayList<>();
        Section current = new Section("", 0, new ArrayList<>());
        for (Node child = doc.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Heading heading) {
                int level = heading.getLevel();
                if (level == 1) {
                    continue;
                }
                if (level == 2) {
                    if (current != null && (current.level == 0 ? !current.nodes.isEmpty() : true)) {
                        sections.add(current);
                    }
                    current = new Section(plainText(heading).trim(), 2, new ArrayList<>());
                    continue;
                }
            }
            if (current == null) {
                current = new Section("", 0, new ArrayList<>());
            }
            current.nodes.add(child);
        }
        if (current != null && (current.nodes.isEmpty() ? current.level > 0 : true)) {
            sections.add(current);
        }
        return sections;
    }

    public static Section findSection(List<Section> sections, String... names) {
        for (Section section : sections) {
            String heading = normalizeHeading(section.heading);
            for (String name : names) {
                if (heading.equals(normalizeHeading(name))) {
                    return section;
                }
            }
        }
        return null;
    }

    private static String normalizeHeading(String heading) {
        String s = heading == null ? "" : heading.trim();
        // 允许 “1. 概览” / “一、概览” 这类编号前缀
        s = s.replaceFirst("^[0-9]+[.、)）\\s]+", "");
        s = s.replaceFirst("^[一二三四五六七八九十]+[、.．\\s]+", "");
        return s.trim();
    }

    public static String sectionText(Section section) {
        if (section == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Node node : section.nodes) {
            String part;
            if (node instanceof BulletList || node instanceof OrderedList) {
                List<String> lines = new ArrayList<>();
                collectBulletLines(bulletsFromList(node), lines);
                part = String.join("\n", lines).trim();
            } else {
                part = plainText(node).trim();
            }
            if (!part.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(part);
            }
        }
        return sb.toString();
    }

    private static List<BulletNode> bulletsFromList(Node node) {
        List<BulletNode> result = new ArrayList<>();
        if (node instanceof ListBlock block) {
            collectListItems(block, result);
        }
        return result;
    }

    private static void collectBulletLines(List<BulletNode> nodes, List<String> out) {
        for (BulletNode node : nodes) {
            if (node.text != null && !node.text.isBlank()) {
                out.add(node.text);
            }
            collectBulletLines(node.children, out);
        }
    }

    /** 收集节点下所有顶层项目符号（递归支持嵌套）。 */
    public static List<BulletNode> bullets(Node container) {
        List<BulletNode> result = new ArrayList<>();
        collectBullets(container, result);
        return result;
    }

    public static List<BulletNode> bullets(Section section) {
        List<BulletNode> result = new ArrayList<>();
        if (section == null) {
            return result;
        }
        for (Node node : section.nodes) {
            if (node instanceof BulletList || node instanceof OrderedList) {
                collectListItems((ListBlock) node, result);
            } else if (node instanceof ListItem item) {
                result.add(parseListItem(item));
            } else {
                collectBullets(node, result);
            }
        }
        return result;
    }

    private static void collectBullets(Node container, List<BulletNode> out) {
        for (Node child = container.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof BulletList || child instanceof OrderedList) {
                collectListItems((ListBlock) child, out);
            } else if (child instanceof ListItem item) {
                out.add(parseListItem(item));
            } else {
                collectBullets(child, out);
            }
        }
    }

    private static void collectListItems(ListBlock list, List<BulletNode> out) {
        for (Node item = list.getFirstChild(); item != null; item = item.getNext()) {
            if (item instanceof ListItem listItem) {
                out.add(parseListItem(listItem));
            }
        }
    }

    private static BulletNode parseListItem(ListItem item) {
        StringBuilder direct = new StringBuilder();
        List<BulletNode> children = new ArrayList<>();
        for (Node child = item.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof BulletList || child instanceof OrderedList) {
                collectListItems((ListBlock) child, children);
            } else if (child instanceof ListItem nested) {
                children.add(parseListItem(nested));
            } else {
                String text = listText(child).trim();
                if (!text.isEmpty()) {
                    if (direct.length() > 0) {
                        direct.append('\n');
                    }
                    direct.append(text);
                }
            }
        }
        return new BulletNode(direct.toString().trim(), children);
    }

    /** 列表项文本：保留软换行，便于解析“- id: ...\\n  path: ...”这类续行字段。 */
    private static String listText(Node node) {
        if (node instanceof Text text) {
            return text.getLiteral();
        }
        if (node instanceof Code code) {
            return code.getLiteral();
        }
        if (node instanceof SoftLineBreak || node instanceof HardLineBreak) {
            return "\n";
        }
        StringBuilder sb = new StringBuilder();
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            sb.append(listText(child));
        }
        return sb.toString();
    }

    /** 解析“键: 值”或“键：值”列表；重复键记录在 duplicates 供校验器报错。 */
    public static KeyValues keyValues(List<BulletNode> bullets) {
        KeyValues kv = new KeyValues();
        for (BulletNode bullet : bullets) {
            String[] pair = splitKeyValue(bullet.text);
            if (pair == null) {
                kv.other.add(bullet.text);
                continue;
            }
            if (kv.values.containsKey(pair[0])) {
                kv.duplicates.add(pair[0]);
            }
            kv.values.put(pair[0], pair[1]);
        }
        return kv;
    }

    public static String[] splitKeyValue(String text) {
        if (text == null) {
            return null;
        }
        int ascii = text.indexOf(':');
        int cjk = text.indexOf('：');
        int idx;
        if (ascii < 0) {
            idx = cjk;
        } else if (cjk < 0) {
            idx = ascii;
        } else {
            idx = Math.min(ascii, cjk);
        }
        if (idx <= 0) {
            return null;
        }
        String key = text.substring(0, idx).trim();
        String value = text.substring(idx + 1).trim();
        // 去掉外层反引号（CommonMark 已将行内代码转为 Code 节点，这里兜底纯文本）
        if (value.length() >= 2 && value.startsWith("`") && value.endsWith("`")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return new String[]{key, value};
    }

    public static final class Section {
        public final String heading;
        public final int level;
        public final List<Node> nodes;

        public Section(String heading, int level, List<Node> nodes) {
            this.heading = heading;
            this.level = level;
            this.nodes = nodes;
        }
    }

    public static final class BulletNode {
        public final String text;
        public final List<BulletNode> children;

        public BulletNode(String text, List<BulletNode> children) {
            this.text = text;
            this.children = children;
        }
    }

    public static final class KeyValues {
        public final Map<String, String> values = new LinkedHashMap<>();
        public final List<String> duplicates = new ArrayList<>();
        public final List<String> other = new ArrayList<>();

        public String get(String... keys) {
            for (String key : keys) {
                if (values.containsKey(key)) {
                    return values.get(key);
                }
            }
            return null;
        }

        public boolean has(String... keys) {
            return get(keys) != null;
        }
    }
}
