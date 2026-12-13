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

/** The model tree's New menu, in the Views folder: one item per diagram type of diagram-types.json. */
public class NewTypedViewMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.newTypedView";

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
        List<DiagramTypes.DiagramType> types;
        try {
            types = DiagramTypes.get().types();
        }
        catch(Exception ex) {
            ILog.of(NewTypedViewMenuItems.class).error("Could not read the diagram types", ex);
            types = List.of();
        }
        List<IContributionItem> items = new ArrayList<>();
        if(types.isEmpty()) {
            return new IContributionItem[0];
        }
        items.add(new Separator());
        int i = 0;
        for(DiagramTypes.DiagramType type : types) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".type." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            parameter.label = type.name().replace("&", "&&");
            parameter.tooltip = type.description();
            parameter.parameters = Map.of(NewTypedViewHandler.TYPE_PARAMETER, type.name());
            items.add(new CommandContributionItem(parameter));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
