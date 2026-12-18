package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IProperties;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Archi Toolbox > Clean technical properties...: removes the properties listed in
 * clean-technical-properties.json from the selected elements and relationships, the views
 * (and what is drawn on them), folders or model, after showing what will go. One undo step.
 */
public class CleanTechnicalPropertiesHandler extends AbstractHandler {

    static final String TITLE = "Clean technical properties";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<CleanTechnicalProperties.Entry> entries = CleanTechnicalProperties.entries();
        if(entries.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "No technical properties are configured: list them in " + CleanTechnicalProperties.FILE
                    + ", then rebuild the plugin.");
            return null;
        }
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        Set<IProperties> scope = selection instanceof IStructuredSelection structured ? CleanTechnicalProperties.scope(structured.toList()) : Set.of();
        if(scope.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select elements, relationships, views, folders or a model.");
            return null;
        }
        CleanTechnicalProperties.Found found = CleanTechnicalProperties.find(scope, entries);
        if(found.isEmpty()) {
            StringBuilder names = new StringBuilder();
            entries.forEach(e -> names.append("\n- ").append(e.label()).append(" (").append(e.where()).append(')'));
            MessageDialog.openInformation(shell, TITLE, "Nothing to clean: none of the " + scope.size() + " elements, relationships and views "
                    + "selected has one of these properties:" + names);
            return null;
        }
        StringBuilder list = new StringBuilder();
        found.byEntry().forEach((entry, n) -> list.append("\n- ").append(entry.label()).append(": ").append(n).append(" (").append(entry.where()).append(')'));
        String text = "Remove " + found.count() + (found.count() == 1 ? " property" : " properties") + " from " + found.byOwner().size()
                + (found.byOwner().size() == 1 ? " element, relationship or view" : " elements, relationships and views") + ":" + list
                + "\n\nThe list is set in " + CleanTechnicalProperties.FILE + ". Edit > Undo puts them back.";
        if(!MessageDialog.openConfirm(shell, TITLE, text)) {
            return null;
        }
        for(IArchimateModel model : CleanTechnicalProperties.models(found)) {
            EditsCommand command = new EditsCommand(TITLE, CleanTechnicalProperties.edits(found, model));
            if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        return null;
    }
}
