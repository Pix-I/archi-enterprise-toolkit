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
        int zones = 0, removed = 0, moved = 0, reattached = 0, dropped = 0, grown = 0, notes = 0, nested = 0, duplicates = 0, placed = 0, routed = 0, fitted = 0;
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
            placed += result.placed();
            routed += result.routed();
            fitted += result.fitted();
        }
        String on = views.size() == 1 ? "this view" : "these views";
        StringBuilder done = new StringBuilder();
        if(zones > 0) {
            done.append("- ").append(zones == 1 ? "1 element" : zones + " elements")
                    .append(" holding others (networking zones, nodes, groupings...) drawn more than once now drawn once: ")
                    .append(count(removed, "duplicate figure")).append(" removed, ").append(count(moved, "figure")).append(" moved into the kept figure, ")
                    .append(count(reattached, "connection")).append(" moved to it")
                    .append(dropped > 0 ? ", " + dropped + " already there removed from the view" : "").append("\n");
        }
        if(nested > 0) {
            done.append("- ").append(count(nested, "part")).append(" of a composition or aggregation drawn inside ").append(nested == 1 ? "its" : "their")
                    .append(" whole (the connection taken off the view, the relationship kept)\n");
        }
        if(duplicates > 0) {
            done.append("- ").append(count(duplicates, "connection")).append(" drawn twice between the same two figures taken off the view\n");
        }
        if(placed > 0 || grown > 0 || fitted > 0) {
            done.append("- laid out: ").append(count(placed, "figure")).append(" moved so linked figures are close by, with few crossing connections")
                    .append(grown > 0 ? ", " + count(grown, "figure") + " holding others sized to fit" : "")
                    .append(routed > 0 ? ", " + count(routed, "connection") + " bent around the figures between their ends" : "").append("\n");
        }
        if(fitted > 0) {
            done.append("- ").append(count(fitted, "element")).append(" resized to show ").append(fitted == 1 ? "its name" : "their names")
                    .append(" (never below Archi's default size)\n");
        }
        if(notes > 0) {
            done.append("- ").append(count(notes, "status note")).append(" put back in their element's top-left corner\n");
        }
        if(done.length() == 0) {
            MessageDialog.openInformation(shell, TITLE, "Nothing to tidy on " + on + ": it is already laid out.");
            return;
        }
        MessageDialog.openInformation(shell, TITLE, "Tidied " + on + ".\n\n" + done
                + "\nOnly the view changed: no element or relationship was touched. Edit > Undo puts it back.");
    }

    private static String count(int n, String what) {
        return n + " " + what + (n == 1 ? "" : "s");
    }
}
