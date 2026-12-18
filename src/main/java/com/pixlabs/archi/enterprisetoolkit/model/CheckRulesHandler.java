package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IDiagramModelComponent;
import com.archimatetool.model.IFolder;

/**
 * "Validate" in the Archi Toolbox submenu: checks the selected views against the validation
 * rules (the rule views of the patterns model, see {@link ConnectionRules}).
 * <ul>
 * <li>On a view (its background or anything on it): that view.</li>
 * <li>Views in the model tree: those views.</li>
 * <li>A folder in the model tree: every view in it.</li>
 * </ul>
 * Without a diagram type parameter, each view is checked as its own diagram type (its
 * diagramType property; a view without one gets only the rules for every type); with one,
 * every view is checked as that type. The broken rules are listed in a window, with a Fix
 * button for the rules that have a fix (see {@link BrokenRulesDialog}).
 */
public class CheckRulesHandler extends AbstractHandler {

    /** The diagram type's name, set by the "As (diagram type)" items; absent: each view's own. */
    public static final String DIAGRAM_TYPE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.checkRules.diagramType";

    static final String TITLE = "Validate";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);

        ConnectionRules rules;
        try {
            rules = ConnectionRules.get();
        }
        catch(Exception ex) {
            ILog.of(CheckRulesHandler.class).error("Could not read the validation rules", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the validation rules:\n" + ex.getMessage());
            return null;
        }
        if(rules.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "No validation rules are built into this plugin. Rules are drawn in the patterns "
                    + "model: in Archi, right-click it in the Models tree > Create new template view > Validation rule..., then rebuild the plugin.");
            return null;
        }
        String diagramType = event.getParameter(DIAGRAM_TYPE_PARAMETER);
        if(diagramType != null && diagramType.isBlank()) {
            diagramType = null;
        }

        Set<IArchimateDiagramModel> views = views(HandlerUtil.getCurrentSelection(event));
        if(views.isEmpty() && HandlerUtil.getActiveEditor(event) instanceof IDiagramModelEditor editor
                && editor.getModel() instanceof IArchimateDiagramModel view) {
            views.add(view);
        }
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select a view, or a folder with views.");
            return null;
        }

        new BrokenRulesDialog(shell, diagramType, new ArrayList<>(views), rules).open();
        return null;
    }

    /** The ArchiMate views the selection covers, without duplicates. */
    public static Set<IArchimateDiagramModel> views(ISelection selection) {
        Set<IArchimateDiagramModel> result = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IArchimateDiagramModel view) {
                    result.add(view);
                }
                else if(object instanceof IDiagramModelComponent component
                        && component.getDiagramModel() instanceof IArchimateDiagramModel view) {
                    result.add(view);
                }
                else if(object instanceof IFolder folder) {
                    addFromFolder(folder, result);
                }
            }
        }
        return result;
    }

    private static void addFromFolder(IFolder folder, Set<IArchimateDiagramModel> result) {
        for(Object element : folder.getElements()) {
            if(element instanceof IArchimateDiagramModel view) {
                result.add(view);
            }
        }
        for(IFolder child : folder.getFolders()) {
            addFromFolder(child, result);
        }
    }
}
