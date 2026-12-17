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
 * Find my application: the applications of the CSV built into the plugin
 * (config/model/applications.csv, or the file given with -Dapplications.file, read with
 * config/model/find-my-application.json into find-my-application.xml), ranked by how close
 * their name and definition are in meaning to what the user types. The matching is Suggest
 * application patterns' ({@link PatternMatcher}: stemming, the synonym and stop-word lists of
 * config/model/pattern-suggestions/, TF-IDF and cosine similarity).
 */
final class FindMyApplication {

    static final String CONFIG = "/find-my-application.xml";

    /** One application of the CSV: its name, definition, Backstage reference (or null) and its other columns. */
    record Application(String name, String definition, String backstage, Map<String, String> fields) {

        String text() {
            return name + ". " + (definition == null ? "" : definition);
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

    private record Read(List<Application> applications, int suggestions, double minScore, String file) {
    }

    private static Read read() throws Exception {
        try(InputStream in = FindMyApplication.class.getResourceAsStream(CONFIG)) {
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
                String definition = "";
                Map<String, String> fields = new LinkedHashMap<>();
                NodeList children = application.getChildNodes();
                for(int j = 0; j < children.getLength(); j++) {
                    if(children.item(j) instanceof Element child) {
                        if("definition".equals(child.getTagName())) {
                            definition = child.getTextContent().strip();
                        }
                        else if("field".equals(child.getTagName())) {
                            fields.put(child.getAttribute("name"), child.getTextContent().strip());
                        }
                    }
                }
                String backstage = application.getAttribute("backstage");
                result.add(new Application(application.getAttribute("name"), definition, backstage.isBlank() ? null : backstage, Map.copyOf(fields)));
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

    /** The model's application component with the application's name (case and extra spaces ignored), or null. */
    static IArchimateElement inModel(IArchimateModel model, String name) {
        if(model == null) {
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
