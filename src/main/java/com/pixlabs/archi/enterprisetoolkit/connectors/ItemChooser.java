package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.List;

import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.dialogs.ElementListSelectionDialog;

/**
 * The pop-up that asks which of several repository items to use, listed by their
 * differentiator (e.g. metadata.name), with a filter box for long lists.
 */
final class ItemChooser {

    private ItemChooser() {
    }

    /** The item the user picked, or null when they cancel. */
    static RepositoryConnector.Item choose(Shell shell, String title, String message, List<RepositoryConnector.Item> items) {
        ElementListSelectionDialog dialog = new ElementListSelectionDialog(shell, new LabelProvider() {
            @Override
            public String getText(Object element) {
                return element instanceof RepositoryConnector.Item item ? item.label() : String.valueOf(element);
            }
        });
        dialog.setTitle(title);
        dialog.setMessage(message);
        dialog.setElements(items.toArray());
        dialog.setMultipleSelection(false);
        dialog.setAllowDuplicates(true);
        dialog.setInitialSelections(items.get(0));
        dialog.setSize(60, 18);
        return dialog.open() == Window.OK && dialog.getFirstResult() instanceof RepositoryConnector.Item item ? item : null;
    }
}
