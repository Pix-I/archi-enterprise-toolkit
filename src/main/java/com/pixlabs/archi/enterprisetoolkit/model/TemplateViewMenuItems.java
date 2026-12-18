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

import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes.DiagramType;

/**
 * The items of Create new template view > View template: one per diagram type of
 * config/model/views/diagram-types.json.
 */
public class TemplateViewMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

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
        List<DiagramType> types;
        try {
            types = DiagramTypes.get().types();
        }
        catch(Exception ex) {
            ILog.of(TemplateViewMenuItems.class).error("Could not read the diagram types", ex);
            types = List.of();
        }
        String command = CreateTemplateViewHandler.COMMAND;
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(DiagramType type : types) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    command + ".type." + i++, command, CommandContributionItem.STYLE_PUSH);
            parameter.label = type.name().replace("&", "&&") + "...";
            parameter.tooltip = type.description();
            parameter.parameters = Map.of(CreateTemplateViewHandler.KIND_PARAMETER, TemplateViews.VIEW,
                    CreateTemplateViewHandler.TYPE_PARAMETER, type.name());
            items.add(new CommandContributionItem(parameter));
        }
        if(items.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    command + ".none", command, CommandContributionItem.STYLE_PUSH);
            none.label = "No diagram types in config/model/views/diagram-types.json";
            none.parameters = Map.of(CreateTemplateViewHandler.KIND_PARAMETER, TemplateViews.VIEW);
            items.add(new CommandContributionItem(none));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
