package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;

/**
 * Menu bar > Rules & patterns: Technical patterns... and Technology stacks... open the list of the patterns model's
 * templates of that kind; Import pastes one onto the open view.
 */
public class TemplateListHandler extends AbstractHandler {

    static final String STACKS_COMMAND = "com.pixlabs.archi.enterprisetoolkit.technologyStacks";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        TemplateListDialog.Kind kind = STACKS_COMMAND.equals(event.getCommand().getId())
                ? TemplateListDialog.Kind.STACKS : TemplateListDialog.Kind.PATTERNS;
        IArchimateDiagramModel view = HandlerUtil.getActiveEditor(event) instanceof IDiagramModelEditor editor
                && editor.getModel() instanceof IArchimateDiagramModel v ? v : null;
        List<TemplateListDialog.Row> rows;
        try {
            rows = TemplateListDialog.rows(kind);
        }
        catch(Exception ex) {
            ILog.of(TemplateListHandler.class).error("Could not read the patterns model", ex);
            MessageDialog.openError(shell, kind.title, "Could not read the patterns model:\n" + ex.getMessage());
            return null;
        }
        if(rows.isEmpty()) {
            MessageDialog.openInformation(shell, kind.title, "The patterns model has no " + kind.title.toLowerCase() + ". A view or grouping with "
                    + "the property template = " + (kind == TemplateListDialog.Kind.STACKS ? "technology-stack" : TemplateViews.PATTERN) + " is one.");
            return null;
        }
        new TemplateListDialog(shell, kind, rows, view).open();
        return null;
    }
}
