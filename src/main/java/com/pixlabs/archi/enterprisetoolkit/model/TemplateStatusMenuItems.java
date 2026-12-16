package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.ISelectionService;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

import com.archimatetool.model.IProperties;

/**
 * The items of the Template status submenu (template project): one per status, the status every
 * selected view or grouping has ticked, then None.
 */
public class TemplateStatusMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setTemplateStatus";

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
        Set<String> statuses = new HashSet<>();
        for(IProperties target : targets()) {
            statuses.add(TemplateStatus.of(target));
        }
        String current = statuses.size() == 1 ? statuses.iterator().next() : null;
        List<IContributionItem> items = new ArrayList<>();
        for(String status : TemplateStatus.VALUES) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".status." + status.replace(' ', '-'), COMMAND, CommandContributionItem.STYLE_PUSH);
            parameter.label = label(status) + (status.equals(current) ? "   ✓" : "");
            parameter.tooltip = TemplateStatus.isBuilt(status) ? "Built into the plugin" : "Not built into the plugin";
            parameter.parameters = Map.of(SetTemplateStatusHandler.STATUS_PARAMETER, status);
            items.add(new CommandContributionItem(parameter));
        }
        items.add(new Separator());
        CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
        none.label = "None (counts as published)";
        items.add(new CommandContributionItem(none));
        return items.toArray(new IContributionItem[0]);
    }

    /** "ready for review" -> "Ready for review". */
    static String label(String status) {
        return status == null || status.isEmpty() ? "" : Character.toUpperCase(status.charAt(0)) + status.substring(1);
    }

    private List<IProperties> targets() {
        try {
            ISelectionService service = locator.getService(ISelectionService.class);
            ISelection selection = service == null ? null : service.getSelection();
            if(selection instanceof IStructuredSelection structured) {
                return SetTemplateStatusHandler.targetsOf(structured.toList());
            }
        }
        catch(RuntimeException ex) {
            // no selection service: nothing ticked
        }
        return List.of();
    }
}
