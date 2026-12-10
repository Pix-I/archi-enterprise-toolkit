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

/** The items of the Validate submenu: one per file in config/model/rules/ (the file name is the diagram type). */
public class ValidateMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.checkRules";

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
        List<String> diagramTypes;
        try {
            diagramTypes = ConnectionRules.get().diagramTypes();
        }
        catch(Exception ex) {
            ILog.of(ValidateMenuItems.class).error("Could not read the connection rules", ex);
            diagramTypes = List.of();
        }
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(String diagramType : diagramTypes) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".type." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = diagramType.replace("&", "&&");
            parameter.parameters = Map.of(CheckRulesHandler.DIAGRAM_TYPE_PARAMETER, diagramType);
            items.add(new CommandContributionItem(parameter));
        }
        if(items.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
            none.label = "No rules in config/model/rules/";
            items.add(new CommandContributionItem(none));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
