package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.ILog;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.EditPart;
import org.w3c.dom.Element;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.Xml;

/**
 * Archi Toolbox > Clean technical properties: the properties the technical setup leaves on
 * the model (Generate's "Applied patterns" and "Applied technology stacks" on the technical
 * view, the properties technical patterns and technology stacks copy onto elements and
 * relationships, Generate's "derived" relationships...), removed from the selected elements,
 * relationships, views, folders or model.
 * <p>
 * Which properties are removed comes from config/model/properties/clean-technical-properties.json,
 * which the build turns into /clean-technical-properties.xml inside this bundle.
 */
public final class CleanTechnicalProperties {

    static final String CONFIG = "/clean-technical-properties.xml";
    static final String FILE = "config/model/properties/clean-technical-properties.json";

    /**
     * One property to remove: its name (and value, when set), both compared ignoring case and
     * surrounding spaces, on elements (of elementTypes when not empty), relationships and/or views.
     */
    record Entry(String name, String value, boolean elements, boolean relationships, boolean views, Set<String> elementTypes) {

        boolean appliesTo(IProperties owner) {
            if(owner instanceof IArchimateElement element) {
                return elements && (elementTypes.isEmpty() || elementTypes.contains(element.eClass().getName()));
            }
            if(owner instanceof IArchimateRelationship) {
                return relationships;
            }
            return owner instanceof IDiagramModel && views;
        }

        boolean matches(IProperty property) {
            return same(name, property.getKey()) && (value == null || same(value, property.getValue()));
        }

        /** Where it is removed, e.g. "views" or "elements (ApplicationComponent), relationships". */
        String where() {
            List<String> on = new ArrayList<>();
            if(elements) {
                on.add("elements" + (elementTypes.isEmpty() ? "" : " (" + String.join(", ", elementTypes) + ")"));
            }
            if(relationships) {
                on.add("relationships");
            }
            if(views) {
                on.add("views");
            }
            return String.join(", ", on);
        }

        String label() {
            return name + (value == null ? "" : " = " + value);
        }
    }

    /** The properties a clean removes, by owner, and how many of each entry. */
    record Found(Map<IProperties, List<IProperty>> byOwner, Map<Entry, Integer> byEntry) {

        boolean isEmpty() {
            return byOwner.isEmpty();
        }

        int count() {
            return byEntry.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    private static List<Entry> entries;

    private CleanTechnicalProperties() {
    }

    /** The configured properties (read once from the bundle). */
    static synchronized List<Entry> entries() {
        if(entries == null) {
            entries = load();
        }
        return entries;
    }

    private static List<Entry> load() {
        List<Entry> result = new ArrayList<>();
        try(InputStream in = CleanTechnicalProperties.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return result;
            }
            Element root = Xml.parse(in).getDocumentElement();
            for(Element property : Xml.children(root, "property")) {
                Set<String> types = new LinkedHashSet<>();
                for(Element type : Xml.children(property, "type")) {
                    types.add(type.getAttribute("name"));
                }
                result.add(new Entry(property.getAttribute("name"), property.hasAttribute("value") ? property.getAttribute("value") : null,
                        Boolean.parseBoolean(property.getAttribute("elements")), Boolean.parseBoolean(property.getAttribute("relationships")),
                        Boolean.parseBoolean(property.getAttribute("views")), Set.copyOf(types)));
            }
        }
        catch(Exception ex) {
            ILog.of(CleanTechnicalProperties.class).error("Could not read " + CONFIG, ex);
        }
        return List.copyOf(result);
    }

    /**
     * The elements, relationships and views the selected items stand for: a model or folder
     * gives everything in it, a view gives itself and what is drawn on it, a figure or
     * connection on a view gives its element or relationship.
     */
    static Set<IProperties> scope(Collection<?> selection) {
        Set<IProperties> result = new LinkedHashSet<>();
        for(Object item : selection) {
            Object object = item instanceof EditPart part ? part.getModel() : item;
            if(object instanceof IArchimateModel || object instanceof IFolder) {
                ((EObject)object).eAllContents().forEachRemaining(o -> add(result, o));
            }
            else if(object instanceof IDiagramModel view) {
                result.add(view);
                view.eAllContents().forEachRemaining(o -> {
                    if(o instanceof IDiagramModelArchimateComponent drawn) {
                        add(result, drawn.getArchimateConcept());
                    }
                });
            }
            else if(object instanceof IDiagramModelArchimateComponent drawn) {
                add(result, drawn.getArchimateConcept());
            }
            else {
                add(result, object);
            }
        }
        return result;
    }

    private static void add(Set<IProperties> result, Object object) {
        if(object instanceof IArchimateConcept || object instanceof IDiagramModel) {
            result.add((IProperties)object);
        }
    }

    /** The configured properties these elements, relationships and views have. */
    static Found find(Collection<IProperties> owners, List<Entry> entries) {
        Map<IProperties, List<IProperty>> byOwner = new LinkedHashMap<>();
        Map<Entry, Integer> byEntry = new LinkedHashMap<>();
        for(IProperties owner : owners) {
            for(IProperty property : owner.getProperties()) {
                for(Entry entry : entries) {
                    if(entry.appliesTo(owner) && entry.matches(property)) {
                        byOwner.computeIfAbsent(owner, o -> new ArrayList<>()).add(property);
                        byEntry.merge(entry, 1, Integer::sum);
                        break;
                    }
                }
            }
        }
        return new Found(byOwner, byEntry);
    }

    /** The edits removing what was found (put back in place on undo), for one model. */
    static List<EditsCommand.Edit> edits(Found found, IArchimateModel model) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        found.byOwner().forEach((owner, removed) -> {
            if(model(owner) != model) {
                return;
            }
            List<IProperty> before = List.copyOf(owner.getProperties());
            List<IProperty> after = new ArrayList<>(before);
            after.removeAll(removed);
            edits.add(new EditsCommand.Edit(
                    () -> { owner.getProperties().clear(); owner.getProperties().addAll(after); },
                    () -> { owner.getProperties().clear(); owner.getProperties().addAll(before); }));
        });
        return edits;
    }

    /** The models the owners belong to. */
    static Set<IArchimateModel> models(Found found) {
        Set<IArchimateModel> models = new LinkedHashSet<>();
        for(IProperties owner : found.byOwner().keySet()) {
            IArchimateModel model = model(owner);
            if(model != null) {
                models.add(model);
            }
        }
        return models;
    }

    /** The model of an element, relationship or view. */
    static IArchimateModel model(IProperties owner) {
        return owner instanceof IArchimateModelObject inModel ? inModel.getArchimateModel() : null;
    }

    private static boolean same(String expected, String actual) {
        return actual != null && expected.strip().toLowerCase(Locale.ROOT).equals(actual.strip().toLowerCase(Locale.ROOT));
    }
}
