package com.pixlabs.archi.enterprisetoolkit.model;

import java.beans.PropertyChangeEvent;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.core.runtime.ILog;
import org.eclipse.emf.common.notify.Notification;
import org.eclipse.swt.widgets.Display;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.IModelContentListener;
import com.pixlabs.archi.enterprisetoolkit.Features;
import com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes;

/**
 * Adds default properties to new elements.
 * <p>
 * The defaults come from config/model/defaultProperties.json, which the build
 * turns into /default-properties.xml inside this bundle. Whenever an element is
 * added to an open model (drawn on a view, created in the model tree, pasted or
 * imported), each configured property it does not already have is added with its
 * default value. Existing values are never changed. When the new element is drawn on a
 * view, its figure then gets the status note of its status (e.g. N for Status New).
 */
public final class DefaultProperties {

    static final String CONFIG = "/default-properties.xml";

    /** Element type name (e.g. ApplicationComponent) to its default properties, in config order. */
    private static Map<String, List<IProperty>> defaults = Map.of();

    private static final IModelContentListener LISTENER = DefaultProperties::notifyChanged;

    private DefaultProperties() {
    }

    /** Starts watching open and future models. Call on the UI thread. */
    public static void install() {
        defaults = load();
        if(defaults.isEmpty()) {
            return;
        }

        IEditorModelManager.INSTANCE.addPropertyChangeListener(DefaultProperties::modelManagerChanged);
        for(IArchimateModel model : IEditorModelManager.INSTANCE.getModels()) {
            watch(model);
        }
    }

    private static void modelManagerChanged(PropertyChangeEvent event) {
        String name = event.getPropertyName();
        if((IEditorModelManager.PROPERTY_MODEL_CREATED.equals(name)
                || IEditorModelManager.PROPERTY_MODEL_OPENED.equals(name)
                || IEditorModelManager.PROPERTY_MODEL_LOADED.equals(name))
                && event.getNewValue() instanceof IArchimateModel model) {
            watch(model);
        }
    }

    private static void watch(IArchimateModel model) {
        // Archi may report the same model as both opened and loaded: listen once
        model.removeModelContentListener(LISTENER);
        model.addModelContentListener(LISTENER);
    }

    private static void notifyChanged(Notification notification) {
        if(!Features.isEnabled(Features.Feature.DEFAULT_PROPERTIES)) {
            return; // switched off in the Features window
        }
        switch(notification.getEventType()) {
            case Notification.ADD -> added(notification.getNewValue());
            case Notification.ADD_MANY -> {
                if(notification.getNewValue() instanceof Collection<?> added) {
                    added.forEach(DefaultProperties::added);
                }
            }
            default -> {
            }
        }
    }

    /**
     * New elements that just got default properties, while the command creating them runs:
     * their figure gets its status note when it is added to the view after them.
     */
    private static final Set<IArchimateElement> FRESH = Collections.newSetFromMap(new WeakHashMap<>());

    /** An element or a figure added to the model. */
    private static void added(Object object) {
        if(object instanceof IArchimateElement element) {
            if(apply(element)) {
                FRESH.add(element);
                // removed once the command creating it is done: only its first figure gets the note here
                Display display = Display.getCurrent();
                if(display != null) {
                    display.asyncExec(() -> FRESH.remove(element));
                }
                // its figure may be on the view already (Archi adds the figure first)
                for(var component : element.getReferencingDiagramComponents()) {
                    if(component instanceof IDiagramModelArchimateObject figure) {
                        statusNote(figure);
                    }
                }
            }
        }
        else if(object instanceof IDiagramModelArchimateObject figure && FRESH.contains(figure.getArchimateElement())) {
            statusNote(figure);
        }
    }

    /** The status note (e.g. N for Status New) on a new element's figure, once its default properties are set. */
    private static void statusNote(IDiagramModelArchimateObject figure) {
        if(Features.isEnabled(Features.Feature.STATUS_NOTES)) {
            if(statusNotes == null) {
                statusNotes = StatusNotes.load();
            }
            statusNotes.addNoteNow(figure);
        }
    }

    private static StatusNotes statusNotes;

    /** Adds the configured properties that the element does not have yet; whether it added any. */
    static boolean apply(Object object) {
        if(!(object instanceof IArchimateElement element)) {
            return false;
        }
        List<IProperty> wanted = defaults.get(element.eClass().getName());
        if(wanted == null) {
            return false;
        }
        boolean any = false;
        for(IProperty property : wanted) {
            boolean present = element.getProperties().stream()
                    .anyMatch(existing -> property.getKey().equals(existing.getKey()));
            if(!present) {
                element.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(property.getKey(), property.getValue()));
                any = true;
            }
        }
        return any;
    }

    private static Map<String, List<IProperty>> load() {
        try(InputStream in = DefaultProperties.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return Map.of();
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            NodeList elements = factory.newDocumentBuilder().parse(in).getElementsByTagName("element");

            Map<String, List<IProperty>> result = new LinkedHashMap<>();
            for(int i = 0; i < elements.getLength(); i++) {
                Element element = (Element)elements.item(i);
                NodeList properties = element.getElementsByTagName("property");
                List<IProperty> list = new ArrayList<>();
                for(int j = 0; j < properties.getLength(); j++) {
                    Element property = (Element)properties.item(j);
                    list.add(IArchimateFactory.eINSTANCE.createProperty(property.getAttribute("name"), property.getAttribute("value")));
                }
                result.put(element.getAttribute("type"), List.copyOf(list));
            }
            return result;
        }
        catch(Exception ex) {
            ILog.of(DefaultProperties.class).error("Could not read default properties from " + CONFIG, ex);
            return Map.of();
        }
    }
}
