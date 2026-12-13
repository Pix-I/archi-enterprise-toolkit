package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Propagate properties (config/model/property-propagation.json, built into
 * /property-propagation.xml): passes a property's values from the selected elements down
 * the chain of elements they are connected to.
 * <p>
 * Each selected element of the propagation's types that has the property passes its
 * values along the relationships it follows ("forward": source to target, "backward":
 * target to source), to elements of those types, then on from them, as far as the chain
 * goes. A value is a comma-separated list: an element keeps its own values and gets the
 * ones that reach it added ("customer" and "employee" make "customer, employee"). Nothing
 * is removed. Property keys are compared ignoring case.
 */
public final class PropertyPropagation {

    static final String CONFIG = "/property-propagation.xml";

    public enum Direction {
        FORWARD, BACKWARD, BOTH
    }

    /** One configured propagation. follow: relationship type name -> direction. */
    public record Propagation(String property, Set<String> types, Map<String, Direction> follow) {
    }

    /** A property an element gets: its value now (null: none) and after, and the elements the new values came from. */
    public record Change(IArchimateElement element, String property, String before, String after, Set<IArchimateElement> from) {
    }

    public record Planned(EditsCommand command, List<Change> changes) {
    }

    private static List<Propagation> instance;
    private static List<Propagation> override;

    private PropertyPropagation() {
    }

    /** The propagations built into this bundle (read once). */
    public static synchronized List<Propagation> get() throws Exception {
        if(override != null) {
            return override;
        }
        if(instance == null) {
            try(InputStream in = PropertyPropagation.class.getResourceAsStream(CONFIG)) {
                instance = in == null ? List.of() : load(in);
            }
        }
        return instance;
    }

    /** Uses these propagations instead of the built-in ones (tests). */
    static synchronized void use(List<Propagation> propagations) {
        override = propagations;
    }

    static List<Propagation> load(InputStream in) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
        List<Propagation> result = new ArrayList<>();
        for(Element propagation : children(root, "propagation")) {
            Set<String> types = new LinkedHashSet<>();
            children(propagation, "type").forEach(t -> types.add(t.getAttribute("name")));
            Map<String, Direction> follow = new LinkedHashMap<>();
            children(propagation, "follow").forEach(f -> follow.put(f.getAttribute("relationship"),
                    Direction.valueOf(f.getAttribute("direction").toUpperCase())));
            result.add(new Propagation(propagation.getAttribute("property"), Set.copyOf(types), Map.copyOf(follow)));
        }
        return List.copyOf(result);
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

    /** The property's values on the element: its first property with that key (case ignored), split on commas. */
    static List<String> values(IArchimateElement element, String property) {
        IProperty found = find(element, property);
        List<String> values = new ArrayList<>();
        if(found != null && found.getValue() != null) {
            for(String value : found.getValue().split(",")) {
                if(!value.isBlank() && values.stream().noneMatch(v -> v.equalsIgnoreCase(value.trim()))) {
                    values.add(value.trim());
                }
            }
        }
        return values;
    }

    private static IProperty find(IArchimateElement element, String property) {
        for(IProperty p : element.getProperties()) {
            if(property.equalsIgnoreCase(p.getKey())) {
                return p;
            }
        }
        return null;
    }

    /** The elements one step down the chain from this one. */
    static List<IArchimateElement> next(IArchimateElement element, Propagation propagation) {
        List<IArchimateElement> result = new ArrayList<>();
        for(IArchimateRelationship relationship : element.getSourceRelationships()) {
            Direction direction = propagation.follow().get(relationship.eClass().getName());
            if((direction == Direction.FORWARD || direction == Direction.BOTH) && relationship.getTarget() instanceof IArchimateElement target
                    && propagation.types().contains(target.eClass().getName())) {
                result.add(target);
            }
        }
        for(IArchimateRelationship relationship : element.getTargetRelationships()) {
            Direction direction = propagation.follow().get(relationship.eClass().getName());
            if((direction == Direction.BACKWARD || direction == Direction.BOTH) && relationship.getSource() instanceof IArchimateElement source
                    && propagation.types().contains(source.eClass().getName())) {
                result.add(source);
            }
        }
        return result;
    }

    /**
     * Works out what every propagation changes, starting from the given elements (the
     * selection), and the command that makes the changes (one undo step). The chain follows
     * the model's relationships, whether or not they are drawn on a view.
     */
    public static Planned plan(List<Propagation> propagations, Collection<IArchimateElement> start) {
        List<Change> changes = new ArrayList<>();
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(Propagation propagation : propagations) {
            // element -> values reaching it, and where they came from (in the order found)
            Map<IArchimateElement, Set<String>> reaching = new LinkedHashMap<>();
            Map<IArchimateElement, Set<IArchimateElement>> from = new LinkedHashMap<>();
            for(IArchimateElement source : start) {
                if(!propagation.types().contains(source.eClass().getName())) {
                    continue;
                }
                List<String> values = values(source, propagation.property());
                if(Channels.isChannel(propagation.property())) {
                    // an access channel passes on without its specification: customer.app as customer
                    values = values.stream().map(Channels::channel).filter(v -> !v.isEmpty()).distinct().toList();
                }
                if(values.isEmpty()) {
                    continue;
                }
                Set<IArchimateElement> seen = new HashSet<>(Set.of(source));
                Deque<IArchimateElement> queue = new ArrayDeque<>(List.of(source));
                while(!queue.isEmpty()) {
                    for(IArchimateElement next : next(queue.poll(), propagation)) {
                        if(seen.add(next)) {
                            reaching.computeIfAbsent(next, k -> new LinkedHashSet<>()).addAll(values);
                            from.computeIfAbsent(next, k -> new LinkedHashSet<>()).add(source);
                            queue.add(next);
                        }
                    }
                }
            }
            for(Map.Entry<IArchimateElement, Set<String>> entry : reaching.entrySet()) {
                IArchimateElement element = entry.getKey();
                List<String> own = values(element, propagation.property());
                Set<String> added = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                boolean channel = Channels.isChannel(propagation.property());
                for(String value : entry.getValue()) {
                    // an access channel is there whatever its specification (customer.web has customer)
                    if(own.stream().noneMatch(v -> v.equalsIgnoreCase(value) || (channel && Channels.channel(v).equalsIgnoreCase(value)))) {
                        added.add(value);
                    }
                }
                if(added.isEmpty()) {
                    continue; // already has them all
                }
                List<String> all = new ArrayList<>(own);
                all.addAll(added);
                String after = String.join(", ", all);
                IProperty existing = find(element, propagation.property());
                String before = existing == null ? null : existing.getValue();
                if(existing != null) {
                    edits.add(new EditsCommand.Edit(() -> existing.setValue(after), () -> existing.setValue(before)));
                }
                else {
                    IProperty property = IArchimateFactory.eINSTANCE.createProperty(propagation.property(), after);
                    edits.add(new EditsCommand.Edit(() -> element.getProperties().add(property), () -> element.getProperties().remove(property)));
                }
                changes.add(new Change(element, propagation.property(), before, after, Set.copyOf(from.get(element))));
            }
        }
        return new Planned(new EditsCommand("Propagate properties", edits), List.copyOf(changes));
    }
}
