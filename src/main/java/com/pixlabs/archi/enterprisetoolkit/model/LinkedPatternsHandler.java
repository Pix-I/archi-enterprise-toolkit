package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;

/**
 * Right-click an application component (on a view or in the model tree) > Linked patterns...:
 * the patterns and technology stacks linked to it ({source="<its name>"}), to apply on the
 * active view (see {@link LinkedPatternsDialog}).
 */
public class LinkedPatternsHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateElement application = null;
        if(HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection) {
            for(Object item : selection.toList()) {
                application = LinkedPatterns.applicationOf(item);
                if(application != null) {
                    break;
                }
            }
        }
        if(application == null || application.getName() == null || application.getName().isBlank()) {
            MessageDialog.openInformation(shell, LinkedPatternsDialog.TITLE, "Select an application component with a name.");
            return null;
        }
        LinkedPatternsDialog.open(shell, application.getName().strip(), application, activeView(HandlerUtil.getActiveEditor(event)));
        return null;
    }

    /** The view of the editor, else of the workbench's active editor, or null. */
    static IArchimateDiagramModel activeView(IEditorPart editor) {
        IEditorPart part = editor;
        if(part == null) {
            var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            part = window == null || window.getActivePage() == null ? null : window.getActivePage().getActiveEditor();
        }
        return part instanceof IDiagramModelEditor diagram && diagram.getModel() instanceof IArchimateDiagramModel view ? view : null;
    }
}
