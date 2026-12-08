package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.gef.EditPart;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;

/**
 * "Sync" in the Archi Toolbox submenu: looks up the selected elements in the
 * repository through {@link RepositoryConnector} and shows what came back.
 * <ul>
 * <li>Elements on a view or in the model tree: those elements.</li>
 * <li>A view (its background, or the view in the model tree): every element on it.</li>
 * <li>A folder in the model tree: every element in it.</li>
 * </ul>
 * Only element types listed in repository-connector.json are looked up. The model is not changed.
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
            List<RepositoryConnector.Result> results = new ArrayList<>();
            String stoppedBecause = null;
            for(IArchimateElement element : elements) {
                if(progress.isCanceled()) {
                    stoppedBecause = "Cancelled";
                    break;
                }
                progress.subTask(element.getName());
                List<RepositoryConnector.Result> forElement = connector.fetch(element);
                results.addAll(forElement);
                progress.worked(1);
                if(forElement.stream().anyMatch(RepositoryConnector.Result::unreachable)) {
                    stoppedBecause = "Stopped: " + forElement.get(0).error();
                    break;
                }
            }
            String stopped = stoppedBecause;
            display.asyncExec(() -> {
                if(!shell.isDisposed()) {
                    new SyncResultsDialog(shell, connector.source(), results, elements.size(), skipped, stopped).open();
                }
            });
            return Status.OK_STATUS;
        });
        job.setUser(true);
        job.schedule();
        return null;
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
