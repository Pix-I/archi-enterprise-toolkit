package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

/**
 * The items of the Validate submenu: "Each view as its own diagram type" first, then "As
 * (diagram type)" for each diagram type of diagram-types.json that active rules apply to.
 */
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
        ConnectionRules rules;
        try {
            rules = ConnectionRules.get();
        }
        catch(Exception ex) {
            ILog.of(ValidateMenuItems.class).error("Could not read the validation rules", ex);
            rules = new ConnectionRules(List.of());
        }
        List<IContributionItem> items = new ArrayList<>();
        if(rules.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
            none.label = "No validation rules (see Rules && patterns > Validation rules...)";
            items.add(new CommandContributionItem(none));
            return items.toArray(new IContributionItem[0]);
        }
        CommandContributionItemParameter own = new CommandContributionItemParameter(locator,
                COMMAND + ".own", COMMAND, CommandContributionItem.STYLE_PUSH);
        own.label = "Each view as its own diagram type";
        own.tooltip = "Checks each view against the rules of its diagramType property (Set diagram type), and the rules for every type";
        items.add(new CommandContributionItem(own));
        items.add(new Separator());
        int i = 0;
        for(String diagramType : ValidationRulesHandler.diagramTypes()) {
            if(!rules.hasRulesFor(diagramType)) {
                continue;
            }
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".type." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = "As " + diagramType.replace("&", "&&");
            parameter.parameters = Map.of(CheckRulesHandler.DIAGRAM_TYPE_PARAMETER, diagramType);
            items.add(new CommandContributionItem(parameter));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
