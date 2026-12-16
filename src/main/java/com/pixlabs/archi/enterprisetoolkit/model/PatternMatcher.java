package com.pixlabs.archi.enterprisetoolkit.model;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ranks documents (the application patterns) by how close their meaning is to a text (an
 * application service's name and documentation), with TF-IDF and cosine similarity. Plain
 * Java, no library, nothing read from the network.
 * <p>
 * A text becomes terms this way ({@link Analyzer}):
 * <ol>
 * <li>accents are dropped, it is put in lower case, and everything but letters and digits is
 * a space ("long-term" is "long term"); one-letter words go;</li>
 * <li>each word is stemmed ({@link PorterStemmer}): archiving, archived and archival are all
 * "archiv";</li>
 * <li>words (or runs of words) of a synonym group become the group's term: with the group
 * "archive, retention, long-term storage", "retention" and "long term storage" both count as
 * "archive". The longest run wins;</li>
 * <li>stop words (and their stems) go.</li>
 * </ol>
 * Each document term weighs (1 + ln tf) * idf, idf = ln((1 + N) / (1 + df)) + 1 over the N
 * documents (a term no document has gets the highest idf, so it still lowers the score). The
 * score is the cosine of the two weight vectors, from 0 to 1, and is the sum of the shared
 * terms' {@link TermScore#contribution()}s: every score can be traced to its terms.
 */
final class PatternMatcher {

    /** One term found in a text: its key, how it is shown, and the words of the text it stands for. */
    record Token(String key, String label, String words) {
    }

    /** A shared term's part of a score, and the words of each side behind it. */
    record TermScore(String key, String label, double contribution, Set<String> textWords, Set<String> documentWords, boolean synonym) {

        /** The term as shown: "archive (archiving ~ retention)", or the word when both sides wrote it the same. */
        String explain() {
            Set<String> all = new LinkedHashSet<>(textWords);
            all.addAll(documentWords);
            if(!synonym && all.size() == 1 && all.contains(label)) {
                return label;
            }
            return label + " (" + String.join(", ", textWords) + " ~ " + String.join(", ", documentWords) + ")";
        }
    }

    /** A document's score for a text, with the shared terms (largest part first). */
    record Suggestion<T>(T document, double score, List<TermScore> terms) {
    }

    /** What a text is made of: its scored suggestions, and its words no document has. */
    record Result<T>(List<Suggestion<T>> suggestions, List<String> unknownWords) {
    }

    /** Turns text into terms: normalised, stemmed, synonyms joined, stop words removed. */
    static final class Analyzer {

        /** A synonym group's member as stems, and the group it belongs to. */
        private record Phrase(String[] stems, int group) {
        }

        private final List<String> groupLabels = new ArrayList<>();
        private final Map<String, List<Phrase>> phrases = new HashMap<>();
        private final Set<String> stopWords = new HashSet<>();
        private final Set<String> stopStems = new HashSet<>();
        private final List<String> warnings = new ArrayList<>();

        /**
         * groups: each synonym group, its first term naming it. stopWords: words to leave out.
         * A term already in an earlier group stays there (see {@link #warnings()}).
         */
        Analyzer(List<List<String>> groups, Collection<String> stopWords) {
            for(String word : stopWords) {
                for(String w : words(word)) {
                    this.stopWords.add(w);
                    this.stopStems.add(PorterStemmer.stem(w));
                }
            }
            Map<String, String> seen = new HashMap<>();
            for(List<String> group : groups) {
                if(group.isEmpty()) {
                    continue;
                }
                int index = groupLabels.size();
                groupLabels.add(String.join(" ", words(group.get(0))));
                for(String term : group) {
                    List<String> words = words(term);
                    if(words.isEmpty()) {
                        continue;
                    }
                    String[] stems = words.stream().map(PorterStemmer::stem).toArray(String[]::new);
                    String key = String.join(" ", stems);
                    String earlier = seen.putIfAbsent(key, groupLabels.get(index));
                    if(earlier != null) {
                        if(!earlier.equals(groupLabels.get(index))) {
                            warnings.add("\"" + term.strip() + "\" is in the groups of \"" + earlier + "\" and \"" + groupLabels.get(index)
                                    + "\": it counts as \"" + earlier + "\".");
                        }
                        continue;
                    }
                    phrases.computeIfAbsent(stems[0], s -> new ArrayList<>()).add(new Phrase(stems, index));
                }
            }
            // the longest run first
            phrases.values().forEach(list -> list.sort(Comparator.comparingInt((Phrase p) -> -p.stems().length)));
        }

        /** What the synonym and stop-word lists say is odd (a term in two groups). */
        List<String> warnings() {
            return List.copyOf(warnings);
        }

        int groups() {
            return groupLabels.size();
        }

        int stopWords() {
            return stopWords.size();
        }

        /** The text's words: no accents, lower case, letters and digits only, two letters or more. */
        static List<String> words(String text) {
            if(text == null) {
                return List.of();
            }
            String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
            List<String> result = new ArrayList<>();
            for(String word : plain.split("[^\\p{L}\\p{N}]+")) {
                if(word.length() > 1) {
                    result.add(word);
                }
            }
            return result;
        }

        /** The text's terms, in order. */
        List<Token> analyze(String text) {
            List<String> words = words(text);
            String[] stems = words.stream().map(PorterStemmer::stem).toArray(String[]::new);
            List<Token> result = new ArrayList<>();
            for(int i = 0; i < stems.length;) {
                Phrase found = null;
                for(Phrase phrase : phrases.getOrDefault(stems[i], List.of())) {
                    if(matches(stems, i, phrase.stems())) {
                        found = phrase;
                        break;
                    }
                }
                if(found != null) {
                    String label = groupLabels.get(found.group());
                    result.add(new Token("=" + label, label, String.join(" ", words.subList(i, i + found.stems().length))));
                    i += found.stems().length;
                    continue;
                }
                if(!stopWords.contains(words.get(i)) && !stopStems.contains(stems[i]) && !stems[i].chars().allMatch(Character::isDigit)) {
                    result.add(new Token(stems[i], words.get(i), words.get(i)));
                }
                i++;
            }
            return result;
        }

        private static boolean matches(String[] stems, int at, String[] phrase) {
            if(at + phrase.length > stems.length) {
                return false;
            }
            for(int k = 0; k < phrase.length; k++) {
                if(!stems[at + k].equals(phrase[k])) {
                    return false;
                }
            }
            return true;
        }
    }

    /** A document as terms: how often each appears, and which of its words stand for it. */
    private record Terms(Map<String, Integer> counts, Map<String, Set<String>> words, Map<String, String> labels) {

        static Terms of(List<Token> tokens) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            Map<String, Set<String>> words = new HashMap<>();
            Map<String, String> labels = new HashMap<>();
            for(Token token : tokens) {
                counts.merge(token.key(), 1, Integer::sum);
                words.computeIfAbsent(token.key(), k -> new LinkedHashSet<>()).add(token.words());
                labels.putIfAbsent(token.key(), token.label());
            }
            return new Terms(counts, words, labels);
        }
    }

    private final Analyzer analyzer;
    private final List<Object> documents = new ArrayList<>();
    private final List<Terms> terms = new ArrayList<>();
    private final List<Map<String, Double>> weights = new ArrayList<>();
    private final List<Double> norms = new ArrayList<>();
    private final Map<String, Integer> df = new HashMap<>();

    /** An index of the documents, each with its text. */
    <T> PatternMatcher(Analyzer analyzer, Map<T, String> texts) {
        this.analyzer = analyzer;
        for(Map.Entry<T, String> entry : texts.entrySet()) {
            Terms t = Terms.of(analyzer.analyze(entry.getValue()));
            documents.add(entry.getKey());
            terms.add(t);
            t.counts().keySet().forEach(key -> df.merge(key, 1, Integer::sum));
        }
        for(Terms t : terms) {
            Map<String, Double> w = new HashMap<>();
            double sum = 0;
            for(Map.Entry<String, Integer> count : t.counts().entrySet()) {
                double weight = tf(count.getValue()) * idf(count.getKey());
                w.put(count.getKey(), weight);
                sum += weight * weight;
            }
            weights.add(w);
            norms.add(Math.sqrt(sum));
        }
    }

    Analyzer analyzer() {
        return analyzer;
    }

    private static double tf(int count) {
        return 1 + Math.log(count);
    }

    /** Smoothed: a term no document has gets ln(1 + N) + 1. */
    private double idf(String key) {
        return Math.log((1.0 + documents.size()) / (1.0 + df.getOrDefault(key, 0))) + 1;
    }

    /** The documents closest to the text, best first (at most top; none scoring 0). */
    @SuppressWarnings("unchecked")
    <T> Result<T> suggest(String text, int top) {
        Terms query = Terms.of(analyzer.analyze(text));
        Map<String, Double> q = new HashMap<>();
        double sum = 0;
        List<String> unknown = new ArrayList<>();
        for(Map.Entry<String, Integer> count : query.counts().entrySet()) {
            double weight = tf(count.getValue()) * idf(count.getKey());
            q.put(count.getKey(), weight);
            sum += weight * weight;
            if(!df.containsKey(count.getKey())) {
                unknown.addAll(query.words().get(count.getKey()));
            }
        }
        double queryNorm = Math.sqrt(sum);
        List<Suggestion<T>> result = new ArrayList<>();
        if(queryNorm == 0) {
            return new Result<>(result, unknown);
        }
        for(int d = 0; d < documents.size(); d++) {
            if(norms.get(d) == 0) {
                continue;
            }
            List<TermScore> shared = new ArrayList<>();
            double score = 0;
            for(Map.Entry<String, Double> entry : q.entrySet()) {
                Double w = weights.get(d).get(entry.getKey());
                if(w == null) {
                    continue;
                }
                double part = entry.getValue() * w / (queryNorm * norms.get(d));
                score += part;
                String key = entry.getKey();
                shared.add(new TermScore(key, query.labels().get(key), part, query.words().get(key), terms.get(d).words().get(key),
                        key.startsWith("=")));
            }
            if(score > 0) {
                shared.sort(Comparator.comparingDouble(TermScore::contribution).reversed());
                result.add(new Suggestion<>((T)documents.get(d), Math.min(1, score), List.copyOf(shared)));
            }
        }
        result.sort(Comparator.comparingDouble((Suggestion<T> s) -> s.score()).reversed());
        return new Result<>(List.copyOf(result.subList(0, Math.min(top, result.size()))), unknown);
    }

    /**
     * The synonym groups of a synonyms file: one group per line, terms separated by commas, the
     * first naming the group. Empty lines and lines starting with # are skipped.
     */
    static List<List<String>> parseSynonyms(List<String> lines) {
        List<List<String>> groups = new ArrayList<>();
        for(String line : lines) {
            String text = line.strip();
            if(text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            List<String> group = new ArrayList<>();
            for(String term : text.split(",")) {
                if(!term.isBlank()) {
                    group.add(term.strip());
                }
            }
            if(group.size() > 0) {
                groups.add(group);
            }
        }
        return groups;
    }

    /** The words of a stop-words file: one or more per line (spaces or commas), # starts a comment line. */
    static List<String> parseStopWords(List<String> lines) {
        List<String> words = new ArrayList<>();
        for(String line : lines) {
            String text = line.strip();
            if(text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            words.addAll(Analyzer.words(text));
        }
        return words;
    }
}
