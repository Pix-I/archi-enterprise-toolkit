package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashSet;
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
import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * Propose services... (In progress in the menu bar, and Archi Toolbox in the right-click menus):
 * opens {@link ProposeServicesDialog} with the steps of the selected business process, or the
 * selected business processes (elements, figures, or those in the selected folders and views).
 * On a view with no process selected: the view's. With none, the steps are typed in the window.
 */
public class ProposeServicesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        IArchimateDiagramModel view = SuggestPatternsHandler.viewOf(selection);
        IArchimateModel model = view == null ? null : view.getArchimateModel();
        Set<IArchimateElement> processes = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart part ? part.getModel() : item;
                if(object instanceof IArchimateModelObject modelObject) {
                    model = model == null ? modelObject.getArchimateModel() : model;
                    // the whole model, or the background of an open view, selects no process by itself
                    if(!(object instanceof IArchimateModel) && object != view) {
                        collect(modelObject, processes);
                    }
                }
            }
        }
        if(view != null && processes.isEmpty()) {
            collect(view, processes);
        }
        if(model == null && HandlerUtil.getActiveEditor(event) instanceof IDiagramModelEditor editor && editor.getModel() != null) {
            model = editor.getModel().getArchimateModel();
        }
        new ProposeServicesDialog(HandlerUtil.getActiveShell(event), model, view, ProposeServices.start(processes)).open();
        return null;
    }

    /** The business processes of a selected item: itself, its figure's element, or what a folder or view holds. */
    private static void collect(EObject object, Set<IArchimateElement> into) {
        if(object instanceof IDiagramModelArchimateObject figure) {
            add(figure.getArchimateElement(), into);
            return;
        }
        add(object, into);
        if(object instanceof IArchimateElement) {
            return;
        }
        for(var it = object.eAllContents(); it.hasNext();) {
            EObject inner = it.next();
            add(inner instanceof IDiagramModelArchimateObject figure ? figure.getArchimateElement() : inner, into);
        }
    }

    private static void add(EObject object, Set<IArchimateElement> into) {
        if(object instanceof IArchimateElement element && ProposeServices.isProcess(element)) {
            into.add(element);
        }
    }
}
