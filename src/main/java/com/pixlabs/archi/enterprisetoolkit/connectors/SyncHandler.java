package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * "Sync" in the Archi Toolbox submenu: looks up the selected elements in the
 * repository through {@link RepositoryConnector}, writes the entry's "sync": true
 * properties onto them (see {@link SyncProperties}; one undoable step per model) and
 * shows what came back and what was written.
 * <ul>
 * <li>Elements on a view or in the model tree: those elements.</li>
 * <li>A view (its background, or the view in the model tree): every element on it.</li>
 * <li>A folder in the model tree: every element in it.</li>
 * </ul>
 * Only element types listed in repository-connector.json are looked up. Without "sync": true
 * properties, the model is not changed.
 */
public class SyncHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);

        RepositoryConnector connector;
        try {
            connector = RepositoryConnector.load();
        }
        catch(Exception ex) {
            ILog.of(SyncHandler.class).error("Could not read the repository connector", ex);
            MessageDialog.openError(shell, "Sync", "Could not read the repository connector:\n" + ex.getMessage());
            return null;
        }
        if(connector == null) {
            MessageDialog.openInformation(shell, "Sync", "No repository connector is configured (config/connectors/repository-connector.json).");
            return null;
        }

        Set<IArchimateElement> selected = elements(HandlerUtil.getCurrentSelection(event));
        List<IArchimateElement> elements = selected.stream().filter(connector::supports).toList();
        if(elements.isEmpty()) {
            MessageDialog.openInformation(shell, "Sync", "Nothing to sync. The repository connector looks up these element types:\n"
                    + String.join(", ", connector.elementTypes().stream().map(SyncHandler::typeName).toList()));
            return null;
        }

        Display display = shell.getDisplay();
        int skipped = selected.size() - elements.size();
        Job job = Job.create("Sync with " + connector.source(), (IProgressMonitor monitor) -> {
            SubMonitor progress = SubMonitor.convert(monitor, "Sync", elements.size());
            List<Call> calls = new ArrayList<>();
            String stoppedBecause = null;
            for(IArchimateElement element : elements) {
                if(progress.isCanceled()) {
                    stoppedBecause = "Cancelled";
                    break;
                }
                progress.subTask(element.getName());
                List<Call> forElement = calls(connector, element);
                calls.addAll(forElement);
                progress.worked(1);
                if(forElement.stream().anyMatch(call -> call.result().unreachable())) {
                    stoppedBecause = "Stopped: " + forElement.get(0).result().error();
                    break;
                }
            }
            String stopped = stoppedBecause;
            display.asyncExec(() -> {
                if(!shell.isDisposed()) {
                    String written = writeProperties(shell, calls);
                    List<RepositoryConnector.Result> results = calls.stream().map(Call::result).toList();
                    new SyncResultsDialog(shell, connector.source(), results, elements.size(), skipped, stopped, written).open();
                }
            });
            return Status.OK_STATUS;
        });
        job.setUser(true);
        job.schedule();
        return null;
    }

    /** One call made for an element: which entry, and what came back. */
    record Call(IArchimateElement element, RepositoryConnector.Rule rule, RepositoryConnector.Result result) {
    }

    /** The calls for one element, one per sync entry for its type. */
    static List<Call> calls(RepositoryConnector connector, IArchimateElement element) {
        List<RepositoryConnector.Request> requests;
        try {
            requests = connector.requestsFor(element);
        }
        catch(RepositoryConnector.MissingValueException ex) {
            return List.of(new Call(element, null, new RepositoryConnector.Result(element, null, -1, null, ex.getMessage())));
        }
        List<Call> calls = new ArrayList<>();
        for(RepositoryConnector.Request request : requests) {
            calls.add(new Call(element, request.rule(), connector.call(request)));
        }
        return calls;
    }

    /**
     * Writes the "sync": true properties found in the answers onto the elements, one undoable
     * step per model. When an answer has several items and none is named like the element,
     * asks which one to use. Returns what was done, for the results window (empty when the
     * connector syncs no properties).
     */
    static String writeProperties(Shell shell, List<Call> calls) {
        StringBuilder report = new StringBuilder();
        Map<IArchimateModel, List<SyncProperties.Change>> byModel = new LinkedHashMap<>();
        int unchanged = 0;
        for(Call call : calls) {
            if(!SyncProperties.syncs(call.rule()) || !call.result().ok()) {
                continue;
            }
            IArchimateElement element = call.element();
            String name = "\"" + element.getName() + "\"";
            SyncProperties.Answer answer = SyncProperties.read(call.result(), call.rule());
            if(answer == null) {
                report.append(name).append(": the answer is not JSON, nothing written.\n");
                continue;
            }
            if(answer.items() != null && answer.items().items().isEmpty()) {
                report.append(name).append(": the repository returned no items, nothing written.\n");
                continue;
            }
            RepositoryConnector.Item chosen = null;
            if(answer.needsChoice(element.getName())) {
                chosen = ItemChooser.choose(shell, "Sync", "The repository returned " + answer.items().items().size() + " items for " + name
                        + ". Choose the one whose properties to write:", answer.items().items());
                if(chosen == null) {
                    report.append(name).append(": no item chosen, nothing written.\n");
                    continue;
                }
            }
            RepositoryConnector.Item item = SyncProperties.itemFor(answer, element, chosen);
            List<String> missing = new ArrayList<>();
            Map<String, String> values = SyncProperties.values(call.rule(), answer, item, missing);
            for(SyncProperties.Change change : SyncProperties.changes(element, values)) {
                if(change.changes()) {
                    byModel.computeIfAbsent(element.getArchimateModel(), m -> new ArrayList<>()).add(change);
                    report.append(name).append(": ").append(change.property()).append(" = ").append(change.after())
                          .append(change.before() == null ? " (new)" : " (was " + change.before() + ")").append('\n');
                }
                else {
                    unchanged++;
                }
            }
            for(String attribute : missing) {
                report.append(name).append(": ").append(attribute).append(" not found in ")
                      .append(item != null ? "the item " + item.label() : "the answer").append(", left as it is.\n");
            }
        }
        for(Map.Entry<IArchimateModel, List<SyncProperties.Change>> entry : byModel.entrySet()) {
            EditsCommand command = new EditsCommand("Sync properties", SyncProperties.edits(entry.getValue()));
            if(entry.getKey() != null && entry.getKey().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        if(unchanged > 0) {
            report.append(unchanged).append(unchanged == 1 ? " property was" : " properties were").append(" already up to date.\n");
        }
        return report.toString();
    }

    /** The elements the selection covers, without duplicates. */
    public static Set<IArchimateElement> elements(ISelection selection) {
        Set<IArchimateElement> result = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IArchimateElement element) {
                    result.add(element);
                }
                else if(object instanceof IDiagramModelArchimateObject diagramObject
                        && diagramObject.getArchimateConcept() instanceof IArchimateElement element) {
                    result.add(element);
                }
                else if(object instanceof IDiagramModel view) {
                    addFromView(view, result);
                }
                else if(object instanceof IFolder folder) {
                    addFromFolder(folder, result);
                }
            }
        }
        return result;
    }

    private static void addFromView(IDiagramModelContainer container, Set<IArchimateElement> result) {
        for(IDiagramModelObject child : container.getChildren()) {
            if(child instanceof IDiagramModelArchimateObject object && object.getArchimateConcept() instanceof IArchimateElement element) {
                result.add(element);
            }
            if(child instanceof IDiagramModelContainer nested) {
                addFromView(nested, result);
            }
        }
    }

    private static void addFromFolder(IFolder folder, Set<IArchimateElement> result) {
        for(Object element : folder.getElements()) {
            if(element instanceof IArchimateElement archimateElement) {
                result.add(archimateElement);
            }
        }
        for(IFolder child : folder.getFolders()) {
            addFromFolder(child, result);
        }
    }

    /** ApplicationComponent -> Application Component */
    static String typeName(String eClassName) {
        return eClassName.replaceAll("(?<=[a-z])(?=[A-Z])", " ");
    }

    static String label(IArchimateElement element) {
        return ArchiLabelProvider.INSTANCE.getLabel(element) + " (" + ArchiLabelProvider.INSTANCE.getDefaultName(element.eClass()) + ")";
    }
}
