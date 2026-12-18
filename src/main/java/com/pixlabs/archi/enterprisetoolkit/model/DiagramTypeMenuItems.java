package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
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

import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes.DiagramType;

/**
 * The items of the Set diagram type submenu: one per diagram type of
 * config/model/views/diagram-types.json (the selected views' type ticked), then Clear.
 */
public class DiagramTypeMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setDiagramType";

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
        DiagramTypes diagramTypes = null;
        try {
            diagramTypes = DiagramTypes.get();
            types = diagramTypes.types();
        }
        catch(Exception ex) {
            ILog.of(DiagramTypeMenuItems.class).error("Could not read the diagram types", ex);
            types = List.of();
        }
        DiagramType current = diagramTypes == null ? null : diagramTypes.named(currentType());
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(DiagramType type : types) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".type." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            String label = type.name().replace("&", "&&");
            parameter.label = type == current ? label + "   ✓" : label;
            parameter.tooltip = type.description();
            parameter.parameters = Map.of(SetDiagramTypeHandler.TYPE_PARAMETER, type.name());
            items.add(new CommandContributionItem(parameter));
        }
        if(items.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
            none.label = "No diagram types in config/model/views/diagram-types.json";
            none.parameters = Map.of(SetDiagramTypeHandler.TYPE_PARAMETER, "");
            items.add(new CommandContributionItem(none));
            return items.toArray(new IContributionItem[0]);
        }
        items.add(new Separator());
        CommandContributionItemParameter clear = new CommandContributionItemParameter(locator,
                COMMAND + ".clear", COMMAND, CommandContributionItem.STYLE_PUSH);
        clear.label = "Clear";
        items.add(new CommandContributionItem(clear));
        return items.toArray(new IContributionItem[0]);
    }

    /** The diagram type every selected view has, or null. */
    private String currentType() {
        try {
            ISelectionService service = locator.getService(ISelectionService.class);
            ISelection selection = service == null ? null : service.getSelection();
            if(selection instanceof IStructuredSelection structured) {
                return SetDiagramTypeHandler.sharedType(DiagramTypeViews.viewsOf(structured.toList()));
            }
        }
        catch(RuntimeException ex) {
            // no selection service: nothing ticked
        }
        return null;
    }
}
