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

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Set status > (value), next to Archi's Set Concept Type: gives the selected elements
 * that status (the property in status.json), or removes it ("Clear"). One undoable
 * step per model.
 */
public class SetStatusHandler extends AbstractHandler {

    /** The command parameter holding the value; absent means clear. */
    public static final String VALUE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setStatus.value";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        StatusProperty status = StatusProperty.get();
        String value = event.getParameter(VALUE_PARAMETER);
        if(value != null && !status.values().contains(value)) {
            return null;
        }
        Map<IArchimateModel, List<IArchimateElement>> byModel = new LinkedHashMap<>();
        for(IArchimateElement element : status.elementsOf(structured.toList())) {
            if(element.getArchimateModel() != null) {
                byModel.computeIfAbsent(element.getArchimateModel(), m -> new ArrayList<>()).add(element);
            }
        }
        String label = value == null ? "Clear " + status.propertyName() : "Set " + status.propertyName() + " to " + value;
        for(Map.Entry<IArchimateModel, List<IArchimateElement>> entry : byModel.entrySet()) {
            EditsCommand command = new EditsCommand(label, status.editsFor(entry.getValue(), value));
            CommandStack stack = (CommandStack)entry.getKey().getAdapter(CommandStack.class);
            if(!command.canExecute()) {
                continue;
            }
            if(stack != null) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        return null;
    }
}
