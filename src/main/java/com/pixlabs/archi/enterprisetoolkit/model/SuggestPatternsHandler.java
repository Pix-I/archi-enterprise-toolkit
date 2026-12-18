package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.EditPart;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelComponent;

/**
 * Suggest application patterns... (Rules & patterns in the menu bar, and Archi Toolbox in the right-click menus): opens
 * {@link SuggestPatternsDialog}. On a view (figures or the background of an open view selected,
 * or one view selected in the model tree): the application services drawn on it (the selected
 * ones when figures are selected), new ones typed in, and Accept also draws the pattern on the
 * view. Otherwise: the application services selected (elements, or those in selected folders
 * and views), else every application service of the selected or open model (also when the
 * selection holds none), else nothing (type services in, or load the sample ones). Accept links in that model.
 */
public class SuggestPatternsHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        IArchimateDiagramModel view = viewOf(selection);
        if(view != null) {
            // on a view: its services (the selected ones when figures are selected), and new ones typed in
            Set<IArchimateElement> only = new LinkedHashSet<>();
            for(Object item : ((IStructuredSelection)selection).toList()) {
                if(item instanceof EditPart part && part.getModel() instanceof IDiagramModelArchimateObject figure) {
                    add(figure.getArchimateElement(), only);
                }
            }
            new SuggestPatternsDialog(HandlerUtil.getActiveShell(event), view, only).open();
            return null;
        }
        IArchimateModel model = null;
        Set<IArchimateElement> chosen = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(model == null && object instanceof IArchimateModelObject modelObject) {
                    model = modelObject.getArchimateModel();
                }
                if(object instanceof IArchimateModel) {
                    continue;
                }
                if(object instanceof IArchimateModelObject eObject) {
                    collect(eObject, chosen);
                }
            }
        }
        if(model == null && HandlerUtil.getActiveEditor(event) instanceof IDiagramModelEditor editor && editor.getModel() != null) {
            model = editor.getModel().getArchimateModel();
        }
        List<IArchimateElement> services = new ArrayList<>(chosen);
        if(services.isEmpty() && model != null) {
            services.addAll(PatternSuggestions.services(model));
        }
        String lines = String.join("\n", services.stream().map(PatternSuggestions::line).toList());
        new SuggestPatternsDialog(HandlerUtil.getActiveShell(event), model, lines).open();
        return null;
    }

    /**
     * The view the window works on: the diagram of the figures (or of the diagram's background)
     * selected in a view, or the one view selected in the model tree; null otherwise.
     */
    static IArchimateDiagramModel viewOf(ISelection selection) {
        if(!(selection instanceof IStructuredSelection structured) || structured.isEmpty()) {
            return null;
        }
        List<?> items = structured.toList();
        if(items.size() == 1 && items.get(0) instanceof IArchimateDiagramModel view) {
            return view;
        }
        IArchimateDiagramModel view = null;
        for(Object item : items) {
            Object object = item instanceof EditPart part ? part.getModel() : null;
            IArchimateDiagramModel diagram = object instanceof IArchimateDiagramModel d ? d
                    : object instanceof IDiagramModelComponent c && c.getDiagramModel() instanceof IArchimateDiagramModel d ? d : null;
            if(diagram == null || view != null && view != diagram) {
                return null;
            }
            view = diagram;
        }
        return view;
    }

    /** The application services of a selected item: itself, its figure's element, or what a folder or view holds. */
    private static void collect(EObject object, Set<IArchimateElement> into) {
        if(object instanceof IDiagramModelArchimateObject figure) {
            add(figure.getArchimateElement(), into);
            return;
        }
        if(object instanceof IArchimateElement element) {
            add(element, into);
            return;
        }
        for(var it = object.eAllContents(); it.hasNext();) {
            EObject inner = it.next();
            if(inner instanceof IDiagramModelArchimateObject figure) {
                add(figure.getArchimateElement(), into);
            }
            else if(inner instanceof IArchimateElement element) {
                add(element, into);
            }
        }
    }

    private static void add(IArchimateElement element, Set<IArchimateElement> into) {
        if(element != null && element.eClass() == IArchimatePackage.Literals.APPLICATION_SERVICE) {
            into.add(element);
        }
    }
}
