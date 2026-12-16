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
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperties;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Template status > (status), in the template project: gives the selected views and groupings
 * that status (their "status" property), or removes it (None). One undoable step per model.
 */
public class SetTemplateStatusHandler extends AbstractHandler {

    /** The command parameter holding the status; absent means None. */
    public static final String STATUS_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setTemplateStatus.status";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        String status = event.getParameter(STATUS_PARAMETER);
        if(status != null && !TemplateStatus.VALUES.contains(status)) {
            return null;
        }
        apply(targetsOf(structured.toList()), status);
        return null;
    }

    /** Sets the status of the templates, one undo step per model. */
    static void apply(List<? extends IProperties> targets, String status) {
        Map<IArchimateModel, List<IProperties>> byModel = new LinkedHashMap<>();
        for(IProperties target : targets) {
            byModel.computeIfAbsent(TemplateViews.modelOf(target), m -> new ArrayList<>()).add(target);
        }
        String label = status == null ? "Remove template status" : "Set template status to " + status;
        for(Map.Entry<IArchimateModel, List<IProperties>> entry : byModel.entrySet()) {
            EditsCommand command = new EditsCommand(label, TemplateStatus.editsFor(entry.getValue(), status));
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
    }

    /** The views and groupings of the template project in the selection (not folders), each once. */
    static List<IProperties> targetsOf(List<?> items) {
        Set<IProperties> targets = new LinkedHashSet<>();
        for(Object item : items) {
            IProperties target = TemplateKind.targetOf(item);
            if(target != null && !(target instanceof IFolder)) {
                targets.add(target);
            }
        }
        return new ArrayList<>(targets);
    }
}
