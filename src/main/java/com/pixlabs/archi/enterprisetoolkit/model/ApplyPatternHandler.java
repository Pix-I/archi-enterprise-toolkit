package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Pattern;

/**
 * "Apply pattern > (pattern)" in the Archi Toolbox submenu of a view: draws the pattern
 * for each selected relationship on the view "technological view" (see {@link PatternApply}),
 * as one step that Edit > Undo reverts, then opens that view.
 */
public class ApplyPatternHandler extends AbstractHandler {

    /** The pattern's name (its view in the patterns model), set by the Apply pattern submenu items. */
    public static final String PATTERN_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.applyPattern.pattern";

    static final String TITLE = "Apply pattern";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Pattern pattern;
        try {
            pattern = Patterns.named(event.getParameter(PATTERN_PARAMETER));
            if(pattern == null) {
                MessageDialog.openInformation(shell, TITLE, Patterns.get().isEmpty()
                        ? "No patterns are configured: set \"archimate.model\" in config/model/patterns/patterns.json."
                        : "Choose a pattern in the Apply pattern menu.");
                return null;
            }
        }
        catch(Exception ex) {
            ILog.of(ApplyPatternHandler.class).error("Could not read the patterns", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the patterns:\n" + ex.getMessage());
            return null;
        }

        List<IArchimateRelationship> relationships = new ArrayList<>(relationships(HandlerUtil.getCurrentSelection(event)));
        if(relationships.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select the relationships to apply \"" + pattern.name()
                    + "\" to (from " + RuleFixes.type(type(pattern.sourceType())) + " to " + PatternApply.targetsText(pattern) + ")"
                    + (pattern.multi() ? ": one from each source to each of its targets." : "."));
            return null;
        }

        PatternApply.Planned planned;
        try {
            planned = PatternApply.plan(pattern, Patterns.root(pattern), relationships);
        }
        catch(java.util.concurrent.CancellationException ex) {
            return null; // the user cancelled at a technology stack change: nothing applied
        }
        catch(Exception ex) {
            ILog.of(ApplyPatternHandler.class).error("Could not apply the pattern " + pattern.name(), ex);
            MessageDialog.openError(shell, TITLE, "Could not apply \"" + pattern.name() + "\":\n" + ex.getMessage());
            return null;
        }

        boolean applied = false;
        if(planned.command().canExecute() && planned.view() != null
                && relationships.get(0).getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
            applied = true;
        }
        if(applied) {
            EditorManager.openDiagramEditor(planned.view());
        }

        StringBuilder message = new StringBuilder();
        if(applied) {
            message.append("\"").append(pattern.name()).append("\" on the view \"").append(planned.view().getName()).append("\":\n");
            planned.done().forEach(line -> message.append("\n• ").append(line));
        }
        if(!planned.skipped().isEmpty()) {
            message.append(applied ? "\n\nLeft out:\n" : "Nothing was applied:\n");
            planned.skipped().forEach(line -> message.append("\n• ").append(line));
        }
        if(applied) {
            message.append("\n\nEdit > Undo reverts it.");
        }
        MessageDialog.openInformation(shell, TITLE, message.toString());
        return null;
    }

    /** The relationships in the selection (connections on a view, or relationships in the model tree), without duplicates. */
    static Set<IArchimateRelationship> relationships(ISelection selection) {
        Set<IArchimateRelationship> result = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IDiagramModelArchimateConnection connection) {
                    result.add(connection.getArchimateRelationship());
                }
                else if(object instanceof IArchimateRelationship relationship) {
                    result.add(relationship);
                }
            }
        }
        return result;
    }

    private static org.eclipse.emf.ecore.EClass type(String name) {
        return (org.eclipse.emf.ecore.EClass)com.archimatetool.model.IArchimatePackage.eINSTANCE.getEClassifier(name);
    }
}
