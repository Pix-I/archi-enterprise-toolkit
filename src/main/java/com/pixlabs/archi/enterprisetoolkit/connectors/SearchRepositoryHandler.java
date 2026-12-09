package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

/** Opens the "Search repository" window (see {@link SearchRepositoryDialog}). */
public class SearchRepositoryHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        RepositoryConnector connector;
        try {
            connector = RepositoryConnector.load();
        }
        catch(Exception ex) {
            ILog.of(SearchRepositoryHandler.class).error("Could not read the repository connector", ex);
            MessageDialog.openError(shell, "Search repository", "Could not read the repository connector:\n" + ex.getMessage());
            return null;
        }
        if(connector == null || connector.rules().isEmpty()) {
            MessageDialog.openInformation(shell, "Search repository", "No repository entries are configured (config/connectors/repository-connector.json).");
            return null;
        }
        new SearchRepositoryDialog(shell, connector).open();
        return null;
    }
}
