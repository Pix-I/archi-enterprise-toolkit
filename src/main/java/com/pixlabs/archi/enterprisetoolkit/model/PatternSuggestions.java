package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.ApplicationPattern;

/**
 * Suggest application patterns: what it reads and what Accept writes.
 * <ul>
 * <li>The application patterns (template = application-pattern) of the patterns model, built
 * into the plugin; each is matched by its name and documentation, and left out for a service of
 * another access channel than its own (when both have one).</li>
 * <li>The synonym and stop-word lists, config/model/patterns/pattern-suggestions/synonyms.txt and
 * stop-words.txt, read at runtime from the config folder the plugin was built from (so a
 * changed line counts at the next Refresh, without a rebuild), else from Archi's workspace
 * (where Preferences > Pattern matching saves them when that folder isn't on this computer),
 * else the copies built into the plugin.</li>
 * <li>The services: one per line, "name: documentation" (the documentation is optional; a
 * service of the model with that name brings its own).</li>
 * </ul>
 * Accept links the service to the pattern in the model: an association from the application
 * service to a grouping named after the pattern (property application-pattern), both found by
 * name or created. Nothing is applied without Accept.
 */
final class PatternSuggestions {

    static final String FOLDER = "pattern-suggestions";
    static final String SYNONYMS = "synonyms.txt";
    static final String STOP_WORDS = "stop-words.txt";
    /** The property on the grouping standing for an application pattern in a model. */
    static final String PROPERTY = "application-pattern";
    /** The sample services, built into the plugin from samples/application-services.archimate. */
    static final String SAMPLE = "/samples/application-services.archimate";

    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;

    /** A list file: where it was read from, and its lines. */
    record Source(String where, List<String> lines) {
    }

    /** What the window matches with: the index of the application patterns, and where its lists came from. */
    record Settings(PatternMatcher matcher, List<ApplicationPattern> patterns, Map<ApplicationPattern, String> channels, Source synonyms, Source stopWords) {

        /** The access channels the pattern is for ("customer, employee"), or "" when it is for any. */
        String channel(ApplicationPattern pattern) {
            return channels.getOrDefault(pattern, "");
        }

        /**
         * The patterns closest to the text, best first (at most top), among those for the
         * service's access channel (see {@link #fitsChannel}). service: null when it is only typed.
         */
        PatternMatcher.Result<ApplicationPattern> suggest(String text, IArchimateElement service, int top) {
            PatternMatcher.Result<ApplicationPattern> all = matcher.suggest(text, patterns.size());
            return new PatternMatcher.Result<>(all.suggestions().stream().filter(s -> fitsChannel(service, channel(s.document()))).limit(top).toList(),
                    all.unknownWords());
        }
    }

    /** A service to find patterns for: typed, or an application service of a model (element). */
    record Service(String name, String documentation, IArchimateElement element) {

        String text() {
            return name + ". " + (documentation == null ? "" : documentation);
        }
    }

    private PatternSuggestions() {
    }

    /** Reads the lists and indexes the application patterns: done again at each Refresh. */
    static Settings load() throws Exception {
        Source synonyms = read(SYNONYMS);
        Source stopWords = read(STOP_WORDS);
        PatternMatcher.Analyzer analyzer = new PatternMatcher.Analyzer(PatternMatcher.parseSynonyms(synonyms.lines()),
                PatternMatcher.parseStopWords(stopWords.lines()));
        List<ApplicationPattern> patterns = Patterns.applicationPatterns();
        Map<ApplicationPattern, String> texts = new LinkedHashMap<>();
        Map<ApplicationPattern, String> channels = new LinkedHashMap<>();
        for(ApplicationPattern pattern : patterns) {
            texts.put(pattern, pattern.name() + ". " + pattern.documentation());
            IDiagramModelContainer root = Patterns.root(pattern);
            String channel = channelOf(root instanceof IDiagramModelArchimateObject figure ? figure.getArchimateElement() : (IProperties)root);
            if(!channel.isEmpty()) {
                channels.put(pattern, channel);
            }
        }
        return new Settings(new PatternMatcher(analyzer, texts), patterns, channels, synonyms, stopWords);
    }

    /** The access channels given by the object's properties, separated by commas, or "" when it has none. */
    static String channelOf(IProperties object) {
        return object == null ? "" : String.join(", ", object.getProperties().stream()
                .filter(p -> Channels.isChannel(p.getKey()) && p.getValue() != null && !p.getValue().isBlank()).map(p -> p.getValue().strip()).toList());
    }

    /**
     * Whether a pattern for the wanted access channels can be suggested for the service: one of
     * the service's channels is one of them ("customer" also fits customer.app). A pattern for no
     * channel in particular fits every service, and a service without a channel (or only typed)
     * fits every pattern: nothing says it is for another one.
     */
    static boolean fitsChannel(IArchimateElement service, String wanted) {
        String channel = channelOf(service);
        return wanted.isBlank() || channel.isEmpty() || Channels.matchesAny(StatusProperty.accessChannel().propertyName(), channel, wanted);
    }

    /** The config folder of the build (config-folder.txt in the jar), or null when it isn't on this computer. */
    static Path configFolder() {
        try(InputStream in = PatternSuggestions.class.getResourceAsStream("/config-folder.txt")) {
            if(in == null) {
                return null;
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            Path folder = text.isEmpty() || text.contains("${") ? null : Path.of(text, "model", "patterns", FOLDER);
            return folder != null && Files.isDirectory(folder) ? folder : null;
        }
        catch(Exception ex) {
            return null;
        }
    }

    /**
     * Where Preferences > Pattern matching saves the lists: the config folder of the build when
     * it is on this computer (so the build and git-ignored config keep them), else the plugin's
     * own folder in Archi's workspace.
     */
    static Path editableFolder() {
        Path config = configFolder();
        return config != null ? config : localFolder();
    }

    /** The plugin's folder in Archi's workspace (.metadata/.plugins/...), or null outside Archi. */
    static Path localFolder() {
        try {
            var bundle = org.osgi.framework.FrameworkUtil.getBundle(PatternSuggestions.class);
            return bundle == null ? null : org.eclipse.core.runtime.Platform.getStateLocation(bundle).toFile().toPath().resolve(FOLDER);
        }
        catch(RuntimeException ex) {
            return null;
        }
    }

    /** Saves a list file in {@link #editableFolder()}, creating the folder. Returns where. */
    static Path write(String name, String text) throws Exception {
        Path folder = editableFolder();
        if(folder == null) {
            throw new IllegalStateException("There is no folder to save " + name + " in.");
        }
        Files.createDirectories(folder);
        Path file = folder.resolve(name);
        Files.writeString(file, text.endsWith("\n") ? text : text + "\n", StandardCharsets.UTF_8);
        return file;
    }

    /**
     * A list file: from the config folder of the build, else the one saved by Preferences in
     * Archi's workspace, else the plugin's copy, else nothing.
     */
    static Source read(String name) throws Exception {
        for(Path folder : new Path[] {configFolder(), localFolder()}) {
            if(folder != null && Files.isRegularFile(folder.resolve(name))) {
                Path file = folder.resolve(name);
                return new Source(file.toString(), Files.readAllLines(file, StandardCharsets.UTF_8));
            }
        }
        try(InputStream in = PatternSuggestions.class.getResourceAsStream("/" + FOLDER + "/" + name)) {
            if(in == null) {
                return new Source("none (no " + name + ")", List.of());
            }
            List<String> lines = new ArrayList<>();
            try(BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                reader.lines().forEach(lines::add);
            }
            return new Source("the copy built into the plugin (config/model/" + FOLDER + "/" + name + " is not on this computer)", lines);
        }
    }

    /** The services of the text: one per line, "name: documentation"; a model service of that name brings its element. */
    static List<Service> parse(String text, IArchimateModel model) {
        Map<String, IArchimateElement> byName = new LinkedHashMap<>();
        if(model != null) {
            for(IArchimateElement element : services(model)) {
                byName.putIfAbsent(TemplateViews.normalize(element.getName()), element);
            }
        }
        List<Service> result = new ArrayList<>();
        for(String line : text.split("\\R")) {
            String row = line.strip();
            if(row.isEmpty() || row.startsWith("#")) {
                continue;
            }
            int colon = row.indexOf(':');
            String name = (colon < 0 ? row : row.substring(0, colon)).strip();
            String documentation = colon < 0 ? "" : row.substring(colon + 1).strip();
            if(name.isEmpty()) {
                continue;
            }
            IArchimateElement element = byName.get(TemplateViews.normalize(name));
            if(documentation.isEmpty() && element != null && element.getDocumentation() != null) {
                documentation = element.getDocumentation().strip();
            }
            result.add(new Service(name, documentation, element));
        }
        return result;
    }

    /** A service as one line of the text: "name: documentation" (on one line). */
    static String line(IArchimateElement element) {
        String documentation = element.getDocumentation() == null ? "" : element.getDocumentation().strip().replaceAll("\\s+", " ");
        return element.getName().strip() + (documentation.isEmpty() ? "" : ": " + documentation);
    }

    /** The application services of a model, in the model's order. */
    static List<IArchimateElement> services(IArchimateModel model) {
        List<IArchimateElement> result = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element && element.eClass() == IArchimatePackage.Literals.APPLICATION_SERVICE) {
                result.add(element);
            }
        }
        return result;
    }

    /** The sample services built into the plugin, as lines. */
    static String sampleLines() throws Exception {
        try(InputStream in = PatternSuggestions.class.getResourceAsStream(SAMPLE)) {
            if(in == null) {
                throw new IllegalStateException("The sample services are missing from the plugin (samples/application-services.archimate).");
            }
            List<String> lines = new ArrayList<>();
            for(IArchimateElement element : services(Patterns.load(in))) {
                lines.add(line(element));
            }
            return String.join("\n", lines);
        }
    }

    /** What Accept does, the edits doing it (empty when the link is already there), and the service's element. */
    record Accepted(String summary, List<EditsCommand.Edit> edits, IArchimateElement service) {
    }

    /**
     * Links the service to the pattern in the model: the application service (the service's own
     * element, else the model's of that name, else a new one) is associated with a grouping
     * named after the pattern (the model's, else a new one with the pattern's documentation and
     * the application-pattern property).
     */
    static Accepted accept(IArchimateModel model, Service service, ApplicationPattern pattern) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        List<String> said = new ArrayList<>();
        IArchimateElement element = service.element() != null && service.element().getArchimateModel() == model ? service.element() : null;
        if(element == null) {
            element = find(model, IArchimatePackage.Literals.APPLICATION_SERVICE, service.name());
        }
        if(element == null) {
            element = F.createApplicationService();
            element.setName(service.name());
            element.setDocumentation(service.documentation());
            add(model, element, edits);
            said.add("created the application service \"" + service.name() + "\"");
        }
        IArchimateElement grouping = find(model, IArchimatePackage.Literals.GROUPING, pattern.name());
        if(grouping == null) {
            grouping = F.createGrouping();
            grouping.setName(pattern.name());
            grouping.setDocumentation("Application pattern: " + pattern.documentation());
            IProperty property = F.createProperty(PROPERTY, pattern.name());
            grouping.getProperties().add(property);
            add(model, grouping, edits);
            said.add("created the grouping \"" + pattern.name() + "\" (the application pattern)");
        }
        for(IArchimateRelationship existing : element.getSourceRelationships()) {
            if(existing.eClass() == IArchimatePackage.Literals.ASSOCIATION_RELATIONSHIP && existing.getTarget() == grouping) {
                return new Accepted("\"" + element.getName() + "\" is already associated with \"" + grouping.getName() + "\".", List.of(), element);
            }
        }
        IArchimateRelationship association = F.createAssociationRelationship();
        association.setName("follows pattern");
        association.connect(element, grouping);
        IFolder relations = model.getDefaultFolderForObject(association);
        edits.add(new EditsCommand.Edit(() -> {
            relations.getElements().add(association);
            association.reconnect();
        }, () -> {
            association.disconnect();
            relations.getElements().remove(association);
        }));
        said.add("associated \"" + element.getName() + "\" with \"" + grouping.getName() + "\"");
        String summary = String.join(", ", said);
        return new Accepted(Character.toUpperCase(summary.charAt(0)) + summary.substring(1) + ".", edits, element);
    }

    /**
     * Accept on a view: the link as {@link #accept}, then the service drawn on the view (in a row
     * below, when it isn't on it yet) and the pattern applied to it (see
     * {@link ApplicationPatternApply}); a service drawn connected to it gets its applications
     * linked to the pattern's the same way. One list of edits.
     */
    static Accepted acceptOnView(IArchimateDiagramModel view, Service service, ApplicationPattern pattern) throws Exception {
        Accepted link = accept(view.getArchimateModel(), service, pattern);
        List<EditsCommand.Edit> edits = new ArrayList<>(link.edits());
        ApplicationPatternApply apply = new ApplicationPatternApply(view);
        IArchimateElement element = link.service();
        IDiagramModelArchimateObject figure = apply.figureOf(element);
        boolean drawn = figure == null;
        if(drawn) {
            figure = apply.placeService(element);
        }
        List<IArchimateElement> applications = apply.apply(element, figure, pattern, Patterns.root(pattern), List.of(), null);
        for(IArchimateRelationship between : apply.drawnLinks(element, IArchimatePackage.Literals.APPLICATION_SERVICE)) {
            boolean fromHere = between.getSource() == element;
            IArchimateElement other = (IArchimateElement)(fromHere ? between.getTarget() : between.getSource());
            List<IArchimateElement> others = apply.drawnRealizations(other);
            if(fromHere) {
                apply.linkApplications(between, applications, others);
            }
            else {
                apply.linkApplications(between, others, applications);
            }
        }
        edits.addAll(apply.edits);
        StringBuilder summary = new StringBuilder(link.summary());
        summary.append(drawn ? " Drew \"" + element.getName() + "\" on \"" + view.getName() + "\" and applied \"" + pattern.name() + "\""
                : " Applied \"" + pattern.name() + "\" on \"" + view.getName() + "\"");
        summary.append(apply.created.isEmpty() ? " (nothing new in the model)." : ": created " + String.join(", ", apply.created.stream().map(c -> "\"" + c + "\"").toList()) + ".");
        apply.notes.forEach(note -> summary.append(' ').append(note));
        return new Accepted(summary.toString(), edits, element);
    }

    private static void add(IArchimateModel model, IArchimateElement element, List<EditsCommand.Edit> edits) {
        IFolder folder = element.eClass() == IArchimatePackage.Literals.GROUPING ? model.getFolder(FolderType.OTHER)
                : model.getDefaultFolderForObject(element);
        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(element), () -> folder.getElements().remove(element)));
    }

    /** The model's element of the type with the name (case and extra spaces ignored), or null. */
    private static IArchimateElement find(IArchimateModel model, org.eclipse.emf.ecore.EClass type, String name) {
        String key = TemplateViews.normalize(name);
        for(var it = model.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if(object instanceof IArchimateElement element && element.eClass() == type && key.equals(TemplateViews.normalize(element.getName()))) {
                return element;
            }
        }
        return null;
    }
}
