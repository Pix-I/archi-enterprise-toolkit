package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IProperty;

/**
 * Property combinations that must not occur together on one element, built from
 * config/model/incompatible-properties.json (turned into /incompatible-properties.xml
 * inside this bundle by the build).
 * <p>
 * A combination applies to its element types and is broken when the element has
 * every listed property: the key with that value, or the key with any value when
 * no value is given.
 */
public final class IncompatibleProperties {

    static final String CONFIG = "/incompatible-properties.xml";

    /** value is null when any value of the key matches. */
    public record Property(String key, String value) {

        boolean matches(IArchimateElement element) {
            for(IProperty actual : element.getProperties()) {
                if(key.equals(actual.getKey()) && (value == null || value.equals(actual.getValue()))) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String toString() {
            return value == null ? key + " (any value)" : key + " = " + value;
        }
    }

    public record Combination(int number, Set<String> elementTypes, List<Property> properties, String reason) {

        public boolean brokenBy(IArchimateElement element) {
            return elementTypes.contains(element.eClass().getName()) && properties.stream().allMatch(p -> p.matches(element));
        }
    }

    /** One element that has an incompatible combination of properties. */
    public record Finding(IArchimateElement element, Combination combination) {
    }

    private static IncompatibleProperties instance;

    private final List<Combination> combinations;

    IncompatibleProperties(List<Combination> combinations) {
        this.combinations = List.copyOf(combinations);
    }

    /** The combinations built into this bundle (read once). */
    public static synchronized IncompatibleProperties get() throws Exception {
        if(instance == null) {
            instance = load();
        }
        return instance;
    }

    static IncompatibleProperties load() throws Exception {
        try(InputStream in = IncompatibleProperties.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return new IncompatibleProperties(List.of());
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            List<Combination> combinations = new ArrayList<>();
            for(Element combination : children(root, "combination")) {
                List<Property> properties = children(combination, "property").stream()
                        .map(p -> new Property(p.getAttribute("key"), p.hasAttribute("value") ? p.getAttribute("value") : null))
                        .toList();
                combinations.add(new Combination(
                        Integer.parseInt(combination.getAttribute("number")),
                        Set.of(combination.getAttribute("elementTypes").split(" ")),
                        properties,
                        combination.hasAttribute("reason") ? combination.getAttribute("reason") : null));
            }
            return new IncompatibleProperties(combinations);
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

    public boolean isEmpty() {
        return combinations.isEmpty();
    }

    public List<Combination> combinations() {
        return combinations;
    }

    /** Every incompatible combination each element has (an element can break several). */
    public List<Finding> check(Collection<IArchimateElement> elements) {
        List<Finding> findings = new ArrayList<>();
        for(IArchimateElement element : elements) {
            for(Combination combination : combinations) {
                if(combination.brokenBy(element)) {
                    findings.add(new Finding(element, combination));
                }
            }
        }
        return findings;
    }
}
