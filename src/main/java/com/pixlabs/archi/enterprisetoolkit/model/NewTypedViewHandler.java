package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IFolder;

/** New > (diagram type) in the model tree's Views folder: see {@link NewTypedView}. */
public class NewTypedViewHandler extends AbstractHandler {

    /** The command parameter holding the diagram type's name. */
    public static final String TYPE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.newTypedView.type";

    @Override
    public Object execute(ExecutionEvent event) {
        String type = event.getParameter(TYPE_PARAMETER);
        if(type == null || type.isBlank()
                || !(HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection)) {
            return null;
        }
        IFolder folder = NewTypedView.viewsFolderOf(selection.getFirstElement());
        if(folder == null || folder.getArchimateModel() == null) {
            return null;
        }
        IArchimateDiagramModel template = null;
        try {
            Patterns.ViewTemplate viewTemplate = Patterns.templateFor(type);
            template = viewTemplate == null ? null : Patterns.view(viewTemplate);
        }
        catch(Exception ex) {
            ILog.of(NewTypedViewHandler.class).error("Could not read the view template of " + type, ex);
            MessageDialog.openWarning(HandlerUtil.getActiveShell(event), "New " + type,
                    "The view template of \"" + type + "\" can't be read, so the new view is empty:\n" + ex.getMessage());
        }
        NewTypedView.Planned planned = NewTypedView.plan(folder.getArchimateModel(), type, template);
        if(folder.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(NewTypedView.command(folder, planned));
        }
        return null;
    }
}
