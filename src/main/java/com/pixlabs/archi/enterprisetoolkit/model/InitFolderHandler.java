package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.pixlabs.archi.enterprisetoolkit.model.FolderStructures.Structure;

/**
 * "Init folder" in the Archi Toolbox submenu of the model tree: creates the folders of
 * config/model/folders/init-folder.json inside each selected folder, keeping and filling in
 * folders already there, as one step that Edit > Undo reverts (as Init folder structure).
 */
public class InitFolderHandler extends AbstractHandler {

    static final String TITLE = "Init folder structure";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Structure structure;
        try {
            structure = FolderStructures.initFolder();
        }
        catch(Exception ex) {
            ILog.of(InitFolderHandler.class).error("Could not read init-folder.xml", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the Init folder structure:\n" + ex.getMessage());
            return null;
        }
        if(structure == null || structure.folders().isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "No folders are configured: add them to config/model/folders/init-folder.json.");
            return null;
        }
        InitFolderStructureHandler.apply(event, shell, TITLE, structure, TITLE);
        return null;
    }
}
