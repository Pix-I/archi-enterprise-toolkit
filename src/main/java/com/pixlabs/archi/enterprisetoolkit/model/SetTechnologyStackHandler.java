package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Right-click > Technology stack > (value): sets the element's technology-stack property to the
 * value (or removes it, "Clear"), as one undoable step. The technology stack templates of the
 * patterns model then fit the element when their access-channel and type do.
 */
public class SetTechnologyStackHandler extends AbstractHandler {

    /** The command parameter holding the value; absent means clear. */
    public static final String VALUE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.setTechnologyStack.value";

    @Override
    public Object execute(ExecutionEvent event) {
        IArchimateElement element = TechnologyStackMenuItems.elementOf(HandlerUtil.getCurrentSelection(event));
        if(element == null || element.getArchimateModel() == null) {
            return null;
        }
        String value = event.getParameter(VALUE_PARAMETER);
        // the same edits as Set status, for the technology-stack property (no status notes)
        StatusProperty property = new StatusProperty(TechnologyStackMenuItems.PROPERTY, null, List.of());
        String label = value == null ? "Clear " + TechnologyStackMenuItems.PROPERTY
                : "Set " + TechnologyStackMenuItems.PROPERTY + " to " + value;
        EditsCommand command = new EditsCommand(label, property.editsFor(List.of(element), value));
        if(!command.canExecute()) {
            return null;
        }
        if(element.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        return null;
    }
}
