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

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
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
 * types it may hold (e.g. at most 9 application components).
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

    public record Property(String key, String value) {
    }

    public enum FixType {
        REMOVE("Remove"),
        UPDATE_PROPERTY("Update property"),
        UPDATE_RELATIONSHIP("Update relationship"),
        CREATE_OBJECT("Create object");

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
     *     elementType, sourceRelationship and targetRelationship (null: the relationship's own type).</li>
     * </ul>
     */
    public record Fix(FixType type, String element, String key, String value, String relationship,
            String name, String elementType, String sourceRelationship, String targetRelationship) {
    }

    public record Rule(int number, Set<String> sourceTypes, Set<String> relationships, Set<String> targetTypes,
            List<Property> sourceProperties, List<Property> targetProperties, Severity severity, String reason, Fix fix) {

        boolean matches(IArchimateRelationship relationship) {
            return relationships.contains(relationship.eClass().getName())
                    && relationship.getSource() instanceof IArchimateElement source
                    && relationship.getTarget() instanceof IArchimateElement target
                    && sourceTypes.contains(source.eClass().getName())
                    && targetTypes.contains(target.eClass().getName())
                    && hasAll(source, sourceProperties)
                    && hasAll(target, targetProperties);
        }

        static boolean hasAll(IProperties element, List<Property> wanted) {
            for(Property property : wanted) {
                boolean found = false;
                for(IProperty actual : element.getProperties()) {
                    if(property.key().equals(actual.getKey()) && property.value().equals(actual.getValue())) {
                        found = true;
                        break;
                    }
                }
                if(!found) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * A view rule: how many elements of these types (with all these properties) a view may
     * hold, each element counted once however often it is drawn. min or max may be null.
     */
    public record ViewRule(int number, Set<String> types, List<Property> properties, Integer min, Integer max,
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
    public record ViewResult(IArchimateDiagramModel view, String diagramType, List<Finding> findings, List<ViewFinding> viewFindings) {
    }

    private static ConnectionRules instance;

    /** Diagram type name -> its rules, in file order. */
    private final Map<String, List<Rule>> diagramTypes;
    /** Diagram type name -> its view rules, in file order. */
    private final Map<String, List<ViewRule>> viewRules;

    ConnectionRules(Map<String, List<Rule>> diagramTypes) {
        this(diagramTypes, Map.of());
    }

    ConnectionRules(Map<String, List<Rule>> diagramTypes, Map<String, List<ViewRule>> viewRules) {
        this.diagramTypes = Collections.unmodifiableMap(new LinkedHashMap<>(diagramTypes));
        this.viewRules = Collections.unmodifiableMap(new LinkedHashMap<>(viewRules));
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
            for(Element diagramType : children(root, "diagramType")) {
                List<Rule> rules = new ArrayList<>();
                for(Element rule : children(diagramType, "rule")) {
                    rules.add(new Rule(
                            Integer.parseInt(rule.getAttribute("number")),
                            Set.of(rule.getAttribute("sourceTypes").split(" ")),
                            Set.of(rule.getAttribute("relationships").split(" ")),
                            Set.of(rule.getAttribute("targetTypes").split(" ")),
                            properties(rule, "source"),
                            properties(rule, "target"),
                            Severity.valueOf(rule.getAttribute("severity").toUpperCase()),
                            rule.hasAttribute("reason") ? rule.getAttribute("reason") : null,
                            fix(rule)));
                }
                List<ViewRule> viewRulesOfType = new ArrayList<>();
                for(Element rule : children(diagramType, "viewRule")) {
                    viewRulesOfType.add(new ViewRule(
                            Integer.parseInt(rule.getAttribute("number")),
                            Set.of(rule.getAttribute("types").split(" ")),
                            properties(rule, "source"),
                            rule.hasAttribute("min") ? Integer.valueOf(rule.getAttribute("min")) : null,
                            rule.hasAttribute("max") ? Integer.valueOf(rule.getAttribute("max")) : null,
                            Severity.valueOf(rule.getAttribute("severity").toUpperCase()),
                            rule.hasAttribute("reason") ? rule.getAttribute("reason") : null));
                }
                diagramTypes.put(diagramType.getAttribute("name"), List.copyOf(rules));
                viewRules.put(diagramType.getAttribute("name"), List.copyOf(viewRulesOfType));
            }
            return new ConnectionRules(diagramTypes, viewRules);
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
        return children(rule, end).stream().map(e -> new Property(e.getAttribute("key"), e.getAttribute("value"))).toList();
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
        return new ViewResult(view, diagramType, List.copyOf(findings), List.copyOf(viewFindings));
    }
}
