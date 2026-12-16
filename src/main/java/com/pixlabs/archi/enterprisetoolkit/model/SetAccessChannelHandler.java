package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.window.Window;
import org.eclipse.ui.dialogs.ListSelectionDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Set access channel > (value), just under Set status: gives the selected elements (of
 * the types in access-channel.json) that access channel, replacing the one they had, or
 * removes it ("Clear"). Several... asks for any number of them (those every selected element
 * has ticked) and sets them as a comma-separated list ("customer, employee"), in the
 * configuration's order, each element keeping its specifications. One undoable step per model.
 */
public class SetAccessChannelHandler extends AbstractHandler {

    /** The command parameter holding the value; absent means clear. */
    public static final String VALUE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setAccessChannel.value";
    /** The command parameter asking to choose several values ("true"): they are set as a comma-separated list. */
    public static final String SEVERAL_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setAccessChannel.several";

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        StatusProperty channel = StatusProperty.accessChannel();
        String value = event.getParameter(VALUE_PARAMETER);
        boolean several = "true".equals(event.getParameter(SEVERAL_PARAMETER));
        if(value != null && !channel.values().contains(value)) {
            return null;
        }
        Map<IArchimateModel, List<IArchimateConcept>> byModel = new LinkedHashMap<>();
        for(IArchimateConcept element : channel.elementsOf(structured.toList())) {
            if(element.getArchimateModel() != null) {
                byModel.computeIfAbsent(element.getArchimateModel(), m -> new ArrayList<>()).add(element);
            }
        }
        List<String> chosen = null;
        if(several) {
            List<IArchimateConcept> all = byModel.values().stream().flatMap(List::stream).toList();
            if(all.isEmpty()) {
                return null;
            }
            chosen = choose(HandlerUtil.getActiveShell(event), channel, all);
            if(chosen == null) {
                return null; // cancelled
            }
        }
        String label = several ? (chosen.isEmpty() ? "Clear " + channel.propertyName() : "Set " + channel.propertyName() + " to " + String.join(", ", chosen))
                : value == null ? "Clear " + channel.propertyName() : "Set " + channel.propertyName() + " to " + value;
        for(Map.Entry<IArchimateModel, List<IArchimateConcept>> entry : byModel.entrySet()) {
            EditsCommand command = new EditsCommand(label, several ? channel.editsForSeveral(entry.getValue(), chosen) : channel.editsFor(entry.getValue(), value));
            if(!command.canExecute()) {
                continue;
            }
            if(entry.getKey().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        return null;
    }

    /**
     * Asks which access channels to set, ticking those every element already has; null when
     * cancelled, empty to clear.
     */
    private static List<String> choose(org.eclipse.swt.widgets.Shell shell, StatusProperty channel, List<IArchimateConcept> elements) {
        ListSelectionDialog dialog = ListSelectionDialog.of(channel.values())
                .contentProvider(ArrayContentProvider.getInstance())
                .labelProvider(new LabelProvider())
                .message("Access channels of " + (elements.size() == 1 ? "\"" + elements.get(0).getName() + "\"" : elements.size() + " elements")
                        + ", set as a comma-separated list (none ticked clears it):")
                .title("Set " + channel.propertyName())
                .preselect(channel.sharedItems(elements).toArray())
                .okButtonTextWhenNoSelection("Clear")
                .create(shell);
        if(dialog.open() != Window.OK) {
            return null;
        }
        List<String> chosen = new ArrayList<>();
        for(Object result : dialog.getResult()) {
            chosen.add(String.valueOf(result));
        }
        return chosen;
    }
}
