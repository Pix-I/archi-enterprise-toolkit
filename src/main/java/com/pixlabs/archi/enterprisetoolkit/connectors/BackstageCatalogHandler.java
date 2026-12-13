package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.handlers.HandlerUtil;

/** Opens the "Backstage catalog" window (see {@link BackstageCatalogDialog}). */
public class BackstageCatalogHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Backstage backstage = BackstageRun.open(shell, BackstageCatalogDialog.TITLE);
        if(backstage == null) {
            return null;
        }
        IWorkbenchPart part = HandlerUtil.getActivePart(event);
        new BackstageCatalogDialog(shell, backstage, BackstageRun.modelOf(part, HandlerUtil.getCurrentSelection(event)),
                BackstageRun.viewOf(part)).open();
        return null;
    }
}
