package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.IApplicationComponent;
import com.archimatetool.model.IApplicationInterface;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IFolder;

/**
 * "backstageElement": an application component or interface, on a view or in the model
 * tree (Open in Backstage). "backstageLoadable": one of those, or a view or a folder
 * (Load from Backstage, which takes the components and interfaces in them).
 */
public class BackstagePropertyTester extends PropertyTester {

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        Object object = receiver instanceof EditPart part ? part.getModel() : receiver;
        if(object instanceof IDiagramModelArchimateObject figure) {
            object = figure.getArchimateElement();
        }
        boolean element = object instanceof IApplicationComponent || object instanceof IApplicationInterface;
        if("backstageElement".equals(property)) {
            return element;
        }
        return element || object instanceof IDiagramModel || object instanceof IFolder;
    }

    /** The component or interface of a selection item, or null. */
    static IArchimateElement elementOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject figure) {
            object = figure.getArchimateElement();
        }
        return object instanceof IApplicationComponent || object instanceof IApplicationInterface ? (IArchimateElement)object : null;
    }
}
