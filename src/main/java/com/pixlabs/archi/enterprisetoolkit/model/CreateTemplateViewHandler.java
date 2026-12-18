package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Create new template view (model tree, template project only): kind = technical-pattern,
 * application-pattern, technology-stack, view (with diagramType) or rule. Asks what it needs, adds the view with its
 * starting content as one undo step, and opens it.
 */
public class CreateTemplateViewHandler extends AbstractHandler {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.createTemplateView";
    static final String KIND_PARAMETER = COMMAND + ".kind";
    static final String TYPE_PARAMETER = COMMAND + ".diagramType";
    static final String TITLE = "Create new template view";

    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        Shell shell = HandlerUtil.getActiveShell(event);
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        Object item = selection instanceof IStructuredSelection structured ? structured.getFirstElement() : null;
        IArchimateModel model = TemplateViews.modelOf(item);
        if(!TemplateViews.isTemplateProject(model)) {
            MessageDialog.openInformation(shell, TITLE, "Select something in the template project (the model saved as "
                    + TemplateViews.FILE_NAME + ") in the Models tree.");
            return null;
        }
        IFolder folder = TemplateViews.folderFor(item, model);
        String kind = event.getParameter(KIND_PARAMETER);
        var taken = TemplateViews.templateNames(model);

        TemplateViews.Created created;
        if(TemplateViews.VIEW.equals(kind)) {
            String type = event.getParameter(TYPE_PARAMETER);
            if(type == null || type.isBlank()) {
                MessageDialog.openInformation(shell, TITLE, "There are no diagram types in config/model/views/diagram-types.json.");
                return null;
            }
            var existing = TemplateViews.viewTemplateOf(model, type);
            if(existing != null) {
                if(MessageDialog.openQuestion(shell, TITLE, "\"" + existing.getName() + "\" is already the view template of \""
                        + type + "\" (one per diagram type). Open it?")) {
                    EditorManager.openDiagramEditor(existing);
                }
                return null;
            }
            IInputValidator validator = text -> text.isBlank() ? "Give the view template a name."
                    : taken.contains(TemplateViews.normalize(text)) ? "A template is already named \"" + text.strip() + "\": names must differ."
                    : null;
            String suggested = type + " frame";
            InputDialog dialog = new InputDialog(shell, "New view template", "The view template of \"" + type
                    + "\": what you draw on it is the frame of every view Generate builds for this diagram type.\n\nName:",
                    taken.contains(TemplateViews.normalize(suggested)) ? "" : suggested, validator);
            if(dialog.open() != Window.OK) {
                return null;
            }
            created = TemplateViews.view(model, folder, dialog.getValue(), type);
        }
        else if(TemplateViews.APPLICATION_PATTERN.equals(kind)) {
            IInputValidator validator = text -> text.isBlank() ? "Give the application pattern a name."
                    : taken.contains(TemplateViews.normalize(text)) ? "A template is already named \"" + text.strip() + "\": names must differ."
                    : null;
            InputDialog dialog = new InputDialog(shell, "New application pattern", "An application pattern is a standard way of building an "
                    + "application service. Suggest application patterns compares services with its name and documentation.\n\nName:",
                    "", validator);
            if(dialog.open() != Window.OK) {
                return null;
            }
            created = TemplateViews.applicationPattern(model, folder, dialog.getValue().strip());
        }
        else if(TemplateViews.RULE.equals(kind)) {
            RuleDialog dialog = new RuleDialog(shell, emptyRule(), null, taken, ValidationRulesHandler.diagramTypes());
            if(dialog.open() != Window.OK) {
                return null;
            }
            created = RuleProperties.create(model, folder, dialog.values(), dialog.kind(), dialog.source(), dialog.relationship(),
                    dialog.target());
        }
        else {
            boolean pattern = !TemplateViews.STACK.equals(kind);
            TemplateViewDialog dialog = new TemplateViewDialog(shell, pattern, taken);
            if(dialog.open() != Window.OK) {
                return null;
            }
            created = pattern
                    ? TemplateViews.pattern(model, folder, dialog.name(), dialog.source(), dialog.target(), dialog.relationship())
                    : TemplateViews.stack(model, folder, dialog.name(), dialog.chosenTypes(), dialog.match());
        }

        EditsCommand command = new EditsCommand(TITLE, created.edits());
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
            // the view is created; opening it is only a convenience
        }
        return null;
    }

    /** A new rule's starting values: an active error, for every diagram type. */
    private static RuleProperties.Values emptyRule() {
        return new RuleProperties.Values("", "error", true, java.util.List.of(), "", "", "", "", "", "", false, "", "", "", "", "", "", "",
                "", "", "", "", "", java.util.List.of());
    }
}
