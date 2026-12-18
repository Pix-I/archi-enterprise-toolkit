package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.model.FolderStructures.Structure;

/**
 * "Init folder structure > (structure)" in the Archi Toolbox submenu of the model tree:
 * creates the structure's folders inside each selected folder (see {@link FolderStructures}),
 * as one step that Edit > Undo reverts.
 * <p>
 * The Init folder structure menu is removed for now: only {@link #apply}, which Init folder
 * uses, is in use. Restore the menu, command and handler in plugin.xml to bring it back.
 */
public class InitFolderStructureHandler extends AbstractHandler {

    /** The structure's name, set by the Init folder structure submenu items. */
    public static final String STRUCTURE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.initFolderStructure.structure";

    static final String TITLE = "Init folder structure";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Structure structure;
        try {
            structure = FolderStructures.named(event.getParameter(STRUCTURE_PARAMETER));
            if(structure == null) {
                MessageDialog.openInformation(shell, TITLE, FolderStructures.get().isEmpty()
                        ? "No folder structures are configured: add them to config/model/folders/folder-structures.json."
                        : "Choose a structure in the Init folder structure menu.");
                return null;
            }
        }
        catch(Exception ex) {
            ILog.of(InitFolderStructureHandler.class).error("Could not read the folder structures", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the folder structures:\n" + ex.getMessage());
            return null;
        }

        apply(event, shell, TITLE, structure, "Init folder structure " + structure.name());
        return null;
    }

    /**
     * Creates the structure's folders inside each selected folder, as one undoable step
     * named label. Shared with Init folder.
     */
    static void apply(ExecutionEvent event, Shell shell, String title, Structure structure, String label) {
        List<IFolder> folders = new ArrayList<>();
        if(HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection) {
            for(Object item : selection.toList()) {
                IFolder folder = item instanceof IFolder f ? f
                        : item instanceof com.archimatetool.model.IArchimateDiagramModel view && view.eContainer() instanceof IFolder f ? f : null;
                if(folder != null && !folders.contains(folder)) {
                    folders.add(folder);
                }
            }
        }
        if(folders.isEmpty()) {
            MessageDialog.openInformation(shell, title, "Select the folders to create \"" + structure.name() + "\" in.");
            return;
        }

        FolderStructures.Planned planned = FolderStructures.plan(structure, folders, label,
                com.pixlabs.archi.enterprisetoolkit.Features.isEnabled(com.pixlabs.archi.enterprisetoolkit.Features.Feature.NUMBER_FOLDERS));
        if(planned.created() == 0) {
            MessageDialog.openInformation(shell, title, "\"" + structure.name() + "\" is already there: nothing to create.");
            return;
        }
        if(folders.get(0).getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        // no message when everything went as expected: the folders show in the tree
        if(planned.kept() > 0) {
            MessageDialog.openInformation(shell, title, "Created " + planned.created() + (planned.created() == 1 ? " folder" : " folders")
                    + "; " + planned.kept() + (planned.kept() == 1 ? " was" : " were") + " already there and kept. Edit > Undo reverts it.");
        }
    }
}
