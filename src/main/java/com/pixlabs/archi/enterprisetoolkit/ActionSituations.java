package com.pixlabs.archi.enterprisetoolkit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.eclipse.gef.EditPart;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.editor.views.tree.ITreeModelView;
import com.archimatetool.model.IApplicationElement;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBusinessElement;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelImage;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IImplementationMigrationElement;
import com.archimatetool.model.IMotivationElement;
import com.archimatetool.model.IPhysicalElement;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IStrategyElement;
import com.archimatetool.model.ITechnologyElement;
import com.pixlabs.archi.enterprisetoolkit.ActionHabits.Situation;
import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes;

/**
 * Says what the user is on, for {@link ActionHabits}: in a view or the model tree, what kind of
 * thing is selected, one or several, its layer, its type and the view's diagram type. Only
 * categories, never a name: a diagram type that is not in diagram-types.json is "other".
 */
final class ActionSituations {

    static final String VIEW = "view";
    static final String TREE = "tree";

    private static final String MIXED = "mixed";

    private ActionSituations() {
    }

    /** The situation in the window's active part, or null when that is neither a view nor the model tree. */
    static Situation of(IWorkbenchWindow window) {
        ISelectionProvider viewer = viewer(window);
        if(viewer == null || !(viewer.getSelection() instanceof IStructuredSelection selection)) {
            return null;
        }
        List<Object> selected = new ArrayList<>();
        for(Object object : selection.toList()) {
            selected.add(object instanceof EditPart part ? part.getModel() : object);
        }
        boolean view = viewer instanceof GraphicalViewer;
        IDiagramModel diagram = viewer instanceof GraphicalViewer canvas && canvas.getContents() != null
                && canvas.getContents().getModel() instanceof IDiagramModel model ? model : null;
        if(view && selected.isEmpty()) {
            selected.add(diagram);
        }
        return Situation.of(view ? VIEW : TREE,
                selected.isEmpty() ? "nothing" : shared(selected, ActionSituations::kind),
                selected.size() > 1 ? "several" : "one",
                shared(selected, ActionSituations::layer),
                shared(selected, ActionSituations::type),
                diagram != null ? diagramType(diagram) : shared(selected, s -> s instanceof IDiagramModel d ? diagramType(d) : null));
    }

    /** The control with the right-click menu of the window's active part, or null. */
    static Control control(IWorkbenchWindow window) {
        return switch(viewer(window)) {
            case GraphicalViewer view -> view.getControl();
            case Viewer tree -> tree.getControl();
            case null, default -> null;
        };
    }

    private static ISelectionProvider viewer(IWorkbenchWindow window) {
        IWorkbenchPage page = window == null ? null : window.getActivePage();
        IWorkbenchPart part = page == null ? null : page.getActivePart();
        return switch(part) {
            case ITreeModelView tree -> tree.getViewer();
            case IDiagramModelEditor editor -> editor.getAdapter(GraphicalViewer.class);
            case null, default -> null;
        };
    }

    /** What the objects all have, "mixed" when they differ. */
    private static String shared(List<Object> objects, Function<Object, String> feature) {
        List<String> values = objects.stream().map(feature).map(String::valueOf).distinct().toList();
        return values.isEmpty() || values.get(0).equals("null") && values.size() == 1 ? null : values.size() == 1 ? values.get(0) : MIXED;
    }

    private static String kind(Object object) {
        return switch(object) {
            case IDiagramModelArchimateComponent drawn -> kind(drawn.getArchimateConcept());
            case IArchimateElement e -> "element";
            case IArchimateRelationship r -> "relationship";
            case IDiagramModel d -> "view";
            case IFolder f -> "folder";
            case IArchimateModel m -> "model";
            case IDiagramModelGroup g -> "group";
            case IDiagramModelNote n -> "note";
            case IDiagramModelImage i -> "image";
            case IDiagramModelReference r -> "view reference";
            case IDiagramModelConnection c -> "connection";
            case null, default -> "other";
        };
    }

    /** An element's layer; for a folder, the top folder it is in; for a view, its kind. */
    private static String layer(Object object) {
        return switch(object) {
            case IDiagramModelArchimateComponent drawn -> layer(drawn.getArchimateConcept());
            case IStrategyElement e -> "strategy";
            case IBusinessElement e -> "business";
            case IApplicationElement e -> "application";
            case ITechnologyElement e -> "technology";
            case IPhysicalElement e -> "physical";
            case IMotivationElement e -> "motivation";
            case IImplementationMigrationElement e -> "implementation";
            case IFolder folder -> folder.eContainer() instanceof IFolder parent ? layer(parent) : folder.getType().name().toLowerCase(java.util.Locale.ROOT);
            case IDiagramModel view -> view.eClass().getName();
            case null, default -> null;
        };
    }

    private static String type(Object object) {
        return switch(object) {
            case IDiagramModelArchimateComponent drawn -> type(drawn.getArchimateConcept());
            case IArchimateElement e -> e.eClass().getName();
            case IArchimateRelationship r -> r.eClass().getName();
            case null, default -> null;
        };
    }

    private static String diagramType(IDiagramModel view) {
        String type = view instanceof IProperties properties ? DiagramTypes.typeOf(properties) : null;
        if(type == null) {
            return null;
        }
        try {
            DiagramTypes.DiagramType known = DiagramTypes.get().named(type);
            return known == null ? "other" : known.name();
        }
        catch(Exception ex) {
            return "other";
        }
    }
}
