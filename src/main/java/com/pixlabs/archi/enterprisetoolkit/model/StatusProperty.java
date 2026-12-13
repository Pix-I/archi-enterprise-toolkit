package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * The "Set status" menu's configuration (config/model/status.json, built into
 * status.xml): the property it sets, its allowed values and, optionally, the element
 * and relationship types it applies to (every element and relationship when none are given).
 * The "Set access channel" menu has the same configuration (config/model/access-channel.json,
 * built into access-channel.xml): see {@link #accessChannel()}.
 */
public final class StatusProperty {

    static final String CONFIG = "/status.xml";
    static final String ACCESS_CHANNEL = "/access-channel.xml";

    private static StatusProperty instance;
    private static StatusProperty accessChannel;

    private final String propertyName;
    private final Set<String> elementTypes;
    private final List<String> values;
    /** Whether values may carry a specification after a "." (the access channel: customer.app is customer) */
    private boolean specifications;

    StatusProperty(String propertyName, Set<String> elementTypes, List<String> values) {
        this.propertyName = propertyName;
        this.elementTypes = elementTypes == null ? null : Set.copyOf(elementTypes);
        this.values = List.copyOf(values);
    }

    /** The value without its specification for the access channel (customer.app → customer), else as it is. */
    private String plain(String value) {
        return specifications && value != null ? Channels.channel(value) : value;
    }

    /** The configuration built into this bundle (read once). */
    public static synchronized StatusProperty get() {
        if(instance == null) {
            instance = load();
        }
        return instance;
    }

    /** The Set access channel configuration built into this bundle (read once). */
    public static synchronized StatusProperty accessChannel() {
        if(accessChannel == null) {
            accessChannel = load(ACCESS_CHANNEL, "access-channel");
            accessChannel.specifications = true;
        }
        return accessChannel;
    }

    static StatusProperty load() {
        return load(CONFIG, "Status");
    }

    static StatusProperty load(String resource, String defaultName) {
        try(InputStream in = StatusProperty.class.getResourceAsStream(resource)) {
            if(in == null) {
                return new StatusProperty(defaultName, Set.of(), List.of());
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            Set<String> types = new LinkedHashSet<>();
            NodeList typeNodes = root.getElementsByTagName("type");
            for(int i = 0; i < typeNodes.getLength(); i++) {
                types.add(((Element)typeNodes.item(i)).getAttribute("name"));
            }
            List<String> values = new ArrayList<>();
            NodeList valueNodes = root.getElementsByTagName("value");
            for(int i = 0; i < valueNodes.getLength(); i++) {
                values.add(((Element)valueNodes.item(i)).getAttribute("name"));
            }
            boolean all = Boolean.parseBoolean(root.getAttribute("allTypes"));
            return new StatusProperty(root.getAttribute("propertyName"), all ? null : types, values);
        }
        catch(Exception ex) {
            ILog.of(StatusProperty.class).error("Could not read " + resource, ex);
            return new StatusProperty(defaultName, Set.of(), List.of());
        }
    }

    public String propertyName() {
        return propertyName;
    }

    public List<String> values() {
        return values;
    }

    /**
     * The element or relationship behind a selected item (on a view or in the model tree),
     * if the menu applies to its type.
     */
    public IArchimateConcept elementOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateComponent component) {
            object = component.getArchimateConcept();
        }
        return object instanceof IArchimateConcept concept && (elementTypes == null || elementTypes.contains(concept.eClass().getName()))
                ? concept : null;
    }

    /** The elements and relationships among the selected items, without duplicates. */
    public List<IArchimateConcept> elementsOf(List<?> items) {
        Set<IArchimateConcept> result = new LinkedHashSet<>();
        for(Object item : items) {
            IArchimateConcept element = elementOf(item);
            if(element != null) {
                result.add(element);
            }
        }
        return List.copyOf(result);
    }

    /**
     * The element's status: the value of its first property with the configured name, or null.
     * For the access channel, without its specification (customer.app gives customer).
     */
    public String valueOf(IArchimateConcept element) {
        for(IProperty property : element.getProperties()) {
            if(propertyName.equals(property.getKey())) {
                return plain(property.getValue());
            }
        }
        return null;
    }

    /** The status the elements share, or null when they differ or have none. */
    public String sharedValue(List<? extends IArchimateConcept> elements) {
        String shared = null;
        for(int i = 0; i < elements.size(); i++) {
            String value = valueOf(elements.get(i));
            if(value == null || (i > 0 && !value.equals(shared))) {
                return null;
            }
            shared = value;
        }
        return shared;
    }

    /**
     * The edits that give the elements this status, or remove it when value is null.
     * The first property with the name gets the value (a new one is added when there is
     * none); any further properties with the same name are removed.
     */
    public List<EditsCommand.Edit> editsFor(List<? extends IArchimateConcept> elements, String value) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(IArchimateConcept element : elements) {
            List<IProperty> named = element.getProperties().stream().filter(p -> propertyName.equals(p.getKey())).toList();
            if(value != null && named.size() == 1 && value.equals(plain(named.get(0).getValue()))) {
                continue; // already set (an access channel keeps its specification: customer.app stays for customer)
            }
            List<IProperty> removed = new ArrayList<>(named);
            if(value != null && !named.isEmpty()) {
                IProperty first = named.get(0);
                removed.remove(first);
                String old = first.getValue();
                if(!Objects.equals(old, value)) {
                    edits.add(new EditsCommand.Edit(() -> first.setValue(value), () -> first.setValue(old)));
                }
            }
            else if(value != null) {
                IProperty property = IArchimateFactory.eINSTANCE.createProperty(propertyName, value);
                edits.add(new EditsCommand.Edit(() -> element.getProperties().add(property), () -> element.getProperties().remove(property)));
            }
            for(IProperty property : removed) {
                int[] index = new int[1];
                edits.add(new EditsCommand.Edit(() -> {
                    index[0] = element.getProperties().indexOf(property);
                    element.getProperties().remove(property);
                }, () -> element.getProperties().add(Math.min(index[0], element.getProperties().size()), property)));
            }
        }
        return edits;
    }
}
