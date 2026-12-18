package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.ui.handlers.HandlerUtil;

/** Menu bar > Archi Toolbox vX.Y.Z > Report a bug...: opens the {@link BugReportDialog}. */
public class BugReportHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        new BugReportDialog(HandlerUtil.getActiveShell(event)).open();
        return null;
    }
}
