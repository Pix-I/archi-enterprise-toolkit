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

import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Pattern;

/** The items of the Apply pattern submenu: one per view of the patterns model (config/model/patterns/patterns.json). */
public class PatternMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.applyPattern";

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
        List<Pattern> patterns;
        try {
            patterns = Patterns.get();
        }
        catch(Exception ex) {
            ILog.of(PatternMenuItems.class).error("Could not read the patterns", ex);
            patterns = List.of();
        }
        List<IContributionItem> items = new ArrayList<>();
        int i = 0;
        for(Pattern pattern : patterns) {
            CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator,
                    COMMAND + ".pattern." + i++, COMMAND, CommandContributionItem.STYLE_PUSH);
            // '&' marks a mnemonic in menu labels
            parameter.label = pattern.name().replace("&", "&&");
            parameter.parameters = Map.of(ApplyPatternHandler.PATTERN_PARAMETER, pattern.name());
            items.add(new CommandContributionItem(parameter));
        }
        if(items.isEmpty()) {
            CommandContributionItemParameter none = new CommandContributionItemParameter(locator,
                    COMMAND + ".none", COMMAND, CommandContributionItem.STYLE_PUSH);
            none.label = "No patterns (config/model/patterns/patterns.json)";
            items.add(new CommandContributionItem(none));
        }
        return items.toArray(new IContributionItem[0]);
    }
}
