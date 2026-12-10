package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.EditPart;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.pixlabs.archi.enterprisetoolkit.connectors.SyncHandler;

/**
 * "Find duplicates" in the Archi Toolbox submenu: for the selected elements (or the
 * elements on a view or in a folder), asks about each one that has a possible
 * duplicate (see {@link DuplicateNames}) whether to merge it.
 * <p>
 * When two or more elements are selected directly (on a view or in the model tree),
 * only those elements are compared with each other. Otherwise (one element, a view
 * or a folder) each element is compared with the whole model.
 */
public class FindDuplicatesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Set<IArchimateElement> elements = SyncHandler.elements(HandlerUtil.getCurrentSelection(event));
        if(elements.isEmpty()) {
            MessageDialog.openInformation(shell, "Find duplicates", "Select elements, a view, or a folder with elements.");
            return null;
        }

        // Elements picked one by one keep the check among themselves
        Set<IArchimateElement> picked = selectedElements(HandlerUtil.getCurrentSelection(event));
        Set<IArchimateElement> scope = picked.size() >= 2 ? picked : null;
        if(scope != null) {
            elements = picked;
        }

        int found = 0;
        int merged = 0;
        Set<String> declined = new HashSet<>();
        for(IArchimateElement element : elements) {
            if(element.getArchimateModel() == null) {
                continue; // merged away earlier in this run
            }
            List<IArchimateElement> candidates = scope == null ? DuplicateNames.duplicatesOf(element)
                    : DuplicateNames.duplicatesOf(element, scope.stream().filter(e -> e.getArchimateModel() != null).toList());
            // Don't ask about the same pair twice (A then B, after "Keep both" on A)
            List<IArchimateElement> duplicates = candidates.stream()
                    .filter(d -> !declined.contains(pair(element, d)))
                    .toList();
            if(duplicates.isEmpty()) {
                continue;
            }
            found++;
            MergeDialog.Choice choice = MergeDialog.ask(shell, element, duplicates);
            if(choice != null) {
                DuplicateNames.merge(element, choice.keep(), choice.combineRelationships());
                merged++;
            }
            else {
                duplicates.forEach(d -> declined.add(pair(element, d)));
            }
        }

        if(found == 0) {
            MessageDialog.openInformation(shell, "Find duplicates", scope != null
                    ? "No possible duplicates found among the " + scope.size() + " selected elements."
                    : "No possible duplicates found for " + elements.size() + (elements.size() == 1 ? " element." : " elements."));
        }
        else if(merged > 0) {
            MessageDialog.openInformation(shell, "Find duplicates", merged + (merged == 1 ? " element was" : " elements were") + " merged.");
        }
        return null;
    }

    /** The elements selected directly (not through a view or a folder). */
    static Set<IArchimateElement> selectedElements(ISelection selection) {
        Set<IArchimateElement> result = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IDiagramModelArchimateObject diagramObject) {
                    object = diagramObject.getArchimateConcept();
                }
                if(object instanceof IArchimateElement element) {
                    result.add(element);
                }
            }
        }
        return result;
    }

    private static String pair(IArchimateElement a, IArchimateElement b) {
        return a.getId().compareTo(b.getId()) < 0 ? a.getId() + "|" + b.getId() : b.getId() + "|" + a.getId();
    }
}
