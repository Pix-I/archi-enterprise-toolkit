package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;

/**
 * Archi Toolbox > Backstage > Open in Backstage, on an application component or
 * interface: opens its catalog page in the web browser. The entity is the one of the
 * element's reference property, else the catalog's entity of the same name.
 */
public class OpenInBackstageHandler extends AbstractHandler {

    static final String TITLE = "Open in Backstage";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateElement element = null;
        if(HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection) {
            for(Object item : selection.toList()) {
                element = BackstagePropertyTester.elementOf(item);
                if(element != null) {
                    break;
                }
            }
        }
        if(element == null) {
            MessageDialog.openInformation(shell, TITLE, "Select an application component or interface.");
            return null;
        }
        Backstage backstage = BackstageRun.open(shell, TITLE);
        if(backstage == null) {
            return null;
        }
        if(backstage.config().webUrl().isBlank()) {
            MessageDialog.openInformation(shell, TITLE, "Backstage's web address is not configured: add \"webUrl\" to the \"backstage\" section of "
                    + "config/connectors/repository-connector.json (e.g. \"webUrl\": \"http://127.0.0.1:3000/\") and rebuild the plugin.");
            return null;
        }
        String kind = Backstage.kindOf(element);
        String stored = Backstage.property(element, backstage.config().refProperty());
        Ref ref = stored != null && !stored.isBlank() ? Ref.parse(stored, kind) : null;
        if(ref == null) {
            IArchimateElement e = element;
            Object found = BackstageRun.busy(shell, () -> backstage.find(e));
            if(found instanceof Exception ex) {
                MessageDialog.openError(shell, TITLE, "Could not search the catalog:\n" + ex.getMessage());
                return null;
            }
            if(!(found instanceof Entity entity)) {
                MessageDialog.openInformation(shell, TITLE, "\"" + element.getName() + "\" is not in the Backstage catalog (no "
                        + (kind.equals("api") ? "API" : "Component") + " of that name, and no " + backstage.config().refProperty() + " property).");
                return null;
            }
            ref = entity.ref();
        }
        String page = backstage.webPage(ref);
        if(!Program.launch(page)) {
            MessageDialog.openInformation(shell, TITLE, "Could not open the web browser. The page is:\n" + page);
        }
        return null;
    }
}
