package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.Features;
import com.pixlabs.archi.enterprisetoolkit.Features.Feature;
import com.pixlabs.archi.enterprisetoolkit.visuals.ZoneRationalizer;

/**
 * Quick actions > Combine diagrams of the same type...: makes one new view of the views of a
 * diagram type ({@link CombineViews}), then lays it out with Prettify diagram (its own undo step).
 * Only in Quick actions and Search actions.
 */
public class CombineViewsHandler extends AbstractHandler {

    static final String TITLE = "Combine diagrams of the same type";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        var context = GenerateHandler.context(HandlerUtil.getActivePart(event), HandlerUtil.getCurrentSelection(event));
        if(context == null) {
            MessageDialog.openInformation(shell, TITLE, "Select a view, a folder or a model.");
            return null;
        }
        IArchimateModel model = context.model();
        Map<String, List<IArchimateDiagramModel>> byType = CombineViews.byType(model);

        // what is selected: the views, and those in the folders
        Set<IArchimateDiagramModel> selected = new LinkedHashSet<>();
        if(HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection) {
            selected.addAll(DiagramTypeViews.viewsOf(selection.toList()));
            for(Object item : selection.toList()) {
                if(item instanceof IFolder folder) {
                    folder.eAllContents().forEachRemaining(o -> {
                        if(o instanceof IArchimateDiagramModel view) {
                            selected.add(view);
                        }
                    });
                }
            }
        }
        selected.removeIf(view -> view.getArchimateModel() != model);
        String type = null;
        for(var entry : byType.entrySet()) {
            if(type == null && selected.stream().findFirst().filter(entry.getValue()::contains).isPresent()) {
                type = entry.getKey();
            }
        }
        if(type == null && context.source() != null && DiagramTypes.typeOf(context.source()) != null) {
            MessageDialog.openInformation(shell, TITLE, "\"" + context.source().getName() + "\" is the only view of the model with the diagram type \""
                    + DiagramTypes.typeOf(context.source()) + "\": there is nothing to combine it with.");
            return null;
        }
        if(byType.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "No two views of the model have the same diagram type. Give views their type with Set diagram type.");
            return null;
        }
        if(type == null) {
            type = byType.keySet().iterator().next();
        }

        IFolder root = model.getFolder(FolderType.DIAGRAMS);
        IFolder folder = NewTypedView.viewsFolderOf(context.folder() != null ? context.folder() : selected.stream().findFirst().orElse(null));
        CombineViewsDialog dialog = new CombineViewsDialog(shell, byType, type, selected, root, folder == null ? root : folder);
        if(dialog.open() != Window.OK) {
            return null;
        }

        IArchimateDiagramModel view;
        try {
            view = CombineViews.build(dialog.name(), dialog.type(), dialog.views());
        }
        catch(RuntimeException ex) {
            ILog.of(CombineViewsHandler.class).error("Could not combine the views", ex);
            MessageDialog.openError(shell, TITLE, "The views could not be combined; nothing was changed:\n" + ex.getMessage());
            return null;
        }
        run(model, ViewGenerator.add(dialog.folder(), view, TITLE));
        if(Features.isEnabled(Feature.RATIONALIZE_ZONES)) {
            try {
                var result = ZoneRationalizer.plan(List.of(view));
                if(result.changed()) {
                    run(model, new EditsCommand("Prettify diagram", result.edits()));
                }
            }
            catch(RuntimeException ex) {
                ILog.of(CombineViewsHandler.class).error("Could not lay out the combined view", ex);
                MessageDialog.openWarning(shell, TITLE, "The views are combined, but Prettify diagram could not lay the new view out:\n" + ex.getMessage());
            }
        }
        try {
            EditorManager.openDiagramEditor(view);
        }
        catch(RuntimeException ex) {
            // the view is created; opening it is only a convenience
        }
        return null;
    }

    private static void run(IArchimateModel model, Command command) {
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
    }
}
