package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Display;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.editor.model.IArchiveManager;
import com.archimatetool.editor.ui.FontFactory;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IIconic;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * "Set vital": sets the vital property (e.g. Vital = global) on elements of the
 * allowed types, and shows the value's marker (e.g. a red heart) as the image of
 * those elements on every view, in the top-right corner, where Archi keeps it however
 * the element is resized.
 * <p>
 * The property name, allowed element types and values come from
 * config/model/vital.json, which the build turns into /vital.xml inside this bundle.
 */
public final class Vital {

    static final String CONFIG = "/vital.xml";

    /**
     * Marks the elements on views whose image is this feature's marker (its value is the
     * vital value), so it can be replaced or removed later. Markers from earlier versions
     * were notes with this mark.
     */
    static final String FEATURE = "enterprisetoolkit.vitalMarker";

    /** How much bigger than normal the marker is drawn: 1.79 = 79% bigger than Archi's view font. */
    static final float MARKER_SCALE = 1.79f;

    /** One configured value; marker and colour are null when the value has no marker. */
    public record Value(String name, String marker, String colour) {
    }


    private static Vital instance;

    private final String propertyName;
    private final Set<String> elementTypes;
    private final List<Value> values;

    Vital(String propertyName, Set<String> elementTypes, List<Value> values) {
        this.propertyName = propertyName;
        this.elementTypes = Set.copyOf(elementTypes);
        this.values = List.copyOf(values);
    }

    /** The configuration built into this bundle (read once). */
    public static synchronized Vital get() {
        if(instance == null) {
            instance = load();
        }
        return instance;
    }

    static Vital load() {
        try(InputStream in = Vital.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return new Vital("Vital", Set.of(), List.of());
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            Set<String> types = new LinkedHashSet<>();
            NodeList typeNodes = root.getElementsByTagName("type");
            for(int i = 0; i < typeNodes.getLength(); i++) {
                types.add(((Element)typeNodes.item(i)).getAttribute("name"));
            }
            List<Value> values = new ArrayList<>();
            NodeList valueNodes = root.getElementsByTagName("value");
            for(int i = 0; i < valueNodes.getLength(); i++) {
                Element value = (Element)valueNodes.item(i);
                String marker = value.hasAttribute("marker") ? value.getAttribute("marker") : null;
                values.add(new Value(value.getAttribute("name"), marker, marker == null ? null : value.getAttribute("colour")));
            }
            return new Vital(root.getAttribute("propertyName"), types, values);
        }
        catch(Exception ex) {
            ILog.of(Vital.class).error("Could not read " + CONFIG, ex);
            return new Vital("Vital", Set.of(), List.of());
        }
    }

    public String propertyName() {
        return propertyName;
    }

    public List<Value> values() {
        return values;
    }

    public Value value(String name) {
        for(Value value : values) {
            if(value.name().equals(name)) {
                return value;
            }
        }
        return null;
    }

    /** The element behind a selected item (an element on a view or in the model tree), if its type is allowed. */
    public IArchimateElement elementOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject diagramObject) {
            object = diagramObject.getArchimateConcept();
        }
        return object instanceof IArchimateElement element && elementTypes.contains(element.eClass().getName()) ? element : null;
    }

    /** The allowed elements among the selected items, without duplicates. */
    public List<IArchimateElement> elementsOf(List<?> items) {
        Set<IArchimateElement> result = new LinkedHashSet<>();
        for(Object item : items) {
            IArchimateElement element = elementOf(item);
            if(element != null) {
                result.add(element);
            }
        }
        return List.copyOf(result);
    }

    /**
     * The edits that give the elements this value (or clear it when value is null):
     * the property, and the marker on every view the elements appear on.
     */
    List<EditsCommand.Edit> editsFor(List<IArchimateElement> elements, Value value) {
        return editsFor(elements, value, Vital::archiveImage, new ArrayList<>());
    }

    /**
     * As above, with the marker image from images; problems gets a line for each place a
     * marker could not be shown (e.g. the element already has its own image there).
     */
    List<EditsCommand.Edit> editsFor(List<IArchimateElement> elements, Value value, Images images, List<String> problems) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        Map<IArchimateModel, String> paths = new HashMap<>();
        for(IArchimateElement element : elements) {
            propertyEdit(element, value == null ? null : value.name(), edits);
            String path = null;
            if(value != null && value.marker() != null && element.getArchimateModel() != null) {
                IArchimateModel model = element.getArchimateModel();
                if(!paths.containsKey(model)) {
                    String found = null;
                    try {
                        found = images.pathFor(model, value);
                    }
                    catch(Exception ex) {
                        try {
                            ILog.of(Vital.class).error("Could not draw the " + value.name() + " marker", ex);
                        }
                        catch(RuntimeException noLog) {
                            // Eclipse's log is not available (outside Archi)
                        }
                        problems.add("Could not draw the " + value.name() + " marker: " + ex.getMessage());
                    }
                    paths.put(model, found);
                }
                path = paths.get(model);
            }
            for(IDiagramModelArchimateComponent component : element.getReferencingDiagramComponents()) {
                if(component instanceof IDiagramModelArchimateObject object) {
                    markerEdits(object, value, path, problems, edits);
                }
            }
        }
        return edits;
    }

    private void propertyEdit(IArchimateElement element, String newValue, List<EditsCommand.Edit> edits) {
        IProperty existing = null;
        for(IProperty property : element.getProperties()) {
            if(propertyName.equals(property.getKey())) {
                existing = property;
                break;
            }
        }
        if(existing == null && newValue != null) {
            IProperty added = IArchimateFactory.eINSTANCE.createProperty(propertyName, newValue);
            edits.add(new EditsCommand.Edit(() -> element.getProperties().add(added), () -> element.getProperties().remove(added)));
        }
        else if(existing != null && newValue == null) {
            IProperty removed = existing;
            int[] index = new int[1];
            edits.add(new EditsCommand.Edit(() -> {
                index[0] = element.getProperties().indexOf(removed);
                element.getProperties().remove(removed);
            }, () -> element.getProperties().add(Math.min(index[0], element.getProperties().size()), removed)));
        }
        else if(existing != null && !newValue.equals(existing.getValue())) {
            IProperty changed = existing;
            String oldValue = existing.getValue();
            edits.add(new EditsCommand.Edit(() -> changed.setValue(newValue), () -> changed.setValue(oldValue)));
        }
    }

    /** Replaces the element's marker on one view: the value's marker (if any) becomes the element's image, top-right. */
    private void markerEdits(IDiagramModelArchimateObject object, Value value, String imagePath, List<String> problems,
            List<EditsCommand.Edit> edits) {
        // Markers from earlier versions were notes inside the element: remove them
        for(IDiagramModelObject child : List.copyOf(object.getChildren())) {
            if(child instanceof IDiagramModelNote note && note.getFeatures().getString(FEATURE, null) != null) {
                int[] index = new int[1];
                edits.add(new EditsCommand.Edit(() -> {
                    index[0] = object.getChildren().indexOf(note);
                    object.getChildren().remove(note);
                }, () -> object.getChildren().add(Math.min(index[0], object.getChildren().size()), note)));
            }
        }

        String oldFeature = object.getFeatures().getString(FEATURE, null);
        boolean ours = oldFeature != null;
        String oldPath = object.getImagePath();
        int oldPosition = object.getImagePosition();
        int oldSource = object.getImageSource();
        boolean wanted = value != null && value.marker() != null && imagePath != null;
        if(wanted) {
            if(!ours && ((oldPath != null && !oldPath.isBlank()) || showsSpecializationImage(object))) {
                String view = object.getDiagramModel() == null ? "a view" : "\"" + object.getDiagramModel().getName() + "\"";
                problems.add(object.getArchimateElement().getName() + " already has its own image on " + view + ": no marker added there.");
                return;
            }
            if(imagePath.equals(oldPath) && oldPosition == IIconic.ICON_POSITION_TOP_RIGHT
                    && oldSource == IDiagramModelArchimateObject.IMAGE_SOURCE_CUSTOM && value.name().equals(oldFeature)) {
                return; // already showing this marker
            }
            edits.add(new EditsCommand.Edit(() -> {
                object.setImageSource(IDiagramModelArchimateObject.IMAGE_SOURCE_CUSTOM);
                object.setImagePath(imagePath);
                object.setImagePosition(IIconic.ICON_POSITION_TOP_RIGHT);
                object.getFeatures().putString(FEATURE, value.name());
            }, () -> restore(object, oldSource, oldPath, oldPosition, oldFeature)));
        }
        else if(ours) {
            edits.add(new EditsCommand.Edit(() -> {
                object.setImagePath(null);
                object.getFeatures().remove(FEATURE);
            }, () -> restore(object, oldSource, oldPath, oldPosition, oldFeature)));
        }
    }

    /** True when the element shows its specialization's image on this view (Archi's default when there is one). */
    static boolean showsSpecializationImage(IDiagramModelArchimateObject object) {
        return object.getImageSource() == IDiagramModelArchimateObject.IMAGE_SOURCE_PROFILE
                && object.getArchimateElement() != null && object.getArchimateElement().getPrimaryProfile() != null
                && object.getArchimateElement().getPrimaryProfile().getImagePath() != null;
    }

    private static void restore(IDiagramModelArchimateObject object, int source, String path, int position, String feature) {
        object.setImageSource(source);
        object.setImagePath(path);
        object.setImagePosition(position);
        if(feature == null) {
            object.getFeatures().remove(FEATURE);
        }
        else {
            object.getFeatures().putString(FEATURE, feature);
        }
    }

    // ---------------------------------------------------------------- marker images

    /** The image path, in a model, of a value's marker image (adding the image to the model when needed). */
    public interface Images {
        String pathFor(IArchimateModel model, Value value) throws Exception;
    }

    /** Draws the marker and stores it in the model's images, where Archi keeps images added to views. Call on the UI thread. */
    static String archiveImage(IArchimateModel model, Value value) throws Exception {
        if(!(model.getAdapter(IArchiveManager.class) instanceof IArchiveManager archive)) {
            throw new IllegalStateException("the model has no image store");
        }
        Display display = Display.getCurrent() != null ? Display.getCurrent() : Display.getDefault();
        byte[] png = MarkerImage.png(display, value.marker(), value.colour(), markerFont());
        // Same image, same name: Archi keeps one copy however many elements show it
        return archive.addByteContentEntry("images/" + UUID.nameUUIDFromBytes(png) + ".png", png);
    }

    /** Archi's default view font, MARKER_SCALE times its size (e.g. 9 pt -> 16 pt). */
    static FontData markerFont() {
        FontData base;
        try {
            base = FontFactory.getDefaultUserViewFontData();
        }
        catch(RuntimeException | LinkageError ex) {
            base = new FontData("Segoe UI", 9, SWT.NORMAL); // outside Archi: Archi's usual default
        }
        return new FontData(base.getName(), Math.round(base.getHeight() * MARKER_SCALE), base.getStyle());
    }
}
