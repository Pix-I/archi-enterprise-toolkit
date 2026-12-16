package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.util.ArchimateResourceFactory;

/**
 * The templates of config/model/patterns.json: technical patterns (template =
 * technical-pattern), application patterns, technology stacks and view templates of the
 * patterns model ("archimate.model"), each named after its view or grouping. The build checks the model and
 * puts it in the jar as patterns.archimate, with the list of patterns in patterns.xml. Sync patterns
 * replaces them with those of the patterns repository's release branch ({@link PatternFiles}),
 * then {@link #reload()} makes them read again.
 * <p>
 * On a pattern view, the elements named {source} and {target} stand for the two ends of
 * the relationship the pattern is applied to (see {@link PatternApply}).
 */
public final class Patterns {

    static final String CONFIG_NAME = "patterns.xml";
    static final String MODEL_NAME = "patterns.archimate";

    /**
     * A pattern's target: key "target" for {target}, "target1", "target2"... for a pattern with
     * several targets ({target1}, {target2}...), and its element type.
     */
    public record Target(String key, String type) {
    }

    /**
     * A pattern: its view in the patterns model, the element type of {source}, and its targets:
     * one ({target}: targetType) or several ({target1}, {target2}...: targets, targetType being
     * the first one's). Several targets: the pattern is applied to as many relationships from one
     * source, one to each target.
     */
    public record Pattern(String name, String viewId, String sourceType, String targetType, String scopeId,
            Set<String> relationships, List<EndRule> match, List<Target> targets) {

        /** A pattern with one target ({target}). */
        public Pattern(String name, String viewId, String sourceType, String targetType, String scopeId,
                Set<String> relationships, List<EndRule> match) {
            this(name, viewId, sourceType, targetType, scopeId, relationships, match, List.of(new Target("target", targetType)));
        }

        /** A pattern made of a whole view. */
        public Pattern(String name, String viewId, String sourceType, String targetType) {
            this(name, viewId, sourceType, targetType, "");
        }

        /** A pattern without matching rules. */
        public Pattern(String name, String viewId, String sourceType, String targetType, String scopeId) {
            this(name, viewId, sourceType, targetType, scopeId, Set.of(), List.of());
        }

        /** Whether it has several targets ({target1}, {target2}...). */
        public boolean multi() {
            return targets.size() > 1;
        }

        /** How many matching rules it has (connectionType counts as one): Generate applies only patterns with some. */
        public int rules() {
            return (relationships == null || relationships.isEmpty() ? 0 : 1) + (match == null ? 0 : match.size());
        }

        /**
         * Whether the pattern fits the relationship: its ends have {source}'s and {target}'s
         * types, it is of one of the connectionType types (when given), and the relationship and
         * each end have the properties its rules ask for (case ignored, comma lists, access
         * channel specifications). Never for a pattern with several targets: see {@link #assign}.
         */
        public boolean fits(IArchimateRelationship relationship) {
            return !multi() && fits(relationship, targets.get(0), true);
        }

        /**
         * Whether the relationship fits as the one to the target: the source's and the target's
         * types, and with rules, the connectionType, the relationship's own rules and those of the
         * source and of this target (another target's rules don't count).
         */
        public boolean fits(IArchimateRelationship relationship, Target target, boolean rules) {
            if(!relationship.getSource().eClass().getName().equals(sourceType) || !relationship.getTarget().eClass().getName().equals(target.type())) {
                return false;
            }
            if(!rules) {
                return true;
            }
            if(relationships != null && !relationships.isEmpty() && !relationships.contains(relationship.eClass().getName())) {
                return false;
            }
            for(EndRule rule : match == null ? List.<EndRule>of() : match) {
                IArchimateConcept end = "source".equals(rule.end()) ? relationship.getSource()
                        : "relationship".equals(rule.end()) ? relationship
                        : rule.end().equals(target.key()) ? relationship.getTarget() : null;
                if(end != null && !Channels.fitsRule(end.getProperties(), rule.key(), rule.value())) {
                    return false;
                }
            }
            return true;
        }

        /**
         * The relationships (all from one source) for each target, each relationship used once,
         * or null when some target has none that fits. With rules, the matching rules count too
         * (Generate); without, only the types (Apply pattern). The first fitting relationship is
         * taken for each target, in the targets' order, trying others when the rest can't fit.
         */
        public java.util.Map<String, IArchimateRelationship> assign(List<IArchimateRelationship> fromSource, boolean rules) {
            java.util.Map<String, IArchimateRelationship> chosen = new java.util.LinkedHashMap<>();
            return assign(0, fromSource, rules, chosen) ? chosen : null;
        }

        private boolean assign(int index, List<IArchimateRelationship> candidates, boolean rules, java.util.Map<String, IArchimateRelationship> chosen) {
            if(index == targets.size()) {
                return true;
            }
            Target target = targets.get(index);
            for(IArchimateRelationship relationship : candidates) {
                if(!chosen.containsValue(relationship) && fits(relationship, target, rules)) {
                    chosen.put(target.key(), relationship);
                    if(assign(index + 1, candidates, rules, chosen)) {
                        return true;
                    }
                    chosen.remove(target.key());
                }
            }
            return false;
        }
    }

    /** A pattern's matching rule: a property the source, the target or the relationship itself must have. */
    public record EndRule(String end, String key, String value) {
    }

    /** A property a technology stack's {source} has: an element must have it for the template to fit. */
    public record Match(String key, String value) {
    }

    /**
     * A technology stack template: its view in the patterns model, the element type of its
     * {source}, and the properties an element of that type must have for it to fit.
     */
    public record Stack(String name, String viewId, String sourceType, List<Match> match, String scopeId, Set<String> types) {

        /** A technology stack made of a whole view, fitting {source}'s type. */
        public Stack(String name, String viewId, String sourceType, List<Match> match) {
            this(name, viewId, sourceType, match, "", Set.of(sourceType));
        }

        /** A technology stack fitting {source}'s type. */
        public Stack(String name, String viewId, String sourceType, List<Match> match, String scopeId) {
            this(name, viewId, sourceType, match, scopeId, Set.of(sourceType));
        }

        /**
         * Whether the template fits the element: one of its element types (elementType,
         * default {source}'s), and every rule of the view or grouping (name and value case
         * ignored; a comma-separated value fits when one item does).
         */
        public boolean fits(IArchimateElement element) {
            if(!(types == null || types.isEmpty() ? Set.of(sourceType) : types).contains(element.eClass().getName())) {
                return false;
            }
            for(Match m : match) {
                if(!Channels.fitsRule(element.getProperties(), m.key(), m.value())) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * An application pattern (template = application-pattern): a standard way of building an
     * application service. Suggest application patterns matches services against its name and
     * documentation.
     */
    public record ApplicationPattern(String name, String viewId, String scopeId, String documentation) {
    }

    /** A view template: its view in the patterns model, and the diagram type it is used for. */
    public record ViewTemplate(String name, String viewId, String diagramType) {
    }

    private static List<Pattern> patterns;
    private static List<Stack> stacks;
    private static List<ViewTemplate> viewTemplates;
    private static List<ApplicationPattern> applicationPatterns;
    private static IArchimateModel model;

    private Patterns() {
    }

    /** Forgets what was read, so the next use reads the patterns again (after Sync patterns). */
    public static synchronized void reload() {
        patterns = null;
        stacks = null;
        viewTemplates = null;
        applicationPatterns = null;
        model = null;
    }

    /** The patterns built into this bundle, in the model's order (read once). */
    public static synchronized List<Pattern> get() throws Exception {
        if(patterns == null) {
            patterns = load();
        }
        return patterns;
    }

    /** The technology stack templates built into this bundle, in the model's order (read once). */
    public static synchronized List<Stack> stacks() throws Exception {
        if(stacks == null) {
            stacks = loadStacks();
        }
        return stacks;
    }

    /** The view templates built into this bundle (read once). */
    public static synchronized List<ViewTemplate> viewTemplates() throws Exception {
        if(viewTemplates == null) {
            List<ViewTemplate> result = new ArrayList<>();
            try(InputStream in = PatternFiles.open(CONFIG_NAME)) {
                if(in != null) {
                    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                    NodeList nodes = factory.newDocumentBuilder().parse(in).getDocumentElement().getElementsByTagName("viewTemplate");
                    for(int i = 0; i < nodes.getLength(); i++) {
                        Element template = (Element)nodes.item(i);
                        result.add(new ViewTemplate(template.getAttribute("name"), template.getAttribute("view"), template.getAttribute("diagramType")));
                    }
                }
            }
            viewTemplates = List.copyOf(result);
        }
        return viewTemplates;
    }

    /** The application patterns built into this bundle, in the model's order (read once). */
    public static synchronized List<ApplicationPattern> applicationPatterns() throws Exception {
        if(applicationPatterns == null) {
            List<ApplicationPattern> result = new ArrayList<>();
            try(InputStream in = PatternFiles.open(CONFIG_NAME)) {
                if(in != null) {
                    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                    NodeList nodes = factory.newDocumentBuilder().parse(in).getDocumentElement().getElementsByTagName("application-pattern");
                    for(int i = 0; i < nodes.getLength(); i++) {
                        Element pattern = (Element)nodes.item(i);
                        result.add(new ApplicationPattern(pattern.getAttribute("name"), pattern.getAttribute("view"), pattern.getAttribute("scope"),
                                pattern.getTextContent().strip()));
                    }
                }
            }
            applicationPatterns = List.copyOf(result);
        }
        return applicationPatterns;
    }

    /** The view template of a diagram type (case and extra spaces ignored), or null. */
    public static ViewTemplate templateFor(String diagramType) throws Exception {
        if(diagramType == null) {
            return null;
        }
        String key = diagramType.strip().replaceAll("\\s+", " ");
        for(ViewTemplate template : viewTemplates()) {
            if(template.diagramType().strip().replaceAll("\\s+", " ").equalsIgnoreCase(key)) {
                return template;
            }
        }
        return null;
    }

    /** Replaces the view templates and the patterns model (tests). */
    static synchronized void useViewTemplates(List<ViewTemplate> templates, IArchimateModel model) {
        Patterns.viewTemplates = templates;
        Patterns.model = model;
    }

    /** The view template's view in the patterns model. */
    public static IArchimateDiagramModel view(ViewTemplate template) throws Exception {
        for(var it = model().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && template.viewId().equals(view.getId())) {
                return view;
            }
        }
        throw new IllegalStateException("The view of the view template \"" + template.name() + "\" is missing from the patterns model.");
    }

    static List<Stack> loadStacks() throws Exception {
        try(InputStream in = PatternFiles.open(CONFIG_NAME)) {
            if(in == null) {
                return List.of();
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            NodeList nodes = factory.newDocumentBuilder().parse(in).getDocumentElement().getElementsByTagName("stack");
            List<Stack> result = new ArrayList<>();
            for(int i = 0; i < nodes.getLength(); i++) {
                Element stack = (Element)nodes.item(i);
                List<Match> match = new ArrayList<>();
                NodeList matches = stack.getElementsByTagName("match");
                for(int k = 0; k < matches.getLength(); k++) {
                    Element m = (Element)matches.item(k);
                    match.add(new Match(m.getAttribute("key"), m.getAttribute("value")));
                }
                java.util.Set<String> types = new java.util.LinkedHashSet<>();
                for(String type : stack.getAttribute("types").split("\\s+")) {
                    if(!type.isBlank()) {
                        types.add(type);
                    }
                }
                if(types.isEmpty()) {
                    types.add(stack.getAttribute("source"));
                }
                result.add(new Stack(stack.getAttribute("name"), stack.getAttribute("view"), stack.getAttribute("source"), List.copyOf(match),
                        stack.getAttribute("scope"), java.util.Set.copyOf(types)));
            }
            return List.copyOf(result);
        }
    }

    static List<Pattern> load() throws Exception {
        try(InputStream in = PatternFiles.open(CONFIG_NAME)) {
            if(in == null) {
                return List.of();
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            NodeList nodes = factory.newDocumentBuilder().parse(in).getDocumentElement().getElementsByTagName("pattern");
            List<Pattern> result = new ArrayList<>();
            for(int i = 0; i < nodes.getLength(); i++) {
                Element pattern = (Element)nodes.item(i);
                List<EndRule> rules = new ArrayList<>();
                NodeList matches = pattern.getElementsByTagName("match");
                for(int j = 0; j < matches.getLength(); j++) {
                    Element m = (Element)matches.item(j);
                    rules.add(new EndRule(m.getAttribute("end"), m.getAttribute("key"), m.getAttribute("value")));
                }
                String relationships = pattern.getAttribute("relationships").strip();
                // several targets: <target key="target1" type="..."/>...; one: the target attribute
                List<Target> targets = new ArrayList<>();
                NodeList listed = pattern.getElementsByTagName("target");
                for(int j = 0; j < listed.getLength(); j++) {
                    Element t = (Element)listed.item(j);
                    targets.add(new Target(t.getAttribute("key"), t.getAttribute("type")));
                }
                if(targets.isEmpty()) {
                    targets.add(new Target("target", pattern.getAttribute("target")));
                }
                result.add(new Pattern(pattern.getAttribute("name"), pattern.getAttribute("view"),
                        pattern.getAttribute("source"), targets.get(0).type(), pattern.getAttribute("scope"),
                        relationships.isEmpty() ? Set.of() : Set.of(relationships.split("\\s+")), List.copyOf(rules), List.copyOf(targets)));
            }
            return List.copyOf(result);
        }
    }

    /** The pattern with this name, or null. */
    public static Pattern named(String name) throws Exception {
        for(Pattern pattern : get()) {
            if(pattern.name().equals(name)) {
                return pattern;
            }
        }
        return null;
    }

    /** The patterns model, read once from the jar. It is never opened in Archi's model tree. */
    public static synchronized IArchimateModel model() throws Exception {
        if(model == null) {
            try(InputStream in = PatternFiles.open(MODEL_NAME)) {
                if(in == null) {
                    throw new IllegalStateException(PatternFiles.source() != null
                            ? "The patterns model is missing from the patterns downloaded from the release branch: run Sync patterns again, or ask the patterns team to publish patterns.archimate."
                            : "The patterns model is missing from the plugin: check config/model/patterns.json and rebuild."
                            + " If the build warned that it can't read the patterns model, run Archi Toolbox > Remove images from project... on it, save it and rebuild.");
                }
                model = load(in);
            }
        }
        return model;
    }

    /** Reads an Archi model (.archimate, without images). */
    static IArchimateModel load(InputStream in) throws Exception {
        Resource resource = ArchimateResourceFactory.createNewResource(URI.createURI("patterns.archimate"));
        resource.load(in, null);
        return (IArchimateModel)resource.getContents().get(0);
    }

    /** Replaces the patterns model (tests). */
    static synchronized void use(List<Pattern> patterns, IArchimateModel model) {
        Patterns.patterns = patterns;
        Patterns.model = model;
    }

    /** Replaces the technology stack templates and the patterns model (tests). */
    static synchronized void useStacks(List<Stack> stacks, IArchimateModel model) {
        Patterns.stacks = stacks;
        Patterns.model = model;
    }

    /** The technology stack template's view in the patterns model. */
    public static IArchimateDiagramModel view(Stack stack) throws Exception {
        for(var it = model().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && stack.viewId().equals(view.getId())) {
                return view;
            }
        }
        throw new IllegalStateException("The view of the technology stack \"" + stack.name() + "\" is missing from the patterns model.");
    }

    /**
     * What a pattern or stack is made of: its view, or, for one held by a grouping, the
     * grouping's figure on that view (scopeId).
     */
    static IDiagramModelContainer root(IArchimateDiagramModel view, String scopeId, String name) {
        if(scopeId == null || scopeId.isEmpty()) {
            return view;
        }
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && scopeId.equals(figure.getId())) {
                return figure;
            }
        }
        throw new IllegalStateException("The grouping of \"" + name + "\" is missing from its view in the patterns model.");
    }

    /**
     * What a validation rule is drawn as in the patterns model: its view, or its grouping on the
     * view. Null when the plugin has no patterns model or the rule's view is missing from it.
     */
    public static IDiagramModelContainer root(ConnectionRules.Info rule) {
        try {
            for(var it = model().eAllContents(); it.hasNext();) {
                if(it.next() instanceof IArchimateDiagramModel view && rule.viewId().equals(view.getId())) {
                    return root(view, rule.groupingId(), rule.name());
                }
            }
        }
        catch(Exception ex) {
            org.eclipse.core.runtime.ILog.of(Patterns.class).warn("No picture for the rule " + rule.name() + ": " + ex.getMessage());
        }
        return null;
    }

    /** What the pattern is made of: its view, or its grouping on the view. */
    public static IDiagramModelContainer root(Pattern pattern) throws Exception {
        return root(view(pattern), pattern.scopeId(), pattern.name());
    }

    /** What the technology stack is made of: its view, or its grouping on the view. */
    public static IDiagramModelContainer root(Stack stack) throws Exception {
        return root(view(stack), stack.scopeId(), stack.name());
    }

    /** What the application pattern is made of: its view, or its grouping on the view. */
    public static IDiagramModelContainer root(ApplicationPattern pattern) throws Exception {
        for(var it = model().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && pattern.viewId().equals(view.getId())) {
                return root(view, pattern.scopeId(), pattern.name());
            }
        }
        throw new IllegalStateException("The view of the application pattern \"" + pattern.name() + "\" is missing from the patterns model.");
    }

    /** The pattern's view in the patterns model. */
    public static IArchimateDiagramModel view(Pattern pattern) throws Exception {
        for(var it = model().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && pattern.viewId().equals(view.getId())) {
                return view;
            }
        }
        throw new IllegalStateException("The view of the pattern \"" + pattern.name() + "\" is missing from the patterns model.");
    }
}
