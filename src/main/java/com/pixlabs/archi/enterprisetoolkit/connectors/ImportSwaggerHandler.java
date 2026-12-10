package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IApplicationInterface;
import com.archimatetool.model.IApplicationService;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * "Import Swagger" in the Archi Toolbox submenu, for application interfaces:
 * imports each selected interface's Swagger (see {@link SwaggerImport}) as one
 * undoable step per interface, and reports what changed.
 */
public class ImportSwaggerHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        SwaggerImport.Config config;
        try {
            config = SwaggerImport.config();
        }
        catch(Exception ex) {
            ILog.of(ImportSwaggerHandler.class).error("Could not read the Swagger import configuration", ex);
            MessageDialog.openError(shell, "Import Swagger", "Could not read the Swagger import configuration:\n" + ex.getMessage());
            return null;
        }

        Map<IApplicationInterface, IDiagramModelArchimateObject> interfaces = interfaces(HandlerUtil.getCurrentSelection(event));
        if(interfaces.isEmpty()) {
            MessageDialog.openInformation(shell, "Import Swagger", "Select an application interface.");
            return null;
        }

        RepositoryConnector connector = null;
        try {
            connector = RepositoryConnector.load();
        }
        catch(Exception ex) {
            ILog.of(ImportSwaggerHandler.class).warn("Could not read the repository connector: Swaggers are read from the swagger property only", ex);
        }

        List<String> report = new ArrayList<>();
        for(Map.Entry<IApplicationInterface, IDiagramModelArchimateObject> entry : interfaces.entrySet()) {
            report.add(importOne(entry.getKey(), entry.getValue(), config, connector, shell));
        }
        String text = String.join("\n\n", report);
        if(text.contains("Could not") || text.contains("has no")) {
            MessageDialog.openWarning(shell, "Import Swagger", text);
        }
        else {
            MessageDialog.openInformation(shell, "Import Swagger", text);
        }
        return null;
    }

    private static String importOne(IApplicationInterface api, IDiagramModelArchimateObject onView, SwaggerImport.Config config,
            RepositoryConnector connector, Shell shell) {
        String name = "\"" + api.getName() + "\"";
        // From the swagger property, or the repository's answer
        Object[] result = busy(shell, () -> SwaggerImport.locationOf(api, config) != null
                ? SwaggerImport.fetch(api, config, connector) : SwaggerImport.ask(api, connector));
        if(result[0] instanceof SwaggerImport.Answer answer) {
            // Several items came back: ask which one to use (outside the busy cursor)
            RepositoryConnector.Item item = null;
            if(!answer.choices().isEmpty()) {
                item = ItemChooser.choose(shell, "Import Swagger",
                        "The repository returned " + answer.choices().size() + " items for " + name + ". Choose the one to import:", answer.choices());
                if(item == null) {
                    return name + ": nothing imported (no item chosen).";
                }
            }
            RepositoryConnector.Item chosen = item;
            result = busy(shell, () -> SwaggerImport.use(answer, chosen, config));
        }
        if(result[0] instanceof Exception ex) {
            String location = SwaggerImport.locationOf(api, config);
            return "Could not import " + name + (location != null ? " from " + location : "") + ":\n" + ex.getMessage();
        }
        if(result[0] == null) {
            return name + " has no \"" + config.swaggerProperty() + "\" property, and the repository connector has no \""
                    + SwaggerImport.SWAGGER_ATTRIBUTE + "\" property for application interfaces. Add the property with the Swagger's URL, a file path"
                    + (config.samples().isEmpty() ? "" : " or a bundled sample (" + String.join(", ", config.samples()) + ")")
                    + ", or a \"properties\" entry in config/connectors/repository-connector.json.";
        }
        SwaggerImport.Fetched fetched = (SwaggerImport.Fetched)result[0];
        String location = fetched.from();

        SwaggerImport.Plan plan = SwaggerImport.plan(api, fetched.swagger(), onView, config);
        if(!plan.edits().isEmpty()) {
            EditsCommand command = new EditsCommand("Import Swagger into " + api.getName(), plan.edits());
            if(api.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        String summary = summary(name, location, plan, onView != null) + "\nRead from " + location + ".";
        return fetched.note() == null ? summary : summary + "\n" + fetched.note();
    }

    private interface Work {
        Object run() throws Exception;
    }

    /** Runs the work with a busy cursor; the result or the exception is in [0]. */
    private static Object[] busy(Shell shell, Work work) {
        Object[] result = new Object[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> {
            try {
                result[0] = work.run();
            }
            catch(InterruptedException ex) {
                Thread.currentThread().interrupt();
                result[0] = ex;
            }
            catch(Exception ex) {
                result[0] = ex;
            }
        });
        return result;
    }

    static String summary(String name, String location, SwaggerImport.Plan plan, boolean fromView) {
        StringBuilder out = new StringBuilder();
        Swagger swagger = plan.swagger();
        out.append(name).append(": ").append(swagger.endpoints().size()).append(swagger.endpoints().size() == 1 ? " endpoint" : " endpoints")
           .append(" in ").append(swagger.title() == null ? location : swagger.title()).append(" - ")
           .append(plan.added()).append(" added, ").append(plan.updated()).append(" updated, ").append(plan.unchanged()).append(" unchanged.");
        if(swagger.baseUrl() != null) {
            out.append("\nBase URL: ").append(swagger.baseUrl());
        }
        for(String note : swagger.notes()) {
            out.append("\n").append(note);
        }
        if(fromView) {
            if(plan.placed() > 0) {
                out.append("\n").append(plan.placed()).append(plan.placed() == 1 ? " service was" : " services were").append(" added to the view.");
            }
        }
        else if(plan.added() > 0) {
            out.append("\nRun it from a view to place the services on that view.");
        }
        if(!plan.gone().isEmpty()) {
            out.append("\nNo longer in the Swagger (kept in the model): ")
               .append(String.join(", ", plan.gone().stream().map(IApplicationService::getName).toList())).append(".");
        }
        return out.toString();
    }

    /** The selected application interfaces, each with its place on the view when selected on a view. */
    static Map<IApplicationInterface, IDiagramModelArchimateObject> interfaces(ISelection selection) {
        Map<IApplicationInterface, IDiagramModelArchimateObject> result = new LinkedHashMap<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                IApplicationInterface api = interfaceOf(item);
                if(api != null) {
                    Object object = item instanceof EditPart part ? part.getModel() : item;
                    IDiagramModelArchimateObject onView = object instanceof IDiagramModelArchimateObject o ? o : null;
                    if(!result.containsKey(api) || result.get(api) == null) {
                        result.put(api, onView);
                    }
                }
            }
        }
        return result;
    }

    static IApplicationInterface interfaceOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject diagramObject) {
            object = diagramObject.getArchimateConcept();
        }
        return object instanceof IApplicationInterface api ? api : null;
    }
}
