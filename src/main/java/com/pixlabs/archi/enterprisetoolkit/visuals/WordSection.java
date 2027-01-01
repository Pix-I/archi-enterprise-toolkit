package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.List;

/**
 * Writes the section pasted into a Word document from its blocks (see {@link WordTemplate}):
 * headings, paragraphs, images and tables.
 * <p>
 * It is RTF, which Word pastes as ordinary, editable text and tables, with the images inside.
 * {@link #text} is the same content (without the images) for programs that only take plain text.
 */
final class WordSection {

    /** A part of the section. */
    sealed interface Block permits Heading, Paragraph, Picture, Table {
    }

    /** A heading, of level 1 to 6. */
    record Heading(int level, String text) implements Block {
    }

    /** Text; each of its lines is a paragraph in Word. */
    record Paragraph(String text, boolean bullet) implements Block {
    }

    /** A PNG image, with the size to show it at, in pixels (96 per inch). */
    record Picture(byte[] png, int width, int height) implements Block {
    }

    /** A table: its column titles and its rows, with as many cells each. */
    record Table(List<String> columns, List<List<String>> rows) implements Block {
    }

    /** The text width of an A4 page with Word's 2.5 cm margins, in twips (1440 per inch). */
    private static final int PAGE_WIDTH = 9070;

    /** Leaves room for the heading on the image's page. */
    private static final int MAX_IMAGE_HEIGHT = 11000;

    private static final int TWIPS_PER_PIXEL = 15;

    /** Font sizes of headings 1 to 6, in half points. */
    private static final int[] HEADING_SIZES = { 32, 28, 24, 22, 22, 22 };

    private static final String BODY = "\\pard\\plain\\s0\\sa120\\f0\\fs22 ";

    private WordSection() {
    }

    /** "heading 1" to "heading 6" are Word's built-in styles: headings show in the navigation pane and table of contents. */
    private static String header() {
        StringBuilder out = new StringBuilder("{\\rtf1\\ansi\\ansicpg1252\\deff0\\uc1\n"
                + "{\\fonttbl{\\f0\\fswiss\\fcharset0 Calibri;}}\n"
                + "{\\colortbl;\\red31\\green56\\blue100;\\red222\\green230\\blue240;\\red166\\green166\\blue166;}\n"
                + "{\\stylesheet{\\s0\\f0\\fs22 Normal;}");
        for(int level = 1; level <= HEADING_SIZES.length; level++) {
            out.append('{').append(headingStyle(level)).append("\\sbasedon0\\snext0 heading ").append(level).append(";}");
        }
        return out.append("}\n").toString();
    }

    private static String headingStyle(int level) {
        return "\\s" + level + "\\sb240\\sa80\\keepn\\outlinelevel" + (level - 1) + "\\f0\\b\\fs" + HEADING_SIZES[level - 1] + "\\cf1";
    }

    /** The section as RTF; ASCII only. */
    static String rtf(List<Block> blocks) {
        StringBuilder out = new StringBuilder(64 * 1024).append(header());
        for(Block block : blocks) {
            switch(block) {
                case Heading heading -> out.append("\\pard\\plain").append(headingStyle(heading.level())).append(' ')
                        .append(escape(clean(heading.text()))).append("\\par\n");
                case Paragraph paragraph -> {
                    for(String line : clean(paragraph.text()).split("\n")) {
                        if(!line.isBlank()) {
                            out.append(paragraph.bullet() ? "\\pard\\plain\\s0\\fi-280\\li560\\tx560\\sa60\\f0\\fs22 \\bullet\\tab " : BODY)
                               .append(escape(line)).append("\\par\n");
                        }
                    }
                }
                case Picture picture -> picture(out, picture);
                case Table table -> table(out, table);
            }
        }
        return out.append("}").toString();
    }

    private static void picture(StringBuilder out, Picture picture) {
        double width = Math.max(1, picture.width()) * (double)TWIPS_PER_PIXEL;
        double height = Math.max(1, picture.height()) * (double)TWIPS_PER_PIXEL;
        double scale = Math.min(1, Math.min(PAGE_WIDTH / width, MAX_IMAGE_HEIGHT / height));
        out.append(BODY).append("{\\pict\\pngblip\\picw").append(picture.width()).append("\\pich").append(picture.height())
           .append("\\picwgoal").append(Math.round(width * scale)).append("\\pichgoal").append(Math.round(height * scale)).append('\n');
        String digits = "0123456789abcdef";
        byte[] png = picture.png();
        for(int i = 0; i < png.length; i++) {
            out.append(digits.charAt((png[i] >> 4) & 0xF)).append(digits.charAt(png[i] & 0xF));
            if(i % 64 == 63) {
                out.append('\n');
            }
        }
        out.append("}\\par\n");
    }

    private static void table(StringBuilder out, Table table) {
        int[] edges = edges(table);
        row(out, edges, table.columns(), true);
        for(List<String> row : table.rows()) {
            row(out, edges, row, false);
        }
        out.append(BODY).append("\\par\n"); // ends the table, so that what follows isn't joined to it
    }

    /** The right edge of each column, in twips: the page's width is shared out by the columns' longest texts. */
    private static int[] edges(Table table) {
        int count = table.columns().size();
        int[] weights = new int[count];
        int total = 0;
        for(int i = 0; i < count; i++) {
            int longest = table.columns().get(i).length();
            for(List<String> row : table.rows()) {
                longest = Math.max(longest, clean(row.get(i)).length());
            }
            weights[i] = Math.clamp(longest, 8, 40); // neither squeezed nor taking the whole page
            total += weights[i];
        }
        int[] edges = new int[count];
        int sum = 0;
        for(int i = 0; i < count; i++) {
            sum += weights[i];
            edges[i] = PAGE_WIDTH * sum / total;
        }
        return edges;
    }

    /** The title row is repeated on each page the table runs over; no row is split between two pages. */
    private static void row(StringBuilder out, int[] edges, List<String> cells, boolean title) {
        out.append("\\trowd\\trgaph100\\trleft0\\trkeep").append(title ? "\\trhdr" : "");
        for(int edge : edges) {
            for(String side : List.of("t", "l", "b", "r")) {
                out.append("\\clbrdr").append(side).append("\\brdrs\\brdrw10\\brdrcf3");
            }
            out.append(title ? "\\clcbpat2" : "").append("\\cellx").append(edge);
        }
        out.append('\n');
        for(String cell : cells) {
            out.append("\\pard\\plain\\s0\\intbl\\sb40\\sa40\\f0\\fs20").append(title ? "\\b " : " ")
               .append(escape(clean(cell))).append("\\cell\n");
        }
        out.append("\\row\n");
    }

    /** The section as plain text: the tables' cells are separated by tabs. */
    static String text(List<Block> blocks) {
        StringBuilder out = new StringBuilder();
        for(Block block : blocks) {
            switch(block) {
                case Heading heading -> out.append(out.isEmpty() ? "" : "\n").append(clean(heading.text())).append('\n');
                case Paragraph paragraph -> out.append(paragraph.bullet() ? "- " : "").append(clean(paragraph.text())).append('\n');
                case Picture picture -> { }
                case Table table -> {
                    line(out, table.columns());
                    table.rows().forEach(row -> line(out, row));
                }
            }
        }
        return out.toString();
    }

    private static void line(StringBuilder out, List<String> cells) {
        out.append(String.join("\t", cells.stream().map(cell -> clean(cell).replaceAll("\\s+", " ")).toList())).append('\n');
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n').strip();
    }

    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for(char c : text.toCharArray()) {
            switch(c) {
                case '\\', '{', '}' -> out.append('\\').append(c);
                case '\n' -> out.append("\\line ");
                case '\t' -> out.append("\\tab ");
                default -> {
                    if(c >= 0x20 && c < 0x7F) {
                        out.append(c);
                    }
                    else if(c > 0x7F) {
                        out.append("\\u").append((int)(short)c).append('?'); // a signed 16-bit number
                    }
                    // other control characters are left out
                }
            }
        }
        return out.toString();
    }
}
