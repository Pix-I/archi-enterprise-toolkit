package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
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
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * Connection rules per viewpoint, built from config/model/rules.json (turned into
 * /rules.xml inside this bundle by the build).
 * <p>
 * For a view, every connection drawn on it is checked against the rules of the
 * view's viewpoint. The first rule that matches (in file order) decides:
 * <ul>
 * <li>"yes": allowed;</li>
 * <li>"no": not allowed;</li>
 * <li>"exception": allowed as an exception, reported so it can be reviewed.</li>
 * </ul>
 * A rule matches when the relationship type, the source and target element types
 * and all the listed source and target properties (key and value) match.
 * Connections no rule matches are allowed, and reported as not covered.
 */
public final class ConnectionRules {

    static final String CONFIG = "/rules.xml";

    public enum Allowed {
        YES, NO, EXCEPTION
    }

    public record Property(String key, String value) {
    }

    public record Rule(int number, Set<String> sourceTypes, String relationship, Set<String> targetTypes,
            List<Property> sourceProperties, List<Property> targetProperties, Allowed allowed, String reason) {

        boolean matches(IArchimateRelationship relationship) {
            return relationship.eClass().getName().equals(this.relationship)
                    && relationship.getSource() instanceof IArchimateElement source
                    && relationship.getTarget() instanceof IArchimateElement target
                    && sourceTypes.contains(source.eClass().getName())
                    && targetTypes.contains(target.eClass().getName())
                    && hasAll(source, sourceProperties)
                    && hasAll(target, targetProperties);
        }

        private static boolean hasAll(IProperties element, List<Property> wanted) {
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

    /** The outcome for one relationship on a view; rule is null when no rule covers it. */
    public record Finding(IArchimateRelationship relationship, Rule rule) {

        public Allowed allowed() {
            return rule == null ? Allowed.YES : rule.allowed();
        }

        public boolean covered() {
            return rule != null;
        }
    }

    /** The outcome for one view; viewpointName is null when the view's viewpoint has no rules. */
    public record ViewResult(IArchimateDiagramModel view, String viewpointName, List<Finding> findings) {

        public List<Finding> with(Allowed allowed) {
            return findings.stream().filter(f -> f.covered() && f.allowed() == allowed).toList();
        }

        public List<Finding> notCovered() {
            return findings.stream().filter(f -> !f.covered()).toList();
        }
    }

    private record Viewpoint(String name, List<Rule> rules) {
    }

    private static ConnectionRules instance;

    private final Map<String, Viewpoint> viewpoints;

    ConnectionRules(Map<String, Viewpoint> viewpoints) {
        this.viewpoints = Map.copyOf(viewpoints);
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
            Map<String, Viewpoint> viewpoints = new LinkedHashMap<>();
            for(Element viewpoint : children(root, "viewpoint")) {
                List<Rule> rules = new ArrayList<>();
                for(Element rule : children(viewpoint, "rule")) {
                    rules.add(new Rule(
                            Integer.parseInt(rule.getAttribute("number")),
                            Set.of(rule.getAttribute("sourceTypes").split(" ")),
                            rule.getAttribute("relationship"),
                            Set.of(rule.getAttribute("targetTypes").split(" ")),
                            properties(rule, "source"),
                            properties(rule, "target"),
                            Allowed.valueOf(rule.getAttribute("allowed").toUpperCase()),
                            rule.hasAttribute("reason") ? rule.getAttribute("reason") : null));
                }
                viewpoints.put(viewpoint.getAttribute("id"), new Viewpoint(viewpoint.getAttribute("name"), List.copyOf(rules)));
            }
            return new ConnectionRules(viewpoints);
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

    private static List<Property> properties(Element rule, String end) {
        return children(rule, end).stream().map(e -> new Property(e.getAttribute("key"), e.getAttribute("value"))).toList();
    }

    public boolean isEmpty() {
        return viewpoints.isEmpty();
    }

    /** Names of the viewpoints that have rules. */
    public List<String> viewpointNames() {
        return viewpoints.values().stream().map(Viewpoint::name).toList();
    }

    /** The rules for a viewpoint id (empty when it has none). */
    public List<Rule> rulesFor(String viewpointId) {
        Viewpoint viewpoint = viewpointId == null ? null : viewpoints.get(viewpointId);
        return viewpoint == null ? List.of() : viewpoint.rules();
    }

    /** The first rule (in file order) that decides this relationship in this viewpoint, or null. */
    public Rule ruleFor(String viewpointId, IArchimateRelationship relationship) {
        for(Rule rule : rulesFor(viewpointId)) {
            if(rule.matches(relationship)) {
                return rule;
            }
        }
        return null;
    }

    /** Checks every connection between elements drawn on the view (each relationship once). */
    public ViewResult check(IArchimateDiagramModel view) {
        Viewpoint viewpoint = viewpoints.get(view.getViewpoint());
        if(viewpoint == null) {
            return new ViewResult(view, null, List.of());
        }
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
            findings.add(new Finding(relationship, ruleFor(view.getViewpoint(), relationship)));
        }
        return new ViewResult(view, viewpoint.name(), List.copyOf(findings));
    }
}
