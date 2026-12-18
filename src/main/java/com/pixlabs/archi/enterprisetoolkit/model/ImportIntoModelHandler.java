package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.visuals.ExportHtmlHandler;

/**
 * "Import into other model..." in the Archi Toolbox submenu: copies the selected views
 * (or the views in the selected folders, or the open view) into another open model,
 * after asking which possible duplicates to merge (see {@link ImportIntoModel}).
 */
public class ImportIntoModelHandler extends AbstractHandler {

    private static final String TITLE = "Import into other model";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<IDiagramModel> views = ExportHtmlHandler.viewsToExport(HandlerUtil.getActivePart(event), HandlerUtil.getCurrentSelection(event));
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select one or more views (or a folder of views) in the model tree, or right-click an open view.");
            return null;
        }
        Set<IArchimateModel> sources = new LinkedHashSet<>();
        views.forEach(view -> sources.add(view.getArchimateModel()));
        if(sources.size() > 1) {
            MessageDialog.openInformation(shell, TITLE, "The selected views come from " + sources.size() + " models: select views of one model at a time.");
            return null;
        }
        IArchimateModel source = sources.iterator().next();
        List<IArchimateModel> targets = new ArrayList<>(IEditorModelManager.INSTANCE.getModels());
        targets.remove(source);
        if(targets.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "\"" + source.getName() + "\" is the only open model. Open (File > Open) or create the model to import into, then try again.");
            return null;
        }

        importInto(shell, TITLE, views, targets, null, List.of());
        return null;
    }

    /**
     * Asks the model and the merges, imports the views (all of one model) and reports; the notes
     * are added to the report. The window starts with folder's model and, when folder holds
     * views, with that folder for the views; null for none. Returns whether the views were imported.
     */
    public static boolean importInto(Shell shell, String title, List<? extends IDiagramModel> views, List<IArchimateModel> targets, IFolder folder,
            List<String> notes) {
        ImportIntoModelDialog.Choice choice = ImportIntoModelDialog.ask(shell, views, targets, folder);
        if(choice == null) {
            return false;
        }
        IArchimateModel target = choice.target();
        ImportIntoModel.Plan plan;
        try {
            plan = ImportIntoModel.plan(views, target, choice.merges(), choice.newFolder(), choice.folder());
            CommandStack stack = (CommandStack)target.getAdapter(CommandStack.class);
            if(stack != null) {
                stack.execute(plan.command());
            }
            else {
                plan.command().execute();
            }
        }
        catch(RuntimeException ex) {
            ILog.of(ImportIntoModelHandler.class).error("Import into other model failed", ex);
            MessageDialog.openError(shell, title, "The import failed: " + ex + "\nNothing was imported.");
            return false;
        }

        for(IDiagramModel view : plan.views()) {
            try {
                EditorManager.openDiagramEditor(view);
            }
            catch(RuntimeException ex) {
                // the view is imported; opening it is only a convenience
            }
        }
        StringBuilder report = new StringBuilder();
        report.append(plan.views().size() == 1 ? "The view \"" + plan.views().get(0).getName() + "\" was" : plan.views().size() + " views were")
                .append(" imported into \"").append(target.getName()).append("\".\n\n")
                .append("Elements: ").append(plan.elementsCreated()).append(" created, ").append(plan.elementsMerged()).append(" merged.\n")
                .append("Relationships: ").append(plan.relationshipsCreated()).append(" created, ").append(plan.relationshipsReused()).append(" reused.");
        for(String note : plan.notes()) {
            report.append("\n\n").append(note);
        }
        for(String note : notes) {
            report.append("\n\n").append(note);
        }
        report.append("\n\nEdit > Undo in \"").append(target.getName()).append("\" removes the whole import. Save the model to keep it.");
        MessageDialog.openInformation(shell, title, report.toString());
        return true;
    }
}
