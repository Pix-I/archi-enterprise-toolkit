package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;

/**
 * Menu bar > Advanced search > Application referential...: finds an application of the CSV built
 * into the plugin by its name or by what it does (see {@link FindApplicationDialog}).
 */
public class FindApplicationHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        FindMyApplication.Settings settings;
        try {
            settings = FindMyApplication.load();
        }
        catch(Exception ex) {
            ILog.of(FindApplicationHandler.class).error("Could not read the applications", ex);
            MessageDialog.openError(shell, FindApplicationDialog.TITLE, "Could not read the applications or the lists:\n" + ex.getMessage());
            return null;
        }
        if(settings.applications().isEmpty()) {
            MessageDialog.openInformation(shell, FindApplicationDialog.TITLE, "The plugin has no applications to search.\n\n"
                    + "Put them in config/model/applications/applications.csv (shortAppName, appName, appId, category, status, shortDescription, fullDescription; "
                    + "see find-my-application.json), "
                    + "or build with -Dapplications.file=<your CSV>, then rebuild the plugin and publish target/patterns-release/applications.xml with the patterns.");
            return null;
        }
        IArchimateDiagramModel view = LinkedPatternsHandler.activeView(HandlerUtil.getActiveEditor(event));
        IArchimateModel model = view != null ? view.getArchimateModel() : null;
        if(model == null && HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection
                && selection.getFirstElement() instanceof IArchimateModelObject object) {
            model = object.getArchimateModel();
        }
        new FindApplicationDialog(shell, settings, view, model).open();
        return null;
    }
}
