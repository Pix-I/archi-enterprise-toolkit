package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.pixlabs.archi.enterprisetoolkit.Placeholders;
import com.pixlabs.archi.enterprisetoolkit.model.BrokenRulesDialog;

/**
 * A layout of Copy to clipboard: config/visuals/word-templates/&lt;diagram type&gt;.md, or Default.md for
 * the views without a type or whose type has no file. Read from the config folder the plugin was
 * built from each time, so a change needs no rebuild; else the copies built into the plugin.
 * <p>
 * It is written in Markdown (headings, paragraphs, "-" lists and tables) with the placeholders
 * {view.X}, {element.X} and {relationship.X}, X being name, cleanName, type, documentation, id
 * (source and target for a relationship) or a property; {rule.X} for the validation rules the view
 * breaks, X being one of {@link BrokenRulesDialog#FIELDS}; and {view.image}, alone on its line. A
 * table row with {element.X}, {relationship.X} or {rule.X} is repeated for each one of the view.
 */
final class WordTemplate {

    /** A mistake in a template, to show to the user. */
    static final class TemplateException extends IOException {
        private static final long serialVersionUID = 1L;

        TemplateException(String message) {
            super(message);
        }
    }

    /** A view, element or relationship: its built-in fields (keys in lower case) and its properties (key, value). */
    record Item(Map<String, String> fields, List<String[]> properties) {

        /** A field, or the property of that name (its values separated by commas); "" when there is none. */
        String value(String key) {
            String lower = key.toLowerCase(Locale.ROOT);
            if(fields.containsKey(lower)) {
                return fields.get(lower);
            }
            String wanted = lower.startsWith(PROPERTIES) ? key.substring(PROPERTIES.length()).strip() : key;
            Set<String> values = new LinkedHashSet<>();
            for(String[] property : properties) {
                if(property[0] != null && wanted.equalsIgnoreCase(property[0].strip()) && property[1] != null && !property[1].isBlank()) {
                    values.add(property[1].strip());
                }
            }
            return String.join(", ", values);
        }
    }

    /**
     * What a template is filled with. The broken rules and the picture (null when there is none) are
     * only looked for when the template shows them.
     */
    record Content(Item view, List<Item> elements, List<Item> relationships, Supplier<List<Item>> rules, Supplier<WordSection.Picture> picture) {
    }

    private static final String FOLDER = "word-templates";
    private static final String DEFAULT = "Default";
    private static final String PROPERTIES = "properties.";

    private static final String VIEW = "view";
    private static final String ELEMENT = "element";
    private static final String RELATIONSHIP = "relationship";
    private static final String RULE = "rule";
    private static final String IMAGE = "view.image";

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*?)(?:\\s+#+)?$");
    private static final Pattern BULLET = Pattern.compile("^[-*+]\\s+(.*)$");
    private static final Pattern TABLE_RULE = Pattern.compile("^\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?$");
    private static final Pattern IMAGE_LINE = Pattern.compile("^\\{\\s*view\\.image\\s*\\}$", Pattern.CASE_INSENSITIVE);

    /** A table's cell: "\|" is a | in it, and so is a | in a placeholder's regex. */
    private static final Pattern CELL = Pattern.compile("(?:\\\\\\||\\{[^{}|:]+:/.*?/\\}|[^|])*+");

    private final String name;
    private final List<String> lines;

    /** @throws TemplateException when a placeholder is unknown or misplaced */
    WordTemplate(String name, String text) throws TemplateException {
        this.name = name;
        this.lines = text.replace("\uFEFF", "").lines().map(String::strip).toList();
        check();
    }

    // ---------------------------------------------------------------- finding

    /** The template of a diagram type (null for a view without one). */
    static WordTemplate forType(String type) throws IOException {
        Path folder = folder();
        List<String> names = type == null ? List.of(DEFAULT) : List.of(type.strip().replaceAll("[\\\\/:*?\"<>|]+", "_"), DEFAULT);
        for(String wanted : names) {
            String file = wanted + ".md";
            if(folder != null) {
                try(Stream<Path> files = Files.list(folder)) {
                    Path found = files.filter(path -> file.equalsIgnoreCase(path.getFileName().toString())).findFirst().orElse(null);
                    if(found != null) {
                        return new WordTemplate(found.toString(), Files.readString(found));
                    }
                }
            }
            else {
                URL found = builtIn(file);
                if(found != null) {
                    try(InputStream in = found.openStream()) {
                        return new WordTemplate(file, new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
        throw new TemplateException("There is no " + DEFAULT + ".md in " + (folder == null ? "the plugin's " + FOLDER : folder) + ".");
    }

    /** The templates' folder in the config folder of the build, or null when it isn't on this computer. */
    private static Path folder() {
        try(InputStream in = WordTemplate.class.getResourceAsStream("/config-folder.txt")) {
            String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            if(text.isEmpty() || text.contains("${")) {
                return null;
            }
            Path folder = Path.of(text, "visuals", FOLDER);
            return Files.isDirectory(folder) ? folder : null;
        }
        catch(IOException | InvalidPathException ex) {
            return null;
        }
    }

    private static URL builtIn(String file) {
        Bundle bundle = FrameworkUtil.getBundle(WordTemplate.class);
        Enumeration<URL> entries = bundle == null ? null : bundle.findEntries(FOLDER, "*.md", false);
        while(entries != null && entries.hasMoreElements()) {
            URL entry = entries.nextElement();
            String path = URLDecoder.decode(entry.getPath().replace("+", "%2B"), StandardCharsets.UTF_8);
            if(file.equalsIgnoreCase(path.substring(path.lastIndexOf('/') + 1))) {
                return entry;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- checking

    /** Every placeholder must be known, and be where it can be filled, even when the view would leave its row out. */
    private void check() throws TemplateException {
        for(int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if(IMAGE_LINE.matcher(line).matches()) {
                continue;
            }
            boolean table = isTable(i);
            if(!table) {
                scope(line, false);
                continue;
            }
            int columns = cells(line).size();
            scope(line, false);
            for(i += 2; i < lines.size() && lines.get(i).contains("|"); i++) {
                scope(lines.get(i), true);
                if(cells(lines.get(i)).size() > columns) {
                    throw new TemplateException("In " + name + ", this table row has more cells than the table has columns:\n" + lines.get(i));
                }
            }
            i--;
        }
    }

    /** What the text's placeholders are about: ELEMENT, RELATIONSHIP or RULE (in a table row only), else VIEW. */
    private String scope(String text, boolean row) throws TemplateException {
        List<String> keys = new ArrayList<>();
        Placeholders.fill(text, '{', '}', key -> {
            keys.add(key);
            return "";
        }, null, null);
        String scope = VIEW;
        for(String key : keys) {
            String owner = owner(key);
            if(owner == null || key.substring(owner.length() + 1).isBlank()) {
                throw new TemplateException("In " + name + ", the placeholder {" + key + "} is unknown. Placeholders start with view., element., relationship. or rule., such as {element.Status}.");
            }
            if(owner.equals(RULE) && !BrokenRulesDialog.FIELDS.contains(key.substring(owner.length() + 1).strip().toLowerCase(Locale.ROOT))) {
                throw new TemplateException("In " + name + ", the placeholder {" + key + "} is unknown. A rule has: "
                        + String.join(", ", BrokenRulesDialog.FIELDS.stream().sorted().toList()) + ".");
            }
            if(IMAGE.equalsIgnoreCase(key)) {
                throw new TemplateException("In " + name + ", {" + key + "} must be alone on its line.");
            }
            if(!owner.equals(VIEW)) {
                if(!row) {
                    throw new TemplateException("In " + name + ", {" + key + "} can only be in a row of a table, below its titles: the row is repeated for each " + (owner.equals(RULE) ? "broken rule" : owner) + ".");
                }
                if(!scope.equals(VIEW) && !scope.equals(owner)) {
                    throw new TemplateException("In " + name + ", a table row can only have one of {element...}, {relationship...} and {rule...}:\n" + text);
                }
                scope = owner;
            }
        }
        return scope;
    }

    private static String owner(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return Stream.of(VIEW, ELEMENT, RELATIONSHIP, RULE).filter(owner -> lower.startsWith(owner + ".")).findFirst().orElse(null);
    }

    // ---------------------------------------------------------------- filling

    /** The section for one view. */
    List<WordSection.Block> fill(Content content) throws TemplateException {
        Function<String, String> view = values(content.view(), null);
        List<WordSection.Block> blocks = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        for(int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            Matcher heading = HEADING.matcher(line);
            Matcher bullet = BULLET.matcher(line);
            boolean image = IMAGE_LINE.matcher(line).matches();
            boolean table = isTable(i);
            if(!line.isEmpty() && !image && !table && !heading.matches() && !bullet.matches()) {
                paragraph.append(paragraph.isEmpty() ? "" : " ").append(line); // as in Markdown, lines that follow are one paragraph
                continue;
            }
            endParagraph(paragraph, view, blocks);
            if(image) {
                WordSection.Picture picture = content.picture().get();
                if(picture != null) {
                    blocks.add(picture);
                }
            }
            else if(table) {
                i = table(i, content, view, blocks);
            }
            else if(heading.matches()) {
                blocks.add(new WordSection.Heading(heading.group(1).length(), fill(heading.group(2), view)));
            }
            else if(bullet.matches()) {
                add(new WordSection.Paragraph(fill(bullet.group(1), view), true), blocks);
            }
        }
        endParagraph(paragraph, view, blocks);
        return blocks;
    }

    private void endParagraph(StringBuilder paragraph, Function<String, String> view, List<WordSection.Block> blocks) throws TemplateException {
        if(!paragraph.isEmpty()) {
            add(new WordSection.Paragraph(fill(paragraph.toString(), view), false), blocks);
            paragraph.setLength(0);
        }
    }

    private static void add(WordSection.Paragraph paragraph, List<WordSection.Block> blocks) {
        if(!paragraph.text().isBlank()) {
            blocks.add(paragraph);
        }
    }

    /** Adds the table starting at the line, and returns its last line. With nothing to list, it is left out with its heading. */
    private int table(int start, Content content, Function<String, String> view, List<WordSection.Block> blocks) throws TemplateException {
        List<String> titles = new ArrayList<>();
        for(String title : cells(lines.get(start))) {
            titles.add(fill(title, view));
        }
        List<List<String>> rows = new ArrayList<>();
        boolean repeated = false;
        int i = start + 2;
        for(; i < lines.size() && lines.get(i).contains("|"); i++) {
            List<String> cells = cells(lines.get(i));
            String scope = scope(lines.get(i), true);
            if(scope.equals(VIEW)) {
                rows.add(row(cells, titles.size(), view));
                continue;
            }
            repeated = true;
            List<Item> items = switch(scope) {
                case ELEMENT -> content.elements();
                case RELATIONSHIP -> content.relationships();
                default -> content.rules().get();
            };
            for(Item item : items) {
                rows.add(row(cells, titles.size(), values(content.view(), item)));
            }
        }
        if(!rows.isEmpty() || !repeated) {
            blocks.add(new WordSection.Table(titles, rows));
        }
        else if(!blocks.isEmpty() && blocks.get(blocks.size() - 1) instanceof WordSection.Heading) {
            blocks.remove(blocks.size() - 1);
        }
        return i - 1;
    }

    private List<String> row(List<String> cells, int columns, Function<String, String> values) throws TemplateException {
        List<String> row = new ArrayList<>();
        for(int i = 0; i < columns; i++) {
            row.add(i < cells.size() ? fill(cells.get(i), values) : "");
        }
        return row;
    }

    /** The value of {view.X}, and of {element.X}, {relationship.X} or {rule.X} for the row's item. */
    private static Function<String, String> values(Item view, Item item) {
        return key -> {
            String owner = owner(key);
            return (owner.equals(VIEW) ? view : item).value(key.substring(owner.length() + 1).strip());
        };
    }

    private String fill(String text, Function<String, String> values) throws TemplateException {
        List<String> errors = new ArrayList<>();
        String filled = Placeholders.fill(text, '{', '}', values, null, errors);
        if(!errors.isEmpty()) {
            throw new TemplateException("In " + name + ", " + errors.get(0));
        }
        return filled;
    }

    // ---------------------------------------------------------------- tables

    /** Whether a table starts at the line: its titles, then a line of dashes. */
    private boolean isTable(int i) {
        return lines.get(i).contains("|") && i + 1 < lines.size() && lines.get(i + 1).contains("|") && TABLE_RULE.matcher(lines.get(i + 1)).matches();
    }

    private static List<String> cells(String line) {
        List<String> cells = new ArrayList<>();
        Matcher matcher = CELL.matcher(line);
        int at = line.startsWith("|") ? 1 : 0;
        while(at <= line.length() && matcher.find(at)) {
            cells.add(matcher.group().strip().replace("\\|", "|"));
            at = matcher.end() + 1;
        }
        if(line.endsWith("|") && cells.size() > 1 && cells.get(cells.size() - 1).isEmpty()) {
            cells.remove(cells.size() - 1);
        }
        return cells;
    }
}
