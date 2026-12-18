package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.ui.handlers.HandlerUtil;

/** "Preferences..." in the Archi Toolbox vX.Y.Z menu: opens the {@link PreferencesDialog}. */
public class PreferencesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        new PreferencesDialog(HandlerUtil.getActiveShell(event)).open();
        return null;
    }
}
