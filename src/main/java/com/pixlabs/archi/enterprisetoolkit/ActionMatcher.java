package com.pixlabs.archi.enterprisetoolkit;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.pixlabs.archi.enterprisetoolkit.Features.Feature;
import com.pixlabs.archi.enterprisetoolkit.MenuEntries.Entry;

/**
 * Finds the menu entries matching what is typed, the best first. Words may be in any order,
 * unfinished, close in meaning ("tidy" for Prettify) or with a typo; those of an entry's name
 * count most, then its menus, then what the Features window says the feature does.
 */
final class ActionMatcher {

    /** Words the menus say otherwise. */
    private static final List<Set<String>> SAME = List.of(
            Set.of("delete", "remove", "clean", "erase", "clear"),
            Set.of("validate", "check", "verify", "rules"),
            Set.of("prettify", "layout", "tidy", "arrange", "beautify", "align"),
            Set.of("find", "search", "lookup"),
            Set.of("create", "new", "add"),
            Set.of("preferences", "settings", "options", "configuration"),
            Set.of("picture", "image", "png", "screenshot"),
            Set.of("diagram", "view"),
            Set.of("copy", "duplicate", "clone"),
            Set.of("export", "save"),
            Set.of("import", "load", "open"),
            Set.of("app", "application"),
            Set.of("docs", "documentation", "markdown"),
            Set.of("website", "web", "html"));
    private static final Set<String> IGNORED = Set.of("a", "an", "the", "my", "this", "that", "these", "to", "of", "in", "on", "for", "i",
            "want", "me", "please", "and", "is", "it", "are", "not", "as", "all");

    private record Ready(Entry entry, String name, List<String> label, List<String> where, List<String> about) {
    }

    private final List<Ready> entries = new ArrayList<>();

    ActionMatcher(List<Entry> entries) {
        for(Entry entry : entries) {
            this.entries.add(new Ready(entry, String.join(" ", words(entry.label())), words(entry.label()), words(entry.where()), words(about(entry))));
        }
    }

    /** What the feature the entry belongs to does (Features window), or "". */
    static String about(Entry entry) {
        if(entry.toolbox()) {
            for(int i = entry.path().size() - 1; i >= 0; i--) {
                String name = entry.path().get(i).replaceFirst("(\\.\\.\\.|…)$", "");
                for(Feature feature : Feature.values()) {
                    if(feature.label().equalsIgnoreCase(name)) {
                        return feature.description();
                    }
                }
            }
        }
        return "";
    }

    /** The entries matching the text, the best first and the greyed out ones last; every entry without text. */
    List<Entry> find(String text) {
        List<String> typed = words(text);
        List<String> wanted = typed.stream().filter(w -> !IGNORED.contains(w)).toList();
        if(wanted.isEmpty()) {
            wanted = typed;
        }
        record Scored(Entry entry, double score, double words) {
        }
        List<Scored> found = new ArrayList<>();
        for(Ready ready : entries) {
            double score = 0;
            int matched = 0;
            for(String word : wanted) {
                double best = Math.max(Math.max(best(word, ready.label()), 0.4 * best(word, ready.where())), 0.3 * best(word, ready.about()));
                score += best;
                matched += best > 0 ? 1 : 0;
            }
            // one word in three may be unknown
            if(matched < wanted.size() - wanted.size() / 3) {
                continue;
            }
            double words = score;
            String whole = String.join(" ", typed);
            if(!whole.isEmpty()) {
                score += ready.name().equals(whole) ? 20 : ready.name().startsWith(whole) ? 6 : 0;
                // of two entries with the words, the one with fewer others
                score -= 0.1 * Math.min(ready.label().size(), 12);
            }
            found.add(new Scored(ready.entry(), score, words));
        }
        // what only has the words in its description, or nearly them, is noise next to what is named so
        double most = found.stream().mapToDouble(Scored::words).max().orElse(0);
        found.removeIf(s -> s.words() < 0.4 * most);
        // the sort keeps the order of the menus between equals
        found.sort(Comparator.comparing((Scored s) -> !s.entry().enabled()).thenComparing(Scored::score, Comparator.reverseOrder()));
        return found.stream().map(Scored::entry).toList();
    }

    private static double best(String word, List<String> among) {
        double best = 0;
        for(String other : among) {
            best = Math.max(best, score(word, other));
        }
        return best;
    }

    private static double score(String word, String other) {
        if(word.equals(other)) {
            return 10;
        }
        if(other.startsWith(word)) {
            return 8;
        }
        // plural, -ed, -ing...
        if(other.length() >= 4 && word.startsWith(other) && word.length() - other.length() <= 3) {
            return 8;
        }
        for(Set<String> same : SAME) {
            if(same.contains(word) && same.contains(other)) {
                return 6;
            }
        }
        if(word.length() >= 3 && other.contains(word)) {
            return 5;
        }
        return word.length() >= 4 && typo(word, other) ? 4 : 0;
    }

    /** Whether one letter added, missing, changed or swapped with the next makes the word the (start of the) other. */
    private static boolean typo(String word, String other) {
        int i = 0;
        while(i < word.length() && i < other.length() && word.charAt(i) == other.charAt(i)) {
            i++;
        }
        if(i == 0 || i >= other.length()) {
            return false;
        }
        String rest = word.substring(i);
        String left = other.substring(i);
        return left.substring(1).startsWith(rest) || left.startsWith(rest.substring(1)) || left.substring(1).startsWith(rest.substring(1))
                || rest.length() > 1 && left.length() > 1 && rest.charAt(0) == left.charAt(1) && rest.charAt(1) == left.charAt(0)
                        && left.substring(2).startsWith(rest.substring(2));
    }

    private static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        for(String word : Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if(!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }
}
