package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.IArchimateDiagramModel;

/**
 * The views Set diagram type applies to: views selected in the model tree, or the open view
 * when its background is right-clicked. As a property tester,
 * {@code <test property="com.pixlabs.archi.enterprisetoolkit.isView"/>} is true for those.
 */
public class DiagramTypeViews extends PropertyTester {

    /** The view an item of a selection stands for (a view, or a view's background on the diagram), or null. */
    static IArchimateDiagramModel viewOf(Object item) {
        Object object = item instanceof EditPart editPart ? editPart.getModel() : item;
        return object instanceof IArchimateDiagramModel view ? view : null;
    }

    /** The views of the selection's items, each once. */
    static List<IArchimateDiagramModel> viewsOf(List<?> items) {
        List<IArchimateDiagramModel> views = new ArrayList<>();
        for(Object item : items) {
            IArchimateDiagramModel view = viewOf(item);
            if(view != null && !views.contains(view)) {
                views.add(view);
            }
        }
        return views;
    }

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        return "isView".equals(property) && viewOf(receiver) != null;
    }
}
