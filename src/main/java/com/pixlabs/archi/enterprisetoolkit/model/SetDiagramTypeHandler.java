package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Set diagram type > (type) on views: sets their diagramType property (the one Validate and
 * Generate read) to a type of config/model/views/diagram-types.json, or removes it ("Clear").
 * One undoable step per model.
 */
public class SetDiagramTypeHandler extends AbstractHandler {

    /** The command parameter holding the type's name; absent means clear. */
    public static final String TYPE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setDiagramType.type";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        String type = event.getParameter(TYPE_PARAMETER);
        if(type != null) {
            try {
                DiagramTypes.DiagramType known = DiagramTypes.get().named(type);
                if(known == null) {
                    return null; // not a configured type (e.g. the "no types" item)
                }
                type = known.name();
            }
            catch(Exception ex) {
                return null;
            }
        }
        Map<IArchimateModel, List<IArchimateDiagramModel>> byModel = new LinkedHashMap<>();
        for(IArchimateDiagramModel view : DiagramTypeViews.viewsOf(structured.toList())) {
            byModel.computeIfAbsent(view.getArchimateModel(), m -> new ArrayList<>()).add(view);
        }
        String label = type == null ? "Clear diagram type" : "Set diagram type to " + type;
        for(var entry : byModel.entrySet()) {
            List<EditsCommand.Edit> edits = editsFor(entry.getValue(), type);
            if(edits.isEmpty()) {
                continue;
            }
            EditsCommand command = new EditsCommand(label, edits);
            if(entry.getKey() != null && entry.getKey().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        return null;
    }

    /**
     * The edits giving the views that diagram type (null: none). The first diagramType
     * property (name case and spaces around ignored) takes the value and is renamed
     * diagramType; any other one goes.
     */
    static List<EditsCommand.Edit> editsFor(List<IArchimateDiagramModel> views, String type) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(IArchimateDiagramModel view : views) {
            List<IProperty> found = new ArrayList<>();
            for(IProperty property : view.getProperties()) {
                if(DiagramTypes.PROPERTY.equalsIgnoreCase(property.getKey() == null ? "" : property.getKey().strip())) {
                    found.add(property);
                }
            }
            if(type != null && found.size() == 1 && type.equals(found.get(0).getValue()) && DiagramTypes.PROPERTY.equals(found.get(0).getKey())) {
                continue; // already that type
            }
            List<IProperty> gone = new ArrayList<>(found);
            if(type != null && !found.isEmpty()) {
                // its name written as Validate and Generate read it
                IProperty kept = gone.remove(0);
                String oldKey = kept.getKey();
                String old = kept.getValue();
                String value = type;
                edits.add(new EditsCommand.Edit(() -> {
                    kept.setKey(DiagramTypes.PROPERTY);
                    kept.setValue(value);
                }, () -> {
                    kept.setKey(oldKey);
                    kept.setValue(old);
                }));
            }
            else if(type != null) {
                IProperty added = IArchimateFactory.eINSTANCE.createProperty();
                added.setKey(DiagramTypes.PROPERTY);
                added.setValue(type);
                edits.add(new EditsCommand.Edit(() -> view.getProperties().add(added), () -> view.getProperties().remove(added)));
            }
            for(IProperty property : gone) {
                int[] index = new int[1];
                edits.add(new EditsCommand.Edit(() -> {
                    index[0] = view.getProperties().indexOf(property);
                    view.getProperties().remove(property);
                }, () -> view.getProperties().add(index[0], property)));
            }
        }
        return edits;
    }

    /** The diagram type every view has (as written), or null when they differ or have none. */
    static String sharedType(List<IArchimateDiagramModel> views) {
        String shared = null;
        for(IArchimateDiagramModel view : views) {
            String type = DiagramTypes.typeOf(view);
            if(type == null || (shared != null && !shared.equals(type))) {
                return null;
            }
            shared = type;
        }
        return shared;
    }
}
