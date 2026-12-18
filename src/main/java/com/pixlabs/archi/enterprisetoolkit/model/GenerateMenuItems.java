package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes.DiagramType;

/**
 * The items of the Generate submenu: one per diagram type of config/model/views/diagram-types.json,
 * or, when a view with a diagramType property is selected or open, one per diagram type it
 * connects to.
 */
public class GenerateMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.generate";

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
        String from = null;
        try {
            GenerateHandler.Context context = null;
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            IWorkbenchPage page = window == null ? null : window.getActivePage();
            if(page != null && page.getActivePart() != null) {
                var provider = page.getActivePart().getSite().getSelectionProvider();
                context = GenerateHandler.context(page.getActivePart(), provider == null ? null : provider.getSelection());
            }
            DiagramTypes diagramTypes = DiagramTypes.get();
            if(context != null && context.source() != null) {
                from = DiagramTypes.typeOf(context.source());
                types = diagramTypes.generatable(context.source());
                if(diagramTypes.named(from) == null) {
                    from = null;
                }
            }
            else {
                types = diagramTypes.types();
            }
        }
        catch(Exception ex) {
            ILog.of(GenerateMenuItems.class).error("Could not read the diagram types", ex);
            types = List.of();
        }
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(DiagramType type : types) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".type." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = type.name().replace("&", "&&");
            parameter.tooltip = type.description();
            parameter.parameters = Map.of(GenerateHandler.DIAGRAM_TYPE_PARAMETER, type.name());
            items.add(new CommandContributionItem(parameter));
        }
        if(items.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
            none.label = from != null ? "No diagram type is connected to " + from.replace("&", "&&")
                    : "No diagram types in config/model/views/diagram-types.json";
            items.add(new CommandContributionItem(none));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
