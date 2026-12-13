package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;

/**
 * Archi Toolbox > Backstage > Load from Backstage, on application components and
 * interfaces (or the views and folders holding them): finds each in the catalog, and
 * brings in its properties, its APIs and the components it is linked to, with their
 * relationships (see {@link BackstageImport}). Asks whether to import the APIs'
 * endpoints. From a view, what is not on it yet is drawn on it. One undoable step.
 */
public class LoadFromBackstageHandler extends AbstractHandler {

    static final String TITLE = "Load from Backstage";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Set<IArchimateElement> selected = SyncHandler.elements(HandlerUtil.getCurrentSelection(event));
        List<IArchimateElement> elements = BackstageImport.catalogElements(selected);
        if(elements.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Select application components or interfaces (or a view or folder holding some).");
            return null;
        }
        IArchimateModel model = elements.get(0).getArchimateModel();
        if(elements.stream().anyMatch(e -> e.getArchimateModel() != model)) {
            MessageDialog.openInformation(shell, TITLE, "Select elements of one model.");
            return null;
        }
        Backstage backstage = BackstageRun.open(shell, TITLE);
        if(backstage == null) {
            return null;
        }
        IArchimateDiagramModel view = BackstageRun.viewOf(HandlerUtil.getActivePart(event));
        if(view != null && view.getArchimateModel() != model) {
            view = null;
        }

        List<String> notes = new ArrayList<>();
        Object found = BackstageRun.busy(shell, () -> {
            Map<Ref, Entity> entities = new LinkedHashMap<>();
            for(IArchimateElement element : elements) {
                Entity entity = backstage.find(element);
                if(entity == null) {
                    notes.add("\"" + element.getName() + "\" is not in the catalog.");
                }
                else {
                    entities.putIfAbsent(entity.ref(), entity);
                }
            }
            return entities.isEmpty() ? List.of()
                    : BackstageRun.complete(backstage, BackstageRun.withLinked(backstage, List.copyOf(entities.values()), notes), notes);
        });
        if(found instanceof Exception ex) {
            MessageDialog.openError(shell, TITLE, "Could not read the catalog at " + backstage.catalog() + ":\n" + ex.getMessage());
            return null;
        }
        @SuppressWarnings("unchecked")
        List<Entity> entities = (List<Entity>)found;
        if(entities.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "None of the selected elements is in the Backstage catalog (" + backstage.catalog() + "):\n\n- "
                    + String.join("\n- ", notes));
            return null;
        }
        Map<Ref, Swagger> swaggers = Map.of();
        List<Entity> apis = BackstageRun.withDefinition(entities);
        if(!apis.isEmpty() && MessageDialog.openQuestion(shell, TITLE, (apis.size() == 1 ? "1 API has" : apis.size() + " APIs have")
                + " a definition (" + String.join(", ", apis.stream().map(Entity::displayName).toList()) + ").\n\n"
                + "Import their endpoints too, as application services assigned from the interfaces?")) {
            SwaggerImport.Config config;
            try {
                config = SwaggerImport.config();
            }
            catch(Exception ex) {
                MessageDialog.openError(shell, TITLE, "Could not read the Swagger import configuration:\n" + ex.getMessage());
                return null;
            }
            Object read = BackstageRun.busy(shell, () -> BackstageRun.swaggers(apis, config, notes));
            if(read instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<Ref, Swagger> typed = (Map<Ref, Swagger>)map;
                swaggers = typed;
            }
        }
        BackstageRun.importInto(shell, TITLE, model, entities, view, swaggers, backstage, notes);
        return null;
    }
}
