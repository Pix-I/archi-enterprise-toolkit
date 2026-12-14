package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Stack;

/**
 * Right-click an element > Technology stack > (stack): draws the element on a new view with the
 * technology stack applied to it (the stack's elements and relationships below it, the element's
 * figure where its {source} is), as one step that Edit > Undo reverts, then opens the view. The
 * stacks offered are those that fit the element (type, and its properties such as access-channel).
 */
public class ApplyTechnologyStackHandler extends AbstractHandler {

    /** The technology stack's name, set by the Technology stack submenu items. */
    public static final String STACK_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.technologyStack.stack";

    static final String TITLE = "Technology stack";

    private static final int X = 20;
    private static final int Y = 20;
    private static final int WIDTH = 120;
    private static final int HEIGHT = 55;

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateElement element = TechnologyStackMenuItems.elementOf(HandlerUtil.getCurrentSelection(event));
        if(element == null) {
            MessageDialog.openInformation(shell, TITLE, "Select one element (in the model tree or on a view) to apply a technology stack to.");
            return null;
        }
        Stack stack;
        try {
            String name = event.getParameter(STACK_PARAMETER);
            stack = Patterns.stacks().stream().filter(s -> s.name().equals(name)).findFirst().orElse(null);
            if(stack == null) {
                MessageDialog.openInformation(shell, TITLE, "Choose a technology stack in the Technology stack menu.");
                return null;
            }
        }
        catch(Exception ex) {
            ILog.of(ApplyTechnologyStackHandler.class).error("Could not read the technology stacks", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the technology stacks:\n" + ex.getMessage());
            return null;
        }

        IArchimateModel model = element.getArchimateModel();
        String name = element.getName() == null || element.getName().isBlank() ? "(unnamed)" : element.getName().strip();
        IArchimateDiagramModel view = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
        view.setName(name + " - " + stack.name());
        UUIDFactory.generateNewID(view);
        IDiagramModelArchimateObject figure = IArchimateFactory.eINSTANCE.createDiagramModelArchimateObject();
        UUIDFactory.generateNewID(figure);
        figure.setArchimateElement(element);
        figure.setBounds(X, Y, WIDTH, HEIGHT);
        view.getChildren().add(figure);

        StackApply apply = new StackApply(view, model);
        try {
            apply.apply(element, stack, Patterns.root(stack));
        }
        catch(java.util.concurrent.CancellationException ex) {
            return null; // cancelled at a technology stack change: nothing applied
        }
        catch(Exception ex) {
            ILog.of(ApplyTechnologyStackHandler.class).error("Could not apply the technology stack " + stack.name(), ex);
            MessageDialog.openError(shell, TITLE, "Could not apply \"" + stack.name() + "\":\n" + ex.getMessage());
            return null;
        }

        IFolder views = model.getFolder(FolderType.DIAGRAMS);
        ViewGenerator.Generated generated = new ViewGenerator.Generated(view, 0, apply.edits, apply.created, 0, apply.notes,
                List.of(), List.of(), apply.applied);
        EditsCommand command = ViewGenerator.add(views, generated, TITLE + " " + stack.name());
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stackOfModel) {
            stackOfModel.execute(command);
        }
        else {
            command.execute();
        }
        EditorManager.openDiagramEditor(view);

        if(apply.applied.isEmpty() || !apply.notes.isEmpty()) {
            StringBuilder message = new StringBuilder(apply.applied.isEmpty() ? "\"" + stack.name() + "\" was not applied to \"" + name + "\"."
                    : "\"" + stack.name() + "\" applied to \"" + name + "\", with notes:");
            apply.notes.forEach(note -> message.append("\n• ").append(note));
            MessageDialog.openInformation(shell, TITLE, message.toString());
        }
        return null;
    }
}
