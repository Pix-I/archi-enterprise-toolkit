package com.pixlabs.archi.enterprisetoolkit.model;

import java.beans.PropertyChangeEvent;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.ecore.EObject;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.IModelContentListener;
import com.pixlabs.archi.enterprisetoolkit.Features;

/**
 * In the template project (patterns.archimate): a view or folder created (or pasted, or moved)
 * in a folder with a "template" property, or inside one, gets the properties it takes from its
 * folders ({@link TemplateKind#inherited}), so they show in its Properties tab: each one it
 * doesn't have yet (key case ignored), and a view status = new. One with its own "template"
 * property is left as it is; existing values are never changed.
 */
public final class TemplateDefaults {

    private static final IModelContentListener LISTENER = TemplateDefaults::notifyChanged;

    private TemplateDefaults() {
    }

    /** Starts watching open and future models. Call on the UI thread. */
    public static void install() {
        IEditorModelManager.INSTANCE.addPropertyChangeListener(TemplateDefaults::modelManagerChanged);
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
        model.removeModelContentListener(LISTENER);
        model.addModelContentListener(LISTENER);
    }

    private static void notifyChanged(Notification notification) {
        if(!Features.isEnabled(Features.Feature.SET_TEMPLATE)) {
            return;
        }
        switch(notification.getEventType()) {
            case Notification.ADD -> apply(notification.getNewValue());
            case Notification.ADD_MANY -> {
                if(notification.getNewValue() instanceof Collection<?> added) {
                    added.forEach(TemplateDefaults::apply);
                }
            }
            default -> {
            }
        }
    }

    /** Gives a new view or folder the properties of its folders it doesn't have; whether it gave any. */
    static boolean apply(Object object) {
        if(!(object instanceof IArchimateDiagramModel || object instanceof IFolder)) {
            return false;
        }
        IProperties target = (IProperties)object;
        if(TemplateViews.ownTemplate(target) != null || !TemplateViews.isTemplateProject(TemplateViews.modelOf(target))) {
            return false;
        }
        Set<String> present = new HashSet<>();
        target.getProperties().forEach(p -> present.add(TemplateKind.normalize(p.getKey())));
        boolean any = false;
        Map<String, IProperty> inherited = TemplateKind.inherited((EObject)object);
        for(Map.Entry<String, IProperty> entry : inherited.entrySet()) {
            if(present.add(entry.getKey())) {
                target.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(entry.getValue().getKey(), entry.getValue().getValue()));
                any = true;
            }
        }
        // a new template view starts as new (folders don't have a status)
        if(object instanceof IArchimateDiagramModel && !inherited.isEmpty() && present.add(TemplateStatus.KEY)) {
            target.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(TemplateStatus.KEY, TemplateStatus.NEW));
            any = true;
        }
        return any;
    }
}
