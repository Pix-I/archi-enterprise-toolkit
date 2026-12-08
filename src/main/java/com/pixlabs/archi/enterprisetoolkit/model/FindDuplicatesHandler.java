package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.connectors.SyncHandler;

/**
 * "Find duplicates" in the Archi Toolbox submenu: for the selected elements (or the
 * elements on a view or in a folder), asks about each one that has a possible
 * duplicate (see {@link DuplicateNames}) whether to merge it.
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

        int found = 0;
        int merged = 0;
        Set<String> declined = new HashSet<>();
        for(IArchimateElement element : elements) {
            if(element.getArchimateModel() == null) {
                continue; // merged away earlier in this run
            }
            // Don't ask about the same pair twice (A then B, after "Keep both" on A)
            List<IArchimateElement> duplicates = DuplicateNames.duplicatesOf(element).stream()
                    .filter(d -> !declined.contains(pair(element, d)))
                    .toList();
            if(duplicates.isEmpty()) {
                continue;
            }
            found++;
            IArchimateElement keep = MergeDialog.ask(shell, element, duplicates);
            if(keep != null) {
                DuplicateNames.merge(element, keep);
                merged++;
            }
            else {
                duplicates.forEach(d -> declined.add(pair(element, d)));
            }
        }

        if(found == 0) {
            MessageDialog.openInformation(shell, "Find duplicates", "No possible duplicates found among " + elements.size()
                    + (elements.size() == 1 ? " element." : " elements."));
        }
        else if(merged > 0) {
            MessageDialog.openInformation(shell, "Find duplicates", merged + (merged == 1 ? " element was" : " elements were") + " merged.");
        }
        return null;
    }

    private static String pair(IArchimateElement a, IArchimateElement b) {
        return a.getId().compareTo(b.getId()) < 0 ? a.getId() + "|" + b.getId() : b.getId() + "|" + a.getId();
    }
}
