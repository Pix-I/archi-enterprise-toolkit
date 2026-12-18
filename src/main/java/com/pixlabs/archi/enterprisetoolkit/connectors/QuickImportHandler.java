package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.editor.views.tree.ITreeModelView;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.model.ImportIntoModelHandler;

/**
 * "Quick import from git...": reads the views of a git repository from its link
 * ({@link QuickImportDialog}), then imports the ticked ones into an open model, as Import into
 * other model does. A folder selected in the model tree is where that import starts.
 */
public class QuickImportHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        if(Platform.getBundle("org.eclipse.jgit") == null) {
            MessageDialog.openInformation(shell, QuickImportDialog.TITLE, "Quick import needs the git library JGit (bundle org.eclipse.jgit, 6.3 or newer), "
                    + "which this Archi does not have.");
            return null;
        }
        List<IArchimateModel> targets = List.copyOf(IEditorModelManager.INSTANCE.getModels());
        if(targets.isEmpty()) {
            MessageDialog.openInformation(shell, QuickImportDialog.TITLE, "No model is open. Open (File > Open) or create the model to import into, then try again.");
            return null;
        }
        IFolder folder = selectedFolder(event);
        QuickImportDialog dialog = new QuickImportDialog(shell);
        try {
            if(dialog.open() == Window.OK) {
                ImportIntoModelHandler.importInto(shell, QuickImportDialog.TITLE, dialog.chosen(), targets, folder, dialog.model().notes());
            }
        }
        finally {
            if(dialog.model() != null) {
                dialog.model().close();
            }
        }
        return null;
    }

    /** The only object selected in the model tree, when it is a folder; the tree need not be the active part. */
    private static IFolder selectedFolder(ExecutionEvent event) {
        IWorkbenchWindow window = HandlerUtil.getActiveWorkbenchWindow(event);
        ISelection selection = window == null ? null : window.getSelectionService().getSelection(ITreeModelView.ID);
        return selection instanceof IStructuredSelection structured && structured.size() == 1
                && structured.getFirstElement() instanceof IFolder folder ? folder : null;
    }
}
