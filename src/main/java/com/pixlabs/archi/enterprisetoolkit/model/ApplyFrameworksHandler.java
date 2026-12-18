package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.connectors.SyncHandler;

/**
 * "Apply frameworks" in the Archi Toolbox submenu: for the selected elements (or the
 * elements on a view or in a folder), links each one to the zone of its framework and
 * puts it inside that zone on views (see {@link Frameworks}). One undoable step.
 */
public class ApplyFrameworksHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Frameworks frameworks;
        try {
            frameworks = Frameworks.get();
        }
        catch(Exception ex) {
            ILog.of(ApplyFrameworksHandler.class).error("Could not read the frameworks", ex);
            MessageDialog.openError(shell, "Apply frameworks", "Could not read the frameworks:\n" + ex.getMessage());
            return null;
        }
        if(frameworks.isEmpty()) {
            MessageDialog.openInformation(shell, "Apply frameworks", "No frameworks are configured (config/model/views/frameworks.json).");
            return null;
        }

        Set<IArchimateElement> elements = SyncHandler.elements(HandlerUtil.getCurrentSelection(event));
        Frameworks.Plan plan = frameworks.plan(elements);
        if(plan.report().isEmpty()) {
            MessageDialog.openInformation(shell, "Apply frameworks", "None of the selected elements has a \"" + frameworks.propertyName() + "\" property.");
            return null;
        }
        if(!plan.edits().isEmpty()) {
            EditsCommand command = new EditsCommand("Apply frameworks", plan.edits());
            IArchimateElement first = elements.iterator().next();
            if(first.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        MessageDialog.openInformation(shell, "Apply frameworks", summary(plan));
        return null;
    }

    static String summary(Frameworks.Plan plan) {
        StringBuilder out = new StringBuilder();
        out.append(plan.linked()).append(plan.linked() == 1 ? " relationship" : " relationships").append(" added, ")
           .append(plan.zonesCreated()).append(plan.zonesCreated() == 1 ? " zone" : " zones").append(" created, ")
           .append(plan.wrapped()).append(plan.wrapped() == 1 ? " element" : " elements").append(" put inside a zone on views.\n");
        for(String line : plan.report()) {
            out.append("\n").append(line);
        }
        return out.toString();
    }
}
