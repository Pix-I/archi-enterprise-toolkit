package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.ui.handlers.HandlerUtil;

/** "Features..." in the plugin's top menu: opens the {@link FeaturesDialog}. */
public class FeaturesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        new FeaturesDialog(HandlerUtil.getActiveShell(event)).open();
        return null;
    }
}
