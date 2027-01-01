package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;

/**
 * Runs when Archi starts (org.eclipse.ui.startup in plugin.xml) and switches on
 * {@link DefaultProperties}, the rename check of {@link DuplicateNames} and the folder
 * properties of new template views and folders ({@link TemplateDefaults}) on the
 * UI thread, where Archi changes its models, and the learning of Quick actions
 * ({@link com.pixlabs.archi.enterprisetoolkit.ActionLearning}); then looks for newer patterns on the patterns
 * repository's release branch, in the background ({@link com.pixlabs.archi.enterprisetoolkit.connectors.PatternSync}),
 * and for a newer plugin on the release chosen ({@link com.pixlabs.archi.enterprisetoolkit.connectors.ReleaseUpdate}).
 */
public class DefaultPropertiesStartup implements IStartup {

    @Override
    public void earlyStartup() {
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
            DefaultProperties.install();
            DuplicateNames.install();
            TemplateDefaults.install();
            com.pixlabs.archi.enterprisetoolkit.ActionLearning.install();
            com.pixlabs.archi.enterprisetoolkit.connectors.PatternSync.atStartup();
            com.pixlabs.archi.enterprisetoolkit.connectors.ReleaseUpdate.atStartup();
        });
    }
}
