package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns Markdown into HTML for the preview of the Markdown editor.
 * <p>
 * Covers the usual (GitHub flavoured) syntax: headings (# and underlined), paragraphs
 * and line breaks, bold, italic, strikethrough, inline code, fenced code blocks,
 * block quotes, bullet, numbered and task lists (nested by indentation), tables,
 * horizontal rules, links, images and bare URLs. Raw HTML is shown as text.
 */
public final class Markdown {

    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})\\s*([^`\\s]*).*$");
    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})(?:\\s+(.*?))?\\s*(?:\\s#+\\s*)?$");
    private static final Pattern RULE = Pattern.compile("^ {0,3}([-*_])(?:\\s*\\1){2,}\\s*$");
    private static final Pattern QUOTE = Pattern.compile("^ {0,3}> ?(.*)$");
    private static final Pattern ITEM = Pattern.compile("^(\\s*)([-*+]|\\d{1,9}[.)])(?:\\s+(.*)|\\s*)$");
    private static final Pattern TABLE_RULE = Pattern.compile("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$");
    private static final Pattern SETEXT = Pattern.compile("^ {0,3}(=+|-+)\\s*$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])\\]\\s+(.*)$", Pattern.DOTALL);

    private Markdown() {
    }

    /** The HTML body for the given Markdown. */
    public static String toHtml(String markdown) {
        List<String> lines = new ArrayList<>(List.of((markdown == null ? "" : markdown).replace("\t", "    ").split("\\r?\\n|\\r", -1)));
        StringBuilder html = new StringBuilder();
        blocks(lines, html);
        return html.toString();
    }

    /** A full HTML page (with a light style) showing the Markdown, for the preview. */
    public static String page(String markdown) {
        return """
                <!DOCTYPE html><html><head><meta charset="utf-8"><style>
                body{font-family:-apple-system,"Segoe UI",Helvetica,Arial,sans-serif;font-size:14px;line-height:1.5;color:#24292f;margin:12px 16px;word-wrap:break-word}
                h1,h2{border-bottom:1px solid #d8dee4;padding-bottom:.3em}h1{font-size:1.8em}h2{font-size:1.4em}h3{font-size:1.2em}
                code{font-family:Menlo,Consolas,monospace;font-size:90%;background:#eff1f3;padding:.15em .35em;border-radius:4px}
                pre{background:#f6f8fa;padding:10px 12px;border-radius:6px;overflow:auto}pre code{background:none;padding:0}
                blockquote{margin:0;padding:0 1em;color:#57606a;border-left:4px solid #d0d7de}
                table{border-collapse:collapse}th,td{border:1px solid #d0d7de;padding:4px 10px}th{background:#f6f8fa}
                hr{border:0;border-top:2px solid #d8dee4}img{max-width:100%}a{color:#0969da}
                li.task{list-style:none}li.task input{margin:0 .4em 0 -1.3em}
                </style></head><body>""" + toHtml(markdown) + "</body></html>";
    }

    /**
     * A full HTML page showing the Markdown in the look of {@link PatternOverview}'s, in light or
     * dark colours, under a title (empty: none).
     */
    static String page(String markdown, String title, boolean dark) {
        String muted = dark ? "#a8a8a8" : "#59636e";
        String line = dark ? "#5a5a5a" : "#d0d7de";
        String soft = dark ? "#3a3a3a" : "#f3f4f6";
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
                + "body{font-family:-apple-system,\"Segoe UI\",Helvetica,Arial,sans-serif;font-size:13px;line-height:1.5;margin:10px 14px;word-wrap:break-word;"
                + (dark ? "color:#e6e6e6;background:#2b2b2b}" : "color:#24292f;background:#fff}")
                + ".title{font-size:15px;font-weight:600;line-height:1.4;margin-bottom:8px}p,ul,ol,pre,table,blockquote{margin:0 0 9px}ul,ol{padding-left:22px}li{margin:2px 0}"
                + "h1,h2,h3,h4,h5,h6{font-size:13px;font-weight:600;margin:14px 0 5px}h1{font-size:15px}h2{font-size:14px}"
                + "code{font-family:Menlo,Consolas,monospace;font-size:12px;padding:1px 6px;border-radius:5px;" + (dark ? "background:#085041;color:#c9f2e4}" : "background:#e1f5ee;color:#085041}")
                + "pre{background:" + soft + ";padding:8px 10px;border-radius:8px;overflow:auto}pre code{background:none;color:inherit;padding:0}"
                + "blockquote{padding:0 0 0 10px;border-left:3px solid " + line + ";color:" + muted + "}em{color:" + muted + "}"
                + "table{border-collapse:collapse}th,td{border:1px solid " + line + ";padding:3px 9px;text-align:left}th{background:" + soft + ";font-weight:600}"
                + "hr{border:0;border-top:1px solid " + line + ";margin:12px 0}img{max-width:100%}a{color:" + (dark ? "#b3adf5" : "#534ab7") + "}"
                + "li.task{list-style:none}li.task input{margin:0 .4em 0 -1.3em}</style></head><body>"
                + (title.isEmpty() ? "" : "<div class=\"title\">" + escape(title) + "</div>") + toHtml(markdown) + "</body></html>";
    }

    // --- Blocks ---

    private static void blocks(List<String> lines, StringBuilder html) {
        int i = 0;
        while(i < lines.size()) {
            String line = lines.get(i);
            if(line.isBlank()) {
                i++;
                continue;
            }
            Matcher m;
            if((m = FENCE.matcher(line)).matches()) {
                String fence = m.group(1);
                String language = m.group(2);
                StringBuilder code = new StringBuilder();
                i++;
                while(i < lines.size() && !isClosingFence(lines.get(i), fence)) {
                    code.append(lines.get(i)).append('\n');
                    i++;
                }
                i++; // the closing fence (or the end)
                html.append("<pre><code").append(language.isEmpty() ? "" : " class=\"language-" + escape(language) + "\"")
                        .append('>').append(escape(code.toString())).append("</code></pre>\n");
                continue;
            }
            if((m = HEADING.matcher(line)).matches()) {
                int level = m.group(1).length();
                html.append("<h").append(level).append('>').append(inline(m.group(2) == null ? "" : m.group(2)))
                        .append("</h").append(level).append(">\n");
                i++;
                continue;
            }
            if(RULE.matcher(line).matches()) {
                html.append("<hr>\n");
                i++;
                continue;
            }
            if(QUOTE.matcher(line).matches()) {
                List<String> quoted = new ArrayList<>();
                while(i < lines.size() && !lines.get(i).isBlank()) {
                    Matcher q = QUOTE.matcher(lines.get(i));
                    quoted.add(q.matches() ? q.group(1) : lines.get(i)); // lazy continuation
                    i++;
                }
                html.append("<blockquote>\n");
                blocks(quoted, html);
                html.append("</blockquote>\n");
                continue;
            }
            if(ITEM.matcher(line).matches() && !RULE.matcher(line).matches()) {
                i = list(lines, i, html);
                continue;
            }
            if(line.contains("|") && i + 1 < lines.size() && TABLE_RULE.matcher(lines.get(i + 1)).matches()
                    && lines.get(i + 1).contains("-")) {
                i = table(lines, i, html);
                continue;
            }

            // Paragraph, until a blank line or another block (an underline makes it a heading)
            List<String> text = new ArrayList<>();
            int heading = 0;
            while(i < lines.size() && !lines.get(i).isBlank()) {
                String next = lines.get(i);
                if(!text.isEmpty()) {
                    Matcher setext = SETEXT.matcher(next);
                    if(setext.matches()) {
                        heading = setext.group(1).startsWith("=") ? 1 : 2;
                        i++;
                        break;
                    }
                    if(startsBlock(next)) {
                        break;
                    }
                }
                text.add(next);
                i++;
            }
            if(heading > 0) {
                html.append("<h").append(heading).append('>').append(inline(String.join(" ", text).strip()))
                        .append("</h").append(heading).append(">\n");
            }
            else {
                html.append("<p>").append(paragraph(text)).append("</p>\n");
            }
        }
    }

    private static boolean isClosingFence(String line, String fence) {
        String stripped = line.strip();
        return stripped.length() >= fence.length() && stripped.chars().allMatch(c -> c == fence.charAt(0));
    }

    private static boolean startsBlock(String line) {
        return FENCE.matcher(line).matches() || HEADING.matcher(line).matches() || RULE.matcher(line).matches()
                || QUOTE.matcher(line).matches() || ITEM.matcher(line).matches();
    }

    /** The lines of a paragraph: two trailing spaces or a backslash make a line break. */
    private static String paragraph(List<String> lines) {
        StringBuilder html = new StringBuilder();
        for(int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            boolean last = i == lines.size() - 1;
            boolean hardBreak = !last && (lines.get(i).endsWith("  ") || line.endsWith("\\"));
            if(hardBreak && line.endsWith("\\")) {
                line = line.substring(0, line.length() - 1);
            }
            html.append(inline(line));
            if(!last) {
                html.append(hardBreak ? "<br>\n" : "\n");
            }
        }
        return html.toString();
    }

    private static int indent(String line) {
        int n = 0;
        while(n < line.length() && line.charAt(n) == ' ') {
            n++;
        }
        return n;
    }

    /** A list starting at line {@code start}; returns the first line after it. */
    private static int list(List<String> lines, int start, StringBuilder html) {
        Matcher first = ITEM.matcher(lines.get(start));
        first.matches();
        int base = first.group(1).length();
        boolean ordered = Character.isDigit(first.group(2).charAt(0));

        List<List<String>> items = new ArrayList<>();
        boolean loose = false;
        int i = start;
        while(i < lines.size()) {
            String line = lines.get(i);
            Matcher m = ITEM.matcher(line);
            boolean isItem = m.matches() && !RULE.matcher(line).matches();
            if(isItem && m.group(1).length() <= base + 1) {
                if(Character.isDigit(m.group(2).charAt(0)) != ordered) {
                    break; // another kind of list starts
                }
                List<String> item = new ArrayList<>();
                item.add(m.group(3) == null ? "" : m.group(3));
                items.add(item);
                i++;
                continue;
            }
            if(line.isBlank()) {
                // The list goes on if the next text is indented or is another item
                int next = i + 1;
                while(next < lines.size() && lines.get(next).isBlank()) {
                    next++;
                }
                if(next < lines.size() && (indent(lines.get(next)) > base
                        || (ITEM.matcher(lines.get(next)).matches() && indent(lines.get(next)) <= base + 1))) {
                    if(indent(lines.get(next)) <= base + 1) {
                        loose = true; // a blank line between items
                    }
                    items.get(items.size() - 1).add("");
                    i++;
                    continue;
                }
                break;
            }
            if(indent(line) > base) {
                items.get(items.size() - 1).add(line.substring(Math.min(indent(line), base + 2)));
                i++;
                continue;
            }
            if(startsBlock(line)) {
                break;
            }
            items.get(items.size() - 1).add(line); // lazy continuation of the item's text
            i++;
        }

        String number = first.group(2).replaceAll("\\D", "");
        html.append(ordered ? (number.equals("1") ? "<ol>\n" : "<ol start=\"" + Integer.parseInt(number) + "\">\n") : "<ul>\n");
        for(List<String> item : items) {
            while(!item.isEmpty() && item.get(item.size() - 1).isBlank()) {
                item.remove(item.size() - 1);
            }
            String text = String.join("\n", item);
            Matcher task = TASK.matcher(text);
            String checkbox = "";
            if(task.matches()) {
                checkbox = "<input type=\"checkbox\" disabled" + (task.group(1).isBlank() ? "" : " checked") + "> ";
                text = task.group(2);
            }
            html.append(checkbox.isEmpty() ? "<li>" : "<li class=\"task\">").append(checkbox);
            StringBuilder content = new StringBuilder();
            blocks(new ArrayList<>(List.of(text.split("\n", -1))), content);
            String body = content.toString().strip();
            if(!loose) {
                // Tight list: the item's first paragraph has no <p>
                body = body.replaceFirst("^<p>(.*?)</p>", "$1");
                body = body.replaceAll("(?s)<p>(.*?)</p>", "$1");
            }
            html.append(body).append("</li>\n");
        }
        html.append(ordered ? "</ol>\n" : "</ul>\n");
        return i;
    }

    /** A table starting at line {@code start} (header, then the --- line); returns the first line after it. */
    private static int table(List<String> lines, int start, StringBuilder html) {
        List<String> header = cells(lines.get(start));
        List<String> rule = cells(lines.get(start + 1));
        List<String> align = new ArrayList<>();
        for(String r : rule) {
            String c = r.strip();
            align.add(c.startsWith(":") && c.endsWith(":") ? "center" : c.endsWith(":") ? "right" : c.startsWith(":") ? "left" : null);
        }
        html.append("<table>\n<thead><tr>");
        for(int c = 0; c < header.size(); c++) {
            html.append(cell("th", header.get(c), c < align.size() ? align.get(c) : null));
        }
        html.append("</tr></thead>\n<tbody>\n");
        int i = start + 2;
        while(i < lines.size() && !lines.get(i).isBlank() && lines.get(i).contains("|")) {
            List<String> row = cells(lines.get(i));
            html.append("<tr>");
            for(int c = 0; c < header.size(); c++) {
                html.append(cell("td", c < row.size() ? row.get(c) : "", c < align.size() ? align.get(c) : null));
            }
            html.append("</tr>\n");
            i++;
        }
        html.append("</tbody>\n</table>\n");
        return i;
    }

    private static String cell(String tag, String text, String align) {
        return "<" + tag + (align == null ? "" : " style=\"text-align:" + align + "\"") + ">" + inline(text.strip()) + "</" + tag + ">";
    }

    /** The cells of a table row; "\|" is a | inside a cell. */
    private static List<String> cells(String line) {
        String row = line.strip();
        if(row.startsWith("|")) {
            row = row.substring(1);
        }
        if(row.endsWith("|") && !row.endsWith("\\|")) {
            row = row.substring(0, row.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        for(int i = 0; i < row.length(); i++) {
            char ch = row.charAt(i);
            if(ch == '\\' && i + 1 < row.length() && row.charAt(i + 1) == '|') {
                cell.append("\\|");
                i++;
            }
            else if(ch == '|') {
                cells.add(cell.toString());
                cell.setLength(0);
            }
            else {
                cell.append(ch);
            }
        }
        cells.add(cell.toString());
        return cells;
    }

    // --- Inline ---

    private static final Pattern ESCAPED = Pattern.compile("\\\\([\\\\`*_{}\\[\\]()#+\\-.!|~>])");
    private static final Pattern CODE = Pattern.compile("(`+)(.+?)\\1");
    private static final Pattern AUTOLINK = Pattern.compile("<(https?://[^\\s>]+|mailto:[^\\s>]+)>");
    private static final Pattern IMAGE = Pattern.compile("!\\[([^\\]]*)\\]\\(\\s*([^)\\s]+)(?:\\s+\"([^\"]*)\")?\\s*\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)\\]\\(\\s*([^)\\s]*)(?:\\s+\"([^\"]*)\")?\\s*\\)");
    private static final Pattern URL = Pattern.compile("(?<![\"'=\\w])(https?://[^\\s<\u0000]*[^\\s<\u0000.,;:!?)\\]'\"])");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*|(?<![\\w])__(?=\\S)(.+?)(?<=\\S)__(?![\\w])");
    private static final Pattern ITALIC = Pattern.compile("\\*(?=[^\\s*])(.+?)(?<=[^\\s*])\\*|(?<![\\w])_(?=[^\\s_])(.+?)(?<=[^\\s_])_(?![\\w])");
    private static final Pattern STRIKE = Pattern.compile("~~(?=\\S)(.+?)(?<=\\S)~~");
    private static final Pattern HOLDER = Pattern.compile("\u0000(\\d+)\u0000");

    /** The HTML for one line or cell of text. */
    static String inline(String text) {
        List<String> held = new ArrayList<>();
        String s = text;
        s = hold(s, ESCAPED, m -> escape(m.group(1)), held);
        s = hold(s, CODE, m -> "<code>" + escape(m.group(2).strip()) + "</code>", held);
        s = hold(s, AUTOLINK, m -> "<a href=\"" + escape(m.group(1)) + "\">" + escape(m.group(1).replaceFirst("^mailto:", "")) + "</a>", held);
        s = hold(s, IMAGE, m -> "<img src=\"" + escape(m.group(2)) + "\" alt=\"" + escape(m.group(1)) + "\""
                + (m.group(3) == null ? "" : " title=\"" + escape(m.group(3)) + "\"") + ">", held);
        // A link's text keeps its formatting: only the tags are held
        Matcher link = LINK.matcher(s);
        StringBuilder out = new StringBuilder();
        while(link.find()) {
            String open = "<a href=\"" + escape(link.group(2)) + "\"" + (link.group(3) == null ? "" : " title=\"" + escape(link.group(3)) + "\"") + ">";
            link.appendReplacement(out, Matcher.quoteReplacement(holder(open, held) + link.group(1) + holder("</a>", held)));
        }
        link.appendTail(out);
        s = out.toString();
        s = hold(s, URL, m -> "<a href=\"" + escape(m.group(1)) + "\">" + escape(m.group(1)) + "</a>", held);

        s = escape(s);
        s = BOLD.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<strong>" + (m.group(1) != null ? m.group(1) : m.group(2)) + "</strong>"));
        s = ITALIC.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<em>" + (m.group(1) != null ? m.group(1) : m.group(2)) + "</em>"));
        s = STRIKE.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<del>" + m.group(1) + "</del>"));

        // Put the held pieces back (a link's text may hold others)
        for(int pass = 0; pass < 5 && s.indexOf('\u0000') >= 0; pass++) {
            s = HOLDER.matcher(s).replaceAll(m -> Matcher.quoteReplacement(held.get(Integer.parseInt(m.group(1)))));
        }
        return s;
    }

    private static String hold(String s, Pattern pattern, java.util.function.Function<Matcher, String> html, List<String> held) {
        Matcher m = pattern.matcher(s);
        StringBuilder out = new StringBuilder();
        while(m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(holder(html.apply(m), held)));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String holder(String html, List<String> held) {
        held.add(html);
        return "\u0000" + (held.size() - 1) + "\u0000";
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
