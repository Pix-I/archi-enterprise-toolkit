package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IProperties;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Template > (kind), in the template project: gives the selected views, groupings and folders
 * that kind of template (their "template" property), or removes it (None). A grouping can't be a
 * view template. One undoable step per model.
 */
public class SetTemplateHandler extends AbstractHandler {

    /** The command parameter holding the kind; absent means None. */
    public static final String KIND_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setTemplate.kind";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        String kind = event.getParameter(KIND_PARAMETER);
        if(kind != null && !TemplateKind.KINDS.containsKey(kind)) {
            return null;
        }
        Map<IArchimateModel, List<IProperties>> byModel = new LinkedHashMap<>();
        for(IProperties target : targetsOf(structured.toList())) {
            if(kind != null && !TemplateKind.kindsFor(target).contains(kind)) {
                continue;
            }
            byModel.computeIfAbsent(TemplateViews.modelOf(target), m -> new ArrayList<>()).add(target);
        }
        String label = kind == null ? "Remove template" : "Set template to " + TemplateKind.KINDS.get(kind);
        for(Map.Entry<IArchimateModel, List<IProperties>> entry : byModel.entrySet()) {
            EditsCommand command = new EditsCommand(label, TemplateKind.editsFor(entry.getValue(), kind));
            if(!command.canExecute()) {
                continue;
            }
            if(entry.getKey() != null && entry.getKey().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        return null;
    }

    /** The views, groupings and folders of the template project in the selection, each once. */
    static List<IProperties> targetsOf(List<?> items) {
        Set<IProperties> targets = new LinkedHashSet<>();
        for(Object item : items) {
            IProperties target = TemplateKind.targetOf(item);
            if(target != null) {
                targets.add(target);
            }
        }
        return new ArrayList<>(targets);
    }
}
