package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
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
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Match;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Stack;

/**
 * The items of the Technology stack submenu of the right-click menus of an element (on a view or
 * in the model tree): one per "technology-stack" value of the technology stack templates of the
 * patterns model that the element can have (see {@link #valuesFor}), the element's current value
 * marked, then Clear. Choosing one sets the element's technology-stack property.
 */
public class TechnologyStackMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    /** The property the menu sets, and the matching rule of the templates that holds its value. */
    static final String PROPERTY = "technology-stack";
    static final String CHANNEL = "access-channel";

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setTechnologyStack";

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
            return new IContributionItem[] { disabled("Select one element to set its technology stack") };
        }

        List<String> values;
        try {
            values = valuesFor(element, Patterns.stacks());
        }
        catch(Exception ex) {
            ILog.of(TechnologyStackMenuItems.class).error("Could not read the technology stack templates", ex);
            return new IContributionItem[] { disabled("The technology stack templates could not be read") };
        }
        if(values.isEmpty()) {
            return new IContributionItem[] { disabled("No technology stack fits " + RuleFixes.label(element)) };
        }

        String current = currentValue(element);
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(String value : values) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".value." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = (value.equals(current) ? value + "   ✓" : value).replace("&", "&&");
            parameter.parameters = Map.of(SetTechnologyStackHandler.VALUE_PARAMETER, value);
            items.add(new CommandContributionItem(parameter));
        }
        items.add(new Separator());
        CommandContributionItemParameter clear = new CommandContributionItemParameter(locator,
                COMMAND + ".clear", COMMAND, CommandContributionItem.STYLE_PUSH);
        clear.label = "Clear";
        items.add(new CommandContributionItem(clear));
        return items.toArray(new IContributionItem[0]);
    }

    /**
     * The technology-stack values the element can take: for each technology stack template of
     * the element's type, its technology-stack value, when the template fits the element's
     * access-channel (a template with an access-channel rule fits an element holding that
     * channel, customer.app included; with no access-channel on the element, every template
     * of the type is possible). Each value once, in the order of the templates; a comma list
     * gives each of its items.
     */
    static List<String> valuesFor(IArchimateElement element, List<Stack> stacks) {
        boolean hasChannel = element.getProperties().stream()
                .anyMatch(p -> CHANNEL.equals(p.getKey()) && p.getValue() != null && !p.getValue().isBlank());
        Set<String> values = new LinkedHashSet<>();
        for(Stack stack : stacks) {
            if(!stack.types().contains(element.eClass().getName())) {
                continue;
            }
            String value = null;
            boolean fits = true;
            for(Match match : stack.match()) {
                if(PROPERTY.equals(match.key())) {
                    value = match.value();
                }
                else if(!CHANNEL.equals(match.key()) || hasChannel) {
                    fits &= Channels.fitsRule(element.getProperties(), match.key(), match.value());
                }
            }
            if(fits && value != null) {
                for(String item : value.split(",")) {
                    if(!item.isBlank()) {
                        values.add(item.strip());
                    }
                }
            }
        }
        return List.copyOf(values);
    }

    /** The element's technology-stack value, or null. */
    private static String currentValue(IArchimateElement element) {
        for(IProperty property : element.getProperties()) {
            if(PROPERTY.equals(property.getKey())) {
                return property.getValue();
            }
        }
        return null;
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
