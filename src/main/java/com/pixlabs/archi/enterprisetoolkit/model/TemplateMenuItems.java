package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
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

import com.archimatetool.model.IGrouping;
import com.archimatetool.model.IProperties;

/**
 * The items of the Template submenu (template project): one per kind of template, the kind every
 * selected item has marked (✓, or "from folder" when they take it from their folder), then None.
 */
public class TemplateMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setTemplate";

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
        List<IProperties> targets = targets();
        boolean grouping = targets.stream().anyMatch(t -> t instanceof IGrouping);
        String own = shared(targets, TemplateKind::own);
        String inherited = own == null ? shared(targets, t -> t instanceof IGrouping ? null : TemplateKind.inheritedKind((EObject)t)) : null;
        List<IContributionItem> items = new ArrayList<>();
        for(Map.Entry<String, String> kind : TemplateKind.KINDS.entrySet()) {
            if(grouping && TemplateViews.VIEW.equals(kind.getKey())) {
                continue; // a grouping can't be a view template
            }
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".kind." + kind.getKey(), COMMAND, CommandContributionItem.STYLE_PUSH);
            boolean isOwn = kind.getKey().equals(own) || (TemplateViews.PATTERN.equals(kind.getKey()) && TemplateViews.LEGACY_PATTERN.equals(own));
            parameter.label = kind.getValue() + (isOwn ? "   ✓" : kind.getKey().equals(inherited) ? "   (from folder)" : "");
            parameter.tooltip = "template = " + kind.getKey();
            parameter.parameters = Map.of(SetTemplateHandler.KIND_PARAMETER, kind.getKey());
            items.add(new CommandContributionItem(parameter));
        }
        items.add(new Separator());
        CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
        none.label = "None";
        none.tooltip = "Removes the \"template\" property (a view or folder then takes its folder's, if any)";
        items.add(new CommandContributionItem(none));
        return items.toArray(new IContributionItem[0]);
    }

    /** The value every target has, or null. */
    private static String shared(List<IProperties> targets, java.util.function.Function<IProperties, String> value) {
        Set<String> values = new HashSet<>();
        for(IProperties target : targets) {
            values.add(value.apply(target));
        }
        return values.size() == 1 ? values.iterator().next() : null;
    }

    private List<IProperties> targets() {
        try {
            ISelectionService service = locator.getService(ISelectionService.class);
            ISelection selection = service == null ? null : service.getSelection();
            if(selection instanceof IStructuredSelection structured) {
                return SetTemplateHandler.targetsOf(structured.toList());
            }
        }
        catch(RuntimeException ex) {
            // no selection service: nothing marked
        }
        return List.of();
    }
}
