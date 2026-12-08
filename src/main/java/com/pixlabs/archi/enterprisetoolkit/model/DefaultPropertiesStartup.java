package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;

/**
 * Runs when Archi starts (org.eclipse.ui.startup in plugin.xml) and switches on
 * {@link DefaultProperties} and the rename check of {@link DuplicateNames} on the
 * UI thread, where Archi changes its models.
 */
public class DefaultPropertiesStartup implements IStartup {

    @Override
    public void earlyStartup() {
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
            DefaultProperties.install();
            DuplicateNames.install();
        });
    }
}
