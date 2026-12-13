package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;

/** Archi Toolbox > Remove unused elements: the whole model's elements drawn on no view, after asking. */
public class RemoveUnusedHandler extends AbstractHandler {

    static final String TITLE = "Remove unused elements";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateModel model = model(HandlerUtil.getCurrentSelection(event));
        if(model == null) {
            MessageDialog.openInformation(shell, TITLE, "Select a model, or something in it.");
            return null;
        }
        List<IArchimateElement> unused = UnusedElements.find(model);
        if(unused.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Every element of \"" + model.getName() + "\" is on a view: nothing to remove.");
            return null;
        }
        UnusedElements.Planned planned = UnusedElements.plan(unused);
        StringBuilder list = new StringBuilder();
        for(int i = 0; i < Math.min(30, unused.size()); i++) {
            list.append("\n- ").append(RuleFixes.label(unused.get(i))).append(" (").append(RuleFixes.type(unused.get(i).eClass())).append(")");
        }
        if(unused.size() > 30) {
            list.append("\n... and ").append(unused.size() - 30).append(" more");
        }
        String text = (unused.size() == 1 ? "1 element" : unused.size() + " elements") + " of \"" + model.getName()
                + "\" " + (unused.size() == 1 ? "is" : "are") + " on no view:" + list + "\n\n"
                + "Delete " + (unused.size() == 1 ? "it" : "them") + " from the model"
                + (planned.relationships() > 0 ? ", with " + planned.relationships() + (planned.relationships() == 1 ? " relationship" : " relationships") : "")
                + "? Edit > Undo puts everything back.";
        if(!MessageDialog.openConfirm(shell, TITLE, text)) {
            return null;
        }
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        return null;
    }

    static IArchimateModel model(ISelection selection) {
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IArchimateModel model) {
                    return model;
                }
                if(object instanceof IArchimateModelObject inModel && inModel.getArchimateModel() != null) {
                    return inModel.getArchimateModel();
                }
            }
        }
        return null;
    }
}
