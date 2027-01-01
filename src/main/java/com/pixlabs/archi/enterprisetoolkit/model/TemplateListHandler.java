package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.Features;

/**
 * Menu bar > Rules & patterns > Search patterns...: the patterns the plugin uses, in
 * {@link TemplateListDialog}; with an application component selected, those linked to it can be
 * listed alone.
 */
public class TemplateListHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateElement application = null;
        if(Features.isEnabled(Features.Feature.LINKED_PATTERNS) && HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection) {
            for(Object item : selection.toList()) {
                IArchimateElement component = LinkedPatterns.applicationOf(item);
                if(application == null && component != null && component.getName() != null && !component.getName().isBlank()) {
                    application = component;
                }
            }
        }
        List<TemplateListDialog.Entry> entries;
        try {
            entries = TemplateListDialog.entries(application == null ? List.of() : LinkedPatterns.names(application.getName().strip()));
        }
        catch(Exception ex) {
            ILog.of(TemplateListHandler.class).error("Could not read the patterns", ex);
            MessageDialog.openError(shell, TemplateListDialog.TITLE, "Could not read the patterns of the plugin:\n" + ex.getMessage());
            return null;
        }
        if(entries.isEmpty()) {
            MessageDialog.openInformation(shell, TemplateListDialog.TITLE, "The plugin has no patterns: none was built into it or downloaded by Sync patterns.");
            return null;
        }
        new TemplateListDialog(shell, entries, LinkedPatternsHandler.activeView(HandlerUtil.getActiveEditor(event)), application).open();
        return null;
    }
}
