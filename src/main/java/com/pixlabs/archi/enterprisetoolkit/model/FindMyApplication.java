package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IApplicationComponent;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.Xml;

/**
 * Application referential: the applications of the CSV (config/model/applications/applications.csv, or the file
 * given with -Dapplications.file, read with config/model/applications/find-my-application.json into
 * applications.xml), found by name, short name or id, even partly typed, then ranked by how close their names
 * and descriptions are in meaning to what the user types. applications.xml is published with the patterns (next to rules.json), so
 * Sync patterns brings the latest one ({@link PatternFiles}); else the plugin's own is used. The matching is Suggest
 * application patterns' ({@link PatternMatcher}: stemming, the synonym and stop-word lists of
 * config/model/patterns/pattern-suggestions/, TF-IDF and cosine similarity).
 */
final class FindMyApplication {

    /**
     * One application of the CSV: its name (appName), short name (shortAppName), id (appId),
     * category, status, short and full descriptions, Backstage reference, and its other columns.
     * Empty texts are "" (backstage: null).
     */
    record Application(String name, String shortName, String id, String category, String status, String shortDescription,
            String fullDescription, String backstage, Map<String, String> fields) {

        /** What is matched: the names and both descriptions. */
        String text() {
            return name + ". " + shortName + ". " + shortDescription + ". " + fullDescription;
        }

        /** The short description, else the start of the full one. */
        String summary() {
            if(!shortDescription.isBlank()) {
                return shortDescription;
            }
            return fullDescription.length() > 120 ? fullDescription.substring(0, 117) + "..." : fullDescription;
        }
    }

    /** What the window matches with: the index, the applications, how many to show and the lowest score shown. */
    record Settings(PatternMatcher matcher, List<Application> applications, int suggestions, double minScore, String file,
            PatternSuggestions.Source synonyms, PatternSuggestions.Source stopWords) {
    }

    private FindMyApplication() {
    }

    /** The applications built into the plugin (none without a CSV). */
    static List<Application> applications() throws Exception {
        return read().applications();
    }

    private static volatile java.util.Set<String> knownNames;
    private static volatile int knownGeneration = -1;

    /**
     * The names and short names of the applications (as {@link DuplicateNames#normalise}d): what
     * a pattern's {<application>} source is checked against. Read again after Sync patterns.
     */
    static java.util.Set<String> names() {
        int generation = PatternFiles.generation();
        java.util.Set<String> names = knownNames;
        if(names == null || knownGeneration != generation) {
            java.util.Set<String> read = new java.util.HashSet<>();
            try {
                for(Application application : applications()) {
                    for(String name : List.of(application.name(), application.shortName())) {
                        if(!name.isBlank()) {
                            read.add(DuplicateNames.normalise(name));
                        }
                    }
                }
            }
            catch(Exception ex) {
                org.eclipse.core.runtime.ILog.of(FindMyApplication.class).warn("Could not read the applications: " + ex.getMessage());
            }
            names = java.util.Set.copyOf(read);
            knownNames = names;
            knownGeneration = generation;
        }
        return names;
    }

    private record Read(List<Application> applications, int suggestions, double minScore, String file) {
    }

    /** Where applications.xml was read from, for the status line. */
    static String where() {
        return PatternFiles.source() != null && PatternFiles.folder() != null
                && java.nio.file.Files.isRegularFile(PatternFiles.folder().resolve(PatternFiles.APPLICATIONS))
                        ? "synced with the patterns (" + PatternFiles.source().branch() + " @ " + PatternFiles.source().shortCommit() + ")"
                        : "built into the plugin";
    }

    private static Read read() throws Exception {
        try(InputStream in = PatternFiles.open(PatternFiles.APPLICATIONS)) {
            if(in == null) {
                return new Read(List.of(), 10, 0, "");
            }
            Element root = Xml.parse(in).getDocumentElement();
            List<Application> result = new ArrayList<>();
            NodeList nodes = root.getElementsByTagName("application");
            for(int i = 0; i < nodes.getLength(); i++) {
                Element application = (Element)nodes.item(i);
                String shortDescription = "";
                String fullDescription = "";
                Map<String, String> fields = new LinkedHashMap<>();
                NodeList children = application.getChildNodes();
                for(int j = 0; j < children.getLength(); j++) {
                    if(children.item(j) instanceof Element child) {
                        if("shortDescription".equals(child.getTagName())) {
                            shortDescription = child.getTextContent().strip();
                        }
                        else if("fullDescription".equals(child.getTagName())) {
                            fullDescription = child.getTextContent().strip();
                        }
                        else if("field".equals(child.getTagName())) {
                            fields.put(child.getAttribute("name"), child.getTextContent().strip());
                        }
                    }
                }
                String backstage = application.getAttribute("backstage");
                result.add(new Application(application.getAttribute("name"), application.getAttribute("shortName"), application.getAttribute("id"),
                        application.getAttribute("category"), application.getAttribute("status"), shortDescription, fullDescription,
                        backstage.isBlank() ? null : backstage, java.util.Collections.unmodifiableMap(fields)));
            }
            return new Read(List.copyOf(result), integer(root.getAttribute("suggestions"), 10), decimal(root.getAttribute("minScore"), 0),
                    root.getAttribute("file"));
        }
    }

    /** Reads the lists and indexes the applications: done again at each Refresh. */
    static Settings load() throws Exception {
        PatternSuggestions.Source synonyms = PatternSuggestions.read(PatternSuggestions.SYNONYMS);
        PatternSuggestions.Source stopWords = PatternSuggestions.read(PatternSuggestions.STOP_WORDS);
        PatternMatcher.Analyzer analyzer = new PatternMatcher.Analyzer(PatternMatcher.parseSynonyms(synonyms.lines()),
                PatternMatcher.parseStopWords(stopWords.lines()));
        Read read = read();
        Map<Application, String> texts = new LinkedHashMap<>();
        for(Application application : read.applications()) {
            texts.put(application, application.text());
        }
        return new Settings(new PatternMatcher(analyzer, texts), read.applications(), read.suggestions(), read.minScore(), read.file(), synonyms,
                stopWords);
    }

    /** An application found: its score by meaning (0: none) with its terms, and what of it has the typed text: "name", "short name", "id", or "". */
    record Found(Application application, double score, List<PatternMatcher.TermScore> terms, String named) {
    }

    /** The applications found, best first, and the typed words no application has. */
    record Results(List<Found> found, List<String> unknownWords) {
    }

    /**
     * The applications whose name, short name or id has the text (the same, then starting with
     * it, then containing it), then those closest to it in meaning, best first, none of these
     * under minScore: at most suggestions in all.
     */
    static Results find(Settings settings, String text) {
        PatternMatcher.Result<Application> result = settings.matcher().suggest(text, settings.applications().size());
        Map<Application, PatternMatcher.Suggestion<Application>> scored = new java.util.HashMap<>();
        result.suggestions().forEach(s -> scored.put(s.document(), s));
        record Named(Found found, int rank) {
        }
        List<Named> named = new ArrayList<>();
        java.util.Set<Application> taken = new java.util.HashSet<>();
        String typed = plain(text);
        for(Application application : settings.applications()) {
            int name = rank(application.name(), typed);
            int shortName = rank(application.shortName(), typed);
            // an id is often a prefix and a number (APP-001): a part of it counts once it has a digit, after the names
            int id = rank(application.id(), typed);
            id = id == 0 || id == NONE ? id : typed.matches(".*\\d.*") ? id + 2 : NONE;
            int best = Math.min(name, Math.min(shortName, id));
            if(best < NONE) {
                PatternMatcher.Suggestion<Application> s = scored.get(application);
                named.add(new Named(new Found(application, s == null ? 0 : s.score(), s == null ? List.of() : s.terms(),
                        best == name ? "name" : best == shortName ? "short name" : "id"), best));
                taken.add(application);
            }
        }
        named.sort(java.util.Comparator.comparingInt(Named::rank).thenComparing(n -> -n.found().score())
                .thenComparing(n -> n.found().application().name(), String.CASE_INSENSITIVE_ORDER));
        List<Found> found = new ArrayList<>(named.stream().map(Named::found).toList());
        for(PatternMatcher.Suggestion<Application> s : result.suggestions()) {
            if(s.score() >= settings.minScore() && !taken.contains(s.document())) {
                found.add(new Found(s.document(), s.score(), s.terms(), ""));
            }
        }
        return new Results(List.copyOf(found.subList(0, Math.min(Math.max(0, settings.suggestions()), found.size()))),
                named.isEmpty() ? result.unknownWords() : List.of());
    }

    private static final int NONE = Integer.MAX_VALUE;

    /** 0: the value is what is typed, 1: it starts with it, 2: it contains it (two characters or more), NONE: none of them. */
    private static int rank(String value, String typed) {
        String plain = plain(value);
        if(typed.isEmpty() || plain.isEmpty()) {
            return NONE;
        }
        return plain.equals(typed) ? 0 : plain.startsWith(typed) ? 1 : typed.length() > 1 && plain.contains(typed) ? 2 : NONE;
    }

    /** Without accents, in lower case, and everything but letters and digits a space. */
    private static String plain(String text) {
        return text == null ? "" : java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /**
     * The model's application component named as the application (case and extra spaces
     * ignored), else as its short name, or null.
     */
    static IArchimateElement inModel(IArchimateModel model, Application application) {
        IArchimateElement byName = inModel(model, application.name());
        return byName != null || application.shortName().isBlank() ? byName : inModel(model, application.shortName());
    }

    /** The model's application component with that name (case and extra spaces ignored), or null. */
    static IArchimateElement inModel(IArchimateModel model, String name) {
        if(model == null || name == null || name.isBlank()) {
            return null;
        }
        String wanted = DuplicateNames.normalise(name);
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IApplicationComponent component && DuplicateNames.normalise(component.getName()).equals(wanted)) {
                return component;
            }
        }
        return null;
    }

    private static int integer(String text, int otherwise) {
        try {
            return text == null || text.isBlank() ? otherwise : Integer.parseInt(text.strip());
        }
        catch(NumberFormatException ex) {
            return otherwise;
        }
    }

    private static double decimal(String text, double otherwise) {
        try {
            return text == null || text.isBlank() ? otherwise : Double.parseDouble(text.strip());
        }
        catch(NumberFormatException ex) {
            return otherwise;
        }
    }
}
