package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.handlers.HandlerUtil;

import com.pixlabs.archi.enterprisetoolkit.Features.Feature;
import com.pixlabs.archi.enterprisetoolkit.MenuEntries.Entry;

/** Alt+Enter, or "Search actions...": finds an entry of Archi's and the plugin's menus by what is typed, and runs it. */
public class SearchActionsHandler extends AbstractHandler {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.searchActions";

    @Override
    public boolean isEnabled() {
        return Features.isEnabled(Feature.SEARCH_ACTIONS);
    }

    @Override
    public Object execute(ExecutionEvent event) {
        IWorkbenchWindow window = HandlerUtil.getActiveWorkbenchWindow(event);
        if(window == null) {
            return null;
        }
        Shell shell = window.getShell();
        Control focus = shell.getDisplay().getFocusControl();
        // read before the window opens: the menus depend on what has the focus and is selected
        SearchActionsDialog[] dialog = new SearchActionsDialog[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> dialog[0] = new SearchActionsDialog(shell, MenuEntries.of(shell, focus)));
        if(dialog[0].open() != Window.OK || dialog[0].chosen() == null) {
            return null;
        }
        Entry entry = dialog[0].chosen();
        shell.setActive();
        if(focus != null && !focus.isDisposed()) {
            focus.setFocus();
        }
        // once Archi's window is the active one again, as the entries expect
        shell.getDisplay().asyncExec(() -> {
            if(!shell.isDisposed() && !MenuEntries.run(entry)) {
                MessageDialog.openInformation(shell, SearchActionsDialog.TITLE, "\"" + entry.label() + "\" can't be used right now.");
            }
        });
        return null;
    }
}
