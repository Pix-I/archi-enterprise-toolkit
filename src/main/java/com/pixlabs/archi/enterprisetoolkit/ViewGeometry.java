package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.draw2d.geometry.Dimension;
import org.eclipse.draw2d.geometry.Rectangle;

import com.archimatetool.editor.ui.factory.IGraphicalObjectUIProvider;
import com.archimatetool.editor.ui.factory.ObjectUIFactory;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelObject;

/** Where things are on a view. Shared by the features that lay out views. */
public final class ViewGeometry {

    private ViewGeometry() {
    }

    /** Bounds on the view, adding up the positions of the containers it is nested in. */
    public static Rectangle absoluteBounds(IDiagramModelObject object) {
        Rectangle result = bounds(object);
        for(Object parent = object.eContainer(); parent instanceof IDiagramModelObject container; parent = container.eContainer()) {
            result.translate(container.getBounds().getX(), container.getBounds().getY());
        }
        return result;
    }

    /** Bounds inside its parent, with Archi's default size when the model says -1. */
    public static Rectangle bounds(IDiagramModelObject object) {
        IBounds bounds = object.getBounds();
        Dimension size = sizeOf(object);
        return new Rectangle(bounds.getX(), bounds.getY(), size.width, size.height);
    }

    /** -1 in the model means Archi's default size for that type. */
    public static Dimension sizeOf(IDiagramModelObject object) {
        IBounds bounds = object.getBounds();
        int width = bounds.getWidth();
        int height = bounds.getHeight();
        if(width <= 0 || height <= 0) {
            Dimension size = defaultSize(object);
            width = width > 0 ? width : size.width;
            height = height > 0 ? height : size.height;
        }
        return new Dimension(width, height);
    }

    /** Archi's default size for the figure's type (as set in Archi's preferences); 120 x 55 outside Archi. */
    public static Dimension defaultSize(IDiagramModelObject object) {
        Dimension size = new Dimension(120, 55);
        try {
            if(ObjectUIFactory.INSTANCE.getProvider(object) instanceof IGraphicalObjectUIProvider provider && provider.getDefaultSize() != null) {
                size = provider.getDefaultSize().getCopy();
            }
        }
        catch(RuntimeException | LinkageError ex) {
            // Archi's UI factory is not available (outside Archi): use the usual default size
        }
        return size;
    }
}
