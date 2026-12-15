package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.INameable;
import com.archimatetool.model.IProperties;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Right-click a view or grouping of the template project (in the model tree, on a view's
 * background or a grouping's figure) > Rule properties...: edits it as a validation rule (see
 * {@link RuleDialog}); a view or grouping that is not a template yet becomes a rule. Its name,
 * documentation and properties change as one undo step.
 */
public class RulePropertiesHandler extends AbstractHandler {

    static final String TITLE = "Rule properties";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        Object item = selection instanceof IStructuredSelection structured ? structured.getFirstElement() : null;
        IProperties owner = RuleProperties.ownerOf(item);
        if(owner == null || !RuleProperties.isRuleCandidate(item)) {
            MessageDialog.openInformation(shell, TITLE, "Select a validation rule of the template project (the model saved as "
                    + TemplateViews.FILE_NAME + "): a view or grouping that is a rule, or one that is not a template yet. "
                    + "To start a new rule, right-click a folder > Create new template view > Validation rule...");
            return null;
        }
        var model = ((IArchimateModelObject)owner).getArchimateModel();
        Set<String> taken = new LinkedHashSet<>(TemplateViews.templateNames(model));
        if(TemplateViews.template(owner) != null) {
            taken.remove(TemplateViews.normalize(((INameable)owner).getName())); // its own name
        }
        RuleDialog dialog = new RuleDialog(shell, RuleProperties.read(owner), RuleProperties.drawn(owner), taken,
                ValidationRulesHandler.diagramTypes());
        if(dialog.open() != Window.OK) {
            return null;
        }
        EditsCommand command = RuleProperties.command(owner, dialog.values());
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        return null;
    }
}
