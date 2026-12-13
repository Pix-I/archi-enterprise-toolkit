package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IDiagramModelArchimateObject;

/** Right-click figures on a view > Archi Toolbox > Replace with a copy (see {@link ReplaceWithCopy}). */
public class ReplaceWithCopyHandler extends AbstractHandler {

    static final String TITLE = "Replace with a copy";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        Set<IDiagramModelArchimateObject> figures = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object model = item instanceof EditPart part ? part.getModel() : item;
                if(model instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                    figures.add(figure);
                }
            }
        }
        var shell = HandlerUtil.getActiveShell(event);
        if(figures.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select one or more elements on a view.");
            return null;
        }
        ReplaceWithCopy.Planned planned = ReplaceWithCopy.plan(figures);
        if(figures.iterator().next().getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        return null;
    }
}
