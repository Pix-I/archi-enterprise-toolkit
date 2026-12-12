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
        StatusProperty status = StatusProperty.get();
        String current = currentValue(status);
        List<IContributionItem> items = new ArrayList<>();
        for(String value : status.values()) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".value." + value, COMMAND, CommandContributionItem.STYLE_PUSH);
            parameter.label = value.equals(current) ? value + "   ✓" : value;
            parameter.parameters = Map.of(SetStatusHandler.VALUE_PARAMETER, value);
            items.add(new CommandContributionItem(parameter));
        }
        items.add(new Separator());
        CommandContributionItemParameter clear = new CommandContributionItemParameter(locator,
                COMMAND + ".clear", COMMAND, CommandContributionItem.STYLE_PUSH);
        clear.label = "Clear";
        items.add(new CommandContributionItem(clear));
        return items.toArray(new IContributionItem[0]);
    }

    /** The status every selected element and relationship has, or null. */
    private String currentValue(StatusProperty status) {
        try {
            ISelectionService service = locator.getService(ISelectionService.class);
            ISelection selection = service == null ? null : service.getSelection();
            if(selection instanceof IStructuredSelection structured) {
                List<IArchimateConcept> elements = status.elementsOf(structured.toList());
                return elements.isEmpty() ? null : status.sharedValue(elements);
            }
        }
        catch(RuntimeException ex) {
            // no selection service: nothing marked
        }
        return null;
    }
}
