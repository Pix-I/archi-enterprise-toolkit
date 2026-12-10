package com.pixlabs.archi.enterprisetoolkit.model;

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
 * Right-click > Set vital > (value), next to Set status: gives the selected elements of the allowed
 * types that value, or clears it ("Clear"). One undoable step per model.
 */
public class SetVitalHandler extends AbstractHandler {

    /** The command parameter holding the value's name; absent means clear. */
    public static final String VALUE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setVital.value";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        Vital vital = Vital.get();
        String name = event.getParameter(VALUE_PARAMETER);
        Vital.Value value = name == null ? null : vital.value(name);
        if(name != null && value == null) {
            return null;
        }

        Map<IArchimateModel, List<IArchimateElement>> byModel = new LinkedHashMap<>();
        for(IArchimateElement element : vital.elementsOf(structured.toList())) {
            if(element.getArchimateModel() != null) {
                byModel.computeIfAbsent(element.getArchimateModel(), m -> new java.util.ArrayList<>()).add(element);
            }
        }
        String label = value == null ? "Clear " + vital.propertyName() : "Set " + vital.propertyName() + " to " + value.name();
        List<String> problems = new java.util.ArrayList<>();
        for(Map.Entry<IArchimateModel, List<IArchimateElement>> entry : byModel.entrySet()) {
            EditsCommand command = new EditsCommand(label, vital.editsFor(entry.getValue(), value, Vital::archiveImage, problems));
            CommandStack stack = (CommandStack)entry.getKey().getAdapter(CommandStack.class);
            if(command.canExecute() && stack != null) {
                stack.execute(command);
            }
        }
        if(!problems.isEmpty()) {
            org.eclipse.jface.dialogs.MessageDialog.openWarning(HandlerUtil.getActiveShell(event), label, String.join("\n", problems));
        }
        return null;
    }
}
