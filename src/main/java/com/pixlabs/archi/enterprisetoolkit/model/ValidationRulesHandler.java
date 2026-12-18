package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

/** Menu bar > Rules & patterns > Validation rules...: lists the validation rules (see {@link ValidationRulesDialog}). */
public class ValidationRulesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        ConnectionRules rules;
        try {
            rules = ConnectionRules.get();
        }
        catch(Exception ex) {
            ILog.of(ValidationRulesHandler.class).error("Could not read the validation rules", ex);
            MessageDialog.openError(shell, ValidationRulesDialog.TITLE, "Could not read the validation rules:\n" + ex.getMessage());
            return null;
        }
        if(rules.isEmpty()) {
            MessageDialog.openInformation(shell, ValidationRulesDialog.TITLE, "No validation rules are built into this plugin.\n\n"
                    + "Rules are drawn in the patterns model (config/model/patterns/patterns.archimate): in Archi, right-click it in the "
                    + "Models tree > Create new template view > Validation rule..., save it, then rebuild and reinstall the plugin.");
            return null;
        }
        new ValidationRulesDialog(shell, rules, diagramTypes()).open();
        return null;
    }

    /** The diagram types of diagram-types.json, in its order. */
    static List<String> diagramTypes() {
        try {
            return DiagramTypes.get().types().stream().map(DiagramTypes.DiagramType::name).toList();
        }
        catch(Exception ex) {
            ILog.of(ValidationRulesHandler.class).error("Could not read the diagram types", ex);
            return List.of();
        }
    }
}
