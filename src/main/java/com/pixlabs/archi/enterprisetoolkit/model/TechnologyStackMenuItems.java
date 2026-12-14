package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Stack;

/**
 * The items of the Technology stack submenu of the right-click menus of an element (on a view or
 * in the model tree): one per technology stack that fits the element (its type, and its
 * properties such as access-channel, see {@link Stack#fits}). Disabled when no single element is
 * selected or no stack fits it.
 */
public class TechnologyStackMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.technologyStack";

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
        IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        ISelection selection = window == null ? null : window.getSelectionService().getSelection();
        IArchimateElement element = elementOf(selection);
        if(element == null) {
            return new IContributionItem[] { disabled("Select one element to apply a technology stack to") };
        }

        List<Stack> fitting;
        try {
            fitting = Patterns.stacks().stream().filter(s -> s.fits(element)).toList();
        }
        catch(Exception ex) {
            ILog.of(TechnologyStackMenuItems.class).error("Could not read the technology stacks", ex);
            return new IContributionItem[] { disabled("The technology stacks could not be read") };
        }
        if(fitting.isEmpty()) {
            return new IContributionItem[] { disabled("No technology stack fits " + RuleFixes.label(element)) };
        }

        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(Stack stack : fitting) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".stack." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = stack.name().replace("&", "&&");
            parameter.parameters = Map.of(ApplyTechnologyStackHandler.STACK_PARAMETER, stack.name());
            items.add(new CommandContributionItem(parameter));
        }
        return items.toArray(new IContributionItem[0]);
    }

    private static IContributionItem disabled(String label) {
        Action action = new Action(label.replace("&", "&&")) {
        };
        action.setEnabled(false);
        return new ActionContributionItem(action);
    }

    /**
     * The element of a selection of exactly one element: a figure on a view or an element in the
     * model tree (null otherwise, or when several are selected).
     */
    static IArchimateElement elementOf(ISelection selection) {
        if(!(selection instanceof IStructuredSelection structured) || structured.size() != 1) {
            return null;
        }
        Object item = structured.getFirstElement();
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject figure) {
            return figure.getArchimateElement();
        }
        return object instanceof IArchimateElement element ? element : null;
    }
}
