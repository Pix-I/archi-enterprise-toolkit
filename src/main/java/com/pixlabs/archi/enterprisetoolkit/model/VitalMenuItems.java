package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

/** The items of the Set vital submenu: one per configured value (e.g. global, scope), then Clear. */
public class VitalMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setVital";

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
        Vital vital = Vital.get();
        List<IContributionItem> items = new ArrayList<>();
        for(Vital.Value value : vital.values()) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".value." + value.name(), COMMAND, CommandContributionItem.STYLE_PUSH);
            parameter.label = value.marker() == null ? value.name() : value.name() + "   " + value.marker();
            parameter.parameters = Map.of(SetVitalHandler.VALUE_PARAMETER, value.name());
            items.add(new CommandContributionItem(parameter));
        }
        items.add(new Separator());
        CommandContributionItemParameter clear = new CommandContributionItemParameter(locator,
                COMMAND + ".clear", COMMAND, CommandContributionItem.STYLE_PUSH);
        clear.label = "Clear";
        items.add(new CommandContributionItem(clear));
        return items.toArray(new IContributionItem[0]);
    }
}
