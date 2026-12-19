package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Right-click an application component (on a view or in the model tree) > Migrate...: moves it to
 * another technology stack, for everything attached to it or only for the ticked ones (see
 * {@link Migrate} and {@link MigrateDialog}).
 */
public class MigrateHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateElement component = HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection && selection.size() == 1
                ? LinkedPatterns.applicationOf(selection.getFirstElement()) : null;
        if(component == null || component.getArchimateModel() == null || !(component.eContainer() instanceof IFolder)) {
            MessageDialog.openInformation(shell, MigrateDialog.TITLE, "Select one application component.");
            return null;
        }
        List<Migrate.Option> options;
        try {
            options = Migrate.options(component, Patterns.stacks());
        }
        catch(Exception ex) {
            ILog.of(MigrateHandler.class).error("Could not read the technology stack templates", ex);
            options = Migrate.options(component, List.of()); // those the model uses can still be chosen
        }
        MigrateDialog dialog = new MigrateDialog(shell, component, options);
        if(dialog.open() != Window.OK) {
            return null;
        }
        EditsCommand command;
        try {
            command = dialog.plan().command();
        }
        catch(RuntimeException ex) {
            ILog.of(MigrateHandler.class).error("Could not migrate " + component.getName(), ex);
            MessageDialog.openError(shell, MigrateDialog.TITLE, "Nothing was changed. " + ex.getMessage());
            return null;
        }
        if(component.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        return null;
    }
}
