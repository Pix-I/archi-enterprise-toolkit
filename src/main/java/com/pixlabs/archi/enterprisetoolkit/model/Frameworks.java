package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.ViewGeometry;

/**
 * Links elements to the zone their framework runs in, from config/model/frameworks.json
 * (turned into /frameworks.xml inside this bundle by the build).
 * <p>
 * For an element of the configured type whose framework property matches an entry
 * (e.g. framework = Java): the zone element (e.g. the Node "K8-cluster") is found by
 * type and name, or created; a relationship of the configured type is added from the
 * zone to the element unless it is already there; and on every view showing the
 * element, the element is moved inside the zone, which is added around it when the
 * view does not show the zone yet. Everything is one undoable step.
 */
public final class Frameworks {

    static final String CONFIG = "/frameworks.xml";

    /** Space between a zone's edge and the elements inside it; the top leaves room for its name. */
    static final int PAD = 20;
    static final int TOP = 40;
    static final int GAP = 20;

    public record Mapping(String value, String label, String relationship, String zoneType, String zoneName) {
    }

    public record Plan(List<EditsCommand.Edit> edits, List<String> report, int linked, int zonesCreated, int wrapped) {
    }

    private static Frameworks instance;

    private final String propertyName;
    private final Set<String> elementTypes;
    private final Map<String, Mapping> mappings;

    Frameworks(String propertyName, Set<String> elementTypes, Map<String, Mapping> mappings) {
        this.propertyName = propertyName;
        this.elementTypes = Set.copyOf(elementTypes);
        this.mappings = Map.copyOf(mappings);
    }

    /** The configuration built into this bundle (read once). */
    public static synchronized Frameworks get() throws Exception {
        if(instance == null) {
            instance = load();
        }
        return instance;
    }

    static Frameworks load() throws Exception {
        try(InputStream in = Frameworks.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return new Frameworks("framework", Set.of(), Map.of());
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            Map<String, Mapping> mappings = new LinkedHashMap<>();
            NodeList nodes = root.getElementsByTagName("framework");
            for(int i = 0; i < nodes.getLength(); i++) {
                Element node = (Element)nodes.item(i);
                Mapping mapping = new Mapping(node.getAttribute("value"), node.getAttribute("label"), node.getAttribute("relationship"),
                        node.getAttribute("zoneType"), node.getAttribute("zoneName"));
                mappings.put(mapping.value(), mapping);
            }
            return new Frameworks(root.getAttribute("propertyName"), Set.of(root.getAttribute("elementTypes").split(" ")), mappings);
        }
    }

    public String propertyName() {
        return propertyName;
    }

    public boolean isEmpty() {
        return mappings.isEmpty();
    }

    /** The configured mapping for the element's framework, or null. */
    public Mapping mappingFor(IArchimateElement element) {
        if(!elementTypes.contains(element.eClass().getName())) {
            return null;
        }
        String framework = framework(element);
        return framework == null ? null : mappings.get(normalise(framework));
    }

    String framework(IArchimateElement element) {
        for(IProperty property : element.getProperties()) {
            if(propertyName.equals(property.getKey()) && property.getValue() != null && !property.getValue().isBlank()) {
                return property.getValue();
            }
        }
        return null;
    }

    static String normalise(String text) {
        return text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- planning

    /** The edits that link and wrap the elements, with a line per element for the report. */
    public Plan plan(Collection<IArchimateElement> elements) {
        Planner planner = new Planner();
        for(IArchimateElement element : elements) {
            if(!elementTypes.contains(element.eClass().getName()) || element.getArchimateModel() == null) {
                continue;
            }
            String framework = framework(element);
            if(framework == null) {
                continue;
            }
            Mapping mapping = mappings.get(normalise(framework));
            if(mapping == null) {
                planner.report.add(element.getName() + ": no zone configured for framework \"" + framework.strip() + "\".");
                continue;
            }
            planner.apply(element, mapping);
        }
        return new Plan(planner.edits, planner.report, planner.linked, planner.zonesCreated, planner.wrapped);
    }

    /** Works out the edits, keeping track of what earlier edits in the same plan will have done. */
    private static final class Planner {

        final List<EditsCommand.Edit> edits = new ArrayList<>();
        final List<String> report = new ArrayList<>();
        int linked;
        int zonesCreated;
        int wrapped;

        /** Zones created by this plan, by model + type + name. */
        final Map<String, IArchimateElement> newZones = new HashMap<>();
        /** Zone objects added to views by this plan. */
        final List<IDiagramModelArchimateObject> newZoneObjects = new ArrayList<>();
        /** Where objects will be once the plan has run: bounds inside their (new) parent, and the parent. */
        final Map<IDiagramModelObject, Rectangle> plannedBounds = new HashMap<>();
        final Map<IDiagramModelObject, Object> plannedParent = new HashMap<>();
        final Map<IDiagramModelContainer, List<IDiagramModelObject>> plannedChildren = new HashMap<>();

        void apply(IArchimateElement element, Mapping mapping) {
            List<String> done = new ArrayList<>();
            IArchimateElement zone = zoneFor(element.getArchimateModel(), mapping, done);
            if(zone == element) {
                return;
            }
            link(zone, element, mapping, done);
            int views = 0;
            for(IDiagramModelArchimateComponent component : element.getReferencingDiagramComponents()) {
                if(component instanceof IDiagramModelArchimateObject object && wrap(object, zone)) {
                    views++;
                }
            }
            if(views > 0) {
                done.add("put inside it on " + views + (views == 1 ? " view" : " views"));
                wrapped += views;
            }
            report.add(element.getName() + " (" + mapping.label() + ") -> " + zone.getName() + ": "
                    + (done.isEmpty() ? "already done" : String.join(", ", done)) + ".");
        }

        /** The zone with the configured type and name (case ignored), creating it once if needed. */
        private IArchimateElement zoneFor(IArchimateModel model, Mapping mapping, List<String> done) {
            String key = model.getId() + "|" + mapping.zoneType() + "|" + normalise(mapping.zoneName());
            IArchimateElement zone = newZones.get(key);
            if(zone != null) {
                return zone;
            }
            for(var it = model.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IArchimateElement candidate && candidate.eClass().getName().equals(mapping.zoneType())
                        && candidate.getName() != null && normalise(candidate.getName()).equals(normalise(mapping.zoneName()))) {
                    return candidate;
                }
            }
            EClass type = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(mapping.zoneType());
            IArchimateElement created = (IArchimateElement)IArchimatePackage.eINSTANCE.getEFactoryInstance().create(type);
            created.setName(mapping.zoneName());
            IFolder folder = model.getDefaultFolderForObject(created);
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(created), () -> folder.getElements().remove(created)));
            newZones.put(key, created);
            zonesCreated++;
            done.add("created " + mapping.zoneName());
            return created;
        }

        private void link(IArchimateElement zone, IArchimateElement element, Mapping mapping, List<String> done) {
            for(IArchimateRelationship relationship : zone.getSourceRelationships()) {
                if(relationship.getTarget() == element && relationship.eClass().getName().equals(mapping.relationship())) {
                    return; // already linked
                }
            }
            EClass type = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(mapping.relationship());
            IArchimateRelationship relationship = (IArchimateRelationship)IArchimatePackage.eINSTANCE.getEFactoryInstance().create(type);
            IFolder folder = element.getArchimateModel().getDefaultFolderForObject(relationship);
            edits.add(new EditsCommand.Edit(() -> {
                folder.getElements().add(relationship);
                relationship.connect(zone, element);
            }, () -> {
                relationship.disconnect();
                folder.getElements().remove(relationship);
            }));
            linked++;
            done.add(mapping.relationship().replace("Relationship", "").toLowerCase(Locale.ROOT) + " relationship added");
        }

        /** Moves the element's object inside the zone on its view. Returns false when there is nothing to do. */
        private boolean wrap(IDiagramModelArchimateObject object, IArchimateElement zone) {
            IDiagramModel view = object.getDiagramModel();
            if(view == null) {
                return false;
            }
            for(Object parent = parentOf(object); parent instanceof IDiagramModelArchimateObject ancestor; parent = parentOf(ancestor)) {
                if(ancestor.getArchimateElement() == zone) {
                    return false; // already inside the zone
                }
            }

            IDiagramModelArchimateObject zoneObject = zoneObjectOn(view, zone);
            if(zoneObject != null && isInside(zoneObject, object)) {
                return false; // the zone is drawn inside the element: can't wrap it
            }
            Rectangle own = currentBounds(object);
            IDiagramModelContainer oldParent = (IDiagramModelContainer)parentOf(object);

            if(zoneObject == null) {
                // Draw the zone where the element is, and put the element inside it
                IDiagramModelArchimateObject created = IArchimateFactory.eINSTANCE.createDiagramModelArchimateObject();
                created.setArchimateElement(zone);
                Rectangle zoneBounds = new Rectangle(own.x - PAD, own.y - TOP, own.width + 2 * PAD, own.height + TOP + PAD);
                created.setBounds(zoneBounds.x, zoneBounds.y, zoneBounds.width, zoneBounds.height);
                edits.add(new EditsCommand.Edit(() -> oldParent.getChildren().add(created), () -> oldParent.getChildren().remove(created)));
                newZoneObjects.add(created);
                plannedBounds.put(created, zoneBounds);
                plannedParent.put(created, oldParent);
                plannedChildren.put(created, new ArrayList<>());
                move(object, oldParent, created, new Rectangle(PAD, TOP, own.width, own.height));
                return true;
            }

            // The zone is on the view: put the element inside it, where it is if it already lies within it
            Rectangle zoneAbsolute = absolute(zoneObject);
            Rectangle objectAbsolute = absolute(object);
            Rectangle inside;
            if(zoneAbsolute.contains(objectAbsolute)) {
                inside = new Rectangle(objectAbsolute.x - zoneAbsolute.x, objectAbsolute.y - zoneAbsolute.y, own.width, own.height);
            }
            else {
                int bottom = TOP - GAP;
                for(IDiagramModelObject child : childrenOf(zoneObject)) {
                    bottom = Math.max(bottom, currentBounds(child).bottom());
                }
                inside = new Rectangle(PAD, bottom + GAP, own.width, own.height);
            }
            move(object, oldParent, zoneObject, inside);
            grow(zoneObject);
            return true;
        }

        private void move(IDiagramModelArchimateObject object, IDiagramModelContainer from, IDiagramModelArchimateObject to, Rectangle bounds) {
            Rectangle[] old = new Rectangle[1];
            int[] index = new int[1];
            edits.add(new EditsCommand.Edit(() -> {
                old[0] = new Rectangle(object.getBounds().getX(), object.getBounds().getY(), object.getBounds().getWidth(), object.getBounds().getHeight());
                index[0] = from.getChildren().indexOf(object);
                from.getChildren().remove(object);
                object.setBounds(bounds.x, bounds.y, bounds.width, bounds.height);
                to.getChildren().add(object);
            }, () -> {
                to.getChildren().remove(object);
                object.setBounds(old[0].x, old[0].y, old[0].width, old[0].height);
                from.getChildren().add(Math.min(Math.max(index[0], 0), from.getChildren().size()), object);
            }));
            childrenOf(from).remove(object);
            childrenOf(to).add(object);
            plannedParent.put(object, to);
            plannedBounds.put(object, bounds);
        }

        /** Makes the zone big enough for everything inside it. */
        private void grow(IDiagramModelArchimateObject zoneObject) {
            Rectangle current = currentBounds(zoneObject);
            int width = current.width;
            int height = current.height;
            for(IDiagramModelObject child : childrenOf(zoneObject)) {
                Rectangle r = currentBounds(child);
                width = Math.max(width, r.right() + PAD);
                height = Math.max(height, r.bottom() + PAD);
            }
            if(width == current.width && height == current.height) {
                return;
            }
            Rectangle grown = new Rectangle(current.x, current.y, width, height);
            Rectangle[] old = new Rectangle[1];
            edits.add(new EditsCommand.Edit(() -> {
                old[0] = new Rectangle(zoneObject.getBounds().getX(), zoneObject.getBounds().getY(), zoneObject.getBounds().getWidth(), zoneObject.getBounds().getHeight());
                zoneObject.setBounds(grown.x, grown.y, grown.width, grown.height);
            }, () -> zoneObject.setBounds(old[0].x, old[0].y, old[0].width, old[0].height)));
            plannedBounds.put(zoneObject, grown);
        }

        private IDiagramModelArchimateObject zoneObjectOn(IDiagramModel view, IArchimateElement zone) {
            for(IDiagramModelArchimateObject planned : newZoneObjects) {
                if(planned.getArchimateElement() == zone && viewOf(planned) == view) {
                    return planned;
                }
            }
            for(var it = view.eAllContents(); it.hasNext();) {
                EObject object = it.next();
                if(object instanceof IDiagramModelArchimateObject candidate && candidate.getArchimateElement() == zone) {
                    return candidate;
                }
            }
            return null;
        }

        private IDiagramModel viewOf(IDiagramModelObject object) {
            Object parent = parentOf(object);
            while(parent instanceof IDiagramModelObject container) {
                parent = parentOf(container);
            }
            return parent instanceof IDiagramModel view ? view : null;
        }

        private boolean isInside(IDiagramModelObject object, IDiagramModelObject possibleAncestor) {
            for(Object parent = parentOf(object); parent instanceof IDiagramModelObject container; parent = parentOf(container)) {
                if(container == possibleAncestor) {
                    return true;
                }
            }
            return false;
        }

        private Object parentOf(IDiagramModelObject object) {
            return plannedParent.containsKey(object) ? plannedParent.get(object) : object.eContainer();
        }

        private Rectangle currentBounds(IDiagramModelObject object) {
            Rectangle planned = plannedBounds.get(object);
            return planned != null ? planned.getCopy() : ViewGeometry.bounds(object);
        }

        private Rectangle absolute(IDiagramModelObject object) {
            Rectangle result = currentBounds(object);
            for(Object parent = parentOf(object); parent instanceof IDiagramModelObject container; parent = parentOf(container)) {
                Rectangle b = currentBounds(container);
                result.translate(b.x, b.y);
            }
            return result;
        }

        /** The container's children once the plan has run. */
        private List<IDiagramModelObject> childrenOf(IDiagramModelContainer container) {
            return plannedChildren.computeIfAbsent(container, c -> new ArrayList<>(c.getChildren()));
        }
    }
}
