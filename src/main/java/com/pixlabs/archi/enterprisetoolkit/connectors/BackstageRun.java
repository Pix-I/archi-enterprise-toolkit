package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPart;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;

/** What the Backstage menus share: reading the connector, fetching what an import needs, running it and reporting. */
final class BackstageRun {

    static final String TITLE = "Backstage";

    private BackstageRun() {
    }

    /** The catalog client from the connector, or null after telling the user why there is none. */
    static Backstage open(Shell shell, String title) {
        try {
            RepositoryConnector connector = RepositoryConnector.load();
            Backstage.Config config = Backstage.loadConfig();
            if(connector == null || config == null) {
                MessageDialog.openInformation(shell, title, "No repository connector is configured (config/connectors/repository-connector.json): "
                        + "its \"source\" is the Backstage to read.");
                return null;
            }
            return new Backstage(connector, config);
        }
        catch(Exception ex) {
            ILog.of(BackstageRun.class).error("Could not read the repository connector", ex);
            MessageDialog.openError(shell, title, "Could not read the repository connector:\n" + ex.getMessage());
            return null;
        }
    }

    /** The view of the open diagram editor, or null. */
    static IArchimateDiagramModel viewOf(IWorkbenchPart part) {
        return part instanceof IDiagramModelEditor editor && editor.getModel() instanceof IArchimateDiagramModel view ? view : null;
    }

    /** The model of the open diagram, else of the selection in the model tree, else null. */
    static IArchimateModel modelOf(IWorkbenchPart part, ISelection selection) {
        IArchimateDiagramModel view = viewOf(part);
        if(view != null) {
            return view.getArchimateModel();
        }
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart editPart ? editPart.getModel() : item;
                if(object instanceof IArchimateModelObject modelObject && modelObject.getArchimateModel() != null) {
                    return modelObject.getArchimateModel();
                }
            }
        }
        return null;
    }

    /** The entities and the linked Components and APIs (one level), with notes on what couldn't be read. */
    static List<Entity> withLinked(Backstage backstage, List<Entity> chosen, List<String> notes) {
        Map<Ref, Entity> all = new LinkedHashMap<>();
        chosen.forEach(entity -> all.put(entity.ref(), entity));
        Set<Ref> wanted = new LinkedHashSet<>();
        for(Entity entity : chosen) {
            wanted.addAll(entity.linked());
        }
        for(Ref ref : wanted) {
            if(all.containsKey(ref)) {
                continue;
            }
            try {
                Entity linked = backstage.byRef(ref);
                if(linked == null) {
                    notes.add(ref + " is linked but not in the catalog.");
                }
                else {
                    all.put(linked.ref(), linked);
                }
            }
            catch(java.io.IOException ex) {
                notes.add(ref + " could not be read: " + ex.getMessage());
            }
        }
        return List.copyOf(all.values());
    }

    /**
     * Completes the entities before an import: fetches the components their apiProvidedBy
     * relations name (not yet among them), then the display names of their ownedBy and
     * hasTribe groups (one GET per group; on failure the name in the reference stays).
     */
    static List<Entity> complete(Backstage backstage, List<Entity> entities, List<String> notes) {
        Map<Ref, Entity> all = new LinkedHashMap<>();
        entities.forEach(entity -> all.put(entity.ref(), entity));
        for(Entity entity : entities) {
            for(Ref provider : entity.providedBy()) {
                if(all.containsKey(provider)) {
                    continue;
                }
                try {
                    Entity found = backstage.byRef(provider);
                    if(found == null) {
                        notes.add(provider + " provides " + entity.ref() + " but is not in the catalog.");
                    }
                    else {
                        all.put(found.ref(), found);
                    }
                }
                catch(java.io.IOException ex) {
                    notes.add(provider + " could not be read: " + ex.getMessage());
                }
            }
        }
        Map<Ref, String> names = new LinkedHashMap<>();
        List<Entity> result = new ArrayList<>();
        for(Entity entity : all.values()) {
            result.add(entity.withGroups(groupName(backstage, entity.ownerRef(), names, notes),
                    groupName(backstage, entity.tribeRef(), names, notes)));
        }
        return List.copyOf(result);
    }

    /** A group's display name (cached in names), or null without a group. */
    private static String groupName(Backstage backstage, Ref group, Map<Ref, String> names, List<String> notes) {
        if(group == null) {
            return null;
        }
        String known = names.get(group);
        if(known != null) {
            return known;
        }
        String name = group.name();
        try {
            Entity found = backstage.byRef(group);
            if(found != null && found.groupName() != null && !found.groupName().isBlank()) {
                name = found.groupName();
            }
            else if(found == null) {
                notes.add(group + " is not in the catalog: its name is taken from the reference.");
            }
        }
        catch(java.io.IOException ex) {
            notes.add(group + " could not be read (" + ex.getMessage() + "): its name is taken from the reference.");
        }
        names.put(group, name);
        return name;
    }

    /** The APIs among the entities that have a definition. */
    static List<Entity> withDefinition(List<Entity> entities) {
        return entities.stream().filter(e -> e.isApi() && e.definition() != null && !(e.definition() instanceof String s && s.isBlank())).toList();
    }

    /** The Swagger of each API's definition (JSON or YAML text, an object, or a URL); notes for those that can't be read. */
    static Map<Ref, Swagger> swaggers(List<Entity> apis, SwaggerImport.Config config, List<String> notes) {
        Map<Ref, Swagger> result = new LinkedHashMap<>();
        for(Entity api : apis) {
            try {
                result.put(api.ref(), swagger(api.definition(), config));
            }
            catch(Exception ex) {
                String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                notes.add(api.displayName() + ": its definition is not a usable OpenAPI/Swagger, endpoints not imported ("
                        + message.lines().findFirst().orElse("") + ").");
            }
        }
        return result;
    }

    static Swagger swagger(Object definition, SwaggerImport.Config config) throws Exception {
        if(definition instanceof Map<?, ?>) {
            return Swagger.from(definition);
        }
        String text = String.valueOf(definition).strip();
        String lower = text.toLowerCase(Locale.ROOT);
        if((lower.startsWith("http://") || lower.startsWith("https://")) && !text.contains("\n")) {
            return Swagger.parse(SwaggerImport.read(text, config)).resolvedAgainst(text);
        }
        return Swagger.parse(text);
    }

    /** Runs work under the busy cursor; returns its result, or the exception it threw. */
    static Object busy(Shell shell, java.util.concurrent.Callable<Object> work) {
        Object[] result = new Object[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> {
            try {
                result[0] = work.call();
            }
            catch(Exception ex) {
                result[0] = ex;
            }
        });
        return result[0];
    }

    /** Plans and runs the import (one undoable step), then reports it. */
    static void importInto(Shell shell, String title, IArchimateModel model, List<Entity> entities, IArchimateDiagramModel view,
            Map<Ref, Swagger> swaggers, Backstage backstage, List<String> notes) {
        SwaggerImport.Config swaggerConfig;
        try {
            swaggerConfig = SwaggerImport.config();
        }
        catch(Exception ex) {
            MessageDialog.openError(shell, title, "Could not read the Swagger import configuration:\n" + ex.getMessage());
            return;
        }
        BackstageImport.Plan plan = BackstageImport.plan(model, entities, view, swaggers, backstage.config().refProperty(),
                backstage.config().lifecycleStatus(), swaggerConfig);
        if(!plan.command().canExecute()) {
            MessageDialog.openInformation(shell, title, "The model is already up to date with Backstage." + notes(notes, plan));
            return;
        }
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(plan.command());
        }
        else {
            plan.command().execute();
        }
        MessageDialog.openInformation(shell, title, report(plan) + notes(notes, plan) + "\n\nEdit > Undo reverts all of it.");
    }

    static String report(BackstageImport.Plan plan) {
        StringBuilder out = new StringBuilder();
        if(!plan.created().isEmpty()) {
            out.append("Created ").append(plan.created().size()).append(plan.created().size() == 1 ? " element: " : " elements: ")
               .append(String.join(", ", plan.created())).append(".");
        }
        if(!plan.updated().isEmpty()) {
            out.append(out.length() == 0 ? "" : "\n\n").append("Updated from the catalog: ").append(String.join(", ", plan.updated())).append(".");
        }
        if(plan.relationships() > 0) {
            out.append(out.length() == 0 ? "" : "\n\n").append(plan.relationships()).append(plan.relationships() == 1 ? " relationship" : " relationships")
               .append(" added.");
        }
        if(plan.drawn() > 0) {
            out.append(out.length() == 0 ? "" : "\n\n").append(plan.drawn()).append(" drawn on the view.");
        }
        for(SwaggerImport.Plan endpoints : plan.endpoints()) {
            out.append(out.length() == 0 ? "" : "\n\n").append(endpoints.api().getName()).append(" endpoints: ")
               .append(endpoints.added()).append(" added, ").append(endpoints.updated()).append(" updated, ")
               .append(endpoints.unchanged()).append(" unchanged");
            if(!endpoints.gone().isEmpty()) {
                out.append("; no longer in the definition (kept): ")
                   .append(String.join(", ", endpoints.gone().stream().map(s -> s.getName()).toList()));
            }
            out.append(".");
        }
        return out.length() == 0 ? "Nothing changed." : out.toString();
    }

    private static String notes(List<String> notes, BackstageImport.Plan plan) {
        List<String> all = new ArrayList<>(notes);
        all.addAll(plan.notes());
        if(all.isEmpty()) {
            return "";
        }
        List<String> shown = all.subList(0, Math.min(15, all.size()));
        return "\n\nNotes:\n- " + String.join("\n- ", shown) + (all.size() > 15 ? "\n... and " + (all.size() - 15) + " more" : "");
    }

    /** The element's figure on the view (the first), or null. */
    static IDiagramModelArchimateObject figure(IArchimateDiagramModel view, Object element) {
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() == element) {
                return figure;
            }
        }
        return null;
    }
}
