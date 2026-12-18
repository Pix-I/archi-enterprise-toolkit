package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.connectors.SyncHandler;
import com.pixlabs.archi.enterprisetoolkit.model.PropertyPropagation.Propagation;

/**
 * Archi Toolbox > Propagate properties, on elements, views or folders: passes the
 * properties of config/model/properties/property-propagation.json from the selected elements down the
 * chain of connected elements (see {@link PropertyPropagation}). A summary lists every
 * change first; they are made in one step that Edit > Undo reverts.
 */
public class PropagatePropertiesHandler extends AbstractHandler {

    static final String TITLE = "Propagate properties";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<Propagation> propagations;
        try {
            propagations = PropertyPropagation.get();
        }
        catch(Exception ex) {
            ILog.of(PropagatePropertiesHandler.class).error("Could not read the property propagations", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the property propagations:\n" + ex.getMessage());
            return null;
        }
        if(propagations.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "No properties to propagate: add them to config/model/properties/property-propagation.json.");
            return null;
        }
        Set<IArchimateElement> elements = SyncHandler.elements(HandlerUtil.getCurrentSelection(event));
        if(elements.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select the elements to propagate from, or views or folders holding them.");
            return null;
        }
        PropertyPropagation.Planned planned = PropertyPropagation.plan(propagations, elements);
        if(planned.changes().isEmpty()) {
            String properties = String.join(", ", propagations.stream().map(Propagation::property).toList());
            MessageDialog.openInformation(shell, TITLE, "Nothing to propagate: none of the selected elements has a value for "
                    + properties + " that the elements connected to them are missing.");
            return null;
        }
        if(new PropagateDialog(shell, planned.changes()).open() != Window.OK) {
            return null;
        }
        IArchimateElement first = planned.changes().get(0).element();
        if(first.getArchimateModel() != null && first.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        return null;
    }
}
