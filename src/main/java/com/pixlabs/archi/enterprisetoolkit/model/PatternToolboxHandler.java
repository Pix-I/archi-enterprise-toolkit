package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.File;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.IArchimateModel;

/**
 * Menu bar > Rules & patterns, the patterns project: Sync patterns ("sync"), Patterns by status... (action "status"),
 * Ongoing requests... ("requests"), Patterns repository sign-in... ("signin"); and
 * Menu bar > Archi Toolbox vX.Y.Z > Open patterns project ("open"). The patterns project is the model saved as
 * patterns.archimate open in Archi, else the one of the build's config folder, opened on demand.
 */
public class PatternToolboxHandler extends AbstractHandler {

    public static final String ACTION_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.patternToolbox.action";
    static final String TITLE = "Patterns project";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        String action = String.valueOf(event.getParameter(ACTION_PARAMETER));
        switch(action) {
            case "sync" -> com.pixlabs.archi.enterprisetoolkit.connectors.PatternSync.start(true);
            case "signin" -> {
                if(SubmitPatternRequestHandler.hasGit(shell, TITLE)) {
                    com.pixlabs.archi.enterprisetoolkit.connectors.PatternSync.changeSignIn(shell);
                }
            }
            case "requests" -> {
                if(!SubmitPatternRequestHandler.hasGit(shell, TITLE)) {
                    return null;
                }
                if(PatternRequests.config().repository().isEmpty()) {
                    MessageDialog.openInformation(shell, TITLE, "No repository is set for pattern requests. Set \"repository\" in "
                            + "config/connectors/pattern-requests.json, then rebuild the plugin.");
                    return null;
                }
                new PatternRequestsDialog(shell).open();
            }
            case "open" -> {
                IArchimateModel model = project(shell, false);
                if(model != null) {
                    MessageDialog.openInformation(shell, TITLE, "The patterns project \"" + model.getName() + "\" is open in the Models tree"
                            + (model.getFile() == null ? "." : " (" + model.getFile() + ")."));
                }
            }
            default -> {
                IArchimateModel model = project(shell, true);
                if(model != null) {
                    new PatternToolboxDialog(shell, model).open();
                }
            }
        }
        return null;
    }

    /** The patterns project, opened from the build's config folder when it isn't open (asking first when ask). */
    static IArchimateModel project(Shell shell, boolean ask) {
        IArchimateModel model = PatternProject.open();
        if(model != null) {
            return model;
        }
        File file = PatternProject.configFile();
        if(file == null) {
            MessageDialog.openInformation(shell, TITLE, "Open the patterns project first: the model saved as " + TemplateViews.FILE_NAME
                    + " (File > Open...). The build's config folder is not on this computer.");
            return null;
        }
        if(ask && !MessageDialog.openQuestion(shell, TITLE, "The patterns project is not open. Open " + file + "?")) {
            return null;
        }
        IArchimateModel opened = IEditorModelManager.INSTANCE.openModel(file);
        if(opened == null) {
            MessageDialog.openError(shell, TITLE, "Could not open " + file + ".");
        }
        return opened;
    }
}
