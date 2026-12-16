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

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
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
    /**
     * A directConnections entry: elements of types linked through elements of a through type
     * nested in them, left out of the new view, get a direct relationship (an EClass name).
     */
    public record Direct(Set<String> types, Set<String> through, String relationship) {
    }

    public record Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
            List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize, List<Add> add,
            List<Prop> setOnLinked, boolean stacks, List<Direct> direct, boolean patterns, List<Required> skip) {

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize, List<Add> add,
                List<Prop> setOnLinked, boolean stacks, List<Direct> direct, boolean patterns) {
            this(name, from, to, remove, keep, connects, required, requiredConnections, specialize, add, setOnLinked, stacks, direct, patterns, List.of());
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize, List<Add> add,
                List<Prop> setOnLinked, boolean stacks, List<Direct> direct) {
            this(name, from, to, remove, keep, connects, required, requiredConnections, specialize, add, setOnLinked, stacks, direct, false);
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize, List<Add> add,
                List<Prop> setOnLinked, boolean stacks) {
            this(name, from, to, remove, keep, connects, required, requiredConnections, specialize, add, setOnLinked, stacks, List.of());
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize, List<Add> add,
                List<Prop> setOnLinked) {
            this(name, from, to, remove, keep, connects, required, requiredConnections, specialize, add, setOnLinked, false);
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize, List<Add> add) {
            this(name, from, to, remove, keep, connects, required, requiredConnections, specialize, add, List.of());
        }

        public Generation(String name, String from, String to, Set<String> remove, Set<String> keep, List<Connect> connects,
                List<Required> required, List<RequiredConnection> requiredConnections, List<Specialize> specialize) {
            this(name, from, to, remove, keep, connects, required, requiredConnections, specialize, List.of());
        }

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

        /** Whether the element is left out: of a type removeElements names, or missing (or empty) a skipWithoutProperties property. */
        public boolean leavesOut(IArchimateElement element) {
            return removes(element.eClass().getName()) || skipped(element) != null;
        }

        /** The skipWithoutProperties property the element misses (null: none, or not of its types). */
        public String skipped(IArchimateElement element) {
            for(Required r : skip == null ? List.<Required>of() : skip) {
                if(r.types().contains(element.eClass().getName()) && element.getProperties().stream()
                        .noneMatch(p -> r.key().equalsIgnoreCase(p.getKey() == null ? "" : p.getKey().strip())
                                && p.getValue() != null && !p.getValue().isBlank())) {
                    return r.key();
                }
            }
            return null;
        }
    }

    /**
     * Fills a generate rule's text with the element's values: {name} (its name), {cleanName}
     * (the text in its name's brackets, e.g. DEMO-a021 for "(DEMO-a021) demo app"),
     * {<property>} (its property, name case ignored), each optionally with a regex, e.g.
     * {name:/^\(([A-Za-z]{4})/} gives DEMO. An unknown placeholder is kept as written; an
     * invalid regex is reported in errors (when given).
     */
    public static String fill(String text, IArchimateConcept element, List<String> errors) {
        if(text == null || element == null) {
            return text;
        }
        List<String> invalid = new ArrayList<>();
        String filled = com.pixlabs.archi.enterprisetoolkit.Placeholders.fill(text, '{', '}', key -> {
            String n = element.getName() == null ? "" : element.getName().strip();
            if(key.equals("name")) {
                return n;
            }
            if(key.equals("cleanName")) {
                return com.pixlabs.archi.enterprisetoolkit.Placeholders.cleanName(n);
            }
            for(var property : element.getProperties()) {
                if(key.equalsIgnoreCase(property.getKey() == null ? "" : property.getKey().strip()) && property.getValue() != null) {
                    return property.getValue();
                }
            }
            return null;
        }, null, invalid);
        if(errors != null) {
            invalid.forEach(error -> errors.add("\"" + text + "\" for \"" + element.getName() + "\": " + error));
        }
        return filled;
    }

    /**
     * Links each element of the types (EClass names) on the generated view to an element
     * of otherType through a relationship (an EClass name); otherIsSource says which end
     * the other element is. name is the name of an element to create, {name} being the
     * element's name; a created element takes the copy properties of the element. With
     * patternScore (not null), an application pattern is applied instead of creating the
     * element when the element follows one, or when its name matches one with at least that score.
     */
    public record Connect(Set<String> types, String relationship, boolean otherIsSource, String otherType, String name, List<String> copy,
            Double patternScore) {

        public Connect(Set<String> types, String relationship, boolean otherIsSource, String otherType, String name, List<String> copy) {
            this(types, relationship, otherIsSource, otherType, name, copy, null);
        }

        public Connect(Set<String> types, String relationship, boolean otherIsSource, String otherType, String name) {
            this(types, relationship, otherIsSource, otherType, name, List.of());
        }

        /** The name of the element created for an element named element ({name}, {cleanName}, with their regex). */
        public String nameFor(String element) {
            String n = element == null ? "" : element.strip();
            return com.pixlabs.archi.enterprisetoolkit.Placeholders.fill(name, '{', '}',
                    key -> key.equals("name") ? n : key.equals("cleanName") ? com.pixlabs.archi.enterprisetoolkit.Placeholders.cleanName(n) : null,
                    null, null).strip();
        }

        /** The name of the element created for element: {name}, {cleanName} and {<property>}, with their regex. */
        public String nameFor(IArchimateConcept element, List<String> errors) {
            return DiagramTypes.fill(name, element, errors).strip();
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

    /** A property to set: key and value. */
    public record Prop(String key, String value) {
    }

    /**
     * When an element of the whenTypes on the new view has whenKey containing whenValue (one
     * item of a comma-separated list, case ignored), an element of type named name is added
     * (reused when the model has one) with the properties, linked (link) to the elements of
     * the link's types and name on the view, and (trigger) to the elements linked to the
     * matching ones. link and trigger may be null.
     */
    public record Add(Set<String> whenTypes, String whenKey, String whenValue, String type, String name, List<Prop> properties,
            Link link, Trigger trigger) {

        /** Whether the element has the property (one item of the list, case ignored). */
        public boolean matches(IArchimateConcept element) {
            if(!whenTypes.contains(element.eClass().getName())) {
                return false;
            }
            for(var property : element.getProperties()) {
                if(whenKey.equalsIgnoreCase(property.getKey() == null ? "" : property.getKey().strip()) && property.getValue() != null) {
                    if(Channels.matchesAny(whenKey, property.getValue(), whenValue)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /** The added element is the source of a relationship to the elements of the types named name on the view. */
    public record Link(Set<String> types, String relationship, String name) {
    }

    /**
     * The added element is the source of a relationship, with the properties, to the elements
     * of the types linked to the matching elements (only the matching elements drawn connected
     * to one of the linkedTo types on the source view, when it isn't empty).
     */
    public record Trigger(Set<String> types, String relationship, Set<String> linkedTo, List<Prop> properties) {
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
                            "source".equals(c.getAttribute("end")), c.getAttribute("otherType"), c.getAttribute("name"),
                            children(c, "copy").stream().map(e -> e.getAttribute("key")).toList(),
                            c.getAttribute("applicationPatterns").isBlank() ? null : Double.valueOf(c.getAttribute("applicationPatterns"))));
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
                List<Add> add = new ArrayList<>();
                for(Element a : children(g, "add")) {
                    Link link = children(a, "link").stream().findFirst()
                            .map(l -> new Link(words(l.getAttribute("types")), l.getAttribute("relationship"), l.getAttribute("name"))).orElse(null);
                    Trigger trigger = children(a, "trigger").stream().findFirst()
                            .map(t -> new Trigger(words(t.getAttribute("types")), t.getAttribute("relationship"), words(t.getAttribute("linkedTo")), props(t)))
                            .orElse(null);
                    add.add(new Add(words(a.getAttribute("whenTypes")), a.getAttribute("whenKey"), a.getAttribute("whenValue"),
                            a.getAttribute("type"), a.getAttribute("name"), props(a), link, trigger));
                }
                result.add(new Generation(g.getAttribute("name"), g.getAttribute("from"), g.getAttribute("to"),
                        words(g.getAttribute("remove")), words(g.getAttribute("keep")), List.copyOf(connects),
                        List.copyOf(required), List.copyOf(requiredConnections), List.copyOf(specialize), List.copyOf(add),
                        children(g, "setOnLinked").stream().map(p -> new Prop(p.getAttribute("key"), p.getAttribute("value"))).toList(),
                        "true".equals(g.getAttribute("stacks")),
                        children(g, "direct").stream().map(d -> new Direct(words(d.getAttribute("types")), words(d.getAttribute("through")),
                                d.getAttribute("relationship"))).toList(),
                        "true".equals(g.getAttribute("patterns")),
                        children(g, "skip").stream().map(r -> new Required(words(r.getAttribute("types")), r.getAttribute("key"))).toList()));
            }
        }
        return result;
    }

    private static List<Prop> props(Element parent) {
        return children(parent, "property").stream().map(p -> new Prop(p.getAttribute("key"), p.getAttribute("value"))).toList();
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
