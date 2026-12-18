package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * "Status notes" in the context menu of views and the model tree.
 * <ul>
 * <li>Elements selected on a view: those elements.</li>
 * <li>A view (its background, or the view in the model tree): every element on it.</li>
 * <li>Elements selected in the model tree: every place they appear on a view.</li>
 * </ul>
 * Each gets the note for its status, and loses an old note if its status changed.
 * The changes are one undoable step per model.
 */
public class StatusNotesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }

        Map<IArchimateModel, Set<IDiagramModelArchimateObject>> selected = collect(structured);
        if(selected.isEmpty()) {
            MessageDialog.openInformation(HandlerUtil.getActiveShell(event), "Status notes", "Select a view, or elements that are on a view.");
            return null;
        }
        StatusNotes notes = StatusNotes.load();
        for(Map.Entry<IArchimateModel, Set<IDiagramModelArchimateObject>> entry : selected.entrySet()) {
            StatusNotesCommand command = new StatusNotesCommand(notes.changesFor(entry.getValue()));
            CommandStack stack = (CommandStack)entry.getKey().getAdapter(CommandStack.class);
            if(command.canExecute() && stack != null) {
                stack.execute(command);
            }
        }
        return null;
    }

    /** The elements on views that the selection covers, grouped by model. */
    static Map<IArchimateModel, Set<IDiagramModelArchimateObject>> collect(IStructuredSelection selection) {
        Set<IDiagramModelArchimateObject> objects = new LinkedHashSet<>();
        for(Object item : selection.toList()) {
            Object model = item instanceof EditPart part ? part.getModel() : item;
            if(model instanceof IDiagramModelArchimateObject object) {
                objects.add(object);
            }
            else if(model instanceof IDiagramModel diagram) {
                addAll(diagram, objects);
            }
            else if(model instanceof IArchimateElement element) {
                for(IDiagramModelArchimateComponent component : element.getReferencingDiagramComponents()) {
                    if(component instanceof IDiagramModelArchimateObject object) {
                        objects.add(object);
                    }
                }
            }
        }

        Map<IArchimateModel, Set<IDiagramModelArchimateObject>> byModel = new LinkedHashMap<>();
        for(IDiagramModelArchimateObject object : objects) {
            IArchimateModel model = object.getArchimateModel();
            if(model != null) {
                byModel.computeIfAbsent(model, m -> new LinkedHashSet<>()).add(object);
            }
        }
        return byModel;
    }

    /** Every element on the view, including elements nested inside other elements or groups. */
    private static void addAll(IDiagramModelContainer container, Set<IDiagramModelArchimateObject> objects) {
        List<IDiagramModelObject> children = new ArrayList<>(container.getChildren());
        for(IDiagramModelObject child : children) {
            if(child instanceof IDiagramModelArchimateObject object) {
                objects.add(object);
            }
            if(child instanceof IDiagramModelContainer nested) {
                addAll(nested, objects);
            }
        }
    }
}
