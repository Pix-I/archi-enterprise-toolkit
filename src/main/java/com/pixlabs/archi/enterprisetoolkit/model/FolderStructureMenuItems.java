package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

/** The items of the Init folder structure submenu: one per structure in config/model/folder-structures.json. */
public class FolderStructureMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.initFolderStructure";

    private IServiceLocator locator;

    @Override
    public void initialize(IServiceLocator serviceLocator) {
        this.locator = serviceLocator;
    }

    @Override
    protected IContributionItem[] getContributionItems() {
        if(locator == null) {
            return new IContributionItem[0];
        }
        List<FolderStructures.Structure> structures;
        try {
            structures = FolderStructures.get();
        }
        catch(Exception ex) {
            ILog.of(FolderStructureMenuItems.class).error("Could not read the folder structures", ex);
            structures = List.of();
        }
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(FolderStructures.Structure structure : structures) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".structure." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = structure.name().replace("&", "&&");
            parameter.parameters = Map.of(InitFolderStructureHandler.STRUCTURE_PARAMETER, structure.name());
            items.add(new CommandContributionItem(parameter));
        }
        if(items.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
            none.label = "No structures (config/model/folder-structures.json)";
            items.add(new CommandContributionItem(none));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
