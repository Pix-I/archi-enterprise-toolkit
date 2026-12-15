package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

/** Opens the "Load file from git" window (see {@link GitFileDialog}). */
public class GitFileHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        if(Platform.getBundle("org.eclipse.jgit") == null) {
            MessageDialog.openInformation(shell, "Load file from git",
                    "Load file from git needs the git library JGit (bundle org.eclipse.jgit, 6.3 or newer), "
                            + "which this Archi does not have.");
            return null;
        }
        new GitFileDialog(shell).open();
        return null;
    }
}
