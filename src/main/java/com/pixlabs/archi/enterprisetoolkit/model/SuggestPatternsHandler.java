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
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * Suggest application patterns... (top menu, and Archi Toolbox in the right-click menus): opens
 * {@link SuggestPatternsDialog} with the application services selected (elements, figures, or
 * those in selected folders and views), else every application service of the selected or open
 * model (also when the selection holds none), else nothing (type services in, or load the sample ones). Accept links in that model.
 */
public class SuggestPatternsHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        ISelection selection = HandlerUtil.getCurrentSelection(event);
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
