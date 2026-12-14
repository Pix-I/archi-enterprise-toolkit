package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.draw2d.geometry.Dimension;

/**
 * The size an element's figure needs to show its name (Prettify diagram): the smallest width,
 * from Archi's default size up to twice it, at which the name fits in the default height
 * (wrapped on words, centred, clear of the type icon in the top-right corner); a longer name
 * keeps the widest width and makes the figure taller. Never smaller than the default size.
 */
final class TextFit {

    /** Measures text in the figure's font. */
    interface Measure {
        int width(String text);

        int lineHeight();
    }

    /** Archi's room around the text, on each side. */
    static final int MARGIN = 4;
    /** Room for the type icon in the top-right corner (kept on both sides: the text is centred). */
    static final int ICON = 24;
    /** Spare room below the last line, so the text doesn't touch the border. */
    static final int SPARE = 4;
    private static final int STEP = 10;

    /** Used outside Archi (no screen to measure on): about the size of Archi's default font. */
    static final Measure ROUGH = new Measure() {
        @Override
        public int width(String text) {
            return text.length() * 7;
        }

        @Override
        public int lineHeight() {
            return 15;
        }
    };

    private TextFit() {
    }

    /** The size the figure needs for the text, at least the default size. */
    static Dimension fit(String text, Measure measure, Dimension minimum) {
        String name = text == null ? "" : text.strip();
        if(name.isEmpty()) {
            return minimum.getCopy();
        }
        int widest = Math.max(minimum.width, minimum.width * 2);
        for(int width = minimum.width; width <= widest; width += STEP) {
            if(height(name, measure, width) <= minimum.height) {
                return new Dimension(width, minimum.height);
            }
        }
        int height = height(name, measure, widest);
        return new Dimension(widest, Math.max(minimum.height, round(height)));
    }

    /** The width a container needs for its name on one line, at the top. */
    static int nameWidth(String text, Measure measure) {
        String name = text == null ? "" : text.strip();
        return name.isEmpty() ? 0 : measure.width(name) + 2 * (MARGIN + ICON);
    }

    /** The height the text needs at that width. */
    static int height(String name, Measure measure, int width) {
        return 2 * MARGIN + SPARE + lines(name, measure, width - 2 * (MARGIN + ICON)).size() * measure.lineHeight();
    }

    /** The text wrapped on words at that width (a word too long for a line takes several). */
    static List<String> lines(String text, Measure measure, int width) {
        List<String> lines = new ArrayList<>();
        int room = Math.max(1, width);
        for(String paragraph : text.split("\\R")) {
            StringBuilder line = new StringBuilder();
            for(String word : paragraph.split(" +")) {
                if(word.isEmpty()) {
                    continue;
                }
                String tried = line.length() == 0 ? word : line + " " + word;
                if(measure.width(tried) <= room) {
                    line.setLength(0);
                    line.append(tried);
                    continue;
                }
                if(line.length() > 0) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                // a word wider than the line: as many lines as it needs
                int parts = (int)Math.ceil(measure.width(word) / (double)room);
                for(int i = 1; i < parts; i++) {
                    lines.add(word);
                }
                line.append(word);
            }
            lines.add(line.toString());
        }
        return lines;
    }

    private static int round(int value) {
        return (value + STEP - 1) / STEP * STEP;
    }
}
