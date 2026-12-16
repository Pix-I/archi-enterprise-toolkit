package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Archi Toolbox > Request new pattern / technology stack > (kind): draws, in the selected (or
 * open) model's Views > Pattern requests folder, a view with the template's properties and
 * starting content and short notes saying what to fill in (see {@link PatternRequests}). One
 * undo step; the view opens.
 */
public class RequestPatternHandler extends AbstractHandler {

    public static final String KIND_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.requestPattern.kind";
    static final String TITLE = "Request new pattern / technology stack";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        String kind = event.getParameter(KIND_PARAMETER);
        if(kind == null || !PatternRequests.KINDS.containsKey(kind)) {
            return null;
        }
        IArchimateModel model = modelOf(event);
        if(model == null) {
            MessageDialog.openInformation(shell, TITLE, "Select something in a model (or open one of its views) first: the request is drawn in that model.");
            return null;
        }
        Set<String> taken = new java.util.HashSet<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && PatternRequests.isRequest(view)) {
                taken.add(TemplateViews.normalize(view.getName()));
            }
        }
        List<EditsCommand.Edit> edits = new ArrayList<>();
        IFolder folder = requestsFolder(model, edits);
        TemplateViews.Created created;
        if(TemplateViews.APPLICATION_PATTERN.equals(kind)) {
            IInputValidator validator = text -> text.isBlank() ? "Give the pattern a name."
                    : taken.contains(TemplateViews.normalize(text)) ? "A request is already named \"" + text.strip() + "\"." : null;
            InputDialog dialog = new InputDialog(shell, "Request a new application pattern",
                    "An application pattern is a standard way of building an application service.\n\nName:", "", validator);
            if(dialog.open() != Window.OK) {
                return null;
            }
            created = TemplateViews.applicationPattern(model, folder, dialog.getValue().strip());
        }
        else {
            boolean pattern = TemplateViews.PATTERN.equals(kind);
            TemplateViewDialog dialog = new TemplateViewDialog(shell, pattern, taken);
            if(dialog.open() != Window.OK) {
                return null;
            }
            created = pattern
                    ? TemplateViews.pattern(model, folder, dialog.name(), dialog.source(), dialog.target(), dialog.relationship())
                    : TemplateViews.stack(model, folder, dialog.name(), dialog.chosenTypes(), dialog.match());
        }
        edits.addAll(created.edits());
        // the figures are on the view already (the builder draws them before the edits run)
        edits.addAll(PatternRequests.requestEdits(created.view(), kind, null));
        EditsCommand command = new EditsCommand("Request new " + PatternRequests.KINDS.get(kind), edits);
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        try {
            EditorManager.openDiagramEditor(created.view());
        }
        catch(RuntimeException ex) {
            // drawn; opening it is only a convenience
        }
        return null;
    }

    /** Views > Pattern requests, created (as an edit) when the model has none. */
    static IFolder requestsFolder(IArchimateModel model, List<EditsCommand.Edit> edits) {
        IFolder views = model.getFolder(FolderType.DIAGRAMS);
        for(IFolder folder : views.getFolders()) {
            if(PatternRequests.FOLDER.equalsIgnoreCase(String.valueOf(folder.getName()).strip())) {
                return folder;
            }
        }
        IFolder folder = IArchimateFactory.eINSTANCE.createFolder();
        folder.setName(PatternRequests.FOLDER);
        edits.add(new EditsCommand.Edit(() -> views.getFolders().add(folder), () -> views.getFolders().remove(folder)));
        return folder;
    }

    /** The model of the selection, else of the open diagram. */
    static IArchimateModel modelOf(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IArchimateModelObject modelObject && modelObject.getArchimateModel() != null) {
                    return modelObject.getArchimateModel();
                }
            }
        }
        if(HandlerUtil.getActiveEditor(event) instanceof IDiagramModelEditor editor && editor.getModel() != null) {
            return editor.getModel().getArchimateModel();
        }
        return null;
    }
}
