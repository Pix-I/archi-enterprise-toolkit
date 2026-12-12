package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * The diagram types of config/model/diagram-types.json (built into diagram-types.xml) and
 * the generation rules of config/model/generate/ (built into generate.xml), for
 * Archi Toolbox > Generate. A view's diagram type is its "diagramType" property.
 */
public final class DiagramTypes {

    /** The property that holds a view's diagram type. */
    public static final String PROPERTY = "diagramType";

    static final String TYPES = "/diagram-types.xml";
    static final String GENERATE = "/generate.xml";

    /** A diagram type, with the diagram types it connects to (its connectedDiagrams). */
    public record DiagramType(String name, String description, List<String> connected) {
    }

    /**
     * How a view of type to is generated from a view of type from: the elements of the
     * remove types are left out, except those of the keep types.
     */
    public record Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
            List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize) {

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<Specialize> specialize) {
            this(name, from, to, remove, keep, connects, required, List.of(), specialize);
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep) {
            this(name, from, to, remove, keep, List.of());
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects) {
            this(name, from, to, remove, keep, connects, List.of(), List.of());
        }

        /** Whether an element of this type (an EClass name, e.g. BusinessActor) is left out. */
        public boolean removes(String type) {
            return remove.contains(type) && !keep.contains(type);
        }
    }

    /**
     * Links each element of the types (EClass names) on the generated view to an element
     * of otherType through a relationship (an EClass name); otherIsSource says which end
     * the other element is. name is the name of an element to create, {name} being the
     * element's name.
     */
    public record Connect(Set<String> types, String relationship, boolean otherIsSource, String otherType, String name) {

        /** The name of the element created for element. */
        public String nameFor(String element) {
            return name.replace("{name}", element == null ? "" : element.strip()).strip();
        }
    }

    /** Elements of the types (EClass names) the new view copies must have the property, not empty. */
    public record Required(Set<String> types, String key) {
    }

    /**
     * Relationships of the types (EClass names) the new view copies between an element of
     * types and one of otherTypes (either direction) must have the property, not empty.
     */
    public record RequiredConnection(Set<String> types, Set<String> relationships, Set<String> otherTypes, String key) {

        public boolean applies(IArchimateRelationship relationship) {
            String s = relationship.getSource().eClass().getName();
            String t = relationship.getTarget().eClass().getName();
            return relationships.contains(relationship.eClass().getName())
                    && (types.contains(s) && otherTypes.contains(t) || types.contains(t) && otherTypes.contains(s));
        }
    }

    /** Elements of the types copied from the source view get the Archi specialization (profile) name. */
    public record Specialize(Set<String> types, String name) {
    }

    private static DiagramTypes instance;

    private final List<DiagramType> types;
    private final List<Generation> generations;

    DiagramTypes(List<DiagramType> types, List<Generation> generations) {
        this.types = List.copyOf(types);
        this.generations = List.copyOf(generations);
    }

    /** The diagram types built into this bundle (read once). */
    public static synchronized DiagramTypes get() throws Exception {
        if(instance == null) {
            instance = new DiagramTypes(loadTypes(), loadGenerations());
        }
        return instance;
    }

    /** Every diagram type, in diagram-types.json order. */
    public List<DiagramType> types() {
        return types;
    }

    public DiagramType named(String name) {
        if(name == null) {
            return null;
        }
        String key = key(name);
        return types.stream().filter(t -> key(t.name()).equals(key)).findFirst().orElse(null);
    }

    /**
     * The diagram types a view can be generated as: those its diagram type connects to, or
     * every diagram type when the view is null or has no known diagram type.
     */
    public List<DiagramType> generatable(IProperties view) {
        DiagramType type = view == null ? null : named(typeOf(view));
        if(type == null) {
            return types;
        }
        List<DiagramType> result = new ArrayList<>();
        for(String name : type.connected()) {
            DiagramType connected = named(name);
            if(connected != null) {
                result.add(connected);
            }
        }
        return result;
    }

    /** The rule that generates a view of type to from a view of type from, or null. */
    public Generation generation(String from, String to) {
        if(from == null || to == null) {
            return null;
        }
        return generations.stream().filter(g -> key(g.from()).equals(key(from)) && key(g.to()).equals(key(to)))
                .findFirst().orElse(null);
    }

    /** The view's diagram type property, or null. */
    public static String typeOf(IProperties view) {
        for(IProperty property : view.getProperties()) {
            if(PROPERTY.equalsIgnoreCase(property.getKey()) && property.getValue() != null && !property.getValue().isBlank()) {
                return property.getValue().strip();
            }
        }
        return null;
    }

    private static String key(String name) {
        return DuplicateNames.normalise(name);
    }

    // ---------------------------------------------------------------- loading

    private static Element root(String resource) throws Exception {
        try(InputStream in = DiagramTypes.class.getResourceAsStream(resource)) {
            if(in == null) {
                return null;
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            return factory.newDocumentBuilder().parse(in).getDocumentElement();
        }
    }

    private static List<DiagramType> loadTypes() throws Exception {
        List<DiagramType> result = new ArrayList<>();
        Element root = root(TYPES);
        if(root != null) {
            for(Element type : children(root, "diagramType")) {
                List<String> connected = new ArrayList<>();
                for(Element c : children(type, "connected")) {
                    connected.add(c.getAttribute("name"));
                }
                result.add(new DiagramType(type.getAttribute("name"), type.getAttribute("description"), List.copyOf(connected)));
            }
        }
        return result;
    }

    private static List<Generation> loadGenerations() throws Exception {
        List<Generation> result = new ArrayList<>();
        Element root = root(GENERATE);
        if(root != null) {
            for(Element g : children(root, "generation")) {
                List<Connect> connects = new ArrayList<>();
                for(Element c : children(g, "connect")) {
                    connects.add(new Connect(words(c.getAttribute("types")), c.getAttribute("relationship"),
                            "source".equals(c.getAttribute("end")), c.getAttribute("otherType"), c.getAttribute("name")));
                }
                List<Required> required = new ArrayList<>();
                for(Element r : children(g, "required")) {
                    required.add(new Required(words(r.getAttribute("types")), r.getAttribute("key")));
                }
                List<RequiredConnection> requiredConnections = new ArrayList<>();
                for(Element r : children(g, "requiredConnection")) {
                    requiredConnections.add(new RequiredConnection(words(r.getAttribute("types")), words(r.getAttribute("relationships")),
                            words(r.getAttribute("otherTypes")), r.getAttribute("key")));
                }
                List<Specialize> specialize = new ArrayList<>();
                for(Element sp : children(g, "specialize")) {
                    specialize.add(new Specialize(words(sp.getAttribute("types")), sp.getAttribute("name")));
                }
                result.add(new Generation(g.getAttribute("name"), g.getAttribute("from"), g.getAttribute("to"),
                        words(g.getAttribute("remove")), words(g.getAttribute("keep")), List.copyOf(connects),
                        List.copyOf(required), List.copyOf(requiredConnections), List.copyOf(specialize)));
            }
        }
        return result;
    }

    private static Set<String> words(String text) {
        return text == null || text.isBlank() ? Set.of() : Set.of(text.strip().split("\\s+"));
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for(int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if(node instanceof Element element && name.equals(element.getLocalName() != null ? element.getLocalName() : element.getNodeName())) {
                result.add(element);
            }
        }
        return result;
    }
}
