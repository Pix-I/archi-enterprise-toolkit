package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IGrouping;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Right-click a grouping in the template project (on a view or in the model tree) > Template
 * properties...: the wizard making it a pattern or a technology stack (see
 * {@link TemplatePropertiesDialog}); its name and properties change as one undo step.
 */
public class TemplatePropertiesHandler extends AbstractHandler {

    static final String TITLE = "Template properties";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        Object item = selection instanceof IStructuredSelection structured ? structured.getFirstElement() : null;
        IGrouping grouping = TemplateProperties.groupingOf(item);
        if(grouping == null || !TemplateViews.isTemplateProject(grouping.getArchimateModel())) {
            MessageDialog.openInformation(shell, TITLE, "Select a grouping of the template project (the model saved as "
                    + TemplateViews.FILE_NAME + "), on a view or in the Models tree.");
            return null;
        }
        Set<String> taken = new LinkedHashSet<>(TemplateViews.templateNames(grouping.getArchimateModel()));
        if(TemplateViews.template(grouping) != null) {
            taken.remove(TemplateViews.normalize(grouping.getName())); // its own name
        }
        TemplatePropertiesDialog dialog = new TemplatePropertiesDialog(shell, grouping, taken);
        if(dialog.open() != Window.OK) {
            return null;
        }
        EditsCommand command = TemplateProperties.command(grouping, dialog.name(), dialog.properties());
        if(grouping.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        return null;
    }
}
