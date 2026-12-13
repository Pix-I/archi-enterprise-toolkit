package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Archi Toolbox > Prettify diagram, on an open view or on views selected in the
 * model tree: see {@link ZoneRationalizer}. One undoable step per model.
 */
public class RationalizeZonesHandler extends AbstractHandler {

    static final String TITLE = "Prettify diagram";

    /** The views selected in the model tree, or else the view of the open diagram. */
    static List<IArchimateDiagramModel> views(IWorkbenchPart part, ISelection selection) {
        List<IArchimateDiagramModel> views = new ArrayList<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                if(item instanceof IArchimateDiagramModel view && !views.contains(view)) {
                    views.add(view);
                }
            }
        }
        if(views.isEmpty() && part instanceof IDiagramModelEditor editor && editor.getModel() instanceof IArchimateDiagramModel view) {
            views.add(view);
        }
        return views;
    }

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<IArchimateDiagramModel> views = views(HandlerUtil.getActivePart(event), HandlerUtil.getCurrentSelection(event));
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Open a view, or select views in the model tree.");
            return null;
        }
        run(shell, views);
        return null;
    }

    /** Rationalizes the views (one undoable step per model) and reports what changed. */
    public static void run(Shell shell, List<IArchimateDiagramModel> views) {
        Map<IArchimateModel, List<IArchimateDiagramModel>> byModel = new LinkedHashMap<>();
        for(IArchimateDiagramModel view : views) {
            byModel.computeIfAbsent(view.getArchimateModel(), m -> new ArrayList<>()).add(view);
        }
        int zones = 0, removed = 0, moved = 0, reattached = 0, dropped = 0, grown = 0, notes = 0, nested = 0, duplicates = 0;
        for(var entry : byModel.entrySet()) {
            ZoneRationalizer.Result result = ZoneRationalizer.plan(entry.getValue());
            if(!result.changed()) {
                continue;
            }
            EditsCommand command = new EditsCommand(TITLE, result.edits());
            if(entry.getKey() != null && entry.getKey().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
            zones += result.zones();
            removed += result.removed();
            moved += result.moved();
            reattached += result.reattached();
            dropped += result.dropped();
            grown += result.grown();
            notes += result.notes();
            nested += result.nested();
            duplicates += result.duplicates();
        }
        String on = views.size() == 1 ? "this view" : "these views";
        String notesLine = notes > 0 ? "- " + notes + " status note" + (notes == 1 ? "" : "s") + " put back in their element's top-left corner\n" : "";
        notesLine += nested > 0 ? "- " + nested + " part" + (nested == 1 ? "" : "s") + " of a composition or aggregation drawn inside "
                + (nested == 1 ? "its" : "their") + " whole (the connection taken off the view, the relationship kept)\n" : "";
        notesLine += duplicates > 0 ? "- " + duplicates + " connection" + (duplicates == 1 ? "" : "s") + " drawn twice between the same two figures taken off the view\n" : "";
        if(zones == 0 && (nested > 0 || duplicates > 0)) {
            MessageDialog.openInformation(shell, TITLE, "Tidied " + on + ".\n\n" + notesLine
                    + "\nOnly the view changed: no element or relationship was touched. Edit > Undo puts it back.");
            return;
        }
        if(zones == 0) {
            MessageDialog.openInformation(shell, TITLE, notes == 0 ? "Nothing to tidy on " + on + ": no element holding others is drawn more than once."
                    : "No element holding others is drawn more than once on " + on + ".\n\n" + notesLine + "\nEdit > Undo puts it back.");
            return;
        }
        MessageDialog.openInformation(shell, TITLE, (zones == 1 ? "1 element" : zones + " elements") + " holding others (networking zones, nodes, groupings...) drawn more than once on "
                + on + ": now drawn once.\n\n"
                + "- " + removed + " duplicate figure" + (removed == 1 ? "" : "s") + " removed\n"
                + "- " + moved + " figure" + (moved == 1 ? "" : "s") + " moved into the kept figure\n"
                + "- " + reattached + " connection" + (reattached == 1 ? "" : "s") + " moved to the kept figure"
                + (dropped > 0 ? ", " + dropped + " already there removed from the view" : "") + "\n"
                + "- what the kept figures hold laid out in a grid"
                + (grown > 0 ? ", " + grown + " figure" + (grown == 1 ? "" : "s") + " holding it enlarged to fit" : "") + "\n"
                + notesLine + "\n"
                + "Only the view changed: no element or relationship was touched. Edit > Undo puts it back.");
    }
}
