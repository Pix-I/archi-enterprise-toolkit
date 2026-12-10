package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;
import java.util.Objects;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDocumentable;
import com.archimatetool.model.INameable;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Right-click > "Edit as Markdown..." (next to Set status): opens the Markdown editor on the documentation
 * of the selected element, relationship, view, folder or group (or the purpose of the
 * model). "Save" puts the text back in one undoable step; "Export .md..." saves it as a file.
 */
public class EditMarkdownHandler extends AbstractHandler {

    /** What the editor works on: its text, how to change it, and what to call it. */
    record Target(IArchimateModel model, String name, String what, String text, java.util.function.Consumer<String> setter) {
    }

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Target target = targetOf(HandlerUtil.getCurrentSelection(event));
        if(target == null) {
            MessageDialog.openInformation(shell, "Markdown editor",
                    "Select an element, a relationship, a view, a folder or a model.");
            return null;
        }
        MarkdownEditorDialog dialog = new MarkdownEditorDialog(shell, target.what(), target.name(), target.text());
        if(dialog.open() != Window.OK || Objects.equals(dialog.text(), target.text())) {
            return null;
        }
        String before = target.text();
        String after = dialog.text();
        EditsCommand command = new EditsCommand("Edit documentation",
                List.of(new EditsCommand.Edit(() -> target.setter().accept(after), () -> target.setter().accept(before))));
        CommandStack stack = target.model() == null ? null : (CommandStack)target.model().getAdapter(CommandStack.class);
        if(stack != null) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        return null;
    }

    /** The first selected object the editor can work on, or null. */
    static Target targetOf(ISelection selection) {
        if(!(selection instanceof IStructuredSelection structured)) {
            return null;
        }
        for(Object item : structured.toList()) {
            Target target = targetOf(item instanceof EditPart part ? part.getModel() : item);
            if(target != null) {
                return target;
            }
        }
        return null;
    }

    static Target targetOf(Object object) {
        if(object instanceof IDiagramModelArchimateComponent component) {
            object = component.getArchimateConcept(); // an element or relationship on a view
        }
        if(object instanceof IArchimateModel model) {
            return new Target(model, nameOf(model), "Purpose of the model " + quoted(nameOf(model)),
                    model.getPurpose(), model::setPurpose);
        }
        if(object instanceof IDocumentable documentable) {
            IArchimateModel model = object instanceof IArchimateModelObject o ? o.getArchimateModel() : null;
            String name = nameOf(object);
            String type = typeName(object);
            return new Target(model, name, "Documentation of " + quoted(name) + (type.isEmpty() ? "" : " (" + type + ")"),
                    documentable.getDocumentation(), documentable::setDocumentation);
        }
        return null;
    }

    private static String nameOf(Object object) {
        String name = object instanceof INameable nameable ? nameable.getName() : null;
        return name == null || name.isBlank() ? "(unnamed)" : name.strip();
    }

    private static String quoted(String name) {
        return "“" + name + "”";
    }

    /** The type as Archi shows it (e.g. "Business Actor"), or the class name outside Archi. */
    private static String typeName(Object object) {
        try {
            return com.archimatetool.editor.ui.ArchiLabelProvider.INSTANCE.getDefaultName(((org.eclipse.emf.ecore.EObject)object).eClass());
        }
        catch(Throwable e) {
            return object instanceof org.eclipse.emf.ecore.EObject eObject ? eObject.eClass().getName() : "";
        }
    }
}
