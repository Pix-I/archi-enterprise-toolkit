package com.pixlabs.archi.enterprisetoolkit.connectors;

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

/** The items of the Publish HTML pages submenu: its three steps, with the texts of html-publication.json. */
public class PublishHtmlMenuItems extends CompoundContributionItem implements IWorkbenchContribution {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.publishHtml";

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
        HtmlPublication.Config config;
        try {
            config = HtmlPublication.config();
        }
        catch(Exception ex) {
            ILog.of(PublishHtmlMenuItems.class).error("Could not read " + HtmlPublication.CONFIG, ex);
            return new IContributionItem[0];
        }
        List<IContributionItem> items = new ArrayList<>();
        items.add(item(PublishHtmlHandler.CENTRAL, "1. " + config.centralLabel()));
        items.add(item(PublishHtmlHandler.VALIDATE, "2. " + config.validateLabel()));
        items.add(item(PublishHtmlHandler.ARCHIVE, "3. " + config.archiveLabel()));
        return items.toArray(new IContributionItem[0]);
    }

    private IContributionItem item(String step, String label) {
        CommandContributionItemParameter parameter = new CommandContributionItemParameter(locator, COMMAND + "." + step, COMMAND,
                CommandContributionItem.STYLE_PUSH);
        // '&' marks a mnemonic in menu labels
        parameter.label = label.replace("&", "&&");
        parameter.parameters = Map.of(PublishHtmlHandler.STEP_PARAMETER, step);
        return new CommandContributionItem(parameter);
    }
}
