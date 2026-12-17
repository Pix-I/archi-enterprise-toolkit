package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IApplicationComponent;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;

/**
 * Find my application: the applications of the CSV (config/model/applications.csv, or the file
 * given with -Dapplications.file, read with config/model/find-my-application.json into
 * applications.xml), ranked by how close their names and descriptions are in meaning to what
 * the user types. applications.xml is published with the patterns (next to rules.json), so
 * Sync patterns brings the latest one ({@link PatternFiles}); else the plugin's own is used. The matching is Suggest
 * application patterns' ({@link PatternMatcher}: stemming, the synonym and stop-word lists of
 * config/model/pattern-suggestions/, TF-IDF and cosine similarity).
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
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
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

    /** The applications closest to the text, best first: at most suggestions, none under minScore. */
    static PatternMatcher.Result<Application> find(Settings settings, String text) {
        PatternMatcher.Result<Application> result = settings.matcher().suggest(text, settings.suggestions());
        List<PatternMatcher.Suggestion<Application>> kept = result.suggestions().stream().filter(s -> s.score() >= settings.minScore()).toList();
        return new PatternMatcher.Result<>(kept, result.unknownWords());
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
