package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

import com.archimatetool.model.IArchimateConcept;

/**
 * The items of the Set status submenu: one per value in status.json, the selection's
 * current value marked, then Clear.
 */
public class StatusMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setStatus";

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
        StatusProperty status = property();
        java.util.Set<String> current = currentValues(status);
        List<IContributionItem> items = new ArrayList<>();
        for(String value : status.values()) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    command() + ".value." + value, command(), CommandContributionItem.STYLE_PUSH);
            parameter.label = current.contains(value) ? value + "   ✓" : value;
            parameter.parameters = Map.of(valueParameter(), value);
            items.add(new CommandContributionItem(parameter));
        }
        if(status.several() && severalParameter() != null) {
            CommandContributionItemParameter several = new CommandContributionItemParameter(locator,
                    command() + ".several", command(), CommandContributionItem.STYLE_PUSH);
            several.label = "Several...";
            several.tooltip = "Choose several values at once: they are set as a comma-separated list";
            several.parameters = Map.of(severalParameter(), "true");
            items.add(new CommandContributionItem(several));
        }
        items.add(new Separator());
        CommandContributionItemParameter clear = new CommandContributionItemParameter(locator,
                command() + ".clear", command(), CommandContributionItem.STYLE_PUSH);
        clear.label = "Clear";
        items.add(new CommandContributionItem(clear));
        return items.toArray(new IContributionItem[0]);
    }

    /** The configuration of the menu (Set access channel overrides it). */
    protected StatusProperty property() {
        return StatusProperty.get();
    }

    protected String command() {
        return COMMAND;
    }

    protected String valueParameter() {
        return SetStatusHandler.VALUE_PARAMETER;
    }

    /** The command parameter asking to choose several values (null: no Several... item). */
    protected String severalParameter() {
        return null;
    }

    /**
     * The values to mark: the status every selected element and relationship has; with several
     * values allowed, each value every one of them has in its list.
     */
    private java.util.Set<String> currentValues(StatusProperty status) {
        try {
            ISelectionService service = locator.getService(ISelectionService.class);
            ISelection selection = service == null ? null : service.getSelection();
            if(selection instanceof IStructuredSelection structured) {
                List<IArchimateConcept> elements = status.elementsOf(structured.toList());
                if(elements.isEmpty()) {
                    return java.util.Set.of();
                }
                if(status.several()) {
                    return status.sharedItems(elements);
                }
                String shared = status.sharedValue(elements);
                return shared == null ? java.util.Set.of() : java.util.Set.of(shared);
            }
        }
        catch(RuntimeException ex) {
            // no selection service: nothing marked
        }
        return java.util.Set.of();
    }
}
