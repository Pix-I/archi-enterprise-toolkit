package com.pixlabs.archi.enterprisetoolkit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The small model behind Quick actions' suggestions: how often each action is used in each
 * kind of situation, learnt one use at a time. Plain counting, without Archi or Eclipse:
 * <ul>
 * <li>A situation is a list of features from the general to the precise ("view", "element",
 * "one", "application", "ApplicationComponent", a diagram type). A use counts at every level:
 * for elements on a view, for application elements on a view, for application components...</li>
 * <li>At each use in a situation, what was counted there before weighs a little less
 * ({@link #KEEP}), so new habits replace old ones.</li>
 * <li>An action is suggested once it was used about three times in the same situation, or five
 * times in similar ones. Its score is its share of the uses there, each level mixed with
 * the more general one, which weighs less the more the level has seen.</li>
 * </ul>
 * Only these counts are kept: the text of {@link #save()} is all there is.
 */
final class ActionHabits {

    /** What a count keeps at each new use in its situation: the last 20 or so uses weigh. */
    private static final double KEEP = 0.95;
    /** How many uses the more general level is worth. */
    private static final double GENERAL = 2;
    /** The (faded) uses needed in the same situation: the third in a row gives 2.85. */
    private static final double SAME = 2.5;
    /** The (faded) uses needed in similar situations: the fifth in a row gives 4.5. */
    private static final double SIMILAR = 4.5;
    /** The share of the uses needed. */
    private static final double SHARE = 0.1;
    /** What a suggestion already shown needs of the three above to stay. */
    private static final double STAY = 0.5;
    /** How much better an action must score than the one above it to take its place. */
    private static final double OVERTAKE = 1.5;
    /** From this feature on, a level is the same situation: where, what, how many, layer and type. */
    private static final int SAME_FROM = 5;

    private static final double FORGOTTEN = 0.1;
    private static final int MOST_SITUATIONS = 1000;
    private static final int MOST_ORDERS = 200;

    private static final String HEADER = "archi-toolbox-action-habits 1";
    private static final Pattern LINE = Pattern.compile("([^\t]+)\t([\\w.#-]+)\t(\\d{1,4}(?:\\.\\d{1,6})?)");

    /** The situations used last, at the end; for each, the faded count of each action. */
    private final Map<String, Map<String, Double>> counts = latest(MOST_SITUATIONS);
    /** The order suggestions were last given in, so that they don't move around. */
    private final Map<String, List<String>> orders = latest(MOST_ORDERS);

    /** A situation as its levels, the most general first; each level's text starts with the one before. */
    record Situation(List<String> levels) {

        /** The features from the general to the precise; null or "" for one that doesn't apply. */
        static Situation of(String... features) {
            List<String> levels = new ArrayList<>();
            StringBuilder level = new StringBuilder();
            for(int i = 0; i < features.length; i++) {
                String feature = features[i] == null || features[i].isBlank() ? "-" : features[i].strip().replaceAll("[|\\p{Cntrl}]", " ");
                level.append(i == 0 ? "" : "|").append(feature);
                if(i > 0) {
                    levels.add(level.toString()); // "view" or "tree" alone says nothing
                }
            }
            return new Situation(List.copyOf(levels));
        }

        private String precise() {
            return levels.get(levels.size() - 1);
        }
    }

    /** Counts a use of the action in the situation. */
    synchronized void learn(Situation situation, String action) {
        for(String level : situation.levels()) {
            Map<String, Double> uses = counts.computeIfAbsent(level, l -> new HashMap<>());
            uses.replaceAll((a, count) -> count * KEEP);
            uses.values().removeIf(count -> count < FORGOTTEN);
            uses.merge(action, 1.0, Double::sum);
        }
    }

    /** The actions to suggest in the situation, the best first; empty until there is enough to go by. */
    synchronized List<String> suggest(Situation situation) {
        Set<String> candidates = new HashSet<>();
        for(String level : situation.levels()) {
            candidates.addAll(counts.getOrDefault(level, Map.of()).keySet());
        }
        List<String> shown = orders.getOrDefault(situation.precise(), List.of());
        Map<String, Double> scores = new HashMap<>();
        for(String action : candidates) {
            double needed = shown.contains(action) ? STAY : 1;
            double score = score(situation, action);
            if(score >= SHARE * needed && evidence(situation, action) >= needed) {
                scores.put(action, score);
            }
        }
        // those already shown keep their order; a new one comes after them, whatever its score, until it is clearly better
        List<String> order = new ArrayList<>(shown);
        order.removeIf(action -> !scores.containsKey(action));
        scores.keySet().stream().filter(action -> !shown.contains(action))
                .sorted(Comparator.comparingDouble((String action) -> -scores.get(action)).thenComparing(Comparator.naturalOrder())).forEach(order::add);
        for(int from = 1; from < order.size(); from++) {
            for(int i = from; i > 0 && scores.get(order.get(i)) > OVERTAKE * scores.get(order.get(i - 1)); i--) {
                order.add(i - 1, order.remove(i));
            }
        }
        if(!order.isEmpty() || !shown.isEmpty()) {
            orders.put(situation.precise(), List.copyOf(order));
        }
        return order;
    }

    /** The action's share of the uses in the situation, each level corrected by the more general one. */
    private double score(Situation situation, String action) {
        double score = 0;
        for(String level : situation.levels()) {
            Map<String, Double> uses = counts.getOrDefault(level, Map.of());
            double all = uses.values().stream().mapToDouble(Double::doubleValue).sum();
            score = (uses.getOrDefault(action, 0.0) + GENERAL * score) / (all + GENERAL);
        }
        return score;
    }

    /** 1 or more when the action was used often enough to suggest it. */
    private double evidence(Situation situation, String action) {
        double evidence = 0;
        for(String level : situation.levels()) {
            boolean same = level.chars().filter(c -> c == '|').count() + 1 >= SAME_FROM;
            evidence = Math.max(evidence, counts.getOrDefault(level, Map.of()).getOrDefault(action, 0.0) / (same ? SAME : SIMILAR));
        }
        return evidence;
    }

    synchronized void forget() {
        counts.clear();
        orders.clear();
    }

    synchronized boolean isEmpty() {
        return counts.isEmpty();
    }

    /** The different actions learnt. */
    synchronized Set<String> actions() {
        Set<String> actions = new HashSet<>();
        counts.values().forEach(uses -> actions.addAll(uses.keySet()));
        return actions;
    }

    // ---------------------------------------------------------------- the file

    /** The counts as text: a line per situation and action, separated by tabs. */
    synchronized String save() {
        StringBuilder text = new StringBuilder(HEADER).append('\n');
        counts.forEach((level, uses) -> uses.forEach((action, count) -> text.append(level).append('\t').append(action).append('\t')
                .append(String.format(java.util.Locale.ROOT, "%.3f", count)).append('\n')));
        return text.toString();
    }

    /** What {@link #save()} wrote. Lines that can't be read are left out; a text that is something else gives an empty model. */
    static ActionHabits load(String text) {
        ActionHabits habits = new ActionHabits();
        List<String> lines = text == null ? List.of() : text.lines().toList();
        if(lines.isEmpty() || !lines.get(0).equals(HEADER)) {
            return habits;
        }
        for(String line : lines.subList(1, lines.size())) {
            var fields = LINE.matcher(line);
            if(fields.matches()) {
                // faded counts never exceed 1 / (1 - KEEP); a larger one was not written here
                double count = Math.min(Double.parseDouble(fields.group(3)), 1 / (1 - KEEP));
                if(count >= FORGOTTEN) {
                    habits.counts.computeIfAbsent(fields.group(1), l -> new HashMap<>()).put(fields.group(2), count);
                }
            }
        }
        return habits;
    }

    /** A map keeping the entries used last, up to so many. */
    private static <V> Map<String, V> latest(int most) {
        return new LinkedHashMap<>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > most;
            }
        };
    }
}
