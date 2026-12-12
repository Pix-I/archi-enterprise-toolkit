package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.emf.ecore.EObject;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IJunction;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * Connection rules per diagram type, built from config/model/rules/ (one file per type, turned into
 * /rules.xml inside this bundle by the build). See rules.md.
 * <p>
 * A diagram type is a free name, not tied to an Archi viewpoint: "Validate" has one
 * item per diagram type, and checks every connection drawn on the selected views
 * against that type's rules. Each rule describes a connection that breaks the rules:
 * it matches when the relationship type (one of the rule's), the source and target
 * element types and all the listed source and target properties (key and value)
 * match. Every rule a connection matches is reported, with the rule's severity
 * (info, warning or error) and, when the rule has one, a fix (see {@link RuleFixes}).
 * <p>
 * A view rule ({@link ViewRule}) checks the whole view instead: how many elements of some
 * types it may hold (e.g. at most 9 application components). An element rule
 * ({@link ElementRule}) checks each element drawn on the view: the properties it must have,
 * or a connection it must have on the view.
 * <p>
 * Property keys are compared ignoring upper and lower case; values exactly.
 */
public final class ConnectionRules {

    static final String CONFIG = "/rules.xml";

    public enum Severity {
        INFO, WARNING, ERROR;

        /** "Error" */
        public String label() {
            return name().charAt(0) + name().substring(1).toLowerCase();
        }
    }

    /**
     * A property a rule matches: the key, and the values that match. none: having no value
     * also matches (no property with that key, or only empty ones). contains: the value is a
     * comma-separated list ("customer, employee") that matches when one of its items is one
     * of the values, upper and lower case ignored. ignoreCase: the value is one of the values,
     * upper and lower case ignored. realizedBy: when not empty, the property is
     * read from the elements of these types that realize the element (a service's
     * component), and one of them matching is enough.
     */
    public record Property(String key, List<String> values, boolean none, boolean contains, boolean ignoreCase, Set<String> realizedBy) {

        public Property(String key, List<String> values, boolean none, boolean contains, Set<String> realizedBy) {
            this(key, values, none, contains, false, realizedBy);
        }

        public Property(String key, String value) {
            this(key, List.of(value), false);
        }

        public Property(String key, List<String> values, boolean none) {
            this(key, values, none, false, Set.of());
        }

        boolean matches(IProperties object) {
            if(!realizedBy.isEmpty()) {
                if(!(object instanceof IArchimateConcept concept)) {
                    return false;
                }
                List<IArchimateConcept> realizers = concept.getTargetRelationships().stream()
                        .filter(r -> r instanceof com.archimatetool.model.IRealizationRelationship
                                && realizedBy.contains(r.getSource().eClass().getName()))
                        .map(IArchimateRelationship::getSource).toList();
                return realizers.stream().anyMatch(this::matchesOwn);
            }
            return matchesOwn(object);
        }

        private boolean matchesOwn(IProperties object) {
            boolean anyValue = false;
            for(IProperty actual : object.getProperties()) {
                if(key.equalsIgnoreCase(actual.getKey())) {
                    if(contains ? containsOne(actual.getValue())
                            : ignoreCase ? values.stream().anyMatch(v -> v != null && v.equalsIgnoreCase(actual.getValue()))
                            : values.contains(actual.getValue())) {
                        return true;
                    }
                    anyValue |= actual.getValue() != null && !actual.getValue().isBlank();
                }
            }
            return none && !anyValue;
        }

        private boolean containsOne(String actual) {
            if(actual == null) {
                return false;
            }
            for(String item : actual.split(",")) {
                for(String value : values) {
                    if(value != null && item.trim().equalsIgnoreCase(value.trim())) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    public enum FixType {
        REMOVE("Remove"),
        UPDATE_PROPERTY("Update property"),
        UPDATE_RELATIONSHIP("Update relationship"),
        CREATE_OBJECT("Create object"),
        CHANGE_TYPE("Change type");

        private final String label;

        FixType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        static FixType of(String type) {
            return valueOf(type.toUpperCase().replace('-', '_'));
        }
    }

    /**
     * A rule's fix. Which fields are used depends on the type:
     * <ul>
     * <li>UPDATE_PROPERTY: element ("source" or "target"), key, value (proposed, may be null);</li>
     * <li>UPDATE_RELATIONSHIP: relationship (the type to change to);</li>
     * <li>CREATE_OBJECT: name ("{source}" and "{target}" are replaced by the ends' names),
     *     elementType, sourceRelationship and targetRelationship (null: the relationship's own type);</li>
     * <li>CHANGE_TYPE (element rules only): elementType (the type to change the element to).</li>
     * </ul>
     */
    public record Fix(FixType type, String element, String key, String value, String relationship,
            String name, String elementType, String sourceRelationship, String targetRelationship) {
    }

    /**
     * A connection rule. connectionProperties: properties the relationship must all have to
     * match. requiredProperties: when not empty, the rule matches only relationships missing
     * one of these properties (absent or empty).
     */
    public record Rule(String number, Set<String> sourceTypes, Set<String> relationships, Set<String> targetTypes,
            List<Property> sourceProperties, List<Property> targetProperties, List<Property> connectionProperties,
            List<String> requiredProperties, Severity severity, String reason, Fix fix) {

        boolean matches(IArchimateRelationship relationship) {
            return relationships.contains(relationship.eClass().getName())
                    && relationship.getSource() instanceof IArchimateElement source
                    && relationship.getTarget() instanceof IArchimateElement target
                    && sourceTypes.contains(source.eClass().getName())
                    && targetTypes.contains(target.eClass().getName())
                    && hasAll(source, sourceProperties)
                    && hasAll(target, targetProperties)
                    && hasAll(relationship, connectionProperties)
                    && (requiredProperties.isEmpty() || !missing(relationship, requiredProperties).isEmpty());
        }

        static boolean hasAll(IProperties element, List<Property> wanted) {
            for(Property property : wanted) {
                if(!property.matches(element)) {
                    return false;
                }
            }
            return true;
        }

        /** The keys the object lacks: no property with that key, or only empty values. */
        static List<String> missing(IProperties object, List<String> keys) {
            List<String> missing = new ArrayList<>();
            for(String key : keys) {
                boolean found = false;
                for(IProperty actual : object.getProperties()) {
                    if(key.equalsIgnoreCase(actual.getKey()) && actual.getValue() != null && !actual.getValue().isBlank()) {
                        found = true;
                        break;
                    }
                }
                if(!found) {
                    missing.add(key);
                }
            }
            return missing;
        }
    }

    /** A connection an element must have on the view: one of these relationships, to or from an element of these types. */
    public record Link(Set<String> relationships, Set<String> types) {
    }

    /**
     * An element rule: each element of these types (with all these properties) drawn on the
     * view must have the required properties, the required link when there is one, and a real
     * name when realName is set (see {@link ConnectionRules#defaultName}). A rule with a
     * Change type fix and none of these checks lists every such element, to change its type.
     */
    public record ElementRule(String number, Set<String> types, List<Property> properties, List<String> requiredProperties,
            Link requiredLink, boolean realName, Severity severity, String reason, Fix fix) {

        /** Whether the rule checks something, rather than only proposing a Change type fix. */
        boolean checks() {
            return realName || !requiredProperties.isEmpty() || requiredLink != null;
        }

        boolean applies(IArchimateElement element) {
            return types.contains(element.eClass().getName()) && Rule.hasAll(element, properties);
        }

        /** What the element lacks, e.g. "no Owner property", or null when it breaks nothing. */
        String broken(IArchimateElement element, Set<IArchimateRelationship> drawn) {
            List<String> problems = new ArrayList<>();
            if(realName && !(element instanceof IJunction)) {
                String name = element.getName() == null ? "" : element.getName().trim();
                if(name.isEmpty()) {
                    problems.add("no name");
                }
                else if(defaultName(element, name)) {
                    problems.add("default name, rename it");
                }
            }
            List<String> missing = Rule.missing(element, requiredProperties);
            if(!missing.isEmpty()) {
                problems.add("no " + String.join(", ", missing) + (missing.size() == 1 ? " property" : " properties"));
            }
            if(requiredLink != null && drawn.stream().noneMatch(r -> linked(element, r))) {
                problems.add(requiredLink.types().size() <= 3
                        ? "not linked to " + String.join(" or ", requiredLink.types().stream().sorted()
                                .map(t -> t.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase()).toList()) + " on the view"
                        : "not linked as required on the view");
            }
            if(!checks() && fix != null && fix.type() == FixType.CHANGE_TYPE && !element.eClass().getName().equals(fix.elementType())) {
                problems.add("use " + fix.elementType().replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase() + " instead");
            }
            return problems.isEmpty() ? null : String.join("; ", problems);
        }

        private boolean linked(IArchimateElement element, IArchimateRelationship relationship) {
            if(!requiredLink.relationships().contains(relationship.eClass().getName())) {
                return false;
            }
            return (relationship.getSource() == element && requiredLink.types().contains(relationship.getTarget().eClass().getName()))
                    || (relationship.getTarget() == element && requiredLink.types().contains(relationship.getSource().eClass().getName()));
        }
    }

    /** " (copy)", appended by Archi to a pasted or duplicated element's name, any number of times. */
    private static final java.util.regex.Pattern COPIES = java.util.regex.Pattern.compile("(\\s*\\(copy\\))+$", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Element type name -> its lower-case default names: "application component", and Archi's own (translated) name. */
    private static Map<String, Set<String>> defaultNames;

    /**
     * Whether the name is the default name Archi gives a new element ("Application Component",
     * "Node"...), upper and lower case ignored, with or without " (copy)" appended (once or
     * more). The element's own type's default name always counts; another type's only when it
     * has several words ("Application Component", kept when an element's type is changed), so
     * a business object can still be called "Contract" or "Product".
     */
    static boolean defaultName(IArchimateElement element, String name) {
        String stripped = COPIES.matcher(name.trim()).replaceAll("").trim().toLowerCase();
        if(stripped.isEmpty()) {
            return true; // a copy of an element without a name: "(copy)"
        }
        for(Map.Entry<String, Set<String>> type : defaultNames().entrySet()) {
            if(type.getValue().contains(stripped) && (type.getKey().equals(element.eClass().getName()) || stripped.contains(" "))) {
                return true;
            }
        }
        return false;
    }

    private static synchronized Map<String, Set<String>> defaultNames() {
        if(defaultNames == null) {
            Map<String, Set<String>> names = new LinkedHashMap<>();
            for(org.eclipse.emf.ecore.EClassifier classifier : com.archimatetool.model.IArchimatePackage.eINSTANCE.getEClassifiers()) {
                if(classifier instanceof org.eclipse.emf.ecore.EClass eClass && !eClass.isAbstract()
                        && com.archimatetool.model.IArchimatePackage.eINSTANCE.getArchimateElement().isSuperTypeOf(eClass)) {
                    Set<String> ofType = new java.util.HashSet<>();
                    ofType.add(eClass.getName().replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase());
                    try {
                        String label = com.archimatetool.editor.ui.ArchiLabelProvider.INSTANCE.getDefaultName(eClass);
                        if(label != null && !label.isBlank()) {
                            ofType.add(label.trim().toLowerCase());
                        }
                    }
                    catch(Throwable notRunningInArchi) {
                        // outside Archi (tests): the English name above
                    }
                    names.put(eClass.getName(), Set.copyOf(ofType));
                }
            }
            defaultNames = Collections.unmodifiableMap(names);
        }
        return defaultNames;
    }

    /** An element rule broken by an element drawn on a view, and what the element lacks. */
    public record ElementFinding(IArchimateElement element, ElementRule rule, String problem) {
    }

    /**
     * A view rule: how many elements of these types (with all these properties) a view may
     * hold, each element counted once however often it is drawn. min or max may be null.
     */
    public record ViewRule(String number, Set<String> types, List<Property> properties, Integer min, Integer max,
            Severity severity, String reason) {

        boolean counts(IArchimateElement element) {
            return types.contains(element.eClass().getName()) && Rule.hasAll(element, properties);
        }

        boolean broken(int count) {
            return (min != null && count < min) || (max != null && count > max);
        }

        /** "max 9", "min 1", "between 1 and 9" */
        public String limits() {
            if(min != null && max != null) {
                return min.equals(max) ? "exactly " + min : "between " + min + " and " + max;
            }
            return max != null ? "max " + max : "min " + min;
        }
    }

    /** A view rule broken by a view: how many elements it counted. */
    public record ViewFinding(ViewRule rule, int count) {
    }

    /** A rule broken by a relationship drawn on a view. */
    public record Finding(IArchimateRelationship relationship, Rule rule) {
    }

    /** The broken rules on one view, checked against a diagram type. */
    public record ViewResult(IArchimateDiagramModel view, String diagramType, List<Finding> findings, List<ViewFinding> viewFindings,
            List<ElementFinding> elementFindings) {
    }

    private static ConnectionRules instance;

    /** Diagram type name -> its rules, in file order. */
    private final Map<String, List<Rule>> diagramTypes;
    /** Diagram type name -> its view rules, in file order. */
    private final Map<String, List<ViewRule>> viewRules;
    /** Diagram type name -> its element rules, in file order. */
    private final Map<String, List<ElementRule>> elementRules;

    ConnectionRules(Map<String, List<Rule>> diagramTypes) {
        this(diagramTypes, Map.of(), Map.of());
    }

    ConnectionRules(Map<String, List<Rule>> diagramTypes, Map<String, List<ViewRule>> viewRules,
            Map<String, List<ElementRule>> elementRules) {
        this.diagramTypes = Collections.unmodifiableMap(new LinkedHashMap<>(diagramTypes));
        this.viewRules = Collections.unmodifiableMap(new LinkedHashMap<>(viewRules));
        this.elementRules = Collections.unmodifiableMap(new LinkedHashMap<>(elementRules));
    }

    /** The rules built into this bundle (read once). */
    public static synchronized ConnectionRules get() throws Exception {
        if(instance == null) {
            instance = load();
        }
        return instance;
    }

    static ConnectionRules load() throws Exception {
        try(InputStream in = ConnectionRules.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return new ConnectionRules(Map.of());
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            Map<String, List<Rule>> diagramTypes = new LinkedHashMap<>();
            Map<String, List<ViewRule>> viewRules = new LinkedHashMap<>();
            Map<String, List<ElementRule>> elementRules = new LinkedHashMap<>();
            for(Element diagramType : children(root, "diagramType")) {
                List<Rule> rules = new ArrayList<>();
                for(Element rule : children(diagramType, "rule")) {
                    rules.add(new Rule(
                            rule.getAttribute("number"),
                            Set.of(rule.getAttribute("sourceTypes").split(" ")),
                            Set.of(rule.getAttribute("relationships").split(" ")),
                            Set.of(rule.getAttribute("targetTypes").split(" ")),
                            properties(rule, "source"),
                            properties(rule, "target"),
                            properties(rule, "connection"),
                            required(rule),
                            Severity.valueOf(rule.getAttribute("severity").toUpperCase()),
                            rule.hasAttribute("reason") ? rule.getAttribute("reason") : null,
                            fix(rule)));
                }
                List<ViewRule> viewRulesOfType = new ArrayList<>();
                for(Element rule : children(diagramType, "viewRule")) {
                    viewRulesOfType.add(new ViewRule(
                            rule.getAttribute("number"),
                            Set.of(rule.getAttribute("types").split(" ")),
                            properties(rule, "source"),
                            rule.hasAttribute("min") ? Integer.valueOf(rule.getAttribute("min")) : null,
                            rule.hasAttribute("max") ? Integer.valueOf(rule.getAttribute("max")) : null,
                            Severity.valueOf(rule.getAttribute("severity").toUpperCase()),
                            rule.hasAttribute("reason") ? rule.getAttribute("reason") : null));
                }
                List<ElementRule> elementRulesOfType = new ArrayList<>();
                for(Element rule : children(diagramType, "elementRule")) {
                    List<Element> links = children(rule, "link");
                    elementRulesOfType.add(new ElementRule(
                            rule.getAttribute("number"),
                            Set.of(rule.getAttribute("types").split(" ")),
                            properties(rule, "source"),
                            required(rule),
                            links.isEmpty() ? null : new Link(Set.of(links.get(0).getAttribute("relationships").split(" ")),
                                    Set.of(links.get(0).getAttribute("types").split(" "))),
                            "true".equals(rule.getAttribute("realName")),
                            Severity.valueOf(rule.getAttribute("severity").toUpperCase()),
                            rule.hasAttribute("reason") ? rule.getAttribute("reason") : null,
                            fix(rule)));
                }
                diagramTypes.put(diagramType.getAttribute("name"), List.copyOf(rules));
                viewRules.put(diagramType.getAttribute("name"), List.copyOf(viewRulesOfType));
                elementRules.put(diagramType.getAttribute("name"), List.copyOf(elementRulesOfType));
            }
            return new ConnectionRules(diagramTypes, viewRules, elementRules);
        }
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for(int i = 0; i < nodes.getLength(); i++) {
            if(nodes.item(i).getNodeType() == Node.ELEMENT_NODE && name.equals(nodes.item(i).getNodeName())) {
                result.add((Element)nodes.item(i));
            }
        }
        return result;
    }

    private static Fix fix(Element rule) {
        List<Element> fixes = children(rule, "fix");
        if(fixes.isEmpty()) {
            return null;
        }
        Element fix = fixes.get(0);
        return new Fix(FixType.of(fix.getAttribute("type")), attribute(fix, "element"), attribute(fix, "key"),
                attribute(fix, "value"), attribute(fix, "relationship"), attribute(fix, "name"), attribute(fix, "elementType"),
                attribute(fix, "sourceRelationship"), attribute(fix, "targetRelationship"));
    }

    private static String attribute(Element element, String name) {
        return element.hasAttribute(name) ? element.getAttribute(name) : null;
    }

    private static List<Property> properties(Element rule, String end) {
        return children(rule, end).stream().map(e -> {
            List<String> values = new ArrayList<>();
            if(e.hasAttribute("value")) {
                values.add(e.getAttribute("value"));
            }
            children(e, "value").forEach(v -> values.add(v.getTextContent()));
            return new Property(e.getAttribute("key"), List.copyOf(values), "true".equals(e.getAttribute("none")),
                    "contains".equals(e.getAttribute("match")), "ignoreCase".equals(e.getAttribute("match")),
                    e.hasAttribute("realizedBy") ? Set.of(e.getAttribute("realizedBy").split(" ")) : Set.of());
        }).toList();
    }

    private static List<String> required(Element rule) {
        return children(rule, "required").stream().map(e -> e.getAttribute("key")).toList();
    }

    public boolean isEmpty() {
        return diagramTypes.isEmpty();
    }

    /** The diagram types that have rules, in file order. */
    public List<String> diagramTypes() {
        return List.copyOf(diagramTypes.keySet());
    }

    /** The rules for a diagram type (empty when it has none). */
    public List<Rule> rulesFor(String diagramType) {
        List<Rule> rules = diagramType == null ? null : diagramTypes.get(diagramType);
        return rules == null ? List.of() : rules;
    }

    /** The view rules for a diagram type (empty when it has none). */
    public List<ViewRule> viewRulesFor(String diagramType) {
        List<ViewRule> rules = diagramType == null ? null : viewRules.get(diagramType);
        return rules == null ? List.of() : rules;
    }

    /** The element rules for a diagram type (empty when it has none). */
    public List<ElementRule> elementRulesFor(String diagramType) {
        List<ElementRule> rules = diagramType == null ? null : elementRules.get(diagramType);
        return rules == null ? List.of() : rules;
    }

    /** The rules of the diagram type this relationship breaks, in file order. */
    public List<Rule> broken(String diagramType, IArchimateRelationship relationship) {
        return rulesFor(diagramType).stream().filter(rule -> rule.matches(relationship)).toList();
    }

    /** The rules broken by the connections between elements drawn on the view (each relationship once). */
    public ViewResult check(IArchimateDiagramModel view, String diagramType) {
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if(object instanceof IDiagramModelArchimateConnection connection
                    && connection.getArchimateRelationship() instanceof IArchimateRelationship relationship
                    && relationship.getSource() instanceof IArchimateElement
                    && relationship.getTarget() instanceof IArchimateElement) {
                relationships.add(relationship);
            }
        }
        List<Finding> findings = new ArrayList<>();
        for(IArchimateRelationship relationship : relationships) {
            for(Rule rule : broken(diagramType, relationship)) {
                findings.add(new Finding(relationship, rule));
            }
        }
        Set<IArchimateElement> elements = new LinkedHashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object && object.getArchimateElement() != null) {
                elements.add(object.getArchimateElement());
            }
        }
        List<ViewFinding> viewFindings = new ArrayList<>();
        for(ViewRule rule : viewRulesFor(diagramType)) {
            int count = (int)elements.stream().filter(rule::counts).count();
            if(rule.broken(count)) {
                viewFindings.add(new ViewFinding(rule, count));
            }
        }
        List<ElementFinding> elementFindings = new ArrayList<>();
        for(ElementRule rule : elementRulesFor(diagramType)) {
            for(IArchimateElement element : elements) {
                String problem = rule.applies(element) ? rule.broken(element, relationships) : null;
                if(problem != null) {
                    elementFindings.add(new ElementFinding(element, rule, problem));
                }
            }
        }
        return new ViewResult(view, diagramType, List.copyOf(findings), List.copyOf(viewFindings), List.copyOf(elementFindings));
    }
}
